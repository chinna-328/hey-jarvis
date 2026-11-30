package com.screentalk.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class InitialsTest {
    @Test
    fun firstAndLastWord() {
        assertEquals("GK", initials("Guna Sai Kumar"))
        assertEquals("V", initials("  varun "))
        assertEquals("AB", initials("ann  bell"))
        assertEquals("", initials("   "))
    }
}
