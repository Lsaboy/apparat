package com.omniforge.apparat.engine.pdf

// The page list for Organize PDF. The screen edits a list of PageOps (which page of the original
// goes here, and how much to turn it) and the engine writes the pages out in that order. Pages are
// picked by their place in the original file, which stays the same however they're moved, so a
// selection survives a move. Kept free of Android types so they can be unit-tested.

/** One page of the result: page [sourceIndex] of the original, turned [rotation] degrees clockwise. */
data class PageOp(val sourceIndex: Int, val rotation: Int = 0)

/** Every page in its original order, unturned. */
fun identityOps(pageCount: Int): List<PageOp> = List(pageCount) { PageOp(it) }

/** [current] turned by [delta] degrees, kept in 0..359. */
fun addRotation(current: Int, delta: Int): Int = ((current + delta) % 360 + 360) % 360

/** True when [ops] would give back the original file. */
fun isUnchanged(ops: List<PageOp>, pageCount: Int): Boolean = ops == identityOps(pageCount)

/** Turns the [selected] pages by [delta] degrees. */
fun rotatePages(ops: List<PageOp>, selected: Set<Int>, delta: Int): List<PageOp> =
    ops.map { if (it.sourceIndex in selected) it.copy(rotation = addRotation(it.rotation, delta)) else it }

/** Drops the [selected] pages. */
fun deletePages(ops: List<PageOp>, selected: Set<Int>): List<PageOp> =
    ops.filterNot { it.sourceIndex in selected }

/**
 * Moves each [selected] page one place earlier ([step] -1) or later (+1). Pages already at the end
 * stay put, and so do the selected pages bunched up behind them, so a block keeps its shape.
 */
fun movePages(ops: List<PageOp>, selected: Set<Int>, step: Int): List<PageOp> {
    val list = ops.toMutableList()
    val indices = if (step < 0) list.indices else list.indices.reversed()
    for (i in indices) {
        if (list[i].sourceIndex !in selected) continue
        val j = i + step
        if (j !in list.indices || list[j].sourceIndex in selected) continue
        list[i] = list[j].also { list[j] = list[i] }
    }
    return list
}

/** Throws if [ops] can't be written from a file of [pageCount] pages. */
fun checkPageOps(ops: List<PageOp>, pageCount: Int) {
    require(ops.isNotEmpty()) { "Keep at least one page" }
    require(ops.map { it.sourceIndex }.toSet().size == ops.size) { "A page is listed twice" }
    require(ops.all { it.sourceIndex in 0 until pageCount }) { "That page isn't in this PDF" }
    require(ops.all { it.rotation % 90 == 0 }) { "Pages can only be turned in quarter turns" }
}
