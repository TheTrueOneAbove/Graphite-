package app.ember.launcher.core.mojang

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.builtins.serializer
import app.ember.launcher.core.AppJson

@Serializable
data class VersionManifest(val latest: Latest, val versions: List<VersionRef>) {
  @Serializable data class Latest(val release: String, val snapshot: String)
}

@Serializable
data class VersionRef(
  val id: String,
  val type: String,
  val url: String,
  val releaseTime: String = "",
  val sha1: String? = null,
)

@Serializable
data class Download(
  val url: String = "",
  val sha1: String? = null,
  val size: Long = 0,
  val path: String? = null,
  val id: String? = null,
)

@Serializable data class OsRule(val name: String? = null, val arch: String? = null, val version: String? = null)

@Serializable
data class Rule(val action: String, val os: OsRule? = null, val features: Map<String, Boolean>? = null)

@Serializable
data class LibDownloads(val artifact: Download? = null, val classifiers: Map<String, Download>? = null)

@Serializable
data class Library(
  val name: String,
  val downloads: LibDownloads? = null,
  val rules: List<Rule>? = null,
  val natives: Map<String, String>? = null,
  /** Fabric/Quilt style: no `downloads`, just a maven repo base url. */
  val url: String? = null,
  val sha1: String? = null,
  val size: Long = 0,
)

/** One entry of `arguments.game` / `arguments.jvm`: a plain string, or `{rules, value}` where value is a string or list. */
@Serializable(with = ArgumentSerializer::class)
data class Argument(val values: List<String>, val rules: List<Rule>? = null)

object ArgumentSerializer : KSerializer<Argument> {
  override val descriptor: SerialDescriptor = JsonElement.serializer().descriptor

  override fun deserialize(decoder: Decoder): Argument {
    val el = (decoder as JsonDecoder).decodeJsonElement()
    if (el is JsonPrimitive) return Argument(listOf(el.content))
    val obj = el.jsonObject
    val value = obj["value"]
    val values = when (value) {
      is JsonArray -> value.map { (it as JsonPrimitive).content }
      is JsonPrimitive -> listOf(value.content)
      else -> emptyList()
    }
    val rules = obj["rules"]?.let { AppJson.decodeFromJsonElement(kotlinx.serialization.builtins.ListSerializer(Rule.serializer()), it) }
    return Argument(values, rules)
  }

  override fun serialize(encoder: Encoder, value: Argument) {
    val json: JsonElement = if (value.rules == null && value.values.size == 1) {
      JsonPrimitive(value.values[0])
    } else buildJsonObject {
      put("value", buildJsonArray { value.values.forEach { add(JsonPrimitive(it)) } })
      value.rules?.let {
        put("rules", AppJson.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(Rule.serializer()), it))
      }
    }
    encoder.encodeSerializableValue(JsonElement.serializer(), json)
  }
}

@Serializable data class Arguments(val game: List<Argument> = emptyList(), val jvm: List<Argument> = emptyList())

@Serializable
data class AssetIndexRef(val id: String, val sha1: String, val size: Long = 0, val totalSize: Long = 0, val url: String)

@Serializable data class JavaVersion(val component: String = "", val majorVersion: Int = 8)

@Serializable
data class LoggingConfig(val client: ClientLogging? = null) {
  @Serializable data class ClientLogging(val argument: String = "", val file: Download? = null, val type: String = "")
}

@Serializable
data class VersionJson(
  val id: String,
  val inheritsFrom: String? = null,
  val type: String = "release",
  val mainClass: String? = null,
  val minecraftArguments: String? = null,
  val arguments: Arguments? = null,
  val assetIndex: AssetIndexRef? = null,
  val assets: String? = null,
  val downloads: Map<String, Download>? = null,
  val javaVersion: JavaVersion? = null,
  val libraries: List<Library> = emptyList(),
  val logging: LoggingConfig? = null,
)

@Serializable
data class AssetIndex(
  val objects: Map<String, AssetObject> = emptyMap(),
  @SerialName("map_to_resources") val mapToResources: Boolean = false,
  val virtual: Boolean = false,
)

@Serializable data class AssetObject(val hash: String, val size: Long = 0)
