# Zettelium — plan d'action

Application Android de Zettelkasten, en syntaxe txt2tags native (support limité
de Markdown, notamment pour les titres), avec dépôts multiples (dossiers
physiques) façon [Zettelnotes](https://www.zettelnotes.com/) (non open source),
et une philosophie "fichiers texte, pas de vendor lock-in" façon
[QOwnNotes](https://www.qownnotes.org/) (open source, mais pas sous Android).

Inspiration technique : `../writerdeck/writhdeck-android/` (éditeur txt2tags
Android existant, Kotlin/Compose pur). Voir la section "Réutilisation" pour ce
qui est repris, adapté ou volontairement laissé de côté.

---

## 1. Décision de fond : appli séparée, pas un plugin de writhdeck-android

Zettelium sera une **application Android autonome**, pas un module/plugin de
writhdeck-android. Raisons :

- **Modèle de stockage incompatible.** writhdeck-android utilise `java.io.File`
  + la permission globale `MANAGE_EXTERNAL_STORAGE` sur une **racine unique**
  (`Documents/writhdeck/`), avec simple navigation en sous-dossiers. Zettelium
  a besoin de **dépôts multiples indépendants** (concept "Repositories" de
  Zettelnotes) → ça implique `ACTION_OPEN_DOCUMENT_TREE` + `DocumentFile`
  (Storage Access Framework), un modèle de permissions différent et
  incompatible avec l'existant sans réécriture profonde.
- **Moteur absent côté writhdeck-android.** Il n'y a pas de vrai parseur
  txt2tags là-bas : juste de la coloration syntaxique ligne par ligne
  (spans sur `Editable`), pas d'AST, pas de rendu HTML, pas de recherche
  plein texte, pas de tags, pas de liens. C'est un moteur à construire, pas un
  greffon.
- **Fonctionnalités hors-sujet** dans writhdeck-android (minuteur, stats
  d'écriture quotidiennes, second espace de travail, mode scratchpad)
  n'ont pas leur place dans un zettelkasten.

**Réutilisation par copie/adaptation de code**, pas par couplage de module —
voir section 4.

---

## 2. Décisions d'architecture

| Sujet | Décision | Justification |
|---|---|---|
| Langage / UI | Kotlin + Jetpack Compose | Cohérent avec writhdeck-android, écosystème moderne |
| minSdk / targetSdk | minSdk 26, targetSdk 35 (aligné writhdeck-android) | SAF disponible bien avant API 26, pas de contrainte |
| Stockage | **SAF** : `ACTION_OPEN_DOCUMENT_TREE`, `DocumentFile`, `takePersistableUriPermission` | Seule voie propre pour dépôts multiples + compatible scoped storage / Play Store |
| Dépôts multiples | Table Room `Repository(id, treeUri, displayName, color?, order)` | Modèle "Repositories" de Zettelnotes |
| Parseur txt2tags | Porté en Kotlin depuis `txt2tags-ports/txt2tags3_mod` (banque de regex + machine à états par construction) | Port le plus propre trouvé : modules séparés `regexes.py` / `rules.py` / `processing.py` (`MaskMaster`, `TitleMaster`, `TableMaster`, `BlockMaster`), traduisible presque terme à terme en `Regex` Kotlin + classes `*Master` |
| Markdown limité | Titres ATX `#`...`######` acceptés en plus de `= Titre =`, sur le modèle du flag `markdownHeadings` déjà présent dans writhdeck-android (`AppConfig.kt`) | Pattern déjà validé dans l'écosystème writerdeck |
| Éditeur texte | `FlingEditText` (EditText custom) adapté depuis writhdeck-android, pas `BasicTextField` | `DynamicLayout` ne rend que les lignes visibles → passe à l'échelle sur gros fichiers ; `BasicTextField` n'est pas virtualisé |
| Coloration syntaxique | Nouveau moteur basé sur le vrai parseur (pas des regex isolées comme dans writhdeck-android), même technique d'application (spans sur `Editable`, debounce ~300 ms, calcul hors thread principal) | Réutilise une technique éprouvée, mais avec un moteur plus riche derrière |
| Recherche | **Room + FTS4/FTS5** (titre, contenu, tags), indexation incrémentale en arrière-plan | Le JSON hand-rolled de writhdeck (`StateStore.kt`) convient à un petit état (curseurs, favoris) mais pas à une recherche plein texte sur potentiellement des milliers de notes |
| Liens Zettelkasten | ID permanents + syntaxe `[[fichier\|id]]`, détection par regex, réparation automatique des liens au renommage/à l'ouverture | Repris du script `zettelkasten.qml` de QOwnNotes (déjà en usage réel par l'utilisateur) — voir section 5 |
| Tags | `#tag` inline, extraits pendant l'indexation FTS | Cohérent avec la recherche par tag demandée |
| Rendu / preview | Rendu **natif Compose** (AnnotatedString) pour un aperçu léger ; export HTML optionnel via le même parseur pour le partage | Évite d'embarquer une WebView juste pour l'aperçu |
| Config | Un fichier `.zettelium.ini` ou JSON par dépôt (paramètres spécifiques : marqueurs de titre, thème...) | Pattern INI de writhdeck-android, à réévaluer JSON vs INI en phase 1 |
| Persistance app | Room (dépôts, index FTS, favoris, ID Zettelkasten) — pas de JSON hand-rolled | Volume de données trop grand pour un parseur JSON maison au-delà de l'état ponctuel de writhdeck |

---

## 3. Modèle de données (esquisse)

```
Repository
  id: Long (PK)
  treeUri: String (SAF tree URI)
  displayName: String
  order: Int

Note (indexée, pas la source de vérité — le fichier texte l'est)
  id: Long (PK, Room)
  repositoryId: Long (FK)
  documentUri: String (SAF doc URI)
  fileName: String
  zkId: String?          -- ID Zettelkasten permanent, ex. "20260702143012"
  title: String          -- première ligne / premier titre trouvé
  contentFts: FTS4/5 (fileName, title, body, tags)
  lastModified: Long
  lastIndexed: Long

Tag
  name: String
  noteId: Long (FK)      -- table de jointure Note<->Tag, alimentée par l'index

Link (backlinks)
  fromNoteId: Long
  toZkId: String
  rawTarget: String      -- "[[fichier|id]]" tel qu'écrit dans le texte
```

L'index Room/FTS est une **projection reconstructible** à partir des fichiers
texte (SAF) : en cas de perte/corruption de la base, une réindexation
complète du dépôt suffit à tout reconstruire. Aucune donnée métier critique
ne doit vivre uniquement dans Room.

---

## 4. Réutilisation concrète de writhdeck-android

À copier/adapter (fichiers sources de référence entre parenthèses) :

- **`FlingEditText`** — EditText custom avec scroll physique (`OverScroller`
  + `GestureDetector`) et curseur dessiné à la main
  (`writhdeck-android/app/src/main/java/com/writhdeck/app/ui/EditorScreen.kt:127-294`).
- **Technique de spans de coloration syntaxique** — debounce 300 ms, calcul en
  `Dispatchers.Default`, application via `Editable.setSpan`
  (`EditorScreen.kt:321-407`) — à rebrancher sur le nouveau parseur txt2tags
  plutôt que sur des regex isolées.
- **Flag "markdown headings"** en plus des titres txt2tags — même principe
  que `AppConfig.markdownHeadings` / `headingMarker`
  (`writhdeck-android/app/src/main/java/com/writhdeck/app/AppConfig.kt:61-67,371-372`).
- **Schéma de version basé sur la date** (`2026-07-02a`, `b`, ...) pour éviter
  le piège du `versionCode` statique — logique en tête de
  `writhdeck-android/app/build.gradle.kts`.
- **Discipline CLAUDE.md** — documenter chaque décision non triviale au fil de
  l'eau, comme le fait toute la famille writerdeck.

Explicitement **non repris** :
- Le stockage `File` + `MANAGE_EXTERNAL_STORAGE` (remplacé par SAF).
- Le `StateStore.kt` JSON hand-rolled (remplacé par Room).
- Tout ce qui est spécifique à l'écriture productive (minuteur, stats
  quotidiennes, second espace de travail, scratchpad, mode typewriter — à
  reconsidérer plus tard si utile, mais hors périmètre initial).

---

## 5. Fonctions Zettelkasten — modèle repris de QOwnNotes

Référence : `../qownnotes-scripts/luginf/qownnotes-scripts/zettelkasten/zettelkasten.qml`
(238 lignes) et `ZkLinkDialog.qml`.

- **Génération d'ID** : format configurable à tokens (`%Y%M%D%h%m%s` →
  ID à 14 chiffres, ex. `20260702143012`). Cf. `generateId()` (`zettelkasten.qml:75-82`).
