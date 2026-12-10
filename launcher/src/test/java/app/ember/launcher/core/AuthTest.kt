package app.ember.launcher.core

import app.ember.launcher.core.auth.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AuthTest {
  @get:Rule val tmp = TemporaryFolder()

  private fun happy(http: FakeHttp, entitlements: String = """{"items":[{"name":"game_minecraft"}]}""", profileCode: Int = 200) = http.apply {
    on("user.auth.xboxlive.com", body = """{"Token":"XBL","DisplayClaims":{"xui":[{"uhs":"UHS"}]}}""")
    on("xsts.auth.xboxlive.com", body = """{"Token":"XSTS","DisplayClaims":{"xui":[{"uhs":"UHS","xid":"2535"}]}}""")
    on("login_with_xbox", body = """{"access_token":"MC","expires_in":86400}""")
    on("entitlements/mcstore", body = entitlements)
    on("minecraft/profile", code = profileCode, body = """{"id":"abc123","name":"Steve","skins":[{"url":"https://skin","state":"ACTIVE"}]}""")
  }

  private fun auth(http: FakeHttp, id: String = "cid") = MicrosoftAuth(http.client(), { id }, now = { 1_000 })

  @Test fun fullLoginProducesAccountAndSendsCorrectTokens() = runTest {
    val http = happy(FakeHttp())
    val acc = auth(http).login(MsTokens("MSA", "REFRESH"))
    assertEquals("abc123", acc.uuid); assertEquals("Steve", acc.name); assertEquals("MC", acc.mcAccessToken)
    assertEquals("REFRESH", acc.msRefreshToken); assertEquals("2535", acc.xuid); assertEquals("https://skin", acc.skinUrl)
    assertEquals(1_000 + 86_400_000L, acc.mcExpiresAtMs)
    assertTrue(http.requests.first { it.first.contains("user.auth") }.second.contains("d=MSA"))
    assertTrue(http.requests.first { it.first.contains("login_with_xbox") }.second.contains("XBL3.0 x=UHS;XSTS"))
  }

  @Test fun accountWithoutGameIsRefused() = runTest {
    val http = happy(FakeHttp(), entitlements = """{"items":[]}""", profileCode = 404)
    val e = runCatching { auth(http).login(MsTokens("a", "b")) }.exceptionOrNull() as AuthException
    assertEquals(AuthException.Kind.NOT_OWNED, e.kind)
  }

  @Test fun gamePassAccountWithEmptyEntitlementsButProfileIsAccepted() = runTest {
    val acc = auth(happy(FakeHttp(), entitlements = """{"items":[]}""")).login(MsTokens("a", "b"))
    assertEquals("Steve", acc.name)
  }

  @Test fun xboxErrorsBecomeFriendlyKinds() = runTest {
    val http = FakeHttp().apply {
      on("user.auth.xboxlive.com", body = """{"Token":"XBL","DisplayClaims":{"xui":[{"uhs":"UHS"}]}}""")
      on("xsts", code = 401, body = """{"XErr":2148916233}""")
    }
    val e = runCatching { auth(http).login(MsTokens("a", "b")) }.exceptionOrNull() as AuthException
    assertEquals(AuthException.Kind.NO_XBOX_ACCOUNT, e.kind)
  }

  @Test fun unapprovedAzureAppIsExplained() = runTest {
    val fresh = FakeHttp().apply {
      on("login_with_xbox", code = 403, body = "{}")
      on("user.auth.xboxlive.com", body = """{"Token":"XBL","DisplayClaims":{"xui":[{"uhs":"UHS"}]}}""")
      on("xsts.auth.xboxlive.com", body = """{"Token":"XSTS","DisplayClaims":{"xui":[{"uhs":"UHS"}]}}""")
    }
    val e = runCatching { auth(fresh).login(MsTokens("a", "b")) }.exceptionOrNull() as AuthException
    assertEquals(AuthException.Kind.APP_NOT_APPROVED, e.kind)
  }

  @Test fun deviceCodePollsUntilApproved() = runTest {
    var polls = 0
    val http = FakeHttp().apply {
      on("devicecode", body = """{"device_code":"DC","user_code":"ABCD","verification_uri":"https://microsoft.com/link","expires_in":900,"interval":5}""")
      on("oauth2/v2.0/token") { _, _ ->
        if (++polls < 3) FakeHttp.Reply(400, """{"error":"authorization_pending"}""".toByteArray())
        else FakeHttp.Reply(200, """{"access_token":"A","refresh_token":"R"}""".toByteArray())
      }
    }
    val a = auth(http)
    val dc = a.startDeviceCode()
    assertEquals("ABCD", dc.userCode)
    assertEquals("R", a.awaitDeviceCode(dc).refreshToken)
    assertEquals(3, polls)
  }

  @Test fun deviceCodeDeclinedAndMissingClientId() = runTest {
    val http = FakeHttp().apply { on("token", code = 400, body = """{"error":"authorization_declined"}""") }
    val dc = DeviceCode("DC", "U", "https://x", 60, 5)
    assertEquals(AuthException.Kind.DECLINED, (runCatching { auth(http).awaitDeviceCode(dc) }.exceptionOrNull() as AuthException).kind)
    assertEquals(AuthException.Kind.NO_CLIENT_ID, (runCatching { auth(http, id = " ").startDeviceCode() }.exceptionOrNull() as AuthException).kind)
  }

  @Test fun accountStoreRoundTripsAndSurvivesCorruption() {
    val f = tmp.newFile("accounts.bin")
    val store = AccountStore(f, PlainCodec)
    val acc = Account("u", "Alex", "r", "t", 5)
    store.save(listOf(acc)); assertEquals(listOf(acc), store.load())
    f.writeText("not json"); assertEquals(emptyList<Account>(), store.load())
    assertFalse(acc.hasFreshToken(nowMs = 10))
    assertTrue(acc.copy(mcExpiresAtMs = 1_000_000).hasFreshToken(nowMs = 10))
  }
}
