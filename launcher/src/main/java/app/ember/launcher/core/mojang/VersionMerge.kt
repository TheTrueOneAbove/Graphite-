package app.ember.launcher.core.mojang

/** Applies a loader profile (`inheritsFrom`) on top of its vanilla parent, as the official launcher does. */
fun VersionJson.mergeOver(parent: VersionJson): VersionJson {
  fun key(l: Library) = l.name.split(':').let { p -> p.take(2).joinToString(":") + (p.getOrNull(3)?.let { ":$it" } ?: "") }
  val childKeys = libraries.map(::key).toSet()
  val args = if (arguments == null && parent.arguments == null) null else Arguments(
    game = (parent.arguments?.game.orEmpty()) + (arguments?.game.orEmpty()),
    jvm = (parent.arguments?.jvm.orEmpty()) + (arguments?.jvm.orEmpty()),
  )
  return VersionJson(
    id = id,
    inheritsFrom = null,
    type = type,
    mainClass = mainClass ?: parent.mainClass,
    minecraftArguments = minecraftArguments ?: parent.minecraftArguments,
    arguments = args,
    assetIndex = assetIndex ?: parent.assetIndex,
    assets = assets ?: parent.assets,
    downloads = downloads ?: parent.downloads,
    javaVersion = javaVersion ?: parent.javaVersion,
    libraries = libraries + parent.libraries.filter { key(it) !in childKeys }, // child wins on same artifact
    logging = logging ?: parent.logging,
  )
}
