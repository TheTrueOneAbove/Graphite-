package app.ember.launcher

import android.app.Application
import android.content.Context
import app.ember.launcher.core.LauncherDirs
import app.ember.launcher.core.auth.AccountStore
import app.ember.launcher.core.auth.KeystoreCodec
import app.ember.launcher.core.auth.MicrosoftAuth
import app.ember.launcher.core.controls.ControlStore
import app.ember.launcher.core.instance.InstanceStore
import app.ember.launcher.core.loader.LoaderService
import app.ember.launcher.core.mods.ModIndex
import app.ember.launcher.core.mods.ModrinthService
import app.ember.launcher.core.mojang.VersionService
import app.ember.launcher.core.net.Downloader
import app.ember.launcher.core.net.Http
import app.ember.launcher.core.runtime.DeviceCaps
import app.ember.launcher.core.runtime.LaunchPlanner
import java.io.File

class LauncherApp : Application() {
  val container by lazy { AppContainer(this) }

  override fun onCreate() {
    super.onCreate()
    CrashReporter.install(this)
  }
}

/** Hand-wired dependencies: small enough that a DI framework would only add startup cost. */
class AppContainer(val context: Context) {
  val settings = Settings(context)
  val dirs = LauncherDirs(
    root = File(context.getExternalFilesDir(null) ?: context.filesDir, "ember"),
    runtimes = File(context.filesDir, "runtimes"),
  )
  val http = Http.client("EmberLauncher/${BuildConfig.VERSION_NAME}")
  val downloader get() = Downloader(http, concurrency = settings.downloadThreads.flow.value)
  val versions get() = VersionService(http, dirs, downloader)
  val loaders = LoaderService(http, dirs)
  val modrinth = ModrinthService(http)
  fun modIndex(gameDir: File) = ModIndex(File(gameDir, "ember-mods.json"))
  val instances = InstanceStore(dirs)
  val accounts = AccountStore(File(context.filesDir, "accounts.bin"), KeystoreCodec())
  val auth = MicrosoftAuth(http, clientId = {
    settings.clientId.flow.value.ifBlank { BuildConfig.MS_CLIENT_ID.takeUnless { it == "YOUR_MS_CLIENT_ID" }.orEmpty() }
  })
  val planner = LaunchPlanner(dirs, BuildConfig.VERSION_NAME)
  val controls = ControlStore(File(context.filesDir, "controls/default.json"))
  val caps by lazy { DeviceCaps.read(context) }
}
