package com.example.security

/** Basic local PIN quality checks; the encoded secret is always produced by [SecurityCrypto]. */
object SecurityPinPolicy {
    fun isValid(pin: String): Boolean {
        if (pin.length !in 6..12 || !pin.all(Char::isDigit)) return false
        if (pin.all { it == pin.first() }) return false
        val digits = pin.map { it.digitToInt() }
        val ascending = digits.zipWithNext().all { (a, b) -> b == (a + 1) % 10 }
        val descending = digits.zipWithNext().all { (a, b) -> b == (a + 9) % 10 }
        return !ascending && !descending
    }
}
