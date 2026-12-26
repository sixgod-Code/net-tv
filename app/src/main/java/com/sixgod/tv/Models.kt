package com.sixgod.tv

data class Channel(
    val id: String,
    val name: String,
    val group: String,
    val urls: List<String>,
    val logo: String = ""
)

data class SourceFeed(
    val url: String,
    val groupOverride: String? = null
)

enum class SourcePreset(
    val key: String,
    val label: String,
    val feeds: List<SourceFeed>
) {
    ALL_IN_ONE(
        key = "all_in_one",
        label = "国内 IPv4 + 国际精选聚合",
        feeds = listOf(
            SourceFeed("https://guovin.github.io/iptv-api/ipv4.m3u"),
            SourceFeed("https://raw.githubusercontent.com/Guovin/iptv-api/gd/output/ipv4/result.m3u"),
            SourceFeed("https://iptv-org.github.io/iptv/countries/hk.m3u", "🇭🇰 香港频道"),
            SourceFeed("https://iptv-org.github.io/iptv/countries/tw.m3u", "🇹🇼 台湾频道"),
            SourceFeed("https://iptv-org.github.io/iptv/countries/jp.m3u", "🇯🇵 日本频道"),
            SourceFeed("https://iptv-org.github.io/iptv/countries/kr.m3u", "🇰🇷 韩国频道"),
            SourceFeed("https://iptv-org.github.io/iptv/categories/movies.m3u", "🎬 国际电影"),
            SourceFeed("https://iptv-org.github.io/iptv/categories/sports.m3u", "⚽ 国际体育"),
            SourceFeed("https://iptv-org.github.io/iptv/categories/documentary.m3u", "🌍 国际纪录片"),
            SourceFeed("https://iptv-org.github.io/iptv/categories/news.m3u", "📰 国际新闻")
        )
    ),
    DOMESTIC_IPV4(
        key = "domestic_ipv4",
        label = "国内纯净 IPv4 双源",
        feeds = listOf(
            SourceFeed("https://guovin.github.io/iptv-api/ipv4.m3u"),
            SourceFeed("https://raw.githubusercontent.com/Guovin/iptv-api/gd/output/ipv4/result.m3u")
        )
    ),
    GLOBAL_COUNTRIES(
        key = "global_countries",
        label = "海外全量（美/英/日/韩/港台/华语）",
        feeds = listOf(
            SourceFeed("https://iptv-org.github.io/iptv/countries/hk.m3u", "🇭🇰 香港频道"),
            SourceFeed("https://iptv-org.github.io/iptv/countries/tw.m3u", "🇹🇼 台湾频道"),
            SourceFeed("https://iptv-org.github.io/iptv/countries/jp.m3u", "🇯🇵 日本频道"),
            SourceFeed("https://iptv-org.github.io/iptv/countries/kr.m3u", "🇰🇷 韩国频道"),
            SourceFeed("https://iptv-org.github.io/iptv/countries/uk.m3u", "🇬🇧 英国频道"),
            SourceFeed("https://iptv-org.github.io/iptv/countries/us.m3u", "🇺🇸 美国频道"),
            SourceFeed("https://iptv-org.github.io/iptv/languages/zho.m3u", "🌐 全球华语")
        )
    ),
    CUSTOM_ONLY(
        key = "custom_only",
        label = "仅自定义多源订阅",
        feeds = emptyList()
    );

    companion object {
        fun fromKey(key: String?): SourcePreset =
            entries.firstOrNull { it.key == key } ?: ALL_IN_ONE
    }
}
