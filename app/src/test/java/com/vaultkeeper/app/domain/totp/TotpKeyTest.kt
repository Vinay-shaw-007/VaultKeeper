package com.vaultkeeper.app.domain.totp

import com.vaultkeeper.app.domain.totp.TotpKey.Algorithm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TotpKeyTest {

    // The test table in RFC 6238, appendix B. The keys are the digits 1 to 0 repeated to 20, 32 and
    // 64 bytes; the table itself leaves the longer two out and an erratum puts them in.
    private val sha1 = TotpKey("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", Algorithm.SHA1, digits = 8)
    private val sha256 = TotpKey(
        "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZA",
        Algorithm.SHA256,
        digits = 8,
    )
    private val sha512 = TotpKey(
        "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ" +
            "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNA",
        Algorithm.SHA512,
        digits = 8,
    )

    @Test
    fun `gives the codes the standard gives`() {
        val expected = listOf(
            Triple(59L, sha1, "94287082"),
            Triple(59L, sha256, "46119246"),
            Triple(59L, sha512, "90693936"),
            Triple(1_111_111_109L, sha1, "07081804"),
            Triple(1_111_111_109L, sha256, "68084774"),
            Triple(1_111_111_109L, sha512, "25091201"),
            Triple(1_234_567_890L, sha1, "89005924"),
            Triple(1_234_567_890L, sha256, "91819424"),
            Triple(1_234_567_890L, sha512, "93441116"),
            Triple(20_000_000_000L, sha1, "65353130"),
            Triple(20_000_000_000L, sha256, "77737706"),
            Triple(20_000_000_000L, sha512, "47863826"),
        )
        for ((seconds, key, code) in expected) {
            assertEquals("${key.algorithm} at $seconds", code, key.codeAt(seconds * 1_000))
        }
    }

    @Test
    fun `a code keeps the zeros in front`() {
        assertEquals("081804", sha1.copy(digits = 6).codeAt(1_111_111_109_000))
    }

    @Test
    fun `counts down to the next code and never reads zero`() {
        assertEquals(30, sha1.secondsLeftAt(0))
        assertEquals(30, sha1.secondsLeftAt(999))
        assertEquals(1, sha1.secondsLeftAt(29_999))
        assertEquals(30, sha1.secondsLeftAt(30_000))
    }

    @Test
    fun `reads a key the way sites print it`() {
        assertEquals(TotpKey("JBSWY3DPEHPK3PXP"), TotpKey.parse("  jbsw y3dp ehpk 3pxp "))
        assertEquals(TotpKey("JBSWY3DPEHPK3PXP"), TotpKey.parse("JBSW-Y3DP-EHPK-3PXP"))
        assertEquals(TotpKey("JBSWY3DPEHPK3PXPJA"), TotpKey.parse("JBSWY3DPEHPK3PXPJA======"))
    }

    @Test
    fun `reads a link with everything in it`() {
        assertEquals(
            TotpKey("JBSWY3DPEHPK3PXP", Algorithm.SHA256, digits = 8, periodSeconds = 60),
            TotpKey.parse(
                "otpauth://totp/ACME%20Co:john@example.com?secret=JBSWY3DPEHPK3PXP&issuer=ACME%20Co" +
                    "&algorithm=SHA256&digits=8&period=60",
            ),
        )
    }

    @Test
    fun `fills in the usual values where a link leaves them out`() {
        assertEquals(TotpKey("JBSWY3DP"), TotpKey.parse("OTPAUTH://TOTP/x?SECRET=jbswy3dp"))
    }

    @Test
    fun `refuses what would give codes that look right and are not`() {
        listOf(
            "otpauth://hotp/x?secret=JBSWY3DPEHPK3PXP&counter=1",
            "steam://JBSWY3DPEHPK3PXP",
            "otpauth://totp/x?secret=JBSWY3DPEHPK3PXP&algorithm=MD5",
            "otpauth://totp/x?secret=JBSWY3DPEHPK3PXP&digits=4",
            "otpauth://totp/x?secret=JBSWY3DPEHPK3PXP&period=0",
            "otpauth://totp/x?issuer=ACME",
            "otpauth://totp/x?secret=%ZZ",
        ).forEach { assertNull(it, TotpKey.parse(it)) }
    }

    @Test
    fun `refuses text that is not a key`() {
        listOf("", "   ", "345672", "not a key!", "JBSWY3DPEHPK3PX1", "https://example.com").forEach {
            assertNull(it, TotpKey.parse(it))
        }
    }

    @Test
    fun `comes back from storage as it went in`() {
        for (key in listOf(sha1, sha256, sha512, TotpKey("JBSWY3DP"))) {
            assertEquals(key, TotpKey.parse(key.toUri()))
        }
        assertEquals("JBSWY3DPEHPK3PXP", TotpKey("JBSWY3DPEHPK3PXP").toText())
        assertNotNull(TotpKey.parse(sha512.toText()))
        assertEquals(sha512, TotpKey.parse(sha512.toText()))
    }
}
