package app.ember.launcher.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import androidx.core.graphics.ColorUtils
import app.ember.launcher.core.controls.ButtonMode
import app.ember.launcher.core.controls.ControlButton
import app.ember.launcher.core.controls.ControlLayout
import app.ember.launcher.core.engine.Glfw
import app.ember.launcher.core.engine.InputAction
import app.ember.launcher.core.engine.KeyMap
import app.ember.launcher.core.engine.TouchProcessor
import app.ember.launcher.core.engine.action
import app.ember.launcher.core.engine.press
import org.lwjgl.glfw.CallbackBridge
import kotlin.math.exp

/**
 * Draws the on-screen controls over the game and turns touches into game input. Buttons are hit-tested per finger, so
 * moving with one thumb while looking around with the other works; everything else goes to [TouchProcessor].
 * Press feedback is immediate (the button shrinks and brightens on touch-down); only the release eases out, and not at all with reduced motion.
 */
@SuppressLint("ViewConstructor")
class GameInputView(ctx: Context, private val layout: ControlLayout, private val onMenu: () -> Unit) : View(ctx) {

  private val touch = TouchProcessor(BridgeSink)
  private val d = resources.displayMetrics.density

  /** Mirrors the game's cursor grab: dragging looks around while grabbed, and acts as a pointer in menus. */
  var grabbed: Boolean
    get() = touch.grabbed
    set(v) {
      if (touch.grabbed == v) return
      touch.grabbed = v
      if (v) touch.centreCursor(CallbackBridge.windowWidth, CallbackBridge.windowHeight)
      invalidate()
    }

  var controlsVisible = true
    set(v) { if (field != v) { releaseAll(); field = v; invalidate() } }

  private val rects = HashMap<String, RectF>()
  private val pressedBy = HashMap<Int, ControlButton>()   // finger -> button it is holding
  private val toggled = HashSet<String>()
  private var freeFinger = -1
  private var menuFinger = -1
  private val menuRect = RectF()
  private val scratch = RectF()
  private val amounts = FloatArray(layout.buttons.size) // 0 = resting, 1 = fully pressed, per button
  private var lastFrameNs = 0L
  private val reduceMotion = Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

