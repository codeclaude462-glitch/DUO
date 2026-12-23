package app.duo.couple.avatar3d

import org.json.JSONObject

data class Avatar3dConfig(
    val skinTone: Int = 3,
    val faceShape: Int = 1,
    val eyes: Int = 2,
    val eyebrows: Int = 1,
    val nose: Int = 1,
    val mouth: Int = 1,
    val hairStyle: Int = 2,
    val hairColor: Int = 2,
    val bodyHeight: Double = 1.0,
    val bodyBuild: Double = 1.0,
    val headScale: Double = 1.0,
    val outfit: Int = 0,
    val shoes: Int = 0,
    val accessories: Int = 0,
    val expression: Int = 0,
) {
    fun sanitized() = copy(
        skinTone = skinTone.coerceIn(0, 7),
        faceShape = faceShape.coerceIn(0, 4),
        eyes = eyes.coerceIn(0, 5),
        eyebrows = eyebrows.coerceIn(0, 4),
        nose = nose.coerceIn(0, 4),
        mouth = mouth.coerceIn(0, 4),
        hairStyle = hairStyle.coerceIn(0, 9),
        hairColor = hairColor.coerceIn(0, 10),
        bodyHeight = bodyHeight.coerceIn(0.7, 1.3),
        bodyBuild = bodyBuild.coerceIn(0.7, 1.3),
        headScale = headScale.coerceIn(0.7, 1.3),
        outfit = outfit.coerceIn(0, 7),
        shoes = shoes.coerceIn(0, 5),
        accessories = accessories.coerceIn(0, 7),
        expression = expression.coerceIn(0, 5),
    )

    fun toMap(): Map<String, Any> = sanitized().let {
        mapOf(
            "skinTone" to it.skinTone,
            "faceShape" to it.faceShape,
            "eyes" to it.eyes,
            "eyebrows" to it.eyebrows,
            "nose" to it.nose,
            "mouth" to it.mouth,
            "hairStyle" to it.hairStyle,
            "hairColor" to it.hairColor,
            "bodyProportions" to mapOf(
                "height" to it.bodyHeight,
                "build" to it.bodyBuild,
                "headScale" to it.headScale,
            ),
            "outfit" to it.outfit,
            "shoes" to it.shoes,
            "accessories" to it.accessories,
            "expression" to it.expression,
        )
    }

    fun toJson(): String = JSONObject(toMap()).toString()

    companion object {
        fun fromJson(json: String?): Avatar3dConfig? = runCatching {
            val root = JSONObject(json ?: return null)
            val proportions = root.optJSONObject("bodyProportions")
            Avatar3dConfig(
                skinTone = root.optInt("skinTone", 3),
                faceShape = root.optInt("faceShape", 1),
                eyes = root.optInt("eyes", 2),
                eyebrows = root.optInt("eyebrows", 1),
                nose = root.optInt("nose", 1),
                mouth = root.optInt("mouth", 1),
                hairStyle = root.optInt("hairStyle", 2),
                hairColor = root.optInt("hairColor", 2),
                bodyHeight = proportions?.optDouble("height", 1.0) ?: 1.0,
                bodyBuild = proportions?.optDouble("build", 1.0) ?: 1.0,
                headScale = proportions?.optDouble("headScale", 1.0) ?: 1.0,
                outfit = root.optInt("outfit", 0),
                shoes = root.optInt("shoes", 0),
                accessories = root.optInt("accessories", 0),
                expression = root.optInt("expression", 0),
            ).sanitized()
        }.getOrNull()

        fun fromMap(value: Map<*, *>?): Avatar3dConfig? = value?.let {
            runCatching {
                val proportions = it["bodyProportions"] as? Map<*, *>
                Avatar3dConfig(
                    skinTone = (it["skinTone"] as? Number)?.toInt() ?: 3,
                    faceShape = (it["faceShape"] as? Number)?.toInt() ?: 1,
                    eyes = (it["eyes"] as? Number)?.toInt() ?: 2,
                    eyebrows = (it["eyebrows"] as? Number)?.toInt() ?: 1,
                    nose = (it["nose"] as? Number)?.toInt() ?: 1,
                    mouth = (it["mouth"] as? Number)?.toInt() ?: 1,
                    hairStyle = (it["hairStyle"] as? Number)?.toInt() ?: 2,
                    hairColor = (it["hairColor"] as? Number)?.toInt() ?: 2,
                    bodyHeight = (proportions?.get("height") as? Number)?.toDouble() ?: 1.0,
                    bodyBuild = (proportions?.get("build") as? Number)?.toDouble() ?: 1.0,
                    headScale = (proportions?.get("headScale") as? Number)?.toDouble() ?: 1.0,
                    outfit = (it["outfit"] as? Number)?.toInt() ?: 0,
                    shoes = (it["shoes"] as? Number)?.toInt() ?: 0,
                    accessories = (it["accessories"] as? Number)?.toInt() ?: 0,
                    expression = (it["expression"] as? Number)?.toInt() ?: 0,
                ).sanitized()
            }.getOrNull()
        }
    }
}
