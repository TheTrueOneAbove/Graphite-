package app.ember.launcher

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.ember.launcher.core.Terms
import app.ember.launcher.core.auth.Account
import app.ember.launcher.core.auth.AuthException
import app.ember.launcher.core.auth.DeviceCode
import app.ember.launcher.core.files.Category
import app.ember.launcher.core.files.InstanceFiles
import app.ember.launcher.core.instance.Instance
import app.ember.launcher.core.loader.LoaderType
import app.ember.launcher.core.mojang.VersionManifest
import app.ember.launcher.core.mojang.VersionRef
import app.ember.launcher.core.engine.GameSpecs
import app.ember.launcher.core.engine.RuntimeInstaller
import app.ember.launcher.core.engine.RuntimeSource
import app.ember.launcher.core.net.DownloadTask
import app.ember.launcher.core.runtime.Availability
import app.ember.launcher.core.runtime.JavaRuntimes
import app.ember.launcher.engine.EngineFiles
import app.ember.launcher.engine.GameActivity
import app.ember.launcher.core.runtime.EngineLocator
import app.ember.launcher.core.runtime.MobileGluesConfig
import app.ember.launcher.core.runtime.Readiness
import app.ember.launcher.core.runtime.Renderer
import app.ember.launcher.core.runtime.RendererPlugins
import app.ember.launcher.core.runtime.Renderers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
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
import java.io.IOException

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
  /** Everything is downloaded and planned, but something needed to actually start Java is missing. */
  data class Blocked(val title: String, val detail: String, val opensSettings: Boolean = false) : LaunchState
  data class Failed(val message: String) : LaunchState
}

sealed interface RuntimeState {
  data object Idle : RuntimeState
  data class Working(val label: String, val progress: Float?) : RuntimeState
  /** [sha256] is of the downloaded file, shown so it can be checked against the release. */
  data class Done(val majors: List<Int>, val sha256: String) : RuntimeState
  data class Failed(val message: String) : RuntimeState
}

sealed interface DownloadState {
  data object Idle : DownloadState
  data class Working(val label: String, val progress: Float?) : DownloadState
  data class Done(val name: String) : DownloadState
  data class Failed(val message: String) : DownloadState
}

sealed interface ModInstallState {
  data object Idle : ModInstallState
  data class Working(val label: String, val progress: Float?) : ModInstallState
  data class Done(val message: String) : ModInstallState
  data class Failed(val message: String) : ModInstallState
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
  val download = MutableStateFlow<DownloadState>(DownloadState.Idle)
  val modInstall = MutableStateFlow<ModInstallState>(ModInstallState.Idle)
  val runtimeState = MutableStateFlow<RuntimeState>(RuntimeState.Idle)
  /** Java majors installed on this device, refreshed after every install. */
  val runtimes = MutableStateFlow(installedMajors())
  /** False when this build was made without the native bridge (see launcher/engine/fetch-binaries.sh). */
  val engineAvailable: Boolean = EngineFiles.available(app)
  /** Version ids whose files were fully downloaded (a marker file is written after every verified install). */
  val downloaded = MutableStateFlow(readDownloaded())

  val activeAccount: StateFlow<Account?> = combine(accounts, settings.activeAccount.flow) { list, id ->
    list.firstOrNull { it.uuid == id } ?: list.firstOrNull()
  }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

  val selectedInstance: StateFlow<Instance?> = combine(instances, settings.selectedInstance.flow) { list, id ->
    list.firstOrNull { it.id == id } ?: list.firstOrNull()
  }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

  private var signInJob: Job? = null
  private var downloadJob: Job? = null
  private var modJob: Job? = null
  private var launchJob: Job? = null
  private var runtimeJob: Job? = null

  // Nothing touches the network until the user has accepted the terms; acceptTerms() starts the first fetch.
  init { EngineFiles.clearStaleRequest(app); if (termsOk()) refreshManifest(); refreshRenderers() }

  fun dirsGameDir(i: Instance): File = c.dirs.gameDir(i.id)
  fun controlStore() = c.controls
  fun runtimeInstalled(major: Int) = JavaRuntimes.isInstalled(c.dirs, major)
  private fun installedMajors() = JavaRuntimes.KNOWN.filter { JavaRuntimes.isInstalled(c.dirs, it) }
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

  /** The EULA gate. Checked here as well as in the UI because a pinned shortcut calls [launch] without any screen. */
  private fun termsOk() = Terms.accepted(settings.termsAccepted.flow.value)

  fun acceptTerms() {
    settings.termsAccepted.set(Terms.VERSION)
    launchState.value = LaunchState.Idle // drop a "accept the terms first" failure left by a shortcut tapped before agreeing
    refreshManifest()
  }

