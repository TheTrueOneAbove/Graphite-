package app.ember.launcher.core.engine

import android.view.KeyEvent as K

/** Android key codes to GLFW key codes, for hardware keyboards and the on-screen keyboard. 0 means "not mapped". */
object KeyMap {
  fun glfw(androidKey: Int): Int = when (androidKey) {
    in K.KEYCODE_A..K.KEYCODE_Z -> 65 + (androidKey - K.KEYCODE_A)
    in K.KEYCODE_0..K.KEYCODE_9 -> 48 + (androidKey - K.KEYCODE_0)
    in K.KEYCODE_F1..K.KEYCODE_F12 -> 290 + (androidKey - K.KEYCODE_F1)
    K.KEYCODE_SPACE -> 32
    K.KEYCODE_APOSTROPHE -> 39
    K.KEYCODE_COMMA -> 44
    K.KEYCODE_MINUS -> 45
    K.KEYCODE_PERIOD -> 46
    K.KEYCODE_SLASH -> 47
    K.KEYCODE_SEMICOLON -> 59
    K.KEYCODE_EQUALS -> 61
    K.KEYCODE_LEFT_BRACKET -> 91
    K.KEYCODE_BACKSLASH -> 92
    K.KEYCODE_RIGHT_BRACKET -> 93
    K.KEYCODE_GRAVE -> 96
    K.KEYCODE_ESCAPE -> 256
    K.KEYCODE_ENTER, K.KEYCODE_NUMPAD_ENTER -> 257
    K.KEYCODE_TAB -> 258
    K.KEYCODE_DEL -> 259
    K.KEYCODE_INSERT -> 260
    K.KEYCODE_FORWARD_DEL -> 261
    K.KEYCODE_DPAD_RIGHT -> 262
    K.KEYCODE_DPAD_LEFT -> 263
    K.KEYCODE_DPAD_DOWN -> 264
    K.KEYCODE_DPAD_UP -> 265
    K.KEYCODE_PAGE_UP -> 266
    K.KEYCODE_PAGE_DOWN -> 267
    K.KEYCODE_MOVE_HOME -> 268
    K.KEYCODE_MOVE_END -> 269
    K.KEYCODE_CAPS_LOCK -> 280
    K.KEYCODE_SHIFT_LEFT -> 340
    K.KEYCODE_CTRL_LEFT -> 341
    K.KEYCODE_ALT_LEFT -> 342
    K.KEYCODE_SHIFT_RIGHT -> 344
    K.KEYCODE_CTRL_RIGHT -> 345
    K.KEYCODE_ALT_RIGHT -> 346
    else -> 0
  }
}
