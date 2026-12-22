package app.duo.couple.avatar

import android.content.Context
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import app.duo.couple.data.AvatarConfig

/**
 * Plain Android view that animates an avatar. The floating overlay uses this directly, so the overlay
 * service never needs Compose. Frame rate is capped to keep low-end phones cool.
 */
class AvatarView(context: Context) : View(context) {
    private val renderer = AvatarRenderer()
    private val animator = AvatarAnimator()
    private var config = AvatarConfig()
    private var running = false
    var crop: AvatarCrop = AvatarCrop.FULL
        set(value) { field = value; invalidate() }

    /** Milliseconds between frames. 33 is about 30 fps. */
    var frameIntervalMs: Long = 33L

    fun setAvatar(c: AvatarConfig) {
        if (c != config) {
            config = c
            invalidate()
        }
    }

    fun setBase(state: AvatarState) = animator.setBase(state)

    fun play(state: AvatarState) = animator.play(state)

    val currentState: AvatarState get() = animator.currentState

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        running = true
        postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        running = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val pose = animator.update()
        renderer.draw(canvas, config, pose, width.toFloat(), height.toFloat(), crop, crop == AvatarCrop.FULL)
        if (running) postInvalidateDelayed(frameIntervalMs)
    }
}

/** A one-shot animation request. A new [id] replays the animation even if the state is the same. */
class AvatarCue(val state: AvatarState, val id: Long = System.nanoTime())

/**
 * Compose wrapper around [AvatarRenderer]. [state] is the looping base state; [cue] fires one-shot
 * animations such as sending or receiving. Set [animate] to false for a still thumbnail.
 */
@Composable
fun AvatarCanvas(
    config: AvatarConfig,
    modifier: Modifier = Modifier,
    state: AvatarState = AvatarState.IDLE,
    cue: AvatarCue? = null,
    crop: AvatarCrop = AvatarCrop.FULL,
    animate: Boolean = true,
) {
    val renderer = remember { AvatarRenderer() }
    val animator = remember { AvatarAnimator() }
    var frame by remember { mutableLongStateOf(0L) }

    LaunchedEffect(state) { animator.setBase(state) }
    LaunchedEffect(cue?.id) { cue?.let { animator.play(it.state) } }
    if (animate) {
        LaunchedEffect(Unit) {
            var last = 0L
            while (true) {
                androidx.compose.runtime.withFrameNanos { now ->
                    if (now - last >= 33_000_000L) {
                        last = now
                        frame = now
                    }
                }
            }
        }
    }

    ComposeCanvas(modifier.clipToBounds()) {
        val tick = frame // reading the state here is what makes this canvas redraw on every tick
        drawIntoCanvas { canvas ->
            if (tick < 0L) return@drawIntoCanvas // never true; keeps the read explicit
            if (animate) {
                renderer.draw(canvas.nativeCanvas, config, animator.update(), size.width, size.height, crop, crop == AvatarCrop.FULL)
            } else {
                renderer.drawStill(canvas.nativeCanvas, config, size.width, size.height, crop)
            }
        }
    }
}
