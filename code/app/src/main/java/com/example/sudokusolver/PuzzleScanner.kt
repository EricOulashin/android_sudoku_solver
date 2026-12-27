package com.example.sudokusolver

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import androidx.annotation.WorkerThread
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.Closeable
import kotlin.math.abs
import kotlin.math.max

/**
 * The puzzle that was read from a photo.
 *
 * @param values The 81 cell values, row by row; 0 is an empty (or unreadable) cell
 * @param uncertainCells The indexes (row * 9 + col) of the cells that the user should double-check
 */
class ScannedPuzzle(val values: IntArray, val uncertainCells: List<Int>)

/** Reads a Sudoku puzzle from a photo. */
class PuzzleScanner : Closeable {
    private val mRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /**
     * Returns the puzzle in the photo, or null if there doesn't seem to be one.
     *
     * @param photo The photo
     * @param rotationDegrees How much the photo must be rotated clockwise to be upright
     */
    @WorkerThread
    fun scan(photo: Bitmap, rotationDegrees: Int = 0): ScannedPuzzle? {
        var best: Reading? = null
        // When holding the phone over a table, its idea of what's upright can be wrong.  So unless
        // nearly all digits are clear, see if it's better when turning the photo.  (Many digits also
        // look like a digit when they're upside down, but then there are conflicts between them.)
        for (turn in listOf(0, 90, 270, 180)) {
            val reading = read(toGrayImage(photo, (rotationDegrees + turn) % 360)) ?: break
            if (best == null || reading.clearPart > best.clearPart)
                best = reading
            if (reading.clearPart >= MIN_CLEAR_PART)
                break
        }
        return best?.puzzle?.takeIf { puzzle -> puzzle.values.any { it != 0 } }
    }

    /** What was read, and which part (0 to 1) of the digits don't need checking. */
    private class Reading(val puzzle: ScannedPuzzle, val clearPart: Float)

    private fun read(photo: GrayImage): Reading? {
        val found = PuzzleGridExtractor().extractDigits(photo) ?: return null
        val digits = found.filter { it.image != null }
        val images = digits.mapNotNull { it.image }
        if (digits.isEmpty()) // This happens if the photo is sideways
            return Reading(ScannedPuzzle(IntArray(81), emptyList()), 0f)

        // Text recognition works on lines of text rather than on single characters, so the digits
        // are put next to each other in lines.  A digit is sometimes misread depending on what it's
        // next to, or because blur makes the gaps in it look closed (5 looks like 6).  So do that
        // several times, in a different order & with thinner strokes, and let the results vote.
        val votes = Array(digits.size) { FloatArray(10) }
        for ((pass, settings) in PASSES.withIndex()) {
            // Usually a few times are enough
            if (pass >= MIN_PASSES && votes.all { isClear(it) })
                break
            val (step, brightness) = settings
            val order = digits.indices.sortedBy { (it * step) % PRIME }
            recognize(order.map { images[it] }, brightness) { position, value, weight ->
                votes[order[position]][value] += weight
            }
        }

        val values = IntArray(81)
        val uncertain = found.filter { it.image == null }.map { it.row * 9 + it.col }.toMutableSet()
        digits.forEachIndexed { i, digit ->
            val cell = digit.row * 9 + digit.col
            val best = (1..9).maxBy { votes[i][it] }
            if (votes[i][best] > 0)
                values[cell] = best
            if (!isClear(votes[i]))
                uncertain.add(cell)
        }
        uncertain.addAll(SudokuRules.findConflicts(values))
        return Reading(ScannedPuzzle(values, uncertain.sorted()), 1 - uncertain.size.toFloat() / found.size)
    }

    /** Returns whether the votes for a digit are clear enough that it doesn't need checking. */
    private fun isClear(votes: FloatArray): Boolean = votes.max() >= 2f && votes.max() >= votes.sum() * 0.6f

    override fun close() = mRecognizer.close()

