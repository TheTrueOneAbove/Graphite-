package app.ember.launcher.core.controls

import app.ember.launcher.core.AppJson
import kotlinx.serialization.Serializable
import java.io.File

enum class GameKey(val label: String) {
  W("W"), A("A"), S("S"), D("D"), SPACE("Jump"), SHIFT("Sneak"), CTRL("Sprint"),
  E("Inv"), Q("Drop"), F("Swap"), T("Chat"), ESC("Menu"), TAB("List"), F3("F3"), F5("View"),
  SLOT_PREV("◀"), SLOT_NEXT("▶"),
  ATTACK("Attack"), USE("Use"), PICK("Pick"),
}

enum class ButtonMode { HOLD, TOGGLE, TAP }

/** Position and size are fractions of the screen (0..1) so one layout fits every device. */
@Serializable
data class ControlButton(
  val id: String,
  val key: GameKey,
  val x: Float,
  val y: Float,
  val w: Float = 0.085f,
  val h: Float = 0.15f,
  val mode: ButtonMode = ButtonMode.HOLD,
  val opacity: Float = 0.55f,
  val label: String? = null,
) {
  val text: String get() = label ?: key.label
}

@Serializable
data class ControlLayout(val name: String, val buttons: List<ControlButton>) {
  fun with(b: ControlButton) = copy(buttons = buttons.map { if (it.id == b.id) b else it })
  fun without(id: String) = copy(buttons = buttons.filterNot { it.id == id })
  fun nextId() = "b${(buttons.mapNotNull { it.id.removePrefix("b").toIntOrNull() }.maxOrNull() ?: 0) + 1}"

  companion object {
    /** A d-pad on the left, actions on the right: playable one-handed per side, the way most mobile launchers start. */
    fun default() = ControlLayout(
      "Default",
      listOf(
        ControlButton("w", GameKey.W, 0.10f, 0.50f), ControlButton("a", GameKey.A, 0.01f, 0.67f),
        ControlButton("s", GameKey.S, 0.10f, 0.84f), ControlButton("d", GameKey.D, 0.19f, 0.67f),
        ControlButton("jump", GameKey.SPACE, 0.86f, 0.62f, w = 0.1f, h = 0.18f),
        ControlButton("sneak", GameKey.SHIFT, 0.76f, 0.82f, mode = ButtonMode.TOGGLE),
        ControlButton("attack", GameKey.ATTACK, 0.76f, 0.44f, w = 0.1f, h = 0.18f),
        ControlButton("use", GameKey.USE, 0.88f, 0.42f),
        ControlButton("inv", GameKey.E, 0.45f, 0.02f, mode = ButtonMode.TAP),
        ControlButton("menu", GameKey.ESC, 0.01f, 0.02f, mode = ButtonMode.TAP),
        ControlButton("chat", GameKey.T, 0.11f, 0.02f, mode = ButtonMode.TAP),
        ControlButton("prev", GameKey.SLOT_PREV, 0.34f, 0.02f, mode = ButtonMode.TAP),
        ControlButton("next", GameKey.SLOT_NEXT, 0.56f, 0.02f, mode = ButtonMode.TAP),
      ),
    )
  }
}

class ControlStore(private val file: File) {
  fun load(): ControlLayout = runCatching { AppJson.decodeFromString(ControlLayout.serializer(), file.readText()) }
    .getOrElse { ControlLayout.default() }

  fun save(l: ControlLayout) {
    file.parentFile?.mkdirs()
    file.writeText(AppJson.encodeToString(ControlLayout.serializer(), l))
  }
}
