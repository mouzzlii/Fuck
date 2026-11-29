package de.trakuna.app

import org.junit.Assert.*
import org.junit.Test

class ScanBatchTest {
    @Test
    fun acceptsMultipleDifferentPackagesInOneSession() {
        var session = ScanBatchSession()
        val first = ScanBatchRules.add(session, "31220879741") as ScanBatchResult.Added
        session = first.session
        val second = ScanBatchRules.add(session, "1041606105947440140304") as ScanBatchResult.Added

        assertEquals(2, second.session.entries.size)
        assertEquals("31220879741", second.session.entries[0].trackingNumber)
        assertEquals("1041606105947440140304", second.session.entries[1].trackingNumber)
    }

    @Test
    fun duplicateScanDoesNotCreateAnotherEntry() {
        val first = ScanBatchRules.add(ScanBatchSession(), "Z4EIOR5P1234") as ScanBatchResult.Added
        val duplicate = ScanBatchRules.add(first.session, "z4eior5p1234") as ScanBatchResult.Duplicate

        assertEquals(1, duplicate.session.entries.size)
        assertEquals(first.entry.id, duplicate.existing.id)
    }

    @Test
    fun alphanumericGlsExamplesCanBeManuallyAssignedWithoutGuessing() {
        var session = ScanBatchSession()
        val numeric = ScanBatchRules.add(session, "31220879741") as ScanBatchResult.Added
        session = numeric.session
        val alphaNumeric = ScanBatchRules.add(session, "Z4EIOR5P") as ScanBatchResult.Added
        session = alphaNumeric.session

        assertNull(numeric.entry.carrier)
        assertNull(alphaNumeric.entry.carrier)
        assertNull(ScanBatchRules.confirm(session))

        val assigned = ScanBatchRules.assignCarrier(session, numeric.entry.id, "GLS") as ScanBatchResult.Updated
        val assignedSecond = ScanBatchRules.assignCarrier(assigned.session, alphaNumeric.entry.id, "GLS") as ScanBatchResult.Updated
        val confirmed = ScanBatchRules.confirm(assignedSecond.session)

        assertNotNull(confirmed)
        assertEquals("GLS", confirmed!!.entries[0].carrier)
        assertEquals("GLS", confirmed.entries[1].carrier)
    }

    @Test
    fun distinctiveFormatHintCanBeOverriddenManually() {
        val added = ScanBatchRules.add(ScanBatchSession(), "1Z999AA10123456784") as ScanBatchResult.Added
        assertEquals("UPS", added.entry.carrier)
        assertEquals(CarrierAssignmentSource.DISTINCTIVE_FORMAT_HINT, added.entry.assignmentSource)

        val reassigned = ScanBatchRules.assignCarrier(added.session, added.entry.id, "GLS") as ScanBatchResult.Updated
        assertEquals("GLS", reassigned.entry.carrier)
        assertEquals(CarrierAssignmentSource.MANUAL, reassigned.entry.assignmentSource)
    }

    @Test
    fun carrierGroupsAreNotAvailableBeforeWholeListConfirmation() {
        var session = ScanBatchSession()
        val one = ScanBatchRules.add(session, "1041606105947440140304") as ScanBatchResult.Added
        session = one.session
        val two = ScanBatchRules.add(session, "31220879741") as ScanBatchResult.Added
        session = two.session
        session = (ScanBatchRules.assignCarrier(session, one.entry.id, "Hermes") as ScanBatchResult.Updated).session
        session = (ScanBatchRules.assignCarrier(session, two.entry.id, "GLS") as ScanBatchResult.Updated).session

        assertNull(ScanBatchRules.confirmedGroups(session))
        val confirmed = ScanBatchRules.confirm(session)!!
        val groups = ScanBatchRules.confirmedGroups(confirmed)!!

        assertEquals(setOf("Hermes", "GLS"), groups.keys)
        assertEquals(1, groups["Hermes"]!!.size)
        assertEquals(1, groups["GLS"]!!.size)
    }

