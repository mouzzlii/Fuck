package de.trakuna.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParcelLabelQueueCodecTest {
    @Test
    fun roundTripsMultiplePartnerLabelsWithoutPlainMetadata() {
        val entries = ParcelBatchRules.providers.mapIndexed { index, partner ->
            ParcelLabelEntry("id-$index", partner, "label-$index.pdf", "id-$index.enc", index + 1L,
                if (index == 0) "parcel-$index" else null,
                if (index == 0) "source-$index" else null)
        }
        val encoded = ParcelLabelQueueCodec.encode(entries)
        assertFalse(encoded.contains("label-0.pdf"))
        assertEquals(entries, ParcelLabelQueueCodec.decode(encoded))
    }

    @Test
    fun rejectsMalformedQueueRowsAndTimestamps() {
        assertTrue(runCatching { ParcelLabelQueueCodec.decode("one|two") }.isFailure)
        val fields = listOf("id", "GLS", "label.pdf", "id.enc", "not-a-time", "parcel-1")
            .joinToString("|") { java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(it.toByteArray(Charsets.UTF_8)) }
        assertTrue(runCatching { ParcelLabelQueueCodec.decode(fields) }.isFailure)
    }

    @Test
    fun roundTripsExplicitParcelAssociation() {
        val entry = ParcelLabelEntry(
            id = "label-linked",
            partner = "GLS",
            displayName = "GLS-label.pdf",
            fileName = "label-linked.enc",
            createdAt = 1234L,
            parcelEntryId = "parcel-42"
        )
        assertEquals(listOf(entry), ParcelLabelQueueCodec.decode(ParcelLabelQueueCodec.encode(listOf(entry))))
    }

    @Test
    fun readsLegacyEntriesWithoutParcelAssociation() {
        val legacyFields = listOf("label-legacy", "Hermes", "label.pdf", "label-legacy.enc", "1234")
        val legacy = legacyFields.joinToString("|") {
            java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(it.toByteArray(Charsets.UTF_8))
        }
        val decoded = ParcelLabelQueueCodec.decode(legacy)
        assertEquals(1, decoded.size)
        assertEquals(null, decoded.single().parcelEntryId)
    }
}
