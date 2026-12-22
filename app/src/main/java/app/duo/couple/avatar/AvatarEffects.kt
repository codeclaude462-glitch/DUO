package app.duo.couple.avatar

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Particles and props around the character: hearts, tears, confetti, Zzz, typing bubble, paper plane. */
internal class AvatarEffects {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()
    private val path = Path()
    private val confettiColors = intArrayOf(
        0xFFFF4D7D.toInt(), 0xFFFFC83D.toInt(), 0xFF5AC8FA.toInt(),
        0xFF7C5CE0.toInt(), 0xFF34D399.toInt(), 0xFFFF8A5B.toInt(),
    )

    fun draw(c: Canvas, l: AvatarLayout, p: Pose) {
        val eTop = max(l.headTop, 58f)
        when (p.state) {
            AvatarState.TYPING -> typingBubble(c, l, p)
            AvatarState.SENDING -> plane(c, p)
            AvatarState.RECEIVED -> {
                val fade = fadeOut(p, AvatarState.RECEIVED)
                sparkle(c, -66f, eTop + 8f, 6f + 2f * sin(p.t * 9f), fade)
                sparkle(c, 70f, eTop - 4f, 5f + 2f * sin(p.t * 8f + 1f), fade)
            }
            AvatarState.LOVE -> hearts(c, p, eTop)
            AvatarState.SAD -> tears(c, l, p)
            AvatarState.EXCITED -> {
                confetti(c, p)
                val fade = fadeOut(p, AvatarState.EXCITED)
                sparkle(c, -60f, eTop + 4f, 7f + 2f * sin(p.t * 10f), fade)
                sparkle(c, 64f, eTop + 14f, 6f + 2f * sin(p.t * 9f + 2f), fade)
            }
            AvatarState.SLEEPING -> zzz(c, l, p)
            AvatarState.ERROR -> confused(c, l, p, eTop)
            else -> Unit
        }
    }

    private fun fadeOut(p: Pose, s: AvatarState): Float =
        ((AvatarMotion.duration(s) - p.t) / 0.4f).coerceIn(0f, 1f)

    private fun heart(c: Canvas, x: Float, y: Float, size: Float, color: Int) {
        c.save()
        c.translate(x, y)
        c.scale(size, size)
        fill.color = color
        c.drawPath(Shapes.heart, fill)
        c.restore()
    }

    private fun sparkle(c: Canvas, x: Float, y: Float, size: Float, fade: Float) {
        c.save()
        c.translate(x, y)
        c.scale(size, size)
        fill.color = Tint.withAlpha(0xFFFFC83D.toInt(), (230 * fade).toInt())
        c.drawPath(Shapes.star, fill)
        c.restore()
    }

    private fun typingBubble(c: Canvas, l: AvatarLayout, p: Pose) {
        val cx = min(l.fw + 16f, 68f)
        val cy = max(l.headTop, 56f) - 2f
        val k = (p.t / 0.18f).coerceIn(0f, 1f)
        val s = k * k * (3f - 2f * k)
        c.save()
        c.translate(cx, cy)
        c.scale(s, s)
        rect.set(-23f, -12f, 23f, 12f)
        fill.color = Color.WHITE
        c.drawRoundRect(rect, 12f, 12f, fill)
        path.reset()
        path.moveTo(-14f, 10f); path.lineTo(-21f, 20f); path.lineTo(-6f, 11f); path.close()
        c.drawPath(path, fill)
        line.color = Tint.withAlpha(Color.BLACK, 45)
        line.strokeWidth = 1.4f
        c.drawRoundRect(rect, 12f, 12f, line)
        fill.color = 0xFFE0457B.toInt()
        for (i in 0..2) {
            val bounce = sin(p.clock * 9f - i * 0.9f)
            c.drawCircle(-10f + i * 10f, bounce * 2.6f, 3.2f, fill)
        }
        c.restore()
    }

    private fun plane(c: Canvas, p: Pose) {
        val u = p.t / AvatarMotion.duration(AvatarState.SENDING)
        if (u < 0.42f) return
        val k = ((u - 0.42f) / 0.58f).coerceIn(0f, 1f)
        val ease = 1f - (1f - k) * (1f - k)
        val x = 80f + 62f * k
        val y = 150f - 150f * ease
        val alpha = if (k < 0.7f) 255 else (255 * (1f - (k - 0.7f) / 0.3f)).toInt()
        c.save()
        c.translate(x, y)
        c.rotate(-35f + 10f * k)
        val sc = 1.3f - 0.5f * k
        c.scale(sc, sc)
        fill.color = Tint.withAlpha(Color.WHITE, alpha)
        path.reset(); path.moveTo(13f, 0f); path.lineTo(-10f, -8f); path.lineTo(-4f, 0f); path.close()
        c.drawPath(path, fill)
        fill.color = Tint.withAlpha(0xFFC9D2F0.toInt(), alpha)
        path.reset(); path.moveTo(13f, 0f); path.lineTo(-4f, 0f); path.lineTo(-8f, 7f); path.close()
        c.drawPath(path, fill)
        c.restore()
        sparkle(c, x - 14f, y + 10f, 4f * (1f - k), 1f)
    }

