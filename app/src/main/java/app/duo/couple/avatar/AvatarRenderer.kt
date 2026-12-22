package app.duo.couple.avatar

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import app.duo.couple.data.AvatarConfig
import app.duo.couple.data.AvatarPalette
import app.duo.couple.data.Gender
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

enum class AvatarCrop { FULL, BUST, HEAD }

internal const val PI_F = 3.1415927f

internal object Tint {
    fun shade(c: Int, f: Float): Int = Color.argb(
        Color.alpha(c),
        (Color.red(c) * f).toInt().coerceIn(0, 255),
        (Color.green(c) * f).toInt().coerceIn(0, 255),
        (Color.blue(c) * f).toInt().coerceIn(0, 255),
    )

    fun mix(a: Int, b: Int, t: Float): Int = Color.argb(
        255,
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt().coerceIn(0, 255),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt().coerceIn(0, 255),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt().coerceIn(0, 255),
    )

    fun withAlpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)
}

internal object Shapes {
    /** Heart about 2.3 wide and 1.65 tall, centred near the origin. Scale it with the canvas. */
    val heart: Path = Path().apply {
        moveTo(0f, 0.95f)
        cubicTo(-1.9f, -0.2f, -1.25f, -1.7f, 0f, -0.7f)
        cubicTo(1.25f, -1.7f, 1.9f, -0.2f, 0f, 0.95f)
        close()
    }

    /** Four-point sparkle, radius 1. */
    val star: Path = Path().apply {
        moveTo(0f, -1f); lineTo(0.26f, -0.26f); lineTo(1f, 0f); lineTo(0.26f, 0.26f)
        lineTo(0f, 1f); lineTo(-0.26f, 0.26f); lineTo(-1f, 0f); lineTo(-0.26f, -0.26f)
        close()
    }
}

/** Proportions derived from the avatar's face shape, head size and build. World space is 200 x 280. */
internal class AvatarLayout(c: AvatarConfig) {
    private val hs = HEAD_SCALE[c.headSize]
    val fw = FACE_W[c.faceShape] * hs / 2f
    val hh = FACE_H[c.faceShape] * hs
    val chinY = 180f
    val hy = chinY - hh / 2f
    val headTop = chinY - hh
    val tw = BUILD_W[c.build] * (if (c.gender == Gender.FEMALE) 0.94f else 1f)
    val torsoTop = 170f
    val torsoBottom = 226f
    val ground = 262f
    val eyeY = hh * 0.05f
    val eyeX = fw * 0.44f
    val mouthY = eyeY + hh * 0.25f

    private companion object {
        val HEAD_SCALE = floatArrayOf(0.9f, 1.0f, 1.1f)
        val FACE_W = floatArrayOf(116f, 104f, 112f, 116f, 98f)
        val FACE_H = floatArrayOf(110f, 122f, 108f, 116f, 130f)
        val BUILD_W = floatArrayOf(58f, 68f, 80f)
    }
}

/**
 * Draws a DUO character with plain android.graphics calls.
 * One renderer is used by the editor, the chat screen and the floating overlay, so the same avatar
 * looks identical everywhere. Not thread-safe: use one instance per view, on the UI thread.
 */
class AvatarRenderer {
    private var cfg: AvatarConfig? = null
    private var lay = AvatarLayout(AvatarConfig())
    private val effects = AvatarEffects()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val tmp = RectF()
    private val path = Path()

    private val facePath = Path()
    private val hairBack = Path()
    private val hairFront = Path()
    private val hairExtra = Path()
    private val hairShine = Path()
    private val torsoPath = Path()
    private val skirtPath = Path()
    private val domePath = Path()
    private var hasHairBack = false

    private var skin = 0
    private var skinShade = 0
    private var hair = 0
    private var hairDark = 0
    private var hairLight = 0
    private var eyeCol = 0
    private var main = 0
    private var shirt = 0
    private var pants = 0

    /** Draws [config] posed as [pose] into a box of [width] x [height] pixels at the canvas origin. */
    fun draw(
        c: Canvas,
        config: AvatarConfig,
        pose: Pose,
        width: Float,
        height: Float,
        crop: AvatarCrop = AvatarCrop.FULL,
        withEffects: Boolean = true,
    ) {
        ensure(config)
        val l = lay
        val left: Float
        val top: Float
        val right: Float
        val bottom: Float
        when (crop) {
            AvatarCrop.FULL -> { left = -100f; top = 0f; right = 100f; bottom = 280f }
            AvatarCrop.BUST -> { left = -(l.fw + 26f); top = l.headTop - 22f; right = l.fw + 26f; bottom = l.torsoBottom - 6f }
            AvatarCrop.HEAD -> { left = -(l.fw + 20f); top = l.headTop - 20f; right = l.fw + 20f; bottom = l.chinY + 14f }
        }
        val scale = min(width / (right - left), height / (bottom - top))
        c.save()
        c.translate(width / 2f, height / 2f)
        c.scale(scale, scale)
        c.translate(-(left + right) / 2f, -(top + bottom) / 2f)
        if (crop == AvatarCrop.FULL) drawShadow(c, pose)
        drawFigure(c, pose)
        if (withEffects && crop == AvatarCrop.FULL) effects.draw(c, l, pose)
        c.restore()
    }

