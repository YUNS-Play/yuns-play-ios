package com.yuns.play.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class ProviderConfiguration(context: Context) {
    private val preferences = context.getSharedPreferences("provider_configuration", Context.MODE_PRIVATE)

    fun read(): String {
        val value = preferences.getString("youtube", null) ?: return ""
        val fields = value.split(':', limit = 2)
        require(fields.size == 2)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val key = existingKey() ?: error("Provider configuration key is unavailable")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, decode(fields[0])))
        return cipher.doFinal(decode(fields[1])).toString(Charsets.UTF_8)
    }

    fun save(value: String) {
        if (value.isBlank()) {
            check(preferences.edit().remove("youtube").commit())
            return
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, existingKey() ?: createKey())
        val encrypted = cipher.doFinal(value.trim().toByteArray(Charsets.UTF_8))
        check(preferences.edit().putString("youtube", "${encode(cipher.iv)}:${encode(encrypted)}").commit())
    }

    private fun existingKey(): SecretKey? = KeyStore.getInstance("AndroidKeyStore").run {
        load(null)
        getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun createKey(): SecretKey = KeyGenerator.getInstance(
        KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore",
    ).run {
        init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build())
        generateKey()
    }

    private fun encode(value: ByteArray) = Base64.encodeToString(value, Base64.NO_WRAP)
    private fun decode(value: String) = Base64.decode(value, Base64.NO_WRAP)

    private companion object { const val KEY_ALIAS = "yuns.provider.youtube.v1" }
}

internal data class CachedDiscovery(val savedAt: Long, val videos: List<Video>) {
    fun isFresh(now: Long): Boolean = now - savedAt in 0L..900_000L
}

internal class DiscoveryCache(context: Context) {
    private val preferences = context.getSharedPreferences("discovery_cache", Context.MODE_PRIVATE)

    fun read(region: String, language: String, now: Long): CachedDiscovery? {
        val text = preferences.getString("popular", null) ?: return null
        return runCatching {
            val root = JSONObject(text)
            val date = root.getLong("date")
            if (now - date !in 0L..604_800_000L) {
                preferences.edit().remove("popular").apply()
                return null
            }
            if (root.getString("region") != region || root.getString("language") != language) return null
            val items = root.getJSONArray("videos")
            val videos = (0 until items.length()).mapNotNull { index ->
                val item = items.getJSONObject(index)
                val video = Video.fromUrl(
                    item.getString("url"), item.optString("title"), item.optString("channel"), item.optString("category")
                ) ?: return@mapNotNull null
                video.copy(
                    channelId = item.optString("channelId"), thumbnail = item.optString("thumbnail"),
                    publishedAt = item.optString("publishedAt"), providerFetchedAt = date,
                    channelAvatar = item.optString("channelAvatar"),
                )
            }
            CachedDiscovery(date, videos)
        }.getOrNull()
    }

    fun save(region: String, language: String, videos: List<Video>) {
        val items = JSONArray()
        videos.take(20).forEach { video ->
            items.put(JSONObject().put("url", video.url).put("title", video.title)
                .put("channel", video.channel).put("category", video.category)
                .put("channelId", video.channelId).put("thumbnail", video.thumbnail)
                .put("publishedAt", video.publishedAt).put("channelAvatar", video.channelAvatar))
        }
        val root = JSONObject().put("region", region).put("language", language)
            .put("date", System.currentTimeMillis()).put("videos", items)
        preferences.edit().putString("popular", root.toString()).apply()
    }
}