    @Test
    fun anyListChangeInvalidatesPreviousConfirmation() {
        val added = ScanBatchRules.add(ScanBatchSession(), "1041606105947440140304") as ScanBatchResult.Added
        val assigned = ScanBatchRules.assignCarrier(added.session, added.entry.id, "Hermes") as ScanBatchResult.Updated
        val confirmed = ScanBatchRules.confirm(assigned.session)!!
        assertTrue(confirmed.confirmed)

        val changed = ScanBatchRules.add(confirmed, "31220879741") as ScanBatchResult.Added
        assertFalse(changed.session.confirmed)
        assertNull(ScanBatchRules.confirmedGroups(changed.session))
    }

    @Test
    fun originalScanIsRetainedForOperatorReview() {
        val raw = "  Z4EIOR5P  "
        val added = ScanBatchRules.add(ScanBatchSession(), raw) as ScanBatchResult.Added
        assertEquals(raw, added.entry.originalScan)
        assertEquals("Z4EIOR5P", added.entry.trackingNumber)
    }

    @Test
    fun invalidAndOversizedScansAreRejected() {
        assertTrue(ScanBatchRules.add(ScanBatchSession(), "bad!").let { it is ScanBatchResult.Rejected })
        assertTrue(ScanBatchRules.add(ScanBatchSession(), "x".repeat(ScanBatchRules.MAX_RAW_SCAN_CHARS + 1)).let { it is ScanBatchResult.Rejected })
    }

    @Test
    fun unsupportedManualCarrierIsRejected() {
        val added = ScanBatchRules.add(ScanBatchSession(), "1041606105947440140304") as ScanBatchResult.Added
        val result = ScanBatchRules.assignCarrier(added.session, added.entry.id, "Unknown Carrier")
        assertTrue(result is ScanBatchResult.Rejected)
        assertNull(added.entry.carrier)
    }

    @Test
    fun removingAnEntryInvalidatesConfirmationAndKeepsOtherEntries() {
        var session = ScanBatchSession()
        val one = ScanBatchRules.add(session, "1041606105947440140304") as ScanBatchResult.Added
        session = one.session
        val two = ScanBatchRules.add(session, "31220879741") as ScanBatchResult.Added
        session = two.session
        session = (ScanBatchRules.assignCarrier(session, one.entry.id, "Hermes") as ScanBatchResult.Updated).session
        session = (ScanBatchRules.assignCarrier(session, two.entry.id, "GLS") as ScanBatchResult.Updated).session
        session = ScanBatchRules.confirm(session)!!

        val remaining = ScanBatchRules.remove(session, one.entry.id)
        assertEquals(listOf(two.entry.id), remaining.entries.map { it.id })
        assertFalse(remaining.confirmed)
    }

    @Test
    fun carrierNamesAreCanonicalizedCaseInsensitively() {
        val added = ScanBatchRules.add(ScanBatchSession(), "1041606105947440140304") as ScanBatchResult.Added
        val assigned = ScanBatchRules.assignCarrier(added.session, added.entry.id, "fedex") as ScanBatchResult.Updated
        assertEquals("FedEx", assigned.entry.carrier)
    }

    @Test
    fun duplicateIsDetectedEvenWhenTheBatchHasReachedItsLimit() {
        var session = ScanBatchSession()
        var first: ScanBatchEntry? = null
        repeat(ScanBatchRules.MAX_ENTRIES) { index ->
            val number = (10_000_000_000_000_000_000L + index).toString()
            val result = ScanBatchRules.add(session, number) as ScanBatchResult.Added
            if (index == 0) first = result.entry
            session = result.session
        }
        val duplicate = ScanBatchRules.add(session, requireNotNull(first).trackingNumber)
        assertTrue(duplicate is ScanBatchResult.Duplicate)
        assertEquals(ScanBatchRules.MAX_ENTRIES, duplicate.session.entries.size)
    }
}