    private fun hearts(c: Canvas, p: Pose, eTop: Float) {
        val fade = fadeOutLong(p, AvatarState.LOVE)
        for (i in 0 until 6) {
            val ph = (p.t * 0.6f + i * 0.17f) % 1f
            val side = if (i % 2 == 0) -1f else 1f
            val x = side * (14f + 9f * (i % 3)) + sin((p.t + i) * 2.4f) * 7f
            val y = eTop - 2f - ph * 46f
            val s = 4.5f + 6f * sin(ph * PI_F)
            heart(c, x, y, s, Tint.withAlpha(0xFFFF4D7D.toInt(), (sin(ph * PI_F) * 235f * fade).toInt()))
        }
        val grow = (p.t / 0.3f).coerceIn(0f, 1f) * fade
        val pulse = 1f + 0.14f * sin(p.t * 9f)
        heart(c, 0f, 190f, 9f * pulse * grow, Tint.withAlpha(0xFFFF4D7D.toInt(), 255))
    }

    private fun fadeOutLong(p: Pose, s: AvatarState): Float =
        ((AvatarMotion.duration(s) - p.t) / 0.5f).coerceIn(0f, 1f)

    private fun tears(c: Canvas, l: AvatarLayout, p: Pose) {
        val fade = fadeOutLong(p, AvatarState.SAD) * (p.t / 0.5f).coerceIn(0f, 1f)
        for (i in 0..1) {
            val side = if (i == 0) -1f else 1f
            val ph = (p.t * 0.8f + i * 0.5f) % 1f
            val x = side * l.eyeX
            val y = l.hy + p.headDy + l.eyeY + 12f + ph * 30f
            val a = ((1f - ph) * 255f * fade).toInt()
            fill.color = Tint.withAlpha(0xFF7CC4F5.toInt(), a)
            drop(c, x, y, 1f)
        }
    }

    private fun drop(c: Canvas, x: Float, y: Float, s: Float) {
        c.save()
        c.translate(x, y)
        c.scale(s, s)
        path.reset()
        path.moveTo(0f, -7f)
        path.cubicTo(5f, -1f, 5f, 5f, 0f, 5f)
        path.cubicTo(-5f, 5f, -5f, -1f, 0f, -7f)
        c.drawPath(path, fill)
        c.restore()
    }

    private fun confetti(c: Canvas, p: Pose) {
        val fade = fadeOut(p, AvatarState.EXCITED)
        for (i in 0 until 16) {
            val speed = 70f + (i % 4) * 18f
            val y = ((p.t * speed + i * 31f) % 300f) - 20f
            if (y > 270f) continue
            val x = (((i * 53) % 180) - 90).toFloat() + sin(p.t * 3f + i) * 8f
            c.save()
            c.translate(x, y)
            c.rotate(p.t * 240f + i * 40f)
            fill.color = Tint.withAlpha(confettiColors[i % 6], (255 * fade).toInt())
            rect.set(-3f, -4.5f, 3f, 4.5f)
            c.drawRect(rect, fill)
            c.restore()
        }
    }

    private fun zzz(c: Canvas, l: AvatarLayout, p: Pose) {
        val ax = l.fw * 0.85f + 8f
        val ay = max(l.headTop, 58f) + 16f
        for (i in 0..2) {
            val ph = (p.clock * 0.45f + i * 0.34f) % 1f
            val a = sin(ph * PI_F)
            text.textSize = 13f + i * 5f
            text.color = Tint.withAlpha(0xFF7A86D8.toInt(), (a * 230f).toInt())
            c.drawText("Z", ax + i * 9f + ph * 8f, ay - ph * 34f - i * 4f, text)
        }
    }

    private fun confused(c: Canvas, l: AvatarLayout, p: Pose, eTop: Float) {
        val dur = AvatarMotion.duration(AvatarState.ERROR)
        val e = (p.t / 0.2f).coerceIn(0f, 1f) * ((dur - p.t) / 0.3f).coerceIn(0f, 1f)
        for (i in 0..1) {
            text.textSize = 24f - i * 7f
            text.color = Tint.withAlpha(0xFF8A7CF0.toInt(), (235f * e).toInt())
            val x = (if (i == 0) -1f else 1f) * (l.fw + 8f - i * 2f)
            val y = eTop + 6f - i * 14f + sin(p.clock * 6f + i) * 3f
            c.drawText("?", x, y, text)
        }
        fill.color = Tint.withAlpha(0xFF7CC4F5.toInt(), (230f * e).toInt())
        drop(c, l.fw * 0.78f, l.headTop + l.hh * 0.2f + p.headDy, 1f)
    }
}
