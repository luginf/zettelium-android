# Zettelium — référence développeur

Ce fichier documente la structure du projet et les conventions techniques.
Pour le *pourquoi* des décisions d'architecture, voir `CLAUDE.md` et le détail
complet dans `PLAN.md`. Ce fichier est mis à jour au fil de l'implémentation —
tant que le code n'existe pas, il décrit la structure **cible**, à corriger
dès qu'elle diverge de la réalité.

---

## Stack

| Aspect | Choix |
|---|---|
| Langage | Kotlin |
| UI | Jetpack Compose |
| Persistance app | Room (dépôts, index FTS, tags, backlinks) |
| Recherche | Room FTS4/5 |
| Stockage des notes | SAF (`DocumentFile`, `ACTION_OPEN_DOCUMENT_TREE`) |
| minSdk / targetSdk | 26 / 35 (aligné sur `writhdeck-android`) |
| Build | Gradle (Kotlin DSL) |

---

## Structure du projet (cible)

```
zettelium/
  PLAN.md                      <- plan d'action complet, décisions + phasage
  CLAUDE.md                    <- décisions structurantes, à ne pas défaire sans discussion
  SKILLS.md                    <- ce fichier
  app/
    src/main/
      java/com/zettelium/app/
        data/
          Repository.kt        -- entité Room "dépôt" (treeUri, displayName, order, colorTag)
          Note.kt               -- entité Room "note indexée" (projection, pas la source de vérité ; porte zkId)
          NoteFts.kt            -- table virtuelle FTS4 (nom, titre, corps, tags)
          Link.kt                -- backlink [[cible|zkId]] (repositoryId, fromDocumentUri, toZkId, rawTarget)
          RepositoryDao.kt / NoteDao.kt / LinkDao.kt
          AppDatabase.kt
          storage/
            SafRepositoryAccess.kt   -- wrapper DocumentFile par dépôt
            Indexer.kt                -- (ré)indexation FTS + zkId + links, reconstructible depuis les fichiers
            TagExtractor.kt           -- extraction des #tag inline (convention Zettelium, pas txt2tags)
            LinkRepair.kt             -- réparation des liens [[ancienNom|id]] obsolètes
            AppSettings.kt            -- réglages globaux (SharedPreferences) : thème, couleur dynamique, autosave, motif ID
            BackupManager.kt          -- copie horodatée manuelle d'une note dans <dépôt>/backups/ (SAF)
            NoteCursorStore.kt / NoteFavoritesStore.kt -- état par-note (curseur/favori), clé = URI
                                         SAF, SharedPreferences + miroir durable via DurableConfigSync
            NoteShortcuts.kt           -- raccourcis d'application (statique "Nouvelle note" +
                                         dynamiques par favori), résolution des Intent de lancement
        crypto/
          NoteCrypto.kt              -- notes chiffrées façon QOwnNotes (qon-crypto: 2) : détection,
                                         (dé)chiffrement AES-256-CBC/PKCS7 + HMAC-SHA1, PBKDF2 maison
        parser/
          Txt2TagsRegexes.kt   -- port de regexes.py (txt2tags3_mod) : banque de regex,
                                   source de vérité unique de la syntaxe (parseur + éditeur)
          Txt2TagsAst.kt       -- AST : Block (Heading, Paragraph, ListNode, Table...)
                                   et Inline (Text, Bold, Link, Image...)
          Txt2TagsInline.kt    -- texte -> Inline (gras/italique/souligné/barré, liens, images)
          Txt2TagsParser.kt    -- machine à états ligne par ligne -> List<Block>
          Txt2TagsToc.kt       -- table des matières : scan léger, même détection de titre que le parseur
          ZettelkastenLinks.kt -- génération/détection d'ID, parsing/réparation de [[fichier|id]]
        ui/
          theme/
            ZetteliumTheme.kt  -- thème Material3 : palette de repli + couleur dynamique (API 31+)
          RepositoryPickerScreen.kt -- inclut le sélecteur de couleur par dépôt
          RepositoryColorTag.kt     -- palette de couleurs, parsing hex, contraste texte lisible (partagé)
          BrowserScreen.kt     -- inclut le dialogue "Options du dépôt" (renommer/réparer/extension liens)
          EditorScreen.kt      -- l'écran seul (barre d'appli, AndroidView/FlingEditText, aperçu)
          EditorViewModel.kt   -- EditorState/ExternalConflict/EditorViewModel (chargement, save, conflits, backlinks)
          EditorDialogs.kt     -- ZkLinkPickerDialog, confirmation de sortie, conflit externe
          EditorFonts.kt       -- EDITOR_FONTS : alias de police proposés en réglage
          FlingEditText.kt     -- adapté de writhdeck-android (EditText virtualisé)
          SyntaxHighlighting.kt -- coloration de l'éditeur, pilotée par Txt2TagsRegexes
          PreviewScreen.kt     -- rendu preview natif Compose depuis l'AST
          SearchScreen.kt      -- recherche à 3 modes (nom/contenu/#tag), par dépôt
          BacklinksPanel.kt    -- liste des notes référençant le zkId de la note ouverte
          TocPanel.kt          -- table des matières de la note ouverte, feuille modale
          SettingsScreen.kt    -- thème, couleur dynamique, autosave, police éditeur, motif ID, langue
        AppNavigation.kt
        MainActivity.kt
    build.gradle.kts
  settings.gradle.kts
  build.gradle.kts
```

---

## Responsabilités par couche

