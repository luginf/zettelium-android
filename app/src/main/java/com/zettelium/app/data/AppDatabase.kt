package com.zettelium.app.data

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Base Room de l'application : dépôts + index FTS des notes (recherche par
 * nom/contenu/tag). L'index (`notes`/`notes_fts`/`links`) est une projection
 * reconstructible depuis les fichiers texte des dépôts SAF — voir CLAUDE.md,
 * "Décisions structurantes" — donc `fallbackToDestructiveMigration()` reste
 * un choix assumé pour ces tables : un changement de schéma les efface
 * plutôt que d'écrire une migration, il suffit de rouvrir un dépôt pour les
 * reconstruire (voir `Indexer`).
 *
 * `repositories` fait exception : quel dossier SAF est enregistré comme
 * dépôt n'est **pas** reconstructible automatiquement (l'utilisateur devrait
 * rouvrir le sélecteur de dossier et retrouver chaque dépôt à la main). Une
 * fois qu'un utilisateur réel a un dépôt enregistré (voir CLAUDE.md, retours
 * de test), les changements de schéma sur `Repository` méritent une vraie
 * migration plutôt que le fallback destructeur — voir [MIGRATION_4_5].
 */
// v5 -> v6 : ajout de `Note.folderPath` (round 11bis, "gérer les sous-dossiers") — fallback
// destructeur, `notes`/`notes_fts`/`links` sont une projection reconstructible (voir plus haut).
@Database(entities = [Repository::class, Note::class, NoteFts::class, Link::class], version = 6, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun repositoryDao(): RepositoryDao
    abstract fun noteDao(): NoteDao
    abstract fun linkDao(): LinkDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "zettelium.db",
                ).addMigrations(MIGRATION_4_5, MIGRATION_5_6)
                    .fallbackToDestructiveMigration()
                    .build().also { instance = it }
            }

        /**
         * Bascule le singleton vers une base EN MÉMOIRE, jetable — pour un test instrumenté
         * uniquement (pilote d'inventaire d'UI, voir `EditorScreenSemanticsTest`), jamais en
         * production. Un test instrumenté tourne dans le MÊME process que l'appli réelle
         * installée sur l'appareil ("zettelium.db" serait donc la vraie base de l'utilisateur,
         * ses vrais dépôts/notes indexées) — ne JAMAIS appeler `getInstance` avant celle-ci
         * dans un test, sous peine de figer le singleton sur le fichier réel avant qu'on ait
         * pu le remplacer.
         */
        @VisibleForTesting
        fun useInMemoryDatabaseForTests(context: Context) {
            synchronized(this) {
                instance = Room.inMemoryDatabaseBuilder(context.applicationContext, AppDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            }
        }
    }
}

/** Ajoute `Repository.includeExtensionInLinks` sans effacer les dépôts déjà enregistrés. */
private val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE repositories ADD COLUMN includeExtensionInLinks INTEGER NOT NULL DEFAULT 0")
    }
}

/**
 * Ajoute `Note.folderPath` (round 11bis). `notes`/`notes_fts`/`links` restent une
 * projection reconstructible (voir doc de classe) — recréées plutôt que migrées
 * données par données, une réindexation les repeuple à la prochaine ouverture du
 * dépôt. Nécessaire malgré tout : SANS cette migration, Room ne trouve aucun
 * chemin 4/5→6 complet et retombe sur `fallbackToDestructiveMigration()`, qui
 * efface **toute** la base (y compris `repositories`) — exactement ce que
 * [MIGRATION_4_5] avait été écrite pour éviter.
 */
private val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS `notes`")
        db.execSQL("DROP TABLE IF EXISTS `notes_fts`")
        db.execSQL("DROP TABLE IF EXISTS `links`")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `notes` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `repositoryId` INTEGER NOT NULL,
                `documentUri` TEXT NOT NULL,
                `fileName` TEXT NOT NULL,
                `folderPath` TEXT NOT NULL DEFAULT '',
                `title` TEXT NOT NULL,
                `zkId` TEXT,
                `lastModified` INTEGER NOT NULL,
                `lastIndexed` INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_repositoryId` ON `notes` (`repositoryId`)")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_notes_repositoryId_documentUri` " +
                "ON `notes` (`repositoryId`, `documentUri`)",
        )

        db.execSQL(
            "CREATE VIRTUAL TABLE IF NOT EXISTS `notes_fts` USING FTS4(`fileName`, `title`, `body`, `tags`)",
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `links` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `repositoryId` INTEGER NOT NULL,
                `fromDocumentUri` TEXT NOT NULL,
                `toZkId` TEXT NOT NULL,
                `rawTarget` TEXT NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_links_repositoryId` ON `links` (`repositoryId`)")
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_links_repositoryId_fromDocumentUri` " +
                "ON `links` (`repositoryId`, `fromDocumentUri`)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_links_repositoryId_toZkId` " +
                "ON `links` (`repositoryId`, `toZkId`)",
        )
    }
}
