package app.ember.launcher.core.engine

import app.ember.launcher.core.runtime.LaunchPlan
import app.ember.launcher.core.runtime.Renderer
import java.io.File

object GameSpecs {
  /** Turns a launch plan into what the game process needs. Renderer plugins keep their libraries in their own app. */
  fun from(plan: LaunchPlan, renderer: Renderer, title: String, javaHome: File, queuedInput: Boolean): GameSpec {
    val dir = renderer.libDir
    fun abs(lib: String) = if (dir != null && !lib.startsWith("/")) "$dir/$lib" else lib
    return GameSpec(
      title = title, javaHome = javaHome.path, javaMajor = plan.javaMajor, gameDir = plan.workDir.path,
      jvmArgs = plan.jvmArgs, mainClass = plan.mainClass, gameArgs = plan.gameArgs, env = plan.env,
      glLib = abs(renderer.glLib), secrets = plan.secrets,
      preload = renderer.dlopen.map(::abs), extraLibDirs = listOfNotNull(dir), queuedInput = queuedInput,
    )
  }
}
