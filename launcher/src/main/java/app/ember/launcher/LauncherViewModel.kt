package app.ember.launcher

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.ember.launcher.core.auth.Account
import app.ember.launcher.core.auth.AuthException
import app.ember.launcher.core.auth.DeviceCode
import app.ember.launcher.core.files.Category
import app.ember.launcher.core.files.InstanceFiles
import app.ember.launcher.core.instance.Instance
import app.ember.launcher.core.loader.LoaderType
import app.ember.launcher.core.mojang.VersionManifest
import app.ember.launcher.core.mojang.VersionRef
import app.ember.launcher.core.runtime.Availability
import app.ember.launcher.core.runtime.EngineLocator
import app.ember.launcher.core.runtime.MobileGluesConfig
import app.ember.launcher.core.runtime.Readiness
import app.ember.launcher.core.runtime.Renderer
import app.ember.launcher.core.runtime.RendererPlugins
import app.ember.launcher.core.runtime.Renderers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface Async<out T> {
  data object Loading : Async<Nothing>
  data class Ready<T>(val value: T) : Async<T>
  data class Error(val message: String) : Async<Nothing>
}

sealed interface SignInState {
  data object Idle : SignInState
  data class Code(val code: DeviceCode) : SignInState
  data object Working : SignInState
  data class Failed(val message: String) : SignInState
}

sealed interface LaunchState {
  data object Idle : LaunchState
  data class Preparing(val label: String, val progress: Float?) : LaunchState
  /** Everything is downloaded and planned, but the native pieces needed to actually start Java are missing. */
  data class Blocked(val title: String, val detail: String) : LaunchState
  data class Failed(val message: String) : LaunchState
}

class LauncherViewModel(app: Application) : AndroidViewModel(app) {
  private val c = (app as LauncherApp).container
  val settings = c.settings
  val caps = c.caps

  val accounts = MutableStateFlow(c.accounts.load())
  val instances = MutableStateFlow(c.instances.list())
  val renderers = MutableStateFlow(Renderers.all(emptyList()))
  val manifest = MutableStateFlow<Async<VersionManifest>>(Async.Loading)
  val signIn = MutableStateFlow<SignInState>(SignInState.Idle)
  val launchState = MutableStateFlow<LaunchState>(LaunchState.Idle)
  val log = MutableStateFlow<List<String>>(emptyList())

  val activeAccount: StateFlow<Account?> = combine(accounts, settings.activeAccount.flow) { list, id ->
    list.firstOrNull { it.uuid == id } ?: list.firstOrNull()
  }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

  val selectedInstance: StateFlow<Instance?> = combine(instances, settings.selectedInstance.flow) { list, id ->
    list.firstOrNull { it.id == id } ?: list.firstOrNull()
  }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

  private var signInJob: Job? = null
  private var launchJob: Job? = null

  init { refreshManifest(); refreshRenderers() }

  fun dirsGameDir(i: Instance): File = c.dirs.gameDir(i.id)
  fun controlStore() = c.controls
  fun runtimeInstalled(major: Int) = app.ember.launcher.core.runtime.JavaRuntimes.isInstalled(c.dirs, major)
  fun deviceRamMb(): Long = ActivityManager.MemoryInfo().also { (getApplication<Application>().getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it) }.totalMem / (1024 * 1024)
  fun availability(r: Renderer): Availability = Renderers.availability(r, caps)

  // ---- catalogue

  fun refreshManifest() {
    manifest.value = Async.Loading
    viewModelScope.launch {
      manifest.value = try { Async.Ready(c.versions.manifest()) } catch (e: Exception) { Async.Error(e.message ?: "Could not load versions") }
    }
  }

  fun refreshRenderers() {
    viewModelScope.launch(Dispatchers.IO) { renderers.value = Renderers.all(runCatching { RendererPlugins.discover(getApplication()) }.getOrDefault(emptyList())) }
  }

  suspend fun loaderVersions(type: LoaderType, mc: String): List<String> = runCatching { c.loaders.versions(type, mc) }.getOrDefault(emptyList())

  // ---- accounts

  fun startSignIn() {
    signInJob?.cancel()
    signInJob = viewModelScope.launch {
      try {
        val dc = c.auth.startDeviceCode()
        signIn.value = SignInState.Code(dc)
        val tokens = c.auth.awaitDeviceCode(dc)
        signIn.value = SignInState.Working
        val acc = c.auth.login(tokens)
        saveAccounts(accounts.value.filterNot { it.uuid == acc.uuid } + acc)
        settings.activeAccount.set(acc.uuid)
        signIn.value = SignInState.Idle
      } catch (e: CancellationException) { signIn.value = SignInState.Idle; throw e
      } catch (e: AuthException) { signIn.value = SignInState.Failed(e.message ?: "Sign-in failed")
      } catch (e: Exception) { signIn.value = SignInState.Failed(e.message ?: "Sign-in failed") }
    }
  }

  fun cancelSignIn() { signInJob?.cancel(); signIn.value = SignInState.Idle }

  fun signOut(uuid: String) = saveAccounts(accounts.value.filterNot { it.uuid == uuid })

