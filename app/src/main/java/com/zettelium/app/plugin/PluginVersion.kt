package com.zettelium.app.plugin

/** `version: "AAAA-MM-JJ"` d'un greffon, lu comme texte (sans exécuter le script). */
object PluginVersion {
    private val pattern = Regex("""\bversion\s*:\s*["'](\d{4}-\d{2}-\d{2})["']""")

    fun read(source: String): String? = pattern.find(source)?.groupValues?.get(1)

    /** Mise à jour proposée si le fichier diffère, sauf si la date en ligne n'est pas plus récente (copie modifiée à la main). */
    fun updateAvailable(local: String, remote: String): Boolean {
        if (local.replace("\r\n", "\n") == remote.replace("\r\n", "\n")) return false
        val remoteVersion = read(remote) ?: return true
        val localVersion = read(local) ?: return true
        return remoteVersion > localVersion
    }
}
