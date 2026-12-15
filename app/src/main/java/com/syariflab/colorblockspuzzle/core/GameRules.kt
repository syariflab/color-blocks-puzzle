package com.syariflab.colorblockspuzzle.core

/**
 * Pure game rules shared by gameplay, solver, generator and validator.
 * Stack ordering is bottom-to-top.
 */
object GameRules {
    data class ValidationResult(val valid: Boolean, val errors: List<String>)

    fun validate(board: BoardState, requireEmptyTube: Boolean = true): ValidationResult {
        val errors = mutableListOf<String>()
        if (board.capacity <= 0) errors += "Capacity must be positive."
        if (board.colorCount <= 0) errors += "Color count must be positive."
        if (board.stacks.size != board.colorCount + 1) {
            errors += "Board must contain exactly colorCount + 1 tubes."
        }
        if (board.stacks.any { it.size > board.capacity }) errors += "A tube exceeds capacity."
        if (board.stacks.flatten().any { it !in 0 until board.colorCount }) {
            errors += "Board contains an invalid color ID."
        }
        if (requireEmptyTube && board.stacks.none { it.isEmpty() }) {
            errors += "At least one empty tube is required."
        }
        if (board.capacity > 0 && board.colorCount > 0) {
            for (color in 0 until board.colorCount) {
                val count = board.stacks.sumOf { stack -> stack.count { it == color } }
                if (count != board.capacity) {
                    errors += "Color $color occurs $count times; expected ${board.capacity}."
                }
            }
        }
        return ValidationResult(errors.isEmpty(), errors)
    }

    fun legalMoves(board: BoardState): List<Move> {
        if (!validate(board).valid) return emptyList()
        val moves = ArrayList<Move>()
        for (from in board.stacks.indices) {
            val source = board.stacks[from]
            if (source.isEmpty()) continue
            val color = source.last()
            val groupSize = source.asReversed().takeWhile { it == color }.size
            for (to in board.stacks.indices) {
                if (from == to) continue
                val destination = board.stacks[to]
                val free = board.capacity - destination.size
                if (free <= 0) continue
                if (destination.isNotEmpty() && destination.last() != color) continue
                val amount = minOf(groupSize, free)
                if (amount > 0) moves += Move(from, to, color, amount)
            }
        }
        return moves
    }

    fun apply(board: BoardState, move: Move): BoardState? {
        if (move.from !in board.stacks.indices || move.to !in board.stacks.indices) return null
        if (move.from == move.to || move.amount <= 0) return null
        val source = board.stacks[move.from]
        val destination = board.stacks[move.to]
        if (source.isEmpty() || destination.size >= board.capacity) return null
        val color = source.last()
        if (color != move.color) return null
        if (destination.isNotEmpty() && destination.last() != color) return null
        val groupSize = source.asReversed().takeWhile { it == color }.size
        val expectedAmount = minOf(groupSize, board.capacity - destination.size)
        if (move.amount != expectedAmount) return null

        val next = board.stacks.map { it.toMutableList() }
        repeat(expectedAmount) {
            next[move.to].add(next[move.from].removeAt(next[move.from].lastIndex))
        }
        return BoardState.of(next, board.capacity, board.colorCount)
    }

    fun apply(board: BoardState, from: Int, to: Int): Pair<BoardState, Move>? {
        if (from !in board.stacks.indices || to !in board.stacks.indices || from == to) return null
        val source = board.stacks[from]
        if (source.isEmpty()) return null
        val color = source.last()
        val groupSize = source.asReversed().takeWhile { it == color }.size
        val destination = board.stacks[to]
        val free = board.capacity - destination.size
        if (free <= 0 || (destination.isNotEmpty() && destination.last() != color)) return null
        val move = Move(from, to, color, minOf(groupSize, free))
        return apply(board, move)?.let { it to move }
    }

    fun isSolved(board: BoardState): Boolean = board.stacks.all { stack ->
        stack.isEmpty() || (stack.size == board.capacity && stack.all { it == stack.first() })
    }

    fun key(board: BoardState): String = buildString {
        append(board.capacity).append(':').append(board.colorCount).append('|')
        board.stacks.forEach { stack ->
            stack.forEach { append(it).append(',') }
            append(';')
        }
    }
}