| Responsabilité | Où |
|---|---|
| Liste des dépôts, permissions SAF persistées | `data/Repository.kt`, `data/storage/SafRepositoryAccess.kt` |
| Lecture/écriture des fichiers notes | `data/storage/SafRepositoryAccess.kt` (via `ContentResolver`) |
| Indexation (nom, contenu, tags) | `data/storage/Indexer.kt` (+ `TagExtractor.kt`) → `data/Note.kt`/`data/NoteFts.kt` |
| Parsing txt2tags (titres, listes, tableaux, blocs, liens) | `parser/Txt2TagsParser.kt` (bloc) + `parser/Txt2TagsInline.kt` (inline), tous deux pilotés par `parser/Txt2TagsRegexes.kt` |
| Rendu preview natif | `ui/PreviewScreen.kt` (AST -> Composables, `AnnotatedString` pour l'inline) |
| Coloration syntaxique dans l'éditeur | `ui/SyntaxHighlighting.kt` (spans sur `Editable`, appliqués depuis `EditorScreen.kt`), reconnaissance pilotée par `parser/Txt2TagsRegexes.kt` — même banque que le parseur, voir note ci-dessous |
| Édition texte virtualisée (gros fichiers) | `ui/FlingEditText.kt` |
| Recherche (nom / contenu / tag) | `data/NoteDao.kt` (requêtes FTS) + `ui/SearchScreen.kt` |
| ID Zettelkasten, liens `[[fichier|id]]`, réparation au renommage | `parser/ZettelkastenLinks.kt` (pur Kotlin, génération/détection/parsing/réparation) + `data/storage/LinkRepair.kt` (I/O SAF + réindexation) |
| Backlinks | `data/Link.kt` (alimentée par `Indexer`, clé par `fromDocumentUri`) + `data/LinkDao.kt` + `ui/BacklinksPanel.kt` (feuille modale depuis l'éditeur) |
| Réglages globaux (thème, couleur dynamique, autosave) | `data/storage/AppSettings.kt` (SharedPreferences) + `ui/theme/ZetteliumTheme.kt` + `ui/SettingsScreen.kt` |
| Couleur d'identification par dépôt | `Repository.colorTag` (Room) + `ui/RepositoryColorTag.kt` (palette/parsing/contraste) + sélecteur dans `RepositoryPickerScreen.kt`, teinte la barre d'appli de `BrowserScreen.kt` |
| Sauvegarde manuelle horodatée | `data/storage/BackupManager.kt` (SAF, `<dépôt>/backups/`) + action dans le menu de `EditorScreen.kt` |
| Table des matières | `parser/Txt2TagsToc.kt` (scan, mêmes regex que le parseur) + `ui/TocPanel.kt` (feuille modale) — navigation via `FlingEditText.setSelection` (édition) ou `LazyListState.animateScrollToItem` (aperçu) |
| Notes chiffrées (compatibilité QOwnNotes) | `crypto/NoteCrypto.kt` (pur, détection/format/(dé)chiffrement) + `ui/EditorViewModel.kt` (`EditorState.PasswordRequired`/`Loaded.isEncrypted`, mot de passe en RAM seulement) + `ui/EditorDialogs.kt` (`NotePasswordDialog`/`EncryptNoteDialog`/`DecryptNoteConfirmDialog`) |
| Recherche depuis la page d'accueil | `ui/RepositoryPickerScreen.kt` (icône, sans dépôt ambiant) → `SearchScreen(repositoryId = null, ...)`, portée forcée "tous les dépôts" |
| Favoris (clic long, comme renommer) | `data/storage/NoteFavoritesStore.kt` (clé = URI SAF) + `ui/BrowserScreen.kt` (étoile + menu du clic long) — rekey sur renommage/déplacement dans `BrowserViewModel`/`EditorViewModel` |
| Raccourcis d'application | `data/storage/NoteShortcuts.kt` (statique "Nouvelle note" via `res/xml/shortcuts.xml` + dynamiques par favori via `ShortcutManagerCompat`) + `MainActivity` (`launchMode="singleTask"`, `onNewIntent`) + `AppNavigation` (`PendingDeepLink`, `LaunchedEffect`) |
| Évaluation d'expressions (menu contextuel, 3 notations) | `ui/MathExprEval.kt` (dispatch par forme : `=` final → infixe, `(` en tête → préfixe, sinon RPN ; `formatResult` met en forme le résultat inséré selon la même classification — `expr = résultat` en préfixe, `expr résultat` en infixe (le `=` y est déjà), `expr\nrésultat` en RPN) → `ui/SExprEval.kt` (préfixe Lisp, pur, port de `~/src/scite/sexpr_eval.lua`) / `ui/RpnEval.kt` (pile, pur) / `ui/InfixEval.kt` (descendant récursif à précédence, pur, `=` final obligatoire) + `ui/EditorScreen.kt` (entrée "Évaluer", visible si sélection non vide) |
| Langue de l'interface | `data/storage/AppSettings.kt` (`appLanguage`, `AppCompatDelegate.setApplicationLocales`) + `ui/SettingsScreen.kt` — chaînes dans `res/values/strings.xml` (FR, défaut) et `res/values-en/strings.xml` |
| Listes : continuation auto/liste/case à cocher/indentation | `ui/EditorFormatting.kt` (`continueListOnNewline`/`indentListLines`/`dedentListLines`, pur) + `parser/Txt2TagsChecklist.kt` (`parseCheckbox`/`toggle`/`assignIndices`, pur — convention Zettelium, pas la syntaxe txt2tags) + `ui/PreviewScreen.kt` (`Checkbox` Material3, tap → `EditorViewModel.toggleChecklistItem`) |
| Navigation, cycle de vie, UI | Kotlin + Jetpack Compose |

---

## Conventions de code à respecter

- **Jamais de `java.io.File` sur un dossier de dépôt utilisateur** — toujours
  `DocumentFile`/SAF. `File` n'est acceptable que pour les données internes de
  l'app (`filesDir`, config, cache).
- **L'index Room/FTS doit être reconstructible** : toute donnée qui y vit doit
  pouvoir être régénérée par un scan complet du dépôt. Ne jamais stocker une
  information qui n'existe que dans Room et pas dans les fichiers texte
  (l'exception acceptable : les préférences UI comme les favoris, qui ne sont
  pas du contenu de note).
- **Parseur txt2tags = banque de regex + machine à états**, pas de parseur
  récursif descendant. Un objet "Master" par type de construction bloc
  (titres, listes, tableaux, blocs de code), sur le modèle de
  `txt2tags3_mod/processing.py` (voir `PLAN.md` section 6).
- **Détection d'ID Zettelkasten** : toujours retirer les liens `[[cible|id]]`
  existants du texte avant de chercher l'ID *propre* de la note (piège
  documenté dans `zettelkasten.qml` de QOwnNotes — sinon un ID référencé est
  confondu avec l'ID de la note elle-même). Voir `ZettelkastenLinks.extractId`.
- **Le motif (regex) de détection d'ID est configurable**
  (`AppSettings.idPattern`, réglage "Zettelkasten" dans `SettingsScreen`,
  défaut `\d{14}`) — **pas** codé en dur sur le défaut. Cas réel rencontré :
  un ID généré par un format à la `zettelkasten.qml` du style
  `id%Y%M%Dx%h%m%s` (ex. `id20260702x143012`) contient des lettres et ne
  matche jamais `\d{14}`, donc `Note.zkId` restait `null` pour toutes les
  notes concernées et leurs backlinks n'étaient jamais trouvés (silencieux —
  aucune erreur, juste un ID jamais détecté). `Indexer.buildEntry` et
  `EditorViewModel.refreshZettelkasten` doivent tous les deux lire
  `AppSettings.getInstance(...).compiledIdRegex()` (jamais
  `ZettelkastenLinks.DEFAULT_ID_REGEX` directement) pour rester cohérents
  entre l'indexation et l'éditeur. `compiledIdRegex()` retombe sur le motif
  par défaut si le texte saisi n'est pas une regex valide (`runCatching`,
  même logique défensive que le script QOwnNotes d'origine).
- **Cible d'un lien Zettelkasten = `Note.fileName` complet** (avec extension),
  jamais un nom "déshabillé" — cohérent avec le reste de l'appli qui affiche/
  compare toujours `fileName` tel quel (`BrowserScreen`, `SearchScreen`).
- **`data.Link` est clée par `fromDocumentUri`, pas par `fromNoteId`** :
  `notes.id` est régénéré à chaque réindexation (delete+insert, PK
  auto-générée), donc un FK stable sur l'ID ne survivrait pas à un simple
  save — même raisonnement que `NoteDao.deleteFtsByUri`/`deleteNoteByUri`.
  Toujours supprimer/réinsérer les liens d'une note en même temps que ses
  lignes `notes`/`notes_fts` (voir `Indexer.insertEntry`/`indexNote`).
- **Réparation de liens (`LinkRepair`) répare les *backlinks*, pas les liens
  sortants** : à l'ouverture d'une note, on cherche les *autres* notes qui la
  référencent avec un nom obsolète et on les réécrit — la note ouverte
  elle-même est exclue (`excludeDocumentUri`) pour ne jamais écraser un
  contenu potentiellement non sauvegardé dans l'éditeur en cours d'édition.
  L'action manuelle "réparer les liens" (icône dans `BrowserScreen`) fait un
  scan complet du dépôt et n'a pas cette contrainte.
- **Éditeur** : ne pas utiliser `BasicTextField` de Compose pour le texte des
  notes — pas virtualisé, ne passe pas à l'échelle sur de gros fichiers.
  Utiliser `FlingEditText` (AndroidView autour d'un `EditText` avec
  `DynamicLayout`).
- **Coloration syntaxique** : `SyntaxHighlighting.kt` reconnaît titres (via
  `Txt2TagsRegexes.title`/`numtitle`/`markdownHeading`), commentaires et
  gras/italique/souligné/barré (via `Txt2TagsRegexes.fontBold` etc.) — plus
  aucun marqueur dupliqué en dur : la banque de regex partagée est la seule
  source de vérité de la syntaxe (parseur ET éditeur). C'est une passe
  "regex par ligne" légère, pas un appel au parseur bloc complet — un futur
  moteur basé sur les rangs de l'AST (`Block`/`Inline` porteurs d'offsets)
  serait plus précis mais demande de faire porter la position source par
  chaque nœud, hors périmètre phase 3. Technique d'application inchangée :
  spans sur `Editable`, debounce 300 ms, calcul sur `Dispatchers.Default`
  (voir `EditorScreen.kt`).
