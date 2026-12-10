package com.mmplayer.android.plugins.config

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.google.gson.Gson
import java.security.KeyStore
import com.mmplayer.android.plugins.HostUtilities
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** No plaintext fallback. AAD binds ciphertext to its plugin; each save gets a fresh random IV. */
class KeystoreSecretStore(context: Context) : SecretStore {
    private val prefs = context.getSharedPreferences("plugin_auth_ciphertext", Context.MODE_PRIVATE)
    private val gson = Gson()
    private data class Envelope(val version: Int = 1, val iv: String, val ciphertext: String)
    @Synchronized private fun key(create: Boolean): SecretKey {
        val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keystore.getKey(ALIAS, null) as? SecretKey
        if (existing != null) return existing
        check(create) { "配置密钥不可用，请清除并重新填写配置" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }
    override fun load(pluginId: String): PluginUserConfig {
        val stored = prefs.getString(pluginId, null) ?: return PluginUserConfig()
        try {
            val envelope = gson.fromJson(stored, Envelope::class.java)
            require(envelope.version == 1)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, HostUtilities.decodeBytes(envelope.iv)))
            cipher.updateAAD(pluginId.toByteArray(Charsets.UTF_8))
            return gson.fromJson(cipher.doFinal(HostUtilities.decodeBytes(envelope.ciphertext)).toString(Charsets.UTF_8), PluginUserConfig::class.java)
        } catch (_: Exception) { throw IllegalStateException("无法解密插件配置，请清除并重新填写（不会使用明文降级）") }
    }
    override fun save(pluginId: String, config: PluginUserConfig) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        cipher.updateAAD(pluginId.toByteArray(Charsets.UTF_8))
        val bytes = gson.toJson(config).toByteArray(Charsets.UTF_8)
        require(bytes.size <= 512 * 1024) { "配置超过 512 KB" }
        val envelope = Envelope(iv = HostUtilities.encodeBytes(cipher.iv), ciphertext = HostUtilities.encodeBytes(cipher.doFinal(bytes)))
        check(prefs.edit().putString(pluginId, gson.toJson(envelope)).commit()) { "无法保存加密配置" }
    }
    override fun clear(pluginId: String) { check(prefs.edit().remove(pluginId).commit()) { "无法清除配置" } }
    companion object { private const val ALIAS = "andyplayer.plugin.auth.v1" }
}
