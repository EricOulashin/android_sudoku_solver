package com.example.sudokusolver

import org.junit.Assert.assertEquals
import org.junit.Test

class SudokuRulesTest {
    private fun conflicts(vararg cells: Pair<Int, Int>): Set<Int> {
        val values = IntArray(81)
        for ((cell, value) in cells)
            values[cell] = value
        return SudokuRules.findConflicts(values)
    }

    @Test
    fun findsConflictsInRowColumnAndBlock() {
        assertEquals(setOf(0, 8), conflicts(0 to 5, 8 to 5))
        assertEquals(setOf(0, 72), conflicts(0 to 5, 72 to 5))
        assertEquals(setOf(0, 20), conflicts(0 to 5, 20 to 5))
    }

    @Test
    fun allowsSameDigitElsewhereAndEmptyCells() {
        assertEquals(emptySet<Int>(), conflicts(0 to 5, 12 to 5, 80 to 5, 1 to 6))
        assertEquals(emptySet<Int>(), conflicts())
    }
}
