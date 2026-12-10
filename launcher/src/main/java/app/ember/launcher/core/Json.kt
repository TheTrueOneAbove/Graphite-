package app.ember.launcher.core

import kotlinx.serialization.json.Json

/** One lenient parser for every Mojang/Microsoft/loader payload: they all add fields over time. */
val AppJson = Json {
  ignoreUnknownKeys = true
  isLenient = true
  explicitNulls = false
  coerceInputValues = true
  encodeDefaults = true
  prettyPrint = true
}