  private fun saveAccounts(list: List<Account>) {
    accounts.value = list
    viewModelScope.launch(Dispatchers.IO) { c.accounts.save(list) }
  }

  private suspend fun freshAccount(a: Account): Account {
    if (a.hasFreshToken()) return a
    val fresh = c.auth.refresh(a)
    saveAccounts(accounts.value.map { if (it.uuid == a.uuid) fresh else it })
    return fresh
  }

  // ---- instances

  fun select(id: String) = settings.selectedInstance.set(id)

  suspend fun createInstance(ref: VersionRef, name: String, loader: LoaderType, loaderVersion: String?): Instance {
    val versionId = if (loader == LoaderType.NONE || loaderVersion == null) ref.id else c.loaders.install(loader, ref.id, loaderVersion)
    val inst = Instance(name = name.ifBlank { ref.id }, mcVersion = ref.id, loader = loader, loaderVersion = loaderVersion, versionId = versionId)
    withContext(Dispatchers.IO) { c.instances.save(inst) }
    instances.value = c.instances.list(); select(inst.id)
    return inst
  }

  fun update(i: Instance) = viewModelScope.launch(Dispatchers.IO) { c.instances.save(i); instances.update { l -> l.map { if (it.id == i.id) i else it } } }

  fun duplicate(i: Instance) = viewModelScope.launch(Dispatchers.IO) { c.instances.duplicate(i); instances.value = c.instances.list() }

  fun delete(i: Instance) = viewModelScope.launch(Dispatchers.IO) { c.instances.delete(i.id); instances.value = c.instances.list() }

  fun importFiles(i: Instance, cat: Category, uris: List<Uri>, done: () -> Unit) {
    viewModelScope.launch(Dispatchers.IO) {
      val cr = getApplication<Application>().contentResolver
      uris.forEach { u ->
        val name = cr.query(u, null, null, null, null)?.use { q -> if (q.moveToFirst()) q.getString(q.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null } ?: "import"
        cr.openInputStream(u)?.let { InstanceFiles.import(c.dirs.gameDir(i.id), cat, name, it) }
      }
      withContext(Dispatchers.Main) { done() }
    }
  }

  // ---- launching

  private fun say(line: String) = log.update { (it + line).takeLast(300) }

  fun cancelLaunch() { launchJob?.cancel(); launchState.value = LaunchState.Idle }

  fun launch() {
    if (launchJob?.isActive == true) return
    val inst = selectedInstance.value ?: return run { launchState.value = LaunchState.Failed("Create an instance first (Download tab).") }
    val acct = activeAccount.value ?: return run { launchState.value = LaunchState.Failed("Sign in with a Microsoft account that owns Minecraft: Java Edition.") }
    launchJob = viewModelScope.launch {
      try {
        say("Launching ${inst.name} (${inst.versionId})")
        launchState.value = LaunchState.Preparing("Checking account", null)
        val account = freshAccount(acct)

        val renderer = Renderers.byId(inst.rendererId, renderers.value)
        when (val a = availability(renderer)) {
          is Availability.Missing -> return@launch fail(a.reason)
          is Availability.Unsupported -> return@launch fail("${renderer.name}: ${a.reason}")
          Availability.Ready -> Unit
        }

        val installed = c.versions.install(inst.versionId, c.dirs.gameDir(inst.id)) { p ->
          launchState.value = LaunchState.Preparing("Downloading game files  ${p.filesDone}/${p.filesTotal}", p.fraction)
        }
        launchState.value = LaunchState.Preparing("Preparing launch", null)
        val rendererEnv = if (renderer.id == Renderers.MOBILEGLUES_ID) withContext(Dispatchers.IO) {
          MobileGluesConfig.write(File(getApplication<Application>().filesDir, "mobileglues"), inst)
        } else emptyMap()
        val plan = c.planner.plan(inst, installed, account, renderer, rendererEnv, deviceRamMb = deviceRamMb())
        say("Java ${plan.javaMajor} · ${renderer.name} · ${plan.jvmArgs.first { it.startsWith("-Xmx") }}")
        say(plan.redacted())

        when (val r = EngineLocator.readiness(c.dirs, plan)) {
          Readiness.Ready -> launchState.value = LaunchState.Idle // unreachable until an engine exists
          is Readiness.MissingRuntime -> launchState.value = LaunchState.Blocked("Java ${r.major} runtime not installed", "Game files are ready. Install a Java ${r.major} runtime pack to start the game.")
          Readiness.MissingEngine -> launchState.value = LaunchState.Blocked(
            "Game files ready — native engine missing",
            "Everything is downloaded and the launch command is built (see Console). This build has no native JVM/GLFW bridge, so the game cannot start yet.",
          )
        }
      } catch (e: CancellationException) { throw e
      } catch (e: Exception) { fail(e.message ?: e.javaClass.simpleName) }
    }
  }

  private fun fail(msg: String) { say("Error: $msg"); launchState.value = LaunchState.Failed(msg) }

  fun dismissLaunch() { if (launchJob?.isActive != true) launchState.value = LaunchState.Idle }
}