    /** A still, eyes-open picture for option tiles and previews. */
    fun drawStill(c: Canvas, config: AvatarConfig, width: Float, height: Float, crop: AvatarCrop = AvatarCrop.HEAD) {
        draw(c, config, Pose.NEUTRAL, width, height, crop, false)
    }

    // ---------------------------------------------------------------- geometry cache

    private fun ensure(config: AvatarConfig) {
        val c = config.sanitized()
        if (c == cfg) return
        cfg = c
        lay = AvatarLayout(c)
        skin = AvatarPalette.skin[c.skinTone]
        skinShade = Tint.shade(skin, 0.88f)
        hair = AvatarPalette.hair[c.hairColor]
        hairDark = Tint.shade(hair, 0.7f)
        hairLight = Tint.mix(hair, Color.WHITE, 0.32f)
        eyeCol = AvatarPalette.eye[c.eyeColor]
        main = AvatarPalette.outfit[c.outfitColor]
        shirt = if (c.outfit == 7) Tint.mix(main, Color.WHITE, 0.72f) else main
        pants = if (c.outfit == 7) main else Tint.shade(main, 0.55f)
        buildFace(c)
        buildHair(c)
        buildTorso(c)
    }

    private fun buildFace(c: AvatarConfig) {
        val l = lay
        facePath.reset()
        val fw = l.fw
        val hh = l.hh
        val t = -hh / 2f
        val b = hh / 2f
        when (c.faceShape) {
            2 -> {
                tmp.set(-fw, t, fw, b)
                facePath.addRoundRect(tmp, fw * 0.62f, hh * 0.34f, Path.Direction.CW)
            }
            3 -> {
                facePath.moveTo(0f, t)
                facePath.cubicTo(fw * 0.62f, t, fw, t + hh * 0.14f, fw, t + hh * 0.42f)
                facePath.cubicTo(fw, t + hh * 0.72f, fw * 0.45f, b - hh * 0.06f, 0f, b)
                facePath.cubicTo(-fw * 0.45f, b - hh * 0.06f, -fw, t + hh * 0.72f, -fw, t + hh * 0.42f)
                facePath.cubicTo(-fw, t + hh * 0.14f, -fw * 0.62f, t, 0f, t)
                facePath.close()
            }
            else -> {
                tmp.set(-fw, t, fw, b)
                facePath.addOval(tmp, Path.Direction.CW)
            }
        }
    }

    /** Builds the hair cap whose outer edge follows the head, with one of four hairline shapes. */
    private fun buildCap(p: Path, off: Float, kind: Int) {
        val fw = lay.fw
        val hh = lay.hh
        val rx = fw + off
        val ry = hh / 2f + off + 2f
        tmp.set(-rx, -ry, rx, ry)
        p.arcTo(tmp, 190f, 160f, true)
        val xr = rx * cos(10f * PI_F / 180f)
        val yr = -ry * sin(10f * PI_F / 180f)
        val xl = -xr
        when (kind) {
            0 -> p.quadTo(0f, 2f * (-hh * 0.27f) - yr, xl, yr)
            1 -> {
                p.cubicTo(fw * 0.35f, -hh * 0.12f, -fw * 0.05f, -hh * 0.34f, -fw * 0.6f, -hh * 0.22f)
                p.quadTo(-fw * 0.9f, -hh * 0.16f, xl, yr)
            }
            2 -> {
                p.quadTo(fw * 0.45f, -hh * 0.1f, 0f, -hh * 0.3f)
                p.quadTo(-fw * 0.45f, -hh * 0.1f, xl, yr)
            }
            else -> p.quadTo(0f, 2f * (-hh * 0.17f) - yr, xl, yr)
        }
        p.close()
    }

    private fun ellipsePoint(extra: Float, deg: Float, out: FloatArray) {
        val a = deg * PI_F / 180f
        out[0] = (lay.fw + 1f + extra) * cos(a)
        out[1] = (lay.hh / 2f + 1f + extra) * sin(a)
    }

