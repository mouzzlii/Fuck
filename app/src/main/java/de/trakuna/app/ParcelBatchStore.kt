package de.trakuna.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.util.Base64 as JavaBase64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

data class ParcelEntry(
    val id: String,
    val code: String,
    val carrier: String,
    val createdAt: Long = System.currentTimeMillis(),
    val rawCode: String = code
)

object ParcelBatchRules {
    val providers = listOf("Österreichische Post", "Hermes", "DPD", "GLS", "UPS", "DHL", "FedEx")

    fun normalize(raw: String): String? = ParcelCodeRules.extract(raw)

    fun alreadyCollected(entries: List<ParcelEntry>, code: String): Boolean =
        entries.any { it.code.equals(code, ignoreCase = true) }

    fun groupByPartner(entries: List<ParcelEntry>): Map<String, List<ParcelEntry>> =
        entries.groupBy { it.carrier }

    fun validate(entries: List<ParcelEntry>) {
        require(entries.size <= MAX_ITEMS) { "Die Sammelliste überschreitet $MAX_ITEMS Pakete." }
        require(entries.map { it.id }.distinct().size == entries.size) { "Die Sammelliste enthält doppelte Eintrags-IDs." }
        require(entries.map { it.code.uppercase() }.distinct().size == entries.size) { "Die Sammelliste enthält doppelte Paketnummern." }
        entries.forEach {
            require(it.id.isNotBlank() && it.id.length <= 64) { "Ungültige Eintrags-ID." }
            require(ParcelCodeRules.isValid(it.code)) { "Ungültige Paketnummer." }
            require(it.carrier in providers) { "Unbekannter Paketpartner." }
            require(it.createdAt > 0L) { "Ungültiger Erfassungszeitpunkt." }
            require(it.rawCode.isNotBlank() && it.rawCode.length <= 200) { "Ungültiger Originalscan." }
        }
    }

    const val MAX_ITEMS = 200
}

object ParcelBatchCodec {
    private val encoder = JavaBase64.getUrlEncoder().withoutPadding()
    private val decoder = JavaBase64.getUrlDecoder()

    fun encode(entries: List<ParcelEntry>): String {
        ParcelBatchRules.validate(entries)
        return entries.joinToString("\n") { item ->
            listOf(item.id, item.code, item.carrier, item.createdAt.toString(), item.rawCode)
                .joinToString("|") { encoder.encodeToString(it.toByteArray(Charsets.UTF_8)) }
        }
    }

    fun decode(raw: String): List<ParcelEntry> {
        require(raw.toByteArray(Charsets.UTF_8).size <= MAX_PAYLOAD_BYTES) { "Gespeicherte Sammelliste ist zu groß." }
        if (raw.isEmpty()) return emptyList()
        val lines = raw.split('\n')
        require(lines.size <= ParcelBatchRules.MAX_ITEMS) { "Gespeicherte Sammelliste enthält zu viele Pakete." }
        val entries = lines.map { line ->
            val fields = line.split('|')
            require(fields.size in 4..5) { "Ein Eintrag der Sammelliste ist beschädigt." }
            val decoded = fields.map { field ->
                val bytes = decoder.decode(field)
                String(bytes, Charsets.UTF_8)
            }
            ParcelEntry(
                id = decoded[0],
                code = decoded[1],
                carrier = decoded[2],
                createdAt = decoded[3].toLongOrNull() ?: error("Erfassungszeitpunkt ist beschädigt."),
                rawCode = decoded.getOrNull(4) ?: decoded[1]
            )
        }
        ParcelBatchRules.validate(entries)
        return entries
    }

    const val MAX_PAYLOAD_BYTES = 1_000_000
}

/** Device-local AES/GCM storage. A damaged cache is reported, never silently replaced with an empty list. */
class ParcelBatchStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun load(): Result<List<ParcelEntry>> = runCatching {
        val encrypted = prefs.getString(KEY_ENCRYPTED, null) ?: return@runCatching emptyList()
        decrypt(encrypted).let(ParcelBatchCodec::decode)
    }

    @Synchronized
    fun save(entries: List<ParcelEntry>): Result<Unit> = runCatching {
        // Fail closed: never replace an existing cache that cannot be decrypted or validated.
        load().getOrThrow()
        val payload = ParcelBatchCodec.encode(entries)
        val encrypted = encrypt(payload)
        check(prefs.edit().putString(KEY_ENCRYPTED, encrypted).commit()) {
            "Sammelliste konnte nicht dauerhaft gespeichert werden."
        }
    }

    @Synchronized
    fun clear(): Result<Unit> = runCatching {
        // A damaged/locked cache must remain recoverable; clearing requires a successful read first.
        load().getOrThrow()
        check(prefs.edit().remove(KEY_ENCRYPTED).commit()) {
            "Sammelliste konnte nicht sicher geleert werden."
        }
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
        }.generateKey()
    }

    private fun encrypt(value: String): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        require(bytes.size <= ParcelBatchCodec.MAX_PAYLOAD_BYTES) { "Sammelliste ist zu groß." }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(bytes), Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        require(value.length <= MAX_ENCRYPTED_CHARS) { "Verschlüsselte Sammelliste ist zu groß." }
        val bytes = Base64.decode(value, Base64.NO_WRAP)
        require(bytes.size in (IV_BYTES + TAG_BYTES)..(ParcelBatchCodec.MAX_PAYLOAD_BYTES + IV_BYTES + TAG_BYTES)) {
            "Verschlüsselte Sammelliste ist beschädigt."
        }
        val iv = bytes.copyOfRange(0, IV_BYTES)
        val encrypted = bytes.copyOfRange(IV_BYTES, bytes.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), javax.crypto.spec.GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }

    private companion object {
        const val PREFS = "trakuna_parcel_batch_v1"
        const val KEY_ENCRYPTED = "batch_aes_gcm_v1"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "de.trakuna.app.parcel_batch.aes.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BYTES = 16
        const val MAX_ENCRYPTED_CHARS = 1_400_000
    }
}
