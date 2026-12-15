package com.syariflab.colorblockspuzzle.core

import org.junit.Assert.*
import org.junit.Test

class GameRulesTest {
    private fun sample() = BoardState.of(
        listOf(listOf(0, 1), listOf(1, 0), emptyList()),
        capacity = 2,
        colorCount = 2
    )

    @Test fun validatesBalancedBoardWithEmptyTube() {
        assertTrue(GameRules.validate(sample()).valid)
    }

    @Test fun rejectsUnbalancedColorCounts() {
        val invalid = BoardState.of(listOf(listOf(0, 0), listOf(1), emptyList()), 2, 2)
        assertFalse(GameRules.validate(invalid).valid)
    }

    @Test fun moveTransfersOnlyTopColorGroupAndFillsAvailableSpace() {
        val board = BoardState.of(listOf(listOf(0, 1, 1), listOf(1), emptyList()), 3, 2)
        val moved = GameRules.apply(board, 0, 1)!!
        assertEquals(listOf(0), moved.first.stacks[0])
        assertEquals(listOf(1, 1, 1), moved.first.stacks[1])
        assertEquals(2, moved.second.amount)
    }

    @Test fun rejectsMoveOntoDifferentColor() {
        assertNull(GameRules.apply(sample(), 0, 1))
    }

    @Test fun solvedRequiresEveryOccupiedTubeToBeFullAndMonochrome() {
        val solved = BoardState.of(listOf(listOf(0, 0), listOf(1, 1), emptyList()), 2, 2)
        val incomplete = BoardState.of(listOf(listOf(0), listOf(1, 1), listOf(0)), 2, 2)
        assertTrue(GameRules.isSolved(solved))
        assertFalse(GameRules.isSolved(incomplete))
    }

    @Test fun engineUndoAndRestartRestoreSnapshots() {
        val initial = BoardState.of(listOf(listOf(0), listOf(0, 1), listOf(1), emptyList()), 2, 2)
        val engine = GameEngine(initial)
        assertTrue(engine.move(1, 3))
        assertEquals(1, engine.moveCount)
        assertTrue(engine.undo())
        assertEquals(initial, engine.board)
        assertTrue(engine.move(0, 3))
        engine.restart()
        assertEquals(initial, engine.board)
        assertEquals(0, engine.moveCount)
    }

    @Test fun invalidMoveDoesNotChangeBoardOrMoveCount() {
        val engine = GameEngine(sample())
        val before = engine.board
        assertFalse(engine.move(0, 1))
        assertEquals(before, engine.board)
        assertEquals(0, engine.moveCount)
    }
}
