package com.omniforge.apparat.engine.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NewPasswordProblemTest {

    @Test
    fun `matching password of four or more characters is fine`() {
        assertNull(newPasswordProblem("abcd", "abcd"))
        assertNull(newPasswordProblem("पासवर्ड123", "पासवर्ड123"))
    }

    @Test
    fun `empty password asks for one`() {
        assertEquals("Enter a password", newPasswordProblem("", ""))
    }

    @Test
    fun `short password is refused before the mismatch check`() {
        assertEquals("Use at least 4 characters", newPasswordProblem("abc", "x"))
    }

    @Test
    fun `mismatch is reported`() {
        assertEquals("The passwords don't match", newPasswordProblem("abcd", "abce"))
    }

    @Test
    fun `control characters are refused`() {
        assertEquals("The password can't contain control characters", newPasswordProblem("ab\ncd", "ab\ncd"))
    }
}
