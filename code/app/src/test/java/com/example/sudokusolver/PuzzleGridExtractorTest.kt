package com.example.sudokusolver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.round

class PuzzleGridExtractorTest {
    private val extractor = PuzzleGridExtractor()

    // Perspective mapping from the grid (0 to 1) to the photo, as if it was taken at an angle:
    // x = (a * u + b * v + c) / (g * u + h * v + 1); y = (d * u + e * v + f) / (g * u + h * v + 1)
    private val a = 430.0
    private val b = -20.0
    private val c = 110.0
    private val d = 20.0
    private val e = 420.0
    private val f = 90.0
    private val g = 0.05
    private val h = -0.05

    private fun toPhoto(u: Double, v: Double): GridPoint {
        val scale = g * u + h * v + 1
        return GridPoint((a * u + b * v + c) / scale, (d * u + e * v + f) / scale)
    }

    private fun toGrid(x: Double, y: Double): Pair<Double, Double> {
        val det = (a - x * g) * (e - y * h) - (b - x * h) * (d - y * g)
        return Pair(((x - c) * (e - y * h) - (b - x * h) * (y - f)) / det,
            ((a - x * g) * (y - f) - (x - c) * (d - y * g)) / det)
    }

    /** Draws a grid with lines, and a plus sign as the "digit" in the given cells (row * 9 + col). */
    private fun drawPhoto(filledCells: Set<Int>, inkBrightness: Double = 0.3, innerLines: Boolean = true): GrayImage {
        val photo = GrayImage(640, 660)
        for (y in 0 until photo.height) {
            for (x in 0 until photo.width) {
                val paper = 230 - x / 6 // Uneven lighting
                val (u, v) = toGrid(x.toDouble(), y.toDouble())
                val gridX = u * 9
                val gridY = v * 9
                var ink = false
                if (gridX in -0.05..9.05 && gridY in -0.05..9.05) {
                    val toLineX = abs(gridX - round(gridX))
                    val toLineY = abs(gridY - round(gridY))
                    val showLineX = innerLines || round(gridX) % 9 == 0.0
                    val showLineY = innerLines || round(gridY) % 9 == 0.0
                    ink = (toLineX < 0.04 && showLineX) || (toLineY < 0.04 && showLineY)
                    val cell = min(8, gridY.toInt()) * 9 + min(8, gridX.toInt())
                    if (cell in filledCells) {
                        val dx = abs(gridX % 1 - 0.5)
                        val dy = abs(gridY % 1 - 0.5)
                        ink = ink || (dx < 0.05 && dy < 0.3) || (dy < 0.05 && dx < 0.2)
                    }
                }
                photo[x, y] = if (ink) (paper * inkBrightness).toInt() else paper
            }
        }
        return photo
    }

    @Test
    fun findsCornersOfTiltedGrid() {
        val found = extractor.findGrid(drawPhoto(emptySet()))
        assertNotNull(found)
        val corners = listOf(toPhoto(0.0, 0.0), toPhoto(1.0, 0.0), toPhoto(1.0, 1.0), toPhoto(0.0, 1.0))
        for ((expected, actual) in corners.zip(found!!))
            assertEquals(0.0, hypot(expected.x - actual.x, expected.y - actual.y), 6.0)
    }

    @Test
    fun cutsOutDigitsOfFilledCellsOnly() {
        val cells = setOf(0, 8, 13, 40, 41, 60, 72, 80)
        for (inkBrightness in listOf(0.2, 0.6)) {
            val digits = extractor.extractDigits(drawPhoto(cells, inkBrightness))!!
            assertEquals(cells, digits.map { it.row * 9 + it.col }.toSet())
            for (digit in digits) {
                assertNotNull(digit.image)
                // About 0.6 x 0.4 cells of 80 pixels, plus the border
                assertEquals(52.0, digit.image!!.height.toDouble(), 6.0)
                assertEquals(36.0, digit.image!!.width.toDouble(), 6.0)
            }
        }
    }

    @Test
    fun rejectsPhotosWithoutGrid() {
        assertNull(extractor.extractDigits(GrayImage(640, 480, IntArray(640 * 480) { 200 })))
        // Just a square frame
        assertNull(extractor.extractDigits(drawPhoto(setOf(40), innerLines = false)))
    }
}
