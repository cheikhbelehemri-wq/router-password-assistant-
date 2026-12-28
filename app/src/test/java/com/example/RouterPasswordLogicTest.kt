package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Small logic tests only: the verified HG6145F1 password vectors and how the SSID hex suffix
 * is taken. No UI or screenshot tests.
 */
class RouterPasswordLogicTest {

  private val hexMap: Map<Char, Char> =
    AppPreferencesRepository.getDefaultHexPairsList()
      .let { AppPreferencesRepository.getHexMapFromPairs(it) }

  @Test
  fun adminPassword_matchesVerifiedVectors() {
    assertEquals("UN6p56YYx95@&&A&", Hg6145f1AdminPassword.generate("AA:BB:CC:DD:EE:FF"))
    assertEquals("ANd7Y\$%5@Y\$99s5S", Hg6145f1AdminPassword.generate("A4:2A:71:35:C7:3E"))
    assertEquals("wp&s%6NT2@sNsc%\$", Hg6145f1AdminPassword.generate("D8:32:14:AB:CD:EF"))
    assertEquals("tcd255cc9Y\$d@\$pS", Hg6145f1AdminPassword.generate("00:1F:A4:11:22:33"))
    assertNull(Hg6145f1AdminPassword.generate("not a mac"))
  }

  @Test
  fun ssidHexSuffix_takesFirstSixHexCharacters() {
    val twelve = parseSSID("MyNet1a2b3c4d5e6f", emptyList(), hexMap, false, emptyList())
    assertEquals("1a2b3c", twelve.hexPart)

    val six = parseSSID("MyNet1a2b3c", emptyList(), hexMap, false, emptyList())
    assertEquals("1a2b3c", six.hexPart)
  }

  @Test
  fun ssidSuffix_ignoresBandMarker() {
    assertEquals("1a2b3c", Hg6145f1AdminPassword.ssidSuffix("fh_1a2b3c_5G"))
    assertEquals("1a2b3c", Hg6145f1AdminPassword.ssidSuffix("fh_1a2b3c"))
  }
}
