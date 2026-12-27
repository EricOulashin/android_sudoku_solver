package com.example.sudokusolver

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** A simple grayscale image; each pixel is 0 (black) to 255 (white). */
class GrayImage(val width: Int, val height: Int, val pixels: IntArray = IntArray(width * height)) {
    operator fun get(x: Int, y: Int): Int = pixels[y * width + x]
    operator fun set(x: Int, y: Int, value: Int) {
        pixels[y * width + x] = value
    }

    /** Returns the brightness at a fractional position (bilinear interpolation), clamped to the image. */
    fun sample(x: Double, y: Double): Double {
        val cx = x.coerceIn(0.0, (width - 1).toDouble())
        val cy = y.coerceIn(0.0, (height - 1).toDouble())
        val x0 = cx.toInt()
        val y0 = cy.toInt()
        val x1 = min(x0 + 1, width - 1)
        val y1 = min(y0 + 1, height - 1)
        val fx = cx - x0
        val fy = cy - y0
        val top = this[x0, y0] * (1 - fx) + this[x1, y0] * fx
        val bottom = this[x0, y1] * (1 - fx) + this[x1, y1] * fx
        return top * (1 - fy) + bottom * fy
    }
}

data class GridPoint(val x: Double, val y: Double)

/**
 * The digit image cut out of one cell: dark digit on a white background, cropped to the digit.  The
 * image is null if there's something in the cell, but it couldn't be separated from the grid lines.
 */
class DigitImage(val row: Int, val col: Int, val image: GrayImage?)

/**
 * Finds a Sudoku grid in a photo and cuts out the digits.  This has no Android dependencies, so that
 * it can be unit tested without a device.  Recognizing which digit is which is up to PuzzleScanner.
 */
class PuzzleGridExtractor {
    /**
     * Returns the images of the digits in the puzzle (row & col are 0-based; empty cells are left
     * out), or null if no Sudoku grid could be found in the photo.
     */
    fun extractDigits(photo: GrayImage): List<DigitImage>? {
        val corners = findGrid(photo) ?: return null
        return cutOutDigits(straighten(photo, corners, CELL_SIZE))
    }

    /** Returns the grid's corners (top left, top right, bottom right, bottom left), or null. */
    fun findGrid(photo: GrayImage): List<GridPoint>? {
        var best: List<GridPoint>? = null
        var bestScore = 0.0
        // How dark something must be compared to its surroundings to count as ink depends on the
        // printing & the lighting, so try a few settings and keep the most grid-like result.
        for (inkLevel in INK_LEVELS) {
            for (corners in findCandidates(threshold(photo, inkLevel), photo.width)) {
                val lines = gridLineScore(photo, corners)
                if (lines < MIN_GRID_LINE_SCORE)
                    continue
                // If there are several puzzles on the page, prefer the big one in the middle
                val centerX = corners.sumOf { it.x } / 4 / photo.width - 0.5
                val centerY = corners.sumOf { it.y } / 4 / photo.height - 0.5
                val size = averageSide(corners) / min(photo.width, photo.height)
                val score = 2 * lines + 0.5 * min(size, 1.0) - 0.5 * hypot(centerX, centerY)
                if (score > bestScore) {
                    bestScore = score
                    best = corners
                }
            }
        }
        return best
    }

    /** Marks the pixels that are darker than the average of their surroundings. */
    private fun threshold(image: GrayImage, inkLevel: Double): BooleanArray {
        val w = image.width
        val h = image.height
        // sums[y][x] is the sum of all pixels above & to the left, which makes averages quick
        val sums = LongArray((w + 1) * (h + 1))
        for (y in 0 until h) {
            var rowSum = 0L
            for (x in 0 until w) {
                rowSum += image[x, y]
                sums[(y + 1) * (w + 1) + x + 1] = sums[y * (w + 1) + x + 1] + rowSum
            }
        }
        val radius = max(5, min(w, h) / 40)
        val ink = BooleanArray(w * h)
        for (y in 0 until h) {
            val y0 = max(0, y - radius)
            val y1 = min(h, y + radius + 1)
            for (x in 0 until w) {
                val x0 = max(0, x - radius)
                val x1 = min(w, x + radius + 1)
                val sum = sums[y1 * (w + 1) + x1] - sums[y0 * (w + 1) + x1] -
                        sums[y1 * (w + 1) + x0] + sums[y0 * (w + 1) + x0]
                val average = sum.toDouble() / ((x1 - x0) * (y1 - y0))
                ink[y * w + x] = image[x, y] < average * inkLevel
            }
        }
        return ink
    }

