package com.example

import com.example.security.SecurityPinPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityPinPolicyTest {
    @Test
    fun acceptsSixToTwelveDigitPinsOnly() {
        assertTrue(SecurityPinPolicy.isValid("472918"))
        assertTrue(SecurityPinPolicy.isValid("42819637"))
        assertFalse(SecurityPinPolicy.isValid("12345"))
        assertFalse(SecurityPinPolicy.isValid("1234567890123"))
        assertFalse(SecurityPinPolicy.isValid("12a456"))
    }

    @Test
    fun rejectsCommonRepeatedAndSequentialPins() {
        assertFalse(SecurityPinPolicy.isValid("111111"))
        assertFalse(SecurityPinPolicy.isValid("123456"))
        assertFalse(SecurityPinPolicy.isValid("654321"))
        assertTrue(SecurityPinPolicy.isValid("135790"))
    }
}
