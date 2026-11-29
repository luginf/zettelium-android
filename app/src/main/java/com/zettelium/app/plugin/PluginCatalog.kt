package com.zettelium.app.plugin

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Un greffon publié dans le dépôt GitHub officiel. */
data class RemotePlugin(val fileName: String, val name: String, val description: String, val source: String)

// Recherche en ligne des greffons : réseau uniquement à la demande de l'utilisateur.
object PluginCatalog {
    private const val LIST_URL = "https://api.github.com/repos/luginf/zettelium-plugins/contents/plugins"
    private const val RAW_PREFIX = "https://raw.githubusercontent.com/luginf/zettelium-plugins/"
    private const val MAX_BYTES = 2_000_000
    private val downloadUrl = Regex("\"download_url\"\\s*:\\s*\"([^\"\\\\]+)\"")
    private val scriptName = Regex("[A-Za-z0-9._-]+\\.js")

    /** URL des fichiers `.js` d'une réponse "contents" de l'API GitHub. */
    fun scriptUrls(listing: String): List<String> = downloadUrl.findAll(listing)
        .map { it.groupValues[1] }
        .filter { it.startsWith(RAW_PREFIX) && scriptName.matches(it.substringAfterLast('/')) }
        .toList()

    /** Bloquant : à appeler hors du thread d'interface. Lève une exception si le dépôt est inaccessible. */
    fun fetch(lang: String): List<RemotePlugin> = scriptUrls(get(LIST_URL)).map { url ->
        val fileName = url.substringAfterLast('/')
        val source = get(url)
        RemotePlugin(
            fileName,
            PluginHost.readName(source, lang) ?: fileName,
            PluginHost.readDescription(source, lang).orEmpty(),
            source,
        )
    }

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("User-Agent", "Zettelium")
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            val out = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    if (out.size() > MAX_BYTES) throw IOException("too large")
                }
            }
            return out.toString("UTF-8")
        } finally {
            connection.disconnect()
        }
    }
}
