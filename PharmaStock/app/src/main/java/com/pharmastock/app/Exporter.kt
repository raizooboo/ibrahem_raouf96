package com.pharmastock.app

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object Exporter {
    private val head = listOf("Active ingredient", "Company", "Expiry", "Quantity")
    private fun rows(items: List<Item>) = items.map { listOf(it.name, it.company, it.expiry, it.quantity.toString()) }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** Minimal real .xlsx (zip of XML), no heavy libraries needed. */
    fun xlsx(ctx: Context, items: List<Item>): File {
        val f = File(dir(ctx), "inventory.xlsx")
        fun cell(ref: String, v: String, num: Boolean) =
            if (num) "<c r=\"$ref\"><v>$v</v></c>" else "<c r=\"$ref\" t=\"inlineStr\"><is><t>${esc(v)}</t></is></c>"
        val sheet = StringBuilder("""<?xml version="1.0" encoding="UTF-8"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        (listOf(head) + rows(items)).forEachIndexed { r, row ->
            sheet.append("<row r=\"${r + 1}\">")
            row.forEachIndexed { c, v -> sheet.append(cell("${'A' + c}${r + 1}", v, r > 0 && c == 3)) }
            sheet.append("</row>")
        }
        sheet.append("</sheetData></worksheet>")
        ZipOutputStream(f.outputStream()).use { z ->
            fun put(n: String, s: String) { z.putNextEntry(ZipEntry(n)); z.write(s.toByteArray()); z.closeEntry() }
            put("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>""")
            put("_rels/.rels", """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""")
            put("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Inventory" sheetId="1" r:id="rId1"/></sheets></workbook>""")
            put("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""")
            put("xl/worksheets/sheet1.xml", sheet.toString())
        }
        return f
    }

    fun pdf(ctx: Context, items: List<Item>): File {
        val f = File(dir(ctx), "inventory.pdf")
        val doc = PdfDocument()
        val p = Paint().apply { textSize = 11f }
        val bold = Paint(p).apply { isFakeBoldText = true }
        val xs = floatArrayOf(30f, 230f, 400f, 490f)
        var page: PdfDocument.Page? = null
        var y = 0f; var n = 0
        fun newPage() {
            page?.let { doc.finishPage(it) }
            page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, ++n).create())
            y = 50f
            head.forEachIndexed { i, h -> page!!.canvas.drawText(h, xs[i], y, bold) }
            y += 20f
        }
        newPage()
        rows(items).forEach { r ->
            if (y > 800f) newPage()
            r.forEachIndexed { i, v -> page!!.canvas.drawText(v.take(if (i < 2) 28 else 12), xs[i], y, p) }
            y += 18f
        }
        page?.let { doc.finishPage(it) }
        f.outputStream().use { doc.writeTo(it) }
        doc.close()
        return f
    }

    private fun dir(ctx: Context) = File(ctx.cacheDir, "exports").apply { mkdirs() }

    fun share(ctx: Context, f: File, mime: String) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = mime; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, "Export inventory"))
    }
}
