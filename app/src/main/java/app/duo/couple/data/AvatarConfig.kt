package app.duo.couple.data

import kotlin.random.Random

enum class Gender {
    MALE, FEMALE;

    companion object {
        fun parse(value: String?): Gender = if (value.equals("FEMALE", ignoreCase = true)) FEMALE else MALE
    }
}

/** How many choices each category offers. The renderer, editor and validators all read these. */
object AvatarOptions {
    const val FACE_SHAPES = 5
    const val SKIN_TONES = 8
    const val HAIR_STYLES = 10
    const val HAIR_COLORS = 11
    const val EYE_STYLES = 6
    const val EYE_COLORS = 7
    const val EYEBROWS = 5
    const val EXPRESSIONS = 5
    const val OUTFITS = 8
    const val OUTFIT_COLORS = 12
    const val GLASSES = 5
    const val ACCESSORIES = 6
    const val HEAD_SIZES = 3
    const val BUILDS = 3

    val faceShapeNames = listOf("Round", "Oval", "Square", "Heart", "Long")
    val hairStyleNames = listOf("None", "Crop", "Side part", "Curly", "Long", "Bob", "Ponytail", "Buns", "Spiky", "Waves")
    val eyeStyleNames = listOf("Dots", "Round", "Bright", "Lashes", "Sleepy", "Sparkle")
    val eyebrowNames = listOf("Straight", "Arched", "Thick", "Thin", "Angled")
    val expressionNames = listOf("Gentle", "Beaming", "Smirk", "Cat", "Calm")
    val outfitNames = listOf("Tee", "Hoodie", "Sweater", "Dress", "Jacket", "Tank", "Collar", "Overalls")
    val glassesNames = listOf("None", "Round", "Square", "Shades", "Hearts")
    val accessoryNames = listOf("None", "Hoops", "Beanie", "Headband", "Bow", "Cap")
    val headSizeNames = listOf("Small", "Medium", "Big")
    val buildNames = listOf("Slim", "Average", "Soft")
}

object AvatarPalette {
    val skin = intArrayOf(
        0xFFFCE4D3.toInt(), 0xFFF6D3B8.toInt(), 0xFFEBB890.toInt(), 0xFFD99B6C.toInt(),
        0xFFBC7B4E.toInt(), 0xFF96593A.toInt(), 0xFF6E3E28.toInt(), 0xFF4A2A1C.toInt(),
    )
    val hair = intArrayOf(
        0xFF1F1A1D.toInt(), 0xFF3A2A24.toInt(), 0xFF6A4631.toInt(), 0xFFA66A3C.toInt(),
        0xFFD9A441.toInt(), 0xFFF1D78C.toInt(), 0xFFB4452F.toInt(), 0xFF9AA0AA.toInt(),
        0xFFE8709F.toInt(), 0xFF5A7BE0.toInt(), 0xFF7E56D8.toInt(),
    )
    val eye = intArrayOf(
        0xFF3B2418.toInt(), 0xFF7A4A24.toInt(), 0xFF3C8061.toInt(), 0xFF3C77C6.toInt(),
        0xFF6D7482.toInt(), 0xFF7C52C8.toInt(), 0xFFC1587A.toInt(),
    )
    val outfit = intArrayOf(
        0xFFE0457B.toInt(), 0xFF7C5CE0.toInt(), 0xFF3B82C4.toInt(), 0xFF2FA58A.toInt(),
        0xFFF2B33D.toInt(), 0xFFF2F2F5.toInt(), 0xFF2B2B38.toInt(), 0xFFF28F6B.toInt(),
        0xFFA3D9C9.toInt(), 0xFFE9B7D0.toInt(), 0xFF1F3A5F.toInt(), 0xFF8B3A3A.toInt(),
    )
}

/**
 * Everything that makes an avatar look like *this* person. ~200 bytes, stored in users/{uid}.avatar.
 * Both phones render it with the same AvatarRenderer, so the character is identical everywhere.
 */