- **Parseur txt2tags — simplifications assumées** (voir aussi le commentaire
  en tête de `Txt2TagsParser.kt`) :
  - pas de bloc "quote" (indentation par tabulation) ;
  - un item de liste = une ligne logique, pas de continuation multi-ligne
    (une ligne sans marqueur referme la/les liste(s) ouverte(s), pas de
    lookahead pour les listes "loose" à la txt2tags) ;
  - listes de définition (`: terme`) : le terme est reconnu, pas la
    description (qui vit normalement sur les lignes de continuation) ;
  - tableaux : cellules + ligne d'en-tête (`||`) reconnues, mais pas le
    colspan, l'alignement par cellule/colonne, ni les en-têtes verticaux
    (`|_`, `|/`) ;
  - pas de macros (`%%macroname`, `%%toc`) : les lignes `%%...` sont des
    commentaires ordinaires ;
  - preview : les images ne sont pas chargées (pas d'infra de chargement
    d'image depuis SAF), affichées comme espace réservé textuel ; les liens
    txt2tags classiques (`[label url]`) sont stylés mais pas cliquables (pas
    de résolution de note par nom sans ID). Les liens Zettelkasten
    `[[cible|zkId]]` (`ZkLink`, distinct de `Link`) sont eux cliquables dans
    la preview — résolus par `zkId` via `NoteDao.findByZkId`, voir
    `PreviewScreen.kt`/`EditorScreen.kt`. Pas de suivi de lien depuis
    l'éditeur en mode édition (texte brut, `FlingEditText` n'a pas de span
    cliquable) — seulement en mode aperçu.
  - `linkmark` (`[label url]`) ne supporte pas un label qui serait
    lui-même une image imbriquée (`[[img.png] url]`), cas rare de
    txt2tags d'origine.
- **Lecture/écriture de notes** : uniquement via
  `SafRepositoryAccess.readDocument`/`writeDocument` (`ContentResolver`,
  mode `"wt"` en écriture pour forcer la troncature — certains
  `DocumentsProvider` ne raccourcissent pas le fichier sans le `t`).
- **Index FTS (`notes_fts`) sans `contentEntity` Room** : la table virtuelle
  FTS4 est autonome (elle duplique nom/titre/corps/tags), pas liée à `notes`
  via le mode `contentEntity` de Room — ce mode demande de garder les deux
  tables synchronisées à la main de toute façon (Room ne le fait pas
  automatiquement), donc autant garder le modèle simple : `notes_fts.rowid`
  == `notes.id`, jointure explicite dans les requêtes. **Toujours supprimer
  les lignes de `notes_fts` avant celles de `notes`** (la sous-requête de
  suppression a besoin des lignes `notes` pour retrouver les `rowid`) — voir
  `NoteDao.deleteFts*`/`deleteNote*`.
- **Recherche FTS "préfixe"** : les requêtes utilisateur sont transformées en
  `terme*` par token (`buildMatchQuery` dans `SearchScreen.kt`), pas en
  correspondance exacte — sinon taper la moitié d'un mot ne renverrait rien.
  Les caractères hors alphanumérique/`_`/`-` sont filtrés pour éviter les
  erreurs de syntaxe MATCH.
- **Indexation résiliente aux fichiers réels** : `Indexer.indexRepository`
  isole chaque fichier dans son propre `runCatching` (lecture SAF + parsing
  + construction de la note) et journalise (`Log.e`) puis ignore les échecs
  plutôt que de laisser une exception remonter — un seul fichier avec une
  syntaxe qui fait planter le parseur (cas non couvert par les 45 tests
  unitaires, écrits sur des extraits synthétiques, pas sur du contenu
  utilisateur réel) ne doit jamais faire échouer l'indexation de tout le
  dépôt ni, pire, planter l'appli (exception non rattrapée dans une
  coroutine `viewModelScope.launch` = crash du process). Même logique pour
  `indexNote` côté éditeur : l'échec d'indexation ne doit jamais annuler une
  sauvegarde de fichier déjà réussie.
