package app.ember.launcher.core.runtime

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import app.ember.launcher.core.AppJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.io.File

enum class Backend(val label: String) { GLES("OpenGL ES"), VULKAN("Vulkan") }

/**
 * A graphics path the game can be started with. [env] is handed to the game process; [pojavId] is the renderer id
 * Pojav-family runtimes read from `POJAV_RENDERER`. [libDir] is set for plugin renderers (their native lib dir).
 */
data class Renderer(
  val id: String,
  val name: String,
  val summary: String,
  val backend: Backend,
  val pojavId: String,
  val glLib: String,
  val eglLib: String? = null,
  val env: Map<String, String> = emptyMap(),
  val dlopen: List<String> = emptyList(),
  val needsPlugin: Boolean = false,
  val packageName: String? = null,
  val libDir: String? = null,
  val minMc: String? = null,
  val maxMc: String? = null,
  /** OpenGL level the game sees, as major*10+minor (33 = 3.3). Null when unknown, e.g. third-party plugins. */
  val glVersion: Int? = null,
)

data class DeviceCaps(val vulkanVersion: Int, val glesVersion: Int) {
  val hasVulkan11 get() = vulkanVersion >= VK_1_1
  val hasGles3 get() = glesVersion >= GLES_3_0

  companion object {
    const val VK_1_1 = 0x401000 // VK_MAKE_VERSION(1, 1, 0), as encoded by android.hardware.vulkan.version
    const val GLES_3_0 = 0x30000

    fun read(ctx: Context): DeviceCaps {
      val pm = ctx.packageManager
      val vk = listOf(0x403000, 0x402000, VK_1_1, 0x400000).firstOrNull { pm.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, it) } ?: 0
      val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
      return DeviceCaps(vk, am.deviceConfigurationInfo.reqGlEsVersion)
    }
  }
}

sealed interface Availability {
  data object Ready : Availability
  data class Missing(val reason: String) : Availability
  data class Unsupported(val reason: String) : Availability
}

object Renderers {
  const val MOBILEGLUES_PACKAGE = "com.fcl.plugin.mobileglues"
  const val MOBILEGLUES_ID = "mobileglues"

  val GL4ES = Renderer(
    id = "gl4es", name = "GL4ES", summary = "OpenGL 2.1 on GLES 2. Fast and compatible, best for older versions.",
    backend = Backend.GLES, pojavId = "opengles2", glLib = "libgl4es_114.so", eglLib = "libEGL.so", glVersion = 21,
    env = mapOf("LIBGL_ES" to "2", "LIBGL_MIPMAP" to "3", "LIBGL_NORMALIZE" to "1", "LIBGL_NOINTOVLHACK" to "1", "LIBGL_NOERROR" to "1"),
  )

  /** Shown even when the plugin is missing, so users learn it exists; becomes usable once the plugin APK is installed. */
  val MOBILEGLUES = Renderer(
    id = MOBILEGLUES_ID, name = "MobileGlues", summary = "OpenGL 4.x on GLES 3. Best for 1.17+ and shader packs.",
    backend = Backend.GLES, pojavId = "opengles3_mobileglues", glLib = "libmobileglues.so", eglLib = "libmobileglues.so",
    env = mapOf("LIBGL_ES" to "3", "LIBGL_EGL" to "libmobileglues.so"), needsPlugin = true, packageName = MOBILEGLUES_PACKAGE, glVersion = 40,
  )

  val ZINK = Renderer(
    id = "zink", name = "Zink (Vulkan)", summary = "OpenGL 4.6 over Vulkan via Mesa. Needs Vulkan 1.1+.",
    backend = Backend.VULKAN, pojavId = "vulkan_zink", glLib = "libOSMesa.so", glVersion = 46,
    env = mapOf("GALLIUM_DRIVER" to "zink", "MESA_GL_VERSION_OVERRIDE" to "4.6", "MESA_GLSL_VERSION_OVERRIDE" to "460"),
  )

