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
    @Test
    fun strictQrParserUsesExplicitParcelCodeParametersAndRejectsAmbiguousCandidates() {
        assertEquals("Z4EIOR5P", ParcelCodeRules.extract("https://example.test/track?trackingNumber=Z4EIOR5P"))
        assertEquals(null, ParcelCodeRules.extract("https://example.test/track?id=12345678"))
        assertEquals(null, ParcelCodeRules.extract("https://example.test/track?trackingNumber=Z4EIOR5P&tracking=31220879741"))
    }

    @Test
    fun parserRejectsUnsupportedSchemesControlCharactersAndUnicodeLookalikes() {
        assertEquals(null, ParcelCodeRules.extract("javascript://example.test/1Z9999999999999999"))
        assertEquals(null, ParcelCodeRules.extract("ABC\u0000DEF123"))
        assertEquals(null, ParcelCodeRules.extract("1Z99999999999999О"))
    }

    @Test
    fun parserExtractsOnlyCompleteRecognizedCodesFromLabelText() {
        assertEquals("1Z9999999999999999", ParcelCodeRules.extract("Paketnummer: 1Z9999999999999999"))
        assertEquals(null, ParcelCodeRules.extract("prefixprefixprefix1Z9999999999999999suffixsuffixsuffix"))
    }

    @Test
    fun plainAlphanumericParcelCodeWithDigitsIsAcceptedWithoutCarrierGuessing() {
        assertEquals("Z4EIOR5P", ParcelCodeRules.extract("Z4EIOR5P"))
    }

    @Test
    fun extractsAllPreviouslyReportedTrackingSamplesWithoutGuessingCarrier() {
        assertEquals("Z4EIOR5P", ParcelCodeRules.extract("]C1Z4EIOR5P"))
        assertEquals("31220879741", ParcelCodeRules.extract("31220879741"))
        assertEquals("1041606105947440140304", ParcelCodeRules.extract("1041606105947440140304"))
        assertEquals("8721335813708", ParcelCodeRules.extract("8721335813708"))
    }

    @Test
    fun codecPreservesOriginalScannerValueAlongsideNormalizedCode() {
        val entry = ParcelEntry("raw-scan-1", "Z4EIOR5P", "GLS", 1234L, "]C1Z4EIOR5P")
        val restored = ParcelBatchCodec.decode(ParcelBatchCodec.encode(listOf(entry))).single()
        assertEquals("Z4EIOR5P", restored.code)
        assertEquals("]C1Z4EIOR5P", restored.rawCode)
    }

    @Test
    fun codecReadsPreviousFourFieldBatchRows() {
        val legacy = listOf("legacy-id", "Z4EIOR5P", "GLS", "1234")
            .joinToString("|") { java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(it.toByteArray(Charsets.UTF_8)) }
        val restored = ParcelBatchCodec.decode(legacy).single()
        assertEquals("Z4EIOR5P", restored.code)
        assertEquals("Z4EIOR5P", restored.rawCode)
    }
}
