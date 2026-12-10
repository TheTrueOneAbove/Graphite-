package app.ember.launcher.core

import java.io.File
import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TermsTest {
  @Test fun `acceptance is per terms version`() {
    assertFalse(Terms.accepted(0))
    assertTrue(Terms.accepted(Terms.VERSION))
    assertTrue(Terms.accepted(Terms.VERSION + 1))
    // Raising VERSION must re-prompt everyone who agreed to an older text.
    assertFalse(Terms.accepted(Terms.VERSION - 1))
  }

  @Test fun `disclaimer carries the wording the usage guidelines ask for`() {
    assertEquals("NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.", Terms.DISCLAIMER)
  }

  @Test fun `publisher placeholders count as unset`() {
    assertFalse(Terms.configured(""))
    assertFalse(Terms.configured("   "))
    assertFalse(Terms.configured("YOUR_NAME_OR_ORGANISATION"))
    assertTrue(Terms.configured("Example Studio"))
  }

  @Test fun `legal links are https and point at the owners of the terms`() {
    val owners = mapOf(
      Terms.EULA_URL to "www.minecraft.net", Terms.USAGE_URL to "www.minecraft.net",
      Terms.SERVICES_URL to "www.microsoft.com", Terms.PRIVACY_URL to "privacy.microsoft.com",
      Terms.MODRINTH_TERMS_URL to "modrinth.com",
    )
    owners.forEach { (url, host) ->
      val u = URI(url)
      assertEquals(url, "https", u.scheme)
      assertEquals(url, host, u.host)
    }
  }

  @Test fun `first run statements cover ownership, the EULA and no redistribution`() {
    val all = Terms.STATEMENTS.joinToString(" ").lowercase()
    assertTrue("own minecraft: java edition" in all)
    assertTrue("eula" in all || "end user license agreement" in all)
    assertTrue("contains no minecraft files" in all)
  }

  /** Drift guard: a new server added to the code must also be disclosed in Settings > Where your data goes. */
  @Test fun `every host the source talks to is disclosed`() {
    val src = File("src/main/java")
    assertTrue("run from the module directory: ${File(".").absolutePath}", src.isDirectory)
    // Not contacted: an XSTS relying-party identifier, a KDoc link, and the links Terms.kt opens in the browser.
    val notContacted = setOf("auth.xboxlive.com", "docs.modrinth.com")
    val found = src.walkTopDown().filter { it.extension == "kt" && it.name != "Terms.kt" }
      .flatMap { f -> Regex("""https?://([A-Za-z0-9.-]+)""").findAll(f.readText()).map { it.groupValues[1] } }
      .toSet() - notContacted
    val disclosed = Terms.HOSTS.map { it.name }.toSet()
    assertTrue(found.isNotEmpty())
    assertEquals("undisclosed hosts", emptySet<String>(), found - disclosed)
  }
}
