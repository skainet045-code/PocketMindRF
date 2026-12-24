package com.pocketmind.jarvis.documents

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

data class ImportedDocument(val name: String, val text: String)

object DocumentTextExtractor {
    private const val MAX_FILE_BYTES = 12 * 1024 * 1024
    private const val MAX_PDF_PAGES = 100

    fun extract(context: Context, uri: Uri): ImportedDocument {
        val name = queryName(context, uri)
        val extension = name.substringAfterLast('.', "").lowercase()
        require(extension in setOf("txt", "md", "markdown", "pdf")) {
            "Поддерживаются только TXT, Markdown и PDF."
        }
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_FILE_BYTES) { "Файл больше 12 МБ. Выберите документ поменьше." }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        } ?: error("Не удалось открыть файл.")
        val raw = if (extension == "pdf") extractPdf(context, bytes) else bytes.toString(Charsets.UTF_8)
        val normalized = DocumentTextProcessor.normalize(raw)
        require(normalized.isNotBlank()) { "В документе не найден извлекаемый текст." }
        return ImportedDocument(name, normalized)
    }

    private fun extractPdf(context: Context, bytes: ByteArray): String {
        PDFBoxResourceLoader.init(context.applicationContext)
        PDDocument.load(ByteArrayInputStream(bytes)).use { document ->
            require(!document.isEncrypted) { "PDF защищён паролем; зашифрованные документы не поддерживаются." }
            require(document.numberOfPages <= MAX_PDF_PAGES) { "PDF содержит больше 100 страниц." }
            val stripper = PDFTextStripper().apply {
                startPage = 1
                endPage = document.numberOfPages
            }
            return stripper.getText(document)
        }
    }

    private fun queryName(context: Context, uri: Uri): String {
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        return name?.takeIf { it.isNotBlank() } ?: (uri.lastPathSegment ?: "document.txt")
    }
}
