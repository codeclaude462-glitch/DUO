package app.duo.couple.avatar3d

import android.content.Context
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.filament.Camera
import com.google.android.filament.Colors
import com.google.android.filament.Engine
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.EntityManager
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun Avatar3dPreview(
    config: Avatar3dConfig,
    modifier: Modifier = Modifier,
    onModelError: (String) -> Unit = {},
) {
    val latestErrorHandler by rememberUpdatedState(onModelError)
    var modelError by remember { mutableStateOf(null) }
    Box(modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                Avatar3dSurface(context, config) {
                    modelError = it
                    latestErrorHandler(it)
                }
            },
            update = { it.updateConfig(config) },
        )
        modelError?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

private class Avatar3dSurface(
    context: Context,
    initialConfig: Avatar3dConfig,
    private val onModelError: (String) -> Unit,
) : SurfaceView(context), SurfaceHolder.Callback {

    private val engine: Engine
    private val renderer: Renderer
    private val filamentView: View
    private val scene: Scene
    private val cameraEntity: Int
    private val camera: Camera
    private val assetLoader: AssetLoader
    private val resourceLoader: ResourceLoader
    private val materialProvider: UbershaderProvider
    private var asset: FilamentAsset? = null
    private var indirectLight: IndirectLight? = null
    private var swapChain: SwapChain? = null
    private var config = initialConfig
    private var yaw = 0f
    private var pitch = 0f
    private var distance = 3.2f
    private var destroyed = false
    private val lightEntities = mutableListOf<Int>()

    private val frameCallback = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!destroyed) {
                draw(frameTimeNanos)
                android.view.Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                distance = (distance / detector.scaleFactor).coerceIn(1.7f, 7f)
                updateCamera()
                return true
            }
        },
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(event: MotionEvent) = true
            override fun onScroll(
                first: MotionEvent?,
                current: MotionEvent,
                dx: Float,
                dy: Float,
            ): Boolean {
                yaw -= dx * 0.008f
                pitch = (pitch + dy * 0.006f).coerceIn(-1.1f, 1.1f)
                updateCamera()
                return true
            }
        },
    )

    init {
        Gltfio.init()
        setBackgroundColor(android.graphics.Color.rgb(44, 37, 49))
        holder.addCallback(this)
        isFocusable = true
        engine = Engine.create()
        renderer = engine.createRenderer()
        scene = engine.createScene()
        cameraEntity = EntityManager.get().create()
        camera = engine.createCamera(cameraEntity)
        filamentView = engine.createView()
        filamentView.scene = scene
        filamentView.camera = camera
        filamentView.blendMode = View.BlendMode.OPAQUE
        materialProvider = UbershaderProvider(engine)
        assetLoader = AssetLoader(engine, materialProvider, EntityManager.get())
        resourceLoader = ResourceLoader(engine)
        configureLighting()
        updateCamera()
        loadModel()
    }

    fun updateConfig(next: Avatar3dConfig) {
        config = next.sanitized()
        asset?.let { AvatarController.apply(engine, it, config) }
    }

    private fun configureLighting() {
        val sun = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.SUN)
            .color(1.0f, 0.94f, 0.86f)
            .intensity(100_000.0f)
            .direction(0.0f, -0.5f, -1.0f)
            .castShadows(true)
            .build(engine, sun)
        scene.addEntity(sun)
        lightEntities += sun

        val sh = floatArrayOf(
            0.5f, 0.5f, 0.5f,
            0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f,
        )
        val ambient = IndirectLight.Builder()
            .irradiance(3, sh)
            .intensity(30_000.0f)
            .build(engine)
        scene.indirectLight = ambient
        indirectLight = ambient
    }

    private fun loadModel() {
        try {
            val bytes = context.assets.open(MODEL_PATH).use { it.readBytes() }
            val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes)
            buffer.flip()
            val loaded = assetLoader.createAsset(buffer) ?: error("Filament could not parse the GLB model.")
            asset = loaded
            resourceLoader.loadResources(loaded)
            scene.addEntities(loaded.entities)
            AvatarController.apply(engine, loaded, config)
        } catch (error: Exception) {
            android.util.Log.e(TAG, "Unable to load 3D avatar asset $MODEL_PATH", error)
            onModelError("3D base asset unavailable. Rebuild with the CI-downloaded dev_base.glb.")
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        swapChain = engine.createSwapChain(holder.surface)
        android.view.Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        filamentView.viewport = Viewport(0, 0, width, height)
        camera.setProjection(45.0, width.toDouble() / height.coerceAtLeast(1), 0.1, 100.0, Camera.Fov.VERTICAL)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        android.view.Choreographer.getInstance().removeFrameCallback(frameCallback)
        swapChain?.let(engine::destroySwapChain)
        swapChain = null
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        return true
    }

    private fun updateCamera() {
        val horizontal = distance * cos(pitch)
        camera.lookAt(
            (horizontal * sin(yaw)).toDouble(),
            1.15 + distance * sin(pitch),
            (horizontal * cos(yaw)).toDouble(),
            0.0,
            0.85,
            0.0,
            0.0,
            1.0,
            0.0,
        )
    }

    private fun draw(frameTimeNanos: Long) {
        val chain = swapChain ?: return
        if (renderer.beginFrame(chain, frameTimeNanos)) {
            renderer.clearOptions = Renderer.ClearOptions().apply {
                clear = true
                discard = true
                clearColor = doubleArrayOf(0.17, 0.14, 0.19, 1.0)
            }
            renderer.render(filamentView)
            renderer.endFrame()
        }
    }

    override fun onDetachedFromWindow() {
        destroyed = true
        android.view.Choreographer.getInstance().removeFrameCallback(frameCallback)
        swapChain?.let(engine::destroySwapChain)
        swapChain = null
        indirectLight?.let(engine::destroyIndirectLight)
        indirectLight = null
        asset?.let {
            scene.removeEntities(it.entities)
            assetLoader.destroyAsset(it)
        }
        lightEntities.forEach {
            engine.lightManager.destroy(it)
            EntityManager.get().destroy(it)
        }
        resourceLoader.destroy()
        assetLoader.destroy()
        materialProvider.destroy()
        engine.destroyView(filamentView)
        engine.destroyCameraComponent(cameraEntity)
        EntityManager.get().destroy(cameraEntity)
        engine.destroyScene(scene)
        engine.destroyRenderer(renderer)
        engine.destroy()
        super.onDetachedFromWindow()
    }

    companion object {
        private const val MODEL_PATH = "avatar/dev_base.glb"
        private const val TAG = "Avatar3dSurface"
    }
}

