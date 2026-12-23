package app.duo.couple.avatar3d

import kotlin.math.abs

data class FaceMetrics(
    val faceWidthToHeight: Float,
    val eyeSpacingToFaceWidth: Float,
    val noseWidthToFaceWidth: Float,
    val mouthWidthToFaceWidth: Float,
    val headYaw: Float,
    val headPitch: Float,
    val headRoll: Float,
    val blendshapes: Map<String, Float>,
    val headTransform: List<Float>,
)

data class FaceScanQuality(
    val isReady: Boolean,
    val message: String,
)

object Avatar3dMapper {

    fun evaluateQuality(metrics: FaceMetrics): FaceScanQuality {
        val yaw = abs(metrics.headYaw)
        val pitch = abs(metrics.headPitch)
        val roll = abs(metrics.headRoll)

        return when {
            metrics.faceWidthToHeight !in 0.50f..1.25f -> FaceScanQuality(
                isReady = false,
                message = "Center your face inside the frame",
            )
            yaw > 18f -> FaceScanQuality(
                isReady = false,
                message = "Look straight at the camera",
            )
            pitch > 16f -> FaceScanQuality(
                isReady = false,
                message = "Keep your chin level",
            )
            roll > 15f -> FaceScanQuality(
                isReady = false,
                message = "Hold your head straight",
            )
            else -> FaceScanQuality(
                isReady = true,
                message = "Great framing! Ready to generate",
            )
        }
    }

    fun map(metrics: FaceMetrics, base: Avatar3dConfig = Avatar3dConfig()): Avatar3dConfig {
        val faceRatio = metrics.faceWidthToHeight.coerceIn(0.58f, 1.08f)
        val eyeRatio = metrics.eyeSpacingToFaceWidth.coerceIn(0.24f, 0.50f)
        val noseRatio = metrics.noseWidthToFaceWidth.coerceIn(0.12f, 0.36f)
        val mouthRatio = metrics.mouthWidthToFaceWidth.coerceIn(0.28f, 0.58f)

        val smile = (
            metrics.blendshapes["mouthSmileLeft"].orZero() +
                metrics.blendshapes["mouthSmileRight"].orZero()
            ) * 0.5f
        val frown = (
            metrics.blendshapes["mouthFrownLeft"].orZero() +
                metrics.blendshapes["mouthFrownRight"].orZero()
            ) * 0.5f
        val browInnerUp = metrics.blendshapes["browInnerUp"].orZero()
        val browDown = (
            metrics.blendshapes["browDownLeft"].orZero() +
                metrics.blendshapes["browDownRight"].orZero()
            ) * 0.5f
        val blinkLeft = metrics.blendshapes["eyeBlinkLeft"].orZero()
        val blinkRight = metrics.blendshapes["eyeBlinkRight"].orZero()
        val eyeWide = (
            metrics.blendshapes["eyeWideLeft"].orZero() +
                metrics.blendshapes["eyeWideRight"].orZero()
            ) * 0.5f
        val jawOpen = metrics.blendshapes["jawOpen"].orZero()

        val isWinking = abs(blinkLeft - blinkRight) > 0.45f && (blinkLeft > 0.55f || blinkRight > 0.55f)

        val mappedExpression = when {
            isWinking -> 3
            jawOpen > 0.45f && eyeWide > 0.30f -> 4
            smile > 0.65f -> 2
            smile > 0.35f && frown < 0.25f -> 1
            frown > 0.35f -> 5
            else -> 0
        }

        val mappedEyebrows = when {
            browDown > 0.45f -> 3
            browInnerUp > 0.45f -> 2
            browInnerUp > 0.22f -> 1
            eyeWide > 0.35f -> 4
            else -> 0
        }

        return base.copy(
            faceShape = when {
                faceRatio < 0.68f -> 0
                faceRatio < 0.76f -> 1
                faceRatio < 0.84f -> 2
                faceRatio < 0.92f -> 3
                else -> 4
            },
            eyes = when {
                eyeRatio < 0.29f -> 0
                eyeRatio < 0.33f -> 1
                eyeRatio < 0.37f -> 2
                eyeRatio < 0.41f -> 3
                eyeWide > 0.45f -> 5
                else -> 4
            },
            eyebrows = mappedEyebrows,
            nose = when {
                noseRatio < 0.16f -> 0
                noseRatio < 0.20f -> 1
                noseRatio < 0.24f -> 2
                noseRatio < 0.28f -> 3
                else -> 4
            },
            mouth = when {
                mouthRatio < 0.34f -> 0
                mouthRatio < 0.39f -> 1
                mouthRatio < 0.44f -> 2
                mouthRatio < 0.49f -> 3
                else -> 4
            },
            expression = mappedExpression,
            headScale = (0.88 + (faceRatio - 0.60f) * 0.36).coerceIn(0.7, 1.3),
        ).sanitized()
    }

    private fun Float?.orZero() = this ?: 0f
}