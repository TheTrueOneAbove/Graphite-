package app.ember.launcher.core.engine

/** Removes credentials from game logs before they are shown, copied or shared. */
object LogRedactor {
  private val argToken = Regex("""(--accessToken|--session|--xuid|--uuid)(\s+|=)\S+""")
  /** A Minecraft/Microsoft access token is a JWT: three base64url parts, the first two starting with "eyJ"/"ey". */
  private val jwt = Regex("""ey[A-Za-z0-9_-]{8,}\.ey[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}""")

  fun redact(text: String): String = text.replace(argToken) { "${it.groupValues[1]}${it.groupValues[2]}***" }.replace(jwt, "***")
}