    private fun buildHair(c: AvatarConfig) {
        hairBack.reset(); hairFront.reset(); hairExtra.reset(); hairShine.reset()
        hasHairBack = false
        val fw = lay.fw
        val hh = lay.hh
        val style = c.hairStyle
        if (style == 0) return
        val off = when (style) { 1, 6, 7 -> 3f; 2, 4, 5, 9 -> 6f; 3 -> 2f; else -> 2f }
        val kind = when (style) { 2, 9 -> 1; 4 -> 2; 5 -> 3; else -> 0 }
        buildCap(hairFront, off, kind)
        val shineOval = RectF(-fw + 10f, -hh / 2f + 6f, fw - 10f, hh * 0.3f)
        hairShine.arcTo(shineOval, 212f, 52f, true)

        val pt = FloatArray(2)
        when (style) {
            3 -> { // curly: cluster of curls along the crown
                var k = 0
                while (k < 7) {
                    ellipsePoint(1f, 198f + k * 24f, pt)
                    hairExtra.addCircle(pt[0], pt[1], 15f, Path.Direction.CW)
                    k++
                }
            }
            4 -> {
                hasHairBack = true
                tmp.set(-fw - 9f, -hh * 0.34f, fw + 9f, hh / 2f + 36f)
                hairBack.addRoundRect(tmp, floatArrayOf(fw * 0.9f, fw * 0.9f, fw * 0.9f, fw * 0.9f, 22f, 22f, 22f, 22f), Path.Direction.CW)
            }
            5 -> {
                hasHairBack = true
                tmp.set(-fw - 8f, -hh * 0.34f, fw + 8f, hh / 2f + 6f)
                hairBack.addRoundRect(tmp, floatArrayOf(fw * 0.9f, fw * 0.9f, fw * 0.9f, fw * 0.9f, 18f, 18f, 18f, 18f), Path.Direction.CW)
            }
            6 -> {
                hasHairBack = true
                hairBack.moveTo(fw - 2f, -hh * 0.25f)
                hairBack.cubicTo(fw + 30f, -hh * 0.2f, fw + 34f, hh * 0.25f, fw + 12f, hh * 0.5f)
                hairBack.cubicTo(fw + 18f, hh * 0.2f, fw + 8f, 0f, fw - 2f, -hh * 0.25f)
                hairBack.close()
            }
            7 -> {
                hairExtra.addCircle(-fw * 0.6f, -hh / 2f - 6f, 15f, Path.Direction.CW)
                hairExtra.addCircle(fw * 0.6f, -hh / 2f - 6f, 15f, Path.Direction.CW)
            }
            8 -> {
                ellipsePoint(0f, 195f, pt)
                hairExtra.moveTo(pt[0], pt[1])
                var k = 0
                while (k < 7) {
                    ellipsePoint(17f, 195f + k * 25f + 12.5f, pt)
                    hairExtra.lineTo(pt[0], pt[1])
                    ellipsePoint(0f, 195f + (k + 1) * 25f, pt)
                    hairExtra.lineTo(pt[0], pt[1])
                    k++
                }
                hairExtra.close()
            }
            9 -> {
                hasHairBack = true
                val rxo = fw + 9f
                val y0 = -hh * 0.3f
                val ryo = y0 - (-hh / 2f - 4f)
                var s = 0
                while (s <= 24) { // over the crown, right to left
                    val a = PI_F * s / 24f
                    val x = rxo * cos(a)
                    val y = y0 - ryo * sin(a)
                    if (s == 0) hairBack.moveTo(x, y) else hairBack.lineTo(x, y)
                    s++
                }
                val y1 = hh / 2f + 30f
                var y = y0
                while (y <= y1) { // down the left side
                    hairBack.lineTo(-(rxo + 5f * sin((y - y0) * 0.16f)), y)
                    y += 6f
                }
                var x = -rxo
                while (x <= rxo) { // wavy hem
                    hairBack.lineTo(x, y1 + 3f * sin(x * 0.25f))
                    x += 6f
                }
                y = y1
                while (y >= y0) { // up the right side
                    hairBack.lineTo(rxo + 5f * sin((y - y0) * 0.16f + 1f), y)
                    y -= 6f
                }
                hairBack.close()
            }
        }
    }

    private fun buildTorso(c: AvatarConfig) {
        val l = lay
        val hw = l.tw / 2f
        val top = l.torsoTop
        val bot = l.torsoBottom
        torsoPath.reset()
        if (c.gender == Gender.FEMALE) {
            torsoPath.moveTo(-hw * 0.78f, top)
            torsoPath.quadTo(-hw, top, -hw, top + 16f)
            torsoPath.quadTo(-hw * 0.86f, (top + bot) / 2f, -hw * 0.92f, bot - 6f)
            torsoPath.quadTo(-hw * 0.92f, bot, -hw * 0.7f, bot)
            torsoPath.lineTo(hw * 0.7f, bot)
            torsoPath.quadTo(hw * 0.92f, bot, hw * 0.92f, bot - 6f)
            torsoPath.quadTo(hw * 0.86f, (top + bot) / 2f, hw, top + 16f)
            torsoPath.quadTo(hw, top, hw * 0.78f, top)
            torsoPath.close()
        } else {
            tmp.set(-hw, top, hw, bot)
            torsoPath.addRoundRect(tmp, floatArrayOf(22f, 22f, 22f, 22f, 8f, 8f, 8f, 8f), Path.Direction.CW)
        }
        skirtPath.reset()
        val sb = bot + 14f
        skirtPath.moveTo(-hw * 0.9f, bot - 14f)
        skirtPath.lineTo(hw * 0.9f, bot - 14f)
        skirtPath.quadTo(hw + 14f, bot, hw + 18f, sb)
        skirtPath.quadTo(0f, sb + 8f, -hw - 18f, sb)
        skirtPath.quadTo(-hw - 14f, bot, -hw * 0.9f, bot - 14f)
        skirtPath.close()
    }

    // ---------------------------------------------------------------- figure

    private fun drawShadow(c: Canvas, p: Pose) {
        val lift = (-p.dy).coerceIn(0f, 30f)
        val k = 1f - lift / 70f
        fill.color = Tint.withAlpha(Color.BLACK, (46 * k).toInt())
        tmp.set(-34f * k, lay.ground - 4f, 34f * k, lay.ground + 5f)
        c.drawOval(tmp, fill)
    }

    private fun drawFigure(c: Canvas, p: Pose) {
        val l = lay
        c.save()
        c.translate(p.dx, p.dy + l.ground)
        c.rotate(p.rot)
        c.scale(p.scaleX, p.scaleY)
        c.translate(0f, -l.ground)
        drawLegs(c, p)
        fill.color = skinShade
        tmp.set(-9.5f, l.torsoTop - 8f, 9.5f, l.torsoTop + 14f)
        c.drawRoundRect(tmp, 6f, 6f, fill)
        drawTorso(c, p)
        if (!p.armsFront) drawArms(c, p)
        drawHead(c, p)
        if (p.armsFront) drawArms(c, p)
        c.restore()
    }

