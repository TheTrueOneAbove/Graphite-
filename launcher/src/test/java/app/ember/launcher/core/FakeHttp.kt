package app.ember.launcher.core

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.security.MessageDigest

/** In-memory HTTP: routes match on a URL substring, first match wins. No sockets, so tests are fast and offline. */
class FakeHttp {
  class Reply(val code: Int = 200, val body: ByteArray = ByteArray(0))
  private class Route(val match: String, val handler: (Request, String) -> Reply)
  private val routes = mutableListOf<Route>()
  val requests = mutableListOf<Pair<String, String>>() // url to request body

  fun on(match: String, code: Int = 200, body: String = ""): FakeHttp = on(match) { _, _ -> Reply(code, body.toByteArray()) }
  fun on(match: String, handler: (Request, String) -> Reply): FakeHttp = apply { routes += Route(match, handler) }
  fun bytes(match: String, data: ByteArray): FakeHttp = on(match) { _, _ -> Reply(200, data) }

  fun client(): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
    val req = chain.request()
    val sent = Buffer().also { b -> req.body?.writeTo(b) }.readUtf8()
    requests += req.url.toString() to sent
    val reply = routes.firstOrNull { req.url.toString().contains(it.match) }?.handler?.invoke(req, sent) ?: Reply(404)
    Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(reply.code).message("fake")
      .body(reply.body.toResponseBody("application/json".toMediaType())).build()
  }.build()
}

fun sha1(b: ByteArray): String = MessageDigest.getInstance("SHA-1").digest(b).joinToString("") { "%02x".format(it) }
