package app.ember.launcher.engine

import android.app.AlertDialog
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.ember.launcher.core.controls.ControlStore
import app.ember.launcher.core.engine.Glfw
import app.ember.launcher.core.engine.GameSpec
import net.kdt.pojavlaunch.Logger
import net.kdt.pojavlaunch.utils.JREUtils
import org.lwjgl.glfw.CallbackBridge
import java.io.File
import kotlin.concurrent.thread

/**
 * Runs in its own process (`:game`): the JVM lives inside this process and ends it when the game exits, which is the only
 * way to get a clean slate for the next launch. The activity owns the surface the game renders to and the touch controls.
 */
class GameActivity : ComponentActivity(), SurfaceHolder.Callback {

  private lateinit var spec: GameSpec
  private lateinit var surface: SurfaceView
  private lateinit var input: GameInputView
  private var started = false
  private val grabListener = CallbackBridge.GrabListener { grabbing -> runOnUiThread { if (::input.isInitialized) input.grabbed = grabbing } }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // Always consume the request: it holds the access token. A JVM that is already running cannot be restarted in this
    // process, so a second Play while it runs just brings the running game back.
    val fresh = EngineFiles.takeSpec(this)
    if (!jvmStarted.get() && fresh != null) held = fresh
    spec = held ?: run { finish(); return }

    goImmersive()
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    CallbackBridge.appContext = applicationContext // first touch of the bridge classes: this loads libpojavexec.so
    if (!logReady) {
      val log = EngineFiles.logFile(this).also { it.parentFile?.mkdirs(); it.writeText("") } // Logger.begin() needs the file to exist
      Logger.begin(log.path)
      logReady = true
    }

    surface = SurfaceView(this).also { it.holder.addCallback(this) }
    input = GameInputView(this, ControlStore(File(filesDir, "controls/default.json")).load(), ::openMenu)
    setContentView(FrameLayout(this).apply {
      setBackgroundColor(0xFF000000.toInt())
      addView(surface, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
      addView(input, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
      addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ -> applySize(r - l, b - t) }
    })
    CallbackBridge.addGrabListener(grabListener)
    // Back (button or gesture) is the pause menu, as Escape is on a keyboard.
    onBackPressedDispatcher.addCallback(this) { BridgeSink.key(Glfw.KEY_ESCAPE, true); BridgeSink.key(Glfw.KEY_ESCAPE, false) }
  }

  override fun onDestroy() {
    CallbackBridge.removeGrabListener(grabListener)
    super.onDestroy()
  }

  override fun onPause() {
    if (::input.isInitialized) input.releaseAll() // a key held while the app is switched away would stay down in the game
    super.onPause()
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (hasFocus) { goImmersive(); if (::input.isInitialized) input.requestFocus() } // hardware keys go to the focused view
  }

  override fun onConfigurationChanged(newConfig: Configuration) {
    super.onConfigurationChanged(newConfig)
    goImmersive()
  }

  private fun goImmersive() {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      window.attributes = window.attributes.also { it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
    }
    WindowInsetsControllerCompat(window, window.decorView).apply {
      systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      hide(WindowInsetsCompat.Type.systemBars())
    }
  }

  // ---- size and surface

  /** The game renders at the view's pixel size, rounded down to even numbers (odd sizes upset GL and the mouse maths). */
  private fun applySize(viewW: Int, viewH: Int) {
    val w = viewW and 1.inv(); val h = viewH and 1.inv()
    if (w < 2 || h < 2) return
    CallbackBridge.physicalWidth = viewW; CallbackBridge.physicalHeight = viewH
    CallbackBridge.windowWidth = w; CallbackBridge.windowHeight = h
    surface.holder.setFixedSize(w, h)
    CallbackBridge.sendUpdateWindowSize(w, h)
  }

  override fun surfaceCreated(holder: SurfaceHolder) {
    JREUtils.setupBridgeWindow(holder.surface)
    if (started) return // returning from the background: only the surface changed, the game keeps running
    started = true
    if (!jvmStarted.compareAndSet(false, true)) return // the activity was recreated; the JVM is already up
    if (CallbackBridge.windowWidth < 2) applySize(surface.width, surface.height)
    CallbackBridge.nativeSetUseInputStackQueue(spec.queuedInput)
    val w = CallbackBridge.windowWidth; val h = CallbackBridge.windowHeight
    thread(name = "JVM Main thread") { runGame(w, h) }
  }

  override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
  override fun surfaceDestroyed(holder: SurfaceHolder) = Unit

  private fun runGame(w: Int, h: Int) {
    var code = -1
    var note: String? = null
    try {
      code = GameSession.run(application, spec, EngineFiles.paths(this, w, h))
    } catch (t: Throwable) {
      GameSession.log("Could not start the game: ${t.message}")
      note = t.message ?: t.javaClass.simpleName
    }
    // Normally unreachable: the JVM ends the process from its exit hook. This covers a JVM that returns instead.
    if (code != 0) GameExit.show(applicationContext, code, false, note)
    Process.killProcess(Process.myPid())
  }

  // ---- input

  private fun openMenu() {
    val items = arrayOf(
      "On-screen keyboard",
      if (input.controlsVisible) "Hide controls" else "Show controls",
      "Force close game",
    )
    AlertDialog.Builder(this)
      .setTitle(spec.title)
      .setItems(items) { _, which ->
        when (which) {
          0 -> input.toggleKeyboard()
          1 -> input.controlsVisible = !input.controlsVisible
          2 -> confirmClose()
        }
      }
      .setOnDismissListener { goImmersive() }
      .show()
  }

  private fun confirmClose() {
    AlertDialog.Builder(this)
      .setMessage("Force close the game? Anything not saved in your world will be lost. Use Save and Quit from the pause menu to leave safely.")
      .setPositiveButton("Force close") { _, _ -> Process.killProcess(Process.myPid()) }
      .setNegativeButton("Cancel", null)
      .setOnDismissListener { goImmersive() }
      .show()
  }

  private companion object {
    /** Survives the activity being recreated; a new game launch starts a new process, which resets these. */
    @Volatile var held: GameSpec? = null
    @Volatile var logReady = false
    val jvmStarted = java.util.concurrent.atomic.AtomicBoolean(false)
  }
}
