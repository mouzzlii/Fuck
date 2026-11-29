package de.trakuna.app

import java.net.URI
import java.net.URLDecoder

/** Strict barcode/QR parsing only. It never selects a carrier or performs tracking. */
object ParcelCodeRules {
    fun extract(raw: String, maxInputChars: Int = 4096): String? {
        if (raw.isEmpty() || raw.length > maxInputChars) return null
        val cleaned = raw.trim()
            .replace(Regex("^(?:\\\\]C[0-9]|\\\\]d[0-9]|\\\\]Q[0-9])"), "")
            .trim()
        if (cleaned.isBlank()) return null

        fun plausible(value: String?): String? =
            value?.let(::normalize)?.takeIf(::isValid)
        fun unique(values: List<String>): String? =
            values.distinctBy { it.uppercase() }.singleOrNull()

        val isHttpUrl = cleaned.startsWith("http://", true) || cleaned.startsWith("https://", true)
        val hasUrlScheme = Regex("^[A-Za-z][A-Za-z0-9+.-]*://").containsMatchIn(cleaned)
        if (hasUrlScheme && !isHttpUrl) return null

        if (isHttpUrl) {
            val uri = runCatching { URI(cleaned) }.getOrNull() ?: return null
            if (uri.scheme?.lowercase() !in setOf("http", "https") || uri.host.isNullOrBlank() || uri.rawUserInfo != null) return null
            val acceptedKeys = setOf(
                "trackingnumber", "tracking_number", "tracking", "trackid", "shipment",
                "shipmentid", "shipment_id", "consignment", "consignmentnumber",
                "parcel", "parcelnumber", "barcode", "piececode", "sendungsnummer", "snr", "id"
            )
            val queryCandidates = mutableListOf<String>()
            for (part in uri.rawQuery.orEmpty().split("&")) {
                if (part.isBlank()) continue
                val key = part.substringBefore("=", "")
                val value = part.substringAfter("=", "")
                val decodedKey = runCatching { URLDecoder.decode(key, "UTF-8") }.getOrNull() ?: continue
                if (decodedKey.lowercase() !in acceptedKeys) continue
                val decodedValue = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrNull() ?: continue
                val candidate = plausible(decodedValue) ?: continue
                if (decodedKey.equals("id", ignoreCase = true) && !hasKnownStructure(candidate)) continue
                queryCandidates += candidate
            }
            if (queryCandidates.isNotEmpty()) return unique(queryCandidates)
            val pathCandidates = uri.path.orEmpty().split("/")
                .filter { it.isNotBlank() }
                .mapNotNull(::plausible)
                .filter(::hasKnownStructure)
            return unique(pathCandidates)
        }

        val compact = plausible(cleaned)
        val embeddedKnown = Regex("(?i)(?<![A-Z0-9])(?:1Z[A-Z0-9]{16}|[A-Z]{2}[0-9]{9}AT|(?:JVGL|JJD)[A-Z0-9]{8,26})(?![A-Z0-9])")
            .findAll(cleaned).map { it.value }.toList()
        if (compact != null && embeddedKnown.any { !it.equals(compact, ignoreCase = true) }) return null
        if (compact != null && (!cleaned.any(Char::isWhitespace) || hasKnownStructure(compact))) return compact

        val candidates = buildList {
            addAll(Regex("(?i)(?<![A-Z0-9])1Z[A-Z0-9]{16}(?![A-Z0-9])").findAll(cleaned).map { it.value }.toList())
            addAll(Regex("(?i)(?<![A-Z0-9])[A-Z]{2}[0-9]{9}AT(?![A-Z0-9])").findAll(cleaned).map { it.value }.toList())
            addAll(Regex("(?i)(?<![A-Z0-9])(?:JVGL|JJD)[A-Z0-9]{8,26}(?![A-Z0-9])").findAll(cleaned).map { it.value }.toList())
        }.mapNotNull(::plausible)
        return unique(candidates)
    }

    fun normalize(raw: String): String = raw.trim().replace(Regex("\\\\s+"), "")

    fun isValid(value: String): Boolean = value.length in 6..40 &&
        value.any { it in '0'..'9' } &&
        value.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '-' }

    private fun hasKnownStructure(raw: String): Boolean {
        val value = normalize(raw).uppercase()
        return Regex("^1Z[A-Z0-9]{16}$").matches(value) ||
            Regex("^[A-Z]{2}[0-9]{9}AT$").matches(value) ||
            Regex("^(?:JVGL|JJD)[A-Z0-9]{8,26}$").matches(value)
    }
}
