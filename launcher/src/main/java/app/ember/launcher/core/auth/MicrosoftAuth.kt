package app.ember.launcher.core.auth

import app.ember.launcher.core.AppJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException

class AuthException(val kind: Kind, message: String) : Exception(message) {
  enum class Kind { NO_CLIENT_ID, DECLINED, EXPIRED, NO_XBOX_ACCOUNT, REGION_BANNED, CHILD_ACCOUNT, NOT_OWNED, APP_NOT_APPROVED, NETWORK, OTHER }
}

@Serializable
data class DeviceCode(
  @SerialName("device_code") val deviceCode: String,
  @SerialName("user_code") val userCode: String,
  @SerialName("verification_uri") val verificationUri: String,
  @SerialName("expires_in") val expiresIn: Int,
  val interval: Int = 5,
)

@Serializable
data class MsTokens(
  @SerialName("access_token") val accessToken: String,
  @SerialName("refresh_token") val refreshToken: String,
)

/**
 * Microsoft -> Xbox Live -> XSTS -> Minecraft services, using the OAuth device-code flow so no redirect URI or
 * WebView is needed. Play is gated on owning Minecraft: Java Edition; there is no offline/guest mode.
 */
class MicrosoftAuth(private val http: OkHttpClient, private val clientId: () -> String, private val now: () -> Long = System::currentTimeMillis) {

  private val scope = "XboxLive.signin offline_access"
  private val jsonType = "application/json".toMediaType()

  private fun requireClientId(): String = clientId().trim().ifEmpty {
    throw AuthException(AuthException.Kind.NO_CLIENT_ID, "No Microsoft client ID configured. Add one in Settings > Account.")
  }

  suspend fun startDeviceCode(): DeviceCode {
    val form = FormBody.Builder().add("client_id", requireClientId()).add("scope", scope).build()
    return AppJson.decodeFromString(DeviceCode.serializer(), post("https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode", form).second)
  }

  /** Polls until the user finishes (or refuses) the sign-in. Cancel the calling coroutine to abort. */
  suspend fun awaitDeviceCode(dc: DeviceCode): MsTokens {
    var interval = dc.interval.coerceAtLeast(1)
    repeat((dc.expiresIn / interval).coerceAtLeast(1)) {
      delay(interval * 1000L)
      val form = FormBody.Builder()
        .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
        .add("client_id", requireClientId()).add("device_code", dc.deviceCode).build()
      val (code, body) = post("https://login.microsoftonline.com/consumers/oauth2/v2.0/token", form, allowError = true)
      if (code == 200) return AppJson.decodeFromString(MsTokens.serializer(), body)
      when (AppJson.decodeFromString(JsonObject.serializer(), body)["error"].str()) {
        "authorization_pending" -> Unit
        "slow_down" -> interval += 5
        "authorization_declined" -> throw AuthException(AuthException.Kind.DECLINED, "Sign-in was declined.")
        "expired_token" -> throw AuthException(AuthException.Kind.EXPIRED, "The sign-in code expired. Try again.")
        else -> throw AuthException(AuthException.Kind.OTHER, "Microsoft sign-in failed: $body")
      }
    }
    throw AuthException(AuthException.Kind.EXPIRED, "The sign-in code expired. Try again.")
  }

  suspend fun refresh(account: Account): Account {
    val form = FormBody.Builder().add("grant_type", "refresh_token").add("client_id", requireClientId())
      .add("refresh_token", account.msRefreshToken).add("scope", scope).build()
    val tokens = AppJson.decodeFromString(MsTokens.serializer(), post("https://login.microsoftonline.com/consumers/oauth2/v2.0/token", form).second)
    return login(tokens)
  }

