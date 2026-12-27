package com.example.sudokusolver

import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import kotlin.concurrent.thread

class SudokuViewModel : ViewModel() {
    enum class SolveState { IDLE, SOLVING, DONE }

    val solver = SudokuSolver()

    /** This is here rather than in the activity so that solving survives rotating the screen. */
    val solveState = MutableLiveData(SolveState.IDLE)

    fun solve() {
        solveState.value = SolveState.SOLVING
        thread(start = true) {
            solver.solve()
            solveState.postValue(SolveState.DONE)
        }
    }
}