- **SAF/DB hors du thread principal** : tout travail impliquant
  `SafRepositoryAccess` (I/O bloquant via `ContentResolver`/`DocumentFile`,
  pas de variante suspend) ou `Indexer` doit être explicitement lancé sous
  `withContext(Dispatchers.IO)` — `viewModelScope.launch` seul utilise
  `Dispatchers.Main.immediate` par défaut, ce qui exécuterait cet I/O
  bloquant sur le thread principal (jank/ANR, et certains OEM/Play Protect
  peuvent le traiter en crash via StrictMode). Voir
  `RepositoryPickerViewModel.addRepository`, `BrowserViewModel.init`,
  `EditorViewModel.save` pour le pattern à suivre.
- **`takePersistableUriPermission` peut lever `SecurityException`** (flags
  demandés non accordés par le sélecteur système) — toujours dans un
  `runCatching`, jamais laissé remonter tel quel (voir
  `RepositoryPickerViewModel.addRepository`).
- **Réindexation incrémentale (`Indexer.indexRepository`)** : compare le
  `lastModified()` SAF réel de chaque fichier au `Note.lastModified` déjà en
  base — ne relit/reparse que les fichiers nouveaux ou modifiés, supprime les
  notes dont le fichier a disparu, laisse le reste intact (pas de
  delete-tout/reinsert-tout systématique). Corrige une régression de
  performance réelle (rapportée par l'utilisateur : ~20s à *chaque* ouverture
  d'un dépôt de 360 fichiers, y compris en rouvrant sans rien avoir modifié)
  causée par un rescan complet inconditionnel à chaque ouverture du
  navigateur. `mtime == 0L` (provider qui n'expose pas cette métadonnée)
  désactive prudemment le cache pour ce fichier plutôt que de risquer un
  contenu périmé indéfiniment. Reste "reconstructible" au sens de CLAUDE.md :
  une base vide traite tous les fichiers comme nouveaux, donc un scan complet
  correct reste toujours possible (ex. après suppression de `zettelium.db`).
  `Indexer.indexNote` (une seule note, déclenché après une sauvegarde
  réussie dans l'éditeur) suit le même principe : `Note.lastModified` stocke
  désormais le mtime réel du fichier (pas l'heure d'indexation — c'était un
  bug, `Note.lastIndexed` reste la seule colonne "heure d'indexation").
- **`SafRepositoryAccess.listNoteFiles()` fait une requête `ContentResolver`
  unique**, pas `DocumentFile.listFiles()` + getters par fichier.
  `androidx.documentfile` (`TreeDocumentFile`) ne met rien en cache : chaque
  accès à `.name`/`.isFile`/`.lastModified()` sur un `DocumentFile` obtenu via
  `listFiles()` redéclenche sa PROPRE requête SAF. Pour lister un dossier de
  360 fichiers, ça faisait 1000+ allers-retours Binder — suffisant à lui
  seul pour expliquer plusieurs secondes, même une fois la réindexation
  rendue incrémentale (ci-dessus). Remplacé par une requête directe sur
  `DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, ...)` avec une
  projection explicite (`COLUMN_DOCUMENT_ID`/`COLUMN_DISPLAY_NAME`/
  `COLUMN_MIME_TYPE`/`COLUMN_LAST_MODIFIED`), qui ramène ça à un seul
  aller-retour quel que soit le nombre de fichiers. Retourne `NoteFile(uri,
  name, lastModified)` — un type léger porteur des champs déjà lus par la
  requête — plutôt que des `DocumentFile`, pour que les appelants
  (`Indexer`, `BrowserScreen`) n'aient pas non plus à re-déclencher une
  requête par accès. `SafRepositoryAccess.lastModified(context, uri)` (une
  seule note, dans `Indexer.indexNote`) reste sur `DocumentFile` — un seul
  fichier, pas de N+1 possible.
- **`AndroidManifest.xml` : `android:windowSoftInputMode="adjustResize"`**
  sur `MainActivity` — sans ce flag (absent avant, résolu en `adjustPan` par
  défaut), toute la fenêtre panote à l'ouverture du clavier virtuel au lieu
  de seulement redimensionner la zone de contenu, ce qui pousse la barre
  d'appli hors champ. Avec `adjustResize`, le `topBar` de `Scaffold` reste
  simplement en dehors de la zone redimensionnée — aucun traitement
  d'insets spécifique n'est nécessaire pour lui.
- **Espace virtuel clavier dans l'éditeur** (`EditorScreen.kt`, repris de
  `writhdeck-android`) : `Scaffold` ne redimensionne son contenu que par les
  barres système (status/nav), jamais par l'IME — sans compensation, le
  clavier recouvre le bas du texte et la dernière ligne devient inatteignable
  au scroll. `extraBottomPx = (WindowInsets.ime.getBottom(density) -
  padding.calculateBottomPadding().roundToPx()).coerceAtLeast(0)` est calculé
  en contexte composable (pas dans la lambda `update` de l'`AndroidView`, qui
  n'est pas `@Composable` — `WindowInsets.ime` ne peut être lu que côté
  composable) puis capturé par la lambda pour être ajouté au padding bas de
  `FlingEditText`. Recalculé à chaque recomposition, donc suit
  l'ouverture/fermeture du clavier en direct.
- **Confirmation avant de quitter l'éditeur avec des modifications non
  enregistrées** : la flèche retour de la barre d'appli et le bouton/geste
  retour Android (intercepté via `BackHandler`) partagent la même fonction
  `handleBack()` — affiche un dialogue ("Enregistrer les modifications ?" /
  Enregistrer / Ne pas enregistrer / Annuler) si `dirty == true`, sort
  directement sinon (rien à perdre). Avant, les deux sauvegardaient
  silencieusement puis quittaient sans demander. `EditorViewModel.save()`
  accepte un callback `onSaved` optionnel (appelé une fois l'écriture
  effectivement terminée, ou immédiatement s'il n'y avait rien à
  sauvegarder) — le bouton "Enregistrer" du dialogue s'en sert pour ne
  naviguer en arrière qu'après l'écriture réelle, pas en même temps que le
  lancement d'une coroutine non attendue (l'ancien code appelait `onBack()`
  juste après avoir lancé `save()`, sans attendre).
- **`AppSettings.autosaveEnabled` défaut à `false`** (pas `true`) : retour
  d'usage réel — la sauvegarde périodique surprenait plus qu'elle
  n'aidait une fois le bouton "Enregistrer" manuel et la confirmation de
  sortie en place. Réglable dans Réglages, mais opt-in désormais.
- **Feedback visuel pour les actions longues sur `BrowserScreen`**
  (`BrowserViewModel.isRepairingLinks`) : "réparer les liens" relit le
  contenu de *chaque* note du dépôt (pas de cache incrémental comme
  `Indexer.indexRepository` — il doit vérifier les liens entrants de toutes
  les notes, pas seulement celles qui ont changé), donc peut prendre
  plusieurs secondes sur un gros dépôt. Sans indicateur de chargement,
  l'action semblait "ne rien faire". Toute action de ce genre (bouton qui
  déclenche un scan complet plutôt qu'une opération ponctuelle) doit exposer
  un état "en cours" et désactiver le déclencheur pendant l'exécution.
- **Tri des notes (`AppSettings.noteSortOrder`)** : NAME (défaut, ordre déjà
  fourni par `listNoteFiles()`) ou LAST_MODIFIED (tri sur le champ
  `NoteFile.lastModified` déjà récupéré par la requête SAF groupée — pas de
  requête supplémentaire). Réglage global, pas par dépôt.
- **`BrowserViewModel.init` : une seule coroutine, pas deux.** Avant : une
  coroutine pour charger la liste affichée, une autre (indépendante) pour
  déclencher `Indexer.indexRepository` — chacune refaisait son propre
  `repositoryDao().getById(repositoryId)`. Fusionné pour réutiliser le même
  `Repository` et réduire le travail Room/SAF concurrent au moment précis où
  l'utilisateur commence à faire défiler la liste (retour utilisateur :
  "le scroll n'est pas fluide, ça donne l'impression que l'app rame"). Le
  scan d'indexation reste lancé en arrière-plan (`launch` imbriqué, pas
  bloquant), donc du travail concurrent subsiste par nature — non vérifié
  que ça élimine complètement la saccade perçue, pas de profileur disponible
  dans cet environnement (pas de device/émulateur).
