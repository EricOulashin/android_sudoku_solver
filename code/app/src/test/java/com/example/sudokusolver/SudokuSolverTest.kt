package com.example.sudokusolver

import org.junit.Assert.assertEquals
import org.junit.Test

class SudokuSolverTest {
    private fun solverFor(puzzle: String) = SudokuSolver().apply {
        puzzle.forEachIndexed { i, c -> setVal(i / 9, i % 9, if (c == '.') 0 else c - '0') }
        solve()
    }

    @Test
    fun findsTheOnlySolution() {
        val puzzle = "...2...63" + "3....54.1" + "..1..398." + ".......9." + "...538..." +
                ".3......." + ".263..5.." + "5.37....8" + "47...1..."
        assertEquals(1, solverFor(puzzle).numSolutions())
    }

    @Test
    fun limitsTheNumberOfSolutions() {
        assertEquals(SudokuSolver.MAX_SOLUTIONS, solverFor("5" + ".".repeat(80)).numSolutions())
    }
}
