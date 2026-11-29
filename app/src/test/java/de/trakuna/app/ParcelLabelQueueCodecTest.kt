package de.trakuna.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParcelLabelQueueCodecTest {
    @Test
    fun roundTripsMultiplePartnerLabelsWithoutPlainMetadata() {
        val entries = ParcelBatchRules.providers.mapIndexed { index, partner ->
            ParcelLabelEntry("id-$index", partner, "label-$index.pdf", "id-$index.enc", index + 1L)
        }
        val encoded = ParcelLabelQueueCodec.encode(entries)
        assertFalse(encoded.contains("label-0.pdf"))
        assertEquals(entries, ParcelLabelQueueCodec.decode(encoded))
    }

    @Test
    fun rejectsMalformedQueueRowsAndTimestamps() {
        assertTrue(runCatching { ParcelLabelQueueCodec.decode("one|two") }.isFailure)
        val fields = listOf("id", "GLS", "label.pdf", "id.enc", "not-a-time")
            .joinToString("|") { java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(it.toByteArray(Charsets.UTF_8)) }
        assertTrue(runCatching { ParcelLabelQueueCodec.decode(fields) }.isFailure)
    }
}
