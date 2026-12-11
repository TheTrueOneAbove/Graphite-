package app.ember.launcher.core.engine

import kotlin.math.hypot

/**
 * Turns finger movement on the free area of the screen into mouse input for one pointer at a time.
 *
 * - Menu (cursor visible): the cursor follows the finger and a touch is a left button press, so tapping, dragging items
 *   and scrolling sliders all work.
 * - In game (cursor grabbed): dragging turns the camera, a quick tap attacks, and holding still for [longPressMs] holds the
 *   attack button (breaking blocks) until the finger lifts.
 *
 * Coordinates are in game-window pixels. Time is passed in, so the logic is deterministic under test.
 */
class TouchProcessor(
  private val sink: InputSink,
  var sensitivity: Float = 1.2f,
  private val tapSlopPx: Float = 12f,
  private val tapMaxMs: Long = 250,
  private val longPressMs: Long = 350,
) {
  var grabbed: Boolean = false
    set(v) {
      if (field != v) releaseAll()
      field = v
    }

  private var pointer = -1
  private var downAt = 0L
  private var startX = 0f
  private var startY = 0f
  private var lastX = 0f
  private var lastY = 0f
  private var cursorX = 0f
  private var cursorY = 0f
  private var moved = false
  private var holding = false

  /** The virtual cursor the game sees while grabbed. Keep it inside the window so look deltas never stall at an edge. */
  fun centreCursor(w: Int, h: Int) { cursorX = w / 2f; cursorY = h / 2f; sink.cursor(cursorX, cursorY) }

  fun down(id: Int, x: Float, y: Float, now: Long) {
    if (pointer != -1) return // a second finger on the free area is ignored; controls handle their own
    pointer = id; downAt = now; startX = x; startY = y; lastX = x; lastY = y; moved = false; holding = false
    if (!grabbed) {
      sink.cursor(x, y); cursorX = x; cursorY = y
      sink.mouse(Glfw.MOUSE_LEFT, true)
    }
  }

  fun move(id: Int, x: Float, y: Float, now: Long) {
    if (id != pointer) return
    if (!moved && hypot(x - startX, y - startY) > tapSlopPx) moved = true
    if (grabbed) {
      cursorX += (x - lastX) * sensitivity
      cursorY += (y - lastY) * sensitivity
      sink.cursor(cursorX, cursorY)
    } else {
      sink.cursor(x, y)
    }
    lastX = x; lastY = y
    tick(now)
  }

  /** Call regularly (every frame is fine) so a long press is noticed even when the finger does not move. */
  fun tick(now: Long) {
    if (pointer == -1 || !grabbed || holding || moved) return
    if (now - downAt >= longPressMs) { holding = true; sink.mouse(Glfw.MOUSE_LEFT, true) }
  }

  fun up(id: Int, now: Long) {
    if (id != pointer) return
    pointer = -1
    if (!grabbed) {
      sink.mouse(Glfw.MOUSE_LEFT, false)
    } else if (holding) {
      sink.mouse(Glfw.MOUSE_LEFT, false)
    } else if (!moved && now - downAt <= tapMaxMs) {
      sink.mouse(Glfw.MOUSE_LEFT, true); sink.mouse(Glfw.MOUSE_LEFT, false) // a tap is a full click
    }
    holding = false
  }

  /** Lets go of anything held, e.g. when the game grabs or frees the cursor mid-touch. */
  fun releaseAll() {
    if (pointer != -1 && (holding || !grabbed)) sink.mouse(Glfw.MOUSE_LEFT, false)
    pointer = -1; holding = false
  }
}