    private fun drawLegs(c: Canvas, p: Pose) {
        val l = lay
        val legColor = if (cfg?.outfit == 3) skin else pants
        for (i in 0..1) {
            val side = if (i == 0) -1f else 1f
            val hipX = side * l.tw * 0.21f
            val lift = if (i == 0) p.footL else p.footR
            val footY = l.ground - 6f - lift
            stroke.color = legColor
            stroke.strokeWidth = 17f
            c.drawLine(hipX, l.torsoBottom - 8f, hipX, footY, stroke)
            fill.color = Color.WHITE
            tmp.set(hipX - 13f, footY - 1f, hipX + 13f, footY + 8f)
            c.drawOval(tmp, fill)
            stroke.color = 0xFFCFCFD8.toInt()
            stroke.strokeWidth = 1.6f
            c.drawOval(tmp, stroke)
        }
    }

    private fun drawTorso(c: Canvas, p: Pose) {
        val l = lay
        val outfit = cfg?.outfit ?: 0
        val hw = l.tw / 2f
        val top = l.torsoTop
        val bot = l.torsoBottom
        val dark = Tint.shade(main, 0.8f)
        c.save()
        c.scale(1f + 0.012f * p.breath, 1f + 0.02f * p.breath, 0f, bot)

        fill.color = shirt
        c.drawPath(torsoPath, fill)
        when (outfit) {
            0 -> neckline(c, top, 11f, 10f, dark)
            1 -> {
                fill.color = Tint.shade(main, 0.82f)
                tmp.set(-hw * 0.62f, top - 8f, hw * 0.62f, top + 16f)
                c.drawOval(tmp, fill)
                fill.color = skinShade
                tmp.set(-9f, top - 6f, 9f, top + 8f)
                c.drawArc(tmp, 0f, 180f, true, fill)
                stroke.color = Tint.withAlpha(Color.WHITE, 220)
                stroke.strokeWidth = 2f
                c.drawLine(-5f, top + 10f, -6f, top + 26f, stroke)
                c.drawLine(5f, top + 10f, 6f, top + 26f, stroke)
                fill.color = Tint.shade(main, 0.86f)
                tmp.set(-hw * 0.55f, bot - 22f, hw * 0.55f, bot - 6f)
                c.drawRoundRect(tmp, 7f, 7f, fill)
            }
            2 -> {
                fill.color = Tint.shade(main, 0.84f)
                tmp.set(-13f, top - 6f, 13f, top + 7f)
                c.drawRoundRect(tmp, 6f, 6f, fill)
                tmp.set(-hw * 0.9f, bot - 8f, hw * 0.9f, bot)
                c.drawRoundRect(tmp, 4f, 4f, fill)
                fill.color = Tint.mix(main, Color.WHITE, 0.55f)
                tmp.set(-hw * 0.7f, top + 26f, hw * 0.7f, top + 33f)
                c.drawRoundRect(tmp, 3.5f, 3.5f, fill)
            }
            3 -> {
                fill.color = main
                c.drawPath(skirtPath, fill)
                fill.color = dark
                tmp.set(-hw * 0.9f, bot - 16f, hw * 0.9f, bot - 9f)
                c.drawRect(tmp, fill)
                neckline(c, top, 11f, 10f, dark)
            }
            4 -> {
                path.reset()
                path.moveTo(-12f, top - 2f); path.lineTo(0f, top + 30f); path.lineTo(12f, top - 2f); path.close()
                fill.color = 0xFFF4F4F7.toInt()
                c.drawPath(path, fill)
                stroke.color = dark
                stroke.strokeWidth = 2f
                c.drawLine(-12f, top - 2f, 0f, top + 30f, stroke)
                c.drawLine(12f, top - 2f, 0f, top + 30f, stroke)
                c.drawLine(0f, top + 30f, 0f, bot, stroke)
                c.drawLine(-hw * 0.62f, bot - 18f, -hw * 0.3f, bot - 18f, stroke)
                c.drawLine(hw * 0.62f, bot - 18f, hw * 0.3f, bot - 18f, stroke)
            }
            5 -> {
                fill.color = skin
                tmp.set(-hw - 2f, top - 2f, -hw * 0.62f, top + 22f)
                c.drawOval(tmp, fill)
                tmp.set(hw * 0.62f, top - 2f, hw + 2f, top + 22f)
                c.drawOval(tmp, fill)
                tmp.set(-14f, top - 8f, 14f, top + 14f)
                c.drawArc(tmp, 0f, 180f, true, fill)
            }
            6 -> {
                fill.color = skinShade
                path.reset()
                path.moveTo(-6f, top - 4f); path.lineTo(6f, top - 4f); path.lineTo(0f, top + 12f); path.close()
                c.drawPath(path, fill)
                fill.color = 0xFFF4F4F7.toInt()
                stroke.color = dark
                stroke.strokeWidth = 1.4f
                path.reset()
                path.moveTo(-14f, top - 2f); path.lineTo(0f, top + 14f); path.lineTo(-2f, top - 5f); path.close()
                c.drawPath(path, fill); c.drawPath(path, stroke)
                path.reset()
                path.moveTo(14f, top - 2f); path.lineTo(0f, top + 14f); path.lineTo(2f, top - 5f); path.close()
                c.drawPath(path, fill); c.drawPath(path, stroke)
                stroke.strokeWidth = 1.6f
                c.drawLine(0f, top + 14f, 0f, bot, stroke)
                fill.color = Tint.withAlpha(Color.WHITE, 230)
                for (k in 0..2) c.drawCircle(0f, top + 26f + k * 12f, 1.7f, fill)
            }
            7 -> {
                fill.color = main
                tmp.set(-hw * 0.58f, top + 16f, hw * 0.58f, top + 40f)
                c.drawRoundRect(tmp, 6f, 6f, fill)
                tmp.set(-hw * 0.58f, top + 30f, hw * 0.58f, bot)
                c.drawRect(tmp, fill)
                stroke.color = main
                stroke.strokeWidth = 6f
                c.drawLine(-hw * 0.5f, top + 18f, -hw * 0.55f, top, stroke)
                c.drawLine(hw * 0.5f, top + 18f, hw * 0.55f, top, stroke)
                fill.color = 0xFFF2C14E.toInt()
                c.drawCircle(-hw * 0.5f, top + 18f, 2.4f, fill)
                c.drawCircle(hw * 0.5f, top + 18f, 2.4f, fill)
                fill.color = Tint.shade(main, 0.85f)
                tmp.set(-8f, top + 24f, 8f, top + 36f)
                c.drawRoundRect(tmp, 3f, 3f, fill)
                neckline(c, top, 10f, 8f, Tint.shade(shirt, 0.85f))
            }
        }
        if (p.device) drawDevice(c)
        c.restore()
    }

