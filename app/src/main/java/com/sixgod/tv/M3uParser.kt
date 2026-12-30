package com.sixgod.tv

data class RawPlaylistPayload(
    val content: String,
    val groupOverride: String? = null
)

object M3uParser {

    private val GROUP_REGEX = Regex("""group-title="([^"]*)"""")
    private val LOGO_REGEX = Regex("""tvg-logo="([^"]*)"""")
    private val IPV6_URL_REGEX = Regex("""^https?://\[[0-9a-fA-F:]+\]""")
    private val BLOCKED_MINOR_HINT_REGEX = Regex(
        """(?i)(teen|lolita|loli|child|underage|preteen|pre-teen|schoolgirl|jailbait|萝莉|幼女|幼态|小学生)"""
    )

    private data class MutableChannel(
        val id: String,
        val name: String,
        var group: String,
        var logo: String,
        val urls: LinkedHashSet<String>
    )

    fun parseAndMerge(payloads: List<RawPlaylistPayload>, filterIpv6: Boolean): List<Channel> {
        val merged = LinkedHashMap<String, MutableChannel>()

        for (payload in payloads) {
            if (payload.content.isBlank()) continue
            val lines = payload.content.lineSequence().map { it.trim() }.toList()
            // HLS media playlists (#EXT-X-TARGETDURATION) are streams, not channel lists.
            if (lines.any { it.startsWith("#EXT-X-TARGETDURATION", ignoreCase = true) }) continue
            val isM3u = lines.any {
                it.startsWith("#EXTM3U", ignoreCase = true) || it.startsWith("#EXTINF", ignoreCase = true)
            }

            if (isM3u) {
                parseM3uInto(lines, payload.groupOverride, filterIpv6, merged)
            } else {
                parseTxtInto(lines, payload.groupOverride, filterIpv6, merged)
            }
        }

        return merged.values
            .filter { it.urls.isNotEmpty() }
            .map {
                Channel(
                    id = it.id,
                    name = it.name,
                    group = it.group,
                    urls = it.urls.toList(),
                    logo = it.logo
                )
            }
    }

    private fun parseM3uInto(
        lines: List<String>,
        groupOverride: String?,
        filterIpv6: Boolean,
        merged: LinkedHashMap<String, MutableChannel>
    ) {
        var pendingName = ""
        var pendingGroup = groupOverride ?: "其他频道"
        var pendingLogo = ""

        for (line in lines) {
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val parsedGroup = GROUP_REGEX.find(line)?.groupValues?.get(1)?.trim().orEmpty()
                    pendingGroup = groupOverride ?: parsedGroup.ifEmpty { "其他频道" }
                    pendingLogo = LOGO_REGEX.find(line)?.groupValues?.get(1)?.trim().orEmpty()
                    val commaIdx = line.lastIndexOf(',')
                    pendingName = if (commaIdx >= 0 && commaIdx + 1 < line.length) {
                        line.substring(commaIdx + 1).trim()
                    } else {
                        ""
                    }
                }
                line.startsWith("#") -> Unit
                line.startsWith("http://", true) || line.startsWith("https://", true) || line.startsWith("rtsp://", true) -> {
                    val cleanUrl = line.substringBefore('$').trim()
                    if (shouldKeep(pendingName, pendingGroup, cleanUrl, filterIpv6)) {
                        addChannelUrl(merged, pendingName, pendingGroup, pendingLogo, cleanUrl)
                    }
                    pendingName = ""
                    pendingLogo = ""
                }
            }
        }
    }

    private fun parseTxtInto(
        lines: List<String>,
        groupOverride: String?,
        filterIpv6: Boolean,
        merged: LinkedHashMap<String, MutableChannel>
    ) {
        var currentGroup = groupOverride ?: "默认频道"
        for (line in lines) {
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line.contains(",#genre#", ignoreCase = true)) {
                currentGroup = groupOverride ?: line.substringBefore(",#genre#").trim().ifEmpty { "默认频道" }
                continue
            }
            val commaIdx = line.indexOf(',')
            if (commaIdx <= 0) continue
            val name = line.substring(0, commaIdx).trim()
            val urlPart = line.substring(commaIdx + 1).trim()
            for (rawUrl in urlPart.split('#')) {
                val cleanUrl = rawUrl.substringBefore('$').trim()
                if ((cleanUrl.startsWith("http://", true) || cleanUrl.startsWith("https://", true) || cleanUrl.startsWith("rtsp://", true))
                    && shouldKeep(name, currentGroup, cleanUrl, filterIpv6)
                ) {
                    addChannelUrl(merged, name, currentGroup, "", cleanUrl)
                }
            }
        }
    }

    private fun shouldKeep(name: String, group: String, url: String, filterIpv6: Boolean): Boolean {
        if (name.isBlank() || url.isBlank()) return false
        if (group.contains("更新时间") || group.contains("公告") || group.contains("通知")) return false
        if (name.matches(Regex("""^20\d{2}-\d{2}-\d{2}.*"""))) return false
        if (BLOCKED_MINOR_HINT_REGEX.containsMatchIn(name) || BLOCKED_MINOR_HINT_REGEX.containsMatchIn(group)) {
            return false
        }
        if (filterIpv6 && IPV6_URL_REGEX.containsMatchIn(url)) return false
        return true
    }

    private fun normalizeKey(name: String, group: String): String {
        val compact = name.uppercase()
            .replace(" ", "")
            .replace("高清", "")
            .replace("超清", "")
            .replace("HD", "")
            .replace("FHD", "")
            .replace("综合", "")
            .trim()
        val cctvMatch = Regex("""^CCTV-?(\d+\+?)(.*)$""").find(compact)
        if (cctvMatch != null) {
            return "CCTV-${cctvMatch.groupValues[1]}"
        }
        // Keep international channels scoped cleanly so identically named global channels don't collide wrongly
        val base = compact.ifEmpty { name.uppercase() }
        return if (group.startsWith("🇭🇰") || group.startsWith("🇹🇼") || group.startsWith("🇯🇵") ||
            group.startsWith("🇰🇷") || group.startsWith("🇺🇸") || group.startsWith("🇬🇧") ||
            group.startsWith("🎬") || group.startsWith("⚽") || group.startsWith("🌍") ||
            group.startsWith("📰") || group.startsWith("🌐") || group.startsWith("🔞")
        ) {
            "$group::$base"
        } else {
            base
        }
    }

    private fun addChannelUrl(
        merged: LinkedHashMap<String, MutableChannel>,
        name: String,
        group: String,
        logo: String,
        url: String
    ) {
        val key = normalizeKey(name, group)
        val existing = merged[key]
        if (existing != null) {
            existing.urls.add(url)
            if (existing.logo.isEmpty() && logo.isNotEmpty()) {
                existing.logo = logo
            }
        } else {
            val urls = LinkedHashSet<String>()
            urls.add(url)
            merged[key] = MutableChannel(
                id = key,
                name = name,
                group = group,
                logo = logo,
                urls = urls
            )
        }
    }
}
