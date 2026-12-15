package com.syariflab.colorblockspuzzle.core


enum class SolverStatus { SOLVED, UNSOLVABLE, LIMIT_REACHED, INVALID_BOARD }

data class SolverResult(
    val status: SolverStatus,
    val solution: List<Move> = emptyList(),
    val expandedStates: Long = 0,
    val elapsedNanos: Long = 0
)

/** Breadth-first exact-rule solver. A solved result contains a shortest move sequence. */
class PuzzleSolver(
    private val maxExpandedStates: Long = 500_000,
    private val timeoutMillis: Long = 5_000
) {
    private data class Node(val board: BoardState, val path: List<Move>)

    init {
        require(maxExpandedStates > 0)
        require(timeoutMillis > 0)
    }

    fun solve(start: BoardState): SolverResult {
        val started = System.nanoTime()
        val validation = GameRules.validate(start)
        if (!validation.valid) {
            return SolverResult(SolverStatus.INVALID_BOARD, elapsedNanos = System.nanoTime() - started)
        }
        if (GameRules.isSolved(start)) {
            return SolverResult(SolverStatus.SOLVED, elapsedNanos = System.nanoTime() - started)
        }

        val queue = ArrayDeque<Node>()
        val visited = HashSet<String>()
        queue.addLast(Node(start.deepCopy(), emptyList()))
        visited += GameRules.key(start)
        var expanded = 0L
        val timeoutNanos = timeoutMillis * 1_000_000L

        while (queue.isNotEmpty()) {
            if (expanded >= maxExpandedStates || System.nanoTime() - started >= timeoutNanos) {
                return SolverResult(SolverStatus.LIMIT_REACHED, expandedStates = expanded, elapsedNanos = System.nanoTime() - started)
            }
            val node = queue.removeFirst()
            expanded++
            val equivalentDestinations = HashSet<String>()
            for (move in GameRules.legalMoves(node.board)) {
                val destination = node.board.stacks[move.to]
                val signature = destination.joinToString(",")
                if (!equivalentDestinations.add(signature)) continue
                val next = GameRules.apply(node.board, move) ?: continue
                val path = node.path + move
                if (GameRules.isSolved(next)) {
                    return SolverResult(SolverStatus.SOLVED, path, expanded, System.nanoTime() - started)
                }
                if (visited.add(GameRules.key(next))) queue.addLast(Node(next, path))
            }
        }
        return SolverResult(SolverStatus.UNSOLVABLE, expandedStates = expanded, elapsedNanos = System.nanoTime() - started)
    }
}
