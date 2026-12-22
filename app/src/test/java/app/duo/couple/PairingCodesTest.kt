package app.duo.couple

import app.duo.couple.data.PairingCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingCodesTest {
    private val allowed = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

    @Test
    fun generatedCodesAreEightSafeCharacters() {
        repeat(500) {
            val code = PairingCodes.generate()
            assertEquals(PairingCodes.LENGTH, code.length)
            assertTrue(code.all { it in allowed })
            assertTrue(PairingCodes.isValid(code))
        }
    }

    @Test
    fun lookAlikeCharactersAreNeverGenerated() {
        val all = (1..2000).joinToString("") { PairingCodes.generate() }
        for (bad in "01ILO") assertFalse("generated $bad", all.contains(bad))
    }

    @Test
    fun codesAreVariedNotConstant() {
        val codes = (1..1000).map { PairingCodes.generate() }.toSet()
        assertTrue("expected almost all unique", codes.size > 990)
    }

    @Test
    fun normalizeUppercasesAndDropsSeparatorsAndForbiddenCharacters() {
        assertEquals("ABCD2345", PairingCodes.normalize("abcd-2345"))
        assertEquals("ABCD2345", PairingCodes.normalize(" a b c d 2 3 4 5 "))
        assertEquals("ABC", PairingCodes.normalize("A0B1C"))
    }

    @Test
    fun validationRejectsWrongLengthAndCharacters() {
        assertFalse(PairingCodes.isValid("ABC"))
        assertFalse(PairingCodes.isValid("ABCD234"))
        assertFalse(PairingCodes.isValid("ABCD23456"))
        assertFalse(PairingCodes.isValid("ABCD234O"))
        assertTrue(PairingCodes.isValid("ABCD2345"))
    }

    @Test
    fun prettyAddsAMiddleDash() {
        assertEquals("ABCD-2345", PairingCodes.pretty("ABCD2345"))
    }
}
