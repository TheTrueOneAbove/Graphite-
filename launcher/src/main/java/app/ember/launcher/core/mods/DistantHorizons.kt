package app.ember.launcher.core.mods

import app.ember.launcher.core.instance.GcPreset
import app.ember.launcher.core.instance.Instance
import app.ember.launcher.core.loader.LoaderType
import app.ember.launcher.core.runtime.Availability
import app.ember.launcher.core.runtime.Backend
import app.ember.launcher.core.runtime.Renderer
import kotlin.math.min

/**
 * What Distant Horizons needs, as published by the mod (Modrinth page, wiki FAQ and 3.2.0-b changelog, Dec 2026):
 * Fabric/Forge/NeoForge, OpenGL 3.3+ ("Increase the minimum required OpenGL version 3.2 -> 3.3"), and plenty of heap
 * (FAQ: 6-8 GB on 4-8 core CPUs). Shaders only work with DH-aware packs on Iris 1.7+.
 */
object DistantHorizons {
  const val PROJECT = "distanthorizons"
  const val MIN_GL = 33
  const val RECOMMENDED_MEMORY_MB = 6144
  private const val WARN_MEMORY_MB = 4096

  enum class Level { OK, INFO, WARN, BLOCK }
  data class Note(val level: Level, val text: String)

  fun check(inst: Instance, renderer: Renderer, deviceRamMb: Long): List<Note> = buildList {
    when (inst.loader) {
      LoaderType.FABRIC -> add(Note(Level.OK, "Fabric is supported."))
      LoaderType.QUILT -> add(Note(Level.WARN, "Quilt runs the Fabric build, but Distant Horizons only lists Fabric, Forge and NeoForge as supported."))
      LoaderType.NONE -> add(Note(Level.BLOCK, "Needs a mod loader. Create this instance with Fabric."))
    }
    val gl = renderer.glVersion
    when {
      gl == null -> add(Note(Level.WARN, "${renderer.name}: OpenGL level unknown. Distant Horizons needs OpenGL 3.3 or newer."))
      gl < MIN_GL -> add(Note(Level.BLOCK, "${renderer.name} only reports OpenGL ${gl / 10}.${gl % 10}; Distant Horizons needs 3.3. Switch to MobileGlues or Zink."))
      // Zink's level is forced with a Mesa override, so what the GPU driver really supports can be lower.
      renderer.backend == Backend.VULKAN -> add(Note(Level.WARN, "${renderer.name} reports OpenGL ${gl / 10}.${gl % 10} through a Mesa override; real support depends on this device's Vulkan driver."))
      else -> add(Note(Level.OK, "${renderer.name} reports OpenGL ${gl / 10}.${gl % 10}."))
    }
    val usable = usableMemoryMb(deviceRamMb)
    when {
      inst.memoryMb < WARN_MEMORY_MB -> add(Note(Level.WARN, "${inst.memoryMb / 1024f} GB allocated; Distant Horizons works best with ${RECOMMENDED_MEMORY_MB / 1024} GB or more."))
      else -> add(Note(Level.OK, "${"%.1f".format(inst.memoryMb / 1024f)} GB allocated."))
    }
    if (usable < WARN_MEMORY_MB) add(Note(Level.WARN, "This device can give the game about ${"%.1f".format(usable / 1024f)} GB; keep Distant Horizons' render distance low."))
    add(Note(Level.INFO, "Shader packs only work with packs made for Distant Horizons, on Iris 1.7 or newer."))
  }

  /** The launcher never hands the game more than three quarters of the device's RAM. */
  fun usableMemoryMb(deviceRamMb: Long): Int = ((deviceRamMb * 3 / 4) / 256 * 256).toInt()

  /** Settings that clear every fixable warning: enough heap, a G1 collector, and a renderer with OpenGL 3.3+. */
  fun recommend(inst: Instance, renderers: List<Pair<Renderer, Availability>>, deviceRamMb: Long): Instance {
    val usable = usableMemoryMb(deviceRamMb)
    val memory = maxOf(inst.memoryMb, min(RECOMMENDED_MEMORY_MB, usable))
    val current = renderers.firstOrNull { it.first.id == inst.rendererId }?.first
    val fine = current?.glVersion?.let { it >= MIN_GL } == true
    val ready = renderers.filter { it.second == Availability.Ready && (it.first.glVersion ?: 0) >= MIN_GL }.map { it.first }
    // MobileGlues first: it translates to GLES and is lighter on battery than a full Vulkan stack.
    val pick = if (fine) current else ready.firstOrNull { it.id == "mobileglues" } ?: ready.firstOrNull()
    return inst.copy(
      memoryMb = memory,
      gc = if (inst.gc == GcPreset.SERIAL) GcPreset.G1 else inst.gc,
      rendererId = pick?.id ?: inst.rendererId,
    )
  }

  /** True when the notes leave nothing that would stop the mod from running. */
  fun ok(notes: List<Note>) = notes.none { it.level == Level.BLOCK }
}
