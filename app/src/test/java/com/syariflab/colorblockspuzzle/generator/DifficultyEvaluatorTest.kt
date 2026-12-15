package com.syariflab.colorblockspuzzle.generator

import com.syariflab.colorblockspuzzle.core.BoardState
import org.junit.Assert.*
import org.junit.Test

class DifficultyEvaluatorTest {
    @Test fun reportsSolutionDepthAndMarksBoundedAnalysis() {
        val board = BoardState.of(
            listOf(listOf(0, 1), listOf(1, 0), emptyList()),
            capacity = 2,
            colorCount = 2
        )
        val metrics = DifficultyEvaluator(maxStates = 1, timeoutMillis = 2_000).evaluate(board)
        assertNotNull(metrics.minimumSolutionDepth)
        assertTrue(metrics.minimumSolutionDepth!! > 0)
        assertFalse(metrics.complete)
        assertTrue(metrics.exploredStates <= 1)
    }
}
