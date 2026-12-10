package app.ember.launcher.core.mojang

/** Everything `${placeholders}` in Mojang's argument templates can refer to. */
data class LaunchContext(
  val playerName: String,
  val uuid: String,
  val accessToken: String,
  val userType: String = "msa",
  val xuid: String = "",
  val clientId: String = "",
  val versionName: String,
  val versionType: String,
  val gameDir: String,
  val assetsRoot: String,
  val assetsIndexName: String,
  val librariesRoot: String,
  val nativesDir: String,
  val classpath: String,
  val width: Int = 0,
  val height: Int = 0,
  val launcherName: String = "EmberLauncher",
  val launcherVersion: String = "0",
)

object LaunchArgs {
  private val PLACEHOLDER = Regex("""\$\{(\w+)}""")

  /** Features the launcher can honestly offer; `has_custom_resolution` is on only when the instance sets one. */
  fun features(ctx: LaunchContext): Set<String> =
    buildSet { if (ctx.width > 0 && ctx.height > 0) add("has_custom_resolution") }

  fun jvm(v: VersionJson, ctx: LaunchContext): List<String> {
    val feats = features(ctx)
    val declared = v.arguments?.jvm?.let { expand(it, feats) }
    // Pre-1.13 versions declare no jvm arguments at all.
    val base = declared ?: listOf(
      "-Djava.library.path=\${natives_directory}",
      "-Dminecraft.launcher.brand=\${launcher_name}",
      "-Dminecraft.launcher.version=\${launcher_version}",
      "-cp", "\${classpath}",
    )
    return base.map { substitute(it, ctx) }
  }

  fun game(v: VersionJson, ctx: LaunchContext): List<String> {
    val feats = features(ctx)
    val modern = v.arguments?.game?.let { expand(it, feats) }
    val legacy = v.minecraftArguments?.trim()?.split(Regex("\\s+"))
    return ((modern.orEmpty()) + (legacy.orEmpty())).map { substitute(it, ctx) }
  }

  private fun expand(args: List<Argument>, feats: Set<String>): List<String> =
    args.filter { Rules.allowed(it.rules, feats) }.flatMap { it.values }

  fun substitute(template: String, ctx: LaunchContext): String {
    val map = mapOf(
      "auth_player_name" to ctx.playerName,
      "auth_uuid" to ctx.uuid,
      "auth_access_token" to ctx.accessToken,
      "auth_session" to "token:${ctx.accessToken}:${ctx.uuid}",
      "auth_xuid" to ctx.xuid,
      "clientid" to ctx.clientId,
      "user_type" to ctx.userType,
      "user_properties" to "{}",
      "version_name" to ctx.versionName,
      "version_type" to ctx.versionType,
      "game_directory" to ctx.gameDir,
      "assets_root" to ctx.assetsRoot,
      "game_assets" to "${ctx.assetsRoot}/virtual/${ctx.assetsIndexName}",
      "assets_index_name" to ctx.assetsIndexName,
      "library_directory" to ctx.librariesRoot,
      "natives_directory" to ctx.nativesDir,
      "classpath" to ctx.classpath,
      "classpath_separator" to ":",
      "launcher_name" to ctx.launcherName,
      "launcher_version" to ctx.launcherVersion,
      "resolution_width" to ctx.width.toString(),
      "resolution_height" to ctx.height.toString(),
    )
    return PLACEHOLDER.replace(template) { m -> map[m.groupValues[1]] ?: m.value }
  }
}
