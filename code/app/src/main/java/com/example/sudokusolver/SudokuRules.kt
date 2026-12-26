package com.example.sudokusolver

object SudokuRules {
    /**
     * Returns the indexes (row * 9 + col) of the cells that have the same digit as another cell in
     * their row, column or 3x3 block.
     *
     * @param values The 81 cell values, row by row; 0 is an empty cell
     */
    fun findConflicts(values: IntArray): Set<Int> {
        val conflicts = mutableSetOf<Int>()
        for (a in values.indices) {
            for (b in a + 1 until values.size) {
                val sameRow = a / 9 == b / 9
                val sameCol = a % 9 == b % 9
                val sameBlock = a / 27 == b / 27 && a % 9 / 3 == b % 9 / 3
                if (values[a] != 0 && values[a] == values[b] && (sameRow || sameCol || sameBlock)) {
                    conflicts.add(a)
                    conflicts.add(b)
                }
            }
        }
        return conflicts
    }
}