  private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
  private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * d; color = 0x66FFFFFF }
  private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }

  init {
    isFocusable = true
    isFocusableInTouchMode = true
  }

  override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
    rects.clear()
    layout.buttons.forEach { rects[it.id] = RectF(it.x * w, it.y * h, (it.x + it.w) * w, (it.y + it.h) * h) }
    val s = 44 * d
    menuRect.set((w - s) / 2f, 6 * d, (w + s) / 2f, 6 * d + s)
  }

  override fun onDraw(c: Canvas) {
    val now = System.nanoTime()
    val dt = if (lastFrameNs == 0L) 0f else ((now - lastFrameNs) / 1e9f).coerceAtMost(0.05f)
    lastFrameNs = now
    var settling = false
    if (controlsVisible) layout.buttons.forEachIndexed { n, b ->
      val r = rects[b.id] ?: return@forEachIndexed
      val down = pressedBy.values.any { it.id == b.id } || b.id in toggled
      // Pressing is instant (the finger must feel it at once); letting go eases out over ~100 ms so the button settles instead of snapping.
      var a = amounts[n]
      a = if (down) 1f else if (reduceMotion) 0f else a * exp(-dt / 0.045f)
      if (a < 0.01f) a = 0f
      amounts[n] = a
      if (a > 0f && !down) settling = true
      val rr = scratch.also { it.set(r); it.inset(r.width() * 0.04f * a, r.height() * 0.04f * a) }
      fill.color = ColorUtils.blendARGB(0xFF202020.toInt(), 0xFFFFFFFF.toInt(), a)
      fill.alpha = ((b.opacity * 0.6f + (0.5f - b.opacity * 0.6f) * a) * 255).toInt().coerceIn(0, 255)
      val radius = minOf(rr.width(), rr.height()) * 0.28f
      c.drawRoundRect(rr, radius, radius, fill)
      c.drawRoundRect(rr, radius, radius, stroke)
      text.textSize = minOf(rr.height() * 0.34f, rr.width() * 0.34f).coerceAtLeast(10f * d)
      c.drawText(b.text, rr.centerX(), rr.centerY() - (text.descent() + text.ascent()) / 2f, text)
    }
    if (settling) postInvalidateOnAnimation() else lastFrameNs = 0L // idle: the next frame must not see the whole idle time as one step
    // The menu chip stays visible even when the controls are hidden, so the way back is never lost.
    fill.color = 0xFF202020.toInt(); fill.alpha = if (menuFinger != -1) 190 else 110
    c.drawRoundRect(menuRect, 14 * d, 14 * d, fill)
    text.textSize = 20 * d
    c.drawText("☰", menuRect.centerX(), menuRect.centerY() - (text.descent() + text.ascent()) / 2f, text)
  }

  // ---- touch

  @SuppressLint("ClickableViewAccessibility") // a game surface: there is no click action to expose
  override fun onTouchEvent(e: MotionEvent): Boolean {
    when (e.actionMasked) {
      MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> e.actionIndex.let { fingerDown(e.getPointerId(it), e.getX(it), e.getY(it), e.eventTime) }
      MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) fingerMove(e.getPointerId(i), e.getX(i), e.getY(i), e.eventTime)
      MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> fingerUp(e.getPointerId(e.actionIndex), e.eventTime, e.actionMasked == MotionEvent.ACTION_UP)
      MotionEvent.ACTION_CANCEL -> releaseAll()
    }
    return true
  }

  private fun fingerDown(id: Int, x: Float, y: Float, t: Long) {
    if (menuRect.contains(x, y) && menuFinger == -1) { menuFinger = id; invalidate(); return }
    val hit = if (controlsVisible) layout.buttons.lastOrNull { rects[it.id]?.contains(x, y) == true } else null
    if (hit != null) { press(id, hit); return }
    if (freeFinger == -1) {
      freeFinger = id
      touch.down(id, x * scaleX(), y * scaleY(), t)
      postOnAnimation(tick)
    }
  }

  private fun fingerMove(id: Int, x: Float, y: Float, t: Long) {
    if (id == freeFinger) touch.move(id, x * scaleX(), y * scaleY(), t)
  }

  private fun fingerUp(id: Int, t: Long, last: Boolean) {
    when {
      id == menuFinger -> { menuFinger = -1; invalidate(); onMenu() }
      id == freeFinger -> { touch.up(id, t); freeFinger = -1 }
      else -> pressedBy.remove(id)?.let(::release)
    }
    if (last) releaseAll()
  }

  private fun press(finger: Int, b: ControlButton) {
    when (b.mode) {
      ButtonMode.HOLD -> { pressedBy[finger] = b; BridgeSink.press(b.key.action(), true) }
      ButtonMode.TAP -> { pressedBy[finger] = b; BridgeSink.press(b.key.action(), true); BridgeSink.press(b.key.action(), false) }
      ButtonMode.TOGGLE -> {
        pressedBy[finger] = b
        if (toggled.add(b.id)) BridgeSink.press(b.key.action(), true) else { toggled.remove(b.id); BridgeSink.press(b.key.action(), false) }
      }
    }
    invalidate()
  }

  private fun release(b: ControlButton) {
    if (b.mode == ButtonMode.HOLD) BridgeSink.press(b.key.action(), false)
    invalidate()
  }

  /** Lets go of everything: used when the app is paused, the controls are hidden or the system cancels the gesture. */
  fun releaseAll() {
    pressedBy.values.toList().forEach(::release)
    pressedBy.clear()
    layout.buttons.filter { it.id in toggled }.forEach { BridgeSink.press(it.key.action(), false) }
    toggled.clear()
    if (freeFinger != -1) { touch.releaseAll(); freeFinger = -1 }
    menuFinger = -1
    invalidate()
  }

  private val tick = object : Runnable {
    override fun run() {
      if (freeFinger == -1) return
      touch.tick(SystemClock.uptimeMillis())
      postOnAnimation(this)
    }
  }

  private fun scaleX() = if (width > 0) CallbackBridge.windowWidth.toFloat() / width else 1f
  private fun scaleY() = if (height > 0) CallbackBridge.windowHeight.toFloat() / height else 1f

  // ---- keyboard (hardware and on-screen)

  /** Returns true when the key was sent to the game. */
  fun key(e: KeyEvent): Boolean {
    val code = KeyMap.glfw(e.keyCode)
    if (code == 0 || e.action == KeyEvent.ACTION_MULTIPLE) return false
    val down = e.action == KeyEvent.ACTION_DOWN
    when (code) {
      Glfw.KEY_LEFT_SHIFT, 344 -> CallbackBridge.holdingShift = down
      Glfw.KEY_LEFT_CONTROL, 345 -> CallbackBridge.holdingCtrl = down
      342, 346 -> CallbackBridge.holdingAlt = down
    }
    val ch = if (down && !CallbackBridge.holdingCtrl) e.unicodeChar.takeIf { it != 0 && it and KeyCharacterMapCombining == 0 }?.toChar() ?: '\u0000' else '\u0000'
    CallbackBridge.sendKeycode(code, ch, 0, CallbackBridge.getCurrentMods(), down)
    return true
  }

  // Hardware keyboards deliver to the focused view; keys we do not map (volume, back) fall through to the system.
  override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = key(event) || super.onKeyDown(keyCode, event)
  override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean = key(event) || super.onKeyUp(keyCode, event)

  fun toggleKeyboard() {
    val imm = context.getSystemService(InputMethodManager::class.java)
    requestFocus()
    imm.toggleSoftInput(InputMethodManager.SHOW_FORCED, 0)
  }

  override fun onCheckIsTextEditor() = true

  override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
    outAttrs.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
    outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_NONE
    return object : BaseInputConnection(this, false) {
      override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
        text.forEach { c -> if (c == '\n') tapKey(257) else CallbackBridge.sendChar(c, CallbackBridge.getCurrentMods()) }
        return true
      }
      override fun deleteSurroundingText(before: Int, after: Int): Boolean { repeat(maxOf(before, 1)) { tapKey(259) }; return true }
      override fun sendKeyEvent(event: KeyEvent): Boolean = key(event) || super.sendKeyEvent(event)
    }
  }

  private fun tapKey(glfw: Int) { BridgeSink.key(glfw, true); BridgeSink.key(glfw, false) }

  private companion object {
    /** Set on `unicodeChar` for dead keys; they are not characters. */
    const val KeyCharacterMapCombining = 0x80000000.toInt()
  }
}
