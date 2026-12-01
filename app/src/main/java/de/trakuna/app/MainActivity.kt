package de.trakuna.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Forest = Color(0xFF0B3D24)
private val Gold = Color(0xFFD6A53A)
private val ElectricBlue = Color(0xFF397EAE)
private val Night = Color(0xFF050B07)
private val Panel = Color(0xFF0D1C12)
private val TextMain = Color(0xFFF2F3EC)
private val TextMuted = Color(0xFFB4C0B5)
private const val MAX_LABEL_BYTES = 20L * 1024L * 1024L
private const val MAX_IMAGE_PIXELS = 12_000_000L
private const val MAX_PENDING_LABEL_FILES = 20
private const val MAX_PENDING_LABEL_BYTES = 100L * 1024L * 1024L

data class PendingLabelFile(val file: File, val name: String)
private data class LabelImportResult(val files: List<PendingLabelFile>, val failures: Int)
private data class LabelCommitResult(val queue: List<ParcelLabelEntry>, val completed: Int, val error: Throwable?)

@OptIn(ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity() {
    private var pendingLabelFiles by mutableStateOf<List<PendingLabelFile>>(emptyList())
    private var labelQueue by mutableStateOf<List<ParcelLabelEntry>>(emptyList())
    private var labelQueueError by mutableStateOf<String?>(null)
    private var printMessage by mutableStateOf("")
    private var labelImportInProgress by mutableStateOf(false)
    private var labelCommitInProgress by mutableStateOf(false)
    private var printingLabelId by mutableStateOf<String?>(null)
    private var testMode by mutableStateOf(true)
    private lateinit var labelQueueStore: ParcelLabelQueueStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        testMode = getSharedPreferences("trakuna_settings_v2", Context.MODE_PRIVATE).getBoolean("test_mode", true)
        labelQueueStore = ParcelLabelQueueStore(this)
        val loadedQueue = labelQueueStore.load()
        labelQueue = loadedQueue.getOrDefault(emptyList())
        labelQueueError = loadedQueue.exceptionOrNull()?.message
        if (labelQueueError != null) TrakunaDiagnostics.record(this, "label_queue_load_failed")
        // Encrypted queue entries persist in filesDir; only complete, unassigned PDF imports are restored from private cache.
        cacheDir.listFiles()?.filter {
            it.name.startsWith("trakuna-print-") ||
                (it.name.startsWith("partner-label-") && !it.extension.equals("pdf", true))
        }?.forEach { it.delete() }
        val pendingCandidates = cacheDir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("partner-label-") && it.extension.equals("pdf", true) }
            .orEmpty()
        // Restore every valid pending PDF. The 20-file limit applies to a single incoming share,
        // never to recovery: valid files must not be deleted merely because a previous session left many.
        val validPending = pendingCandidates
            .filter { it.length() in 1L..MAX_LABEL_BYTES && runCatching { hasPdfSignature(it) }.getOrDefault(false) }
        val validPendingPaths = validPending.map { it.absolutePath }.toSet()
        pendingCandidates.filterNot { it.absolutePath in validPendingPaths }.forEach { it.delete() }
        pendingLabelFiles = validPending.map { PendingLabelFile(it, it.name) }
        if (pendingLabelFiles.isNotEmpty()) {
            printMessage = pendingLabelFiles.size.toString() + " nicht zugeordnete Etikettdatei(en) aus vorheriger Sitzung wiederhergestellt."
        }
        receivePartnerPrintJob(intent)
        setContent { BatchScanScreen() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receivePartnerPrintJob(intent)
    }

    private fun setTestMode(enabled: Boolean) {
        if (labelImportInProgress || labelCommitInProgress || printingLabelId != null) {
            printMessage = "Bitte den laufenden Etikettenvorgang zuerst abschließen."
            return
        }
        val saved = getSharedPreferences("trakuna_settings_v2", Context.MODE_PRIVATE)
            .edit().putBoolean("test_mode", enabled).commit()
        if (!saved) {
            TrakunaDiagnostics.record(this, "test_mode_persist_failed")
            printMessage = "Einstellung konnte nicht gespeichert werden. Testmodus bleibt unverändert."
            return
        }
        testMode = enabled
        if (enabled) {
            // Do not discard labels already received from a partner when changing modes.
            printMessage = "Testmodus aktiv: keine neuen Partneraktionen oder Druckaufträge. Bereits empfangene Etiketten bleiben erhalten."
        } else {
            printMessage = "Livebetrieb aktiviert. Echte Partneraktionen sind jetzt möglich."
        }
    }

    private fun receivePartnerPrintJob(intent: Intent?) {
        if (intent == null) return
        if (testMode) {
            printMessage = "Testmodus aktiv: echte Partneretiketten werden nicht übernommen oder gedruckt."
            return
        }
        if (labelQueueError != null) {
            printMessage = "Etikettenwarteschlange ist fehlerhaft und wurde geschützt. Keine neuen Dateien werden übernommen."
            return
        }
        if (labelImportInProgress || labelCommitInProgress || pendingLabelFiles.isNotEmpty()) {
            printMessage = "Bitte zuerst den laufenden Etikettenimport abschließen."
            return
        }
        val uris = runCatching { sharedLabelUris(intent) }.getOrElse { error ->
            TrakunaDiagnostics.record(this, "partner_label_share_intent_invalid", error)
            printMessage = "Die geteilten Etiketten konnten nicht gelesen werden."
            return
        }
        if (uris.isEmpty()) return
        if (uris.size > MAX_PENDING_LABEL_FILES) {
            printMessage = "Maximal " + MAX_PENDING_LABEL_FILES + " Etiketten pro Teilen-Vorgang."
            return
        }
        val defaultMime = intent.type
        labelImportInProgress = true
        printMessage = "Etiketten werden geprüft und vorbereitet …"
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { importSharedLabels(uris, defaultMime) }
            labelImportInProgress = false
            if (testMode) {
                result.files.forEach { it.file.delete() }
                printMessage = "Testmodus wurde aktiviert. Der Etikettenimport wurde verworfen."
                return@launch
            }
            pendingLabelFiles = result.files
            printMessage = when {
                result.files.isEmpty() -> "Keine gültigen PDF- oder Bildetiketten empfangen."
                result.failures > 0 -> result.files.size.toString() + " Etikett(e) bereit; " + result.failures + " Datei(en) wurden abgewiesen."
                else -> result.files.size.toString() + " Etikettdatei(en) bereit. Bitte Partnerzuordnung bestätigen."
            }
        }
    }

    private fun importSharedLabels(uris: List<Uri>, defaultMime: String?): LabelImportResult {
        val imported = mutableListOf<PendingLabelFile>()
        var totalBytes = 0L
        var failures = 0
        for (uri in uris) {
            var source: File? = null
            var printable: File? = null
            try {
                val mime = contentResolver.getType(uri) ?: defaultMime.orEmpty()
                val declaredPdf = mime.equals("application/pdf", true) || uri.lastPathSegment.orEmpty().endsWith(".pdf", true)
                val sourceFile = File(cacheDir, "partner-label-" + UUID.randomUUID() + ".part")
                source = sourceFile
                copyBounded(uri, sourceFile)
                require(sourceFile.length() in 1L..MAX_LABEL_BYTES) { "Etikett ist leer oder größer als 20 MB." }
                val isPdf = declaredPdf || hasPdfSignature(sourceFile)
                val printableFile = if (isPdf) {
                    require(hasPdfSignature(sourceFile)) { "Die Datei besitzt keine gültige PDF-Signatur." }
                    val complete = File(cacheDir, "partner-label-" + UUID.randomUUID() + ".pdf")
                    require(sourceFile.renameTo(complete)) { "PDF konnte nicht sicher vorbereitet werden." }
                    complete
                } else {
                    require(mime.startsWith("image/", true) || isDecodableImage(sourceFile)) { "Nur PDF- oder Bildetiketten werden unterstützt." }
                    imageToPdf(sourceFile).also { sourceFile.delete() }
                }
                printable = printableFile
                val nextTotal = totalBytes + printableFile.length()
                require(nextTotal <= MAX_PENDING_LABEL_BYTES) { "Die Etikettenauswahl überschreitet 100 MB." }
                totalBytes = nextTotal
                imported += PendingLabelFile(printableFile, uri.lastPathSegment?.take(80) ?: printableFile.name)
                printable = null
            } catch (error: Exception) {
                TrakunaDiagnostics.record(this, "partner_label_import_failed", error)
                source?.delete()
                printable?.delete()
                failures++
            }
        }
        return LabelImportResult(imported, failures)
    }

    private fun sharedLabelUris(intent: Intent): List<Uri> {
        val clipUris = intent.clipData?.let { clip ->
            (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
        }.orEmpty()
        val shared = when (intent.action) {
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val single = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                listOfNotNull(single ?: clipUris.firstOrNull())
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val multiple = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                multiple + clipUris
            }
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            else -> emptyList()
        }
        return shared.distinctBy { it.toString() }
    }

    private fun commitPendingLabels(partner: String) {
        if (testMode || partner !in ParcelBatchRules.providers || labelQueueError != null || labelCommitInProgress) return
        val pending = pendingLabelFiles
        if (pending.isEmpty()) return
        val currentQueue = labelQueue
        labelCommitInProgress = true
        printMessage = "Etiketten werden verschlüsselt gespeichert …"
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                val loaded = labelQueueStore.load()
                if (loaded.isFailure) {
                    LabelCommitResult(currentQueue, 0, loaded.exceptionOrNull())
                } else {
                    var current = loaded.getOrThrow()
                    var completed = 0
                    var failure: Throwable? = null
                    for (item in pending) {
                        val saved = labelQueueStore.add(partner, item.name, item.file, item.file.name)
                        if (saved.isSuccess) {
                            current = saved.getOrThrow()
                            completed++
                        } else {
                            failure = saved.exceptionOrNull()
                            break
                        }
                    }
                    LabelCommitResult(current, completed, failure)
                }
            }
            labelCommitInProgress = false
            labelQueue = result.queue
            pending.take(result.completed).forEach { it.file.delete() }
            pendingLabelFiles = pending.drop(result.completed)
            if (result.error != null) {
                TrakunaDiagnostics.record(this@MainActivity, "label_queue_add_failed", result.error)
                printMessage = "Etikett konnte nicht sicher gespeichert werden: " + (result.error.message ?: "Speicherfehler")
            } else {
                printMessage = result.completed.toString() + " Etikett(en) verschlüsselt in die Druckwarteschlange übernommen."
            }
        }
    }

    private fun removeLabel(entry: ParcelLabelEntry) {
        val result = labelQueueStore.remove(entry)
        if (result.isSuccess) {
            labelQueue = result.getOrThrow()
            printMessage = "Etikett nach deiner Bestätigung aus der Warteschlange entfernt."
        } else {
            TrakunaDiagnostics.record(this, "label_queue_remove_failed", result.exceptionOrNull())
            printMessage = "Etikett blieb geschützt in der Warteschlange: " + (result.exceptionOrNull()?.message ?: "Fehler")
        }
    }

    private fun copyBounded(uri: Uri, destination: File) {
        val input = contentResolver.openInputStream(uri) ?: error("Datei konnte nicht geöffnet werden.")
        input.use { source ->
            FileOutputStream(destination).use { output ->
                val buffer = ByteArray(8192)
                var total = 0L
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_LABEL_BYTES) { "Etikett überschreitet 20 MB." }
                    output.write(buffer, 0, count)
                }
                output.fd.sync()
            }
        }
    }

    private fun hasPdfSignature(file: File): Boolean = runCatching {
        if (!file.isFile || file.length() < 12L) return@runCatching false
        RandomAccessFile(file, "r").use { input ->
            val header = ByteArray(5)
            input.readFully(header)
            if (!header.contentEquals("%PDF-".toByteArray(Charsets.US_ASCII))) return@use false
            val tailLength = minOf(2048L, input.length()).toInt()
            input.seek(input.length() - tailLength)
            val tail = ByteArray(tailLength)
            input.readFully(tail)
            String(tail, Charsets.ISO_8859_1).contains("%%EOF")
        }
    }.getOrDefault(false)

    private fun isDecodableImage(file: File): Boolean {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        return options.outWidth > 0 && options.outHeight > 0 &&
            options.outWidth.toLong() * options.outHeight.toLong() <= MAX_IMAGE_PIXELS
    }

    private fun imageToPdf(image: File): File {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(image.absolutePath, options)
        require(options.outWidth > 0 && options.outHeight > 0 &&
            options.outWidth.toLong() * options.outHeight.toLong() <= MAX_IMAGE_PIXELS) { "Bild ist ungültig oder zu groß." }
        val bitmap = BitmapFactory.decodeFile(image.absolutePath) ?: error("Bild konnte nicht decodiert werden.")
        val document = PdfDocument()
        try {
            val page = document.startPage(PdfDocument.PageInfo.Builder(bitmap.width, bitmap.height, 1).create())
            page.canvas.drawBitmap(bitmap, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
            document.finishPage(page)
            val temporary = File(cacheDir, "partner-label-${UUID.randomUUID()}.part")
            FileOutputStream(temporary).use { stream ->
                document.writeTo(stream)
                stream.fd.sync()
            }
            val output = File(cacheDir, "partner-label-${UUID.randomUUID()}.pdf")
            require(temporary.renameTo(output)) { "Bildetikett konnte nicht sicher vorbereitet werden." }
            return output
        } finally {
            document.close()
            bitmap.recycle()
        }
    }
    private fun printLabel(entry: ParcelLabelEntry) {
        if (testMode || labelQueueError != null || printingLabelId != null) {
            printMessage = "Druck ist im Testmodus, bei einem Warteschlangenfehler oder während eines Druckvorgangs gesperrt."
            return
        }
        printingLabelId = entry.id
        printMessage = "Etikett wird sicher zum Drucken vorbereitet …"
        lifecycleScope.launch {
            val parcelCheck = withContext(Dispatchers.IO) {
                ParcelBatchStore(applicationContext).load().map { parcels ->
                    parcels.any { it.id == entry.parcelEntryId && it.carrier == entry.partner }
                }
            }
            if (parcelCheck.isFailure || parcelCheck.getOrDefault(false).not()) {
                printingLabelId = null
                printMessage = "Vor dem Druck muss das Etikett einem aktuellen Paket desselben Partners zugeordnet sein. Die Paketliste konnte gegebenenfalls nicht geprüft werden."
                return@launch
            }
            val decrypted = withContext(Dispatchers.IO) { labelQueueStore.decryptToCache(entry) }
            if (decrypted.isFailure) {
                printingLabelId = null
                TrakunaDiagnostics.record(this@MainActivity, "label_decrypt_failed", decrypted.exceptionOrNull())
                printMessage = "Etikett konnte nicht sicher geöffnet werden: " + (decrypted.exceptionOrNull()?.message ?: "Fehler")
                return@launch
            }
            val file = decrypted.getOrThrow()
            try {
                val manager = getSystemService(Context.PRINT_SERVICE) as PrintManager
                val printExecutor = Executors.newSingleThreadExecutor()
                val mainHandler = Handler(Looper.getMainLooper())
                manager.print("TRAKUNA – " + entry.partner + " – " + entry.displayName, object : PrintDocumentAdapter() {
                    override fun onLayout(oldAttributes: PrintAttributes?, newAttributes: PrintAttributes,
                        cancellationSignal: CancellationSignal, callback: LayoutResultCallback, extras: Bundle?) {
                        if (cancellationSignal.isCanceled) { callback.onLayoutCancelled(); return }
                        val info = PrintDocumentInfo.Builder(entry.displayName.take(100))
                            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                            .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN).build()
                        callback.onLayoutFinished(info, true)
                    }
                    override fun onWrite(pages: Array<out PageRange>, destination: ParcelFileDescriptor,
                        cancellationSignal: CancellationSignal, callback: WriteResultCallback) {
                        printExecutor.execute {
                            try {
                                FileInputStream(file).use { input ->
                                    FileOutputStream(destination.fileDescriptor).use { output -> input.copyTo(output) }
                                }
                                mainHandler.post {
                                    if (cancellationSignal.isCanceled) callback.onWriteCancelled()
                                    else callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                                }
                            } catch (error: Exception) {
                                TrakunaDiagnostics.record(this@MainActivity, "print_failed", error)
                                mainHandler.post { callback.onWriteFailed(error.message) }
                            }
                        }
                    }
                    override fun onFinish() {
                        file.delete()
                        printExecutor.shutdown()
                        runOnUiThread { printingLabelId = null }
                        super.onFinish()
                    }
                }, PrintAttributes.Builder().build())
                printMessage = "Druckdialog geöffnet. Das Etikett bleibt in der Warteschlange, bis du den tatsächlichen Ausdruck bestätigst."
            } catch (error: Exception) {
                file.delete()
                printingLabelId = null
                TrakunaDiagnostics.record(this@MainActivity, "print_start_failed", error)
                printMessage = "Druckdialog konnte nicht geöffnet werden: " + (error.message ?: "Fehler")
            }
        }
    }

    @Composable
    private fun BatchScanScreen() {
        val store = remember { ParcelBatchStore(applicationContext) }
        val initialLoad = remember(store) { store.load() }
        var batch by remember { mutableStateOf(initialLoad.getOrDefault(emptyList())) }
        var storageError by remember { mutableStateOf(initialLoad.exceptionOrNull()?.message) }
        var code by remember { mutableStateOf("") }
        var carrier by remember { mutableStateOf("") }
        var menu by remember { mutableStateOf(false) }
        var confirmed by remember { mutableStateOf(false) }
         var handledPartners by remember { mutableStateOf(setOf<String>()) }
         var confirmClearBatch by remember { mutableStateOf(false) }
        var status by remember { mutableStateOf("") }
        var confirmLiveMode by remember { mutableStateOf(false) }
        var pendingLabelPartner by remember { mutableStateOf("") }
        var pendingPartnerMenu by remember { mutableStateOf(false) }
        var confirmRemoveLabel by remember { mutableStateOf<ParcelLabelEntry?>(null) }
        LaunchedEffect(storageError) {
            if (storageError != null) TrakunaDiagnostics.record(this@MainActivity, "batch_cache_load_failed")
        }
        val grouped = ParcelBatchRules.groupByPartner(batch)

        fun persist(next: List<ParcelEntry>): Boolean {
    val saved = store.save(next)
    if (saved.isSuccess) {
        batch = next
        storageError = null
        confirmed = false
        handledPartners = emptySet()
        return true
    }
    TrakunaDiagnostics.record(this@MainActivity, "batch_save_failed", saved.exceptionOrNull())
    status = "Sammelliste konnte nicht sicher gespeichert werden: " + (saved.exceptionOrNull()?.message ?: "unbekannter Fehler")
    return false
}

fun addParcel(raw: String) {
    if (storageError != null) {
        status = "Der verschlüsselte Cache ist fehlerhaft. Vorhandene Daten bleiben geschützt und werden nicht überschrieben."
        return
    }
    val normalized = ParcelBatchRules.normalize(raw).orEmpty()
    if (normalized.isBlank()) {
        TrakunaDiagnostics.record(this@MainActivity, "parcel_code_rejected")
        status = "Kein eindeutig verwendbarer Paketcode erkannt."
        return
    }
    if (carrier !in ParcelBatchRules.providers) { status = "Bitte zuerst den richtigen Paketpartner auswählen."; return }
    if (ParcelBatchRules.alreadyCollected(batch, normalized)) { status = "Dieses Paket ist bereits in der Sammelliste."; return }
    if (batch.size >= ParcelBatchRules.MAX_ITEMS) { status = "Die Sammelliste ist auf " + ParcelBatchRules.MAX_ITEMS + " Pakete begrenzt."; return }
    val next = batch + ParcelEntry(UUID.randomUUID().toString(), normalized, carrier, rawCode = raw.trim().take(200))
    if (persist(next)) {
        code = ""
        status = "Paket zur Sammelliste hinzugefügt."
    }
}

fun partnerUrl(provider: String): String = when (provider) {
            "Österreichische Post" -> "https://plc.post.at/"
            "Hermes" -> "https://www.myhermes.at/geschaeftskunden/uebersicht/"
            "DPD" -> "https://business.dpd.at/"
            "GLS" -> "https://gls-group.com/authenticate?allowed_locales=en-AT%2Cde-AT&locale=de-AT"
            "UPS" -> "https://www.campusship.ups.com/"
            "DHL" -> "https://www.dhl.com/at-de/home/login.html"
            "FedEx" -> "https://www.fedex.com/de-at/shipping-tools/online-shipping.html"
            else -> error("Unbekannter Paketpartner")
        }

        MaterialTheme(colorScheme = darkColorScheme(
            primary = ElectricBlue, onPrimary = Color.White, secondary = Gold, onSecondary = Night,
            tertiary = Forest, background = Night, onBackground = TextMain,
            surface = Panel, onSurface = TextMain, surfaceVariant = Color(0xFF17291C),
            onSurfaceVariant = TextMuted, outline = Color(0xFF35523B)
        )) {
            Surface(Modifier.fillMaxSize(), color = Night) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(painter = painterResource(id = R.drawable.w_signature), contentDescription = "W-Signatur – Original", contentScale = ContentScale.Fit, modifier = Modifier.height(48.dp).fillMaxWidth())
                Text("TRAKUNA", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = ElectricBlue)
                    Text("PAKETE SAMMELN", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Gold)
                    Text("Mehrere Pakete scannen. Gemeinsam prüfen. Mit deiner Bestätigung übergeben.",
                        style = MaterialTheme.typography.bodyMedium)
                    Card(shape = RoundedCornerShape(12.dp)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (testMode) "TESTMODUS AKTIV" else "LIVEBETRIEB",
                                    color = if (testMode) Gold else ElectricBlue, fontWeight = FontWeight.Bold)
                                Text(
                                    if (testMode) "Keine echten Partneraktionen oder Druckaufträge."
                                    else "Echte Geschäftskundenportale und Etikettendruck freigeschaltet.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Switch(checked = testMode, onCheckedChange = { enabled ->
                                if (enabled) {
                                    setTestMode(true)
                                    confirmed = false
                                    handledPartners = emptySet()
                                } else {
                                    confirmLiveMode = true
                                }
                            })
                        }
                    }
                    ExposedDropdownMenuBox(expanded = menu, onExpandedChange = { menu = !menu }) {
                        OutlinedTextField(carrier.ifBlank { "Paketpartner auswählen" }, {}, Modifier.menuAnchor().fillMaxWidth(),
                            readOnly = true, label = { Text("Zugehöriger Paketpartner") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(menu) })
                        ExposedDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            ParcelBatchRules.providers.forEach { p -> DropdownMenuItem(text = { Text(p) },
                                onClick = { carrier = p; menu = false }) }
                        }
                    }
                    Button(onClick = {
                        try {
                            GmsBarcodeScanning.getClient(this@MainActivity).startScan()
                                .addOnSuccessListener { result ->
                                    val productFormat = result.format in setOf(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E)
                                    if (productFormat) {
                                        status = "Produktbarcode erkannt. Bitte das Paketlabel scannen."
                                    } else {
                                        val scanned = result.rawValue.orEmpty()
                                        if (scanned.isNotBlank()) addParcel(scanned) else status = "Kein Barcode gelesen."
                                    }
                                }
                                .addOnFailureListener { error ->
                                    TrakunaDiagnostics.record(this@MainActivity, "scanner_unavailable", error)
                                    status = "Scanner nicht verfügbar. Nummer manuell eingeben."
                                }
                        } catch (error: Exception) {
                            TrakunaDiagnostics.record(this@MainActivity, "scanner_start_failed", error)
                            status = "Scanner nicht verfügbar. Nummer manuell eingeben."
                        }
                    }, enabled = carrier in ParcelBatchRules.providers && storageError == null, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Text("NÄCHSTES PAKET SCANNEN")
                    }
                    OutlinedTextField(code, { code = it }, Modifier.fillMaxWidth(),
                        label = { Text("Paketnummer manuell eingeben") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, capitalization = KeyboardCapitalization.Characters))
                    OutlinedButton(onClick = { addParcel(code) }, enabled = code.isNotBlank() && carrier in ParcelBatchRules.providers && storageError == null,
                        modifier = Modifier.fillMaxWidth()) { Text("MANUELL ZUR LISTE HINZUFÜGEN") }
                    HorizontalDivider(color = Gold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("SAMMELLISTE", fontWeight = FontWeight.Bold, color = Gold)
                        Spacer(Modifier.weight(1f))
                        Text("${batch.size} Pakete", color = ElectricBlue, fontWeight = FontWeight.SemiBold)
                    }
                    if (storageError != null) {
                        Text("ACHTUNG: Der verschlüsselte Sammelcache kann nicht gelesen werden: " + storageError + ". Vorhandene Daten werden nicht als leer behandelt oder überschrieben.",
                            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    } else if (batch.isEmpty()) {
                        Text("Noch keine Pakete gescannt.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(batch, key = { it.id }) { item ->
                                Card(shape = RoundedCornerShape(10.dp)) {
                                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        var itemMenu by remember(item.id) { mutableStateOf(false) }
                                        val hasLinkedLabel = labelQueue.any { it.parcelEntryId == item.id }
                                        Column(Modifier.weight(1f)) {
                                            Text(item.code, fontWeight = FontWeight.SemiBold)
                                            Text(item.carrier, style = MaterialTheme.typography.bodySmall, color = Gold)
                                        }
                                        Box {
                                            TextButton(onClick = { itemMenu = true }, enabled = !hasLinkedLabel) {
                                                Text(if (hasLinkedLabel) "Etikett zugeordnet" else "Partner ändern")
                                            }
                                            DropdownMenu(expanded = itemMenu, onDismissRequest = { itemMenu = false }) {
                                                ParcelBatchRules.providers.forEach { option ->
                                                    DropdownMenuItem(text = { Text(option) }, onClick = {
                                                        persist(batch.map { if (it.id == item.id) it.copy(carrier = option) else it })
                                                        itemMenu = false
                                                    })
                                                }
                                            }
                                        }
                                        TextButton(onClick = {
                                            persist(batch.filterNot { it.id == item.id })
                                        }, enabled = !hasLinkedLabel) { Text(if (hasLinkedLabel) "Etikett zuerst drucken" else "Entfernen") }
                                    }
                                }
                            }
                        }
                        if (!confirmed) {
                            Button(onClick = {
                                confirmed = true
                                handledPartners = emptySet()
                                status = if (testMode) "Sammelliste bestätigt. Die Partnerübergabe wird nur simuliert."
                                    else "Sammelliste bestätigt. Partnergruppen können jetzt einzeln geöffnet werden."
                            }, modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = Color.White)) {
                                Text(if (testMode) "LISTE PRÜFEN & TESTLAUF BESTÄTIGEN" else "LISTE PRÜFEN & ÜBERGABE BESTÄTIGEN")
                            }
                        } else {
                            Text(if (testMode) "BESTÄTIGT – TESTSIMULATION" else "BESTÄTIGT – PARTNERÜBERGABE",
                                fontWeight = FontWeight.Bold, color = Gold)
                            Text(if (testMode) "Die Partnergruppen werden nur simuliert. Keine Paketnummer wird weitergegeben."
                                else "Öffne jede Partnergruppe. Die zugehörigen Paketnummern werden gemeinsam kopiert.",
                                style = MaterialTheme.typography.bodySmall)
                            grouped.forEach { (partner, parcels) ->
                                OutlinedButton(onClick = {
                                    if (testMode) {
                                        status = "TESTMODUS: " + parcels.size + " Paket(e) für " + partner + " simuliert. Keine Nummern kopiert, kein Portal geöffnet."
                                         handledPartners = handledPartners + partner
                                    } else {
                                        val numbers = parcels.joinToString("\n") { it.code }
                                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        clipboard.setPrimaryClip(ClipData.newPlainText("TRAKUNA – $partner", numbers))
                                        status = "${parcels.size} Nummer(n) für $partner kopiert. Partnerportal wird geöffnet."
                                        try {
                                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(partnerUrl(partner))))
                                            handledPartners = handledPartners + partner
                                        }
                                        catch (error: Exception) {
                                            TrakunaDiagnostics.record(this@MainActivity, "partner_portal_open_failed", error)
                                            status = "Portal nicht geöffnet; Nummern bleiben kopiert."
                                        }
                                    }
                                }, modifier = Modifier.fillMaxWidth()) {
                                    Text(if (testMode) "$partner · ${parcels.size} Paket(e) simulieren" else "$partner · ${parcels.size} Paket(e) übergeben")
                                }
                            }
                            OutlinedButton(onClick = { confirmClearBatch = true }, enabled = grouped.keys.all { it in handledPartners } && labelQueue.isEmpty() && pendingLabelFiles.isEmpty() && !labelImportInProgress &&
                                !labelCommitInProgress && labelQueueError == null,
                                modifier = Modifier.fillMaxWidth()) {
                                Text(if (labelQueue.isEmpty() && pendingLabelFiles.isEmpty()) "ABGESCHLOSSENE LISTE LEEREN"
                                    else "ZUERST ALLE ETIKETTEN ABSCHLIESSEN")
                            }
                        }
                    }
                    if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider(color = Gold)
                    Text("ETIKETTENWARTESCHLANGE", fontWeight = FontWeight.SemiBold, color = Gold)
                    if (labelQueueError != null) {
                        Text("Etikettenwarteschlange geschützt: " + labelQueueError + ". Dateien werden nicht überschrieben.",
                            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    } else {
                        if (labelImportInProgress) Text("Etiketten werden geprüft und vorbereitet …", style = MaterialTheme.typography.bodySmall)
                        if (pendingLabelFiles.isNotEmpty()) {
                            Text(if (testMode) pendingLabelFiles.size.toString() + " nicht zugeordnete Etikettdatei(en) warten. Für die Partnerzuordnung Livebetrieb ausdrücklich aktivieren."
                                else pendingLabelFiles.size.toString() + " Etikettdatei(en) warten auf Partnerzuordnung.",
                                style = MaterialTheme.typography.bodySmall, color = Gold)
                        }
                        if (labelQueue.isEmpty()) {
                            if (pendingLabelFiles.isEmpty()) Text("Noch keine Partneretiketten empfangen. PDF/Bild aus dem Partnerprogramm über Teilen an TRAKUNA senden.",
                                style = MaterialTheme.typography.bodySmall)
                        } else {
                        LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(labelQueue, key = { it.id }) { label ->
                                Card(shape = RoundedCornerShape(10.dp)) {
                                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        var parcelMenu by remember(label.id) { mutableStateOf(false) }
                                        val linkedParcel = batch.firstOrNull {
                                            it.id == label.parcelEntryId && it.carrier == label.partner
                                        }
                                        val compatibleParcels = batch.filter { it.carrier == label.partner }
                                        Text(label.partner + " · " + label.displayName, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            linkedParcel?.let { "Zugeordnet: " + it.code } ?: "Noch keinem einzelnen Paket zugeordnet.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (linkedParcel == null) Gold else TextMuted
                                        )
                                        Box {
                                            TextButton(onClick = { parcelMenu = true },
                                                enabled = !testMode && labelQueueError == null && printingLabelId == null && compatibleParcels.isNotEmpty()) {
                                                Text(if (compatibleParcels.isEmpty()) "KEIN PASSENDES PAKET" else "PAKET ZUORDNEN")
                                            }
                                            DropdownMenu(expanded = parcelMenu, onDismissRequest = { parcelMenu = false }) {
                                                DropdownMenuItem(text = { Text("Zuordnung aufheben") }, onClick = {
                                                    val updated = labelQueueStore.assignParcel(label, null)
                                                    if (updated.isSuccess) labelQueue = updated.getOrThrow()
                                                    else printMessage = "Zuordnung konnte nicht gespeichert werden."
                                                    parcelMenu = false
                                                })
                                                compatibleParcels.forEach { parcel ->
                                                    DropdownMenuItem(text = { Text(parcel.code) }, onClick = {
                                                        val updated = labelQueueStore.assignParcel(label, parcel)
                                                        if (updated.isSuccess) {
                                                            labelQueue = updated.getOrThrow()
                                                            printMessage = "Etikett wurde dem ausgewählten Paket zugeordnet."
                                                        } else {
                                                            TrakunaDiagnostics.record(this@MainActivity, "label_parcel_link_failed", updated.exceptionOrNull())
                                                            printMessage = "Paketzuordnung konnte nicht sicher gespeichert werden."
                                                        }
                                                        parcelMenu = false
                                                    })
                                                }
                                            }
                                        }
                                        Text("Verschlüsselt gespeichert. Bleibt bis zu deiner ausdrücklichen Bestätigung erhalten.",
                                            style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                        Button(onClick = { printLabel(label) }, enabled = !testMode && labelQueueError == null &&
                                            linkedParcel != null && printingLabelId == null,
                                            modifier = Modifier.fillMaxWidth()) {
                                            Text(if (printingLabelId == label.id) "DRUCK WIRD VORBEREITET …" else "DRUCKEN")
                                        }
                                        OutlinedButton(onClick = { confirmRemoveLabel = label },
                                            enabled = !testMode && labelQueueError == null && printingLabelId == null,
                                            modifier = Modifier.fillMaxWidth()) { Text("GEDRUCKT BESTÄTIGEN & ENTFERNEN") }
                                    }
                                }
                            }
                        }
                        }
                    }
                    if (testMode) Text("Testmodus aktiv: Etikettenimport und echter Druck sind gesperrt. Vorhandene Warteschlangeneinträge bleiben verschlüsselt erhalten.",
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = {
                        try { startActivity(Intent(Settings.ACTION_PRINT_SETTINGS)) }
                        catch (error: Exception) {
                            TrakunaDiagnostics.record(this@MainActivity, "print_settings_open_failed", error)
                            printMessage = "Druckdienste in Android-Einstellungen verwalten."
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("DRUCKDIENSTE EINRICHTEN") }
                    if (printMessage.isNotBlank()) Text(printMessage, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (confirmLiveMode) {
                AlertDialog(
                    onDismissRequest = { confirmLiveMode = false },
                    title = { Text("Livebetrieb aktivieren?") },
                    text = { Text("Im Livebetrieb öffnet TRAKUNA echte Geschäftskundenportale, kopiert Paketnummern und ermöglicht den Druck echter Partneretiketten. Die aktuelle Sammelliste bleibt erhalten und muss nach dem Wechsel erneut geprüft und bestätigt werden.") },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmed = false
                            handledPartners = emptySet()
                            setTestMode(false)
                            confirmLiveMode = false
                        }) { Text("LIVEBETRIEB AKTIVIEREN") }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmLiveMode = false }) { Text("IM TESTMODUS BLEIBEN") }
                    }
                )
            } else if (pendingLabelFiles.isNotEmpty() && !testMode) {
                AlertDialog(
                    onDismissRequest = { },
                    title = { Text("Partneretiketten zuordnen") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(pendingLabelFiles.size.toString() + " Etikettdatei(en) bereit. Bitte den zugehörigen Partner auswählen.")
                            ExposedDropdownMenuBox(expanded = pendingPartnerMenu, onExpandedChange = { pendingPartnerMenu = !pendingPartnerMenu }) {
                                OutlinedTextField(pendingLabelPartner.ifBlank { "Paketpartner auswählen" }, {}, Modifier.menuAnchor().fillMaxWidth(),
                                    readOnly = true, label = { Text("Etiketten gehören zu") },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(pendingPartnerMenu) })
                                ExposedDropdownMenu(expanded = pendingPartnerMenu, onDismissRequest = { pendingPartnerMenu = false }) {
                                    ParcelBatchRules.providers.forEach { partner ->
                                        DropdownMenuItem(text = { Text(partner) }, onClick = {
                                            pendingLabelPartner = partner
                                            pendingPartnerMenu = false
                                        })
                                    }
                                }
                            }
                            pendingLabelFiles.forEach { Text("• " + it.name, style = MaterialTheme.typography.bodySmall) }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            commitPendingLabels(pendingLabelPartner)
                            if (pendingLabelFiles.isEmpty()) pendingLabelPartner = ""
                        }, enabled = pendingLabelPartner in ParcelBatchRules.providers && labelQueueError == null && !labelCommitInProgress) {
                            Text(if (labelCommitInProgress) "ETIKETTEN WERDEN ÜBERNOMMEN …" else "ETIKETTEN VERSCHLÜSSELT ÜBERNEHMEN")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            pendingLabelFiles.forEach { it.file.delete() }
                            pendingLabelFiles = emptyList()
                            pendingLabelPartner = ""
                            printMessage = "Etikettenimport verworfen."
                        }, enabled = !labelCommitInProgress) { Text("VERWERFEN") }
                    }
                )
            } else if (confirmClearBatch) {
                AlertDialog(
                    onDismissRequest = { confirmClearBatch = false },
                    title = { Text("Sammelliste wirklich leeren?") },
                    text = { Text("Nur fortfahren, wenn du alle Partnergruppen im jeweiligen Geschäftskundenportal vollständig bearbeitet hast. TRAKUNA kann die externe Bearbeitung nicht prüfen. Danach werden die Pakete aus der lokalen Sammelliste entfernt.") },
                    confirmButton = {
                        TextButton(onClick = {
                            if (persist(emptyList())) {
                                status = "Sammelliste geleert."
                                handledPartners = emptySet()
                            }
                            confirmClearBatch = false
                        }) { Text("LISTE LEEREN") }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmClearBatch = false }) { Text("BEHALTEN") }
                    }
                )
            } else if (confirmRemoveLabel != null) {
                val labelToRemove = confirmRemoveLabel!!
                AlertDialog(
                    onDismissRequest = { confirmRemoveLabel = null },
                    title = { Text("Etikett entfernen?") },
                    text = { Text("Nur bestätigen, wenn der physische Ausdruck erfolgt ist oder das Etikett bewusst verworfen werden soll. Die verschlüsselte Datei wird danach entfernt.") },
                    confirmButton = {
                        TextButton(onClick = {
                            removeLabel(labelToRemove)
                            confirmRemoveLabel = null
                        }) { Text("BESTÄTIGEN & ENTFERNEN") }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmRemoveLabel = null }) { Text("BEHALTEN") }
                    }
                )
            }
        }
    }
}