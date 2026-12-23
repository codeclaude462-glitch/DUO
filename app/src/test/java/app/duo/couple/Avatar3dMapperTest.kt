package app.duo.couple

import app.duo.couple.avatar3d.Avatar3dConfig
import app.duo.couple.avatar3d.Avatar3dMapper
import app.duo.couple.avatar3d.FaceMetrics
import org.junit.Assert.assertEquals
import org.junit.Test

class Avatar3dMapperTest {
    @Test
    fun mapsMeasuredFaceAndSmileToBoundedStyleChoices() {
        val metrics = FaceMetrics(
            faceWidthToHeight = 0.95f,
            eyeSpacingToFaceWidth = 0.48f,
            noseWidthToFaceWidth = 0.24f,
            mouthWidthToFaceWidth = 0.45f,
            headYaw = 4f,
            headPitch = -2f,
            headRoll = 1f,
            blendshapes = mapOf("mouthSmileLeft" to 0.5f, "mouthSmileRight" to 0.45f),
            headTransform = List(16) { if (it % 5 == 0) 1f else 0f },
        )

        val mapped = Avatar3dMapper.map(metrics)

        assertEquals(3, mapped.faceShape)
        assertEquals(4, mapped.eyes)
        assertEquals(2, mapped.nose)
        assertEquals(2, mapped.mouth)
        assertEquals(1, mapped.expression)
        assertEquals(1.09, mapped.headScale, 0.0001)
    }

    @Test
    fun clampsInvalidConfigValues() {
        val sanitized = Avatar3dConfig(
            skinTone = 100,
            bodyHeight = 2.0,
            bodyBuild = 0.1,
            headScale = -1.0,
        ).sanitized()

        assertEquals(7, sanitized.skinTone)
        assertEquals(1.3, sanitized.bodyHeight, 0.0)
        assertEquals(0.7, sanitized.bodyBuild, 0.0)
        assertEquals(0.7, sanitized.headScale, 0.0)
    }

    @Test
    fun configFirestoreMapRoundTrips() {
        val config = Avatar3dConfig(
            skinTone = 5,
            hairStyle = 7,
            hairColor = 8,
            bodyHeight = 1.12,
            bodyBuild = 0.92,
            headScale = 1.08,
            expression = 3,
        )

        assertEquals(config, Avatar3dConfig.fromMap(config.toMap()))
    }
}
