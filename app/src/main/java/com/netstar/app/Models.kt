package com.netstar.app

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.provider.Settings
import android.util.Base64
import android.widget.Toast
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.dnsoverhttps.DnsOverHttps
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun isTvDevice(context: Context): Boolean {
    val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    val isTvMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    val hasLeanback = context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    return isTvMode || hasLeanback
}

fun formatTimeMs(ms: Long): String {
    if (ms <= 0L) return "00:00"
    val totalSec = ms / 1000
    val hrs = totalSec / 3600
    val min = (totalSec % 3600) / 60
    val sec = totalSec % 60
    return if (hrs > 0) String.format("%d:%02d:%02d", hrs, min, sec)
    else String.format("%02d:%02d", min, sec)
}

fun getCurrentClockText(): String {
    return SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
}

enum class AppTheme(val label: String, val accent: Color, val bg: Color, val card: Color) {
    OLED_DARK("Dark Mode", Color(0xFFFF2E7A), Color(0xFF000000), Color(0xFF121216)),
    MAROON_PINK("Maroon Pink", Color(0xFFFF2E7A), Color(0xFF0A0407), Color(0xFF1F0C14)),
    OCEAN_BLUE("Ocean Blue", Color(0xFF38BDF8), Color(0xFF06090F), Color(0xFF121A26)),
    EMERALD("Emerald", Color(0xFF10B981), Color(0xFF040A08), Color(0xFF0E1C18)),
    ROYAL_PURPLE("Purple", Color(0xFFA855F7), Color(0xFF08050D), Color(0xFF181024)),
    CRIMSON("Crimson", Color(0xFFEF4444), Color(0xFF0D0404), Color(0xFF1F0B0B)),
    SUNSET("Sunset", Color(0xFFF97316), Color(0xFF0F0703), Color(0xFF21120A)),
    CYBER_CYAN("Cyber Cyan", Color(0xFF06B6D4), Color(0xFF030B0D), Color(0xFF0B1C21)),
    GOLD("Gold Amber", Color(0xFFF59E0B), Color(0xFF0D0A03), Color(0xFF1F1908)),
    TEAL("Deep Teal", Color(0xFF14B8A6), Color(0xFF030D0B), Color(0xFF0A1F1C))
}

data class StreamSource(
    val name: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val clearKey: String? = null
)

data class MediaContent(
    val title: String,
    val category: String,
    val catalogName: String = "General",
    val language: String = "All",
    val info: String = "",
    val iconUrl: String? = null,
    val streamUrl: String = "",
    val sources: List<StreamSource> = emptyList(),
    val bridgeId: String? = null,
    val bridgeType: String? = null,
    val bridgeUrl: String? = null,
    val clearKey: String? = null
)

data class SeriesEpisode(
    val id: String,
    val title: String,
    val season: Int,
    val episode: Int,
    val released: String = "",
    val overview: String = "",
    val thumbnail: String? = null
)

data class BridgeSource(
    val name: String,
    val url: String
)

fun serializeContinueWatching(list: List<MediaContent>): String {
    val arr = JSONArray()
    list.take(15).forEach { m ->
        val obj = JSONObject()
        obj.put("title", m.title)
        obj.put("category", m.category)
        obj.put("catalogName", m.catalogName)
        obj.put("info", m.info)
        obj.put("iconUrl", m.iconUrl ?: "")
        obj.put("streamUrl", m.streamUrl)
        obj.put("clearKey", m.clearKey ?: "")
        obj.put("bridgeType", m.bridgeType ?: "")
        obj.put("bridgeId", m.bridgeId ?: "")
        obj.put("bridgeUrl", m.bridgeUrl ?: "")
        arr.put(obj)
    }
    return arr.toString()
}

fun deserializeContinueWatching(jsonStr: String?): List<MediaContent> {
    if (jsonStr.isNullOrBlank()) return emptyList()
    return try {
        val arr = JSONArray(jsonStr)
        val out = mutableListOf<MediaContent>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val url = o.optString("streamUrl", "")
            val key = o.optString("clearKey", "").ifBlank { null }
            out.add(
                MediaContent(
                    title = o.optString("title", "Untitled"),
                    category = o.optString("category", "Live TV"),
                    catalogName = o.optString("catalogName", "General"),
                    info = o.optString("info", ""),
                    iconUrl = o.optString("iconUrl", "").ifBlank { null },
                    streamUrl = url,
                    sources = if (url.isNotBlank()) listOf(StreamSource("Saved", url, emptyMap(), key)) else emptyList(),
                    bridgeType = o.optString("bridgeType", "").ifBlank { null },
                    bridgeId = o.optString("bridgeId", "").ifBlank { null },
                    bridgeUrl = o.optString("bridgeUrl", "").ifBlank { null },
                    clearKey = key
                )
            )
        }
        out
    } catch (e: Exception) {
        emptyList()
    }
}

