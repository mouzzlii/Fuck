package de.trakuna.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ParcelLabelQueueStoreInstrumentedTest {
    @Test
    fun encryptedLabelQueuePersistsAcrossInstancesAndRemovesOnlyOnRequest() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("trakuna_label_queue_v1", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val source = File(context.cacheDir, "test-label-source.pdf")
        FileOutputStream(source).use { it.write("%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF".toByteArray(Charsets.US_ASCII)) }

        val firstStore = ParcelLabelQueueStore(context)
        val added = firstStore.add("GLS", "GLS-Testetikett.pdf", source, source.name).getOrThrow()
        assertEquals(1, added.size)
        val repeated = firstStore.add("GLS", "GLS-Testetikett.pdf", source, source.name).getOrThrow()
        assertEquals(added, repeated)
        val entry = added.single()
        val rawMetadata = prefs.getString("queue_aes_gcm_v1", "").orEmpty()
        assertFalse(rawMetadata.contains("GLS-Testetikett.pdf"))
        val encryptedFile = File(context.filesDir, "trakuna_label_queue/" + entry.fileName)
        assertTrue(encryptedFile.isFile)
        assertFalse(String(encryptedFile.readBytes(), Charsets.ISO_8859_1).contains("%PDF-"))

        val secondStore = ParcelLabelQueueStore(context)
        assertEquals(added, secondStore.load().getOrThrow())
        val parcel = ParcelEntry("parcel-1", "Z4EIOR5P", "GLS", 1L)
        val assigned = secondStore.assignParcel(entry, parcel).getOrThrow()
        assertEquals("parcel-1", assigned.single().parcelEntryId)
        assertTrue(secondStore.assignParcel(assigned.single(), parcel.copy(carrier = "Hermes")).isFailure)

        val reopenedStore = ParcelLabelQueueStore(context)
        val persisted = reopenedStore.load().getOrThrow()
        assertEquals("parcel-1", persisted.single().parcelEntryId)
        val printable = reopenedStore.decryptToCache(persisted.single()).getOrThrow()
        assertTrue(printable.readBytes().copyOfRange(0, 5).contentEquals("%PDF-".toByteArray(Charsets.US_ASCII)))
        assertEquals(0, secondStore.remove(entry).getOrThrow().size)
        assertFalse(encryptedFile.exists())
        source.delete()
        printable.delete()
    }

    @Test
    fun corruptedQueueMetadataIsReportedAndNotOverwritten() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("trakuna_label_queue_v1", Context.MODE_PRIVATE)
        prefs.edit().putString("queue_aes_gcm_v1", "corrupted-value").commit()
        val result = ParcelLabelQueueStore(context).load()
        assertTrue(result.isFailure)
        assertEquals("corrupted-value", prefs.getString("queue_aes_gcm_v1", null))
    }
}
