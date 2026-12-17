package com.zettelium.app.data

/**
 * Nombre de notes par dépôt et par dossier, sous-dossiers compris : clé = (id du dépôt,
 * chemin relatif, "" pour la racine). Calculé depuis l'index Room (aucun parcours SAF).
 */
object FolderCounts {
    fun aggregate(rows: List<FolderCountRow>): Map<Pair<Long, String>, Int> {
        val out = HashMap<Pair<Long, String>, Int>()
        for (row in rows) {
            var path = row.folderPath
            while (true) {
                out.merge(row.repositoryId to path, row.n, Int::plus)
                if (path.isEmpty()) break
                val slash = path.lastIndexOf('/')
                path = if (slash < 0) "" else path.substring(0, slash)
            }
        }
        return out
    }
}
