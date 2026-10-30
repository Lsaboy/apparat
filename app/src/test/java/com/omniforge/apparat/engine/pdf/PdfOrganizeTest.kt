package com.omniforge.apparat.engine.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfOrganizeTest {

    private fun order(ops: List<PageOp>) = ops.map { it.sourceIndex }

    @Test
    fun addRotationWrapsBothWays() {
        assertEquals(90, addRotation(0, 90))
        assertEquals(270, addRotation(0, -90))
        assertEquals(0, addRotation(270, 90))
        assertEquals(180, addRotation(-180, 0))
        assertEquals(90, addRotation(450, 0))
    }

    @Test
    fun moveSinglePage() {
        val ops = identityOps(4)
        assertEquals(listOf(0, 2, 1, 3), order(movePages(ops, setOf(2), -1)))
        assertEquals(listOf(0, 2, 1, 3), order(movePages(ops, setOf(1), 1)))
    }

    @Test
    fun moveBlockKeepsItsShape() {
        val ops = identityOps(5)
        assertEquals(listOf(0, 2, 3, 1, 4), order(movePages(ops, setOf(2, 3), -1)))
        assertEquals(listOf(0, 1, 4, 2, 3), order(movePages(ops, setOf(2, 3), 1)))
    }

    @Test
    fun blockAtTheEndStaysPut() {
        val ops = identityOps(4)
        assertEquals(listOf(0, 1, 2, 3), order(movePages(ops, setOf(0, 1), -1)))
        assertEquals(listOf(0, 1, 2, 3), order(movePages(ops, setOf(3), 1)))
        // The front page can't move, but a separate one behind it still does.
        assertEquals(listOf(0, 2, 1, 3), order(movePages(ops, setOf(0, 2), -1)))
    }

    @Test
    fun moveKeepsRotation() {
        val ops = rotatePages(identityOps(3), setOf(2), 90)
        val moved = movePages(ops, setOf(2), -1)
        assertEquals(PageOp(2, 90), moved[1])
    }

    @Test
    fun rotateOnlyTouchesSelected() {
        val ops = rotatePages(identityOps(3), setOf(0, 2), -90)
        assertEquals(listOf(PageOp(0, 270), PageOp(1, 0), PageOp(2, 270)), ops)
        assertEquals(PageOp(0, 0), rotatePages(ops, setOf(0), 90)[0])
    }

    @Test
    fun deleteDropsSelected() {
        assertEquals(listOf(1, 3), order(deletePages(identityOps(4), setOf(0, 2))))
    }

    @Test
    fun unchangedOnlyForTheOriginal() {
        assertTrue(isUnchanged(identityOps(3), 3))
        assertFalse(isUnchanged(rotatePages(identityOps(3), setOf(1), 90), 3))
        assertFalse(isUnchanged(deletePages(identityOps(3), setOf(1)), 3))
        assertFalse(isUnchanged(movePages(identityOps(3), setOf(1), 1), 3))
        // Four quarter turns come back round.
        var ops = identityOps(2)
        repeat(4) { ops = rotatePages(ops, setOf(0), 90) }
        assertTrue(isUnchanged(ops, 2))
    }

    @Test
    fun checkPageOpsRejectsBadLists() {
        checkPageOps(listOf(PageOp(1, 90), PageOp(0)), 2)
        assertBad { checkPageOps(emptyList(), 2) }
        assertBad { checkPageOps(listOf(PageOp(0), PageOp(0)), 2) }
        assertBad { checkPageOps(listOf(PageOp(2)), 2) }
        assertBad { checkPageOps(listOf(PageOp(0, 45)), 2) }
    }

    private fun assertBad(block: () -> Unit) {
        try {
            block()
        } catch (e: IllegalArgumentException) {
            return
        }
        throw AssertionError("expected IllegalArgumentException")
    }
}
