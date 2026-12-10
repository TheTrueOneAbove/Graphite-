package app.ember.launcher.core.runtime

import app.ember.launcher.core.instance.Instance
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/**
 * MobileGlues reads its options from `$MG_DIR_PATH/config.json`. Key names follow the renderer config spec used by
 * other launchers that ship MobileGlues; check them against the plugin build you install.
 */
object MobileGluesConfig {
  /** (key, label, choices). Choice index is the stored value. */
  data class Option(val key: String, val label: String, val choices: List<String>, val default: Int = 0)

  val options = listOf(
    Option("enableANGLE", "ANGLE", listOf("Disable when possible", "Enable when possible", "Force disable", "Force enable")),
    Option("enableNoError", "Shader/program errors", listOf("Auto", "Off", "Ignore shader errors")),
    Option("enableExtGL43", "Expose OpenGL 4.3", listOf("Off", "On")),
    Option("enableExtComputeShader", "Compute shaders", listOf("Off", "On")),
  )

  fun values(i: Instance): Map<String, Int> = options.associate { o -> o.key to (i.rendererOptions[o.key]?.toIntOrNull() ?: o.default) }

  /** Writes config.json into [dir] and returns the env var that points MobileGlues at it. */
  fun write(dir: File, i: Instance): Map<String, String> {
    dir.mkdirs()
    val json = JsonObject(values(i).mapValues { (k, v) -> if (k.startsWith("enableExt")) JsonPrimitive(v == 1) else JsonPrimitive(v) })
    File(dir, "config.json").writeText(json.toString())
    return mapOf("MG_DIR_PATH" to dir.absolutePath)
  }
}