  val builtin = listOf(GL4ES, MOBILEGLUES, ZINK)

  /** Built-ins with the discovered plugin renderers merged in; an installed MobileGlues plugin replaces the placeholder. */
  fun all(plugins: List<Renderer>): List<Renderer> {
    val mg = plugins.firstOrNull { it.id == MOBILEGLUES_ID }
    return builtin.map { if (it.id == MOBILEGLUES_ID && mg != null) mg else it } + plugins.filter { it.id != MOBILEGLUES_ID }
  }

  fun availability(r: Renderer, caps: DeviceCaps): Availability = when {
    r.needsPlugin -> Availability.Missing("Install the MobileGlues plugin app (${r.packageName}) to enable this renderer.")
    r.backend == Backend.VULKAN && !caps.hasVulkan11 -> Availability.Unsupported("This device does not report Vulkan 1.1 or newer.")
    r.id == MOBILEGLUES_ID && !caps.hasGles3 -> Availability.Unsupported("MobileGlues needs OpenGL ES 3.0 or newer.")
    else -> Availability.Ready
  }

  fun byId(id: String, all: List<Renderer>): Renderer = all.firstOrNull { it.id == id } ?: GL4ES

  /** True when [mc] falls inside the plugin's declared min/max range (compared numerically, so 1.9 < 1.20). */
  fun supportsVersion(r: Renderer, mc: String): Boolean =
    (r.minMc == null || compareVersions(mc, r.minMc) >= 0) && (r.maxMc == null || compareVersions(mc, r.maxMc) <= 0)

  fun compareVersions(a: String, b: String): Int {
    val pa = a.split('.', '-').map { it.toIntOrNull() ?: 0 }
    val pb = b.split('.', '-').map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(pa.size, pb.size)) {
      val c = pa.getOrElse(i) { 0 }.compareTo(pb.getOrElse(i) { 0 })
      if (c != 0) return c
    }
    return 0
  }
}

/**
 * Renderer plugins are separate APKs that carry the native renderer library and describe it in `<meta-data>`.
 * Two formats exist in the FCL/Zalith ecosystem: v2 (a JSON string resource named by `fclPlugin_V2`) and the legacy
 * `renderer` / `des` / `pojavEnv` strings. Paths prefixed `**|` mean "inside the plugin's native lib dir".
 */
object RendererPlugins {

  /** Legacy: renderer="id:glLib:eglLib", des=display name, pojavEnv="KEY=VALUE:KEY=VALUE" (DLOPEN=a.so,b.so). */
  fun parseLegacy(pkg: String, nativeDir: String, renderer: String, des: String, pojavEnv: String, minMc: String?, maxMc: String?): Renderer? {
    val parts = renderer.split(":")
    if (parts.size < 3) return null
    var id = parts[0]
    val env = linkedMapOf<String, String>()
    val dlopen = mutableListOf<String>()
    pojavEnv.split(":").filter { '=' in it }.forEach { kv ->
      val key = kv.substringBefore('='); val value = kv.substringAfter('=')
      when (key) {
        "POJAV_RENDERER" -> id = value
        "DLOPEN" -> dlopen += value.split(",").filter(String::isNotBlank).map { "$nativeDir/$it" }
        "LIB_MESA_NAME", "MESA_LIBRARY" -> env[key] = "$nativeDir/$value"
        else -> env[key] = value
      }
    }
    return plugin(pkg, nativeDir, id, des, parts[1], parts[2].let { if (it.startsWith("/")) nativeDir + it else it }, env, dlopen, minMc, maxMc)
  }

