package app.duo.couple

import app.duo.couple.data.AvatarConfig
import app.duo.couple.data.AvatarOptions
import app.duo.couple.data.AvatarPalette
import app.duo.couple.data.Gender
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AvatarConfigTest {
    @Test
    fun mapRoundTripKeepsEveryField() {
        val original = AvatarConfig(
            Gender.MALE, faceShape = 3, skinTone = 6, hairStyle = 9, hairColor = 10, eyeStyle = 5, eyeColor = 6,
            eyebrows = 4, expression = 3, outfit = 7, outfitColor = 11, glasses = 4, accessory = 5, headSize = 2, build = 0,
        )
        assertEquals(original, AvatarConfig.fromMap(original.toMap()))
    }

    @Test
    fun outOfRangeValuesAreClampedSoTheRendererCannotCrash() {
        val broken = mapOf<String, Any>(
            "gender" to "FEMALE", "faceShape" to 99, "skinTone" to -4, "hairStyle" to 1000, "hairColor" to 50,
            "eyeStyle" to 7, "eyeColor" to 9, "eyebrows" to 5, "expression" to 8, "outfit" to 12, "outfitColor" to 40,
            "glasses" to 6, "accessory" to 7, "headSize" to 3, "build" to 3,
        )
        val c = AvatarConfig.fromMap(broken)!!
        assertEquals(AvatarOptions.FACE_SHAPES - 1, c.faceShape)
        assertEquals(0, c.skinTone)
        assertEquals(AvatarOptions.HAIR_STYLES - 1, c.hairStyle)
        assertEquals(AvatarOptions.OUTFIT_COLORS - 1, c.outfitColor)
        assertEquals(AvatarOptions.BUILDS - 1, c.build)
    }

    @Test
    fun missingFieldsFallBackToDefaultsAndNullMapIsNull() {
        assertNull(AvatarConfig.fromMap(null))
        val c = AvatarConfig.fromMap(mapOf("gender" to "MALE"))
        assertNotNull(c)
        assertEquals(Gender.MALE, c!!.gender)
    }

    @Test
    fun genderParsingIsForgiving() {
        assertEquals(Gender.FEMALE, Gender.parse("female"))
        assertEquals(Gender.MALE, Gender.parse("MALE"))
        assertEquals(Gender.MALE, Gender.parse(null))
    }

    @Test
    fun everyStartingAvatarIsValid() {
        for (g in Gender.entries) {
            val c = AvatarConfig.defaultFor(g)
            assertEquals(c, c.sanitized())
            assertEquals(g, c.gender)
        }
    }

    @Test
    fun randomAvatarsAreAlwaysWithinRange() {
        val rnd = Random(42)
        repeat(300) {
            val c = AvatarConfig.random(Gender.entries[it % 2], rnd)
            assertEquals(c, c.sanitized())
        }
    }

    @Test
    fun paletteSizesMatchTheOptionCounts() {
        assertEquals(AvatarOptions.SKIN_TONES, AvatarPalette.skin.size)
        assertEquals(AvatarOptions.HAIR_COLORS, AvatarPalette.hair.size)
        assertEquals(AvatarOptions.EYE_COLORS, AvatarPalette.eye.size)
        assertEquals(AvatarOptions.OUTFIT_COLORS, AvatarPalette.outfit.size)
    }

    @Test
    fun nameListsMatchTheOptionCounts() {
        assertEquals(AvatarOptions.FACE_SHAPES, AvatarOptions.faceShapeNames.size)
        assertEquals(AvatarOptions.HAIR_STYLES, AvatarOptions.hairStyleNames.size)
        assertEquals(AvatarOptions.EYE_STYLES, AvatarOptions.eyeStyleNames.size)
        assertEquals(AvatarOptions.EYEBROWS, AvatarOptions.eyebrowNames.size)
        assertEquals(AvatarOptions.EXPRESSIONS, AvatarOptions.expressionNames.size)
        assertEquals(AvatarOptions.OUTFITS, AvatarOptions.outfitNames.size)
        assertEquals(AvatarOptions.GLASSES, AvatarOptions.glassesNames.size)
        assertEquals(AvatarOptions.ACCESSORIES, AvatarOptions.accessoryNames.size)
        assertEquals(AvatarOptions.HEAD_SIZES, AvatarOptions.headSizeNames.size)
        assertEquals(AvatarOptions.BUILDS, AvatarOptions.buildNames.size)
    }

    @Test
    fun serializedAvatarIsTiny() {
        assertTrue(AvatarConfig().toMap().toString().length < 400)
    }
}
