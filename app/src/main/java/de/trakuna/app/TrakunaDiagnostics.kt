package de.trakuna.app

import android.content.Context
import java.io.File

/** Local, bounded diagnostics only. Never records parcel codes, names, portal URLs or label contents. */
object TrakunaDiagnostics {
    private const val FILE_NAME = "trakuna-diagnostics.log"
    private const val ROTATED_NAME = "trakuna-diagnostics.previous.log"
    private const val MAX_BYTES = 64 * 1024L

    @Synchronized
    fun record(context: Context, event: String, error: Throwable? = null) {
        runCatching {
            val safeEvent = event.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(48).ifBlank { "unknown" }
            val errorType = error?.javaClass?.simpleName?.filter { it.isLetterOrDigit() }?.take(48) ?: "none"
            val line = "${System.currentTimeMillis()}|$safeEvent|$errorType\n"
            val file = File(context.applicationContext.filesDir, FILE_NAME)
            if (file.exists() && file.length() + line.toByteArray(Charsets.UTF_8).size > MAX_BYTES) {
                val rotated = File(context.applicationContext.filesDir, ROTATED_NAME)
                rotated.delete()
                if (!file.renameTo(rotated)) file.writeText("")
            }
            file.appendText(line, Charsets.UTF_8)
        }
    }
}
