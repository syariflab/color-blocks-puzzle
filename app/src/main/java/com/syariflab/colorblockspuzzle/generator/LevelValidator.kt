package com.syariflab.colorblockspuzzle.generator

import com.syariflab.colorblockspuzzle.core.BoardState
import com.syariflab.colorblockspuzzle.core.GameRules
import com.syariflab.colorblockspuzzle.core.PuzzleSolver
import com.syariflab.colorblockspuzzle.core.SolverStatus

data class LevelValidationReport(
    val valid: Boolean,
    val errors: List<String>,
    val solutionDepth: Int?,
    val expandedStates: Long
)

/** Rejects invalid, already-solved, unsolvable, or solver-budget-exhausted candidates. */
class LevelValidator(private val solver: PuzzleSolver = PuzzleSolver()) {
    fun validate(board: BoardState): LevelValidationReport {
        val structure = GameRules.validate(board)
        if (!structure.valid) return LevelValidationReport(false, structure.errors, null, 0)
        if (GameRules.isSolved(board)) {
            return LevelValidationReport(false, listOf("Puzzle is already solved."), null, 0)
        }
        val result = solver.solve(board)
        return when (result.status) {
            SolverStatus.SOLVED -> LevelValidationReport(true, emptyList(), result.solution.size, result.expandedStates)
            SolverStatus.UNSOLVABLE -> LevelValidationReport(false, listOf("Puzzle is unsolvable."), null, result.expandedStates)
            SolverStatus.LIMIT_REACHED -> LevelValidationReport(false, listOf("Solver budget exhausted; candidate rejected."), null, result.expandedStates)
            SolverStatus.INVALID_BOARD -> LevelValidationReport(false, listOf("Puzzle failed structural validation."), null, result.expandedStates)
        }
    }
}
