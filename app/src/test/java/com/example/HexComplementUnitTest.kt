package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HexComplementUnitTest {
    private val defaultHexMap = AppPreferencesRepository.getDefaultHexMap()
    private val defaultPrefixes = AppPreferencesRepository.getDefaultPrefixPairs()
    private val defaultStripping = AppPreferencesRepository.getDefaultStrippingRules()

    @Test
    fun applyHexComplement_handlesLowerAndUpperCase() {
        assertEquals("a3da8f", applyHexComplement("5c2570", defaultHexMap, forceLowercase = true))
        assertEquals("A3da8F", applyHexComplement("5C2570", defaultHexMap, forceLowercase = false))
        assertEquals("", applyHexComplement("", defaultHexMap, forceLowercase = true))
    }

    @Test
    fun sanitizeSSID_stripsEnabledRulesOnly() {
        val rules = listOf(
            StrippingRuleItem(id = "1", pattern = "_5g", isEnabled = true),
            StrippingRuleItem(id = "2", pattern = "#", isEnabled = false)
        )
        assertEquals("fh_5c2570#", sanitizeSSID("fh_5c2570_5g#", rules))
    }

    @Test
    fun parseSSID_swapsKnownPrefixAndStripsSuffix() {
        val res = parseSSID(
            ssid = "fh_5c2570_5g",
            prefixPairs = prepareActivePrefixes(defaultPrefixes),
            hexMap = defaultHexMap,
            forceLowercase = true,
            strippingRules = defaultStripping,
            preSortedActivePairs = true
        )
        assertTrue(res.isValid)
        assertFalse(res.isError)
        assertEquals("5c2570", res.hexPart)
        assertEquals("wlana3da8f", res.suggestedPassword)
    }

    @Test
    fun parseSSID_matchesFallbackRegexPatterns() {
        val res = parseSSID(
            ssid = "Router-67f0a2",
            prefixPairs = defaultPrefixes,
            hexMap = defaultHexMap,
            forceLowercase = true,
            strippingRules = defaultStripping
        )
        assertTrue(res.isValid)
        assertEquals("67f0a2", res.hexPart)
        assertEquals("980f5d", res.suggestedPassword)
    }

    @Test
    fun parseSSID_rejectsUnsupportedFormat() {
        val res = parseSSID(
            ssid = "Connected_Network",
            prefixPairs = defaultPrefixes,
            hexMap = defaultHexMap,
            forceLowercase = true,
            strippingRules = defaultStripping
        )
        assertFalse(res.isValid)
        assertTrue(res.isError)
    }
}
