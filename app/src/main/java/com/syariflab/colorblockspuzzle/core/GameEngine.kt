package com.syariflab.colorblockspuzzle.core

/**
 * Stateful gameplay facade over the pure rules. Undo and restart are unlimited.
 * The engine never mutates a supplied BoardState.
 */
class GameEngine(initialBoard: BoardState) {
    private val initial = initialBoard.deepCopy()
    private val history = ArrayDeque<BoardState>()

    var board: BoardState = initialBoard.deepCopy()
        private set
    var moveCount: Int = 0
        private set

    init {
        require(GameRules.validate(initial).valid) {
            "Invalid initial board: ${GameRules.validate(initial).errors.joinToString()}"
        }
        require(!GameRules.isSolved(initial)) { "Initial puzzle must not already be solved." }
    }

    fun legalMoves(): List<Move> = GameRules.legalMoves(board)

    fun move(from: Int, to: Int): Boolean {
        val result = GameRules.apply(board, from, to) ?: return false
        history.addLast(board.deepCopy())
        board = result.first
        moveCount++
        return true
    }

    fun undo(): Boolean {
        if (history.isEmpty()) return false
        board = history.removeLast()
        moveCount = (moveCount - 1).coerceAtLeast(0)
        return true
    }

    fun restart() {
        board = initial.deepCopy()
        history.clear()
        moveCount = 0
    }

    fun isSolved(): Boolean = GameRules.isSolved(board)

    fun canUndo(): Boolean = history.isNotEmpty()

    fun initialBoard(): BoardState = initial.deepCopy()
}
