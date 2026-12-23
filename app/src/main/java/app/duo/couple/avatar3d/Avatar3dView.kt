package app.duo.couple.avatar3d

import android.content.Context
import android.view.Choreographer
import android.view.MotionEvent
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
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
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
                Avatar3dSurface(context) {
                    modelError = it
                    latestErrorHandler(it)
                }
            },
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
    private var yaw = 0f
    private var pitch = 0f
    private var distance = 3.2f
    private var lastX = 0f
    private var lastY = 0f
    private var destroyed = false
    private val lightEntities = mutableListOf<Int>()

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!destroyed) {
                draw(frameTimeNanos)
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    init {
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
            val bytes = context.assets.open("avatar/dev_base.glb").use { it.readBytes() }
            val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes)
            buffer.flip()
            val loaded = assetLoader.createAsset(buffer) ?: error("Filament could not parse the GLB model.")
            asset = loaded
            resourceLoader.loadResources(loaded)
            scene.addEntities(loaded.entities)
        } catch (error: Exception) {
            android.util.Log.e("Avatar3dSurface", "Unable to load 3D avatar asset", error)
            onModelError("3D base asset unavailable. Rebuild with the CI-downloaded dev_base.glb.")
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        swapChain = engine.createSwapChain(holder.surface)
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        filamentView.viewport = Viewport(0, 0, width, height)
        camera.setProjection(45.0, width.toDouble() / height.coerceAtLeast(1), 0.1, 100.0, Camera.Fov.VERTICAL)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        swapChain?.let(engine::destroySwapChain)
        swapChain = null
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - lastX
                val dy = event.y - lastY
                yaw -= dx * 0.008f
                pitch = (pitch + dy * 0.006f).coerceIn(-1.1f, 1.1f)
                updateCamera()
                lastX = event.x
                lastY = event.y
            }
        }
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
        Choreographer.getInstance().removeFrameCallback(frameCallback)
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
}
