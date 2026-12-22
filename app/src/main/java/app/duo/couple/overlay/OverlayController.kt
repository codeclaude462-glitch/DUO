package app.duo.couple.overlay

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.DisplayMetrics
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.duo.couple.R
import app.duo.couple.avatar.AvatarCrop
import app.duo.couple.avatar.AvatarState
import app.duo.couple.avatar.AvatarView
import app.duo.couple.data.AppSettings
import app.duo.couple.data.AvatarConfig
import app.duo.couple.data.ChatMessage
import app.duo.couple.data.Mood
import java.util.Date
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** What the overlay needs from the service that owns it. */
interface OverlayActions {
    fun onQuickReply(text: String)
    fun onMarkRead()
    fun onOpenApp()
    fun onOverlayFailed()
}

/**
 * The floating character. It manages three real system windows (TYPE_APPLICATION_OVERLAY):
 *  1. the character (or, minimised, a round head chip with an unread badge)  -- draggable
 *  2. the message bubbles, placed beside the character                         -- no overlap, max 3 cards
 *  3. a short-lived "drop here to close" target that only exists while dragging
 *
 * It only ever shows messages that came through DUO. It reads nothing from other apps and never taps,
 * clicks or types in them. Windows are small and sized to their content, so every touch outside them
 * goes straight to the app underneath.
 */