    private fun neckline(c: Canvas, top: Float, w: Float, h: Float, rim: Int) {
        fill.color = skinShade
        tmp.set(-w, top - 6f, w, top - 6f + h * 2f)
        c.drawArc(tmp, 0f, 180f, true, fill)
        stroke.color = rim
        stroke.strokeWidth = 2.4f
        c.drawArc(tmp, 0f, 180f, false, stroke)
    }

    private fun drawDevice(c: Canvas) {
        val y = lay.torsoTop + 36f
        fill.color = 0xFF2B2B38.toInt()
        tmp.set(-27f, y - 9f, 27f, y + 9f)
        c.drawRoundRect(tmp, 5f, 5f, fill)
        fill.color = 0xFF54546A.toInt()
        for (r in 0..1) for (k in 0..5) c.drawCircle(-20f + k * 8f, y - 3f + r * 6f, 1.6f, fill)
    }

    private fun drawArms(c: Canvas, p: Pose) {
        drawArm(c, -1f, p.armLo, p.foreLo)
        drawArm(c, 1f, p.armRo, p.foreRo)
    }

    private fun drawArm(c: Canvas, side: Float, up: Float, fore: Float) {
        val l = lay
        val outfit = cfg?.outfit ?: 0
        val upperColor = if (outfit == 5) skin else shirt
        val foreColor = when (outfit) { 1, 2, 4, 6 -> shirt; else -> skin }
        val sx = side * (l.tw / 2f - 5f)
        val sy = l.torsoTop + 16f
        val a1 = side * up * PI_F / 180f
        val a2 = side * (up + fore) * PI_F / 180f
        val ex = sx + UPPER_ARM * sin(a1)
        val ey = sy + UPPER_ARM * cos(a1)
        val hx = ex + FORE_ARM * sin(a2)
        val hy = ey + FORE_ARM * cos(a2)
        stroke.strokeWidth = 15f
        stroke.color = upperColor
        c.drawLine(sx, sy, ex, ey, stroke)
        stroke.strokeWidth = 13f
        stroke.color = foreColor
        c.drawLine(ex, ey, hx, hy, stroke)
        fill.color = upperColor
        c.drawCircle(sx, sy, 7.5f, fill)
        fill.color = skin
        c.drawCircle(hx, hy, 7.5f, fill)
    }

    // ---------------------------------------------------------------- head

