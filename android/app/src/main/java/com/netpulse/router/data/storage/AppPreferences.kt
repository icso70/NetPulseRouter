package com.netpulse.router.data.storage

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import com.netpulse.router.data.models.RouterConnectionConfig
import com.netpulse.router.data.models.RouterProfileType
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore

class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("netpulse_secure_prefs", Context.MODE_PRIVATE)

    private val keyAlias = "netpulse_aes_key_v1"

    private fun getOrCreateKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val existing = keyStore.getKey(keyAlias, null) as? SecretKey
            if (existing != null) return existing
            val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            kg.init(
                KeyGenParameterSpec.Builder(
                    keyAlias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            kg.generateKey()
        } catch (_: Throwable) {
            null
        }
    }

    private fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        val key = getOrCreateKey() ?: return "b64:" + Base64.encodeToString(plain.toByteArray(), Base64.NO_WRAP)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val enc = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + enc.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(enc, 0, combined, iv.size, enc.size)
            "gcm:" + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (_: Throwable) {
            "b64:" + Base64.encodeToString(plain.toByteArray(), Base64.NO_WRAP)
        }
    }

    private fun decrypt(stored: String?): String {
        if (stored.isNullOrEmpty()) return ""
        if (stored.startsWith("b64:")) {
            return try {
                String(Base64.decode(stored.removePrefix("b64:"), Base64.NO_WRAP), Charsets.UTF_8)
            } catch (_: Throwable) { "" }
        }
        if (stored.startsWith("gcm:")) {
            val key = getOrCreateKey() ?: return ""
            return try {
                val combined = Base64.decode(stored.removePrefix("gcm:"), Base64.NO_WRAP)
                val iv = combined.copyOfRange(0, 12)
                val enc = combined.copyOfRange(12, combined.size)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                String(cipher.doFinal(enc), Charsets.UTF_8)
            } catch (_: Throwable) { "" }
        }
        return stored
    }

    fun loadConnectionConfig(): RouterConnectionConfig {
        val profileName = prefs.getString("profile", RouterProfileType.HUAWEI_HG531_V1.name)
        val profile = runCatching { RouterProfileType.valueOf(profileName ?: "") }
            .getOrDefault(RouterProfileType.HUAWEI_HG531_V1)
        val portVal = prefs.getInt("port", -1)
        return RouterConnectionConfig(
            host = prefs.getString("host", "192.168.1.1") ?: "192.168.1.1",
            port = if (portVal > 0) portVal else null,
            username = prefs.getString("username", "admin") ?: "admin",
            password = decrypt(prefs.getString("password", "")),
            profile = profile,
            preferHttps = prefs.getBoolean("prefer_https", true),
            forceLegacyTls = prefs.getBoolean("force_legacy_tls", true),
            timeoutSeconds = prefs.getInt("timeout_sec", 12)
        )
    }

    fun saveConnectionConfig(cfg: RouterConnectionConfig) {
        prefs.edit()
            .putString("host", cfg.host.trim())
            .putInt("port", cfg.port ?: -1)
            .putString("username", cfg.username.trim())
            .putString("password", encrypt(cfg.password))
            .putString("profile", cfg.profile.name)
            .putBoolean("prefer_https", cfg.preferHttps)
            .putBoolean("force_legacy_tls", cfg.forceLegacyTls)
            .putInt("timeout_sec", cfg.timeoutSeconds)
            .apply()
    }

    var geminiApiKey: String
        get() = decrypt(prefs.getString("gemini_api_key", ""))
        set(value) = prefs.edit().putString("gemini_api_key", encrypt(value.trim())).apply()

    var geminiModel: String
        get() = prefs.getString("gemini_model", "gemini-2.5-flash") ?: "gemini-2.5-flash"
        set(value) = prefs.edit().putString("gemini_model", value.trim()).apply()

    var mcpPort: Int
        get() = prefs.getInt("mcp_port", 8765)
        set(value) = prefs.edit().putInt("mcp_port", value).apply()

    var mcpAuthToken: String
        get() {
            val existing = prefs.getString("mcp_token", "")
            if (!existing.isNullOrEmpty()) return existing
            val bytes = ByteArray(18)
            SecureRandom().nextBytes(bytes)
            val token = "np_" + Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            prefs.edit().putString("mcp_token", token).apply()
            return token
        }
        set(value) = prefs.edit().putString("mcp_token", value.trim()).apply()

    fun regenerateMcpToken(): String {
        val bytes = ByteArray(18)
        SecureRandom().nextBytes(bytes)
        val token = "np_" + Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        prefs.edit().putString("mcp_token", token).apply()
        return token
    }

    var isArabic: Boolean
        get() = prefs.getBoolean("lang_arabic", true)
        set(value) = prefs.edit().putBoolean("lang_arabic", value).apply()

    var isDarkTheme: Boolean
        get() = prefs.getBoolean("theme_dark", true)
        set(value) = prefs.edit().putBoolean("theme_dark", value).apply()
}
