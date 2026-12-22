package app.duo.couple.avatar

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** The ten character states required by the brief. */
enum class AvatarState(val label: String) {
    IDLE("Idle"),
    TYPING("Typing"),
    SENDING("Sending"),
    RECEIVED("Received"),
    LOVE("Love"),
    SAD("Sad"),
    EXCITED("Excited"),
    SLEEPING("Sleeping"),
    WALKING("Walking"),
    ERROR("Error");

    /** Looping states stay until replaced. The others are one-shots that fall back to the base state. */
    val loops: Boolean get() = this == IDLE || this == TYPING || this == SLEEPING || this == WALKING
}

const val EYES_NORMAL = 0
const val EYES_HAPPY = 1   // ^ ^
const val EYES_CLOSED = 2  // u u (sleeping)
const val EYES_HEARTS = 3

const val MOUTH_DEFAULT = 0 // follows the avatar's chosen expression
const val MOUTH_SMILE_BIG = 1
const val MOUTH_FROWN = 2
const val MOUTH_O = 3
const val MOUTH_WAVY = 4
const val MOUTH_FLAT = 5
const val MOUTH_LAUGH = 6
const val MOUTH_SOFT = 7

/**
 * One frame of animation. Reused every frame so drawing never allocates.
 * Arm angles are "outward" degrees: 0 hangs straight down, 90 points sideways, 180 points up.
 * Positive brow tilt means the inner end goes down (angry), negative means up (sad).
 */
class Pose {
    var state = AvatarState.IDLE
    var t = 0f
    var clock = 0f
    var dx = 0f
    var dy = 0f
    var rot = 0f
    var scaleX = 1f
    var scaleY = 1f
    var breath = 0f
    var headRot = 0f
    var headDy = 0f
    var lookX = 0f
    var lookY = 0f
    var blink = 0f
    var eyeMode = EYES_NORMAL
    var browLy = 0f
    var browRy = 0f
    var browLt = 0f
    var browRt = 0f
    var mouth = MOUTH_DEFAULT
    var blush = 0f
    var armLo = 0f
    var foreLo = 0f
    var armRo = 0f
    var foreRo = 0f
    var footL = 0f
    var footR = 0f
    var armsFront = false
    var device = false

    fun reset() {
        dx = 0f; dy = 0f; rot = 0f; scaleX = 1f; scaleY = 1f
        breath = 0f; headRot = 0f; headDy = 0f
        lookX = 0f; lookY = 0f; blink = 0f; eyeMode = EYES_NORMAL
        browLy = 0f; browRy = 0f; browLt = 0f; browRt = 0f
        mouth = MOUTH_DEFAULT; blush = 0f
        armLo = 0f; foreLo = 0f; armRo = 0f; foreRo = 0f
        footL = 0f; footR = 0f
        armsFront = false; device = false
    }

    companion object {
        /** A calm, eyes-open pose used for thumbnails and previews. */
        val NEUTRAL: Pose = Pose().also { AvatarMotion.compute(it, AvatarState.IDLE, 0f, 0.3f); it.blink = 0f; it.lookX = 0f }
    }
}

object AvatarMotion {
    private const val TAU = 6.2831855f

    fun duration(s: AvatarState): Float = when (s) {
        AvatarState.SENDING -> 1.1f
        AvatarState.RECEIVED -> 1.8f
        AvatarState.LOVE -> 2.6f
        AvatarState.SAD -> 2.6f
        AvatarState.EXCITED -> 2.4f
        AvatarState.ERROR -> 2.2f
        else -> Float.MAX_VALUE
    }

