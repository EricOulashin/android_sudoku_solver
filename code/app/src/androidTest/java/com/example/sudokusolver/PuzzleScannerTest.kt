package com.example.sudokusolver

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Scans the (computer-generated) photos in the assets, which show puzzles from the puzzles directory. */
@RunWith(AndroidJUnit4::class)
class PuzzleScannerTest {
    private val hard001 = "...2...63" + "3....54.1" + "..1..398." + ".......9." + "...538..." +
            ".3......." + ".263..5.." + "5.37....8" + "47...1..."
    private val puzzle001 = ".61.3..2." + ".5...81.7" + ".....7.34" + "..9..6.78" + "..32.95.." +
            "57.3..9.." + "19.7....." + "8.24...6." + ".4..1.25."

    private fun loadPhoto(name: String): Bitmap =
        InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { BitmapFactory.decodeStream(it) }

    private fun assertScan(expected: String, photo: Bitmap, rotationDegrees: Int = 0) {
        val puzzle = PuzzleScanner().use { it.scan(photo, rotationDegrees) }
        assertNotNull(puzzle)
        assertEquals(expected, puzzle!!.values.joinToString("") { if (it == 0) "." else it.toString() })
    }

    @Test
    fun readsBlackDigits() = assertScan(hard001, loadPhoto("hard001.jpg"))

    @Test
    fun readsRedSerifDigits() = assertScan(puzzle001, loadPhoto("puzzle001.jpg"))

    private fun turn(photo: Bitmap, degrees: Float): Bitmap =
        Bitmap.createBitmap(photo, 0, 0, photo.width, photo.height, Matrix().apply { postRotate(degrees) }, true)

    @Test
    fun readsPhotoFromRotatedCameraSensor() = assertScan(hard001, turn(loadPhoto("hard001.jpg"), -90f), 90)

    @Test
    fun readsPuzzleThatIsNotUpright() {
        for (degrees in listOf(90f, 180f, 270f)) {
            assertScan(hard001, turn(loadPhoto("hard001.jpg"), degrees))
            assertScan(puzzle001, turn(loadPhoto("puzzle001.jpg"), degrees))
        }
    }

    @Test
    fun returnsNullWithoutPuzzle() {
        val photo = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        photo.eraseColor(Color.LTGRAY)
        assertNull(PuzzleScanner().use { it.scan(photo) })
    }
}