- **Détection d'ID** : regex configurable (par défaut `\d{14}`), vérifiée
  d'abord sur le nom de fichier puis sur le corps de la note, **après avoir
  retiré les liens `[[cible|id]]` existants** pour ne pas confondre l'ID
  *référencé* avec l'ID *propre* de la note (`extractId()`, `zettelkasten.qml:84-93`)
  — piège à ne pas reproduire.
- **Format de lien** : `[[fichier|zkid]]` — le nom de fichier résout le lien
  dans l'UI (autocomplétion/tap), l'ID est l'identifiant permanent utilisé
  pour la réparation.
- **Garantie de résistance au renommage** : à l'ouverture d'une note (et sur
  action manuelle "réparer les liens"), scanner les autres notes du dépôt à
  la recherche de `[[ancien_nom|id]]` obsolètes et les réécrire avec le nom
  courant.
- **Panneau de backlinks** : lister les notes qui référencent l'ID de la note
  courante (cf. aussi `qownnotes-scripts-org/backlinks/` pour l'approche
  communautaire QOwnNotes).

---

## 6. Portage du parseur txt2tags

Sources de référence, par ordre de priorité :

1. `../txt2tags-ports/txt2tags-ports/txt2tags3_mod/` (Python 3, modulaire) —
   **source principale du portage** : `regexes.py` (titres, gras/italique,
   listes, tableaux, marqueurs de blocs ``` ``` ```/`"""`/`'''`/`%%%`),
   `rules.py`/`tags.py` (tables de règles), `processing.py` (`MaskMaster`,
   `TitleMaster`, `TableMaster`, `BlockMaster`, `MacroMaster` — machine à
   états ligne par ligne), `converter.py:589 convert()` (point d'entrée).
2. `../txt2tags-ports/txt2tags-ports/txt2tags_perl/lib/Text/Txt2tags.pm` —
   même architecture en Perl, **avec suite de tests par sous-système**
   (`t/0N_*.t`) → base pour écrire les tests unitaires Kotlin du portage
   (comparer les sorties attendues).
3. `../lionwiki-t2t/txt2tags.js` (~1560 lignes) — implémentation JS complète
   txt2tags→HTML, contrôle de flux plus proche de Kotlin que Python (pas de
   generators/duck-typing) → utile en cross-check pendant le portage.
4. `../txt2tags-it/markdown-it-txt2tags.js` — plugin `markdown-it` ajoutant un
   sous-ensemble txt2tags par-dessus Markdown (règles bloc/inline injectées
   dans une chaîne de règles). Architecture "règles empilables" intéressante
   si on veut un parseur extensible plutôt qu'un scanner monolithique — à
   considérer si le moteur maison devient difficile à maintenir.

Approche retenue : **banque de regex + machine à états par construction**
(un objet par type de bloc : titres, listes, tableaux, blocs de code), pas un
parseur récursif descendant classique — c'est ce que fait déjà txt2tags dans
toutes ses implémentations, et ça correspond bien à un scan ligne par ligne
adapté à un éditeur (recalcul incrémental possible plus tard).

---

## 7. Structure de projet envisagée

```
zettelium/
  app/
    src/main/
      java/com/zettelium/app/
        data/
          Repository.kt          -- entité Room "dépôt"
          Note.kt                -- entité Room "note indexée"
          Tag.kt / Link.kt
          RepositoryDao.kt / NoteDao.kt / SearchDao.kt (FTS)
          AppDatabase.kt
          storage/
            SafRepositoryAccess.kt   -- wrapper DocumentFile par dépôt
            Indexer.kt                -- scan + (ré)indexation FTS
        parser/
          Txt2TagsRegexes.kt      -- port de regexes.py
          Txt2TagsRules.kt        -- port de rules.py/tags.py
          Txt2TagsParser.kt       -- machine à états (Masters)
          MarkdownHeadingSupport.kt
          ZettelkastenLinks.kt    -- génération/détection ID, [[fichier|id]]
        ui/
          RepositoryPickerScreen.kt
          BrowserScreen.kt
          EditorScreen.kt
          FlingEditText.kt        -- adapté de writhdeck-android
          SearchScreen.kt
          BacklinksPanel.kt
          SettingsScreen.kt
        AppNavigation.kt
        MainActivity.kt
  build.gradle.kts
  settings.gradle.kts
  CLAUDE.md
```

---

## 8. Phasage

### Phase 1 — Squelette + stockage SAF multi-dépôts
- Projet Gradle/Kotlin/Compose (calqué sur `writhdeck-android/app/build.gradle.kts`
  pour les versions SDK/dépendances, sans le flavor free/full pour l'instant).
- Room + entité `Repository`.
- Écran "gestion des dépôts" : ajouter un dossier via `ACTION_OPEN_DOCUMENT_TREE`,
  `takePersistableUriPermission`, lister/retirer des dépôts.
- Navigateur de fichiers par dépôt (liste des `.txt`/`.t2t`/`.md` via `DocumentFile`).

### Phase 2 — Éditeur
- Port de `FlingEditText` + curseur custom.
- Coloration syntaxique de base : titres txt2tags (`=`, `==`, ...) + titres
  markdown limités (`#`...`######`), gras/italique/souligné/barré, commentaires
  `%`.
- Lecture/écriture de fichier via SAF (`ContentResolver` in/out streams).

### Phase 3 — Parseur txt2tags complet
- Portage des regex/règles depuis `txt2tags3_mod`.
- Listes, tableaux, liens `[url label]`, images, blocs de code.
- Tests unitaires dérivés de `txt2tags_perl/t/0N_*.t`.
- Rendu preview natif Compose (AnnotatedString) à partir de l'AST.

### Phase 4 — Recherche
- Room FTS4/5 : indexation nom de fichier / contenu / tags.
- Réindexation incrémentale (au save, au scan de dépôt).
- Écran de recherche à 3 modes (nom, contenu, `#tag`).

### Phase 5 — Fonctions Zettelkasten
- Génération/détection d'ID (format configurable).
- Syntaxe `[[fichier|id]]`, autocomplétion à la frappe.
- Panneau de backlinks.
- Réparation automatique des liens au renommage/à l'ouverture.

### Phase 6 — Finitions
- Thèmes/couleurs (peut réutiliser `ColorSchemes.kt` de writhdeck-android
  comme base).
- Réglages par dépôt.
- Sauvegarde automatique / backups (pattern `backupFile()` de writhdeck-android).
- Icône, fiche Play Store.

---

## 9. Références externes consultées

- https://www.zettelnotes.com/ — dépôts multiples, notes = fichiers individuels,
  recherche plein texte, "Zettel Links".
- https://www.qownnotes.org/ — fichiers texte bruts, pas de vendor lock-in,
  scriptable (base du modèle de liens Zettelkasten repris ici).
