package com.example

import java.security.MessageDigest

/**
 * FiberHome HG6145F1 (Algérie Télécom) admin password generator.
 *
 * The algorithm is not original to this project. It comes from the published work of
 * theeyepatch07 (HG6145F1_PasswordGen, MIT) and was confirmed by decompiling that app
 * (class com.example.fiberhome.MainActivity, method generateAdminPass) and by the
 * extraction published by rainxh11 (AlgerieTelecomRouterPassword, MIT).
 *
 * Steps: normalize the MAC to "AA:BB:CC:DD:EE:FF", MD5 the string "<MAC>AEJLY", use the
 * first 20 hex digits to build 16 characters, then overwrite 4 positions taken from the
 * last 4 hex digits.
 */
object Hg6145f1AdminPassword {

    private const val UPPERCASE_CHARACTERS = "ACDFGHJMNPRSTUWXY"
    private const val LOWERCASE_CHARACTERS = "abcdfghjkmpstuwxy"
    private const val DIGIT_CHARACTERS = "2345679"
    private const val SPECIAL_CHARACTERS = "!@$&%"
    private const val HEX_DIGITS = "0123456789abcdef"

    private const val MAC_SALT = "AEJLY"
    private const val MAC_HEX_LENGTH = 12
    private const val MAC_GROUP_LENGTH = 2
    private const val PASSWORD_LENGTH = 16
    private const val HASH_HEX_DIGITS_USED = 20
    private const val OVERWRITE_COUNT = 4

    private const val UPPERCASE_SIZE = 17
    private const val LOWERCASE_SIZE = 17
    private const val DIGIT_SIZE = 7
    private const val SPECIAL_SIZE = 5

    private val MAC_SUFFIX_REGEX = Regex("[0-9a-fA-F]{6}(?![0-9a-fA-F])")

    /**
     * Formats [rawMac] as "AA:BB:CC:DD:EE:FF". Accepts ':', '-', '.', whitespace or no
     * separators. Returns null when the input is not exactly 12 hex digits.
     */
    fun formatMac(rawMac: String): String? {
        val compact = compactHex(rawMac) ?: return null
        return compact.chunked(MAC_GROUP_LENGTH).joinToString(":") { group -> group.uppercase() }
    }

    /**
     * Returns the HG6145F1 admin password for [rawMac], or null when the MAC is not valid.
     */
    fun generate(rawMac: String): String? {
        val mac = formatMac(rawMac) ?: return null
        val hash = md5Hex(mac + MAC_SALT)
        val values = IntArray(HASH_HEX_DIGITS_USED) { index -> hash[index].digitToInt(16) }

        val password = CharArray(PASSWORD_LENGTH) { index -> characterFor(values[index]) }

        val positions = IntArray(OVERWRITE_COUNT) { index ->
            (values[PASSWORD_LENGTH + index] + 1) % PASSWORD_LENGTH
        }
        for (index in positions.indices) {
            while ((0 until index).any { earlier -> positions[earlier] == positions[index] }) {
                positions[index] = (positions[index] + 1) % PASSWORD_LENGTH
            }
        }

        password[positions[0]] = UPPERCASE_CHARACTERS[(values[16] * 2) % UPPERCASE_SIZE]
        password[positions[1]] = LOWERCASE_CHARACTERS[((values[17] * 2) + 1) % LOWERCASE_SIZE]
        password[positions[2]] = DIGIT_CHARACTERS[DIGIT_SIZE - 1 - (values[18] % DIGIT_SIZE)]
        password[positions[3]] = SPECIAL_CHARACTERS[SPECIAL_SIZE - 1 - (values[19] % SPECIAL_SIZE)]

        return String(password)
    }

    /**
     * The MAC that the vendor password is derived from is not always the MAC printed on the
     * label. The reference app adjusts the MAC it reads from the running router the same way:
     * the second octet goes down by one, and the last three octets are replaced by the six hex
     * characters in the network name (fh_XXXXXX, or the part before a "_5G" suffix).
     *
     * Returns the adjusted MAC, or null when [ssid] holds no usable hex suffix.
     */
    fun adjustForSsid(rawMac: String, ssid: String): String? {
        val mac = formatMac(rawMac) ?: return null
        val suffix = ssidSuffix(ssid) ?: return null
        val octets = mac.split(":").toMutableList()
        val second = octets[1].toInt(16)
        octets[1] = "%02X".format((second - 1 + 256) % 256)
        octets[3] = suffix.substring(0, 2).uppercase()
        octets[4] = suffix.substring(2, 4).uppercase()
        octets[5] = suffix.substring(4, 6).uppercase()
        return octets.joinToString(":")
    }

    /** Returns the six hex characters at the end of [ssid], ignoring a "_5G" style suffix. */
    fun ssidSuffix(ssid: String): String? {
        var clean = ssid.replace("\"", "").trim()
        if (clean.isEmpty()) return null
        clean = clean.replace(Regex("[_\\-]?(?i:5g)$"), "")
        val matches = MAC_SUFFIX_REGEX.findAll(clean).toList()
        val last = matches.lastOrNull() ?: return null
        return last.value.lowercase()
    }

    private fun characterFor(value: Int): Char = when (value % 4) {
        0 -> UPPERCASE_CHARACTERS[(value * 2) % UPPERCASE_SIZE]
        1 -> LOWERCASE_CHARACTERS[((value * 2) + 1) % LOWERCASE_SIZE]
        2 -> DIGIT_CHARACTERS[DIGIT_SIZE - 1 - (value % DIGIT_SIZE)]
        else -> SPECIAL_CHARACTERS[SPECIAL_SIZE - 1 - (value % SPECIAL_SIZE)]
    }

    private fun compactHex(rawMac: String): String? {
        val compact = StringBuilder(MAC_HEX_LENGTH)
        for (character in rawMac) {
            when {
                character in '0'..'9' || character in 'a'..'f' || character in 'A'..'F' ->
                    compact.append(character)

                character == ':' || character == '-' || character == '.' || character.isWhitespace() ->
                    Unit

                else -> return null
            }
        }
        if (compact.length != MAC_HEX_LENGTH) return null
        return compact.toString()
    }

    private fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.US_ASCII))
        val hex = StringBuilder(digest.size * 2)
        for (byte in digest) {
            val value = byte.toInt() and 0xFF
            hex.append(HEX_DIGITS[value ushr 4]).append(HEX_DIGITS[value and 0x0F])
        }
        return hex.toString()
    }
}