private object AvatarController {
    private val baseTransforms = java.util.WeakHashMap<FilamentAsset, MutableMap<Int, FloatArray>>()

    fun apply(engine: Engine, asset: FilamentAsset, config: Avatar3dConfig) {
        val transforms = engine.transformManager
        scaleEntity(
            asset,
            transforms,
            asset.root,
            config.bodyBuild.toFloat(),
            config.bodyHeight.toFloat(),
            config.bodyBuild.toFloat(),
        )
        asset.entities.forEach { entity ->
            val name = asset.getName(entity)?.lowercase().orEmpty()
            val factor = when (name) {
                "head" -> config.headScale.toFloat()
                "eyes" -> 0.9f + config.eyes * 0.04f
                "nose" -> 0.9f + config.nose * 0.05f
                "mouth" -> 0.9f + config.mouth * 0.05f
                else -> 1f
            }
            if (factor != 1f) scaleEntity(asset, transforms, entity, factor, factor, factor)
        }
        applyNamedVariants(engine, asset, config)
        applyMaterialColors(asset, config)
        applyNamedMorphTargets(engine, asset, config)
    }

    private fun scaleEntity(
        asset: FilamentAsset,
        transforms: com.google.android.filament.TransformManager,
        entity: Int,
        x: Float,
        y: Float,
        z: Float,
    ) {
        val instance = transforms.getInstance(entity)
        if (instance == 0) return
        val original = baseTransforms.getOrPut(asset) { mutableMapOf() }
            .getOrPut(entity) { FloatArray(16).also { transforms.getTransform(instance, it) } }
        val matrix = original.copyOf()
        for (index in intArrayOf(0, 1, 2)) matrix[index] *= x
        for (index in intArrayOf(4, 5, 6)) matrix[index] *= y
        for (index in intArrayOf(8, 9, 10)) matrix[index] *= z
        transforms.setTransform(instance, matrix)
    }

    private fun applyNamedVariants(engine: Engine, asset: FilamentAsset, config: Avatar3dConfig) {
        val renderables = engine.renderableManager
        val selected = mapOf(
            "hairstyle" to config.hairStyle,
            "faceshape" to config.faceShape,
            "eyes" to config.eyes,
            "eyebrows" to config.eyebrows,
            "nose" to config.nose,
            "mouth" to config.mouth,
            "outfit" to config.outfit,
            "shoes" to config.shoes,
            "accessories" to config.accessories,
        )
        asset.renderableEntities.forEach { entity ->
            val name = asset.getName(entity)?.lowercase().orEmpty()
            val parts = name.split('_', limit = 2)
            val option = parts.getOrNull(1)?.toIntOrNull() ?: return@forEach
            val chosen = selected[parts[0]] ?: return@forEach
            val instance = renderables.getInstance(entity)
            if (instance != 0) {
                renderables.setLayerMask(instance, 0xFF, if (option == chosen) 0x01 else 0x00)
            }
        }
    }

