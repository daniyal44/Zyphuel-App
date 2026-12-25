package com.example

import com.example.util.AppLanguageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLanguageManagerCoverageTest {
    @Test
    fun reportsDirectDictionaryCoverageWithoutCountingFallbackAsNative() {
        assertTrue(AppLanguageManager.getDirectTranslationCount("ur") > 0)
        assertEquals(0, AppLanguageManager.getDirectTranslationCount("bal"))
        assertTrue(AppLanguageManager.getTranslationCoveragePercent("ur") > 0)
        assertEquals(0, AppLanguageManager.getTranslationCoveragePercent("bal"))
    }

    @Test
    fun reportsTheActualTranslationSourceForDirectFallbackAndEnglishStrings() {
        assertEquals("ur", AppLanguageManager.translationSourceCode("nav_home", "ur"))
        assertEquals("ur", AppLanguageManager.translationSourceCode("nav_home", "bal"))
        assertEquals("en", AppLanguageManager.translationSourceCode("key_not_in_dictionary", "ur"))
    }

    @Test
    fun languageChoicesExposeCoverageAndDoNotClaimEnglishFallbackIsNative() {
        val urdu = AppLanguageManager.getLanguageCoverage("ur")
        assertTrue(urdu.hasDirectTranslations)
        assertFalse(urdu.usesEnglishOnlyFallback)

        val balochi = AppLanguageManager.getLanguageCoverage("bal")
        assertFalse(balochi.hasDirectTranslations)
        assertTrue(balochi.usesEnglishOnlyFallback)
        assertTrue(balochi.fallbackLanguageCode == "ur")
    }
}
