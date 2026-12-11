package app.ember.launcher.core.engine

import app.ember.launcher.core.controls.GameKey

/** What the game sees: GLFW key codes, mouse buttons and wheel steps. Values are fixed by GLFW 3. */
object Glfw {
  const val MOUSE_LEFT = 0
  const val MOUSE_RIGHT = 1
  const val MOUSE_MIDDLE = 2

  const val KEY_SPACE = 32
  const val KEY_A = 65
  const val KEY_D = 68
  const val KEY_E = 69
  const val KEY_F = 70
  const val KEY_Q = 81
  const val KEY_S = 83
  const val KEY_T = 84
  const val KEY_W = 87
  const val KEY_ESCAPE = 256
  const val KEY_TAB = 258
  const val KEY_F3 = 292
  const val KEY_F5 = 294
  const val KEY_LEFT_SHIFT = 340
  const val KEY_LEFT_CONTROL = 341

  const val MOD_SHIFT = 0x1
  const val MOD_CONTROL = 0x2
}

/** Where a touch-control press goes. */
sealed interface InputAction {
  data class Key(val code: Int) : InputAction
  data class Mouse(val button: Int) : InputAction
  /** One wheel notch: +1 scrolls up (previous hotbar slot), -1 down (next). */
  data class Wheel(val dy: Int) : InputAction
}

fun GameKey.action(): InputAction = when (this) {
  GameKey.W -> InputAction.Key(Glfw.KEY_W)
  GameKey.A -> InputAction.Key(Glfw.KEY_A)
  GameKey.S -> InputAction.Key(Glfw.KEY_S)
  GameKey.D -> InputAction.Key(Glfw.KEY_D)
  GameKey.SPACE -> InputAction.Key(Glfw.KEY_SPACE)
  GameKey.SHIFT -> InputAction.Key(Glfw.KEY_LEFT_SHIFT)
  GameKey.CTRL -> InputAction.Key(Glfw.KEY_LEFT_CONTROL)
  GameKey.E -> InputAction.Key(Glfw.KEY_E)
  GameKey.Q -> InputAction.Key(Glfw.KEY_Q)
  GameKey.F -> InputAction.Key(Glfw.KEY_F)
  GameKey.T -> InputAction.Key(Glfw.KEY_T)
  GameKey.ESC -> InputAction.Key(Glfw.KEY_ESCAPE)
  GameKey.TAB -> InputAction.Key(Glfw.KEY_TAB)
  GameKey.F3 -> InputAction.Key(Glfw.KEY_F3)
  GameKey.F5 -> InputAction.Key(Glfw.KEY_F5)
  GameKey.SLOT_PREV -> InputAction.Wheel(+1)
  GameKey.SLOT_NEXT -> InputAction.Wheel(-1)
  GameKey.ATTACK -> InputAction.Mouse(Glfw.MOUSE_LEFT)
  GameKey.USE -> InputAction.Mouse(Glfw.MOUSE_RIGHT)
  GameKey.PICK -> InputAction.Mouse(Glfw.MOUSE_MIDDLE)
}

/** The JNI bridge as the touch code sees it, so gestures can be tested without a phone. */
interface InputSink {
  fun key(code: Int, down: Boolean)
  fun mouse(button: Int, down: Boolean)
  fun cursor(x: Float, y: Float)
  fun scroll(dy: Double)
}

/** Presses and releases a control's action. A wheel notch fires on press only. */
fun InputSink.press(a: InputAction, down: Boolean) = when (a) {
  is InputAction.Key -> key(a.code, down)
  is InputAction.Mouse -> mouse(a.button, down)
  is InputAction.Wheel -> { if (down) scroll(a.dy.toDouble()) else Unit }
}
