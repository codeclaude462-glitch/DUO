package app.duo.couple.avatar3d

import android.content.Context
import android.util.Log
import android.view.Choreographer
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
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
import kotlin.math.max
import kotlin.math.sin

private object FilamentInit {
    @Volatile
    private var initialized = false

    fun ensureInitialized() {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            Filament.init()
            try {
                System.loadLibrary("gltfio-jni")
            } catch (_: UnsatisfiedLinkError) {
                // In case the native symbols are bundled differently or already loaded.
            }
            initialized = true
        }
    }
}

@Composable
fun Avatar3dPreview(
    config: Avatar3dConfig,
    modifier: Modifier = Modifier,
    onModelError: (String) -> Unit = {},
) {
    val latestErrorHandler by rememberUpdatedState(onModelError)
    var modelError by remember(config) { mutableStateOf<String?>(null) }

    Box(modifier.background(Color(0xFF2C2531))) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                Avatar3dSurface(context) { message ->
                    modelError = message
                    latestErrorHandler(message)
                }
            },
            update = { surface ->
                surface.applyConfig(config)
            },
        )
        modelError?.let { errorText ->
            Text(
                text = errorText,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(12.dp),
            )
        }
    }
}

private class Avatar3dSurface(
    context: Context,
    private val onModelError: (String) -> Unit,
) : SurfaceView(context), SurfaceHolder.Callback {

    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var cameraEntity: Int = 0
    private var camera: Camera? = null
    private var filamentView: View? = null
    private var materialProvider: UbershaderProvider? = null
    private var assetLoader: AssetLoader? = null
    private var resourceLoader: ResourceLoader? = null
    private var asset: FilamentAsset? = null
    private var swapChain: SwapChain? = null

    private var yaw = 0f
    private var pitch = 0.1f
    private var distance = 3.2f
    private var targetX = 0.0
    private var targetY = 0.85
    private var targetZ = 0.0
    private var lastX = 0f
    private var lastY = 0f
    private var destroyed = false
    private var initAttempted = false
    private var modelLoaded = false
    private var lastWidth = 0
    private var lastHeight = 0

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!destroyed) {
                draw(frameTimeNanos)
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    init {
        holder.addCallback(this)
        isFocusable = true
    }

    fun applyConfig(config: Avatar3dConfig) {
        updateCamera()
    }

    private fun reportError(prefix: String, error: Throwable) {
        Log.e("Avatar3dSurface", prefix, error)
        val detail = "${error.javaClass.simpleName}: ${error.message ?: "unknown error"}"
        post { onModelError("$prefix\n$detail") }
    }

    private fun initEngineIfNeeded(): Boolean {
        if (initAttempted) return engine != null
        initAttempted = true
        return try {
            FilamentInit.ensureInitialized()
            val eng = Engine.create()
            val ren = eng.createRenderer()
            val scn = eng.createScene()
            val camEntity = EntityManager.get().create()
            val cam = eng.createCamera(camEntity)
            val view = eng.createView()
            val matProvider = UbershaderProvider(eng)
            val loader = AssetLoader(eng, matProvider, EntityManager.get())
            val resLoader = ResourceLoader(eng)

            view.scene = scn
            view.camera = cam
            view.blendMode = View.BlendMode.OPAQUE

            val sun = EntityManager.get().create()
            LightManager.Builder(LightManager.Type.SUN)
                .color(1.0f, 0.94f, 0.86f)
                .intensity(100_000.0f)
                .direction(0.0f, -0.5f, -1.0f)
                .build(eng, sun)
            scn.addEntity(sun)

            engine = eng
            renderer = ren
            scene = scn
            cameraEntity = camEntity
            camera = cam
            filamentView = view
            materialProvider = matProvider
            assetLoader = loader
            resourceLoader = resLoader

            if (lastWidth > 0 && lastHeight > 0) {
                updateViewport(lastWidth, lastHeight)
            }
            updateCamera()
            true
        } catch (t: Throwable) {
            reportError("3D engine init failed", t)
            false
        }
    }

    private fun loadModelIfNeeded() {
        if (modelLoaded || destroyed) return
        val loader = assetLoader ?: return
        val resLoader = resourceLoader ?: return
        val scn = scene ?: return
        try {
            val bytes = context.assets.open("avatar/dev_base.glb").use { it.readBytes() }
            val buffer = ByteBuffer.allocateDirect(bytes.size)
                .order(ByteOrder.nativeOrder())
                .put(bytes)
            buffer.flip()

            val loaded = loader.createAsset(buffer)
                ?: error("Filament could not parse dev_base.glb")
            asset = loaded
            resLoader.loadResources(loaded)
            scn.addEntities(loaded.entities)

            val box = loaded.boundingBox
            val center = box.center
            val half = box.halfExtent
            targetX = center[0].toDouble()
            targetY = center[1].toDouble()
            targetZ = center[2].toDouble()
            val maxExtent = max(half[0], max(half[1], half[2])).coerceAtLeast(0.25f)
            distance = maxExtent * 3.4f
            updateCamera()

            modelLoaded = true
        } catch (t: Throwable) {
            reportError("3D model load failed", t)
        }
    }

    private fun updateViewport(width: Int, height: Int) {
        filamentView?.viewport = Viewport(0, 0, width, height)
        camera?.setProjection(
            45.0,
            width.toDouble() / height.coerceAtLeast(1),
            0.05,
            100.0,
            Camera.Fov.VERTICAL,
        )
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        if (!initEngineIfNeeded()) return
        try {
            swapChain = engine?.createSwapChain(holder.surface)
        } catch (t: Throwable) {
            reportError("SwapChain creation failed", t)
            return
        }
        loadModelIfNeeded()
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        lastWidth = width
        lastHeight = height
        updateViewport(width, height)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        val eng = engine
        val chain = swapChain
        if (eng != null && chain != null) {
            try {
                eng.destroySwapChain(chain)
            } catch (_: Throwable) {
            }
        }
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
        val cam = camera ?: return
        val horizontal = distance * cos(pitch)
        cam.lookAt(
            targetX + (horizontal * sin(yaw)).toDouble(),
            targetY + (distance * sin(pitch)).toDouble(),
            targetZ + (horizontal * cos(yaw)).toDouble(),
            targetX,
            targetY,
            targetZ,
            0.0,
            1.0,
            0.0,
        )
    }

    private fun draw(frameTimeNanos: Long) {
        val ren = renderer ?: return
        val chain = swapChain ?: return
        val view = filamentView ?: return
        try {
            if (ren.beginFrame(chain, frameTimeNanos)) {
                ren.clearOptions = Renderer.ClearOptions().apply {
                    clear = true
                    discard = true
                    clearColor = doubleArrayOf(0.17, 0.14, 0.19, 1.0)
                }
                ren.render(view)
                ren.endFrame()
            }
        } catch (t: Throwable) {
            destroyed = true
            Choreographer.getInstance().removeFrameCallback(frameCallback)
            reportError("3D render error", t)
        }
    }

    override fun onDetachedFromWindow() {
        destroyed = true
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        val eng = engine
        try {
            swapChain?.let { eng?.destroySwapChain(it) }
            swapChain = null
            asset?.let {
                scene?.removeEntities(it.entities)
                assetLoader?.destroyAsset(it)
            }
            asset = null
            resourceLoader?.destroy()
            resourceLoader = null
            assetLoader?.destroy()
            assetLoader = null
            materialProvider?.destroyMaterials()
            materialProvider?.destroy()
            materialProvider = null
            filamentView?.let { eng?.destroyView(it) }
            filamentView = null
            if (cameraEntity != 0) {
                eng?.destroyCameraComponent(cameraEntity)
                EntityManager.get().destroy(cameraEntity)
                cameraEntity = 0
            }
            camera = null
            scene?.let { eng?.destroyScene(it) }
            scene = null
            renderer?.let { eng?.destroyRenderer(it) }
            renderer = null
            eng?.destroy()
            engine = null
        } catch (t: Throwable) {
            Log.e("Avatar3dSurface", "Cleanup error", t)
        }
        super.onDetachedFromWindow()
    }
}
