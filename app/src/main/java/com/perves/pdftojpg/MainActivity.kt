package com.perves.pdftojpg

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.documentfile.provider.DocumentFile
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.math.ceil

class MainActivity : ComponentActivity() {
    private val worker = Executors.newSingleThreadExecutor()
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

    private fun buildScreen() {
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 26, 22, 22)
            setBackgroundColor(Color.rgb(17, 17, 17))
        }
        val heading = TextView(this).apply {
            text = "PDF to JPG HD"
            textSize = 28f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(201, 162, 39))
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, 12, 0, 4)
        }
        root.addView(heading)
        root.addView(label("PROFESSIONAL PDF CONVERTER • BLACK & GOLD", 12f, Color.LTGRAY, Gravity.CENTER))
        root.addView(space(20))
        root.addView(actionButton("1. Select PDF File") { pdfPicker.launch(arrayOf("application/pdf")) })
        pdfInfo = label("No PDF selected", 13f, Color.WHITE)
        root.addView(pdfInfo)
        root.addView(space(12))
        root.addView(actionButton("2. Select JPG Output Folder") { folderPicker.launch(null) })
        folderInfo = label("No output folder selected", 13f, Color.WHITE)
        root.addView(folderInfo)
        root.addView(space(20))
        root.addView(label("Pages to convert", 16f, Color.rgb(201, 162, 39)))
        pageRange = EditText(this).apply {
            hint = "Blank = all pages; e.g. 1-29,30,100"
            setHintTextColor(Color.LTGRAY)
            setTextColor(Color.WHITE)
            textSize = 14f
            isSingleLine = true
            setPadding(14, 12, 14, 12)
            setBackgroundColor(Color.rgb(42, 42, 42))
        }
        root.addView(pageRange, LinearLayout.LayoutParams(-1, -2))
        root.addView(label("Use commas for individual pages and hyphens for ranges.", 12f, Color.LTGRAY))
        root.addView(space(14))
        root.addView(label("Image quality", 16f, Color.rgb(201, 162, 39)))
        quality = Spinner(this)
        quality.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            listOf("HD (2x)", "Full HD (3x) - Recommended", "Ultra HD (4x)"))
        root.addView(quality)
        root.addView(space(22))
        root.addView(label("EXCEL TO JPG HD", 21f, Color.rgb(201,162,39), Gravity.CENTER))
        root.addView(label("Supports .XLS and .XLSX workbooks", 12f, Color.LTGRAY, Gravity.CENTER))
        root.addView(actionButton("1. Select Excel File (.xls / .xlsx)") { excelPicker.launch(arrayOf("application/vnd.ms-excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream")) })
        excelInfo = label("No Excel file selected", 13f, Color.WHITE)
        root.addView(excelInfo)
        root.addView(label("2. Choose sheets (none selected automatically)", 15f, Color.rgb(201,162,39)))
        val sheetActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        sheetActions.addView(actionButton("Select All") {
            for (i in 0 until sheetContainer.childCount) (sheetContainer.getChildAt(i) as? CheckBox)?.isChecked = true
        }, LinearLayout.LayoutParams(0, -2, 1f))
        sheetActions.addView(actionButton("Clear") {
            for (i in 0 until sheetContainer.childCount) (sheetContainer.getChildAt(i) as? CheckBox)?.isChecked = false
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(sheetActions)
        sheetContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(8, 4, 8, 4) }
        root.addView(sheetContainer)
        root.addView(label("3. JPG layout", 15f, Color.rgb(201,162,39)))
        excelMode = Spinner(this)
        excelMode.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("SHORT JPG • Split into separate pages", "LONG JPG • Entire sheet in one long image"))
        root.addView(excelMode)
        root.addView(actionButton("CONVERT SELECTED EXCEL SHEETS") { beginExcelConversion() })
        root.addView(space(18))
        convert = actionButton("START PDF CONVERSION") { beginConversion() }
        root.addView(convert)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; visibility = View.GONE }
        root.addView(progress, LinearLayout.LayoutParams(-1, 16))
        status = label("Ready", 14f, Color.rgb(201, 162, 39), Gravity.CENTER)
        root.addView(status)
        root.addView(space(12))
        root.addView(label("Pages are rendered one at a time. Very large PDFs and Ultra HD images need extra time and storage.", 12f, Color.LTGRAY))
        scroll.addView(root)
        setContentView(scroll)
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
                    status.text = "Done! $completed JPG images saved."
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
                    status.text = "Excel conversion complete! $count JPG images saved."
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
        setTextColor(Color.rgb(17, 17, 17))
        setBackgroundColor(Color.rgb(201, 162, 39))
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
