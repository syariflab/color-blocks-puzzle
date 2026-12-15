package com.syariflab.colorblockspuzzle.core

/** A committed transfer of [amount] top blocks from [from] to [to]. */
data class Move(
    val from: Int,
    val to: Int,
    val color: Int,
    val amount: Int
)