  /** Runs XBL -> XSTS -> Minecraft login, verifies ownership, and fetches the profile. */
  suspend fun login(ms: MsTokens): Account {
    val xbl = postJson(
      "https://user.auth.xboxlive.com/user/authenticate",
      buildJsonObject {
        put("Properties", buildJsonObject {
          put("AuthMethod", "RPS"); put("SiteName", "user.auth.xboxlive.com"); put("RpsTicket", "d=${ms.accessToken}")
        })
        put("RelyingParty", "http://auth.xboxlive.com"); put("TokenType", "JWT")
      }.toString(),
    ).let { AppJson.decodeFromString(XboxToken.serializer(), it) }

    val xsts = postJson(
      "https://xsts.auth.xboxlive.com/xsts/authorize",
      buildJsonObject {
        put("Properties", buildJsonObject {
          put("SandboxId", "RETAIL"); put("UserTokens", buildJsonArray { add(JsonPrimitive(xbl.token)) })
        })
        put("RelyingParty", "rp://api.minecraftservices.com/"); put("TokenType", "JWT")
      }.toString(),
      onError = ::xstsError,
    ).let { AppJson.decodeFromString(XboxToken.serializer(), it) }
    val uhs = xsts.displayClaims.xui.firstOrNull()?.uhs ?: throw AuthException(AuthException.Kind.OTHER, "Xbox response had no user hash.")

    val mc = postJson(
      "https://api.minecraftservices.com/authentication/login_with_xbox",
      buildJsonObject { put("identityToken", "XBL3.0 x=$uhs;${xsts.token}") }.toString(),
      onError = { code, _ ->
        if (code == 403) AuthException(AuthException.Kind.APP_NOT_APPROVED,
          "Minecraft services rejected this app registration. The Azure client ID must be approved by Mojang for Minecraft API access.")
        else null
      },
    ).let { AppJson.decodeFromString(McLogin.serializer(), it) }

    val auth = mapOf("Authorization" to "Bearer ${mc.accessToken}")
    val entitled = AppJson.decodeFromString(Entitlements.serializer(), get("https://api.minecraftservices.com/entitlements/mcstore", auth))
      .items.any { it.name == "product_minecraft" || it.name == "game_minecraft" }
    val (profileCode, profileBody) = getRaw("https://api.minecraftservices.com/minecraft/profile", auth)
    // A profile only exists for accounts that own the game, so it also covers Game Pass accounts whose entitlement list is empty.
    if (profileCode == 404 || (!entitled && profileCode != 200)) {
      throw AuthException(AuthException.Kind.NOT_OWNED, "This Microsoft account does not own Minecraft: Java Edition.")
    }
    if (profileCode != 200) throw AuthException(AuthException.Kind.OTHER, "Profile lookup failed (HTTP $profileCode).")
    val profile = AppJson.decodeFromString(Profile.serializer(), profileBody)

    return Account(
      uuid = profile.id,
      name = profile.name,
      msRefreshToken = ms.refreshToken,
      mcAccessToken = mc.accessToken,
      mcExpiresAtMs = now() + mc.expiresIn * 1000L,
      xuid = xsts.displayClaims.xui.firstOrNull()?.xid.orEmpty(),
      skinUrl = (profile.skins.firstOrNull { it.state == "ACTIVE" } ?: profile.skins.firstOrNull())?.url,
    )
  }

  private fun xstsError(code: Int, body: String): AuthException? {
    if (code != 401) return null
    return when (runCatching { AppJson.decodeFromString(JsonObject.serializer(), body)["XErr"].str() }.getOrNull()) {
      "2148916233" -> AuthException(AuthException.Kind.NO_XBOX_ACCOUNT, "This Microsoft account has no Xbox profile. Create one at xbox.com, then retry.")
      "2148916235" -> AuthException(AuthException.Kind.REGION_BANNED, "Xbox Live is not available in this account's region.")
      "2148916236", "2148916237", "2148916238" -> AuthException(AuthException.Kind.CHILD_ACCOUNT, "This is a child account. Add it to a Microsoft family group, then retry.")
      else -> null
    }
  }

  // -- tiny HTTP helpers: every call runs on IO and maps transport failures to AuthException(NETWORK)

  private suspend fun post(url: String, form: FormBody, allowError: Boolean = false): Pair<Int, String> =
    exec(Request.Builder().url(url).post(form).build()).let { (c, b) ->
      if (c != 200 && !allowError) throw AuthException(AuthException.Kind.OTHER, "HTTP $c from $url: ${b.take(200)}")
      c to b
    }

  private suspend fun postJson(url: String, json: String, onError: (Int, String) -> AuthException? = { _, _ -> null }): String {
    val req = Request.Builder().url(url).header("Accept", "application/json")
      .post(json.toRequestBody(jsonType)).build()
    val (c, b) = exec(req)
    if (c == 200) return b
    throw onError(c, b) ?: AuthException(AuthException.Kind.OTHER, "HTTP $c from $url")
  }

  private suspend fun get(url: String, headers: Map<String, String>): String {
    val (c, b) = getRaw(url, headers)
    if (c != 200) throw AuthException(AuthException.Kind.OTHER, "HTTP $c from $url")
    return b
  }

  private suspend fun getRaw(url: String, headers: Map<String, String>): Pair<Int, String> =
    exec(Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build())

  private suspend fun exec(req: Request): Pair<Int, String> = withContext(Dispatchers.IO) {
    try {
      http.newCall(req).execute().use { r: Response -> r.code to (r.body?.string().orEmpty()) }
    } catch (e: IOException) {
      throw AuthException(AuthException.Kind.NETWORK, "Network error: ${e.message}")
    }
  }

  private fun kotlinx.serialization.json.JsonElement?.str(): String? = (this as? JsonPrimitive)?.content

  // -- wire formats
  @Serializable private data class XboxToken(@SerialName("Token") val token: String, @SerialName("DisplayClaims") val displayClaims: Claims) {
    @Serializable data class Claims(val xui: List<Xui> = emptyList())
    @Serializable data class Xui(val uhs: String = "", val xid: String? = null)
  }
  @Serializable private data class McLogin(@SerialName("access_token") val accessToken: String, @SerialName("expires_in") val expiresIn: Long = 86400)
  @Serializable private data class Entitlements(val items: List<Item> = emptyList()) { @Serializable data class Item(val name: String = "") }
  @Serializable private data class Profile(val id: String, val name: String, val skins: List<Skin> = emptyList()) {
    @Serializable data class Skin(val url: String = "", val state: String = "")
  }
}
