@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.duo.couple.avatar3d

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.Image
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

private val avatarTabs = listOf(Tab.FACE, Tab.FEATURES, Tab.HAIR, Tab.BODY, Tab.STYLE, Tab.EXPRESSION)
private val skinColors = listOf(
    Color(0xFFFFE0BD), Color(0xFFF1C27D), Color(0xFFE0AC69), Color(0xFFC68642),
    Color(0xFF8D5524), Color(0xFF6F3E20), Color(0xFF4A2912), Color(0xFF321B0D),
)
private val hairColors = listOf(
    Color(0xFF1F1712), Color(0xFF3B2417), Color(0xFF664229), Color(0xFF8A5A32),
    Color(0xFFC08A52), Color(0xFFE2C18A), Color(0xFF2C1B3B), Color(0xFFB34367),
    Color(0xFF4A7791), Color(0xFFDB6B43), Color(0xFFB7A58B),
)

@Composable
fun Avatar3dEditorScreen(
    uid: String,
    initial: Avatar3dConfig,
    onBack: () -> Unit,
    onSave: (Avatar3dConfig) -> Unit,
    saving: Boolean,
    error: String?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var config by remember(uid) { mutableStateOf(Avatar3dStore(context).loadOrNull(uid) ?: initial) }
    var tab by remember { mutableStateOf(Tab.FACE) }
    var metrics by remember { mutableStateOf<FaceMetrics?>(null) }
    var showCamera by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val result = withContext(Dispatchers.IO) {
                        val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                            ?: error("Unable to read the selected photo.")
                        bitmap.let {
                            try {
                                FaceLandmarkerAnalyzer(context).use { analyzer -> analyzer.analyze(it) }
                            } finally {
                                it.recycle()
                            }
                        }
                    }
                    if (result == null) localError = "No face was detected. Try a clear, front-facing photo."
                    else {
                        metrics = result
                        config = Avatar3dMapper.map(result, config)
                        localError = null
                    }
                } catch (failure: Exception) {
                    localError = failure.message ?: "Could not analyze the selected photo."
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("Back") }
            Text("3D avatar studio", style = MaterialTheme.typography.titleLarge)
        }
        Avatar3dPreview(
            config,
            Modifier.fillMaxWidth().weight(0.52f).clip(RoundedCornerShape(24.dp)),
            onModelError = { localError = it },
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Text("Import photo")
            }
            Button(onClick = { showCamera = true }) { Text("Analyze face") }
        }
        Text(
            "Face analysis suggests stylized settings; it does not create a complete Bitmoji.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(vertical = 6.dp),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            avatarTabs.forEach { option ->
                Text(
                    option.title,
                    modifier = Modifier.clip(CircleShape)
                        .background(if (tab == option) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { tab = option }.padding(horizontal = 12.dp, vertical = 8.dp),
                    color = if (tab == option) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(
            Modifier.weight(0.42f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 8.dp),
        ) {
            when (tab) {
                Tab.FACE -> {
                    ChoiceRow("Face shape", config.faceShape, 5) { config = config.copy(faceShape = it) }
                    ColorPickerRow("Skin tone", config.skinTone, skinColors) { config = config.copy(skinTone = it) }
                    ChoiceRow("Eyes", config.eyes, 6) { config = config.copy(eyes = it) }
                    ChoiceRow("Eyebrows", config.eyebrows, 5) { config = config.copy(eyebrows = it) }
                    ChoiceRow("Nose", config.nose, 5) { config = config.copy(nose = it) }
                    ChoiceRow("Mouth", config.mouth, 5) { config = config.copy(mouth = it) }
                }
                Tab.FEATURES -> {
                    ChoiceRow("Eyes", config.eyes, 6) { config = config.copy(eyes = it) }
                    ChoiceRow("Eyebrows", config.eyebrows, 5) { config = config.copy(eyebrows = it) }
                    ChoiceRow("Nose", config.nose, 5) { config = config.copy(nose = it) }
                    ChoiceRow("Mouth", config.mouth, 5) { config = config.copy(mouth = it) }
                    ChoiceRow("Accessories", config.accessories, 8) { config = config.copy(accessories = it) }
                }
                Tab.HAIR -> {
                    ChoiceRow("Hair style", config.hairStyle, 10) { config = config.copy(hairStyle = it) }
                    ColorPickerRow("Hair color", config.hairColor, hairColors) { config = config.copy(hairColor = it) }
                }
                Tab.BODY -> {
                    ProportionSlider("Height", config.bodyHeight) { config = config.copy(bodyHeight = it.toDouble()) }
                    ProportionSlider("Build", config.bodyBuild) { config = config.copy(bodyBuild = it.toDouble()) }
                    ProportionSlider("Head scale", config.headScale) { config = config.copy(headScale = it.toDouble()) }
                }
                Tab.STYLE -> {
                    ChoiceRow("Outfit", config.outfit, 8) { config = config.copy(outfit = it) }
                    ChoiceRow("Shoes", config.shoes, 6) { config = config.copy(shoes = it) }
                    ChoiceRow("Accessories", config.accessories, 8) { config = config.copy(accessories = it) }
                }
                Tab.EXPRESSION -> ChoiceRow("Expression", config.expression, 6) { config = config.copy(expression = it) }
            }
        }
        metrics?.let {
            Text(
                "Detected face ratio %.2f | eye spacing %.2f | head angle %.0f deg".format(
                    it.faceWidthToHeight, it.eyeSpacingToFaceWidth, it.headYaw,
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        (error ?: localError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(onClick = onBack) { Text("Cancel") }
            Button(
                onClick = {
                    try {
                        Avatar3dStore(context).save(uid, config)
                        onSave(config)
                    } catch (failure: Exception) {
                        localError = failure.message ?: "Could not save your avatar."
                    }
                },
                modifier = Modifier.weight(1f),
                enabled = !saving,
            ) { Text(if (saving) "Saving..." else "Save and sync") }
        }
    }

    if (showCamera) {
        FaceCameraDialog(
            onMetrics = { result ->
                metrics = result
                config = Avatar3dMapper.map(result, config)
                showCamera = false
                localError = null
            },
            onDismiss = { showCamera = false },
            onError = { localError = it },
        )
    }
}

private enum class Tab(val title: String) {
    FACE("Face"), FEATURES("Features"), HAIR("Hair"), BODY("Body"), STYLE("Outfit"), EXPRESSION("Mood"),
}

@Composable
private fun ChoiceRow(label: String, selected: Int, count: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(count) { index ->
                Box(
                    Modifier.size(38.dp).clip(CircleShape)
                        .background(if (selected == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onSelect(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "${index + 1}",
                        color = if (selected == index) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorPickerRow(label: String, selected: Int, colors: List<Color>, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.padding(top = 6.dp)) {
            colors.forEachIndexed { index, color ->
                Box(
                    Modifier.size(32.dp).clip(CircleShape)
                        .background(color)
                        .border(
                            width = if (index == selected) 3.dp else 1.dp,
                            color = if (index == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = CircleShape,
                        )
                        .clickable { onSelect(index) },
                )
            }
        }
    }
}

@Composable
private fun ProportionSlider(label: String, value: Double, onValue: (Float) -> Unit) {
    Text("$label: ${"%.2f".format(value)}", style = MaterialTheme.typography.labelLarge)
    Slider(value.toFloat(), onValue, valueRange = 0.7f..1.3f)
}

@Composable
private fun FaceCameraDialog(
    onMetrics: (FaceMetrics) -> Unit,
    onDismiss: () -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val granted = remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted.value = it
        if (!it) onError("Camera permission is needed for face analysis.")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Analyze your face") },
        text = {
            if (granted.value) {
                Column {
                    Text("Face landmarks are analyzed in memory; no face photo is saved.")
                    Spacer(Modifier.height(12.dp))
                    CameraFacePreview(context, onMetrics, onError, Modifier.fillMaxWidth().height(300.dp))
                }
            } else {
                Text("Allow camera access to analyze a live preview. DUO does not save camera frames.")
            }
        },
        confirmButton = {
            if (granted.value) TextButton(onClick = onDismiss) { Text("Done") }
            else TextButton(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun CameraFacePreview(
    context: Context,
    onMetrics: (FaceMetrics) -> Unit,
    reportError: (String) -> Unit,
    modifier: Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember { runCatching { FaceLandmarkerAnalyzer(context) }.getOrElse {
        reportError(it.message ?: "Could not load the face analysis model.")
        null
    } }
    DisposableEffect(lifecycleOwner, analyzer) {
        val boundProvider = AtomicReference<ProcessCameraProvider?>(null)
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_FRONT_CAMERA, preview, capture)
                boundProvider.set(provider)
                imageCapture = capture
            } catch (failure: Exception) {
                reportError(failure.message ?: "Could not start the camera.")
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            boundProvider.get()?.unbindAll()
            imageCapture = null
            analyzer?.close()
            executor.shutdownNow()
        }
    }
    Box(modifier) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        Button(
            onClick = {
                val capture = imageCapture
                val faceAnalyzer = analyzer
                if (capture == null || faceAnalyzer == null) {
                    reportError("Camera is still starting. Try again in a moment.")
                    return@Button
                }
                capture.takePicture(executor, object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: androidx.camera.core.ImageProxy) {
                        try {
                            val mediaImage: Image? = image.image
                            val result = mediaImage?.let {
                                faceAnalyzer.analyze(it, image.imageInfo.rotationDegrees)
                            }
                            if (result == null) reportError("No face detected. Face the camera and try again.")
                            else onMetrics(result)
                        } catch (failure: Exception) {
                            reportError(failure.message ?: "Face analysis failed.")
                        } finally {
                            image.close()
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        reportError(exception.message ?: "Unable to capture an image.")
                    }
                })
            },
            modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
            enabled = imageCapture != null,
        ) { Text("Capture and analyze") }
    }
}
