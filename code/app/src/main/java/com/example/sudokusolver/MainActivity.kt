package com.example.sudokusolver

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.widget.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : AppCompatActivity() {

    private val viewModel: SudokuViewModel by viewModels()

    private val mScanPuzzle = registerForActivityResult(ScanActivity.ScanPuzzle()) { puzzle ->
        if (puzzle != null)
            showScannedPuzzle(puzzle)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        // Android 15+ draws apps behind the system bars, so keep everything clear of them & the camera cutout
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main_root)) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        findViewById<TextView>(R.id.textView_privacy_policy).setOnClickListener { showPrivacyPolicy() }

        // TODO: Improve random puzzle generation
        //mBtnRandomPuzzle = findViewById<Button>(R.id.btn_random_puzzle)
        mBtnLoad = findViewById<Button>(R.id.btn_load_puzzle)
        mBtnSolve = findViewById<Button>(R.id.btn_solve)
        mBtnClear = findViewById<Button>(R.id.btn_clear)
        mBtnScan = findViewById<Button>(R.id.btn_photo_scan)
        mBtnPrevSolution = findViewById<Button>(R.id.btn_prev_solution)
        mBtnNextSolution = findViewById<Button>(R.id.btn_next_solution)
        mSolutionNumInput = findViewById<EditText>(resources.getIdentifier("editText_solution_num", "id", getPackageName()))
        mStatusText = findViewById(R.id.textView_status)

        /*
        mBtnRandomPuzzle.setOnClickListener {
            mSolver.genRandomPuzzle()
            for (row in 1..9) {
                for (col in 1..9) {
                    setGridInputVal(row, col, mSolver.getVal(row-1, col-1))
                }
            }
        }
        */

        mBtnLoad.setOnClickListener {
            val intent = Intent()
                .setType("text/*")
                .setAction(Intent.ACTION_GET_CONTENT)
            startActivityForResult(Intent.createChooser(intent, "Select a file"), PUZZLE_FILE_CHOSEN_VAL)
        }

        mBtnSolve.setOnClickListener {
            // Make sure the puzzle on the screen isn't all zeroes before we try to solve it
            if (puzzleHasConflicts()) {
                setStatusText("Can't solve: The same number is in a row, column or block twice")
            }
            else if (!puzzleAllZeros()) {
                viewModel.solver.reset()
                for (row in 1..9) {
                    for (col in 1..9)
                        viewModel.solver.setVal(row - 1, col - 1, getGridInputVal(row, col))
                }
                viewModel.solve()
            }
            else {
                var errorMsg = "Can't solve: The puzzle is all zeros"
                val toast = Toast.makeText(applicationContext, errorMsg, Toast.LENGTH_SHORT)
                toast.show()
            }
        }

        mBtnClear.setOnClickListener {
            clearPuzzle()
        }

        mBtnScan.setOnClickListener {
            mScanPuzzle.launch(Unit)
        }

        mBtnPrevSolution.setOnClickListener {
            // Note: The number in the solution # input is 1-based, and the solution index is 0-based
            var solutionIdx: Int = (mSolutionNumInput.text.toString().toIntOrNull() ?: 0) - 2
            if (setSolutionOnBoard(solutionIdx)) {
                mSolutionNumInput.setText((solutionIdx + 1).toString())
                mBtnNextSolution.isEnabled = true
                if (solutionIdx == 0)
                    mBtnPrevSolution.isEnabled = false
            }
            else
                mBtnPrevSolution.isEnabled = false
        }


        mBtnNextSolution.setOnClickListener {
            // Note: The number in the solution # input is 1-based, and the solution index is 0-based
            var solutionIdx: Int = mSolutionNumInput.text.toString().toIntOrNull() ?: 0
            if (setSolutionOnBoard(solutionIdx)) {
                mSolutionNumInput.setText((solutionIdx + 1).toString())
                mBtnPrevSolution.isEnabled = true
                if (solutionIdx == viewModel.solver.numSolutions() - 1)
                    mBtnNextSolution.isEnabled = false
            }
            else
                mBtnNextSolution.isEnabled = false
        }

        mSolutionNumInput.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable) {}

            override fun beforeTextChanged(s: CharSequence, start: Int,
                                           count: Int, after: Int) {
            }

            override fun onTextChanged(s: CharSequence, start: Int,
                                       before: Int, count: Int) {
                if (s.length > 0) {
                    val solutionIdx: Int = (s.toString().toIntOrNull() ?: 0) - 1
                    if (!setSolutionOnBoard(solutionIdx)) {
                        var errorMsg = "Invalid solution number: " + (solutionIdx + 1).toString()
                        val toast = Toast.makeText(applicationContext, errorMsg, Toast.LENGTH_SHORT)
                        toast.show()
                    }
                }
            }
        })

        viewModel.solveState.observe(this) { state ->
            if (state == SudokuViewModel.SolveState.SOLVING) {
                toggleUIInputsEnabled(false)
                setStatusText("Solving...")
            }
            else if (state == SudokuViewModel.SolveState.DONE) {
                viewModel.solveState.value = SudokuViewModel.SolveState.IDLE
                showSolveResult()
            }
        }
    }

    private fun showPrivacyPolicy() {
        val url = getString(R.string.privacy_policy_url)
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
        catch (e: ActivityNotFoundException) {
            Toast.makeText(applicationContext, getString(R.string.no_browser, url), Toast.LENGTH_LONG).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        // Selected a file to load
        if ((requestCode == PUZZLE_FILE_CHOSEN_VAL) && (resultCode == RESULT_OK)) {
            val loadedSuccessfully = data?.data?.let { loadPuzzle(it) } ?: false
            if (loadedSuccessfully)
                setStatusText("Loaded successfully")
            else
                setStatusText("Error loading puzzle")
        }
    }

    /** Puts the puzzle from a text file on the board.  Returns whether it was a valid puzzle. */
    private fun loadPuzzle(pFile: Uri): Boolean {
        val rows = try {
            contentResolver.openInputStream(pFile)?.bufferedReader()?.useLines { lines ->
                // Ignore lines starting with # as comment lines
                lines.filter { it.length >= 9 && it[0] != '#' }.take(9).toList()
            }
        }
        catch (e: Exception) { // The file can come from any app, so various things can go wrong
            Log.e("MainActivity", "Can't read the file", e)
            null
        }
        if (rows == null || rows.size < 9)
            return false

        clearPuzzle()
        for (row in 1..9) {
            for (col in 1..9) {
                val character = rows[row - 1][col - 1]
                if (character in '1'..'9')
                    setGridInputVal(row, col, character - '0')
            }
        }
        return true
    }

    private fun clearPuzzle() {
        setStatusText("")
        for (row in 1..9) {
            for (col in 1..9) {
                val inputName: String = "editText_row" + row.toString() + "_text" + col.toString()
                val textInput: EditText = findViewById<EditText>(resources.getIdentifier(inputName, "id", getPackageName()))
                textInput.setText("")
            }
        }
        // Also forget the old solutions, so that the solution buttons don't bring them back
        viewModel.solver.reset()
        mSolutionNumInput.setText("")
        toggleUIInputsEnabled(true)
    }

    private fun showScannedPuzzle(pPuzzle: ScannedPuzzle) {
        clearPuzzle()
        for (row in 1..9) {
            for (col in 1..9)
                setGridInputVal(row, col, pPuzzle.values[(row - 1) * 9 + col - 1])
        }

        // Let the user correct the puzzle before solving it, as the text recognition isn't perfect
        var statusText = "Scanned " + pPuzzle.values.count { it != 0 }.toString() + " numbers.  "
        if (pPuzzle.uncertainCells.isEmpty())
            statusText += "Compare them with your puzzle, then tap Solve."
        else {
            val maxCells = 6
            statusText += "Please check " + pPuzzle.uncertainCells.take(maxCells).joinToString("; ") {
                "row " + (it / 9 + 1).toString() + " column " + (it % 9 + 1).toString()
            }
            if (pPuzzle.uncertainCells.size > maxCells)
                statusText += "; and " + (pPuzzle.uncertainCells.size - maxCells).toString() + " more"
        }
        setStatusText(statusText)
    }

    private fun puzzleHasConflicts(): Boolean {
        val values = IntArray(81) { getGridInputVal(it / 9 + 1, it % 9 + 1) }
        return SudokuRules.findConflicts(values).isNotEmpty()
    }

    fun getGridInputVal(pRow: Int, pCol: Int): Int {
        if ((pRow < 1) || (pRow > 9))
            return 0
        if ((pCol < 1) || (pCol > 9))
            return 0

        val inputName: String = "editText_row" + pRow.toString() + "_text" + pCol.toString()
        val textInput: EditText = findViewById<EditText>(resources.getIdentifier(inputName, "id", getPackageName()))
        val textValStr = textInput.text.toString()
        return if (textValStr.length == 0) 0 else textValStr.toInt()
    }

    fun setGridInputVal(pRow: Int, pCol: Int, pVal: Int): Boolean {
        if ((pRow < 1) || (pRow > 9))
            return false
        if ((pCol < 1) || (pCol > 9))
            return false
        if ((pVal < 1) || (pVal > 9))
            return false

        val inputName: String = "editText_row" + pRow.toString() + "_text" + pCol.toString()
        val textInput: EditText = findViewById<EditText>(resources.getIdentifier(inputName, "id", getPackageName()))
        textInput.setText(pVal.toString())
        return true
    }

    fun setStatusText(pStatus: String) {
        mStatusText.setText(pStatus)
    }

    //private lateinit var mBtnRandomPuzzle: Button
    private lateinit var mBtnLoad: Button
    private lateinit var mBtnSolve: Button
    private lateinit var mBtnClear: Button
    private lateinit var mBtnScan: Button
    private lateinit var mBtnPrevSolution: Button
    private lateinit var mBtnNextSolution: Button
    private lateinit var mSolutionNumInput: EditText
    private lateinit var mStatusText: TextView

    private val PUZZLE_FILE_CHOSEN_VAL: Int = 111

    private fun showSolveResult() {
        toggleUIInputsEnabled(true)
        var statusText = "Done solving.  "
        if (viewModel.solver.numSolutions() == 0)
            statusText += "No solutions were found."
        else if (viewModel.solver.numSolutions() == 1)
            statusText += "1 solution was found."
        else if (viewModel.solver.numSolutions() >= SudokuSolver.MAX_SOLUTIONS)
            statusText += "There are at least " + SudokuSolver.MAX_SOLUTIONS.toString() + " solutions."
        else
            statusText += "There are " + viewModel.solver.numSolutions().toString() + " solutions."
        setStatusText(statusText)
        mSolutionNumInput.filters = arrayOf(InputFilterMinMax(1, viewModel.solver.numSolutions()))
        if (viewModel.solver.numSolutions() > 0) {
            setSolutionOnBoard(0)
            mSolutionNumInput.setText("1")
            mBtnPrevSolution.isEnabled = false
            if (viewModel.solver.numSolutions() == 1)
                mBtnNextSolution.isEnabled = false
        }
        else {
            mSolutionNumInput.setText("")
            mBtnPrevSolution.isEnabled = false
            mBtnNextSolution.isEnabled = false
        }
    }

    private fun setSolutionOnBoard(pSolutionIdx: Int): Boolean {
        var retVal: Boolean = true
        if ((pSolutionIdx >= 0) && (pSolutionIdx < viewModel.solver.numSolutions())) {
            try {
                val solution: SudokuSolution = viewModel.solver.getSolution(pSolutionIdx)
                for (row in 1..9) {
                    for (col in 1..9)
                        setGridInputVal(row, col, solution.getVal(row - 1, col - 1))
                }
            }
            catch (e: IndexOutOfBoundsException) {
                retVal = false
            }
        }
        else
            retVal = false

        return retVal
    }

    private fun toggleUIInputsEnabled(pEnabled: Boolean) {
        mBtnLoad.isEnabled = pEnabled
        mBtnSolve.isEnabled = pEnabled
        mBtnClear.isEnabled = pEnabled
        mBtnScan.isEnabled = pEnabled
        mBtnPrevSolution.isEnabled = pEnabled
        mBtnNextSolution.isEnabled = pEnabled
        mSolutionNumInput.isEnabled = pEnabled
    }

    private fun puzzleAllZeros(): Boolean {
        var retVal: Boolean = true
        for (row in 1..9) {
            for (col in 1..9) {
                if (getGridInputVal(row, col) != 0) {
                    retVal = false
                    break
                }
            }
        }
        return retVal
    }
}
