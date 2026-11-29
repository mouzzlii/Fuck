package de.trakuna.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

/**
 * Durable, app-private queue for partner-returned labels.
 * Files are kept until an employee explicitly removes the matching queue entry.
 */
data class PartnerLabelEntry(
    val id: String,
    val fileName: String,
    val displayName: String,
    val carrier: String? = null,
    val parcelEntryId: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

object PartnerLabelQueueRules {
    const val MAX_ITEMS = 100

    fun validate(entries: List<PartnerLabelEntry>) {
        require(entries.size <= MAX_ITEMS) { "Die Etikettenwarteschlange ist voll." }
        require(entries.map { it.id }.distinct().size == entries.size) { "Doppelte Etiketten-ID." }
        require(entries.map { it.fileName }.distinct().size == entries.size) { "Doppelte Etikettendatei." }
        entries.forEach { entry ->
            require(entry.id.isNotBlank() && entry.id.length <= 64) { "Ungültige Etiketten-ID." }
            require(entry.fileName.matches(Regex("[a-f0-9-]{36}\\.pdf"))) { "Ungültiger Etikettendateiname." }
            require(entry.displayName.isNotBlank() && entry.displayName.length <= 120) { "Ungültiger Etikettenname." }
            require(entry.carrier == null || entry.carrier in ParcelBatchRules.providers) { "Unbekannter Paketpartner." }
            require(entry.createdAt > 0L) { "Ungültiger Etikettenzeitpunkt." }
        }
    }
}

/** App-private durable metadata + app-private label files. No parcel codes are written to logs. */
class PartnerLabelQueueStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val directory = File(appContext.filesDir, DIRECTORY).apply { mkdirs() }

    @Synchronized
    fun load(): Result<List<PartnerLabelEntry>> = runCatching {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return@runCatching emptyList()
        val array = JSONArray(raw)
        val entries = (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            PartnerLabelEntry(
                id = item.getString("id"),
                fileName = item.getString("file"),
                displayName = item.getString("name"),
                carrier = item.optString("carrier").takeIf { it.isNotBlank() },
                parcelEntryId = item.optString("parcelId").takeIf { it.isNotBlank() },
                createdAt = item.getLong("createdAt")
            )
        }
        PartnerLabelQueueRules.validate(entries)
        entries.forEach { entry ->
            check(fileFor(entry).isFile && fileFor(entry).length() > 0L) {
                "Eine gespeicherte Etikettendatei fehlt. Die Warteschlange bleibt unverändert."
            }
        }
        entries
    }

    @Synchronized
    fun add(source: File, displayName: String): Result<List<PartnerLabelEntry>> = runCatching {
        val current = load().getOrThrow()
        require(current.size < PartnerLabelQueueRules.MAX_ITEMS) { "Die Etikettenwarteschlange ist voll." }
        require(source.isFile && source.length() in 1L..20L * 1024L * 1024L) { "Etikettendatei ist ungültig oder zu groß." }
        val id = UUID.randomUUID().toString()
        val destinationName = "$id.pdf"
        val temporary = File(directory, "$id.tmp")
        val destination = File(directory, destinationName)
        try {
            FileInputStream(source).use { input ->
                FileOutputStream(temporary).use { output ->
                    input.copyTo(output)
                    output.fd.sync()
                }
            }
            check(temporary.renameTo(destination)) { "Etikettendatei konnte nicht dauerhaft gespeichert werden." }
            val safeName = displayName.take(120).ifBlank { "Partneretikett.pdf" }
            val next = current + PartnerLabelEntry(id, destinationName, safeName)
            PartnerLabelQueueRules.validate(next)
            persist(next)
            next
        } catch (error: Exception) {
            temporary.delete()
            destination.delete()
            throw error
        }
    }

    @Synchronized
    fun update(entry: PartnerLabelEntry, allEntries: List<PartnerLabelEntry>): Result<List<PartnerLabelEntry>> = runCatching {
        val current = load().getOrThrow()
        require(current.any { it.id == entry.id }) { "Etikett ist nicht mehr in der Warteschlange." }
        val next = current.map { if (it.id == entry.id) entry else it }
        PartnerLabelQueueRules.validate(next)
        persist(next)
        next
    }

    @Synchronized
    fun remove(id: String): Result<List<PartnerLabelEntry>> = runCatching {
        val current = load().getOrThrow()
        val target = current.firstOrNull { it.id == id } ?: return@runCatching current
        val next = current.filterNot { it.id == id }
        persist(next)
        fileFor(target).delete()
        next
    }

    fun fileFor(entry: PartnerLabelEntry): File = File(directory, entry.fileName)

    private fun persist(entries: List<PartnerLabelEntry>) {
        PartnerLabelQueueRules.validate(entries)
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(JSONObject().apply {
                put("id", entry.id)
                put("file", entry.fileName)
                put("name", entry.displayName)
                put("carrier", entry.carrier.orEmpty())
                put("parcelId", entry.parcelEntryId.orEmpty())
                put("createdAt", entry.createdAt)
            })
        }
        check(prefs.edit().putString(KEY_ENTRIES, array.toString()).commit()) {
            "Etikettenwarteschlange konnte nicht dauerhaft gespeichert werden."
        }
    }

    private companion object {
        const val PREFS = "trakuna_partner_label_queue_v1"
        const val KEY_ENTRIES = "entries"
        const val DIRECTORY = "partner-label-queue"
    }
}
