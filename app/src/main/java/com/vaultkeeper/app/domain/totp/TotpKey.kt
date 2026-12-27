package com.vaultkeeper.app.domain.totp

import java.net.URLDecoder
import java.nio.ByteBuffer
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

// LEARN: The key behind a six-digit code that changes every 30 seconds, and the arithmetic that
// turns it into one. This is RFC 6238: an HMAC over "how many periods since 1970", cut down to a few
// digits. The site does the same sum with its own copy of the key, so nothing is ever fetched, which
// is what lets an app with no internet permission do it at all.
//
// A site hands the key over as a QR code with a line of text underneath, or as an otpauth:// link.
// Only the text and the link are accepted here. Reading the QR code needs the camera, and that would
// be a fourth permission for an app whose short list of permissions is most of its privacy policy.
//
// Two things people paste are refused on purpose. A counter-based key (otpauth://hotp) moves on by
// one each time it is used, and a copy that falls behind locks its owner out. Steam's codes are made
// of letters by a method of its own. Showing either as an ordinary code would look right and fail.
data class TotpKey(
    /** Base32, upper case, without spaces or padding. */
    val secret: String,
    val algorithm: Algorithm = Algorithm.SHA1,
    val digits: Int = DEFAULT_DIGITS,
    val periodSeconds: Int = DEFAULT_PERIOD_SECONDS,
) {
    enum class Algorithm(val macName: String) {
        SHA1("HmacSHA1"),
        SHA256("HmacSHA256"),
        SHA512("HmacSHA512"),
    }

    /** The code for the moment [atMillis], with the zeros in front that make it the right length. */
    fun codeAt(atMillis: Long): String {
        val counter = Math.floorDiv(atMillis, periodMillis)
        val hash = Mac.getInstance(algorithm.macName).run {
            init(SecretKeySpec(decodeBase32(secret), this@TotpKey.algorithm.macName))
            doFinal(ByteBuffer.allocate(Long.SIZE_BYTES).putLong(counter).array())
        }
        // The last four bits say where in the hash to read. The top bit of what is read is dropped,
        // so that languages with and without unsigned numbers agree on the answer.
        val offset = hash.last().toInt() and 0xF
        val number = ByteBuffer.wrap(hash, offset, Int.SIZE_BYTES).int and Int.MAX_VALUE
        return String.format(Locale.ROOT, "%010d", number).takeLast(digits)
    }

    /** How long the code for [atMillis] still counts, rounded up so that it never reads zero. */
    fun secondsLeftAt(atMillis: Long): Int {
        val used = Math.floorMod(atMillis, periodMillis)
        return ((periodMillis - used + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND).toInt()
    }

    /** The whole key as a link, which is how it is stored and how other apps read it. */
    fun toUri(): String =
        "$URI_START?secret=$secret&algorithm=${algorithm.name}&digits=$digits&period=$periodSeconds"

    /** What to put in a text field: the bare key if that says everything, and the link if not. */
    fun toText(): String = if (this == TotpKey(secret)) secret else toUri()

    private val periodMillis: Long get() = periodSeconds * MILLIS_PER_SECOND

    companion object {
        private const val DEFAULT_DIGITS = 6
        private const val DEFAULT_PERIOD_SECONDS = 30
        private const val MILLIS_PER_SECOND = 1_000L

        private const val URI_START = "otpauth://totp/"
        private const val BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        private const val BITS_PER_CHARACTER = 5

        /**
         * The shortest key taken without a link around it. No site gives out one this short, and
         * a shorter one is most likely the six-digit code itself, typed into the wrong box.
         */
        private const val MIN_TYPED_LENGTH = 10

        /** Reads what a site shows when it sets up one-time codes, or null if it is not that. */
        fun parse(text: String): TotpKey? {
            val trimmed = text.trim()
            return when {
                trimmed.startsWith(URI_START, ignoreCase = true) -> fromUri(trimmed)
                "://" in trimmed -> null
                else -> secretOrNull(trimmed)?.takeIf { it.length >= MIN_TYPED_LENGTH }?.let(::TotpKey)
            }
        }

        private fun fromUri(uri: String): TotpKey? {
            val values = uri.substringAfter('?', "").substringBefore('#').split('&').associate {
                it.substringBefore('=').lowercase() to decode(it.substringAfter('=', ""))
            }
            // Something this app does not know is refused and not replaced by the usual value: the
            // codes would be wrong, and nothing on the screen would say so.
            return TotpKey(
                secret = secretOrNull(values["secret"].orEmpty()) ?: return null,
                algorithm = values["algorithm"].ifGiven(Algorithm.SHA1) { name ->
                    val plain = name.uppercase().removePrefix("HMAC").replace("-", "")
                    Algorithm.entries.firstOrNull { it.name == plain }
                } ?: return null,
                digits = values["digits"].ifGiven(DEFAULT_DIGITS) { it.toIntOrNull()?.takeIf { n -> n in 6..8 } }
                    ?: return null,
                periodSeconds = values["period"].ifGiven(DEFAULT_PERIOD_SECONDS) {
                    it.toIntOrNull()?.takeIf { n -> n in 1..3_600 }
                } ?: return null,
            )
        }

        private inline fun <T> String?.ifGiven(otherwise: T, read: (String) -> T?): T? =
            if (isNullOrBlank()) otherwise else read(this)

        /** Sites print keys in groups of four, in either case, and some pad them. */
        private fun secretOrNull(text: String): String? = text
            .filterNot { it.isWhitespace() || it == '-' }
            .trimEnd('=')
            .uppercase()
            .takeIf { it.length > 1 && it.all(BASE32::contains) }

        private fun decode(value: String): String = try {
            URLDecoder.decode(value, "UTF-8")
        } catch (_: IllegalArgumentException) {
            // A stray percent sign. What it stands in will not be a key, and is refused as one.
            value
        }

        private fun decodeBase32(text: String): ByteArray {
            val bytes = ByteArray(text.length * BITS_PER_CHARACTER / Byte.SIZE_BITS)
            var buffer = 0
            var bits = 0
            var next = 0
            for (character in text) {
                buffer = (buffer shl BITS_PER_CHARACTER) or BASE32.indexOf(character)
                bits += BITS_PER_CHARACTER
                if (bits >= Byte.SIZE_BITS) {
                    bits -= Byte.SIZE_BITS
                    bytes[next++] = (buffer shr bits).toByte()
                }
            }
            return bytes
        }
    }
}
