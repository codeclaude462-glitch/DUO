package app.duo.couple.avatar3d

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

object Avatar3dMapper {
    fun map(metrics: FaceMetrics, base: Avatar3dConfig = Avatar3dConfig()): Avatar3dConfig {
        val smile = metrics.blendshapes["mouthSmileLeft"].orZero() +
            metrics.blendshapes["mouthSmileRight"].orZero()
        return base.copy(
            faceShape = when {
                metrics.faceWidthToHeight < 0.72f -> 0
                metrics.faceWidthToHeight > 0.9f -> 3
                else -> 1
            },
            eyes = when {
                metrics.eyeSpacingToFaceWidth < 0.32f -> 1
                metrics.eyeSpacingToFaceWidth > 0.43f -> 4
                else -> 2
            },
            nose = if (metrics.noseWidthToFaceWidth > 0.22f) 2 else 1,
            mouth = if (metrics.mouthWidthToFaceWidth > 0.42f) 2 else 1,
            expression = if (smile > 0.8f) 1 else 0,
            headScale = (0.9 + metrics.faceWidthToHeight.coerceIn(0.6f, 1.0f) * 0.2).coerceIn(0.7, 1.3),
        ).sanitized()
    }

    private fun Float?.orZero() = this ?: 0f
}
