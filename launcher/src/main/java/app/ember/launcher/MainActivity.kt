package app.ember.launcher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import app.ember.launcher.ui.EmberApp

class MainActivity : ComponentActivity() {
  private val vm: LauncherViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    enableEdgeToEdge()
    super.onCreate(savedInstanceState)
    setContent { EmberApp(vm) }
    if (savedInstanceState == null) handle(intent)
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    handle(intent)
  }

  /** A pinned shortcut selects its instance and starts the launch pipeline. */
  private fun handle(i: Intent?) {
    if (i?.action != ACTION_LAUNCH) return
    i.getStringExtra(EXTRA_INSTANCE)?.let { vm.select(it); vm.launch() }
    i.action = null // don't relaunch on rotation / re-delivery
  }

  companion object {
    const val ACTION_LAUNCH = "app.ember.launcher.LAUNCH"
    const val EXTRA_INSTANCE = "instance"
  }
}
