package app.ember.launcher

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow

/** A preference that is both a StateFlow for the UI and persisted on every change. */
class Pref<T>(
  private val sp: SharedPreferences, private val key: String, default: T,
  private val read: SharedPreferences.(String, T) -> T,
  private val write: SharedPreferences.Editor.(String, T) -> Unit,
) {
  val flow = MutableStateFlow(sp.read(key, default))
  fun set(v: T) { flow.value = v; sp.edit().apply { write(key, v) }.apply() }
}

class Settings(ctx: Context) {
  private val sp = ctx.getSharedPreferences("ember", Context.MODE_PRIVATE)
  private fun str(k: String, d: String) = Pref(sp, k, d, { a, b -> getString(a, b) ?: b }, { a, b -> putString(a, b) })
  private fun int(k: String, d: Int) = Pref(sp, k, d, { a, b -> getInt(a, b) }, { a, b -> putInt(a, b) })
  private fun bool(k: String, d: Boolean) = Pref(sp, k, d, { a, b -> getBoolean(a, b) }, { a, b -> putBoolean(a, b) })

  /** 0 = follow system, 1 = light, 2 = dark. */
  val themeMode = int("theme_mode", 0)
  val dynamicColor = bool("dynamic_color", true)
  val seedColor = int("seed_color", 0xFFFF7043.toInt())
  val amoled = bool("amoled", false)
  val activeAccount = str("active_account", "")
  val selectedInstance = str("selected_instance", "")
  val clientId = str("ms_client_id", "")
  val downloadThreads = int("download_threads", 8)
  /** Version of the legal terms the user accepted (0 = never). See [app.ember.launcher.core.Terms.VERSION]. */
  val termsAccepted = int("terms_version", 0)
}
