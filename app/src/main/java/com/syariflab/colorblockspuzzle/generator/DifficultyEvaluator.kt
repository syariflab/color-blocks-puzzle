package com.syariflab.colorblockspuzzle.generator

import com.syariflab.colorblockspuzzle.core.BoardState
import com.syariflab.colorblockspuzzle.core.GameRules
import com.syariflab.colorblockspuzzle.core.PuzzleSolver
import com.syariflab.colorblockspuzzle.core.SolverStatus
import kotlin.system.nanoTime

data class DifficultyMetrics(
    val minimumSolutionDepth: Int?,
    val exploredStates: Long,
    val averageBranchingFactor: Double,
    val maximumBranchingFactor: Int,
    val forcedMoveStates: Long,
    val deadEndStates: Long,
    val colorFragmentation: Int,
    val buriedColorGroups: Int,
    val complete: Boolean
)

/**
 * Bounded state-space analysis. Incomplete analysis is explicitly marked and must
 * not be treated as a final difficulty rating.
 */
class DifficultyEvaluator(
    private val maxStates: Long = 100_000,
    private val timeoutMillis: Long = 3_000,
    private val solver: PuzzleSolver = PuzzleSolver()
) {
    private data class Node(val board: BoardState)

    init {
        require(maxStates > 0)
        require(timeoutMillis > 0)
    }

    fun evaluate(start: BoardState): DifficultyMetrics {
        val solution = solver.solve(start)
        if (solution.status != SolverStatus.SOLVED) {
            return DifficultyMetrics(null, solution.expandedStates, 0.0, 0, 0, 0,
                fragmentation(start), buriedGroups(start), false)
        }

        val started = nanoTime()
        val timeoutNanos = timeoutMillis * 1_000_000L
        val queue = ArrayDeque<Node>()
        val visited = HashSet<String>()
        queue.addLast(Node(start.deepCopy()))
        visited += GameRules.key(start)
        var expanded = 0L
        var branchTotal = 0L
        var maxBranch = 0
        var forced = 0L
        var deadEnds = 0L
        var complete = true

        while (queue.isNotEmpty()) {
            if (expanded >= maxStates || nanoTime() - started >= timeoutNanos) {
                complete = false
                break
            }
            val board = queue.removeFirst().board
            expanded++
            val moves = GameRules.legalMoves(board)
            branchTotal += moves.size
            maxBranch = maxOf(maxBranch, moves.size)
            if (!GameRules.isSolved(board)) {
                if (moves.size == 1) forced++
                if (moves.isEmpty()) deadEnds++
            }
            val equivalentDestinations = HashSet<String>()
            for (move in moves) {
                val signature = board.stacks[move.to].joinToString(",")
                if (!equivalentDestinations.add(signature)) continue
                val next = GameRules.apply(board, move) ?: continue
                val key = GameRules.key(next)
                if (visited.add(key)) queue.addLast(Node(next))
            }
        }

        return DifficultyMetrics(
            minimumSolutionDepth = solution.solution.size,
            exploredStates = expanded,
            averageBranchingFactor = if (expanded == 0L) 0.0 else branchTotal.toDouble() / expanded,
            maximumBranchingFactor = maxBranch,
            forcedMoveStates = forced,
            deadEndStates = deadEnds,
            colorFragmentation = fragmentation(start),
            buriedColorGroups = buriedGroups(start),
            complete = complete && queue.isEmpty()
        )
    }

    private fun fragmentation(board: BoardState): Int =
        (0 until board.colorCount).sumOf { color -> (board.stacks.count { color in it } - 1).coerceAtLeast(0) }

    private fun buriedGroups(board: BoardState): Int = board.stacks.sumOf { stack ->
        stack.indices.count { index -> index < stack.lastIndex && stack[index] != stack[index + 1] }
    }
}