    private fun drawHead(c: Canvas, p: Pose) {
        val l = lay
        val conf = cfg ?: return
        val hat = conf.accessory == 2 || conf.accessory == 5
        c.save()
        c.translate(0f, l.hy + p.headDy - 0.8f * p.breath)
        c.rotate(p.headRot, 0f, l.hh / 2f)

        if (hasHairBack) {
            fill.color = hair
            c.drawPath(hairBack, fill)
            if (conf.hairStyle == 6) {
                fill.color = 0xFFE0457B.toInt()
                c.drawCircle(l.fw - 3f, -l.hh * 0.24f, 4.6f, fill)
            }
        }
        // ears
        fill.color = skin
        c.drawCircle(-(l.fw - 1f), l.eyeY + 3f, 9f, fill)
        c.drawCircle(l.fw - 1f, l.eyeY + 3f, 9f, fill)
        // face
        fill.color = skin
        c.drawPath(facePath, fill)
        // cheeks and nose
        fill.color = Tint.withAlpha(0xFFFF6B8A.toInt(), 40 + (110 * p.blush).toInt())
        tmp.set(-l.eyeX * 1.05f - 9.5f, l.eyeY + l.hh * 0.15f - 6f, -l.eyeX * 1.05f + 9.5f, l.eyeY + l.hh * 0.15f + 6f)
        c.drawOval(tmp, fill)
        tmp.offset(l.eyeX * 2.1f, 0f)
        c.drawOval(tmp, fill)
        stroke.color = Tint.shade(skin, 0.74f)
        stroke.strokeWidth = 1.8f
        path.reset()
        path.moveTo(-2.4f, l.eyeY + l.hh * 0.12f)
        path.quadTo(0f, l.eyeY + l.hh * 0.16f, 2.4f, l.eyeY + l.hh * 0.12f)
        c.drawPath(path, stroke)

        drawEyes(c, conf, p)
        drawBrows(c, conf, p)
        drawMouth(c, conf, p)
        drawGlasses(c, conf)

        if (hat) {
            if (conf.hairStyle != 0) { // keep the hair colour visible beside the hat
                fill.color = hair
                for (i in 0..1) {
                    val s = if (i == 0) -1f else 1f
                    tmp.set(s * (l.fw - 2f) - 7f, -l.hh * 0.12f, s * (l.fw - 2f) + 7f, l.hh * 0.16f)
                    c.drawOval(tmp, fill)
                }
            }
        } else if (conf.hairStyle != 0) {
            fill.color = hair
            if (!hairExtra.isEmpty) c.drawPath(hairExtra, fill)
            c.drawPath(hairFront, fill)
            stroke.color = Tint.withAlpha(hairLight, 120)
            stroke.strokeWidth = 4f
            c.drawPath(hairShine, stroke)
        }
        drawAccessory(c, conf)
        c.restore()
    }

    private fun drawEyes(c: Canvas, conf: AvatarConfig, p: Pose) {
        drawEye(c, conf, p, -lay.eyeX, lay.eyeY, -1f)
        drawEye(c, conf, p, lay.eyeX, lay.eyeY, 1f)
    }

    private fun drawEye(c: Canvas, conf: AvatarConfig, p: Pose, x: Float, y: Float, side: Float) {
        val open = (1f - p.blink).coerceIn(0f, 1f)
        when {
            p.eyeMode == EYES_HAPPY -> {
                stroke.color = INK; stroke.strokeWidth = 3.2f
                path.reset(); path.moveTo(x - 8f, y + 3f); path.quadTo(x, y - 8f, x + 8f, y + 3f)
                c.drawPath(path, stroke)
            }
            p.eyeMode == EYES_CLOSED || open < 0.12f -> {
                stroke.color = INK; stroke.strokeWidth = 3f
                path.reset(); path.moveTo(x - 8f, y - 1f); path.quadTo(x, y + 6f, x + 8f, y - 1f)
                c.drawPath(path, stroke)
                if (conf.eyeStyle == 3) lashes(c, x, y + 1f, side)
            }
            p.eyeMode == EYES_HEARTS -> {
                val s = 7.5f * (1f + 0.12f * sin(p.clock * 9f))
                c.save(); c.translate(x, y); c.scale(s, s)
                fill.color = 0xFFFF4D7D.toInt()
                c.drawPath(Shapes.heart, fill)
                c.restore()
            }
            else -> normalEye(c, conf, p, x, y, side, open)
        }
    }

    private fun normalEye(c: Canvas, conf: AvatarConfig, p: Pose, x: Float, y: Float, side: Float, open: Float) {
        val lx = p.lookX * 2.6f
        val ly = p.lookY * 2.2f * open
        when (conf.eyeStyle) {
            0 -> {
                fill.color = Tint.shade(eyeCol, 0.45f)
                tmp.set(x - 6.2f + lx, y - 7.4f * open + ly, x + 6.2f + lx, y + 7.4f * open + ly)
                c.drawOval(tmp, fill)
                fill.color = Color.WHITE
                c.drawCircle(x - 2f + lx, y - 3f * open + ly, 2.1f, fill)
            }
            else -> {
                val big = conf.eyeStyle == 2 || conf.eyeStyle == 5
                val rx = if (big) 11.5f else 10.5f
                val ry = (if (big) 12.5f else 11.5f) * (if (conf.eyeStyle == 4) 0.6f else 1f) * open
                fill.color = Color.WHITE
                tmp.set(x - rx, y - ry, x + rx, y + ry)
                c.drawOval(tmp, fill)
                stroke.color = 0xFF3A2A30.toInt(); stroke.strokeWidth = 1.5f
                c.drawOval(tmp, stroke)
                val ir = if (big) 9.2f else 7f
                val iry = min(ir * open, ry - 0.5f)
                fill.color = eyeCol
                tmp.set(x - ir + lx, y - iry + ly, x + ir + lx, y + iry + ly)
                c.drawOval(tmp, fill)
                fill.color = Tint.shade(eyeCol, 0.3f)
                tmp.set(x - ir * 0.48f + lx, y - iry * 0.48f + ly, x + ir * 0.48f + lx, y + iry * 0.48f + ly)
                c.drawOval(tmp, fill)
                fill.color = Color.WHITE
                if (conf.eyeStyle == 5) {
                    c.save(); c.translate(x - 3f + lx, y - 3.5f * open + ly); c.scale(4.2f, 4.2f)
                    c.drawPath(Shapes.star, fill)
                    c.restore()
                } else {
                    c.drawCircle(x - 2.6f + lx, y - 3.6f * open + ly, if (big) 3f else 2.3f, fill)
                    if (big) c.drawCircle(x + 3f + lx, y + 3.2f * open + ly, 1.5f, fill)
                }
                if (conf.eyeStyle == 3) {
                    stroke.color = INK; stroke.strokeWidth = 2.6f
                    path.reset(); path.moveTo(x - rx, y - 1f * open); path.quadTo(x, y - ry * 1.25f, x + rx, y - 1f * open)
                    c.drawPath(path, stroke)
                    lashes(c, x, y - 3f * open, side)
                }
                if (conf.eyeStyle == 4) {
                    stroke.color = INK; stroke.strokeWidth = 3f
                    c.drawLine(x - rx - 1f, y - ry, x + rx + 1f, y - ry, stroke)
                }
            }
        }
    }