- **`Repository.includeExtensionInLinks` (par dépôt, défaut `false`)** :
  contrôle si `ZettelkastenLinks.linkTarget(fileName, includeExtension)`
  garde l'extension de fichier dans la cible d'un lien `[[cible|zkId]]`.
  Sans ça, la réparation de liens réécrivait toujours `note.fileName`
  complet (avec `.txt`), cassant l'interopérabilité avec des outils tiers
  (QOwnNotes, Zettelnotes) qui résolvent leurs liens wiki sans extension.
  Tous les points qui *formatent* une cible de lien doivent passer par
  `linkTarget()`, jamais `note.fileName` brut : `LinkRepair.repairAllLinks`
  (calcule `currentTargetByZkId`), `EditorViewModel.refreshZettelkasten`
  (calcule `currentTarget` pour `repairBacklinksFor`), et le sélecteur
  d'insertion de lien de l'éditeur (`ZkLinkPickerDialog.onPick`). En
  revanche `LinkRepair.repairBacklinksFor` lui-même ne connaît pas ce
  réglage : il reçoit `currentTarget` déjà formaté par l'appelant — c'est
  volontairement l'appelant qui porte la responsabilité du formatage, pas la
  fonction de bas niveau qui réécrit le texte.
- **`AppDatabase` v4 -> v5 : vraie `Migration`, pas
  `fallbackToDestructiveMigration()`.** `repositories` contient maintenant de
  la donnée utilisateur non triviale à reconstruire (quel dossier SAF est
  enregistré) — voir le commentaire de tête de `AppDatabase.kt`. `MIGRATION_4_5`
  fait un simple `ALTER TABLE ... ADD COLUMN` ; `Note`/`NoteFts`/`Link`
  restent sur le fallback destructeur (projection reconstructible par un
  scan de dépôt, voir `Indexer`). Précédent à suivre pour tout futur
  changement de schéma sur `Repository` : écrire une vraie migration plutôt
  que de compter sur le fallback.
- **Options du dépôt regroupées dans un dialogue** (`RepositoryOptionsDialog`
  dans `BrowserScreen.kt`), pas des icônes isolées dans la barre d'appli :
  renommer (`BrowserViewModel.renameRepository`), réparer les liens
  (`repairLinks`, inchangé), et `includeExtensionInLinks`. Déclenché par une
  icône `MoreVert` ("⋮") en bout de barre d'appli (après Recherche) — demande
  explicite de positionnement "à l'extrême droite". `BrowserViewModel.state`
  n'étant pas réactif (chargé une fois via coroutine, pas un `Flow` Room
  comme `RepositoryPickerViewModel.repositories`), toute écriture faite
  depuis ce dialogue (`updateRepository`) doit aussi mettre à jour `state`
  à la main pour que l'UI reflète le changement sans quitter/rouvrir l'écran.