    private fun applyMaterialColors(asset: FilamentAsset, config: Avatar3dConfig) {
        val skin = paletteColor(config.skinTone)
        val hair = hairColor(config.hairColor)
        asset.instance.materialInstances.forEach { material ->
            val tint = when (material.name.lowercase()) {
                "skin" -> skin
                "hair", "brows" -> hair
                "outfit" -> outfitColor(config.outfit)
                "eyes" -> eyeColor(config.eyes)
                "shoes" -> outfitColor(config.shoes)
                "accessories" -> hair
                else -> null
            } ?: return@forEach
            setBaseColorIfAvailable(material, tint)
        }
    }

    private fun setBaseColorIfAvailable(material: MaterialInstance, color: Int) {
        val parameter = when {
            material.material.hasParameter("baseColorFactor") -> "baseColorFactor"
            material.material.hasParameter("baseColor") -> "baseColor"
            else -> null
        } ?: return
        material.setParameter(
            parameter,
            Colors.RgbaType.SRGB,
            android.graphics.Color.red(color) / 255f,
            android.graphics.Color.green(color) / 255f,
            android.graphics.Color.blue(color) / 255f,
            android.graphics.Color.alpha(color) / 255f,
        )
    }

    private fun paletteColor(index: Int) = intArrayOf(
        0xFFFFE0BD.toInt(), 0xFFF1C27D.toInt(), 0xFFE0AC69.toInt(), 0xFFC68642.toInt(),
        0xFF8D5524.toInt(), 0xFF6F3E20.toInt(), 0xFF4A2912.toInt(), 0xFF321B0D.toInt(),
    )[index.coerceIn(0, 7)]

    private fun hairColor(index: Int) = intArrayOf(
        0xFF1F1712.toInt(), 0xFF3B2417.toInt(), 0xFF664229.toInt(), 0xFF8A5A32.toInt(),
        0xFFC08A52.toInt(), 0xFFE2C18A.toInt(), 0xFF2C1B3B.toInt(), 0xFFB34367.toInt(),
        0xFF4A7791.toInt(), 0xFFDB6B43.toInt(), 0xFFB7A58B.toInt(),
    )[index.coerceIn(0, 10)]

    private fun outfitColor(index: Int) = intArrayOf(
        0xFF334E68.toInt(), 0xFFB34367.toInt(), 0xFF3F7D6A.toInt(), 0xFFD49A46.toInt(),
        0xFF805A9E.toInt(), 0xFF3C86A8.toInt(), 0xFF6A7660.toInt(), 0xFFE8E1D8.toInt(),
    )[index.coerceIn(0, 7)]

    private fun eyeColor(index: Int) = intArrayOf(
        0xFF38251A.toInt(), 0xFF5A3925.toInt(), 0xFF377A57.toInt(), 0xFF4D83A6.toInt(),
        0xFF8A6745.toInt(), 0xFF28232A.toInt(),
    )[index.coerceIn(0, 5)]

    private fun applyNamedMorphTargets(engine: Engine, asset: FilamentAsset, config: Avatar3dConfig) {
        val renderables = engine.renderableManager
        for (entity in asset.entities) {
            val instance = renderables.getInstance(entity)
            if (instance == 0) continue
            val names = asset.getMorphTargetNames(entity)
            if (names.isEmpty() || renderables.getMorphTargetCount(instance) == 0) continue
            val weights = FloatArray(names.size)
            names.forEachIndexed { index, name ->
                weights[index] = when (name.lowercase()) {
                    "smile", "mouth_smile" -> if (config.expression == 1) 1f else 0f
                    "frown", "mouth_frown" -> if (config.expression == 2) 1f else 0f
                    "surprise", "mouth_surprise" -> if (config.expression == 3) 1f else 0f
                    "wink" -> if (config.expression == 4) 1f else 0f
                    "closed", "eyes_closed" -> if (config.expression == 5) 1f else 0f
                    else -> 0f
                }
            }
            renderables.setMorphWeights(instance, weights, 0)
        }
    }
}
