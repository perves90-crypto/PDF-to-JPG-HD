package com.perves.pdftojpg

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

data class ScanHistoryEntry(
    val serial: String, val date: String, val pageCount: Int, val mode: String,
    val resolution: String, val pdfFile: String, val imageFiles: List<String>
)

class DocumentScanStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("document_scan_history", Context.MODE_PRIVATE)
    private val scanDir = File(context.filesDir, "scans").apply { mkdirs() }

    fun saveSession(pageUris: List<android.net.Uri>, mode: String, resolution: Int, sourcePdf: android.net.Uri?): ScanHistoryEntry {
        val number = prefs.getInt("next_serial", 1)
        val serial = "Scan-%04d".format(number)
        val date = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
        val outputNames = mutableListOf<String>()
        val pdfFileName = "${serial}_A4.pdf"
        val pdfFile = File(scanDir, pdfFileName)
        val pdf = PdfDocument()
        try {
            pageUris.forEachIndexed { index, uri ->
                val source = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    ?: throw IllegalStateException("Cannot read scanned page ${index + 1}")
                val width = if (resolution >= 8) 4960 else 2480
                val height = if (resolution >= 8) 7016 else 3508
                val config = if (resolution >= 8) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
                val enhanced = Bitmap.createBitmap(width, height, config)
                val canvas = Canvas(enhanced)
                canvas.drawColor(Color.WHITE)
                val scale = min(width.toFloat() / source.width, height.toFloat() / source.height)
                val drawWidth = source.width * scale
                val drawHeight = source.height * scale
                val dst = RectF((width - drawWidth) / 2f, (height - drawHeight) / 2f, (width + drawWidth) / 2f, (height + drawHeight) / 2f)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
                val matrix = android.graphics.ColorMatrix()
                if (mode == "TYPED") {
                    matrix.setSaturation(0f)
                    val contrast = 1.22f
                    val translate = 128f * (1f - contrast)
                    val contrastMatrix = android.graphics.ColorMatrix(floatArrayOf(
                        contrast,0f,0f,0f,translate, 0f,contrast,0f,0f,translate,
                        0f,0f,contrast,0f,translate, 0f,0f,0f,1f,0f
                    ))
                    matrix.postConcat(contrastMatrix)
                } else matrix.setSaturation(0.12f)
                paint.colorFilter = android.graphics.ColorMatrixColorFilter(matrix)
                canvas.drawBitmap(source, null, dst, paint)
                source.recycle()
                val imageName = "${serial}_page_%02d.jpg".format(index + 1)
                val internalImage = File(scanDir, imageName)
                FileOutputStream(internalImage).use { enhanced.compress(Bitmap.CompressFormat.JPEG, 98, it) }
                saveImageToGallery(enhanced, imageName)
                outputNames.add(imageName)
                val pageInfo = PdfDocument.PageInfo.Builder(595, 842, index + 1).create()
                val page = pdf.startPage(pageInfo)
                page.canvas.drawBitmap(enhanced, null, RectF(0f, 0f, 595f, 842f), Paint(Paint.FILTER_BITMAP_FLAG))
                pdf.finishPage(page)
                enhanced.recycle()
            }
            FileOutputStream(pdfFile).use { pdf.writeTo(it) }
        } finally { pdf.close() }
        savePdfToDownloads(pdfFile, pdfFileName)
        val entry = ScanHistoryEntry(serial, date, pageUris.size, mode, "${resolution}X HD", pdfFileName, outputNames)
        val history = JSONArray(prefs.getString("history", "[]"))
        history.put(entry.toJson())
        prefs.edit().putInt("next_serial", number + 1).putString("history", history.toString()).apply()
        return entry
    }

    fun getHistory(): List<ScanHistoryEntry> {
        val array = JSONArray(prefs.getString("history", "[]"))
        return (0 until array.length()).mapNotNull { try { array.getJSONObject(it).toEntry() } catch (_: Exception) { null } }.reversed()
    }

    fun delete(entry: ScanHistoryEntry) {
        File(scanDir, entry.pdfFile).delete()
        entry.imageFiles.forEach { File(scanDir, it).delete() }
        val old = JSONArray(prefs.getString("history", "[]")); val updated = JSONArray()
        for (i in 0 until old.length()) {
            val item = old.getJSONObject(i)
            if (item.optString("serial") != entry.serial) updated.put(item)
        }
        prefs.edit().putString("history", updated.toString()).apply()
    }

    fun openPdf(entry: ScanHistoryEntry) {
        val file = File(scanDir, entry.pdfFile)
        if (!file.exists()) return
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val intent = Intent(Intent.ACTION_VIEW).apply { setDataAndType(uri, "application/pdf"); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        context.startActivity(Intent.createChooser(intent, "Open scanned PDF").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun sharePdf(entry: ScanHistoryEntry) {
        val file = File(scanDir, entry.pdfFile)
        if (!file.exists()) return
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val intent = Intent(Intent.ACTION_SEND).apply { type = "application/pdf"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        context.startActivity(Intent.createChooser(intent, "Share ${entry.serial}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun saveImageToGallery(bitmap: Bitmap, name: String) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name); put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/PDF to JPG HD/Scans")
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
        context.contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 98, it) }
    }

    private fun savePdfToDownloads(file: File, name: String) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PDF to JPG HD/Scans")
        }
        val collection = if (Build.VERSION.SDK_INT >= 29) MediaStore.Downloads.EXTERNAL_CONTENT_URI else MediaStore.Files.getContentUri("external")
        val uri = context.contentResolver.insert(collection, values) ?: return
        context.contentResolver.openOutputStream(uri)?.use { output -> file.inputStream().use { it.copyTo(output) } }
    }

    private fun ScanHistoryEntry.toJson() = JSONObject().apply {
        put("serial", serial); put("date", date); put("pageCount", pageCount); put("mode", mode)
        put("resolution", resolution); put("pdfFile", pdfFile); put("imageFiles", JSONArray().apply { imageFiles.forEach { put(it) } })
    }

    private fun JSONObject.toEntry(): ScanHistoryEntry {
        val images = getJSONArray("imageFiles")
        return ScanHistoryEntry(getString("serial"), getString("date"), getInt("pageCount"), getString("mode"),
            getString("resolution"), getString("pdfFile"), (0 until images.length()).map { images.getString(it) })
    }
}