- **Police de l'éditeur configurable** (`AppSettings.editorFontFamily`/
  `editorFontSizeSp`, `ui/EditorFonts.kt` pour la liste `EDITOR_FONTS`) —
  porté depuis `writhdeck-android/AppConfig.kt`, mêmes alias de police
  Android génériques (`monospace`, `sans-serif-condensed`, ...) résolus par
  `Typeface.create(familyName, style)` (aucune police embarquée dans l'APK).
  Réglage global (pas par dépôt) — c'est une préférence d'affichage
  personnelle, pas liée au contenu d'un dépôt particulier. Appliqué à la fois
  dans `factory` (création initiale de `FlingEditText`) et `update` (pour
  suivre un changement fait dans Réglages pendant que l'écran éditeur reste
  en arrière-plan). Version simplifiée par rapport à writhdeck-android : pas
  de `FontManager`/scan de dossiers de polices custom, non demandé ici.
- **Détection de modification externe (`EditorState.Loaded.baselineMtime`,
  `ExternalConflict`)** : `baselineMtime` est le mtime SAF du fichier tel que
  vu à la dernière lecture/écriture *par Zettelium* — pas mis à jour par un
  processus externe. Avant chaque sauvegarde (`EditorViewModel.save`) et à
  la reprise de l'activité (`checkForExternalChanges`, appelé depuis
  `LifecycleEventEffect(Lifecycle.Event.ON_RESUME)` dans `EditorScreen`), le
  mtime réel du fichier est comparé à `baselineMtime` :
  - égaux (ou `diskMtime == 0L`, provider sans mtime fiable — même logique
    prudente que l'indexation incrémentale) : rien à faire ;
  - différents et **pas** de modification locale non enregistrée (`!dirty`) :
    rechargement silencieux (`reloadFromDisk`) — rien à perdre ;
  - différents et modification locale en cours : `externalConflict` est levé
    (dialogue "Fichier modifié en dehors de Zettelium"), la sauvegarde est
    mise en attente. Trois issues : "Écraser avec mes modifications"
    (`resolveConflictOverwrite`, poursuit via `performSave` le callback
    `onSaved` en attente — ex. `onBack()` d'un flux de sortie), "Recharger"
    (`resolveConflictReload`, abandonne les modifications locales, **ne**
    poursuit **jamais** le `onSaved` en attente — l'utilisateur doit rester
    voir le contenu rechargé, pas quitter dessus), "Annuler"
    (`dismissConflict`, ne fait rien, l'utilisateur décide plus tard).
  - `performSave` (corps commun à `save`/`resolveConflictOverwrite`) relit le
    mtime juste après l'écriture pour remettre `baselineMtime` à jour —
    sinon notre propre sauvegarde se ferait passer pour une modification
    externe au prochain contrôle.
- **Recherche scoping** : par dépôt courant, pas inter-dépôts — cohérent avec
  le reste de la navigation (`RepositoryPicker` -> `Browser` -> ...). À
  reconsidérer si le besoin de recherche cross-dépôts se manifeste.
- **Réglages par dépôt (`Repository.colorTag`) : Room, pas un fichier
  `.zettelium.ini`/JSON par dépôt.** PLAN.md section 2 envisageait un fichier
  de config par dépôt (marqueurs de titre, thème...), mais la seule syntaxe
  txt2tags supportée est fixe (pas de marqueurs configurables, voir CLAUDE.md
  "Markdown n'est supporté que pour les titres ATX"), donc le seul réglage
  "par dépôt" concret en phase 6 est une préférence UI (couleur
  d'identification) — même exception déjà documentée pour les favoris,
  inutile d'ajouter une couche SAF/JSON pour ça. À réévaluer si un vrai
  besoin de config par dépôt apparaît (auquel cas un fichier séparé
  redeviendrait pertinent, cette fois pour de la donnée qui doit survivre à
  `fallbackToDestructiveMigration()`).
- **`AppSettings` est un singleton `mutableStateOf` (pas un `Flow`/DataStore)** :
  trois réglages scalaires (thème, couleur dynamique, autosave), lecture/
  écriture synchrone sur `SharedPreferences` depuis le thread principal —
  `DataStore` serait une dépendance et une asynchronie inutiles ici. Les
  composables lisent l'état via `by settings.xxx` (délégué `MutableState`),
  recomposent automatiquement sur changement car l'instance est partagée
  (`getInstance`, même pattern que `AppDatabase`).
- **Sauvegarde automatique de l'éditeur** : debounce ~2s dans
  `EditorViewModel.updateContent` (même idée que le debounce de coloration
  syntaxique, voir `EditorScreen.kt`), gated par
  `AppSettings.autosaveEnabled`. Le bouton "Enregistrer" manuel reste
  toujours actif et annule le timer d'autosave en attente.
- **`BackupManager.backup` utilise le mimeType `"application/octet-stream"`**,
  pas `"text/plain"`, pour `DocumentFile.createFile` : certains
  `DocumentsProvider` SAF ajoutent l'extension canonique du mimeType donné
  au nom de fichier demandé s'il ne la porte pas déjà (`.txt` pour
  `text/plain`), ce qui duplique l'extension déjà présente dans le nom de
  sauvegarde horodaté (`note.md` → `note.md.txt`). `application/octet-stream`
  n'a pas d'extension canonique donc n'est pas concerné par ce piège. Le nom
  réellement créé (`DocumentFile.name`) est quand même renvoyé à l'utilisateur
  (snackbar) plutôt que supposé identique au nom demandé, au cas où un
  provider particulier le modifierait quand même.
- **`DocumentsContract.createDocument`/`DocumentFile.createFile` sur un nom déjà pris** :
  ni erreur ni écrasement — le `DocumentsProvider` suffixe silencieusement
  (`photo.jpg` → `photo (1).jpg`) et renvoie l'URI du NOUVEAU fichier créé sous ce nom
  suffixé. À prendre en compte partout où le nom réellement créé compte (toujours relire
  `DocumentFile.name`/le nom renvoyé, jamais supposer qu'il est identique au nom demandé) —
  voir `SafRepositoryAccess.copyFileInto` (sélecteur d'image de l'éditeur, round 55,
  HISTORY.md), qui s'appuie explicitement sur ce comportement (deux images homonymes
  copiées dans le même dossier ne doivent jamais s'écraser l'une l'autre).
- **Documentation continue** : toute décision non triviale prise en cours
  d'implémentation doit être ajoutée à `CLAUDE.md` (si structurante) ou à ce
  fichier (si c'est une convention/pattern de code). Ne pas laisser la
  documentation devenir obsolète (writhdeck-android a un `SKILLS.md` périmé
  qui décrit un moteur JNI/Tcl supprimé — éviter ce piège ici).
- **Internationalisation (FR/EN, PLAN.md phase 6ter)** — règle à suivre pour
  toute nouvelle chaîne visible par l'utilisateur ajoutée désormais :
  - **Jamais de littéral de texte en dur dans un composable** — toujours
    `stringResource(R.string.xxx)`, avec l'entrée correspondante ajoutée
    dans **les deux** `res/values/strings.xml` (français, langue par
    défaut) et `res/values-en/strings.xml` (anglais). `app_name` est la
    seule exception (nom de marque, jamais traduit).
  - **`stringResource` ne peut être appelé qu'en contexte composable** — un
    `enum class` ou une liste top-level non-`@Composable` (ex. `SearchMode`
    dans `SearchScreen.kt`, `EditorFont`/`EDITOR_FONTS` dans
    `EditorFonts.kt`) ne peut donc pas porter un `label: String` en dur ;
    porter un `labelRes: Int` (ID de ressource) à la place, résolu par
    `stringResource(x.labelRes)` au point d'affichage.
  - **Un callback exécuté dans une coroutine (snackbar, résultat différé)
    n'est pas non plus un contexte composable** — résoudre la chaîne (ou le
    gabarit `%1$s`/`%1$d`) *avant* de lancer la coroutine, dans le corps du
    composable, puis capturer la valeur déjà résolue dans le callback (voir
    `backupCreatedTemplate`/`noNoteForIdTemplate` dans `EditorScreen.kt`,
    `linksRepairedTemplate` dans `BrowserScreen.kt`). Utiliser
    `String.format(template, arg)` pour les gabarits avec placeholder
    (`%1$s`/`%1$d`), plutôt que `stringResource(id, arg)` dans ce cas précis
    (cette dernière forme n'est utilisable qu'en contexte composable, donc
    inadaptée ici par construction).
  - **Nom des langues dans le sélecteur (Réglages > Langue)** :
    volontairement **pas** traduit — "Français"/"English" s'affichent
    toujours dans leur propre langue (convention universelle des
    sélecteurs de langue), pas dans la langue actuellement affichée. Voir
    `AppLanguage.nativeLabel` dans `SettingsScreen.kt`.
  - **Changement de langue via `AppCompatDelegate.setApplicationLocales()`**
    (`AppSettings.appLanguage`/`setAppLanguage`), pas le
    `attachBaseContext`/`Configuration.setLocale()` manuel de
    `writhdeck-android` — déviation délibérée : l'API AndroidX moderne gère
    seule la persistance (pas besoin de dupliquer dans `SharedPreferences`
    comme les autres réglages — `appLanguage` n'est qu'un miroir observable
    Compose de l'état d'`AppCompatDelegate`, lu une fois à la construction
    via `getApplicationLocales()`), la resynchronisation avec Réglages
    système (Android 13+), et la recréation automatique de toutes les
    activités. Cette dernière garantie n'est documentée par Google que pour
    `AppCompatActivity` — `MainActivity` en hérite désormais (plus
    `ComponentActivity` nu) spécifiquement pour ça.
  - `values-fr` n'existe pas : le français est la langue par défaut
    (`res/values/strings.xml`, sans qualificateur régional), cohérent avec
    le reste du projet qui est rédigé en français.
- **Table des matières (`Txt2TagsToc`)** : scan séparé du texte, pas un champ
  de position sur `Heading` — `Heading` est une `data class` comparée par
  égalité structurelle dans `Txt2TagsParserTest`, y ajouter une position
  casserait ces tests pour un gain marginal. `Txt2TagsToc.build` reprend
  volontairement *exactement* la même précédence de regex que
  `Txt2TagsParser.matchHeading` (title, puis numtitle, puis
  markdownHeading) — c'est ce qui garantit que les entrées de TOC
  correspondent 1 pour 1, dans le même ordre, aux blocs `Heading` produits
  par le parseur pour le même document ; si un jour `matchHeading` change
  d'ordre de précédence ou de regex, `Txt2TagsToc` doit suivre à l'identique
  sous peine de désynchroniser `headingBlockIndices` dans `EditorScreen.kt`
  (la navigation en mode aperçu sauterait au mauvais bloc).
- **Navigation TOC en édition : `FlingEditText.setSelection(charOffset)`
  suffit, aucun calcul de scroll manuel.** `FlingEditText` gère son propre
  `scrollY` comme un `EditText` natif autonome (pas dans un `ScrollView`,
  voir sa doc de tête) : le comportement standard `TextView`/`Editor`
  d'Android fait défiler la vue pour rendre le curseur visible dès que la
  sélection change. Repris à l'identique de `writhdeck-android` (même
  widget custom, même comportement, voir CLAUDE.md). En aperçu (Compose),
  ce mécanisme n'existe pas nativement : `PreviewContent` doit exposer un
  `LazyListState` hissé par l'appelant (`EditorScreen`) pour piloter
  `animateScrollToItem(blockIndex)` explicitement.
- **Feuilles modales à liste : toujours `LazyColumn`, jamais `Column` +
  `forEach`.** `ModalBottomSheet` fournit des contraintes de hauteur
  bornées à son contenu (contrairement à `AlertDialog`, qui dimensionne à
  son contenu et a donc besoin d'un `heightIn(max = ...)` explicite sur son
  `LazyColumn`, voir `ZkLinkPickerDialog` dans `EditorScreen.kt`) — un
  `LazyColumn` sans modifier de taille explicite défile déjà correctement
  dedans. `TocPanel.kt`/`BacklinksPanel.kt` utilisaient un `Column` +
  `forEach` (pas de défilement) jusqu'à ce qu'un retour utilisateur signale
  que les dernières entrées devenaient inatteignables sur un document/dépôt
  avec beaucoup d'entrées — corrigé dans les deux.
- **`DateFormat` (dernière modification affichée par fichier dans
  `BrowserScreen`) : une seule instance mémoïsée (`remember`) pour toute la
  liste, jamais reconstruite par ligne** — `DateFormat.getDateTimeInstance`
  fait une recherche de données de locale à chaque construction, coût réel
  si répété par `ListItem` à chaque recomposition. Utilise le format
  localisé de l'utilisateur (`Locale.getDefault()`), pas un motif fixe en
  dur — cohérent avec le travail d'internationalisation (round 6) : la date
  doit s'afficher selon les conventions de la langue active, pas
  toujours au format français.
- **Défilement peu fluide du navigateur de dépôt (`BrowserScreen`) : cause
  identifiée au round 10 (accès `adb` débloqué entre-temps, `plugdev`
  réglé côté utilisateur) — ce n'était pas un bug de code.**
  `dumpsys gfxinfo com.zettelium.app` sur le build **debug** installé :
  ~27 % de frames saccadées, "Slow UI thread" sur 95 % d'entre elles,
  90ᵉ percentile **GPU** à 4 ms seulement (donc pas un problème de rendu).
  `adb shell top -H -p <pid>` pendant un scroll : thread UI à 70-100 % d'un
  cœur **avec "Jit thread pool" simultanément à 35-40 %** (compilation JIT
  à la volée), tous les threads IO/arrière-plan (dont l'indexeur) à ~0 % —
  écarte l'hypothèse de contention avec `Indexer` malgré la théorie plausible
  (jamais vérifiée avant ce round). Un build **release** signé localement
  (`apksigner` + keystore debug, car le projet n'a pas de `signingConfig`
  de prod — voir `build.gradle.kts`) installé sur le même device : **plus
  aucune saccade perceptible**. Conclusion : coût de compilation/exécution
  du bytecode Compose en build debug (`debuggable=true`, pas de baseline
  profile) sur ce device bas/moyen de gamme, pas un défaut du code de
  `BrowserScreen`. **Toujours juger la fluidité du scroll sur un build
  release, jamais sur `assembleDebug`** — les 5 rounds précédents de
  relecture de code n'avaient rien à trouver côté app pour cause.
  Procédure de test release sans `signingConfig` de prod dans le repo :
  `./gradlew assembleRelease` puis
  `apksigner sign --ks ~/.android/debug.keystore --ks-pass pass:android
  --key-pass pass:android --ks-key-alias androiddebugkey <apk>` avant
  `adb install` (nécessite `adb uninstall` d'abord si un build debug est
  déjà installé — signatures différentes, incompatible avec `-r`).
- **Notes chiffrées (`crypto/NoteCrypto.kt`, format `qon-crypto: 2`) : PBKDF2-
  HMAC-SHA1 réimplémenté à la main, pas `SecretKeyFactory.getInstance(
  "PBKDF2WithHmacSHA1")`** — ce dernier prend le mot de passe en `char[]`
  (API `PBEKeySpec`), et la conversion char[]→octets qu'un provider JCE
  applique en interne pour un mot de passe non-ASCII (accents) n'est pas
  garantie identique à l'UTF-8 utilisé par Qt/Botan côté QOwnNotes
  (`QString::toStdString()`). L'implémentation manuelle (RFC 8018, via
  `javax.crypto.Mac` "HmacSHA1") encode le mot de passe en UTF-8
  explicitement, éliminant cette ambiguïté — décision prise en traduisant
  `botanwrapper.cpp` (`EncryptV2`/`DecryptV2`), pas vérifiée empiriquement
  faute de note QOwnNotes réelle chiffrée avec un mot de passe accentué
  disponible pour ce test. `AES/CBC/PKCS5Padding` (JCE) est en revanche
  bien équivalent à `AES-256-CBC-PKCS7` (Botan) — PKCS5/PKCS7 ne diffèrent
  que par nom pour un bloc de 16 octets.
- **`NoteCrypto.buildDecryptedText` n'est PAS un aller-retour parfait sur les
  espacements** : QOwnNotes insère toujours une ligne vide séparatrice avant
  le commentaire d'avertissement à l'encryption (`encryptNoteText`), et son
  retrait au déchiffrement n'en efface qu'une — une ligne vide
  supplémentaire par rapport au texte original avant chiffrement subsiste
  après un cycle chiffrer→déchiffrer. Vérifié fidèle à
  `Note::getDecryptedNoteText` (note.cpp) telle qu'elle existe réellement
  dans QOwnNotes (pas une régression de la traduction Kotlin) — voir
  `NoteCryptoTest` pour le comportement exact attendu.
- **Le mot de passe de note chiffrée n'est jamais persisté** (ni
  `SharedPreferences`, ni Room, ni `DurableConfigSync`) — gardé en RAM dans
  un champ privé d'`EditorViewModel` (`cryptoPassword`, hors de
  `EditorState` pour ne jamais apparaître dans un `toString()`/log
  accidentel), redemandé à chaque ouverture de note. Décision utilisateur
  explicite (pas de compromis "mémorisé pour la session").

---

## Build / lancer / tester

- Build debug : `./gradlew assembleDebug` (APK dans
  `app/build/outputs/apk/debug/`).
- Installer sur device/émulateur connecté : `./gradlew installDebug`.
- **Bug connu (non corrigé, découvert round 10) dans `build.gradle.kts`** :
  `applicationVariants.all { outputs.all { ... outputFileName = ... } }` est
  posé à l'intérieur de *chaque* bloc `debug {}`/`release {}` de
  `buildTypes`, alors que `applicationVariants` est une collection globale
  à tous les variants — le bloc `release` (évalué en second) écrase donc le
  nom de fichier choisi par le bloc `debug` pour le variant debug aussi.
  Résultat observé : `app/build/outputs/apk/debug/zettelium-release.apk`
  (le nom du fichier ne reflète pas le variant du dossier qui le contient —
  c'est bien le build debug, juste mal nommé). Se fier au dossier
  (`debug/` vs `release/`), pas au nom de fichier, ou vérifier via
  `apksigner verify --print-certs` / `dumpsys package <app> | grep
  DEBUGGABLE`.
- Tests unitaires : `./gradlew test` (77 tests) — couvre le parseur txt2tags
  (`app/src/test/java/com/zettelium/app/parser/`), cas dérivés de
  `txt2tags_perl/t/02_regexes.t` et `txt2tags_perl/t/data/marks/*.t2t` (voir
  `PLAN.md` section 6), adaptés pour vérifier l'AST plutôt qu'une sortie
  HTML/multi-cible, y compris la reconnaissance de `ZkLink` (distincte de
  `Link`) ; `TagExtractor` (extraction `#tag`) ; `ZettelkastenLinks`
  (génération/détection d'ID, parsing/réparation de `[[fichier|id]]`, y
  compris le cas piège "ID référencé confondu avec l'ID propre") ;
  `Txt2TagsToc` (niveaux/titres/offsets de caractère) ; `EditorFormatting`
  (round 10 — fonctions pures du menu contextuel de l'éditeur : encadrement
  inline bascule-vers-déballage, préfixe de ligne, titre à bascule).
  `Indexer`/`NoteDao`/`LinkDao`/`LinkRepair`/`AppSettings`/`BackupManager`
  (phases 4-6) n'ont pas encore de tests — dépendent de Room/SAF/
  `SharedPreferences` (Context Android), donc tests instrumentés
  (`androidTest`, à mettre en place) plutôt que tests JVM purs.
- Pas de flavors `free`/`full` — un seul `applicationId`
  (`com.zettelium.app`). Pas de distribution payante prévue (voir
  `PLAYSTORE.md` pour la fiche Play Store — textes prêts, mais captures
  d'écran/feature graphic encore à produire sur device réel).
- Icône de lancement : `app/src/main/res/drawable/ic_launcher_foreground.xml`
  (fiche + glyph liens) + `ic_launcher_monochrome.xml` (silhouette simplifiée
  pour le thème Android 13+ "Material You" — pas de détails internes, voir
  commentaire dans le fichier pour pourquoi peindre en transparent ne suffit
  pas à "découper" un trou).
- Room utilise **KSP** (pas kapt) pour la génération du DAO
  (`com.google.devtools.ksp`, aligné sur Kotlin 2.0.20).
- Quirk connu hérité du pattern `applicationVariants.all` copié de
  writhdeck-android : le nom de fichier de sortie (`outputFileName`) du bloc
  `release` écrase celui du bloc `debug` (API Variant historique, callback
  global). L'APK debug s'appelle donc aussi `zettelium-release.apk` — cosmétique
  seulement, le contenu est bien la variante debug. Confirmé présent aussi
  dans writhdeck-android ; pas corrigé pour rester au plus près du gabarit de
  référence.

---

## Sources externes utilisées comme référence de portage

- `~/src/scite/sexpr_eval.lua` — algorithme (tokenizer/parser/évaluateur) de
  `ui/SExprEval.kt`, port direct de l'extension Lua SciTE vers Kotlin.
- `../writerdeck/writhdeck-android/` — éditeur virtualisé (`FlingEditText`),
  technique de spans pour la coloration syntaxique, schéma de version daté.
- `../txt2tags-ports/txt2tags-ports/txt2tags3_mod/` — vocabulaire regex et
  architecture du parseur txt2tags à porter en Kotlin.
- `../txt2tags-ports/txt2tags-ports/txt2tags_perl/t/` — suite de tests à
  transposer en tests unitaires Kotlin du parseur.
- `../qownnotes-scripts/luginf/qownnotes-scripts/zettelkasten/zettelkasten.qml` —
  modèle de génération/détection d'ID et de réparation de liens.
- `pbek/QOwnNotes` (GitHub, `src/entities/note.cpp` + `src/libraries/botan/botanwrapper.cpp`,
  fonctions `encryptNoteText`/`decryptEncryptedNoteText`/`EncryptV2`/`DecryptV2`) — format
  d'enveloppe et primitives exactes des notes chiffrées `qon-crypto: 2`, portées dans
  `crypto/NoteCrypto.kt`. Pas un dépôt local (contrairement aux autres références de cette
  liste) : code lu une seule fois via `raw.githubusercontent.com` pour extraire l'algorithme,
  non gardé comme dépendance de portage continue.
