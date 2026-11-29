package de.trakuna.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.io.RandomAccessFile
import java.io.FileOutputStream
import java.security.KeyStore
import java.util.UUID
import java.util.Base64 as JavaBase64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class ParcelLabelEntry(
    val id: String,
    val partner: String,
    val displayName: String,
    val fileName: String,
    val createdAt: Long,
    val parcelEntryId: String? = null,
    val sourceToken: String? = null
)

class ParcelLabelQueueStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val labelDir = File(appContext.filesDir, "trakuna_label_queue").apply { mkdirs() }

    fun load(): Result<List<ParcelLabelEntry>> = runCatching {
        val encrypted = prefs.getString(KEY_QUEUE, null) ?: return@runCatching emptyList()
        val decoded = ParcelLabelQueueCodec.decode(decryptText(encrypted))
        validate(decoded)
        decoded.forEach { entry ->
            require(File(labelDir, entry.fileName).isFile) { "Etikettdatei fehlt: " + entry.id }
        }
        decoded
    }

    fun add(partner: String, displayName: String, pdf: File, sourceToken: String? = null): Result<List<ParcelLabelEntry>> = runCatching {
        require(partner in ParcelBatchRules.providers) { "Unbekannter Paketpartner." }
        val existing = load().getOrThrow()
        val duplicate = sourceToken?.let { token -> existing.firstOrNull { it.sourceToken == token } }
        if (duplicate != null) {
            require(duplicate.partner == partner) { "Dieses Etikett ist bereits " + duplicate.partner + " zugeordnet." }
            return@runCatching existing
        }
        require(pdf.isFile && pdf.length() in 1L..MAX_LABEL_BYTES) { "Etikett ist leer oder überschreitet 20 MB." }
        require(hasPdfSignature(pdf)) { "Nur gültige PDF-Etiketten können gespeichert werden." }
        require(existing.size < MAX_ITEMS) { "Etikettenwarteschlange ist voll." }
        val currentBytes = existing.sumOf { File(labelDir, it.fileName).length() }
        require(currentBytes + pdf.length() <= MAX_TOTAL_BYTES) { "Etikettenwarteschlange überschreitet 100 MB." }
        val id = UUID.randomUUID().toString()
        val createdAt = System.currentTimeMillis()
        val fileName = id + ".enc"
        val destination = File(labelDir, fileName)
        try {
            val encryptedBytes = encryptBytes(pdf.readBytes(), aadFor(id, partner, createdAt))
            FileOutputStream(destination).use { output ->
                output.write(encryptedBytes)
                output.fd.sync()
            }
            val safeName = displayName.filter { it.isLetterOrDigit() || it in " ._-()[]" }.take(120).ifBlank { "Partneretikett.pdf" }
            val next = existing + ParcelLabelEntry(id, partner, safeName, fileName, createdAt, null, sourceToken)
            save(next)
            next
        } catch (error: Exception) {
            if (!destination.delete() && destination.exists()) {
                TrakunaDiagnostics.record(appContext, "label_file_rollback_failed")
            }
            throw error
        }
    }

    fun assignParcel(entry: ParcelLabelEntry, parcel: ParcelEntry?): Result<List<ParcelLabelEntry>> = runCatching {
        val existing = load().getOrThrow()
        val stored = existing.firstOrNull { it.id == entry.id } ?: error("Etikett ist nicht mehr in der Warteschlange.")
        require(parcel == null || parcel.carrier == stored.partner) {
            "Etikett und Paket müssen demselben ausdrücklich ausgewählten Partner zugeordnet sein."
        }
        val next = existing.map {
            if (it.id == stored.id) it.copy(parcelEntryId = parcel?.id) else it
        }
        save(next)
        next
    }

    fun decryptToCache(entry: ParcelLabelEntry): Result<File> = runCatching {
        val current = load().getOrThrow()
        val stored = current.firstOrNull { it.id == entry.id } ?: error("Etikett ist nicht mehr in der Warteschlange.")
        val encrypted = File(labelDir, stored.fileName).readBytes()
        val plain = decryptBytes(encrypted, aadFor(stored.id, stored.partner, stored.createdAt))
        require(plain.size in 1..MAX_LABEL_BYTES.toInt()) { "Entschlüsseltes Etikett ist ungültig oder zu groß." }
        require(plain.size >= 5 && plain.copyOfRange(0, 5).contentEquals("%PDF-".toByteArray(Charsets.US_ASCII))) {
            "Entschlüsseltes Etikett besitzt keine PDF-Signatur."
        }
        val temporary = File(appContext.cacheDir, "trakuna-print-" + stored.id + ".part")
        val output = File(appContext.cacheDir, "trakuna-print-" + stored.id + ".pdf")
        try {
            FileOutputStream(temporary).use { stream ->
                stream.write(plain)
                stream.fd.sync()
            }
            require(temporary.renameTo(output)) { "Druckdatei konnte nicht sicher vorbereitet werden." }
            output
        } catch (error: Exception) {
            temporary.delete()
            output.delete()
            throw error
        }
    }

    fun remove(entry: ParcelLabelEntry): Result<List<ParcelLabelEntry>> = runCatching {
        val existing = load().getOrThrow()
        val stored = existing.firstOrNull { it.id == entry.id } ?: error("Etikett wurde bereits entfernt.")
        val next = existing.filterNot { it.id == entry.id }
        save(next)
        val file = File(labelDir, stored.fileName)
        if (!file.delete() && file.exists()) TrakunaDiagnostics.record(appContext, "label_file_delete_failed")
        next
    }

    private fun save(entries: List<ParcelLabelEntry>) {
        validate(entries)
        val encrypted = encryptText(ParcelLabelQueueCodec.encode(entries))
        check(prefs.edit().putString(KEY_QUEUE, encrypted).commit()) { "Etikettenwarteschlange konnte nicht gespeichert werden." }
    }

    private fun validate(entries: List<ParcelLabelEntry>) {
        require(entries.size <= MAX_ITEMS)
        require(entries.map { it.id }.distinct().size == entries.size)
        require(entries.map { it.fileName }.distinct().size == entries.size)
        val sourceTokens = entries.mapNotNull { it.sourceToken }
        require(sourceTokens.distinct().size == sourceTokens.size)
        entries.forEach { entry ->
            require(entry.id.isNotBlank() && entry.id.length <= 64)
            require(entry.partner in ParcelBatchRules.providers)
            require(entry.displayName.isNotBlank() && entry.displayName.length <= 120)
            require(entry.fileName == entry.id + ".enc")
            require(entry.createdAt > 0L)
            require(entry.parcelEntryId == null || (entry.parcelEntryId.isNotBlank() && entry.parcelEntryId.length <= 64))
            require(entry.sourceToken == null || (entry.sourceToken.isNotBlank() && entry.sourceToken.length <= 160))
        }
    }

    private fun hasPdfSignature(file: File): Boolean = runCatching {
        if (!file.isFile || file.length() < 12L) return@runCatching false
        RandomAccessFile(file, "r").use { input ->
            val header = ByteArray(5)
            input.readFully(header)
            if (!header.contentEquals("%PDF-".toByteArray(Charsets.US_ASCII))) return@use false
            val tailLength = minOf(2048L, input.length()).toInt()
            input.seek(input.length() - tailLength)
            val tail = ByteArray(tailLength)
            input.readFully(tail)
            String(tail, Charsets.ISO_8859_1).contains("%%EOF")
        }
    }.getOrDefault(false)

    private fun aadFor(id: String, partner: String, createdAt: Long): ByteArray = "$id|$partner|$createdAt".toByteArray(Charsets.UTF_8)

    private fun encryptText(value: String): String = Base64.encodeToString(encryptBytes(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    private fun decryptText(value: String): String = String(decryptBytes(Base64.decode(value, Base64.NO_WRAP)), Charsets.UTF_8)

    private fun encryptBytes(plain: ByteArray, aad: ByteArray? = null): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        aad?.let { cipher.updateAAD(it) }
        val encrypted = cipher.doFinal(plain)
        return cipher.iv + encrypted
    }

    private fun decryptBytes(payload: ByteArray, aad: ByteArray? = null): ByteArray {
        require(payload.size >= IV_BYTES + TAG_BYTES) { "Verschlüsselte Etikettendaten sind beschädigt." }
        val iv = payload.copyOfRange(0, IV_BYTES)
        val encrypted = payload.copyOfRange(IV_BYTES, payload.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        aad?.let { cipher.updateAAD(it) }
        return cipher.doFinal(encrypted)
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        private const val PREFS_NAME = "trakuna_label_queue_v1"
        private const val KEY_QUEUE = "queue_aes_gcm_v1"
        private const val KEY_ALIAS = "trakuna_label_queue_aes_gcm_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val IV_BYTES = 12
        private const val TAG_BYTES = 16
        const val MAX_ITEMS = 100
        const val MAX_LABEL_BYTES = 20L * 1024L * 1024L
        const val MAX_TOTAL_BYTES = 100L * 1024L * 1024L
    }
}

object ParcelLabelQueueCodec {
    private val encoder = JavaBase64.getUrlEncoder().withoutPadding()
    private val decoder = JavaBase64.getUrlDecoder()

    fun encode(entries: List<ParcelLabelEntry>): String = entries.joinToString("\n") { entry ->
        listOf(entry.id, entry.partner, entry.displayName, entry.fileName, entry.createdAt.toString(), entry.parcelEntryId.orEmpty(), entry.sourceToken.orEmpty())
            .joinToString("|") { encoder.encodeToString(it.toByteArray(Charsets.UTF_8)) }
    }

    fun decode(raw: String): List<ParcelLabelEntry> {
        require(raw.toByteArray(Charsets.UTF_8).size <= 100_000)
        if (raw.isEmpty()) return emptyList()
        val entries = raw.split('\n').map { line ->
            val fields = line.split('|')
            require(fields.size in 5..7)
            val values = fields.map { field -> String(decoder.decode(field), Charsets.UTF_8) }
            ParcelLabelEntry(
                values[0], values[1], values[2], values[3],
                values[4].toLongOrNull() ?: error("Ungültiger Zeitstempel."),
                values.getOrNull(5)?.takeIf { it.isNotBlank() },
                values.getOrNull(6)?.takeIf { it.isNotBlank() }
            )
        }
        require(entries.size <= ParcelLabelQueueStore.MAX_ITEMS)
        return entries
    }
}
