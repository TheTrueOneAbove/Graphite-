package app.ember.launcher.core.net

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

object Http {
  /** One client for the whole app: shared connection pool + HTTP/2 multiplexing keeps thousands of asset requests cheap. */
  fun client(userAgent: String): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .retryOnConnectionFailure(true)
    .addInterceptor { it.proceed(it.request().newBuilder().header("User-Agent", userAgent).build()) }
    .build()
}

/** Blocking GET returning the body text; callers run it on Dispatchers.IO. */
fun OkHttpClient.getString(url: String, headers: Map<String, String> = emptyMap()): String {
  val req = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
  newCall(req).execute().use { r ->
    if (!r.isSuccessful) throw IOException("HTTP ${r.code} for $url")
    return r.body?.string() ?: throw IOException("Empty response for $url")
  }
}