    /** Runs text recognition on the images; calls onDigit with the image's index, the digit and a weight. */
    private fun recognize(images: List<GrayImage>, brightness: Float, onDigit: (Int, Int, Float) -> Unit) {
        val lines = (images.size + PER_LINE - 1) / PER_LINE
        val sheet = Bitmap.createBitmap(PER_LINE * PITCH + 2 * MARGIN, lines * LINE_HEIGHT + 2 * MARGIN,
            Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        images.forEachIndexed { i, image ->
            val width = max(1, image.width * DIGIT_HEIGHT / image.height)
            val left = MARGIN + (i % PER_LINE) * PITCH + (PITCH - width) / 2
            val top = MARGIN + (i / PER_LINE) * LINE_HEIGHT + (LINE_HEIGHT - DIGIT_HEIGHT) / 2
            canvas.drawBitmap(toBitmap(image, brightness), null, Rect(left, top, left + width, top + DIGIT_HEIGHT), paint)
        }

        val text = Tasks.await(mRecognizer.process(InputImage.fromBitmap(sheet, 0)))
        for (symbol in text.textBlocks.flatMap { it.lines }.flatMap { it.elements }.flatMap { it.symbols }) {
            val box = symbol.boundingBox ?: continue
            val column = (box.exactCenterX() - MARGIN) / PITCH
            val line = (box.exactCenterY() - MARGIN) / LINE_HEIGHT
            if (column < 0 || column >= PER_LINE || line < 0 || line >= lines)
                continue
            val position = line.toInt() * PER_LINE + column.toInt()
            // Ignore symbols that are between two digits
            if (position >= images.size || abs(column - column.toInt() - 0.5f) > 0.4f)
                continue
            val character = symbol.text.singleOrNull() ?: continue
            if (character in '1'..'9')
                onDigit(position, character - '0', 1f)
            else
                LOOKALIKES[character]?.let { onDigit(position, it, 0.4f) }
        }
        sheet.recycle()
    }

    private fun toGrayImage(photo: Bitmap, rotationDegrees: Int): GrayImage {
        // More resolution than this doesn't improve the results
        val scale = minOf(1f, MAX_PHOTO_SIZE.toFloat() / max(photo.width, photo.height))
        val matrix = Matrix()
        matrix.postScale(scale, scale)
        matrix.postRotate(rotationDegrees.toFloat())
        val bitmap = Bitmap.createBitmap(photo, 0, 0, photo.width, photo.height, matrix, true)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        for (i in pixels.indices) {
            val color = pixels[i]
            // Less red than in the usual brightness formula, as red ink would look pale otherwise
            pixels[i] = (Color.red(color) + Color.green(color) * 7 + Color.blue(color) * 2) / 10
        }
        return GrayImage(bitmap.width, bitmap.height, pixels)
    }

    private fun toBitmap(image: GrayImage, brightness: Float): Bitmap {
        val colors = IntArray(image.pixels.size) {
            val value = minOf(255, (image.pixels[it] * brightness).toInt())
            Color.rgb(value, value, value)
        }
        return Bitmap.createBitmap(colors, image.width, image.height, Bitmap.Config.ARGB_8888)
    }

    companion object {
        private const val MAX_PHOTO_SIZE = 1600
        private const val MIN_CLEAR_PART = 0.9f

        // Layout of the digits for text recognition, in pixels
        private const val DIGIT_HEIGHT = 48
        private const val PITCH = 44
        private const val LINE_HEIGHT = 96
        private const val MARGIN = 40
        private const val PER_LINE = 9

        // The digits are sorted by (index * step) % PRIME; a step of 1 keeps the order as it is.
        // The second value is the brightness; brighter makes the strokes thinner.
        private const val PRIME = 83
        private val PASSES = listOf(1 to 1f, 23 to 1.5f, 37 to 2.2f, 51 to 1.2f, 11 to 1f, 67 to 1.8f)
        private const val MIN_PASSES = 3

        // What digits are sometimes mistaken for
        private val LOOKALIKES = mapOf('l' to 1, 'I' to 1, '|' to 1, 'i' to 1, '!' to 1, 'Z' to 2, 'z' to 2,
            'A' to 4, 'S' to 5, 's' to 5, 'G' to 6, 'b' to 6, 'T' to 7, '?' to 7, 'B' to 8, 'g' to 9, 'q' to 9)
    }
}
