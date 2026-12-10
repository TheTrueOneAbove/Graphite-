package app.ember.launcher.core.mojang

/** Mojang's `rules` semantics: no rules = allowed; otherwise the LAST matching rule decides. */
object Rules {
  const val OS_NAME = "linux" // Android reports itself as linux to the game, same as every Pojav-family launcher.

  fun allowed(rules: List<Rule>?, features: Set<String> = emptySet()): Boolean {
    if (rules.isNullOrEmpty()) return true
    var allowed = false
    for (r in rules) if (matches(r, features)) allowed = r.action == "allow"
    return allowed
  }

  private fun matches(r: Rule, features: Set<String>): Boolean {
    r.os?.let { os ->
      if (os.name != null && os.name != OS_NAME) return false
      if (os.arch != null && os.arch != "arm64" && os.arch != "aarch64") return false // only "x86" appears in practice
    }
    r.features?.forEach { (name, expected) -> if ((name in features) != expected) return false }
    return true
  }
}