  /** v2 JSON: {displayName, rendererId, rendererGLPath, rendererEGLPath, dlopenLibPaths[], env[], minMCVer, maxMCVer}. */
  fun parseV2(pkg: String, nativeDir: String, json: String): Renderer? = runCatching {
    val o = AppJson.parseToJsonElement(json).jsonObject
    fun path(s: String) = if (s.startsWith("**|")) File(nativeDir, s.removePrefix("**|")).absolutePath else s
    fun str(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
    val env = linkedMapOf<String, String>()
    (o["env"] as? JsonArray).orEmpty().map { it.jsonObject }.forEach { e ->
      val key = (e["key"] as? JsonPrimitive)?.contentOrNull ?: return@forEach
      fun s(k: String) = (e[k] as? JsonPrimitive)?.contentOrNull
      when (s("type")) {
        "NormalEnv" -> s("value")?.let { env[key] = path(it) }
        "ToggleableEnv" -> if ((e["toggle"] as? JsonPrimitive)?.booleanOrNull != false) s("value")?.let { env[key] = path(it) }
        "CustomizableEnv" -> s("defaultValue")?.takeIf { it.isNotBlank() }?.let { env[key] = it }
        "SelectableEnv" -> if ((e["check"] as? JsonPrimitive)?.booleanOrNull != false) (e["items"] as? JsonObject)?.get("defaultValue")?.let { (it as? JsonPrimitive)?.contentOrNull }?.let { env[key] = it }
      }
    }
    plugin(
      pkg, nativeDir, str("rendererId") ?: return null, str("displayName") ?: return null,
      path(str("rendererGLPath") ?: return null), str("rendererEGLPath")?.let(::path), env,
      (o["dlopenLibPaths"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.map(::path),
      str("minMCVer"), str("maxMCVer"),
    )
  }.getOrNull()

  private fun plugin(
    pkg: String, nativeDir: String, pojavId: String, name: String, gl: String, egl: String?,
    env: Map<String, String>, dlopen: List<String>, minMc: String?, maxMc: String?,
  ): Renderer {
    val isMg = pkg == Renderers.MOBILEGLUES_PACKAGE || gl.endsWith("libmobileglues.so") || pojavId == "opengles3_mobileglues"
    val vulkan = pojavId.contains("vulkan") || pojavId.contains("zink") || env["GALLIUM_DRIVER"] == "zink"
    return Renderer(
      id = if (isMg) Renderers.MOBILEGLUES_ID else "plugin:$pkg:$pojavId",
      name = name, summary = "Provided by $pkg", backend = if (vulkan) Backend.VULKAN else Backend.GLES,
      pojavId = pojavId, glLib = gl, eglLib = egl, env = env, dlopen = dlopen,
      packageName = pkg, libDir = nativeDir, minMc = minMc, maxMc = maxMc, glVersion = if (isMg) 40 else null,
    )
  }

  /** Scans installed non-system apps for renderer plugins. Needs the `<queries>` MAIN intent in the manifest. */
  fun discover(ctx: Context): List<Renderer> {
    val pm = ctx.packageManager
    val seen = mutableSetOf<String>()
    return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN), PackageManager.GET_META_DATA).mapNotNull { ri ->
      val info = ri.activityInfo.applicationInfo
      if (info.flags and ApplicationInfo.FLAG_SYSTEM != 0 || !seen.add(info.packageName)) return@mapNotNull null
      val meta = info.metaData ?: return@mapNotNull null
      runCatching {
        val v2 = meta.getInt("fclPlugin_V2", -1).takeIf { it > 0 }
        if (v2 != null) {
          val json = pm.getResourcesForApplication(info).getString(v2)
          return@runCatching parseV2(info.packageName, info.nativeLibraryDir, json)
        }
        if (!meta.getBoolean("fclPlugin", false) && !meta.getBoolean("zalithRendererPlugin", false)) return@runCatching null
        parseLegacy(
          info.packageName, info.nativeLibraryDir, meta.getString("renderer") ?: return@runCatching null,
          meta.getString("des") ?: return@runCatching null, meta.getString("pojavEnv") ?: return@runCatching null,
          meta.getString("minMCVer"), meta.getString("maxMCVer"),
        )
      }.getOrNull()
    }
  }
}
