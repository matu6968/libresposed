package io.github.matu6968.libresposed.utils

import java.security.SecureRandom

object MacAddresses {
    sealed class Validation {
        data class Ok(val mac: String) : Validation()
        data object Malformed : Validation()
        data object AllZeros : Validation()
        data object Multicast : Validation()
    }

    private const val HEX_DIGITS = 12

    fun validate(input: String): Validation {
        val compact = input.filter { !it.isWhitespace() && it != ':' && it != '-' }
        if (compact.length != HEX_DIGITS || compact.any { it.digitToIntOrNull(16) == null }) {
            return Validation.Malformed
        }
        if (compact.all { it == '0' }) {
            return Validation.AllZeros
        }
        val first = compact.substring(0, 2).toInt(16)
        val mac = compact.chunked(2).joinToString(":") { it.uppercase() }
        if (first % 2 != 0) {
            return Validation.Multicast
        }
        return Validation.Ok(mac)
    }

    fun random(): String {
        val bytes = ByteArray(6)
        SecureRandom().nextBytes(bytes)
        bytes[0] = (bytes[0].toInt() and 0xFE).toByte()  // unicast
        if (bytes[5].toInt() == 0) {
            bytes[5] = 1  // avoid a trailing 00, like upstream
        }
        return bytes.joinToString(":") { "%02X".format(it.toInt() and 0xFF) }
    }

    /** Input filter for the MAC field: keeps at most 12 hex digits and drops everything else. */
    fun hexDigits(input: String): String {
        return input.filter { it.digitToIntOrNull(16) != null }.take(HEX_DIGITS)
    }

    fun pretty(mac: String): String {
        val canonical = when (val validation = validate(mac)) {
            is Validation.Ok -> validation.mac
            else -> mac.trim()
        }
        return canonical.split(":").joinToString(" : ")
    }
}
