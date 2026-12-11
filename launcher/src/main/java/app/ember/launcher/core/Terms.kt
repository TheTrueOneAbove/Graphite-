package app.ember.launcher.core

/**
 * Everything the launcher must say, link or disclose to stay inside the Minecraft EULA and Usage Guidelines.
 * Bump [VERSION] whenever the wording changes materially so existing users are asked again.
 */
object Terms {
  const val VERSION = 1

  const val EULA_URL = "https://www.minecraft.net/en-us/eula"
  const val USAGE_URL = "https://www.minecraft.net/en-us/usage-guidelines"
  const val SERVICES_URL = "https://www.microsoft.com/servicesagreement"
  const val PRIVACY_URL = "https://privacy.microsoft.com/privacystatement"
  const val MODRINTH_TERMS_URL = "https://modrinth.com/legal/terms"

  /** The notice the Usage Guidelines ask for on a product, its description and related materials. */
  const val DISCLAIMER = "NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT."

  /** What the user confirms on first run. Phrased so each line is something they can truthfully verify. */
  val STATEMENTS = listOf(
    "I own Minecraft: Java Edition and will only sign in with my own Microsoft account.",
    "I have read and accept the Minecraft End User License Agreement and Usage Guidelines.",
    "I understand this launcher contains no Minecraft files. The game is downloaded from Mojang's servers onto my device, for my own use.",
  )

  /** Every server the app talks to and why, shown in Settings so users can see where their data goes. */
  data class Host(val name: String, val why: String)

  val HOSTS = listOf(
    Host("login.microsoftonline.com", "Microsoft sign-in (device code)"),
    Host("user.auth.xboxlive.com", "Xbox Live sign-in"),
    Host("xsts.auth.xboxlive.com", "Xbox Live sign-in"),
    Host("api.minecraftservices.com", "Minecraft login, game ownership check and profile"),
    Host("textures.minecraft.net", "Your skin (profile picture)"),
    Host("piston-meta.mojang.com", "Minecraft version list and metadata"),
    Host("piston-data.mojang.com", "Minecraft game files"),
    Host("libraries.minecraft.net", "Minecraft libraries"),
    Host("resources.download.minecraft.net", "Minecraft assets (sounds, languages)"),
    Host("meta.fabricmc.net", "Fabric loader versions"),
    Host("meta.quiltmc.org", "Quilt loader versions"),
    Host("maven.fabricmc.net", "Fabric loader libraries (only when you install Fabric or Quilt)"),
    Host("maven.quiltmc.org", "Quilt loader libraries (only when you install Quilt)"),
    Host("api.modrinth.com", "Mod search and compatibility (only when you open Mods)"),
    Host("cdn.modrinth.com", "Mod downloads (only when you install a mod)"),
    Host("github.com", "Java runtime download (only when you install Java from PojavLauncher's release)"),
    Host("objects.githubusercontent.com", "Java runtime download (GitHub's file storage, reached from github.com)"),
    Host("release-assets.githubusercontent.com", "Java runtime download (GitHub's file storage, reached from github.com)"),
  )

  const val HOSTS_NOTE = "These are the usual servers. Exact download addresses come from Mojang's and the mod loaders' own metadata, " +
    "so this is a guide rather than a hard allow-list."

  /** Libraries bundled in the app, with their licence, for the notices screen. */
  val NOTICES = listOf(
    "AndroidX, Jetpack Compose, Material 3 — Apache License 2.0",
    "Kotlin, kotlinx.coroutines, kotlinx.serialization — Apache License 2.0",
    "OkHttp, Okio — Apache License 2.0",
  )

  const val MODS_NOTE = "Mods are made by third parties and are downloaded from Modrinth under each author's own licence " +
    "(Distant Horizons, for example, is LGPL-3.0). Mojang does not review or support them."

  fun accepted(stored: Int) = stored >= VERSION

  /** Build-time publisher details come from `.env`; the template placeholders (YOUR_…) mean "not set". */
  fun configured(value: String) = value.isNotBlank() && !value.startsWith("YOUR_")
}