data class AvatarConfig(
    val gender: Gender = Gender.FEMALE,
    val faceShape: Int = 0,
    val skinTone: Int = 1,
    val hairStyle: Int = 2,
    val hairColor: Int = 2,
    val eyeStyle: Int = 1,
    val eyeColor: Int = 1,
    val eyebrows: Int = 1,
    val expression: Int = 0,
    val outfit: Int = 0,
    val outfitColor: Int = 0,
    val glasses: Int = 0,
    val accessory: Int = 0,
    val headSize: Int = 1,
    val build: Int = 1,
) {
    /** Clamps every index so a corrupted or newer-version document can never crash the renderer. */
    fun sanitized(): AvatarConfig = copy(
        faceShape = faceShape.coerceIn(0, AvatarOptions.FACE_SHAPES - 1),
        skinTone = skinTone.coerceIn(0, AvatarOptions.SKIN_TONES - 1),
        hairStyle = hairStyle.coerceIn(0, AvatarOptions.HAIR_STYLES - 1),
        hairColor = hairColor.coerceIn(0, AvatarOptions.HAIR_COLORS - 1),
        eyeStyle = eyeStyle.coerceIn(0, AvatarOptions.EYE_STYLES - 1),
        eyeColor = eyeColor.coerceIn(0, AvatarOptions.EYE_COLORS - 1),
        eyebrows = eyebrows.coerceIn(0, AvatarOptions.EYEBROWS - 1),
        expression = expression.coerceIn(0, AvatarOptions.EXPRESSIONS - 1),
        outfit = outfit.coerceIn(0, AvatarOptions.OUTFITS - 1),
        outfitColor = outfitColor.coerceIn(0, AvatarOptions.OUTFIT_COLORS - 1),
        glasses = glasses.coerceIn(0, AvatarOptions.GLASSES - 1),
        accessory = accessory.coerceIn(0, AvatarOptions.ACCESSORIES - 1),
        headSize = headSize.coerceIn(0, AvatarOptions.HEAD_SIZES - 1),
        build = build.coerceIn(0, AvatarOptions.BUILDS - 1),
    )

    fun toMap(): Map<String, Any> = mapOf(
        "gender" to gender.name,
        "faceShape" to faceShape,
        "skinTone" to skinTone,
        "hairStyle" to hairStyle,
        "hairColor" to hairColor,
        "eyeStyle" to eyeStyle,
        "eyeColor" to eyeColor,
        "eyebrows" to eyebrows,
        "expression" to expression,
        "outfit" to outfit,
        "outfitColor" to outfitColor,
        "glasses" to glasses,
        "accessory" to accessory,
        "headSize" to headSize,
        "build" to build,
    )

    companion object {
        fun fromMap(m: Map<*, *>?): AvatarConfig? {
            if (m == null) return null
            fun int(key: String, def: Int): Int = (m[key] as? Number)?.toInt() ?: def
            return AvatarConfig(
                gender = Gender.parse(m["gender"] as? String),
                faceShape = int("faceShape", 0),
                skinTone = int("skinTone", 1),
                hairStyle = int("hairStyle", 2),
                hairColor = int("hairColor", 2),
                eyeStyle = int("eyeStyle", 1),
                eyeColor = int("eyeColor", 1),
                eyebrows = int("eyebrows", 1),
                expression = int("expression", 0),
                outfit = int("outfit", 0),
                outfitColor = int("outfitColor", 0),
                glasses = int("glasses", 0),
                accessory = int("accessory", 0),
                headSize = int("headSize", 1),
                build = int("build", 1),
            ).sanitized()
        }

        /** Starting point for onboarding; the user can change every single field afterwards. */
        fun defaultFor(gender: Gender): AvatarConfig =
            if (gender == Gender.FEMALE) {
                AvatarConfig(Gender.FEMALE, faceShape = 0, skinTone = 1, hairStyle = 4, hairColor = 2,
                    eyeStyle = 3, eyebrows = 1, outfit = 1, outfitColor = 0)
            } else {
                AvatarConfig(Gender.MALE, faceShape = 2, skinTone = 2, hairStyle = 1, hairColor = 1,
                    eyeStyle = 1, eyebrows = 2, outfit = 0, outfitColor = 2)
            }

        fun random(gender: Gender, rnd: Random = Random.Default): AvatarConfig = AvatarConfig(
            gender = gender,
            faceShape = rnd.nextInt(AvatarOptions.FACE_SHAPES),
            skinTone = rnd.nextInt(AvatarOptions.SKIN_TONES),
            hairStyle = rnd.nextInt(AvatarOptions.HAIR_STYLES),
            hairColor = rnd.nextInt(AvatarOptions.HAIR_COLORS),
            eyeStyle = rnd.nextInt(AvatarOptions.EYE_STYLES),
            eyeColor = rnd.nextInt(AvatarOptions.EYE_COLORS),
            eyebrows = rnd.nextInt(AvatarOptions.EYEBROWS),
            expression = rnd.nextInt(AvatarOptions.EXPRESSIONS),
            outfit = rnd.nextInt(AvatarOptions.OUTFITS),
            outfitColor = rnd.nextInt(AvatarOptions.OUTFIT_COLORS),
            glasses = if (rnd.nextInt(4) == 0) rnd.nextInt(1, AvatarOptions.GLASSES) else 0,
            accessory = if (rnd.nextInt(3) == 0) rnd.nextInt(1, AvatarOptions.ACCESSORIES) else 0,
            headSize = rnd.nextInt(AvatarOptions.HEAD_SIZES),
            build = rnd.nextInt(AvatarOptions.BUILDS),
        )
    }
}
