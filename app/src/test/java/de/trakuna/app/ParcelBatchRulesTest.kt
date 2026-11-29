package de.trakuna.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ParcelBatchRulesTest {
    @Test
    fun normalizesGoogleScannerAIMPrefixAndKeepsAlphanumericGLSCode() {
        assertEquals("Z4EIOR5P", ParcelBatchRules.normalize("]C1Z4EIOR5P"))
    }

    @Test
    fun duplicateDetectionIsCaseInsensitiveAcrossWholeBatch() {
        val entries = listOf(ParcelEntry("1", "Z4EIOR5P", "GLS", 1L))
        assertTrue(ParcelBatchRules.alreadyCollected(entries, "z4eior5p"))
        assertFalse(ParcelBatchRules.alreadyCollected(entries, "1041606105947440140304"))
    }

    @Test
    fun parcelsAreGroupedByTheExplicitlySelectedPartner() {
        val entries = listOf(
            ParcelEntry("1", "Z4EIOR5P", "GLS", 1L),
            ParcelEntry("2", "1041606105947440140304", "Hermes", 2L),
            ParcelEntry("3", "31220879741", "GLS", 3L)
        )
        val grouped = ParcelBatchRules.groupByPartner(entries)
        assertEquals(listOf("Z4EIOR5P", "31220879741"), grouped["GLS"]?.map { it.code })
        assertEquals(listOf("1041606105947440140304"), grouped["Hermes"]?.map { it.code })
    }

    @Test
    fun unknownPartnerAndDuplicateCodesAreRejectedBeforePersistence() {
        val invalidPartner = listOf(ParcelEntry("1", "ABC12345", "Unknown", 1L))
        val duplicate = listOf(
            ParcelEntry("1", "ABC12345", "GLS", 1L),
            ParcelEntry("2", "abc12345", "GLS", 2L)
        )
        assertFalse(runCatching { ParcelBatchRules.validate(invalidPartner) }.isSuccess)
        assertFalse(runCatching { ParcelBatchRules.validate(duplicate) }.isSuccess)
    }

    @Test
    fun codecRoundTripsAllPartnersAndDoesNotExposeRawCodesInEncodedText() {
        val entries = ParcelBatchRules.providers.mapIndexed { index, partner ->
            ParcelEntry("id-" + index, "CODE" + index + "123", partner, index + 1L)
        }
        val encoded = ParcelBatchCodec.encode(entries)
        assertFalse(encoded.contains("CODE"))
        assertEquals(entries, ParcelBatchCodec.decode(encoded))
    }

    @Test
    fun codecRejectsCorruptDataInsteadOfReturningAnEmptyBatch() {
        try {
            ParcelBatchCodec.decode("not-a-valid-entry")
            fail("Corrupt batch should be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected: corrupted data must remain distinguishable from an empty batch.
        }
    }
}
