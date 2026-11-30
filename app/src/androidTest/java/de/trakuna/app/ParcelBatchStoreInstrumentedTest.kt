package de.trakuna.app

import android.content.Context
import java.io.File
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ParcelBatchStoreInstrumentedTest {
    @Test
    fun batchPersistsEncryptedAcrossStoreInstancesAndCanBeCleared() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("trakuna_parcel_batch_v1", Context.MODE_PRIVATE)
            .edit().clear().commit()

        val entries = listOf(
            ParcelEntry("test-id-1", "Z4EIOR5P", "GLS", 1L),
            ParcelEntry("test-id-2", "1041606105947440140304", "Hermes", 2L)
        )
        val firstStore = ParcelBatchStore(context)
        assertTrue(firstStore.save(entries).isSuccess)

        val rawValues = context.getSharedPreferences("trakuna_parcel_batch_v1", Context.MODE_PRIVATE).all.values
        assertTrue(rawValues.isNotEmpty())
        assertFalse(rawValues.any { it.toString().contains("Z4EIOR5P") })
        assertFalse(rawValues.any { it.toString().contains("1041606105947440140304") })

        val secondStore = ParcelBatchStore(context)
        assertEquals(entries, secondStore.load().getOrThrow())
        assertTrue(secondStore.clear().isSuccess)
        assertTrue(secondStore.load().getOrThrow().isEmpty())
    }
    @Test
    fun damagedEncryptedBatchIsReportedAndNeverReplacedWithAnEmptyList() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("trakuna_parcel_batch_v1", Context.MODE_PRIVATE)
        prefs.edit().putString("batch_aes_gcm_v1", "damaged-cache-value").commit()

        val result = ParcelBatchStore(context).load()

        assertTrue(result.isFailure)
        assertEquals("damaged-cache-value", prefs.getString("batch_aes_gcm_v1", null))
    }

    @Test
    fun saveAndClearNeverOverwriteOrDeleteAnUnreadableEncryptedBatch() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("trakuna_parcel_batch_v1", Context.MODE_PRIVATE)
        val damaged = "damaged-cache-value"
        prefs.edit().putString("batch_aes_gcm_v1", damaged).commit()

        val store = ParcelBatchStore(context)
        val replacement = listOf(ParcelEntry("replacement", "Z4EIOR5P", "GLS", 3L))

        assertTrue(store.save(replacement).isFailure)
        assertTrue(store.clear().isFailure)
        assertEquals(damaged, prefs.getString("batch_aes_gcm_v1", null))
    }

    @Test
    fun diagnosticsAreLocalAndNeverWriteParcelValuesOrExceptionMessages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val log = File(context.filesDir, "trakuna-diagnostics.log")
        log.delete()

        TrakunaDiagnostics.record(context, "scanner_unavailable", IllegalStateException("Z4EIOR5P"))

        val content = log.readText()
        assertTrue(content.contains("scanner_unavailable"))
        assertTrue(content.contains("IllegalStateException"))
        assertFalse(content.contains("Z4EIOR5P"))
        log.delete()
    }

}
