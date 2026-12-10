package app.ember.launcher.core.auth

import app.ember.launcher.core.AppJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

@Serializable
data class Account(
  val uuid: String,
  val name: String,
  val msRefreshToken: String,
  val mcAccessToken: String,
  val mcExpiresAtMs: Long,
  val xuid: String = "",
  val skinUrl: String? = null,
) {
  fun hasFreshToken(nowMs: Long = System.currentTimeMillis()) = mcExpiresAtMs - 60_000 > nowMs
}

/** Encrypts the account file at rest. The Android implementation is backed by the Keystore; tests use [PlainCodec]. */
interface SecretCodec {
  fun encrypt(plain: ByteArray): ByteArray
  fun decrypt(blob: ByteArray): ByteArray
}

object PlainCodec : SecretCodec {
  override fun encrypt(plain: ByteArray) = plain
  override fun decrypt(blob: ByteArray) = blob
}

/** Accounts live in one encrypted file; a corrupt or undecryptable file reads as "signed out", never a crash. */
class AccountStore(private val file: File, private val codec: SecretCodec) {
  fun load(): List<Account> = runCatching {
    if (!file.isFile) emptyList()
    else AppJson.decodeFromString(ListSerializer(Account.serializer()), codec.decrypt(file.readBytes()).decodeToString())
  }.getOrDefault(emptyList())

  fun save(accounts: List<Account>) {
    file.parentFile?.mkdirs()
    val tmp = File(file.path + ".tmp")
    tmp.writeBytes(codec.encrypt(AppJson.encodeToString(ListSerializer(Account.serializer()), accounts).encodeToByteArray()))
    if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
  }
}
