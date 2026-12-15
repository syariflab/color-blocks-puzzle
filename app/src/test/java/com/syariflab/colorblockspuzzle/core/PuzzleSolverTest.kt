package com.syariflab.colorblockspuzzle.core

import org.junit.Assert.*
import org.junit.Test

class PuzzleSolverTest {
    @Test fun findsSolutionUsingExactTransferRules() {
        val board = BoardState.of(
            listOf(listOf(0, 1), listOf(1, 0), emptyList()),
            capacity = 2,
            colorCount = 2
        )
        val result = PuzzleSolver(maxExpandedStates = 10_000, timeoutMillis = 2_000).solve(board)
        assertEquals(SolverStatus.SOLVED, result.status)
        var replay = board
        result.solution.forEach { move -> replay = GameRules.apply(replay, move)!! }
        assertTrue(GameRules.isSolved(replay))
    }

    @Test fun reportsBudgetExhaustionSeparatelyFromUnsolvable() {
        val board = BoardState.of(
            listOf(listOf(0, 1), listOf(1, 0), emptyList()),
            capacity = 2,
            colorCount = 2
        )
        val result = PuzzleSolver(maxExpandedStates = 1, timeoutMillis = 2_000).solve(board)
        assertEquals(SolverStatus.LIMIT_REACHED, result.status)
    }

    @Test fun rejectsInvalidBoard() {
        val board = BoardState.of(listOf(listOf(0), emptyList()), 2, 1)
        assertEquals(SolverStatus.INVALID_BOARD, PuzzleSolver().solve(board).status)
    }
}