    /** Returns the corners of every connected shape that is big & square enough to be a grid. */
    private fun findCandidates(ink: BooleanArray, w: Int): List<List<GridPoint>> {
        val h = ink.size / w
        val candidates = mutableListOf<List<GridPoint>>()
        forEachShape(ink, w) { shape, count ->
            var topLeft = shape[0]
            var topRight = shape[0]
            var bottomRight = shape[0]
            var bottomLeft = shape[0]
            for (i in 0 until count) {
                val p = shape[i]
                val sum = p % w + p / w
                val diff = p % w - p / w
                if (sum < topLeft % w + topLeft / w) topLeft = p
                if (sum > bottomRight % w + bottomRight / w) bottomRight = p
                if (diff > topRight % w - topRight / w) topRight = p
                if (diff < bottomLeft % w - bottomLeft / w) bottomLeft = p
            }
            val corners = listOf(topLeft, topRight, bottomRight, bottomLeft)
                .map { GridPoint((it % w).toDouble(), (it / w).toDouble()) }
            val sides = sideLengths(corners)
            if (sides.min() > min(w, h) * MIN_GRID_SIZE && sides.max() < sides.min() * MAX_SIDE_RATIO)
                candidates.add(corners)
        }
        return candidates
    }

    private fun sideLengths(corners: List<GridPoint>): List<Double> =
        corners.indices.map {
            val next = corners[(it + 1) % 4]
            hypot(next.x - corners[it].x, next.y - corners[it].y)
        }

    private fun averageSide(corners: List<GridPoint>): Double = sideLengths(corners).average()

    /**
     * Returns how much the area looks like a Sudoku grid: The fraction (0 to 1) of the places where
     * there should be a line that have one.  The score of the worst line counts, so that (for
     * instance) a picture frame or a crossword doesn't pass.
     */
    private fun gridLineScore(photo: GrayImage, corners: List<GridPoint>): Double {
        val cell = 24
        val size = cell * 9
        val pieceLength = 6
        val grid = straighten(photo, corners, cell)
        val scores = mutableListOf<Double>()
        for (line in 1..8) {
            for (vertical in listOf(false, true)) {
                var hits = 0
                for (piece in 0 until size / pieceLength) {
                    // The average brightness along the line, for each distance from the line.  (The
                    // average of a short piece, as single pixels can be dark due to noise.)
                    val averages = (-cell / 3..cell / 3).map { offset ->
                        val across = line * cell + offset
                        (0 until pieceLength).sumOf {
                            val along = piece * pieceLength + it
                            if (vertical) grid[across, along] else grid[along, across]
                        } / pieceLength.toDouble()
                    }
                    // Paper isn't quite flat, so the line can be a bit off from where it should be
                    val darkest = averages.subList(cell / 3 - cell / 6, cell / 3 + cell / 6 + 1).min()
                    if (darkest < averages.sorted()[averages.size * 3 / 4] * 0.95)
                        ++hits
                }
                scores.add(hits.toDouble() / (size / pieceLength))
            }
        }
        scores.sort()
        // Average of the worst quarter of the lines
        return scores.take(4).average()
    }

    /** Returns the grid as a square image seen from straight above. */
    fun straighten(photo: GrayImage, corners: List<GridPoint>, cellSize: Int): GrayImage {
        val (p0, p1, p2, p3) = corners
        // Perspective mapping from the unit square to the four corners
        val dx1 = p1.x - p2.x
        val dx2 = p3.x - p2.x
        val dx3 = p0.x - p1.x + p2.x - p3.x
        val dy1 = p1.y - p2.y
        val dy2 = p3.y - p2.y
        val dy3 = p0.y - p1.y + p2.y - p3.y
        val det = dx1 * dy2 - dx2 * dy1
        val g = (dx3 * dy2 - dx2 * dy3) / det
        val h = (dx1 * dy3 - dx3 * dy1) / det
        val a = p1.x - p0.x + g * p1.x
        val b = p3.x - p0.x + h * p3.x
        val d = p1.y - p0.y + g * p1.y
        val e = p3.y - p0.y + h * p3.y

        val size = cellSize * 9
        val result = GrayImage(size, size)
        for (y in 0 until size) {
            val v = (y + 0.5) / size
            for (x in 0 until size) {
                val u = (x + 0.5) / size
                val scale = g * u + h * v + 1
                result[x, y] = photo.sample((a * u + b * v + p0.x) / scale,
                    (d * u + e * v + p0.y) / scale).toInt()
            }
        }
        return result
    }

    private fun cutOutDigits(grid: GrayImage): List<DigitImage> {
        val cell = grid.width / 9
        // Cells with a digit have a lot more contrast than the empty ones
        val levels = Array(81) { inkAndPaper(grid, it / 9, it % 9, cell) }
        val contrasts = levels.map { (ink, paper) -> 1 - ink.toDouble() / max(1, paper) }
        val minContrast = max(MIN_DIGIT_CONTRAST, contrasts.sorted()[72] * 0.4)
        val digits = mutableListOf<DigitImage>()
        for (index in 0 until 81) {
            if (contrasts[index] >= minContrast) {
                val (ink, paper) = levels[index]
                // If the digit touches a grid line, then try again with the edges of the cell cut off
                val image = EDGE_MARGINS.firstNotNullOfOrNull {
                    cutOutDigit(grid, index / 9, index % 9, cell, ink, paper, (cell * it).toInt())
                }
                digits.add(DigitImage(index / 9, index % 9, image))
            }
        }
        return digits
    }