fun cleanBridgeBaseUrl(rawUrl: String): String {
    return rawUrl.trim()
        .removeSuffix("/")
        .removeSuffix("/manifest.json")
        .removeSuffix("/")
}

fun hexToBase64Url(hex: String): String {
    val clean = hex.replace("-", "").trim()
    val bytes = ByteArray(clean.length / 2)
    for (i in bytes.indices) {
        bytes[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
    }
    return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
}

fun buildClearKeyJson(keyIdKeyPair: String): String? {
    val parts = keyIdKeyPair.trim().split(":")
    if (parts.size != 2) return null
    return try {
        val kid = hexToBase64Url(parts[0])
        val k = hexToBase64Url(parts[1])
        """{"keys":[{"kty":"oct","k":"$k","kid":"$kid"}],"type":"temporary"}"""
    } catch (e: Exception) {
        null
    }
}

fun createOkHttpClient(useDoh: Boolean): OkHttpClient {
    val baseClient = OkHttpClient.Builder().build()
    if (!useDoh) return baseClient

    val doh = DnsOverHttps.Builder()
        .client(baseClient)
        .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
        .bootstrapDnsHosts(
            InetAddress.getByName("1.1.1.1"),
            InetAddress.getByName("1.0.0.1")
        )
        .build()

    return baseClient.newBuilder().dns(doh).build()
}

suspend fun fetchBridgeCatalog(rawBaseUrl: String, useDoh: Boolean): Pair<List<String>, List<MediaContent>> {
    return withContext(Dispatchers.IO) {
        try {
            val cleanBase = cleanBridgeBaseUrl(rawBaseUrl)
            val client = createOkHttpClient(useDoh)
            val manifestReq = Request.Builder()
                .url("$cleanBase/manifest.json")
                .header("User-Agent", "Mozilla/5.0")
                .build()
            val manifestRes = client.newCall(manifestReq).execute()
            val manifestJson = JSONObject(manifestRes.body?.string() ?: return@withContext emptyList<String>() to emptyList())

            val catalogs = manifestJson.optJSONArray("catalogs") ?: return@withContext emptyList<String>() to emptyList()
            val catalogNames = mutableListOf<String>()
            val results = mutableListOf<MediaContent>()

            val maxCatalogs = minOf(catalogs.length(), 18)
            for (i in 0 until maxCatalogs) {
                val cat = catalogs.getJSONObject(i)
                val type = cat.optString("type", "movie")
                val id = cat.optString("id", "")
                val catName = cat.optString("name", id).ifBlank { type.uppercase() }
                if (id.isBlank()) continue
                if (!type.equals("tv", true) && !type.equals("channel", true) && !catalogNames.contains(catName)) {
                    catalogNames.add(catName)
                }

                val catUrl = "$cleanBase/catalog/$type/$id.json"
                val catReq = Request.Builder()
                    .url(catUrl)
                    .header("User-Agent", "Mozilla/5.0")
                    .build()
                val catRes = client.newCall(catReq).execute()
                val catBody = catRes.body?.string() ?: continue
                val metas = JSONObject(catBody).optJSONArray("metas") ?: continue

                val limit = minOf(metas.length(), 30)
                for (j in 0 until limit) {
                    val m = metas.getJSONObject(j)
                    val title = m.optString("name", "Untitled")
                    val itemId = m.optString("id", "")
                    val poster = m.optString("poster", "").ifBlank { m.optString("logo", "") }.ifBlank { null }
                    if (itemId.isBlank()) continue

                    val isLiveBridge = type.equals("tv", true) || type.equals("channel", true)
                    val category = if (isLiveBridge) "Live TV" else "Movies"
                    val mappedCatalog = if (isLiveBridge) "Others" else catName
                    val lang = when {
                        title.contains("tamil", true) || catName.contains("tamil", true) -> "Tamil"
                        title.contains("malayalam", true) || catName.contains("malayalam", true) -> "Malayalam"
                        else -> "All"
                    }
                    results.add(
                        MediaContent(
                            title = title,
                            category = category,
                            catalogName = mappedCatalog,
                            language = lang,
                            info = "",
                            iconUrl = poster,
                            streamUrl = "",
                            bridgeId = itemId,
                            bridgeType = type.lowercase(Locale.ROOT),
                            bridgeUrl = rawBaseUrl
                        )
                    )
                }
            }
            catalogNames to results
        } catch (e: Exception) {
            emptyList<String>() to emptyList()
        }
    }
}

suspend fun fetchBridgeCatalog(rawBaseUrl: String, useDoh: Boolean): Pair<List<String>, List<MediaContent>> {
    return withContext(Dispatchers.IO) {
        try {
            val cleanBase = cleanBridgeBaseUrl(rawBaseUrl)
            val client = createOkHttpClient(useDoh)
            val manifestReq = Request.Builder()
                .url("$cleanBase/manifest.json")
                .header("User-Agent", "Mozilla/5.0")
                .build()
            val manifestRes = client.newCall(manifestReq).execute()
            val manifestJson = JSONObject(manifestRes.body?.string() ?: return@withContext emptyList<String>() to emptyList())

            val catalogs = manifestJson.optJSONArray("catalogs") ?: return@withContext emptyList<String>() to emptyList()
            val catalogNames = mutableListOf<String>()
            val results = mutableListOf<MediaContent>()

            for (i in 0 until catalogs.length()) {
                val cat = catalogs.getJSONObject(i)
                val type = cat.optString("type", "movie")
                val id = cat.optString("id", "")
                val catName = cat.optString("name", id).ifBlank { type.uppercase() }
                if (id.isBlank()) continue
                if (!type.equals("tv", true) && !type.equals("channel", true) && !catalogNames.contains(catName)) {
                    catalogNames.add(catName)
                }

                val catUrl = "$cleanBase/catalog/$type/$id.json"
                val catReq = Request.Builder()
                    .url(catUrl)
                    .header("User-Agent", "Mozilla/5.0")
                    .build()
                val catRes = client.newCall(catReq).execute()
                val catBody = catRes.body?.string() ?: continue
                val metas = JSONObject(catBody).optJSONArray("metas") ?: continue

                // Full list load (no 30 limit)
                for (j in 0 until metas.length()) {
                    val m = metas.getJSONObject(j)
                    val title = m.optString("name", "Untitled")
                    val itemId = m.optString("id", "")
                    val itemType = m.optString("type", type).lowercase(Locale.ROOT)
                    val poster = m.optString("poster", "").ifBlank { m.optString("logo", "") }.ifBlank { null }
                    if (itemId.isBlank()) continue

                    val isLiveBridge = itemType == "tv" || itemType == "channel"
                    val isSeriesItem = itemType == "series" ||
                        catName.contains("series", true) ||
                        catName.contains("show", true) ||
                        id.contains("series", true)

                    val category = if (isLiveBridge) "Live TV" else "Movies"
                    val mappedCatalog = if (isLiveBridge) "Others" else catName
                    val finalBridgeType = when {
                        isLiveBridge -> itemType
                        isSeriesItem -> "series"
                        else -> itemType
                    }
                    val lang = when {
                        title.contains("tamil", true) || catName.contains("tamil", true) -> "Tamil"
                        title.contains("malayalam", true) || catName.contains("malayalam", true) -> "Malayalam"
                        else -> "All"
                    }
                    results.add(
                        MediaContent(
                            title = title,
                            category = category,
                            catalogName = mappedCatalog,
                            language = lang,
                            info = "",
                            iconUrl = poster,
                            streamUrl = "",
                            bridgeId = itemId,
                            bridgeType = finalBridgeType,
                            bridgeUrl = rawBaseUrl
                        )
                    )
                }
            }
            catalogNames to results
        } catch (e: Exception) {
            emptyList<String>() to emptyList()
        }
    }
}


suspend fun fetchM3uChannels(playlistUrl: String, useDoh: Boolean): List<MediaContent> {
    return withContext(Dispatchers.IO) {
        try {
            val client = createOkHttpClient(useDoh)
            val request = Request.Builder().url(playlistUrl).build()
            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: return@withContext emptyList()

            val channels = mutableListOf<MediaContent>()
            val lines = body.lines()
            var currentTitle = "Live Channel"
            var currentGroup = "Others"
            var currentLogo: String? = null
            var currentClearKey: String? = null
            var currentHeaders = mutableMapOf<String, String>()

            for (rawLine in lines) {
                val line = rawLine.trim()
                if (line.startsWith("#EXTINF:")) {
                    val commaIndex = line.lastIndexOf(',')
                    if (commaIndex != -1 && commaIndex < line.length - 1) {
                        currentTitle = line.substring(commaIndex + 1).trim()
                    }
                    val groupMatch = Regex("""group-title="([^"]*)"""").find(line)
                    currentGroup = groupMatch?.groupValues?.getOrNull(1)?.ifBlank { "Others" } ?: "Others"
                    val logoMatch = Regex("""tvg-logo="([^"]*)"""").find(line)
                    currentLogo = logoMatch?.groupValues?.getOrNull(1)?.ifBlank { null }
                } else if (line.startsWith("#KODIPROP:inputstream.adaptive.license_key=")) {
                    val value = line.substringAfter("license_key=").trim()
                    if (value.contains(":")) currentClearKey = value
                } else if (line.startsWith("#EXTVLCOPT:http-user-agent=")) {
                    currentHeaders["User-Agent"] = line.substringAfter("http-user-agent=").trim()
                } else if (line.startsWith("#EXTVLCOPT:http-referrer=")) {
                    currentHeaders["Referer"] = line.substringAfter("http-referrer=").trim()
                } else if (line.startsWith("http://") || line.startsWith("https://")) {
                    val lang = when {
                        currentTitle.contains("tamil", true) || currentGroup.contains("tamil", true) -> "Tamil"
                        currentTitle.contains("malayalam", true) || currentGroup.contains("malayalam", true) -> "Malayalam"
                        else -> "All"
                    }
                    val srcHeaders = currentHeaders.toMap()
                    val srcKey = currentClearKey
                    channels.add(
                        MediaContent(
                            title = currentTitle,
                            category = "Live TV",
                            catalogName = currentGroup,
                            language = lang,
                            info = "",
                            iconUrl = currentLogo,
                            streamUrl = line,
                            sources = listOf(StreamSource("Default Live", line, srcHeaders, srcKey)),
                            clearKey = srcKey
                        )
                    )
                    currentTitle = "Live Channel"
                    currentGroup = "Others"
                    currentLogo = null
                    currentClearKey = null
                    currentHeaders = mutableMapOf()
                }
            }
            channels
        } catch (e: Exception) {
            emptyList()
        }
    }
}

fun openVpnShortcut(context: Context) {
    val pm = context.packageManager
    val candidates = listOf("ch.protonvpn.android", "com.cloudflare.onedotonedotonedotone")
    for (pkg in candidates) {
        val intent = pm.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            context.startActivity(intent)
            return
        }
    }
    try {
        context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
    } catch (e: Exception) {
        Toast.makeText(context, "VPN app install pannunga (Proton VPN / WARP).", Toast.LENGTH_SHORT).show()
    }
}

fun openInExternalPlayer(context: Context, url: String, title: String) {
    try {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(url), "video/*")
            putExtra("title", title)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Play with External Player"))
    } catch (e: Exception) {
        Toast.makeText(context, "External player kidaikkala.", Toast.LENGTH_SHORT).show()
    }
}

fun tLabel(sysLang: String, key: String): String {
    return when (sysLang) {
        "Tamil" -> when (key) {
            "Live TV" -> "நேரலை"
            "Kids" -> "குழந்தைகள்"
            "Movies" -> "திரைப்படம்"
            "Search" -> "தேடல்"
            "Favorite" -> "விருப்பம்"
            "Downloads" -> "பதிவிறக்கம்"
            "Settings" -> "அமைப்புகள்"
            else -> key
        }
        "Malayalam" -> when (key) {
            "Live TV" -> "ലൈവ് ടിവി"
            "Kids" -> "കുട്ടികൾ"
            "Movies" -> "സിനിമകൾ"
            "Search" -> "തിരയുക"
            "Favorite" -> "പ്രിയപ്പെട്ടവ"
            "Downloads" -> "ഡൗൺലോഡ്"
            "Settings" -> "ക്രമീകരണങ്ങൾ"
            else -> key
        }
        else -> key
    }
}