class OverlayController(
    private val context: Context,
    private val settings: AppSettings,
    private val actions: OverlayActions,
) {
    private enum class Mode { HIDDEN, FULL, CHIP }

    private class Card(val msg: ChatMessage, val view: View) {
        var expiry: Runnable? = null
    }

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    private val handler = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private var mode = Mode.HIDDEN
    private var partnerName = ""
    private var avatar = AvatarConfig()
    private var unread = 0
    private var suppressed = false
    private var sticky = false
    private var replying = false
    private var partnerTyping = false
    private var sequenceTyping = false
    private var onRight = true
    private var posX = 0
    private var posY = 0
    private var hoverDismiss = false
    private var leaving = false

    private val queue = ArrayDeque<ChatMessage>()
    private val recent = ArrayList<ChatMessage>()
    private val cards = ArrayList<Card>()
    private var typingCard: View? = null

    private var avatarRoot: FrameLayout? = null
    private var avatarView: AvatarView? = null
    private var badge: TextView? = null
    private var avatarParams: WindowManager.LayoutParams? = null

    private var bubbleRoot: BubbleLayout? = null
    private var headerRow: LinearLayout? = null
    private var cardsBox: LinearLayout? = null
    private var actionRow: LinearLayout? = null
    private var replyRow: LinearLayout? = null
    private var replyInput: EditText? = null
    private var headerName: TextView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null

    private var dismissRoot: FrameLayout? = null
    private var dismissParams: WindowManager.LayoutParams? = null

    private var moveAnim: ValueAnimator? = null

    // ------------------------------------------------------------------ public API

    fun setPartnerName(name: String) {
        partnerName = name
        headerName?.text = name
    }

    fun setPartnerAvatar(config: AvatarConfig) {
        avatar = config
        avatarView?.setAvatar(config)
    }

    /** True while DUO itself is on screen (or the overlay is switched off): hide everything. */
    fun setSuppressed(value: Boolean) {
        suppressed = value
        if (value) hideAll(clearUnread = true)
    }

    /** A new arrival while the character is walking away: stay, and snap back to the edge. */
    private fun cancelLeaving() {
        if (!leaving) return
        leaving = false
        moveAnim?.cancel()
        val w = avatarParams?.width ?: return
        posX = sideX(w)
        applyAvatarPosition()
        avatarView?.setBase(AvatarState.IDLE)
    }

    fun showMessage(msg: ChatMessage, force: Boolean = false) {
        if (suppressed && !force) return
        cancelLeaving()
        unread++
        recent.add(msg)
        while (recent.size > 3) recent.removeAt(0)
        cancelIdle()
        when (mode) {
            Mode.HIDDEN -> if (!openFull(walk = true)) return
            Mode.CHIP -> expandFromChip(makeSticky = false)
            Mode.FULL -> Unit
        }
        updateBadge()
        arrive(msg)
    }

    fun setPartnerTyping(typing: Boolean) {
        if (partnerTyping == typing) return
        partnerTyping = typing
        if (suppressed || !settings.current.overlayTyping) return
        if (typing) {
            cancelLeaving()
            cancelIdle()
            when (mode) {
                Mode.HIDDEN -> if (!openFull(walk = true)) return
                Mode.CHIP -> return
                Mode.FULL -> Unit
            }
            avatarView?.setBase(AvatarState.TYPING)
            showTypingCard()
        } else if (!sequenceTyping) {
            hideTypingCard()
            avatarView?.setBase(AvatarState.IDLE)
            if (cards.isEmpty() && !sticky && !replying) scheduleIdle(1200)
        }
    }

    /** Re-applies size and timing settings (called when the user changes them). */
    fun onSettingsChanged() {
        if (mode == Mode.FULL) configureAvatarForMode()
    }

    fun onScreenChanged() {
        if (mode == Mode.HIDDEN) return
        clampPosition()
        applyAvatarPosition()
        positionBubble()
    }

    fun hideAll(clearUnread: Boolean) {
        handler.removeCallbacksAndMessages(null)
        moveAnim?.cancel()
        moveAnim = null
        if (replying) imm.hideSoftInputFromWindow(replyInput?.windowToken, 0)
        removeWindow(dismissRoot); dismissRoot = null; dismissParams = null
        removeWindow(bubbleRoot)
        bubbleRoot = null; headerRow = null; cardsBox = null; actionRow = null; replyRow = null
        replyInput = null; headerName = null; bubbleParams = null
        removeWindow(avatarRoot)
        avatarRoot = null; avatarView = null; badge = null; avatarParams = null
        cards.clear(); queue.clear(); typingCard = null
        sequenceTyping = false; replying = false; sticky = false; hoverDismiss = false; leaving = false
        mode = Mode.HIDDEN
        if (clearUnread) { unread = 0; recent.clear() }
    }

    fun destroy() = hideAll(clearUnread = true)

    // ------------------------------------------------------------------ message sequence

    private val finishArrival = Runnable {
        sequenceTyping = false
        if (!partnerTyping) {
            hideTypingCard()
            avatarView?.setBase(AvatarState.IDLE)
        }
        var last: ChatMessage? = null
        while (queue.isNotEmpty()) {
            val m = queue.removeFirst()
            addCard(m)
            last = m
        }
        if (last != null) reactTo(last)
    }

    /** The character types for a moment, then the bubble pops up. Messages that arrive meanwhile join it. */
    private fun arrive(msg: ChatMessage) {
        queue.add(msg)
        if (sequenceTyping) return
        if (partnerTyping || typingCard != null) { // we already watched them type: show it right away
            handler.removeCallbacks(finishArrival)
            handler.post(finishArrival)
            return
        }
        sequenceTyping = true
        avatarView?.setBase(AvatarState.TYPING)
        showTypingCard()
        handler.postDelayed(finishArrival, if (walkInRunning()) 1300L else 900L)
    }

    private fun walkInRunning(): Boolean = moveAnim?.isRunning == true

    private fun reactTo(m: ChatMessage) {
        avatarView?.play(
            when (m.mood) {
                Mood.LOVE -> AvatarState.LOVE
                Mood.SAD -> AvatarState.SAD
                Mood.EXCITED -> AvatarState.EXCITED
                Mood.NONE -> AvatarState.RECEIVED
            },
        )
    }

    private fun addCard(msg: ChatMessage) {
        if (!buildBubbleWindow()) return
        val box = cardsBox ?: return
        setChrome(true)
        val view = makeCard(msg)
        val card = Card(msg, view)
        val index = if (typingCard != null) max(0, box.childCount - 1) else box.childCount
        box.addView(view, index, cardLayoutParams())
        cards.add(card)
        popIn(view)
        while (cards.size > 3) removeCard(cards[0], animate = false)
        if (!sticky && !replying) scheduleExpiry(card)
        handler.post { positionBubble() }
    }

    private fun scheduleExpiry(card: Card) {
        card.expiry?.let { handler.removeCallbacks(it) }
        val r = Runnable { removeCard(card, animate = true) }
        card.expiry = r
        handler.postDelayed(r, settings.current.overlaySeconds.coerceIn(2, 60) * 1000L)
    }

    private fun removeCard(card: Card, animate: Boolean) {
        if (!cards.remove(card)) return
        card.expiry?.let { handler.removeCallbacks(it) }
        val box = cardsBox
        if (animate) {
            card.view.animate().alpha(0f).translationY(-dp(6).toFloat()).setDuration(220)
                .withEndAction {
                    cardsBox?.removeView(card.view)
                    afterCardRemoved()
                }.start()
        } else {
            box?.removeView(card.view)
            afterCardRemoved()
        }
    }

    private fun afterCardRemoved() {
        if (cards.isNotEmpty() || typingCard != null || sequenceTyping || replying || sticky) {
            handler.post { positionBubble() }
            return
        }
        removeBubbleWindow()
        scheduleIdle(3500)
    }

    /** With nothing left to show: minimise if there are unread messages, otherwise walk away. */
    private val idleRunnable = Runnable {
        if (mode != Mode.FULL || replying || sticky || cards.isNotEmpty() || sequenceTyping || partnerTyping) return@Runnable
        if (unread > 0) minimize() else leave()
    }

    private fun scheduleIdle(delayMs: Long) {
        handler.removeCallbacks(idleRunnable)
        handler.postDelayed(idleRunnable, delayMs)
    }

    private fun cancelIdle() = handler.removeCallbacks(idleRunnable)

    // ------------------------------------------------------------------ user interactions

    private fun onAvatarTap() {
        when (mode) {
            Mode.CHIP -> expandFromChip(makeSticky = true)
            Mode.FULL -> if (bubbleRoot != null && cards.isNotEmpty()) minimize() else showRecentSticky()
            Mode.HIDDEN -> Unit
        }
    }

    private fun showRecentSticky() {
        if (recent.isEmpty()) {
            actions.onOpenApp()
            return
        }
        cancelIdle()
        sticky = true
        avatarView?.play(AvatarState.RECEIVED)
        recent.forEach { addCard(it) }
        markRead()
    }

    private fun expandFromChip(makeSticky: Boolean) {
        mode = Mode.FULL
        configureAvatarForMode()
        avatarView?.play(AvatarState.RECEIVED)
        if (makeSticky) showRecentSticky()
    }

    private fun markRead() {
        unread = 0
        updateBadge()
        actions.onMarkRead()
    }

    /** The user is touching the bubble, so stop auto-hiding it. */
    private fun onBubbleInteract() {
        if (!sticky) {
            sticky = true
            cards.forEach { c -> c.expiry?.let { handler.removeCallbacks(it) } }
            cancelIdle()
        }
        if (unread > 0) markRead()
    }

    private fun minimize() {
        if (mode != Mode.FULL) return
        handler.removeCallbacksAndMessages(null)
        endReplyUi(restorePosition = false)
        cards.clear(); queue.clear(); typingCard = null
        sequenceTyping = false; sticky = false
        removeBubbleWindow()
        val fullH = avatarParams?.height ?: 0
        mode = Mode.CHIP
        val chip = dp(chipDp)
        posY += (fullH - chip) / 2
        configureAvatarForMode()
        updateBadge()
    }

    private fun leave() {
        val w = avatarParams?.width ?: dp(80)
        val target = if (onRight) screenRect().width() else -w
        leaving = true
        animateX(posX, target, 420) { hideAll(clearUnread = true) }
        avatarView?.setBase(AvatarState.WALKING)
    }

    // ------------------------------------------------------------------ reply

    private fun startReply() {
        val root = bubbleRoot ?: return
        val params = bubbleParams ?: return
        val input = replyInput ?: return
        onBubbleInteract()
        replying = true
        actionRow?.visibility = View.GONE
        replyRow?.visibility = View.VISIBLE
        params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        positionBubble()
        safeUpdate(root, params)
        handler.postDelayed({
            input.requestFocus()
            imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }, 120)
    }

    private fun sendReply() {
        val input = replyInput ?: return
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        actions.onQuickReply(text)
        input.setText("")
        endReplyUi(restorePosition = true)
        flashSent()
    }

    private fun quickEmoji(emoji: String) {
        onBubbleInteract()
        actions.onQuickReply(emoji)
        flashSent()
    }

    private fun flashSent() {
        val box = cardsBox ?: return
        val tag = TextView(context).apply {
            text = "✓ " + context.getString(R.string.overlay_sent)
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(0xE62FA58A.toInt(), dp(14).toFloat())
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        box.addView(tag, cardLayoutParams())
        popIn(tag)
        handler.postDelayed({ box.removeView(tag); positionBubble() }, 1500)
        avatarView?.play(AvatarState.EXCITED)
        handler.post { positionBubble() }
    }

    private fun endReplyUi(restorePosition: Boolean) {
        if (!replying) return
        replying = false
        imm.hideSoftInputFromWindow(replyInput?.windowToken, 0)
        replyRow?.visibility = View.GONE
        actionRow?.visibility = View.VISIBLE
        val params = bubbleParams
        val root = bubbleRoot
        if (params != null && root != null) {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            safeUpdate(root, params)
            if (restorePosition) positionBubble()
        }
    }

    // ------------------------------------------------------------------ windows: character

    private fun fullSize(): Pair<Int, Int> = when (settings.current.overlaySize) {
        0 -> Pair(dp(72), dp(101))
        2 -> Pair(dp(124), dp(174))
        else -> Pair(dp(96), dp(134))
    }

    private fun openFull(walk: Boolean): Boolean {
        if (!buildAvatarWindow()) return false
        mode = Mode.FULL
        configureAvatarForMode()
        if (walk) {
            val w = avatarParams?.width ?: dp(96)
            val from = if (onRight) screenRect().width() else -w
            val to = sideX(w)
            posX = from
            applyAvatarPosition()
            avatarView?.setBase(AvatarState.WALKING)
            animateX(from, to, 520) { avatarView?.setBase(if (typingCard != null) AvatarState.TYPING else AvatarState.IDLE) }
        }
        return true
    }

    private fun buildAvatarWindow(): Boolean {
        if (avatarRoot != null) return true
        val (w, h) = fullSize()
        onRight = settings.overlayX != 0
        val screen = screenRect()
        posY = if (settings.overlayY >= 0) settings.overlayY else (screen.height() * 0.3f).toInt()
        posX = sideX(w)

        val root = FrameLayout(context)
        val view = AvatarView(context).apply { setAvatar(avatar) }
        root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val badgeView = TextView(context).apply {
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFFE0457B.toInt())
                setStroke(dp(2), Color.WHITE)
            }
            visibility = View.GONE
        }
        root.addView(badgeView, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.TOP or Gravity.END))
        root.setOnTouchListener(DragTouch())

        val params = overlayParams(w, h, focusable = false)
        params.x = posX
        params.y = clampY(posY, h)
        try {
            wm.addView(root, params)
        } catch (e: Exception) {
            Log.w(TAG, "could not add overlay window: ${e.message}")
            actions.onOverlayFailed()
            return false
        }
        avatarRoot = root; avatarView = view; badge = badgeView; avatarParams = params
        return true
    }

    private fun configureAvatarForMode() {
        val root = avatarRoot ?: return
        val view = avatarView ?: return
        val params = avatarParams ?: return
        if (mode == Mode.CHIP) {
            val chip = dp(chipDp)
            params.width = chip
            params.height = chip
            view.crop = AvatarCrop.HEAD
            view.frameIntervalMs = 250L
            view.background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFFE0457B.toInt(), 0xFFFF9A6B.toInt()),
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(2), Color.WHITE)
            }
            view.outlineProvider = ViewOutlineProvider.BACKGROUND
            view.clipToOutline = true
        } else {
            val (w, h) = fullSize()
            params.width = w
            params.height = h
            view.crop = AvatarCrop.FULL
            view.frameIntervalMs = 33L
            view.background = null
            view.clipToOutline = false
        }
        clampPosition()
        posX = sideX(params.width)
        params.x = posX
        params.y = posY
        safeUpdate(root, params)
        view.invalidate()
        positionBubble()
    }

    private fun updateBadge() {
        val b = badge ?: return
        if (unread > 0 && mode == Mode.CHIP) {
            b.text = if (unread > 9) "9+" else unread.toString()
            b.visibility = View.VISIBLE
        } else {
            b.visibility = View.GONE
        }
    }

    private fun sideX(width: Int): Int {
        val margin = dp(4)
        return if (onRight) screenRect().width() - width - margin else margin
    }

    private fun clampY(y: Int, height: Int): Int {
        val minY = topInset() + dp(4)
        val maxY = max(minY, screenRect().height() - height - bottomInset() - dp(4))
        return y.coerceIn(minY, maxY)
    }

    private fun clampPosition() {
        posY = clampY(posY, avatarParams?.height ?: dp(100))
    }

    private fun applyAvatarPosition() {
        val root = avatarRoot ?: return
        val p = avatarParams ?: return
        p.x = posX
        p.y = posY
        safeUpdate(root, p)
    }

    private fun animateX(from: Int, to: Int, durationMs: Long, onEnd: (() -> Unit)? = null) {
        moveAnim?.cancel()
        val anim = ValueAnimator.ofInt(from, to)
        anim.duration = durationMs
        anim.interpolator = DecelerateInterpolator()
        anim.addUpdateListener {
            posX = it.animatedValue as Int
            applyAvatarPosition()
            positionBubble()
        }
        anim.addListener(object : AnimatorListenerAdapter() {
            private var cancelled = false
            override fun onAnimationCancel(animation: Animator) { cancelled = true }
            override fun onAnimationEnd(animation: Animator) { if (!cancelled) onEnd?.invoke() }
        })
        moveAnim = anim
        anim.start()
    }

    // ------------------------------------------------------------------ dragging

    private inner class DragTouch : View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    leaving = false
                    moveAnim?.cancel()
                    downX = e.rawX; downY = e.rawY
                    startX = posX; startY = posY
                    dragging = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!dragging && (abs(dx) > slop || abs(dy) > slop)) {
                        dragging = true
                        cancelIdle()
                        showDismissTarget()
                    }
                    if (dragging) {
                        posX = (startX + dx).toInt()
                        posY = (startY + dy).toInt()
                        applyAvatarPosition()
                        positionBubble()
                        updateDismissHover()
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) endDrag() else if (e.actionMasked == MotionEvent.ACTION_UP) onAvatarTap()
                    return true
                }
            }
            return false
        }
    }

    private fun endDrag() {
        val close = hoverDismiss
        hideDismissTarget()
        if (close) {
            hideAll(clearUnread = true)
            return
        }
        val w = avatarParams?.width ?: dp(96)
        onRight = posX + w / 2 >= screenRect().width() / 2
        clampPosition()
        settings.overlayX = if (onRight) 1 else 0
        settings.overlayY = posY
        animateX(posX, sideX(w), 200)
        if (mode == Mode.FULL && cards.isEmpty() && !sticky) scheduleIdle(3500)
    }

    private fun showDismissTarget() {
        if (dismissRoot != null) return
        val size = dp(64)
        val root = FrameLayout(context)
        root.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xCC1F1620.toInt())
            setStroke(dp(2), 0x66FFFFFF)
        }
        root.addView(
            TextView(context).apply {
                text = "✕"
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                textSize = 22f
            },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        val p = overlayParams(size, size, focusable = false)
        p.flags = p.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val screen = screenRect()
        p.x = (screen.width() - size) / 2
        p.y = screen.height() - size - bottomInset() - dp(40)
        try {
            wm.addView(root, p)
        } catch (e: Exception) {
            return
        }
        root.alpha = 0f
        root.scaleX = 0.6f
        root.scaleY = 0.6f
        root.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start()
        dismissRoot = root
        dismissParams = p
    }

    private fun updateDismissHover() {
        val root = dismissRoot ?: return
        val target = dismissParams ?: return
        val aw = avatarParams?.width ?: 0
        val ah = avatarParams?.height ?: 0
        val ax = posX + aw / 2f
        val ay = posY + ah / 2f
        val dx = target.x + target.width / 2f
        val dy = target.y + target.height / 2f
        val near = hypot(ax - dx, ay - dy) < dp(100).toFloat()
        if (near != hoverDismiss) {
            hoverDismiss = near
            val s = if (near) 1.3f else 1f
            root.animate().scaleX(s).scaleY(s).setDuration(120).start()
        }
    }

    private fun hideDismissTarget() {
        val root = dismissRoot ?: return
        dismissRoot = null
        dismissParams = null
        hoverDismiss = false
        root.animate().alpha(0f).setDuration(120).withEndAction { removeWindow(root) }.start()
    }

    // ------------------------------------------------------------------ windows: bubbles

    private fun buildBubbleWindow(): Boolean {
        if (bubbleRoot != null) return true
        if (avatarRoot == null) return false
        val root = BubbleLayout(context)
        root.orientation = LinearLayout.VERTICAL
        root.clipChildren = false
        root.clipToPadding = false
        root.onInteract = { onBubbleInteract() }
        root.onOutside = { if (replying) endReplyUi(restorePosition = true) }
        root.onBack = { if (replying) { endReplyUi(restorePosition = true); true } else false }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(0xE61F1620.toInt(), dp(16).toFloat())
            setPadding(dp(12), dp(2), dp(2), dp(2))
        }
        val name = TextView(context).apply {
            text = partnerName
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dp(150)
        }
        header.addView(name, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        header.addView(iconButton("–") { minimize() })
        header.addView(iconButton("✕") { hideAll(clearUnread = true) })
        root.addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })

        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        root.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val buttons = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(chip(context.getString(R.string.overlay_reply)) { startReply() })
        buttons.addView(chip("❤️") { quickEmoji("❤️") })
        buttons.addView(chip(context.getString(R.string.overlay_open)) { actions.onOpenApp() })
        root.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })

        val reply = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(0xF21F1620.toInt(), dp(22).toFloat())
            setPadding(dp(14), dp(2), dp(4), dp(2))
            visibility = View.GONE
        }
        val input = EditText(context).apply {
            hint = context.getString(R.string.overlay_hint)
            setHintTextColor(0x99FFFFFF.toInt())
            setTextColor(Color.WHITE)
            textSize = 15f
            background = null
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            minWidth = dp(190)
            setOnEditorActionListener { _, id, _ ->
                if (id == EditorInfo.IME_ACTION_SEND) { sendReply(); true } else false
            }
        }
        reply.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)))
        reply.addView(iconButton("➤") { sendReply() })
        reply.addView(iconButton("✕") { endReplyUi(restorePosition = true) })
        root.addView(reply, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })

        val params = overlayParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, focusable = false)
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        params.x = posX
        params.y = posY
        try {
            wm.addView(root, params)
        } catch (e: Exception) {
            Log.w(TAG, "could not add bubble window: ${e.message}")
            return false
        }
        root.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) handler.post { positionBubble() }
        }
        bubbleRoot = root; headerRow = header; cardsBox = box; actionRow = buttons; replyRow = reply
        replyInput = input; headerName = name; bubbleParams = params
        positionBubble()
        return true
    }

    private fun removeBubbleWindow() {
        if (replying) endReplyUi(restorePosition = false)
        removeWindow(bubbleRoot)
        bubbleRoot = null; headerRow = null; cardsBox = null; actionRow = null; replyRow = null
        replyInput = null; headerName = null; bubbleParams = null
        typingCard = null
    }

    /** The typing indicator shows only the three dots; header and buttons appear with the first message. */
    private fun setChrome(visible: Boolean) {
        val v = if (visible) View.VISIBLE else View.GONE
        headerRow?.visibility = v
        if (!replying) actionRow?.visibility = v
    }

    private fun positionBubble() {
        val root = bubbleRoot ?: return
        val p = bubbleParams ?: return
        val screen = screenRect()
        var w = root.width
        var h = root.height
        if (w == 0 || h == 0) {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(screen.width(), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(screen.height(), View.MeasureSpec.AT_MOST),
            )
            w = root.measuredWidth
            h = root.measuredHeight
        }
        val gap = dp(8)
        val aw = avatarParams?.width ?: dp(96)
        val centerX = posX + aw / 2
        var x = if (centerX < screen.width() / 2) posX + aw + gap else posX - gap - w
        x = x.coerceIn(dp(6), max(dp(6), screen.width() - w - dp(6)))
        val minY = topInset() + dp(4)
        val maxY = max(minY, screen.height() - h - bottomInset() - dp(4))
        val y = (if (replying) topInset() + dp(24) else posY).coerceIn(minY, maxY)
        if (p.x != x || p.y != y) {
            p.x = x
            p.y = y
            safeUpdate(root, p)
        }
    }

    // ------------------------------------------------------------------ cards

    private fun showTypingCard() {
        if (typingCard != null) return
        if (!buildBubbleWindow()) return
        val box = cardsBox ?: return
        if (cards.isEmpty()) setChrome(false)
        val pill = FrameLayout(context)
        pill.background = rounded(0xF2FFFFFF.toInt(), dp(16).toFloat())
        pill.elevation = dp(3).toFloat()
        pill.addView(TypingDots(context))
        pill.setPadding(dp(10), dp(4), dp(10), dp(4))
        box.addView(pill, cardLayoutParams())
        typingCard = pill
        popIn(pill)
        handler.post { positionBubble() }
    }

    private fun hideTypingCard() {
        val v = typingCard ?: return
        typingCard = null
        v.animate().alpha(0f).setDuration(120).withEndAction {
            cardsBox?.removeView(v)
            if (cards.isEmpty() && !sticky && !replying && !sequenceTyping) afterCardRemoved() else positionBubble()
        }.start()
    }

    private fun makeCard(msg: ChatMessage): View {
        val colors = when (msg.mood) {
            Mood.LOVE -> intArrayOf(0xFFFF3D77.toInt(), 0xFFFF7BA9.toInt())
            Mood.SAD -> intArrayOf(0xFF5C6BC0.toInt(), 0xFF7E8CE0.toInt())
            Mood.EXCITED -> intArrayOf(0xFFFF8A3D.toInt(), 0xFFFFC23D.toInt())
            Mood.NONE -> intArrayOf(0xFFE0457B.toInt(), 0xFFFF7A59.toInt())
        }
        val r = dp(18).toFloat()
        val t = dp(5).toFloat()
        val bg = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            cornerRadii = if (onRight) floatArrayOf(r, r, t, t, r, r, r, r) else floatArrayOf(t, t, r, r, r, r, r, r)
        }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = bg
            elevation = dp(4).toFloat()
            setPadding(dp(14), dp(10), dp(14), dp(8))
        }
        val shown = if (settings.current.overlayShowText) msg.text else context.getString(R.string.overlay_hidden_text)
        val emojiOnly = shown.length <= 4 && shown.none { it.isLetterOrDigit() }
        val text = TextView(context).apply {
            this.text = shown
            setTextColor(Color.WHITE)
            textSize = if (emojiOnly) 30f else 15f
            maxWidth = maxCardWidth()
            setLineSpacing(0f, 1.08f)
            maxLines = 8
            ellipsize = TextUtils.TruncateAt.END
        }
        card.addView(text, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val time = TextView(context).apply {
            this.text = DateFormat.getTimeFormat(context).format(Date(msg.createdAtMs))
            setTextColor(0xB3FFFFFF.toInt())
            textSize = 10f
        }
        card.addView(time, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.END
            topMargin = dp(2)
        })
        return card
    }

    private fun cardLayoutParams() =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) }

    private fun maxCardWidth(): Int {
        val w = screenRect().width()
        return min(dp(250), (w * 0.62f).toInt())
    }

    private fun popIn(v: View) {
        v.alpha = 0f
        v.scaleX = 0.85f
        v.scaleY = 0.85f
        v.translationY = dp(10).toFloat()
        v.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
            .setDuration(240).setInterpolator(OvershootInterpolator(1.4f)).start()
    }

    private fun iconButton(label: String, onClick: () -> Unit) = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        textSize = 15f
        minWidth = dp(34)
        minHeight = dp(34)
        setOnClickListener { onClick() }
    }

    private fun chip(label: String, onClick: () -> Unit) = TextView(context).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 13f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        background = rounded(0xE61F1620.toInt(), dp(16).toFloat())
        setPadding(dp(14), dp(7), dp(14), dp(7))
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(6) }
    }

    // ------------------------------------------------------------------ helpers

    private fun overlayParams(w: Int, h: Int, focusable: Boolean): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        if (!focusable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        return WindowManager.LayoutParams(
            w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, flags, PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START }
    }

    private fun safeUpdate(view: View, params: WindowManager.LayoutParams) {
        try {
            wm.updateViewLayout(view, params)
        } catch (e: IllegalArgumentException) {
            // window already removed
        }
    }

    private fun removeWindow(view: View?) {
        if (view == null) return
        try {
            wm.removeViewImmediate(view)
        } catch (e: Exception) {
            // not attached
        }
    }

    private fun screenRect(): Rect =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            wm.currentWindowMetrics.bounds
        } else {
            val m = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(m)
            Rect(0, 0, m.widthPixels, m.heightPixels)
        }

    private fun systemDimen(name: String): Int {
        val id = context.resources.getIdentifier(name, "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else 0
    }

    private fun topInset() = systemDimen("status_bar_height")
    private fun bottomInset() = systemDimen("navigation_bar_height")

    private fun dp(v: Int): Int = (v * density + 0.5f).toInt()

    private fun rounded(color: Int, radius: Float) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radius
        setColor(color)
    }

    /** Detects taps inside the bubble window, taps outside it (to leave reply mode) and the back key. */
    private class BubbleLayout(context: Context) : LinearLayout(context) {
        var onInteract: (() -> Unit)? = null
        var onOutside: (() -> Unit)? = null
        var onBack: (() -> Boolean)? = null

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_OUTSIDE -> { onOutside?.invoke(); return false }
                MotionEvent.ACTION_DOWN -> onInteract?.invoke()
            }
            return super.dispatchTouchEvent(ev)
        }

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP && onBack?.invoke() == true) return true
            return super.dispatchKeyEvent(event)
        }
    }

    /** Three bouncing dots. */
    private class TypingDots(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE0457B.toInt() }
        private var phase = 0f
        private val d = context.resources.displayMetrics.density
        private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { phase = it.animatedValue as Float; invalidate() }
        }

        override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
        override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((44 * d).toInt(), (22 * d).toInt())

        override fun onDraw(c: Canvas) {
            val r = height * 0.16f
            for (i in 0..2) {
                val t = (phase + i * 0.18f) % 1f
                val bounce = max(0f, sin(t * 6.2831855f))
                paint.alpha = (140 + 115 * bounce).toInt()
                c.drawCircle(width * (0.25f + 0.25f * i), height / 2f - bounce * r, r, paint)
            }
        }
    }

    private companion object {
        const val TAG = "OverlayController"
        const val chipDp = 56
    }
}