    /** Returns the brightness of the darkest & of the bright parts in the middle of a cell. */
    private fun inkAndPaper(grid: GrayImage, row: Int, col: Int, cell: Int): Pair<Int, Int> {
        val margin = cell / 5
        val values = mutableListOf<Int>()
        for (y in margin until cell - margin) {
            for (x in margin until cell - margin)
                values.add(grid[col * cell + x, row * cell + y])
        }
        values.sort()
        return Pair(values[values.size * 2 / 100], values[values.size * 80 / 100])
    }

    private fun cutOutDigit(grid: GrayImage, row: Int, col: Int, cell: Int, ink: Int, paper: Int,
                            margin: Int): GrayImage? {
        val left = col * cell
        val top = row * cell
        val inside = margin until cell - margin
        val dark = BooleanArray(cell * cell) {
            it % cell in inside && it / cell in inside &&
                    grid[left + it % cell, top + it / cell] < (ink + paper) / 2
        }
        // Keep the shapes in the middle of the cell; what's at the edges is grid lines
        val keep = BooleanArray(cell * cell)
        var minX = cell
        var maxX = -1
        var minY = cell
        var maxY = -1
        forEachShape(dark, cell) { shape, count ->
            var x0 = cell
            var x1 = -1
            var y0 = cell
            var y1 = -1
            for (i in 0 until count) {
                x0 = min(x0, shape[i] % cell)
                x1 = max(x1, shape[i] % cell)
                y0 = min(y0, shape[i] / cell)
                y1 = max(y1, shape[i] / cell)
            }
            val centerX = (x0 + x1) / 2.0 / cell
            val centerY = (y0 + y1) / 2.0 / cell
            val touchesEdge = if (margin == 0)
                x0 == 0 || y0 == 0 || x1 == cell - 1 || y1 == cell - 1
            else // The digit may have been cut off a bit, but a line goes all the way across
                (x0 == inside.first && x1 == inside.last) || (y0 == inside.first && y1 == inside.last)
            if (!touchesEdge && count > cell * cell / 200 && centerX in 0.2..0.8 && centerY in 0.2..0.8) {
                for (i in 0 until count)
                    keep[shape[i]] = true
                minX = min(minX, x0)
                maxX = max(maxX, x1)
                minY = min(minY, y0)
                maxY = max(maxY, y1)
            }
        }
        val width = maxX - minX + 1
        val height = maxY - minY + 1
        if (height < cell * MIN_DIGIT_HEIGHT || width < cell * 0.05 || width > height * 1.3)
            return null

        // Copy the digit with some surrounding pixels for smooth edges, and stretch the contrast
        val border = 2
        val result = GrayImage(width + 2 * border, height + 2 * border)
        for (y in 0 until result.height) {
            for (x in 0 until result.width) {
                val cellX = minX - border + x
                val cellY = minY - border + y
                result[x, y] = if (nearKept(keep, cell, cellX, cellY, border))
                    ((grid[left + cellX, top + cellY] - ink) * 255 / max(1, paper - ink)).coerceIn(0, 255)
                else
                    255
            }
        }
        return result
    }

    private fun nearKept(keep: BooleanArray, cell: Int, x: Int, y: Int, distance: Int): Boolean {
        if (x !in 0 until cell || y !in 0 until cell)
            return false
        for (ny in max(0, y - distance)..min(cell - 1, y + distance)) {
            for (nx in max(0, x - distance)..min(cell - 1, x + distance)) {
                if (keep[ny * cell + nx])
                    return true
            }
        }
        return false
    }

    /**
     * Calls the function for each group of connected pixels, with an array that has the positions
     * (y * width + x) of its pixels at the start, and the number of pixels.
     */
    private fun forEachShape(ink: BooleanArray, width: Int, action: (IntArray, Int) -> Unit) {
        val height = ink.size / width
        val visited = BooleanArray(ink.size)
        val shape = IntArray(ink.size)
        for (start in ink.indices) {
            if (!ink[start] || visited[start])
                continue
            var count = 1
            var next = 0
            shape[0] = start
            visited[start] = true
            while (next < count) {
                val x = shape[next] % width
                val y = shape[next] / width
                ++next
                for (ny in max(0, y - 1)..min(height - 1, y + 1)) {
                    for (nx in max(0, x - 1)..min(width - 1, x + 1)) {
                        val neighbor = ny * width + nx
                        if (ink[neighbor] && !visited[neighbor]) {
                            visited[neighbor] = true
                            shape[count++] = neighbor
                        }
                    }
                }
            }
            action(shape, count)
        }
    }

    companion object {
        private const val CELL_SIZE = 80
        private val INK_LEVELS = listOf(0.95, 0.9, 0.85, 0.75, 0.98)
        private const val MIN_GRID_SIZE = 0.25 // Compared to the shorter side of the photo
        private const val MAX_SIDE_RATIO = 1.8
        private const val MIN_GRID_LINE_SCORE = 0.6
        private val EDGE_MARGINS = listOf(0.0, 0.08, 0.14) // Compared to the cell
        private const val MIN_DIGIT_CONTRAST = 0.12
        private const val MIN_DIGIT_HEIGHT = 0.3 // Compared to the cell
    }
}
