package de.trakuna.app

import java.util.UUID

/**
 * Pure V2 domain model for one temporary multi-parcel scan session.
 *
 * This model deliberately does not perform carrier actions or persist data.
 * Persistence, UI confirmation and partner handoff are separate layers.
 */
enum class CarrierAssignmentSource {
    DISTINCTIVE_FORMAT_HINT,
    MANUAL
}

data class ScanBatchEntry(
    val id: String,
    /** Original scanner/manual input retained for review; bounded before storage. */
    val originalScan: String,
    val trackingNumber: String,
    val carrier: String? = null,
    val assignmentSource: CarrierAssignmentSource? = null
)

data class ScanBatchSession(
    val entries: List<ScanBatchEntry> = emptyList(),
    /** Only an explicit confirmation of the current unchanged list sets this flag. */
    val confirmed: Boolean = false
)

sealed class ScanBatchResult {
    data class Added(val session: ScanBatchSession, val entry: ScanBatchEntry) : ScanBatchResult()
    data class Duplicate(val session: ScanBatchSession, val existing: ScanBatchEntry) : ScanBatchResult()
    data class Updated(val session: ScanBatchSession, val entry: ScanBatchEntry) : ScanBatchResult()
    data class Rejected(val session: ScanBatchSession, val reason: String) : ScanBatchResult()
}

object ScanBatchRules {
    const val MAX_ENTRIES = 200
    const val MAX_RAW_SCAN_CHARS = 4096

    private val supportedCarriers = listOf(
        "DPD", "GLS", "Hermes", "UPS", "Österreichische Post",
        "DHL Paket", "FedEx", "LogoiX"
    ).associateBy { it.lowercase(java.util.Locale.ROOT) }

    fun add(session: ScanBatchSession, rawScan: String): ScanBatchResult {
        if (rawScan.isBlank() || rawScan.length > MAX_RAW_SCAN_CHARS) {
            return ScanBatchResult.Rejected(session, "Scaninhalt fehlt oder überschreitet das zulässige Limit.")
        }
        val number = ShipmentRules.extractTrackingNumber(rawScan)
            ?: ShipmentRules.normalizeTrackingNumber(rawScan)
                .takeIf(ShipmentRules::isValidTrackingNumber)
            ?: return ScanBatchResult.Rejected(session, "Keine gültige Sendungsnummer erkannt.")

        val duplicate = session.entries.firstOrNull {
            it.trackingNumber.equals(number, ignoreCase = true)
        }
        if (duplicate != null) return ScanBatchResult.Duplicate(session, duplicate)
        if (session.entries.size >= MAX_ENTRIES) {
            return ScanBatchResult.Rejected(session, "Sammelliste ist voll. Bitte zuerst die Liste prüfen.")
        }

        val hintedCarrier = ShipmentRules.identifyCarrier(number)
        val entry = ScanBatchEntry(
            id = UUID.randomUUID().toString(),
            originalScan = rawScan,
            trackingNumber = number,
            carrier = hintedCarrier,
            assignmentSource = if (hintedCarrier == null) null else CarrierAssignmentSource.DISTINCTIVE_FORMAT_HINT
        )
        return ScanBatchResult.Added(
            session.copy(entries = session.entries + entry, confirmed = false),
            entry
        )
    }

    fun assignCarrier(
        session: ScanBatchSession,
        entryId: String,
        rawCarrier: String
    ): ScanBatchResult {
        val normalized = ShipmentRules.normalizeCarrierLabel(rawCarrier)
        val carrier = supportedCarriers[normalized.lowercase(java.util.Locale.ROOT)]
        if (carrier == null) {
            return ScanBatchResult.Rejected(session, "Paketdienst ist nicht in der unterstützten Carrier-Liste.")
        }
        val index = session.entries.indexOfFirst { it.id == entryId }
        if (index < 0) return ScanBatchResult.Rejected(session, "Paket wurde in der Sammelliste nicht gefunden.")

        val updated = session.entries[index].copy(
            carrier = carrier,
            assignmentSource = CarrierAssignmentSource.MANUAL
        )
        val entries = session.entries.toMutableList().apply { set(index, updated) }
        return ScanBatchResult.Updated(session.copy(entries = entries, confirmed = false), updated)
    }

    fun remove(session: ScanBatchSession, entryId: String): ScanBatchSession =
        session.copy(entries = session.entries.filterNot { it.id == entryId }, confirmed = false)

    fun canConfirm(session: ScanBatchSession): Boolean =
        session.entries.isNotEmpty() && session.entries.all {
            ShipmentRules.isValidTrackingNumber(it.trackingNumber) &&
                !it.carrier.isNullOrBlank() &&
                it.carrier?.lowercase(java.util.Locale.ROOT) in supportedCarriers.keys &&
                it.assignmentSource != null
        }

    /** Returns null unless every entry is valid and has an explicit or distinctive carrier assignment. */
    fun confirm(session: ScanBatchSession): ScanBatchSession? =
        if (canConfirm(session)) session.copy(confirmed = true) else null

    /** Carrier grouping is unavailable until the operator confirms the complete list. */
    fun confirmedGroups(session: ScanBatchSession): Map<String, List<ScanBatchEntry>>? {
        if (!session.confirmed || !canConfirm(session)) return null
        return session.entries.groupBy { requireNotNull(it.carrier) }
    }
}