    private fun lashes(c: Canvas, x: Float, y: Float, side: Float) {
        stroke.color = INK
        stroke.strokeWidth = 2f
        c.drawLine(x + side * 9f, y - 5f, x + side * 15f, y - 9f, stroke)
        c.drawLine(x + side * 10f, y - 1f, x + side * 16f, y - 2.5f, stroke)
        c.drawLine(x + side * 8f, y - 8f, x + side * 12f, y - 13f, stroke)
    }

    private fun drawBrows(c: Canvas, conf: AvatarConfig, p: Pose) {
        stroke.color = hairDark
        for (i in 0..1) {
            val side = if (i == 0) -1f else 1f
            val dy = if (i == 0) p.browLy else p.browRy
            val tilt = if (i == 0) p.browLt else p.browRt
            c.save()
            c.translate(side * lay.eyeX, lay.eyeY - 17f + dy)
            c.rotate(-side * tilt)
            when (conf.eyebrows) {
                0 -> { stroke.strokeWidth = 3.2f; c.drawLine(-8f, 0f, 8f, 0f, stroke) }
                1 -> {
                    stroke.strokeWidth = 3f
                    path.reset(); path.moveTo(-8f, 2f); path.quadTo(0f, -5f, 8f, 2f)
                    c.drawPath(path, stroke)
                }
                2 -> { stroke.strokeWidth = 5.4f; c.drawLine(-8f, 0f, 8f, -0.5f, stroke) }
                3 -> {
                    stroke.strokeWidth = 2f
                    path.reset(); path.moveTo(-8.5f, 1f); path.quadTo(0f, -2.5f, 8.5f, 1f)
                    c.drawPath(path, stroke)
                }
                else -> { stroke.strokeWidth = 3.4f; c.drawLine(-side * 8f, -2.5f, side * 8f, 2.5f, stroke) }
            }
            c.restore()
        }
    }

    private fun openMouth(c: Canvas, y: Float, w: Float, h: Float) {
        path.reset()
        path.moveTo(-w, y)
        path.quadTo(0f, y + 2f, w, y)
        path.quadTo(w * 0.9f, y + h, 0f, y + h)
        path.quadTo(-w * 0.9f, y + h, -w, y)
        path.close()
        fill.color = 0xFF5A1F2E.toInt()
        c.drawPath(path, fill)
        c.save()
        c.clipPath(path)
        fill.color = 0xFFFF8FA3.toInt()
        tmp.set(-w * 0.55f, y + h * 0.55f, w * 0.55f, y + h * 1.1f)
        c.drawOval(tmp, fill)
        c.restore()
    }

    private fun drawMouth(c: Canvas, conf: AvatarConfig, p: Pose) {
        val y = lay.mouthY
        val kind = if (p.mouth == MOUTH_DEFAULT) 100 + conf.expression else p.mouth
        stroke.color = INK
        stroke.strokeWidth = 3f
        path.reset()
        when (kind) {
            100, MOUTH_SOFT -> { path.moveTo(-9f, y); path.quadTo(0f, y + 9f, 9f, y) }
            101, MOUTH_SMILE_BIG -> { openMouth(c, y, 11f, 13f); return }
            102 -> { path.moveTo(-9f, y + 2f); path.quadTo(2f, y + 9f, 10f, y - 3f) }
            103 -> { path.moveTo(-9f, y); path.quadTo(-4.5f, y + 8f, 0f, y); path.quadTo(4.5f, y + 8f, 9f, y) }
            104, MOUTH_FLAT -> { path.moveTo(-7f, y + 3f); path.quadTo(0f, y + 4.6f, 7f, y + 3f) }
            MOUTH_LAUGH -> { openMouth(c, y - 1f, 13f, 17f); return }
            MOUTH_FROWN -> { path.moveTo(-8f, y + 7f); path.quadTo(0f, y - 1f, 8f, y + 7f) }
            MOUTH_O -> {
                fill.color = 0xFF5A1F2E.toInt()
                tmp.set(-3.6f, y - 1f, 3.6f, y + 6.5f)
                c.drawOval(tmp, fill)
                return
            }
            MOUTH_WAVY -> {
                path.moveTo(-10f, y + 3f)
                path.cubicTo(-6f, y - 3f, -2f, y + 8f, 2f, y + 2f)
                path.cubicTo(5f, y - 2f, 8f, y + 5f, 10f, y)
            }
            else -> { path.moveTo(-9f, y); path.quadTo(0f, y + 9f, 9f, y) }
        }
        c.drawPath(path, stroke)
    }

