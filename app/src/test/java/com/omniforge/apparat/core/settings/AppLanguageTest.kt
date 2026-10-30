package com.omniforge.apparat.core.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLanguageTest {
    @Test
    fun `no stored language follows the phone`() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.offeredTag(""))
    }

    @Test
    fun `a regional tag counts as its language`() {
        assertEquals("hi", AppLanguage.offeredTag("hi-IN"))
        assertEquals("en", AppLanguage.offeredTag("en-US"))
    }

    @Test
    fun `only the first of several tags counts`() {
        assertEquals("hi", AppLanguage.offeredTag("hi-IN,en-US"))
    }

    @Test
    fun `a language the app does not offer follows the phone`() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.offeredTag("fr-FR"))
        // Starts like "hi" but is a different language.
        assertEquals(AppLanguage.SYSTEM, AppLanguage.offeredTag("hif-FJ"))
    }
}
