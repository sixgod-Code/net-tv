package com.sixgod.tv

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class LoadResult(
    val channels: List<Channel>,
    val fromCache: Boolean,
    val summary: String
)

class PlaylistRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("sixgod_tv_prefs", Context.MODE_PRIVATE)
    private val cacheFile = File(context.filesDir, "playlist_cache_v2.json")

    var selectedPreset: SourcePreset
        get() = SourcePreset.fromKey(prefs.getString("source_preset_v2", SourcePreset.ALL_IN_ONE.key))
        set(value) = prefs.edit().putString("source_preset_v2", value.key).apply()

    var customUrlsText: String
        get() = prefs.getString("custom_urls_text", "").orEmpty()
        set(value) = prefs.edit().putString("custom_urls_text", value.trim()).apply()

    var appendCustomToPreset: Boolean
        get() = prefs.getBoolean("append_custom_to_preset", true)
        set(value) = prefs.edit().putBoolean("append_custom_to_preset", value).apply()

    var filterIpv6: Boolean
        get() = prefs.getBoolean("filter_ipv6", true)
        set(value) = prefs.edit().putBoolean("filter_ipv6", value).apply()

    var includeAdultChannels: Boolean
        get() = prefs.getBoolean("include_adult_channels", false)
        set(value) = prefs.edit().putBoolean("include_adult_channels", value).apply()

    var lastChannelId: String?
        get() = prefs.getString("last_channel_id", null)
        set(value) = prefs.edit().putString("last_channel_id", value).apply()

    fun getFavorites(): MutableSet<String> =
        prefs.getStringSet("favorites", emptySet())?.toMutableSet() ?: mutableSetOf()

    fun toggleFavorite(channelId: String): Boolean {
        val favs = getFavorites()
        val added = if (favs.contains(channelId)) {
            favs.remove(channelId)
            false
        } else {
            favs.add(channelId)
            true
        }
        prefs.edit().putStringSet("favorites", favs).apply()
        return added
    }

    fun getPreferredUrl(channelId: String): String? =
        prefs.getString("pref_url_$channelId", null)

    fun savePreferredUrl(channelId: String, url: String) {
        prefs.edit().putString("pref_url_$channelId", url).apply()
    }

    fun loadCached(): List<Channel> {
        if (!cacheFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(cacheFile.readText(Charsets.UTF_8))
            val out = ArrayList<Channel>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val urlsArr = obj.getJSONArray("urls")
                val urls = ArrayList<String>(urlsArr.length())
                for (j in 0 until urlsArr.length()) {
                    urls.add(urlsArr.getString(j))
                }
                if (urls.isNotEmpty()) {
                    out.add(
                        Channel(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            group = obj.getString("group"),
                            urls = urls,
                            logo = obj.optString("logo", "")
                        )
                    )
                }
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveCache(channels: List<Channel>) {
        try {
            val arr = JSONArray()
            for (ch in channels) {
                val obj = JSONObject()
                obj.put("id", ch.id)
                obj.put("name", ch.name)
                obj.put("group", ch.group)
                obj.put("logo", ch.logo)
                val urlsArr = JSONArray()
                ch.urls.forEach { urlsArr.put(it) }
                obj.put("urls", urlsArr)
                arr.put(obj)
            }
            cacheFile.writeText(arr.toString(), Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    private fun parseCustomFeeds(): List<SourceFeed> {
        return customUrlsText
            .lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
            .map { SourceFeed(url = it, groupOverride = null) }
            .toList()
    }

    suspend fun fetchFromGitHub(): LoadResult = withContext(Dispatchers.IO) {
        val customFeeds = parseCustomFeeds()
        val adultOverlayFeeds =
            if (includeAdultChannels && selectedPreset != SourcePreset.ADULT_18) {
                SourcePreset.ADULT_FEEDS
            } else {
                emptyList()
            }
        val targetFeeds = when (selectedPreset) {
            SourcePreset.CUSTOM_ONLY -> customFeeds + adultOverlayFeeds
            else -> {
                val presetFeeds = selectedPreset.feeds + adultOverlayFeeds
                if (appendCustomToPreset) presetFeeds + customFeeds else presetFeeds
            }
        }

        if (targetFeeds.isEmpty()) {
            val cached = loadCached()
            return@withContext LoadResult(cached, true, "未配置自定义源地址，使用本地缓存 (${cached.size} 台)")
        }

        val fetchedPayloads = coroutineScope {
            targetFeeds.map { feed ->
                async(Dispatchers.IO) {
                    val content = downloadText(feed.url)
                    if (!content.isNullOrBlank()) {
                        RawPlaylistPayload(content = content, groupOverride = feed.groupOverride)
                    } else {
                        null
                    }
                }
            }.awaitAll().filterNotNull()
        }

        if (fetchedPayloads.isEmpty()) {
            val cached = loadCached()
            return@withContext LoadResult(
                channels = cached,
                fromCache = true,
                summary = if (cached.isNotEmpty()) {
                    "GitHub 拉取超时，已回退本地缓存 (${cached.size} 频道)"
                } else {
                    "GitHub 直播源拉取失败，请检查网络或切换源"
                }
            )
        }

        val channels = M3uParser.parseAndMerge(fetchedPayloads, filterIpv6)
        if (channels.isNotEmpty()) {
            saveCache(channels)
        }
        val totalLines = channels.sumOf { it.urls.size }
        val adultHint =
            if (includeAdultChannels && selectedPreset != SourcePreset.ADULT_18) " + 成人频道" else ""
        LoadResult(
            channels = channels,
            fromCache = false,
            summary = "${selectedPreset.label}$adultHint · ${channels.size} 频道 / $totalLines 线路 (${fetchedPayloads.size}/${targetFeeds.size} 源在线)"
        )
    }

    private fun downloadText(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(urlStr)
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 9_000
                readTimeout = 12_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 12) SixGodTV/1.1")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
