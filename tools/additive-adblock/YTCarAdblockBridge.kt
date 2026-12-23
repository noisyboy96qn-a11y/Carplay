package com.ltdat.ytcar.adblock

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import org.mlm.adblock.AdblockEngine
import org.mlm.adblock.RequestTypeMapper
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Additive request filter. Existing native interception runs before this bridge.
 * Every uncertain/error path returns null so WebView keeps its original behavior.
 */
object YTCarAdblockBridge {
    private const val CACHE_MAX_AGE_MS = 7L * 24L * 60L * 60L * 1000L
    private const val MAX_LIST_BYTES = 12 * 1024 * 1024

    private val initStarted = AtomicBoolean(false)
    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "YTCar-Adblock-Init").apply { isDaemon = true }
    }

    @Volatile
    private var activeEngine: AdblockEngine? = null

    private val filterUrls = listOf(
        "https://easylist.to/easylist/easylist.txt",
        "https://easylist.to/easylist/easyprivacy.txt"
    )

    private val protectedHosts = listOf(
        "youtube.com",
        "youtube-nocookie.com",
        "youtu.be",
        "youtubei.googleapis.com",
        "googlevideo.com",
        "ytimg.com",
        "ggpht.com"
    )

    @JvmStatic
    fun initialize(context: Context) {
        if (!initStarted.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        worker.execute {
            try {
                val directory = File(appContext.filesDir, "ytcar-adblock")
                if (!directory.exists() && !directory.mkdirs()) return@execute
                val cache = File(directory, "network-filters.txt")
                val cachedRules = runCatching {
                    if (cache.isFile && cache.length() in 100..(MAX_LIST_BYTES * 2L)) {
                        cache.readText(Charsets.UTF_8)
                    } else null
                }.getOrNull()

                if (!cachedRules.isNullOrBlank()) {
                    installEngine(cachedRules)
                }

                val isStale = !cache.isFile ||
                    System.currentTimeMillis() - cache.lastModified() > CACHE_MAX_AGE_MS

                if (isStale || activeEngine == null) {
                    val freshRules = downloadFilterLists()
                    if (!freshRules.isNullOrBlank()) {
                        runCatching {
                            val temporary = File(directory, "network-filters.txt.tmp")
                            temporary.writeText(freshRules, Charsets.UTF_8)
                            if (cache.exists()) cache.delete()
                            temporary.renameTo(cache)
                        }
                        // If this is the first launch, activate the downloaded rules now.
                        // If a cached engine is already active, use the refreshed rules next launch.
                        if (activeEngine == null) installEngine(freshRules)
                    }
                }
            } catch (_: Throwable) {
                // Fail open: the original app remains fully usable without this engine.
            }
        }
    }

    @JvmStatic
    fun shouldIntercept(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
        return try {
            val engine = activeEngine ?: return null
            if (view == null || request == null || request.isForMainFrame) return null

            val uri: Uri = request.url ?: return null
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "https" && scheme != "http") return null

            val host = uri.host?.lowercase() ?: return null
            if (isProtectedHost(host)) return null

            val pageUrl = view.url?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
                ?: return null

            val accept = request.requestHeaders.entries
                .firstOrNull { it.key.equals("Accept", ignoreCase = true) }?.value
            val requestType = RequestTypeMapper.from(uri, accept)

            // Keep page navigation, fonts and all media streams outside the new filter.
            if (requestType !in setOf("script", "image", "stylesheet", "xmlhttprequest", "subdocument")) {
                return null
            }

            val decision = engine.checkNetworkRequest(uri.toString(), pageUrl, requestType)
            if (!decision.matched || decision.exception) return null

            // Do not synthesize redirects/rewrites. They are allowed through unchanged.
            if (decision.redirect != null || decision.rewrittenUrl != null) return null

            WebResourceResponse(
                "text/plain",
                "UTF-8",
                204,
                "No Content",
                mapOf("Cache-Control" to "no-store", "Content-Length" to "0"),
                ByteArrayInputStream(ByteArray(0))
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun isProtectedHost(host: String): Boolean =
        protectedHosts.any { host == it || host.endsWith(".$it") }

    private fun installEngine(rules: String): Boolean {
        if (rules.length < 100) return false
        val candidate = AdblockEngine.create()
        val loaded = try {
            candidate.loadFilterList(rules)
        } catch (_: Throwable) {
            false
        }
        if (!loaded) {
            runCatching { candidate.close() }
            return false
        }
        activeEngine = candidate
        return true
    }

    private fun downloadFilterLists(): String? {
        val rules = StringBuilder()
        for (filterUrl in filterUrls) {
            val text = downloadOne(filterUrl) ?: continue
            if (text.length < 100) continue
            if (rules.isNotEmpty()) rules.append("\n\n")
            rules.append(text)
        }
        return rules.toString().takeIf { it.length >= 100 }
    }

    private fun downloadOne(address: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(address).openConnection() as HttpURLConnection
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", "YoutubeCar-Adblock/1.0")
            connection.setRequestProperty("Accept", "text/plain")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null

            val declaredLength = connection.contentLengthLong
            if (declaredLength > MAX_LIST_BYTES) return null

            val output = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_LIST_BYTES) return null
                    output.write(buffer, 0, count)
                }
            }
            output.toString(Charsets.UTF_8.name())
        } catch (_: Throwable) {
            null
        } finally {
            connection?.disconnect()
        }
    }
}
