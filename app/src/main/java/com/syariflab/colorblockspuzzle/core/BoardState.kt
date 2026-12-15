package com.syariflab.colorblockspuzzle.core

/**
 * Immutable board snapshot. Each stack is ordered bottom-to-top; the last element is the top block.
 */
data class BoardState(
    val stacks: List<List<Int>>,
    val capacity: Int,
    val colorCount: Int
) {
    val totalBlocks: Int get() = stacks.sumOf { it.size }

    fun deepCopy(): BoardState = copy(stacks = stacks.map { it.toList() })

    companion object {
        fun of(stacks: List<List<Int>>, capacity: Int, colorCount: Int): BoardState =
            BoardState(stacks.map { it.toList() }, capacity, colorCount)
    }
}