    private fun smooth(x: Float): Float {
        val v = x.coerceIn(0f, 1f)
        return v * v * (3f - 2f * v)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    /** Ease in over [inT] seconds, hold, ease out over the last [outT] seconds. */
    private fun env(t: Float, dur: Float, inT: Float, outT: Float): Float =
        minOf(smooth(t / inT), smooth((dur - t) / outT))

    private fun tri(x: Float): Float = 1f - abs(2f * x - 1f)

    private fun blinkAmount(clock: Float): Float {
        val period = 3.7f
        val dur = 0.16f
        val phase = clock % period
        var b = 0f
        if (phase > period - dur) b = tri((phase - (period - dur)) / dur)
        val cycle = (clock / period).toInt()
        if (cycle % 3 == 2 && phase >= 0.45f && phase <= 0.45f + dur) b = max(b, tri((phase - 0.45f) / dur))
        return b
    }

    fun compute(p: Pose, state: AvatarState, t: Float, clock: Float) {
        p.reset()
        p.state = state
        p.t = t
        p.clock = clock
        p.breath = 0.5f + 0.5f * sin(clock * (TAU / 3.6f))
        p.blink = blinkAmount(clock)
        p.lookX = 0.35f * sin(clock * 0.7f)
        val sway = sin(clock * 1.3f)
        p.armLo = 7f + 2f * sway
        p.armRo = 7f - 2f * sway
        p.foreLo = -8f
        p.foreRo = -8f
        when (state) {
            AvatarState.IDLE -> p.headRot = 1.2f * sin(clock * 0.9f)
            AvatarState.TYPING -> typing(p, t)
            AvatarState.SENDING -> sending(p, t)
            AvatarState.RECEIVED -> received(p, t)
            AvatarState.LOVE -> love(p, t)
            AvatarState.SAD -> sad(p, t)
            AvatarState.EXCITED -> excited(p, t)
            AvatarState.SLEEPING -> sleeping(p, clock)
            AvatarState.WALKING -> walking(p, t)
            AvatarState.ERROR -> error(p, t)
        }
    }

    private fun typing(p: Pose, t: Float) {
        val e = smooth(t / 0.25f)
        val wob = sin(t * 15f)
        p.armLo = lerp(p.armLo, 35f, e)
        p.armRo = lerp(p.armRo, 35f, e)
        p.foreLo = lerp(p.foreLo, -140f + 12f * wob, e)
        p.foreRo = lerp(p.foreRo, -140f - 12f * wob, e)
        p.lookY = 0.7f
        p.headRot = 2f * sin(t * 3f)
        p.headDy = 1.5f
        p.device = true
        p.dy = -0.6f * abs(sin(t * 7.5f))
    }

    private fun sending(p: Pose, t: Float) {
        val u = t / duration(AvatarState.SENDING)
        // wind up, throw, follow through, recover
        val up = when {
            u < 0.28f -> lerp(7f, 150f, smooth(u / 0.28f))
            u < 0.45f -> lerp(150f, 112f, smooth((u - 0.28f) / 0.17f))
            u < 0.70f -> 112f
            else -> lerp(112f, 7f, smooth((u - 0.70f) / 0.30f))
        }
        val fore = when {
            u < 0.28f -> lerp(-8f, -50f, smooth(u / 0.28f))
            u < 0.45f -> lerp(-50f, 5f, smooth((u - 0.28f) / 0.17f))
            u < 0.70f -> 5f
            else -> lerp(5f, -8f, smooth((u - 0.70f) / 0.30f))
        }
        p.armRo = up
        p.foreRo = fore
        p.armLo = 12f
        p.rot = when {
            u < 0.28f -> lerp(0f, -4f, smooth(u / 0.28f))
            u < 0.45f -> lerp(-4f, 5f, smooth((u - 0.28f) / 0.17f))
            else -> lerp(5f, 0f, smooth((u - 0.45f) / 0.55f))
        }
        if (u in 0.40f..0.88f) {
            p.eyeMode = EYES_HAPPY
            p.mouth = MOUTH_SMILE_BIG
            p.blush = 0.5f
        }
    }

    private fun received(p: Pose, t: Float) {
        val e = env(t, duration(AvatarState.RECEIVED), 0.25f, 0.35f)
        p.armRo = lerp(p.armRo, 150f, e)
        p.foreRo = lerp(p.foreRo, -20f + 24f * sin(t * 17f), e)
        p.dy = -abs(sin(t * 6.5f)) * 9f * e
        p.scaleY = 1f + 0.03f * cos(t * 13f) * e
        p.rot = 3f * sin(t * 6.5f) * e
        p.headRot = 6f * sin(t * 3.2f) * e
        if (e > 0.5f) p.eyeMode = EYES_HAPPY
        if (e > 0.3f) p.mouth = MOUTH_SMILE_BIG
        p.blush = 0.6f * e
    }

    private fun love(p: Pose, t: Float) {
        val e = env(t, duration(AvatarState.LOVE), 0.3f, 0.4f)
        p.armLo = lerp(p.armLo, 32f, e)
        p.armRo = lerp(p.armRo, 32f, e)
        p.foreLo = lerp(p.foreLo, -128f, e)
        p.foreRo = lerp(p.foreRo, -128f, e)
        p.armsFront = true
        p.rot = 3.5f * sin(t * 3.4f) * e
        p.headRot = 7f * sin(t * 3.4f + 0.6f) * e
        p.dy = -abs(sin(t * 3.4f)) * 3f * e
        if (e > 0.35f) {
            p.eyeMode = EYES_HEARTS
            p.mouth = MOUTH_SOFT
        }
        p.blush = e
        p.browLy = -2f * e
        p.browRy = -2f * e
    }

    private fun sad(p: Pose, t: Float) {
        val e = env(t, duration(AvatarState.SAD), 0.4f, 0.5f)
        p.headDy = 5f * e
        p.headRot = -5f * e + 2f * sin(t * 1.6f) * e
        p.scaleY = 1f - 0.02f * e
        p.armLo = lerp(p.armLo, 2f, e)
        p.armRo = lerp(p.armRo, 2f, e)
        p.foreLo = lerp(p.foreLo, 0f, e)
        p.foreRo = lerp(p.foreRo, 0f, e)
        p.browLt = -16f * e
        p.browRt = -16f * e
        p.browLy = 2f * e
        p.browRy = 2f * e
        if (e > 0.3f) p.mouth = MOUTH_FROWN
        p.lookY = 0.8f * e
        p.lookX = 0f
    }

    private fun excited(p: Pose, t: Float) {
        val e = env(t, duration(AvatarState.EXCITED), 0.15f, 0.4f)
        val hop = abs(sin(t * 7.5f))
        p.dy = -hop * 20f * e
        p.scaleY = 1f + 0.05f * (hop - 0.5f) * e
        p.scaleX = 1f - 0.04f * (hop - 0.5f) * e
        p.armLo = lerp(p.armLo, 158f + 8f * sin(t * 15f), e)
        p.armRo = lerp(p.armRo, 158f - 8f * sin(t * 15f), e)
        p.foreLo = lerp(p.foreLo, -10f, e)
        p.foreRo = lerp(p.foreRo, -10f, e)
        if (e > 0.3f) {
            p.eyeMode = EYES_HAPPY
            p.mouth = MOUTH_LAUGH
        }
        p.blush = 0.7f * e
        p.rot = 2.5f * sin(t * 7.5f) * e
    }

    private fun sleeping(p: Pose, clock: Float) {
        val b = 0.5f + 0.5f * sin(clock * (TAU / 4.6f))
        p.eyeMode = EYES_CLOSED
        p.blink = 0f
        p.breath = b
        p.headRot = 9f + 1.5f * sin(clock * (TAU / 4.6f))
        p.headDy = 4f
        p.rot = 1.5f
        p.armLo = 4f
        p.armRo = 4f
        p.mouth = MOUTH_O
        p.browLy = 1.5f
        p.browRy = 1.5f
        p.lookX = 0f
    }

    private fun walking(p: Pose, t: Float) {
        val ph = t * 9.5f
        val s = sin(ph)
        p.footL = max(0f, s) * 9f
        p.footR = max(0f, -s) * 9f
        p.dy = -abs(s) * 3.5f
        p.rot = 2.2f * s
        p.armLo = 8f + 14f * s
        p.armRo = 8f - 14f * s
        p.foreLo = -10f
        p.foreRo = -10f
        p.headRot = -1.5f * s
        p.mouth = MOUTH_SOFT
    }

    private fun error(p: Pose, t: Float) {
        val e = env(t, duration(AvatarState.ERROR), 0.2f, 0.35f)
        p.headRot = 9f * sin(t * 5.5f) * e
        p.rot = 1.5f * sin(t * 5.5f) * e
        p.browLy = -5f * e
        p.browLt = -10f * e
        p.browRy = 2.5f * e
        p.browRt = 12f * e
        if (e > 0.25f) p.mouth = MOUTH_WAVY
        p.lookX = 0.9f * sin(t * 3.2f) * e
        p.lookY = -0.3f * e
        p.armRo = lerp(p.armRo, 100f, e)
        p.foreRo = lerp(p.foreRo, 95f + 6f * sin(t * 9f), e)
        p.armsFront = true
    }
}

/**
 * Turns "what state is the character in" into a Pose for any moment in time.
 * [setBase] changes the looping state; [play] fires a one-shot that returns to the base state when done.
 */
class AvatarAnimator {
    private val origin = System.nanoTime()
    private var base = AvatarState.IDLE
    private var baseStart = origin
    private var shot: AvatarState? = null
    private var shotStart = origin
    val pose = Pose()

    val currentState: AvatarState get() = shot ?: base

    fun setBase(state: AvatarState, now: Long = System.nanoTime()) {
        if (state != base) {
            base = state
            baseStart = now
        }
    }

    fun play(state: AvatarState, now: Long = System.nanoTime()) {
        if (state.loops) {
            shot = null
            setBase(state, now)
        } else {
            shot = state
            shotStart = now
        }
    }

    fun update(now: Long = System.nanoTime()): Pose {
        val clock = (now - origin) / 1_000_000_000f
        var state = base
        var t = (now - baseStart) / 1_000_000_000f
        val s = shot
        if (s != null) {
            val dt = (now - shotStart) / 1_000_000_000f
            if (dt < AvatarMotion.duration(s)) {
                state = s
                t = dt
            } else {
                shot = null
            }
        }
        AvatarMotion.compute(pose, state, t, clock)
        return pose
    }
}
