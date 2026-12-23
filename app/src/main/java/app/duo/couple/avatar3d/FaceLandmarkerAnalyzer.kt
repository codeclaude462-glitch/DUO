package app.duo.couple.avatar3d

import android.content.Context
import android.graphics.Bitmap
import android.media.Image
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MediaImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import kotlin.math.atan2
import kotlin.math.sqrt

class FaceLandmarkerAnalyzer(context: Context) : AutoCloseable {
    private val landmarker = FaceLandmarker.createFromOptions(
        context,
        FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL_PATH).build())
            .setRunningMode(RunningMode.IMAGE)
            .setNumFaces(1)
            .setOutputFaceBlendshapes(true)
            .setOutputFacialTransformationMatrixes(true)
            .build(),
    )

    @Synchronized
    fun analyze(bitmap: Bitmap): FaceMetrics? =
        BitmapImageBuilder(bitmap).build().use { image ->
            metrics(landmarker.detect(image))
        }

    @Synchronized
    fun analyze(image: Image, rotationDegrees: Int): FaceMetrics? {
        val input = MediaImageBuilder(image).build()
        val options = ImageProcessingOptions.builder().setRotationDegrees(rotationDegrees).build()
        return try {
            metrics(landmarker.detect(input, options))
        } finally {
            input.close()
        }
    }

    private fun metrics(result: FaceLandmarkerResult): FaceMetrics? {
        val face = result.faceLandmarks().firstOrNull() ?: return null
        if (face.size <= 454) return null
        val left = face[234]
        val right = face[454]
        val top = face[10]
        val bottom = face[152]
        val faceWidth = distance(left.x(), left.y(), right.x(), right.y()).coerceAtLeast(0.001f)
        val faceHeight = distance(top.x(), top.y(), bottom.x(), bottom.y()).coerceAtLeast(0.001f)
        val leftEye = face[33]
        val rightEye = face[263]
        val noseLeft = face[129]
        val noseRight = face[358]
        val mouthLeft = face[61]
        val mouthRight = face[291]
        val yaw = ((face[1].x() - (left.x() + right.x()) / 2f) / faceWidth * 90f).coerceIn(-45f, 45f)
        val pitch = ((face[1].y() - (top.y() + bottom.y()) / 2f) / faceHeight * 90f).coerceIn(-45f, 45f)
        val roll = Math.toDegrees(
            atan2((rightEye.y() - leftEye.y()).toDouble(), (rightEye.x() - leftEye.x()).toDouble()),
        ).toFloat()
        val blendshapes = result.faceBlendshapes().orElse(emptyList()).firstOrNull()
            ?.associate { it.categoryName() to it.score() }.orEmpty()
        val matrix = result.facialTransformationMatrixes().orElse(emptyList()).firstOrNull()
            ?.toList().orEmpty()
        return FaceMetrics(
            faceWidthToHeight = faceWidth / faceHeight,
            eyeSpacingToFaceWidth = distance(leftEye.x(), leftEye.y(), rightEye.x(), rightEye.y()) / faceWidth,
            noseWidthToFaceWidth = distance(noseLeft.x(), noseLeft.y(), noseRight.x(), noseRight.y()) / faceWidth,
            mouthWidthToFaceWidth = distance(mouthLeft.x(), mouthLeft.y(), mouthRight.x(), mouthRight.y()) / faceWidth,
            headYaw = yaw,
            headPitch = pitch,
            headRoll = roll,
            blendshapes = blendshapes,
            headTransform = matrix,
        )
    }

    @Synchronized
    override fun close() = landmarker.close()

    private fun distance(x1: Float, y1: Float, x2: Float, y2: Float) =
        sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1))

    companion object {
        private const val MODEL_PATH = "mediapipe/face_landmarker.task"
    }
}
