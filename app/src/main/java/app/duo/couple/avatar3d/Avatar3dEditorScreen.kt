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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

private val StudioBg = Color(0xFF16111A)
private val StudioSurface = Color(0xFF2C2531)
private val StudioSurfaceAlt = Color(0xFF393040)
private val StudioAccent = Color(0xFFEC407A)
private val StudioText = Color(0xFFFFFFFF)
private val StudioTextMuted = Color(0xFFC7B8CC)
private val StudioReady = Color(0xFF4CAF50)
private val StudioWarning = Color(0xFFFFB74D)

private val avatarTabs = listOf(Tab.FACE, Tab.FEATURES, Tab.HAIR, Tab.BODY, Tab.STYLE, Tab.EXPRESSION)
private val expressionLabels = listOf("Neutral", "Smile", "Happy", "Wink", "Surprised", "Pout")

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
    var scanQuality by remember { mutableStateOf<FaceScanQuality?>(null) }
    var analyzingPhoto by remember { mutableStateOf(false) }
    var showCamera by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            analyzingPhoto = true
            localError = null
            scope.launch {
                try {
                    val result = withContext(Dispatchers.IO) {
                        val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                            ?: error("Unable to read the selected photo.")
                        try {
                            FaceLandmarkerAnalyzer(context).use { analyzer -> analyzer.analyze(bitmap) }
                        } finally {
                            bitmap.recycle()
                        }
                    }
                    if (result == null) {
                        localError = "No face was detected. Try a clear, front-facing photo."
                    } else {
                        metrics = result
                        scanQuality = Avatar3dMapper.evaluateQuality(result)
                        config = Avatar3dMapper.map(result, config)
                        localError = null
                    }
                } catch (failure: Exception) {
                    localError = failure.message ?: "Could not analyze the selected photo."
                } finally {
                    analyzingPhoto = false
                }
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(StudioBg)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) {
                    Text("Back", color = StudioAccent, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    "3D Avatar Studio",
                    style = MaterialTheme.typography.titleLarge,
                    color = StudioText,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                "On-device AI",
                style = MaterialTheme.typography.labelSmall,
                color = StudioTextMuted,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(StudioSurface)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }

        Spacer(Modifier.height(8.dp))

        Box(
            Modifier
                .fillMaxWidth()
                .weight(0.46f)
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, StudioAccent.copy(alpha = 0.35f), RoundedCornerShape(24.dp)),
        ) {
            Avatar3dPreview(
                config,
                Modifier.fillMaxSize(),
                onModelError = { localError = it },
            )
            if (analyzingPhoto) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = StudioAccent)
                        Spacer(Modifier.height(8.dp))
                        Text("Scanning face locally...", color = StudioText)
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = { showCamera = true },
                modifier = Modifier.weight(1f),
                enabled = !analyzingPhoto,
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudioAccent,
                    contentColor = StudioText,
                ),
            ) {
                Text("AI Face Scan", fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                modifier = Modifier.weight(1f),
                enabled = !analyzingPhoto,
            ) {
                Text("Import Photo", color = StudioText)
            }
        }

        scanQuality?.let { quality ->
            Spacer(Modifier.height(6.dp))
            Text(
                quality.message,
                style = MaterialTheme.typography.bodySmall,
                color = if (quality.isReady) StudioReady else StudioWarning,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioSurface)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        } ?: Text(
            "Analyzed privately on your phone — no face photos are saved or uploaded.",
            style = MaterialTheme.typography.bodySmall,
            color = StudioTextMuted,
            modifier = Modifier.padding(vertical = 6.dp),
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            avatarTabs.forEach { option ->
                val active = tab == option
                Text(
                    option.title,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (active) StudioAccent else StudioSurface)
                        .clickable { tab = option }
                        .padding(horizontal = 13.dp, vertical = 7.dp),
                    color = if (active) StudioText else StudioTextMuted,
                )
            }
        }

        Column(
            Modifier
                .weight(0.38f)
                .fillMaxWidth()
                .padding(top = 8.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(StudioSurface)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            when (tab) {
                Tab.FACE -> {
                    ChoiceRow("Face shape", config.faceShape, 5) { config = config.copy(faceShape = it) }
                    ColorPickerRow("Skin tone", config.skinTone, skinColors) { config = config.copy(skinTone = it) }
                    ProportionSlider("Head scale", config.headScale) { config = config.copy(headScale = it.toDouble()) }
                }
                Tab.FEATURES -> {
                    ChoiceRow("Eyes", config.eyes, 6) { config = config.copy(eyes = it) }
                    ChoiceRow("Eyebrows", config.eyebrows, 5) { config = config.copy(eyebrows = it) }
                    ChoiceRow("Nose", config.nose, 5) { config = config.copy(nose = it) }
                    ChoiceRow("Mouth", config.mouth, 5) { config = config.copy(mouth = it) }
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
                Tab.EXPRESSION -> {
                    LabeledChoiceRow("Mood / Expression", config.expression, expressionLabels) {
                        config = config.copy(expression = it)
                    }
                }
            }
        }

        metrics?.let {
            Text(
                "Face ratio %.2f  •  Eye spacing %.2f  •  Yaw %.0f°".format(
                    it.faceWidthToHeight,
                    it.eyeSpacingToFaceWidth,
                    it.headYaw,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = StudioTextMuted,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        (error ?: localError)?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        Spacer(Modifier.height(8.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBack) {
                Text("Cancel", color = StudioTextMuted)
            }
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
                enabled = !saving && !analyzingPhoto,
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudioAccent,
                    contentColor = StudioText,
                ),
            ) {
                Text(if (saving) "Saving..." else "Save & Sync", fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showCamera) {
        FaceCameraDialog(
            onMetrics = { result ->
                metrics = result
                scanQuality = Avatar3dMapper.evaluateQuality(result)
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
    FACE("Face"),
    FEATURES("Features"),
    HAIR("Hair"),
    BODY("Body"),
    STYLE("Outfit"),
    EXPRESSION("Mood"),
}

@Composable
private fun ChoiceRow(label: String, selected: Int, count: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = StudioText)
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(count) { index ->
                val active = selected == index
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (active) StudioAccent else StudioSurfaceAlt)
.clickable { onSelect(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "${index + 1}",
                        color = if (active) StudioText else StudioTextMuted,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
private fun LabeledChoiceRow(label: String, selected: Int, options: List<String>, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = StudioText)
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEachIndexed { index, title ->
                val active = selected == index
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) StudioText else StudioTextMuted,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (active) StudioAccent else StudioSurfaceAlt)
                        .clickable { onSelect(index) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun ColorPickerRow(label: String, selected: Int, colors: List<Color>, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = StudioText)
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            colors.forEachIndexed { index, color ->
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(
                            width = if (index == selected) 3.dp else 1.dp,
                            color = if (index == selected) StudioAccent else Color.White.copy(alpha = 0.35f),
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
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = StudioText)
            Text("${"%.2f".format(value)}", style = MaterialTheme.typography.labelMedium, color = StudioTextMuted)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = onValue,
            valueRange = 0.7f..1.3f,
            colors = SliderDefaults.colors(
                thumbColor = StudioAccent,
                activeTrackColor = StudioAccent,
                inactiveTrackColor = StudioSurfaceAlt,
            ),
        )
    }
}

@Composable
private fun FaceCameraDialog(
    onMetrics: (FaceMetrics) -> Unit,
    onDismiss: () -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val granted = remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted.value = it
        if (!it) onError("Camera permission is needed for face analysis.")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSurface,
        titleContentColor = StudioText,
        textContentColor = StudioTextMuted,
        title = { Text("Analyze your face") },
        text = {
            if (granted.value) {
                Column {
                    Text("Look straight at the camera. Landmarks stay in memory only — no photo is saved.")
                    Spacer(Modifier.height(12.dp))
                    CameraFacePreview(
                        context = context,
                        onMetrics = onMetrics,
                        reportError = onError,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(300.dp)
                            .clip(RoundedCornerShape(16.dp)),
                    )
                }
            } else {
                Text("Allow camera access to scan your face proportions. DUO never saves camera frames.")
            }
        },
        confirmButton = {
            if (granted.value) {
                TextButton(onClick = onDismiss) { Text("Close", color = StudioAccent) }
            } else {
                TextButton(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("Allow camera", color = StudioAccent)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = StudioTextMuted) }
        },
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
    val mainExecutor = remember { ContextCompat.getMainExecutor(context) }
    val previewView = remember { PreviewView(context) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val analyzer = remember {
        runCatching { FaceLandmarkerAnalyzer(context) }.getOrElse {
            reportError(it.message ?: "Could not load the face analysis model.")
            null
        }
    }
    DisposableEffect(lifecycleOwner, analyzer) {
        val boundProvider = AtomicReference<ProcessCameraProvider?>(null)
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    preview,
                    capture,
                )
                boundProvider.set(provider)
                imageCapture = capture
            } catch (failure: Exception) {
                reportError(failure.message ?: "Could not start the camera.")
            }
        }, mainExecutor)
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
                            mainExecutor.execute {
                                if (result == null) {
                                    reportError("No face detected. Face the camera and try again.")
                                } else {
                                    onMetrics(result)
                                }
                            }
                        } catch (failure: Exception) {
                            mainExecutor.execute {
                                reportError(failure.message ?: "Face analysis failed.")
                            }
                        } finally {
                            image.close()
                        }
                    }

                    override fun onError(exception: ImageCaptureException) {
                        mainExecutor.execute {
                            reportError(exception.message ?: "Unable to capture an image.")
                        }
                    }
                })
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(10.dp),
            enabled = imageCapture != null,
            colors = ButtonDefaults.buttonColors(
                containerColor = StudioAccent,
                contentColor = StudioText,
            ),
        ) {
            Spacer(Modifier.width(4.dp))
            Text("Capture & Analyze", fontWeight = FontWeight.SemiBold)
        }
    }
}