    private fun drawGlasses(c: Canvas, conf: AvatarConfig) {
        if (conf.glasses == 0) return
        val l = lay
        val frame = if (conf.glasses == 4) 0xFFE0457B.toInt() else 0xFF2B2430.toInt()
        stroke.color = frame
        stroke.strokeWidth = 2.6f
        for (i in 0..1) {
            val s = if (i == 0) -1f else 1f
            val x = s * l.eyeX
            val y = l.eyeY
            when (conf.glasses) {
                1 -> {
                    fill.color = Tint.withAlpha(Color.WHITE, 46)
                    c.drawCircle(x, y, 15f, fill)
                    c.drawCircle(x, y, 15f, stroke)
                }
                2 -> {
                    tmp.set(x - 15f, y - 12f, x + 15f, y + 12f)
                    fill.color = Tint.withAlpha(Color.WHITE, 46)
                    c.drawRoundRect(tmp, 6f, 6f, fill)
                    c.drawRoundRect(tmp, 6f, 6f, stroke)
                }
                3 -> {
                    tmp.set(x - 15f, y - 11f, x + 15f, y + 11f)
                    fill.color = 0xE61B1B24.toInt()
                    c.drawRoundRect(tmp, 9f, 9f, fill)
                    c.drawRoundRect(tmp, 9f, 9f, stroke)
                    stroke.strokeWidth = 2f
                    stroke.color = Tint.withAlpha(Color.WHITE, 150)
                    c.drawLine(x - 8f, y - 5f, x - 2f, y - 8f, stroke)
                    stroke.strokeWidth = 2.6f
                    stroke.color = frame
                }
                else -> {
                    c.save(); c.translate(x, y + 1f); c.scale(15f, 15f)
                    fill.color = 0x66FF7AA8
                    c.drawPath(Shapes.heart, fill)
                    c.restore()
                    stroke.strokeWidth = 2.2f
                    c.save(); c.translate(x, y + 1f); c.scale(15f, 15f)
                    stroke.strokeWidth = 2.2f / 15f
                    c.drawPath(Shapes.heart, stroke)
                    c.restore()
                    stroke.strokeWidth = 2.6f
                }
            }
        }
        c.drawLine(-l.eyeX + 15f, l.eyeY, l.eyeX - 15f, l.eyeY, stroke)
        c.drawLine(-l.eyeX - 15f, l.eyeY, -(l.fw - 3f), l.eyeY - 1f, stroke)
        c.drawLine(l.eyeX + 15f, l.eyeY, l.fw - 3f, l.eyeY - 1f, stroke)
    }

    private fun drawAccessory(c: Canvas, conf: AvatarConfig) {
        val l = lay
        val fw = l.fw
        val hh = l.hh
        val color = main
        when (conf.accessory) {
            1 -> {
                stroke.color = 0xFFE8B84A.toInt()
                stroke.strokeWidth = 2.6f
                c.drawCircle(-(fw + 1f), l.eyeY + 17f, 6f, stroke)
                c.drawCircle(fw + 1f, l.eyeY + 17f, 6f, stroke)
            }
            2, 5 -> {
                val yBase = -hh * 0.26f
                val rx = fw + 5f
                val ry = yBase - (-hh / 2f - 13f)
                domePath.reset()
                tmp.set(-rx, yBase - ry, rx, yBase + ry)
                domePath.arcTo(tmp, 180f, 180f, true)
                domePath.close()
                fill.color = color
                c.drawPath(domePath, fill)
                if (conf.accessory == 2) {
                    fill.color = Tint.shade(color, 0.82f)
                    tmp.set(-rx - 1f, yBase - 4f, rx + 1f, yBase + 12f)
                    c.drawRoundRect(tmp, 8f, 8f, fill)
                    fill.color = Tint.mix(color, Color.WHITE, 0.4f)
                    c.drawCircle(0f, yBase - ry - 1f, 10f, fill)
                } else {
                    fill.color = Tint.shade(color, 0.72f)
                    tmp.set(-fw * 0.82f, yBase + 3f, fw * 0.82f, yBase + 21f)
                    c.drawOval(tmp, fill)
                    fill.color = Tint.shade(color, 0.85f)
                    c.drawCircle(0f, yBase - ry + 1f, 4f, fill)
                }
            }
            3 -> {
                stroke.color = color
                stroke.strokeWidth = 9f
                tmp.set(-fw - 1f, -hh / 2f - 1f, fw + 1f, hh / 2f + 1f)
                path.reset()
                path.arcTo(tmp, 196f, 148f, true)
                c.drawPath(path, stroke)
            }
            4 -> {
                c.save()
                c.translate(fw * 0.55f, -hh / 2f + 8f)
                c.rotate(-12f)
                fill.color = color
                path.reset()
                path.moveTo(0f, 0f); path.lineTo(-19f, -11f); path.lineTo(-19f, 11f); path.close()
                path.moveTo(0f, 0f); path.lineTo(19f, -11f); path.lineTo(19f, 11f); path.close()
                c.drawPath(path, fill)
                fill.color = Tint.shade(color, 0.78f)
                c.drawCircle(0f, 0f, 5f, fill)
                c.restore()
            }
        }
    }

    private companion object {
        const val UPPER_ARM = 26f
        const val FORE_ARM = 26f
        const val INK = 0xFF35222A.toInt()
    }
}
