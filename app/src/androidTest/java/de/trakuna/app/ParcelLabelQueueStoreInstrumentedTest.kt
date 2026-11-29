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

        val secondSource = File(context.cacheDir, "test-label-source-hermes.pdf")
        FileOutputStream(secondSource).use {
            it.write("%PDF-1.4\\n1 0 obj\\n<< /Type /Catalog >>\\nendobj\\n%%EOF".toByteArray(Charsets.US_ASCII))
        }
        val withSecondPartner = firstStore.add("Hermes", "Hermes-Testetikett.pdf", secondSource, secondSource.name).getOrThrow()
        assertEquals(2, withSecondPartner.size)
        assertEquals(listOf("GLS", "Hermes"), withSecondPartner.map { it.partner })

        val entry = withSecondPartner.first()
        val secondEntry = withSecondPartner.last()
        val rawMetadata = prefs.getString("queue_aes_gcm_v1", "").orEmpty()
        assertFalse(rawMetadata.contains("GLS-Testetikett.pdf"))
        assertFalse(rawMetadata.contains("Hermes-Testetikett.pdf"))
        val encryptedFile = File(context.filesDir, "trakuna_label_queue/" + entry.fileName)
        val secondEncryptedFile = File(context.filesDir, "trakuna_label_queue/" + secondEntry.fileName)
        assertTrue(encryptedFile.isFile)
        assertTrue(secondEncryptedFile.isFile)
        assertFalse(String(encryptedFile.readBytes(), Charsets.ISO_8859_1).contains("%PDF-"))
        assertFalse(String(secondEncryptedFile.readBytes(), Charsets.ISO_8859_1).contains("%PDF-"))

        val secondStore = ParcelLabelQueueStore(context)
        assertEquals(withSecondPartner, secondStore.load().getOrThrow())
        val parcel = ParcelEntry("parcel-1", "Z4EIOR5P", "GLS", 1L)
        val assigned = secondStore.assignParcel(entry, parcel).getOrThrow()
        assertEquals("parcel-1", assigned.first { it.id == entry.id }.parcelEntryId)
        assertEquals(null, assigned.first { it.id == secondEntry.id }.parcelEntryId)
        assertTrue(secondStore.assignParcel(entry, parcel.copy(carrier = "Hermes")).isFailure)

        val reopenedStore = ParcelLabelQueueStore(context)
        val persisted = reopenedStore.load().getOrThrow()
        assertEquals("parcel-1", persisted.first { it.id == entry.id }.parcelEntryId)
        assertEquals(2, persisted.size)
        val printable = reopenedStore.decryptToCache(persisted.first { it.id == entry.id }).getOrThrow()
        assertTrue(printable.readBytes().copyOfRange(0, 5).contentEquals("%PDF-".toByteArray(Charsets.US_ASCII)))
        val afterFirstRemoval = secondStore.remove(entry).getOrThrow()
        assertEquals(listOf(secondEntry.id), afterFirstRemoval.map { it.id })
        assertFalse(encryptedFile.exists())
        assertTrue(secondEncryptedFile.isFile)
        assertEquals(0, secondStore.remove(secondEntry).getOrThrow().size)
        assertFalse(secondEncryptedFile.exists())
        source.delete()
        secondSource.delete()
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
