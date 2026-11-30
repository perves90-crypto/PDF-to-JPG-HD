package com.perves.pdftojpg

import android.content.ContentResolver
import android.graphics.*
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.apache.poi.ss.usermodel.*
import org.apache.poi.ss.util.CellRangeAddress
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

object ExcelJpgConverter {
    fun sheetNames(resolver: ContentResolver, uri: Uri): List<String> {
        resolver.openInputStream(uri).use { input ->
            if (input == null) throw IOException("Cannot open Excel file")
            WorkbookFactory.create(input).use { book ->
                return (0 until book.numberOfSheets).map { book.getSheetName(it) }
            }
        }
    }

    fun convert(
        resolver: ContentResolver, uri: Uri, folder: DocumentFile,
        selected: List<Int>, longMode: Boolean, scale: Float,
        progress: (Int, Int, String) -> Unit
    ): Int {
        resolver.openInputStream(uri).use { input ->
            if (input == null) throw IOException("Cannot open Excel file")
            WorkbookFactory.create(input).use { book ->
                val formatter = DataFormatter()
                val evaluator = book.creationHelper.createFormulaEvaluator()
                var done = 0
                val total = selected.sumOf { index ->
                    val s = book.getSheetAt(index)
                    if (longMode) 1 else pageRanges(s).size
                }
                selected.forEach { sheetIndex ->
                    val sheet = book.getSheetAt(sheetIndex)
                    val ranges = if (longMode) listOf(0 to lastRow(sheet)) else pageRanges(sheet)
                    ranges.forEachIndexed { pageNo, range ->
                        val bitmap = drawSheet(sheet, range.first, range.second, scale, formatter, evaluator)
                        val safe = sheet.sheetName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "Sheet" }
                        val name = if (longMode) "${safe}_LONG.jpg" else "${safe}_Page${pageNo + 1}.jpg"
                        val file = folder.createFile("image/jpeg", name) ?: throw IOException("Cannot create $name")
                        resolver.openOutputStream(file.uri, "w").use { out ->
                            if (out == null || !bitmap.compress(Bitmap.CompressFormat.JPEG, 100, out)) throw IOException("Could not save $name")
                        }
                        bitmap.recycle()
                        done++
                        progress(done, total, name)
                    }
                }
                return done
            }
        }
    }

    private fun lastRow(s: Sheet): Int = max(0, s.lastRowNum)
    private fun pageRanges(s: Sheet): List<Pair<Int, Int>> {
        val end = lastRow(s)
        val breaks = s.rowBreaks.map { it.toInt() }.filter { it >= 0 && it <= end }.sorted()
        val points = mutableListOf(0)
        breaks.forEach { if (it + 1 > points.last()) points.add(it + 1) }
        var cursor = points.last()
        while (cursor <= end) { cursor = min(end + 1, cursor + 45); if (cursor <= end) points.add(cursor) }
        return points.mapIndexed { i, start -> start to ((points.getOrNull(i + 1) ?: (end + 1)) - 1) }
            .filter { it.first <= it.second }
    }

    private fun drawSheet(s: Sheet, firstRow: Int, lastRow: Int, scale: Float, formatter: DataFormatter, evaluator: FormulaEvaluator): Bitmap {
        val firstCol = 0
        val lastCol = max(0, (0..max(0, s.lastRowNum)).maxOfOrNull { r -> s.getRow(r)?.lastCellNum?.toInt()?.minus(1) ?: 0 } ?: 0)
        val widths = (firstCol..lastCol).map { c -> max(44f, s.getColumnWidthInPixels(c).coerceAtLeast(44f)) }
        val heights = (firstRow..lastRow).map { r -> max(20f, (s.getRow(r)?.heightInPoints ?: 15f) * 1.333f) }
        val baseW = widths.sum().coerceAtLeast(100f)
        val baseH = heights.sum().coerceAtLeast(40f)
        val factor = min(scale, min(12000f / baseW, 28000f / baseH)).coerceAtLeast(0.35f)
        val w = (baseW * factor).toInt().coerceAtLeast(1)
        val h = (baseH * factor).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val xPos = FloatArray(lastCol + 2)
        for (c in firstCol..lastCol) xPos[c + 1] = xPos[c] + widths[c] * factor
        var y = 0f
        for (r in firstRow..lastRow) {
            val row = s.getRow(r)
            val rh = heights[r - firstRow] * factor
            var x = 0f
            for (c in firstCol..lastCol) {
                val cell = row?.getCell(c)
                val style = cell?.cellStyle
                val fill = style?.let { poiColor(it.fillForegroundColorColor) } ?: Color.WHITE
                paint.color = if (style?.fillPattern == FillPatternType.SOLID_FOREGROUND) fill else Color.WHITE
                canvas.drawRect(x, y, x + widths[c] * factor, y + rh, paint)
                paint.color = Color.rgb(185,185,185); paint.style = Paint.Style.STROKE; paint.strokeWidth = max(0.6f, factor)
                canvas.drawRect(x, y, x + widths[c] * factor, y + rh, paint); paint.style = Paint.Style.FILL
                if (cell != null) {
                    val font = cell.sheet.workbook.getFontAt(style?.fontIndex ?: 0)
                    paint.color = poiColor(font.xssfColor)
                    paint.textSize = max(7f, font.fontHeightInPoints * 1.25f * factor)
                    paint.typeface = Typeface.create(if (font.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT, if (font.italic) Typeface.ITALIC else Typeface.NORMAL)
                    val value = try { formatter.formatCellValue(cell, evaluator) } catch (_: Exception) { formatter.formatCellValue(cell) }
                    val pad = 4f * factor
                    val align = style?.alignment ?: HorizontalAlignment.GENERAL
                    val textWidth = (widths[c] * factor - pad * 2).coerceAtLeast(1f)
                    val lines = wrap(value, paint, textWidth).take(4)
                    val lineHeight = paint.textSize * 1.15f
                    lines.forEachIndexed { li, line ->
                        val tx = when (align) {
                            HorizontalAlignment.CENTER -> x + (widths[c] * factor - paint.measureText(line)) / 2
                            HorizontalAlignment.RIGHT -> x + widths[c] * factor - pad - paint.measureText(line)
                            else -> x + pad
                        }
                        canvas.save()
                        canvas.clipRect(x + 1, y + 1, x + widths[c] * factor - 1, y + rh - 1)
                        canvas.drawText(line, tx, y + min(rh - 2, (li + 1) * lineHeight + 2f * factor), paint)
                        canvas.restore()
                    }
                }
                x += widths[c] * factor
            }
            y += rh
        }
        return bmp
    }

    private fun wrap(text: String, p: Paint, width: Float): List<String> {
        if (text.isEmpty()) return emptyList()
        val out = mutableListOf<String>()
        text.split("\\n").forEach { para ->
            var line = ""
            para.split(Regex("\\s+")).forEach { word ->
                val next = if (line.isEmpty()) word else "$line $word"
                if (line.isNotEmpty() && p.measureText(next) > width) { out.add(line); line = word } else line = next
            }
            if (line.isNotEmpty()) out.add(line)
        }
        return out
    }

    private fun poiColor(color: Color?): Int = try {
        if (color == null) Color.BLACK else Color.rgb(color.rgb[0].toInt() and 255, color.rgb[1].toInt() and 255, color.rgb[2].toInt() and 255)
    } catch (_: Exception) { Color.BLACK }
    private fun poiColor(color: org.apache.poi.xssf.usermodel.XSSFColor?): Int = try {
        val rgb = color?.rgb ?: return Color.BLACK
        Color.rgb(rgb[0].toInt() and 255, rgb[1].toInt() and 255, rgb[2].toInt() and 255)
    } catch (_: Exception) { Color.BLACK }
}
