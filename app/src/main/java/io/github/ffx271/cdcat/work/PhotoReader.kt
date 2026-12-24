package io.github.ffx271.cdcat.work

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import io.github.ffx271.cdcat.logic.Barcodes
import io.github.ffx271.cdcat.logic.OcrLine
import kotlinx.coroutines.tasks.await
import java.io.File

/** Reads text and any barcode from a record's photos, entirely on the phone (ML Kit). */
class PhotoReader(private val context: Context) {

    data class Result(val lines: List<OcrLine>, val barcode: String?)

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val barcodes by lazy {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_UPC_A).build(),
        )
    }

    /** [paths] in order: front, then back. Missing files are skipped. */
    suspend fun read(paths: List<String>): Result {
        val lines = mutableListOf<OcrLine>()
        var barcode: String? = null
        paths.forEachIndexed { index, path ->
            val file = File(path)
            if (!file.exists()) return@forEachIndexed
            // fromFilePath applies the photo's EXIF rotation, so sideways shots still read.
            val image = InputImage.fromFilePath(context, Uri.fromFile(file))
            val text = recognizer.process(image).await()
            for (block in text.textBlocks) {
                for (line in block.lines) {
                    val h = line.boundingBox?.height() ?: 0
                    lines += OcrLine(line.text, h, photo = index.coerceAtMost(1))
                }
            }
            if (barcode == null) {
                barcode = barcodes.process(image).await()
                    .firstNotNullOfOrNull { it.rawValue?.let(Barcodes::canonical) }
            }
        }
        return Result(lines, barcode)
    }
}
