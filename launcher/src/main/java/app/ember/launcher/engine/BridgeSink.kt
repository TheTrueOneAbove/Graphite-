package app.ember.launcher.engine

import app.ember.launcher.core.engine.Glfw
import app.ember.launcher.core.engine.InputSink
import org.lwjgl.glfw.CallbackBridge

/** Sends input to the game through the native GLFW bridge. */
object BridgeSink : InputSink {
  override fun key(code: Int, down: Boolean) {
    when (code) {
      Glfw.KEY_LEFT_SHIFT, 344 -> CallbackBridge.holdingShift = down
      Glfw.KEY_LEFT_CONTROL, 345 -> CallbackBridge.holdingCtrl = down
      342, 346 -> CallbackBridge.holdingAlt = down
    }
    CallbackBridge.sendKey(code, down)
  }

  override fun mouse(button: Int, down: Boolean) = CallbackBridge.sendMouseButton(button, down)
  override fun cursor(x: Float, y: Float) = CallbackBridge.sendCursorPos(x, y)
  override fun scroll(dy: Double) = CallbackBridge.sendScroll(0.0, dy)
}
