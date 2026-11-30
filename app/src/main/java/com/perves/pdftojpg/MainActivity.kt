package com.perves.pdftojpg

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.DocumentsContract
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import androidx.documentfile.provider.DocumentFile
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.math.ceil

class MainActivity : ComponentActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val scanStore by lazy { DocumentScanStore(this) }
    private var scannerScale = 4
    private var scannerMode = "TYPED"
    private val scannerLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pages = scanResult?.pages.orEmpty()
            if (pages.isEmpty()) toast("No scanned pages returned") else {
                showScannerProgress("Enhancing and saving ${pages.size} page(s)...")
                val pageUris = pages.map { it.imageUri }
                val sourcePdf = scanResult.pdf?.uri
                worker.execute {
                    try {
                        val saved = scanStore.saveSession(pageUris, scannerMode, scannerScale, sourcePdf)
                        ui.post { showScanHistory(); toast("${saved.serial} saved successfully") }
                    } catch (e: Exception) {
                        ui.post { toast("Could not save scan: ${e.message ?: "Unknown error"}"); showScannerPage() }
                    }
                }
            }
        } else if (result.resultCode == RESULT_CANCELED) showScannerPage()
    }
    private val ui = Handler(Looper.getMainLooper())
    private var pdfUri: Uri? = null
    private var folderUri: Uri? = null
    private lateinit var pdfInfo: TextView
    private lateinit var folderInfo: TextView
    private lateinit var pageRange: EditText
    private lateinit var quality: Spinner
    private lateinit var progress: ProgressBar
    private lateinit var status: TextView
    private lateinit var convert: Button
    private lateinit var openFolderButton: Button
    private var excelUri: Uri? = null
    private lateinit var excelInfo: TextView
    private lateinit var sheetContainer: LinearLayout
    private lateinit var excelMode: Spinner
    private val selectedSheets = linkedSetOf<Int>()

    private val pdfPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pdfUri = uri
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            pdfInfo.text = "PDF selected: ${uri.lastPathSegment ?: "document"}"
            readPageCount(uri)
        }
    }
    private val excelPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            excelUri = uri
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            excelInfo.text = "Reading workbook sheets..."
            sheetContainer.removeAllViews()
            selectedSheets.clear()
            worker.execute {
                try {
                    val names = ExcelJpgConverter.sheetNames(contentResolver, uri)
                    ui.post {
                        excelInfo.text = "Excel selected • ${names.size} sheets • Select the sheets to convert"
                        names.forEachIndexed { index, name ->
                            val check = CheckBox(this).apply {
                                text = name
                                setTextColor(Color.WHITE)
                                buttonTintList = android.content.res.ColorStateList.valueOf(Color.rgb(201,162,39))
                                setPadding(4, 4, 4, 4)
                                isChecked = false
                                setOnCheckedChangeListener { _, checked ->
                                    if (checked) selectedSheets.add(index) else selectedSheets.remove(index)
                                }
                            }
                            sheetContainer.addView(check)
                        }
                    }
                } catch (e: Exception) {
                    ui.post { excelInfo.text = "Excel error: ${e.message}" }
                }
            }
        }
    }
    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            folderUri = uri
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) {}
            folderInfo.text = "Output folder selected"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
    }

    private lateinit var pageRoot: LinearLayout

    private fun buildScreen() {
        showHome()
    }

    private fun basePage(title: String, subtitle: String): LinearLayout {
        val scroll = ScrollView(this)
        pageRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 18, 20, 26)
            setBackgroundColor(Color.rgb(12, 17, 31))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 4, 0, 16)
        }
        val back = TextView(this).apply {
            text = "‹"
            textSize = 36f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 0, 18, 0)
            setOnClickListener { showHome() }
        }
        header.addView(back)
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(label(title, 22f, Color.WHITE))
        titles.addView(label(subtitle, 12f, Color.rgb(180, 194, 218)))
        header.addView(titles)
        pageRoot.addView(header)
        scroll.addView(pageRoot)
        setContentView(scroll)
        return pageRoot
    }

    private fun showHome() {
        val root = basePage("PDF to JPG HD", "SMART CONVERTER  •  HD QUALITY")
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(18, 24, 18, 24)
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(36, 49, 78), Color.rgb(17, 25, 45), Color.rgb(91, 61, 12))
            ).apply { cornerRadius = 28f; setStroke(2, Color.rgb(224, 170, 39)) }
            elevation = 12f
        }
        hero.addView(label("CONVERT  •  SAVE  •  SHARE", 12f, Color.rgb(255, 211, 91), Gravity.CENTER))
        hero.addView(label("Your files.\nBeautifully converted.", 25f, Color.WHITE, Gravity.CENTER))
        hero.addView(label("High-resolution JPG images in a few taps", 13f, Color.rgb(220, 228, 242), Gravity.CENTER))
        root.addView(hero, LinearLayout.LayoutParams(-1, -2))
        root.addView(space(22))
        root.addView(label("CHOOSE A CONVERTER", 13f, Color.rgb(255, 204, 65)))
        root.addView(space(10))
        root.addView(homeCard("📕", "PDF  to  JPG", "Convert pages • Select page range • HD / Full HD / Ultra HD", intArrayOf(Color.rgb(244, 76, 66), Color.rgb(166, 25, 35))) { showPdfPage() })
        root.addView(space(14))
        root.addView(homeCard("📊", "EXCEL  to  JPG", "Choose sheets • Short JPG • Long JPG", intArrayOf(Color.rgb(23, 184, 119), Color.rgb(10, 105, 83))) { showExcelPage() })
        root.addView(space(20))
        root.addView(homeCard("📷", "HD DOCUMENT SCANNER", "Auto document detection • A4 PDF • 4X / 8X HD • Scan history", intArrayOf(Color.rgb(39, 61, 94), Color.rgb(105, 75, 20))) { showScannerPage() })
        root.addView(space(20))
        val footer = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        footer.addView(smallHomeCard("⚙", "Settings", "Quality & options") { showPdfPage() }, LinearLayout.LayoutParams(0, -2, 1f))
        footer.addView(View(this), LinearLayout.LayoutParams(10, 1))
        footer.addView(smallHomeCard("✦", "About App", "PDF to JPG HD") {
            android.app.AlertDialog.Builder(this).setTitle("PDF to JPG HD")
                .setMessage("Convert PDF pages and Excel sheets into high-quality JPG images.")
                .setPositiveButton("OK", null).show()
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(footer)
        root.addView(space(18))
        root.addView(label("FAST  •  SIMPLE  •  HIGH QUALITY", 11f, Color.rgb(165, 180, 205), Gravity.CENTER))
    }

    private fun homeCard(icon: String, title: String, detail: String, colors: IntArray, action: () -> Unit): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(18, 18, 16, 18)
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, colors
            ).apply { cornerRadius = 24f; setStroke(2, Color.argb(150, 255, 255, 255)) }
            elevation = 14f
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
        val symbol = TextView(this).apply {
            text = icon
            textSize = 38f
            gravity = Gravity.CENTER
            setPadding(0, 0, 14, 0)
        }
        card.addView(symbol)
        val copy = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        copy.addView(label(title, 20f, Color.WHITE))
        copy.addView(label(detail, 12f, Color.rgb(245, 247, 252)))
        card.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(label("›", 34f, Color.WHITE, Gravity.CENTER))
        return card
    }

    private fun smallHomeCard(icon: String, title: String, detail: String, action: () -> Unit): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(10, 16, 10, 16)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(30, 41, 62)); cornerRadius = 20f
                setStroke(1, Color.rgb(78, 98, 130))
            }
            elevation = 7f
            setOnClickListener { action() }
        }
        card.addView(label(icon, 27f, Color.rgb(255, 204, 65), Gravity.CENTER))
        card.addView(label(title, 15f, Color.WHITE, Gravity.CENTER))
        card.addView(label(detail, 10f, Color.rgb(185, 199, 220), Gravity.CENTER))
        return card
    }


    private fun showScannerPage() {
        val root = basePage("HD Document Scanner", "AUTO EDGE DETECTION • A4 • HIGH DEFINITION")
        root.addView(label("Automatic document detection, perspective correction, rotation and document cleaning powered by Google ML Kit.", 13f, Color.WHITE))
        root.addView(space(10))
        root.addView(label("TEXT ENHANCEMENT", 14f, Color.rgb(255, 204, 65)))
        val mode = Spinner(this)
        mode.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("Typed text • crisp black & white", "Handwritten • preserve strokes in grayscale"))
        mode.setSelection(if (scannerMode == "TYPED") 0 else 1)
        mode.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                scannerMode = if (position == 0) "TYPED" else "HANDWRITTEN"
            }
        }
        root.addView(mode)
        root.addView(space(10))
        root.addView(label("OUTPUT RESOLUTION", 14f, Color.rgb(255, 204, 65)))
        val resolution = Spinner(this)
        resolution.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("4X HD • A4 300 DPI", "8X HD • A4 600 DPI"))
        resolution.setSelection(if (scannerScale == 4) 0 else 1)
        resolution.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                scannerScale = if (position == 0) 4 else 8
            }
        }
        root.addView(resolution)
        root.addView(space(16))
        root.addView(actionButton("📷  START CAMERA SCAN") { startDocumentScan() })
        root.addView(space(8))
        root.addView(label("The scanner detects page edges and corrects perspective. Use its on-screen shutter for manual capture, or let auto detection capture the page.", 11f, Color.rgb(185, 199, 220)))
        root.addView(space(18))
        root.addView(actionButton("📚  VIEW SCAN DASHBOARD") { showScanHistory() })
        root.addView(space(10))
        root.addView(label("Each scan is saved in the app and copied to Pictures / PDF to JPG HD / Scans and Downloads / PDF to JPG HD / Scans.", 12f, Color.rgb(185, 199, 220)))
    }

    private fun startDocumentScan() {
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(false)
            .setPageLimit(100)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG, GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        val scanner = GmsDocumentScanning.getClient(options)
        toast("Opening scanner. First use may download scanner components.")
        scanner.getStartScanIntent(this)
            .addOnSuccessListener { sender -> scannerLauncher.launch(IntentSenderRequest.Builder(sender).build()) }
            .addOnFailureListener { error -> toast("Scanner unavailable: ${error.localizedMessage ?: "Check Google Play services"}") }
    }

    private fun showScannerProgress(message: String) {
        val root = basePage("Saving Scan", "PLEASE WAIT")
        root.addView(ProgressBar(this).apply { isIndeterminate = true })
        root.addView(label(message, 14f, Color.WHITE, Gravity.CENTER))
    }

    private fun showScanHistory() {
        val root = basePage("Scan Dashboard", "SAVED DOCUMENTS • SERIAL ORDER")
        root.addView(actionButton("＋  NEW SCAN") { showScannerPage() })
        root.addView(space(12))
        val entries = scanStore.getHistory()
        root.addView(label("TOTAL SCANS: ${entries.size}", 14f, Color.rgb(255, 204, 65)))
        if (entries.isEmpty()) root.addView(label("No scans saved yet. Start your first camera scan.", 14f, Color.WHITE))
        entries.forEach { entry ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(14, 12, 14, 12)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.rgb(28, 40, 62)); cornerRadius = 16f; setStroke(1, Color.rgb(89, 108, 140))
                }
            }
            card.addView(label(entry.serial, 17f, Color.rgb(255, 204, 65)))
            card.addView(label("${entry.date} • ${entry.pageCount} page(s)", 12f, Color.WHITE))
            card.addView(label("${entry.mode} • ${entry.resolution} • A4 PDF + JPG", 11f, Color.rgb(185, 199, 220)))
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(actionButton("OPEN PDF") { scanStore.openPdf(entry) }, LinearLayout.LayoutParams(0, -2, 1f))
            actions.addView(actionButton("SHARE") { scanStore.sharePdf(entry) }, LinearLayout.LayoutParams(0, -2, 1f))
            actions.addView(actionButton("DELETE") {
                android.app.AlertDialog.Builder(this@MainActivity).setTitle("Delete ${entry.serial}?")
                    .setMessage("This removes the saved app copy. Gallery copies are not deleted.")
                    .setNegativeButton("Cancel", null).setPositiveButton("Delete") { _, _ -> scanStore.delete(entry); showScanHistory() }.show()
            }, LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(actions); root.addView(card); root.addView(space(10))
        }
    }

    private fun showPdfPage() {
        val root = basePage("PDF to JPG", "SELECT FILE • PAGES • QUALITY")
        root.addView(actionButton("📂  Select PDF File") { pdfPicker.launch(arrayOf("application/pdf")) })
        pdfInfo = label("No PDF selected", 13f, Color.WHITE)
        root.addView(pdfInfo)
        root.addView(space(12))
        root.addView(actionButton("📁  Select JPG Output Folder") { folderPicker.launch(null) })
        folderInfo = label("No output folder selected", 13f, Color.WHITE)
        root.addView(folderInfo)
        root.addView(space(18))
        root.addView(label("Pages to convert", 16f, Color.rgb(255, 204, 65)))
        pageRange = EditText(this).apply {
            hint = "Blank = all pages; e.g. 1-29,30,100"
            setHintTextColor(Color.rgb(165, 180, 205))
            setTextColor(Color.WHITE); textSize = 14f; isSingleLine = true
            setPadding(14, 12, 14, 12)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(30, 41, 62)); cornerRadius = 14f
                setStroke(1, Color.rgb(82, 105, 143))
            }
        }
        root.addView(pageRange, LinearLayout.LayoutParams(-1, -2))
        root.addView(label("Use commas for individual pages and hyphens for ranges.", 12f, Color.rgb(185, 199, 220)))
        root.addView(space(14))
        root.addView(label("Image quality", 16f, Color.rgb(255, 204, 65)))
        quality = Spinner(this)
        quality.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            listOf("HD (2x)", "Full HD (3x) - Recommended", "Ultra HD (4x)"))
        root.addView(quality)
        root.addView(space(18))
        convert = actionButton("✨  START PDF CONVERSION") { beginConversion() }
        root.addView(convert)
        addProgressAndStatus(root)
    }

    private fun showExcelPage() {
        val root = basePage("Excel to JPG", "SELECT WORKBOOK • SHEETS • LAYOUT")
        root.addView(actionButton("📂  Select Excel File (.xls / .xlsx)") {
            excelPicker.launch(arrayOf("application/vnd.ms-excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream"))
        })
        excelInfo = label("No Excel file selected", 13f, Color.WHITE)
        root.addView(excelInfo)
        root.addView(space(12))
        root.addView(actionButton("📁  Select JPG Output Folder") { folderPicker.launch(null) })
        folderInfo = label(if (folderUri == null) "No output folder selected" else "Output folder selected", 13f, Color.WHITE)
        root.addView(folderInfo)
        root.addView(space(14))
        root.addView(label("Choose sheets (none selected automatically)", 15f, Color.rgb(255, 204, 65)))
        val sheetActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        sheetActions.addView(actionButton("Select All") {
            for (i in 0 until sheetContainer.childCount) (sheetContainer.getChildAt(i) as? CheckBox)?.isChecked = true
        }, LinearLayout.LayoutParams(0, -2, 1f))
        sheetActions.addView(actionButton("Clear") {
            for (i in 0 until sheetContainer.childCount) (sheetContainer.getChildAt(i) as? CheckBox)?.isChecked = false
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(sheetActions)
        sheetContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(10, 8, 10, 8)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(25, 36, 56)); cornerRadius = 16f
            }
        }
        root.addView(sheetContainer)
        root.addView(space(14))
        root.addView(label("JPG layout", 15f, Color.rgb(255, 204, 65)))
        excelMode = Spinner(this)
        excelMode.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            listOf("SHORT JPG • Split into separate pages", "LONG JPG • Entire sheet in one long image"))
        root.addView(excelMode)
        root.addView(space(14))
        root.addView(label("Image quality", 15f, Color.rgb(255, 204, 65)))
        quality = Spinner(this)
        quality.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            listOf("HD (2x)", "Full HD (3x) - Recommended", "Ultra HD (4x)"))
        root.addView(quality)
        root.addView(space(18))
        convert = actionButton("✨  CONVERT SELECTED SHEETS") { beginExcelConversion() }
        root.addView(convert)
        addProgressAndStatus(root)
    }

    private fun addProgressAndStatus(root: LinearLayout) {
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; visibility = View.GONE
        }
        root.addView(progress, LinearLayout.LayoutParams(-1, 16))
        status = label("Ready", 14f, Color.rgb(255, 204, 65), Gravity.CENTER)
        root.addView(status)
        openFolderButton = actionButton("📂  OPEN SAVED FOLDER") { openOutputFolder() }.apply { visibility = View.GONE }
        root.addView(openFolderButton)
        root.addView(space(10))
        root.addView(label("Large files and Ultra HD images may need extra time and storage.", 12f, Color.rgb(185, 199, 220)))
    }

    private fun readPageCount(uri: Uri) {
        worker.execute {
            try {
                val fd = contentResolver.openFileDescriptor(uri, "r") ?: throw IOException("Cannot open PDF")
                val renderer = PdfRenderer(fd)
                val count = renderer.pageCount
                renderer.close()
                fd.close()
                ui.post { pdfInfo.text = "PDF selected • $count pages" }
            } catch (e: Exception) {
                ui.post { status.text = "PDF error: ${e.message}" }
            }
        }
    }

    private fun beginConversion() {
        val source = pdfUri
        val target = folderUri
        if (source == null) { toast("Select a PDF first"); return }
        if (target == null) { toast("Select an output folder first"); return }
        val scale = when (quality.selectedItemPosition) { 0 -> 2f; 2 -> 4f; else -> 3f }
        val range = pageRange.text.toString().trim()
        convert.isEnabled = false
        openFolderButton.visibility = View.GONE
        progress.visibility = View.VISIBLE
        progress.progress = 0
        status.text = "Starting..."
        worker.execute {
            try {
                val fd = contentResolver.openFileDescriptor(source, "r") ?: throw IOException("Cannot open PDF")
                val renderer = PdfRenderer(fd)
                val pages = parsePages(range, renderer.pageCount)
                val folder = DocumentFile.fromTreeUri(this, target) ?: throw IOException("Output folder unavailable")
                var completed = 0
                for (index in pages) {
                    val page = renderer.openPage(index)
                    val bitmap = Bitmap.createBitmap(
                        ceil(page.width * scale).toInt().coerceAtLeast(1),
                        ceil(page.height * scale).toInt().coerceAtLeast(1),
                        Bitmap.Config.ARGB_8888
                    )
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    val name = "page_%04d.jpg".format(index + 1)
                    val output = folder.createFile("image/jpeg", name) ?: throw IOException("Cannot create $name")
                    contentResolver.openOutputStream(output.uri, "w").use { stream ->
                        if (stream == null || !bitmap.compress(Bitmap.CompressFormat.JPEG, 100, stream)) {
                            throw IOException("Could not write $name")
                        }
                    }
                    bitmap.recycle()
                    completed++
                    val percent = completed * 100 / pages.size
                    ui.post {
                        progress.progress = percent
                        status.text = "Converted $completed / ${pages.size} pages ($percent%)"
                    }
                }
                renderer.close()
                fd.close()
                ui.post {
                    status.text = "SUCCESS • 100% • $completed JPG images saved."
                    openFolderButton.visibility = View.VISIBLE
                    convert.isEnabled = true
                    toast("Conversion complete")
                }
            } catch (e: Exception) {
                ui.post {
                    status.text = "Error: ${e.message ?: "Unknown error"}"
                    convert.isEnabled = true
                }
            }
        }
    }


    private fun beginExcelConversion() {
        val source = excelUri
        val target = folderUri
        if (source == null) { toast("Select an Excel file first"); return }
        if (target == null) { toast("Select an output folder first"); return }
        val chosen = selectedSheets.toList().sorted()
        if (chosen.isEmpty()) { toast("Select at least one sheet"); return }
        val longMode = excelMode.selectedItemPosition == 1
        val scale = when (quality.selectedItemPosition) { 0 -> 2f; 2 -> 4f; else -> 3f }
        convert.isEnabled = false
        openFolderButton.visibility = View.GONE
        progress.visibility = View.VISIBLE
        progress.progress = 0
        status.text = "Preparing Excel conversion..."
        worker.execute {
            try {
                val folder = DocumentFile.fromTreeUri(this, target) ?: throw IOException("Output folder unavailable")
                val count = ExcelJpgConverter.convert(contentResolver, source, folder, chosen, longMode, scale) { done, total, file ->
                    val percent = if (total == 0) 100 else done * 100 / total
                    ui.post {
                        progress.progress = percent
                        status.text = "Saved $file • $done / $total ($percent%)"
                    }
                }
                ui.post {
                    status.text = "SUCCESS • 100% • $count JPG images saved."
                    openFolderButton.visibility = View.VISIBLE
                    convert.isEnabled = true
                    toast("Excel conversion complete")
                }
            } catch (e: Exception) {
                ui.post {
                    status.text = "Excel error: ${e.message ?: "Unknown error"}"
                    convert.isEnabled = true
                }
            }
        }
    }

    private fun openOutputFolder() {
        val tree = folderUri ?: run {
            toast("Output folder is not selected")
            return
        }
        try {
            val documentId = DocumentsContract.getTreeDocumentId(tree)
            val folderDocumentUri = DocumentsContract.buildDocumentUriUsingTree(tree, documentId)
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(folderDocumentUri, DocumentsContract.Document.MIME_TYPE_DIR)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            startActivity(viewIntent)
        } catch (_: Exception) {
            try {
                val pickerIntent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                    if (android.os.Build.VERSION.SDK_INT >= 26) {
                        putExtra(DocumentsContract.EXTRA_INITIAL_URI, tree)
                    }
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                }
                startActivity(pickerIntent)
            } catch (e: Exception) {
                toast("Could not open folder: ${e.message ?: "No file manager available"}")
            }
        }
    }

    private fun parsePages(value: String, total: Int): List<Int> {
        if (value.isBlank()) return (0 until total).toList()
        val selected = sortedSetOf<Int>()
        value.split(",").forEach { token ->
            val part = token.trim()
            if (part.contains("-")) {
                val ends = part.split("-")
                require(ends.size == 2) { "Invalid range: $part" }
                val first = ends[0].trim().toInt()
                val last = ends[1].trim().toInt()
                require(first >= 1 && last >= first && last <= total) { "Page numbers must be 1-$total" }
                for (n in first..last) selected.add(n - 1)
            } else {
                val n = part.toInt()
                require(n in 1..total) { "Page numbers must be 1-$total" }
                selected.add(n - 1)
            }
        }
        require(selected.isNotEmpty()) { "Select at least one page" }
        return selected.toList()
    }

    private fun actionButton(caption: String, action: () -> Unit) = Button(this).apply {
        text = caption
        isAllCaps = false
        textSize = 15f
        setTypeface(null, android.graphics.Typeface.BOLD)
        setTextColor(Color.rgb(20, 27, 42))
        background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Color.rgb(255, 218, 105), Color.rgb(255, 178, 35))
        ).apply { cornerRadius = 18f; setStroke(1, Color.rgb(255, 235, 170)) }
        elevation = 7f
        setPadding(14, 10, 14, 10)
        setOnClickListener { action() }
    }

    private fun label(value: String, size: Float, color: Int, gravityValue: Int = Gravity.START) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = gravityValue
            setPadding(2, 7, 2, 7)
        }

    private fun space(height: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, height)
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
