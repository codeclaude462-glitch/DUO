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
                message = "Great framing! Ready to build your avatar",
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
        val browUp = metrics.blendshapes["browInnerUp"].orZero()
        val eyeWide = (
            metrics.blendshapes["eyeWideLeft"].orZero() +
                metrics.blendshapes["eyeWideRight"].orZero()
            ) * 0.5f

        val isSmiling = smile > 0.38f && frown < 0.25f

        return base.copy(
            faceShape = when {
                faceRatio < 0.70f -> 0
                faceRatio < 0.80f -> 1
                faceRatio < 0.90f -> 2
                else -> 3
            },
            eyes = when {
                eyeRatio < 0.30f -> 1
                eyeRatio > 0.43f || eyeWide > 0.45f -> 4
                eyeRatio < 0.35f -> 2
                else -> 2
            },
            nose = when {
                noseRatio < 0.17f -> 1
                noseRatio > 0.24f -> 2
                else -> 1
            },
            mouth = when {
                mouthRatio < 0.36f -> 1
                mouthRatio > 0.44f -> 2
                else -> 1
            },
            expression = if (isSmiling || (browUp > 0.55f && smile > 0.25f)) 1 else 0,
            headScale = (0.88 + (faceRatio - 0.60f) * 0.36).coerceIn(0.7, 1.3),
        ).sanitized()
    }

    private fun Float?.orZero() = this ?: 0f
}