  /** Withdrawing means the gate comes back, so stop anything that is still running under the old agreement. */
  fun withdrawTerms() {
    listOf(signInJob, downloadJob, modJob, launchJob).forEach { it?.cancel() }
    signIn.value = SignInState.Idle; launchState.value = LaunchState.Idle
    download.value = DownloadState.Idle; modInstall.value = ModInstallState.Idle
    settings.termsAccepted.set(0)
  }

  fun startSignIn() {
    if (!termsOk()) return run { signIn.value = SignInState.Failed(NEED_TERMS) }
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
      } catch (e: Throwable) { signIn.value = SignInState.Failed(e.message ?: e.javaClass.simpleName) }
    }
  }

  fun cancelSignIn() { signInJob?.cancel(); signIn.value = SignInState.Idle }

  fun signOut(uuid: String) = saveAccounts(accounts.value.filterNot { it.uuid == uuid })

  private fun saveAccounts(list: List<Account>) {
    accounts.value = list
    // The Keystore can fail on some devices. The account then lasts for this session instead of taking the app down.
    viewModelScope.launch(Dispatchers.IO + onError) { runCatching { c.accounts.save(list) }.onFailure { say("Could not store the account securely: ${it.message ?: it.javaClass.simpleName}") } }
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
    instances.value = withContext(Dispatchers.IO) { c.instances.save(inst); c.instances.list() }
    select(inst.id)
    return inst
  }

  fun update(i: Instance) = viewModelScope.launch(Dispatchers.IO + onError) { c.instances.save(i); instances.update { l -> l.map { if (it.id == i.id) i else it } } }

  fun duplicate(i: Instance) = viewModelScope.launch(Dispatchers.IO + onError) { c.instances.duplicate(i); instances.value = c.instances.list() }

  fun delete(i: Instance) = viewModelScope.launch(Dispatchers.IO + onError) { c.instances.delete(i.id); instances.value = c.instances.list() }

  fun importFiles(i: Instance, cat: Category, uris: List<Uri>, done: () -> Unit) {
    viewModelScope.launch(Dispatchers.IO + onError) {
      val cr = getApplication<Application>().contentResolver
      uris.forEach { u ->
        val name = cr.query(u, null, null, null, null)?.use { q -> if (q.moveToFirst()) q.getString(q.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null } ?: "import"
        cr.openInputStream(u)?.let { InstanceFiles.import(c.dirs.gameDir(i.id), cat, name, it) }
      }
      withContext(Dispatchers.Main) { done() }
    }
  }

  // ---- downloading game versions

  private fun readDownloaded(): Set<String> =
    c.dirs.versions.listFiles { f -> File(f, DONE_MARKER).isFile }.orEmpty().map { it.name }.toSet()

  private fun markDownloaded(vararg ids: String) {
    ids.forEach { id -> File(c.dirs.versionJson(id).parentFile!!, DONE_MARKER).apply { parentFile!!.mkdirs(); writeText("") } }
    downloaded.value = readDownloaded()
  }

  fun isDownloaded(i: Instance) = i.versionId in downloaded.value

  /** Creates the instance, then downloads the client, libraries and assets right away so Play starts instantly later. */
  fun downloadAndCreate(ref: VersionRef, name: String, loader: LoaderType, loaderVersion: String?) {
    if (downloadJob?.isActive == true) return
    if (!termsOk()) return run { download.value = DownloadState.Failed(NEED_TERMS) }
    // Game files are only fetched for someone whose account has been verified to own the game (accounts are saved only after that check).
    if (activeAccount.value == null) return run { download.value = DownloadState.Failed(NEED_ACCOUNT) }
    downloadJob = viewModelScope.launch {
      try {
        download.value = DownloadState.Working("Preparing ${ref.id}", null)
        val free = withContext(Dispatchers.IO) { c.dirs.root.apply { mkdirs() }.usableSpace }
        if (free < MIN_FREE_BYTES) throw java.io.IOException("Not enough free storage: ${free shr 20} MB free, about 1.5 GB needed.")
        val inst = createInstance(ref, name, loader, loaderVersion)
        c.versions.install(inst.versionId, c.dirs.gameDir(inst.id)) { p ->
          download.value = DownloadState.Working("${inst.name}: ${p.filesDone} of ${p.filesTotal} files", p.fraction)
        }
        withContext(Dispatchers.IO) { markDownloaded(inst.versionId, inst.mcVersion) }
        download.value = DownloadState.Done(inst.name)
      } catch (e: CancellationException) { download.value = DownloadState.Idle; throw e
      } catch (e: Throwable) { download.value = DownloadState.Failed(e.message ?: e.javaClass.simpleName) }
    }
  }

  fun cancelDownload() { downloadJob?.cancel() }
  fun dismissDownload() { if (downloadJob?.isActive != true) download.value = DownloadState.Idle }

  // ---- mods (Modrinth)

  suspend fun modPlan(project: String, i: Instance) = c.modrinth.plan(project, i.mcVersion, i.loader)
  suspend fun searchMods(query: String, i: Instance) = c.modrinth.search(query, i.mcVersion, i.loader)

  /** Project id -> installed jar name, for jars that are still on disk. */
  fun modsInstalled(i: Instance): Map<String, String> {
    val dir = c.dirs.gameDir(i.id)
    return c.modIndex(dir).installed(File(dir, "mods"))
  }

  fun installMod(i: Instance, project: String, onDone: () -> Unit) {
    if (modJob?.isActive == true) return
    if (!termsOk()) return run { modInstall.value = ModInstallState.Failed(NEED_TERMS) }
    modJob = viewModelScope.launch {
      try {
        modInstall.value = ModInstallState.Working("Finding a compatible build", null)
        val plan = c.modrinth.plan(project, i.mcVersion, i.loader)
          ?: throw java.io.IOException("No build for Minecraft ${i.mcVersion} on ${i.loader.label}.")
        val dir = c.dirs.gameDir(i.id)
        c.modrinth.install(plan, File(dir, "mods"), c.modIndex(dir), c.downloader) { p ->
          modInstall.value = ModInstallState.Working("Downloading ${plan.main.file.filename}", p.fraction)
        }
        val extra = plan.items.size - 1
        modInstall.value = ModInstallState.Done("Installed ${plan.main.file.filename}" + if (extra > 0) " and $extra required mod" + (if (extra > 1) "s" else "") else "")
        onDone()
      } catch (e: CancellationException) { modInstall.value = ModInstallState.Idle; throw e
      } catch (e: Throwable) { modInstall.value = ModInstallState.Failed(e.message ?: e.javaClass.simpleName) }
    }
  }

  fun dismissModInstall() { if (modJob?.isActive != true) modInstall.value = ModInstallState.Idle }

  // ---- launching

  private fun say(line: String) = log.update { (it + line).takeLast(300) }

  /** Last line of defence for background work nobody awaits: it ends up in the log instead of killing the app. */
  private val onError = CoroutineExceptionHandler { _, e -> say("Error: ${e.message ?: e.javaClass.simpleName}") }

  fun cancelLaunch() { launchJob?.cancel(); launchState.value = LaunchState.Idle }

  fun launch() {
    if (launchJob?.isActive == true) return
    if (!termsOk()) return run { launchState.value = LaunchState.Failed(NEED_TERMS) }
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
        withContext(Dispatchers.IO) { markDownloaded(inst.versionId, inst.mcVersion) }
        launchState.value = LaunchState.Preparing("Preparing launch", null)
        val rendererEnv = if (renderer.id == Renderers.MOBILEGLUES_ID) withContext(Dispatchers.IO) {
          MobileGluesConfig.write(File(getApplication<Application>().filesDir, "mobileglues"), inst)
        } else emptyMap()
        // The game window fills the screen, so ask for that size; the engine corrects it to the real surface.
        val dm = getApplication<Application>().resources.displayMetrics
        val sized = if (inst.width > 0 && inst.height > 0) inst
        else inst.copy(width = maxOf(dm.widthPixels, dm.heightPixels) and 1.inv(), height = minOf(dm.widthPixels, dm.heightPixels) and 1.inv())
        // `natives_directory` is where the JVM finds LWJGL's native libraries: the ones shipped inside this app.
        val nativesDir = File(getApplication<Application>().applicationInfo.nativeLibraryDir)
        val plan = c.planner.plan(sized, installed, account, renderer, rendererEnv, nativesDir = nativesDir, deviceRamMb = deviceRamMb())
        say("Java ${plan.javaMajor} · ${renderer.name} · ${plan.jvmArgs.first { it.startsWith("-Xmx") }}")
        say(plan.redacted())

        when (val r = EngineLocator.readiness(c.dirs, plan, engineAvailable)) {
          Readiness.Ready -> {
            val spec = GameSpecs.from(plan, renderer, "${inst.name} (${inst.versionId})", JavaRuntimes.dir(c.dirs, plan.javaMajor), queuedInput = installed.version.arguments != null)
            withContext(Dispatchers.IO) {
              EngineFiles.writeSpec(getApplication(), spec)
              c.instances.save(inst.copy(lastPlayedMs = System.currentTimeMillis()))
            }
            instances.value = withContext(Dispatchers.IO) { c.instances.list() }
            say("Starting the game")
            getApplication<Application>().startActivity(Intent(getApplication(), GameActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            launchState.value = LaunchState.Idle
          }
          is Readiness.MissingRuntime -> launchState.value = LaunchState.Blocked(
            "Java ${r.major} is not installed",
            "Game files are ready. Open Settings > Java runtimes and install them once (about 150 MB), then press Play again.",
            opensSettings = true,
          )
          Readiness.MissingEngine -> launchState.value = LaunchState.Blocked(
            "This build has no game engine",
            "The native bridge was not bundled. Run launcher/engine/fetch-binaries.sh and rebuild the app (see launcher/README.md).",
          )
        }
      } catch (e: CancellationException) { throw e
      } catch (e: Throwable) { fail(e.message ?: e.javaClass.simpleName) }
    }
  }

  // ---- Java runtimes

  /** Downloads PojavLauncher's release and installs the Java runtimes inside it. They are OpenJDK builds for Android. */
  fun installRuntimes() {
    if (!termsOk()) return run { runtimeState.value = RuntimeState.Failed(NEED_TERMS) }
    val app = getApplication<Application>()
    runtime {
      val apk = File(app.cacheDir, "runtime-source.apk")
      try {
        runtimeState.value = RuntimeState.Working("Downloading Java runtimes", 0f)
        c.downloader.downloadAll(listOf(DownloadTask(RuntimeSource.POJAV_APK_URL, apk, size = RuntimeSource.POJAV_APK_SIZE))) { p ->
          runtimeState.value = RuntimeState.Working("Downloading Java runtimes", p.fraction)
        }
        installRuntimesFrom(apk)
      } finally { apk.delete() }
    }
  }

  /** For runtimes obtained elsewhere: any PojavLauncher APK, picked with the system file picker. */
  fun importRuntimes(uri: Uri) = runtime {
    val app = getApplication<Application>()
    val apk = File(app.cacheDir, "runtime-import.apk")
    try {
      runtimeState.value = RuntimeState.Working("Reading the file", null)
      withContext(Dispatchers.IO) {
        (app.contentResolver.openInputStream(uri) ?: throw IOException("Could not open the file")).use { i -> apk.outputStream().use { o -> i.copyTo(o) } }
      }
      installRuntimesFrom(apk)
    } finally { apk.delete() }
  }

  private suspend fun installRuntimesFrom(apk: File) {
    runtimeState.value = RuntimeState.Working("Checking the file", null)
    val sha = withContext(Dispatchers.IO) { RuntimeInstaller.sha256(apk) }
    val pin = RuntimeSource.POJAV_APK_SHA256
    if (pin.isNotEmpty() && !pin.equals(sha, ignoreCase = true)) throw IOException("This is not the expected PojavLauncher release (SHA-256 $sha).")
    val unpack = File(getApplication<Application>().applicationInfo.nativeLibraryDir, "libunpack200.so").takeIf { it.isFile }
    val installed = withContext(Dispatchers.IO) {
      RuntimeInstaller(c.dirs, unpack200 = unpack).installFromApk(apk) { runtimeState.value = RuntimeState.Working(it, null) }
    }
    runtimes.value = installedMajors()
    say("Installed Java ${installed.map { it.major }.sorted().joinToString(", ")}")
    runtimeState.value = RuntimeState.Done(installed.map { it.major }.sorted(), sha)
  }

  private fun runtime(block: suspend () -> Unit) {
    if (runtimeJob?.isActive == true) return
    runtimeJob = viewModelScope.launch {
      try { block() } catch (e: CancellationException) { throw e
      } catch (e: Throwable) { say("Runtime install failed: ${e.message}"); runtimeState.value = RuntimeState.Failed(e.message ?: e.javaClass.simpleName) }
    }
  }

  fun dismissRuntime() { if (runtimeJob?.isActive != true) runtimeState.value = RuntimeState.Idle }

  private fun fail(msg: String) { say("Error: $msg"); launchState.value = LaunchState.Failed(msg) }

  fun dismissLaunch() { if (launchJob?.isActive != true) launchState.value = LaunchState.Idle }

  private companion object {
    const val DONE_MARKER = ".ember-complete"
    const val MIN_FREE_BYTES = 1_500_000_000L
    const val NEED_TERMS = "Accept the Minecraft EULA and the launcher terms first (Settings > Legal)."
    const val NEED_ACCOUNT = "Sign in with a Microsoft account that owns Minecraft: Java Edition before downloading the game."
  }
}
