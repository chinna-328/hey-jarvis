package com.screentalk.capture

import com.screentalk.capture.PrivacyFilter.HIDDEN
import com.screentalk.capture.PrivacyFilter.mask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyFilterTest {
    @Test
    fun otpsAreHidden() {
        assertEquals("Your OTP is $HIDDEN. Do not share.", mask("Your OTP is 482913. Do not share."))
        assertEquals("$HIDDEN is your verification code for Swiggy", mask("4829 is your verification code for Swiggy"))
        assertEquals("Use code: $HIDDEN to log in", mask("Use code: 77812 to log in"))
        assertEquals("Login code $HIDDEN", mask("Login code 123 456"))
    }

    @Test
    fun cardsAndCvvAreHidden() {
        assertEquals("Card $HIDDEN exp 12/29", mask("Card 4111 1111 1111 1111 exp 12/29"))
        assertEquals("CVV: $HIDDEN", mask("CVV: 123"))
    }

    @Test
    fun idsAreHidden() {
        assertEquals("Aadhaar $HIDDEN", mask("Aadhaar 2341 2341 2346")) // valid Verhoeff check digit
        assertEquals("PAN $HIDDEN", mask("PAN ABCDE1234F"))
        assertEquals("Pay to $HIDDEN now", mask("Pay to ravi.k@okaxis now"))
    }

    @Test
    fun ordinaryTextIsUntouched() {
        val ok = listOf(
            "Meeting at 10:30 on 12/11/2026",
            "Price ₹1,299.00, order #40921",
            "Call me on 9876543210",
            "+91 98765 43210",
            "Mail ravi@gmail.com",
            "Year 2026, 3 items, 45 minutes",
            "Tracking 123456789012", // 12 digits, fails the Aadhaar check
            "The code review is done"
        )
        ok.forEach { assertEquals(it, mask(it)) }
    }

    @Test
    fun privateApps() {
        assertTrue(PrivacyFilter.isPrivateApp("com.phonepe.app"))
        assertTrue(PrivacyFilter.isPrivateApp("com.example.mybank.mobile"))
        assertTrue(PrivacyFilter.isPrivateApp("com.whatsapp", userApps = setOf("com.whatsapp")))
        assertFalse(PrivacyFilter.isPrivateApp("com.whatsapp"))
        assertFalse(PrivacyFilter.isPrivateApp("com.google.android.youtube"))
    }

    @Test
    fun checksums() {
        assertTrue(PrivacyFilter.luhn("4111111111111111"))
        assertFalse(PrivacyFilter.luhn("4111111111111112"))
        assertTrue(PrivacyFilter.verhoeff("234123412346"))
        assertFalse(PrivacyFilter.verhoeff("234123412345"))
    }
}
