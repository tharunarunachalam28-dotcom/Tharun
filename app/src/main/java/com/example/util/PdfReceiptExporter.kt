package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.model.ShoppingItem
import com.example.model.formatInr
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfReceiptExporter {

    private const val PAGE_WIDTH = 595 // A4 width in points
    private const val PAGE_HEIGHT = 842 // A4 height in points
    private const val MARGIN = 36f

    fun exportToPdfUri(
        context: Context,
        title: String,
        items: List<ShoppingItem>,
        grandTotal: Double,
        budgetLimit: Double?,
        createdAtMillis: Long = System.currentTimeMillis()
    ): Uri {
        val pdfDir = File(context.cacheDir, "pdfs").apply { mkdirs() }
        val fileName = "SmartShopping_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(createdAtMillis))}.pdf"
        val outFile = File(pdfDir, fileName)

        val document = PdfDocument()
        try {
            var pageNumber = 1
            var pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            var page = document.startPage(pageInfo)
            var canvas = page.canvas

            var y = drawHeader(canvas, title, createdAtMillis, pageNumber)
            y = drawTableHeader(canvas, y)

            val rowTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#122118")
                textSize = 10.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val subNotePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#B45309")
                textSize = 8.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
            }
            val dividerPaint = Paint().apply {
                color = Color.parseColor("#DFECE3")
                strokeWidth = 1f
            }

            items.forEachIndexed { index, item ->
                val rowHeight = if (item.needsUserConfirmation) 34f else 24f
                if (y + rowHeight > PAGE_HEIGHT - 120f) {
                    document.finishPage(page)
                    pageNumber += 1
                    pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
                    page = document.startPage(pageInfo)
                    canvas = page.canvas
                    y = drawHeader(canvas, title, createdAtMillis, pageNumber)
                    y = drawTableHeader(canvas, y)
                }

                val nameClipped = if (item.name.length > 34) item.name.take(31) + "..." else item.name
                val mrpLabel = when {
                    item.mrp == null -> "MRP Not Visible"
                    !item.isPriceVerified -> "Unverified (${formatInr(item.mrp)})"
                    else -> formatInr(item.mrp)
                }
                val lineTotalLabel = item.lineTotal?.let { formatInr(it) } ?: "Excluded"

                canvas.drawText("${index + 1}", MARGIN + 4f, y + 15f, rowTextPaint)
                canvas.drawText(nameClipped, MARGIN + 30f, y + 15f, rowTextPaint)
                canvas.drawText(mrpLabel, MARGIN + 270f, y + 15f, rowTextPaint)
                canvas.drawText("${item.quantity}", MARGIN + 395f, y + 15f, rowTextPaint)
                canvas.drawText(lineTotalLabel, MARGIN + 445f, y + 15f, rowTextPaint)

                if (item.needsUserConfirmation) {
                    val statusHint = when {
                        item.mrp == null -> "Pending MRP entry — excluded from Grand Total"
                        !item.isPriceVerified -> "Unverified price — excluded from Grand Total"
                        else -> "Name marked uncertain during AI scan"
                    }
                    canvas.drawText(statusHint, MARGIN + 30f, y + 27f, subNotePaint)
                }

                y += rowHeight
                canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, dividerPaint)
            }

            if (y + 115f > PAGE_HEIGHT - MARGIN) {
                document.finishPage(page)
                pageNumber += 1
                pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
                page = document.startPage(pageInfo)
                canvas = page.canvas
                y = MARGIN + 20f
            }

            drawSummaryFooter(canvas, y + 18f, items, grandTotal, budgetLimit)
            document.finishPage(page)

            FileOutputStream(outFile).use { fos ->
                document.writeTo(fos)
            }
        } finally {
            document.close()
        }

        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
    }

    fun launchSharePdfIntent(context: Context, pdfUri: Uri, title: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, pdfUri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share Shopping Receipt PDF")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    private fun drawHeader(
        canvas: Canvas,
        title: String,
        createdAtMillis: Long,
        pageNumber: Int
    ): Float {
        val bannerPaint = Paint().apply { color = Color.parseColor("#147C4B") }
        canvas.drawRoundRect(
            MARGIN,
            MARGIN,
            PAGE_WIDTH - MARGIN,
            MARGIN + 68f,
            12f,
            12f,
            bannerPaint
        )

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D5F2E0")
            textSize = 10.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val formattedDate = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
            .format(Date(createdAtMillis))

        canvas.drawText("AI Smart Shopping Calculator", MARGIN + 16f, MARGIN + 28f, titlePaint)
        canvas.drawText(
            "$title  •  $formattedDate  •  Page $pageNumber",
            MARGIN + 16f,
            MARGIN + 49f,
            subPaint
        )
        return MARGIN + 86f
    }

    private fun drawTableHeader(canvas: Canvas, startY: Float): Float {
        val headerBg = Paint().apply { color = Color.parseColor("#EAF3EC") }
        canvas.drawRect(MARGIN, startY, PAGE_WIDTH - MARGIN, startY + 24f, headerBg)

        val headerText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#072B19")
            textSize = 10.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("#", MARGIN + 4f, startY + 16f, headerText)
        canvas.drawText("Product Name", MARGIN + 30f, startY + 16f, headerText)
        canvas.drawText("MRP", MARGIN + 270f, startY + 16f, headerText)
        canvas.drawText("Qty", MARGIN + 395f, startY + 16f, headerText)
        canvas.drawText("Total", MARGIN + 445f, startY + 16f, headerText)
        return startY + 28f
    }

    private fun drawSummaryFooter(
        canvas: Canvas,
        startY: Float,
        items: List<ShoppingItem>,
        grandTotal: Double,
        budgetLimit: Double?
    ) {
        val isOverBudget = budgetLimit != null && budgetLimit > 0.0 && grandTotal > budgetLimit
        val boxBg = Paint().apply {
            color = if (isOverBudget) Color.parseColor("#FFEBEE") else Color.parseColor("#D5F2E0")
        }
        canvas.drawRoundRect(
            MARGIN,
            startY,
            PAGE_WIDTH - MARGIN,
            startY + 86f,
            12f,
            12f,
            boxBg
        )

        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#122118")
            textSize = 11f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val totalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isOverBudget) Color.parseColor("#C62828") else Color.parseColor("#072B19")
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        val verifiedCount = items.count { it.isPriceVerified && it.mrp != null }
        val totalUnits = items.sumOf { it.quantity }
        canvas.drawText(
            "Verified Products: $verifiedCount / ${items.size}   •   Total Quantity: $totalUnits",
            MARGIN + 16f,
            startY + 24f,
            metaPaint
        )
        canvas.drawText(
            "Grand Total: ${formatInr(grandTotal)}",
            MARGIN + 16f,
            startY + 52f,
            totalPaint
        )

        if (budgetLimit != null && budgetLimit > 0.0) {
            val budgetMsg = if (isOverBudget) {
                "Budget Limit: ${formatInr(budgetLimit)} (EXCEEDED by ${formatInr(grandTotal - budgetLimit)})"
            } else {
                "Budget Limit: ${formatInr(budgetLimit)} (${formatInr(budgetLimit - grandTotal)} remaining)"
            }
            val budgetPaint = Paint(metaPaint).apply {
                color = if (isOverBudget) Color.parseColor("#C62828") else Color.parseColor("#147C4B")
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText(budgetMsg, MARGIN + 16f, startY + 73f, budgetPaint)
        }
    }
}
