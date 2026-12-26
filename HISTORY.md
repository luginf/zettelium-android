# Zettelium — historique détaillé

Journal chronologique complet des phases de développement (1 à 6) puis de
chaque round de retour utilisateur/évolution post-lancement (rounds 1 à 43+).
Extrait de `CLAUDE.md` pour l'alléger — `CLAUDE.md` garde les décisions
structurantes et l'état courant, ce fichier garde le détail du "pourquoi" de
chaque changement (cause identifiée, correctif, alternative écartée).

À consulter avant de reproposer une fonctionnalité ou de rouvrir un sujet
déjà tranché (ex. saccade de défilement round 3/8/9/10, migrations Room
round 16, notes chiffrées round 27/38/42, greffons JS round 39/40).

Phases 1 à 6 implémentées (2026-07-03) — plan complet (voir PLAN.md section 8).

- Phase 1 (squelette + stockage SAF multi-dépôts) : projet
  Gradle/Kotlin/Compose, Room (entité `Repository`), écran de gestion des
  dépôts (ajout via `ACTION_OPEN_DOCUMENT_TREE`, liste, suppression),
  navigateur de fichiers par dépôt (`SafRepositoryAccess` + `DocumentFile`).
- Phase 2 (éditeur) : `FlingEditText` porté depuis writhdeck-android
  (défilement à inertie, curseur dessiné à la main), lecture/écriture de
  notes via SAF (`ContentResolver`, mode `"wt"`).
- Phase 3 (parseur txt2tags) : banque de regex portée depuis
  `txt2tags3_mod/regexes.py` (`parser/Txt2TagsRegexes.kt`), AST
  `Block`/`Inline` (`Txt2TagsAst.kt`), parseur inline récursif
  (`Txt2TagsInline.kt`) et parseur bloc à machine d'états
  (`Txt2TagsParser.kt` — titres, paragraphes, commentaires, listes
  imbriquées, tableaux, blocs de code, liens/images). 38 tests unitaires
  dérivés de `txt2tags_perl/t/`. Rendu preview natif Compose
  (`ui/PreviewScreen.kt`) branché dans l'éditeur (bouton bascule
  édition/aperçu). La coloration syntaxique de l'éditeur est désormais
  pilotée par la même banque de regex que le parseur (plus de duplication
  ad-hoc — voir SKILLS.md pour les simplifications assumées : pas de bloc
  quote, pas de continuation multi-ligne dans les listes, tableaux sans
  colspan, pas de macros).
- Phase 4 (recherche) : entités Room `Note`/`NoteFts` (FTS4, table virtuelle
  autonome — pas de `contentEntity` Room, jointure manuelle sur `rowid`),
  `Indexer` (scan complet d'un dépôt à l'ajout/ouverture, réindexation
  incrémentale d'une note au save), `TagExtractor` (`#tag` inline, convention
  Zettelium hors syntaxe txt2tags), `SearchScreen` à 3 modes (nom/contenu/
  `#tag`) scopée au dépôt courant. Titre indexé = premier titre trouvé, sinon
  premier paragraphe, sinon nom de fichier.
- Phase 5 (fonctions Zettelkasten) : `ZettelkastenLinks` (génération d'ID
  horodaté 14 chiffres, détection dans nom de fichier puis contenu en
  retirant d'abord les liens existants, parsing/formatage/réparation de
  `[[cible|zkId]]`) ; `Note.zkId` + nouvelle entité Room `Link` (backlink,
  clé par `fromDocumentUri` — pas par `noteId`, régénéré à chaque
  réindexation) alimentées par `Indexer` en même temps que `notes`/`notes_fts` ;
  `LinkRepair` réécrit les liens `[[ancienNom|id]]` obsolètes — à l'ouverture
  d'une note (backlinks seulement) et via une action manuelle "réparer les
  liens" scope dépôt (icône dans `BrowserScreen`) ; `BacklinksPanel` (feuille
  modale depuis l'éditeur) ; insertion d'ID et de lien (sélecteur filtrable)
  depuis la barre d'outils de l'éditeur.

- Phase 6 (finitions) : `AppSettings` (SharedPreferences — thème système/
  clair/sombre, couleur dynamique Material You sur Android 12+, sauvegarde
  automatique), `ZetteliumTheme` (palette de repli + couleur dynamique),
  `SettingsScreen` (nouvel écran, accessible depuis l'icône réglages de
  `RepositoryPickerScreen`) ; `Repository.colorTag` (préférence UI par
  dépôt — couleur d'identification, sélecteur à palette fixe, teinte la
  barre d'appli de `BrowserScreen`) ; sauvegarde automatique débounced dans
  l'éditeur (`AppSettings.autosaveEnabled`, toujours en plus du bouton
  manuel) ; `BackupManager` (copie horodatée manuelle dans `<dépôt>/backups/`
  via SAF, action dans le menu de l'éditeur) ; icône de lancement finalisée
  (fiche + glyph liens, variante monochrome Android 13+) ; `PLAYSTORE.md`
  (fiche Play Store, textes prêts — captures d'écran/feature graphic encore
  à produire sur device réel).

`./gradlew assembleDebug` et `./gradlew test` passent (56 tests — la couche
phase 6 dépend du Context Android comme les phases 4-5, pas de tests JVM
purs supplémentaires). Pas encore de dépôt git — ne pas supposer qu'une
phase est terminée sans vérifier l'état réel de l'arborescence (`PLAN.md`
section 8 pour le détail du phasage). Aucune étape du plan n'est testée sur
device réel par Claude (pas d'émulateur dans cet environnement) — à
confirmer par l'utilisateur sur son propre matériel avant de considérer le
plan "vraiment" terminé.

**Corrections post-phase-6 (2026-07-03, retour de test réel), tests réels
sur ~360 fichiers** :
- Réindexation incrémentale (`Indexer.indexRepository` comparait un mtime
  factice — voir "Réindexation incrémentale" dans SKILLS.md) : réouvrir un
  dépôt de 360 fichiers prenait ~20s *à chaque fois*, y compris sans aucune
  modification. Corrigé en comparant le mtime SAF réel de chaque fichier.
- Détection d'ID Zettelkasten rendue configurable
  (`AppSettings.idPattern`) : le motif `\d{14}` codé en dur ne matchait pas
  un format d'ID contenant des lettres (ex. `id20260702x143012`, généré par
  un format à la `id%Y%M%Dx%h%m%s`), donc `Note.zkId` restait `null` et les
  backlinks n'étaient jamais trouvés pour ces notes — silencieusement, sans
  erreur. Réglable dans Écran réglages > Zettelkasten.
- Les liens `[[cible|zkId]]` sont désormais reconnus comme un inline
  distinct (`ZkLink`, pas confondu avec `Link` de `[label url]`) et
  cliquables dans la preview (résolution par `zkId`, pas par nom — voir
  SKILLS.md). Pas de suivi de lien en mode édition (texte brut).
- **Le vrai goulet d'étranglement de "20s à l'ouverture" n'était pas
  seulement le reparsing** : `DocumentFile.listFiles()` + les getters
  `.name`/`.isFile`/`.lastModified()` déclenchent chacun leur propre requête
  `ContentResolver` (pas de cache dans `TreeDocumentFile`), donc énumérer un
  dossier de 360 fichiers coûtait 1000+ allers-retours Binder à lui seul,
  même après avoir sauté la lecture/le parsing des fichiers inchangés.
  `SafRepositoryAccess.listNoteFiles()` fait maintenant une requête SQL
  unique (`buildChildDocumentsUriUsingTree` + projection explicite) — voir
  SKILLS.md pour le détail.

**Corrections post-phase-6, round 2 (2026-07-03, second retour de test
réel)** :
- `windowSoftInputMode="adjustResize"` ajouté dans `AndroidManifest.xml`
  (absent avant, donc résolu en `adjustPan` par le système par défaut) —
  corrige à la fois (a) le clavier virtuel qui recouvrait le bas du texte de
  l'éditeur sans pouvoir y faire défiler la dernière ligne, et (b) la barre
  d'appli qui remontait/disparaissait à l'ouverture du clavier (les deux
  symptômes d'un seul et même problème : sans `adjustResize`, toute la
  fenêtre panote au lieu de seulement redimensionner la zone de contenu).
  Espace virtuel ajouté en bas de l'éditeur via `WindowInsets.ime`, porté
  depuis `writhdeck-android` (voir SKILLS.md).
- Quitter l'éditeur (flèche retour **ou** bouton/geste retour Android) avec
  des modifications non enregistrées affiche désormais une confirmation
  ("Enregistrer les modifications ?") au lieu de sauvegarder silencieusement
  puis quitter.

**Corrections post-phase-6, round 3 (2026-07-03, troisième retour de test
réel)** :
- **Sauvegarde automatique désactivée par défaut**
  (`AppSettings.autosaveEnabled` : `true` -> `false`) : retour explicite de
  l'utilisateur ("cela sauvegarde régulièrement... n'est pas souhaité").
  Reste un réglage disponible (Réglages > Sauvegarde automatique) pour qui la
  veut, mais l'attente par défaut est le contrôle manuel (bouton
  "Enregistrer" + confirmation de sortie déjà en place, round 2).
- **Icône "réparer les liens" (clé à molette) sans retour visuel pendant
  l'exécution** — semblait "ne rien faire" alors qu'elle relit le contenu de
  chaque note du dépôt (potentiellement plusieurs secondes sur un gros
  dépôt, pas de cache incrémental comme `Indexer`). Ajout d'un indicateur de
  chargement (icône remplacée par un spinner, bouton désactivé) pendant
  l'exécution — voir `BrowserViewModel.isRepairingLinks`.
- **Tri des notes** (nom / dernière modification) ajouté dans le navigateur
  de dépôt — réglage global persistant (`AppSettings.noteSortOrder`), aucune
  requête SAF supplémentaire (`NoteFile` porte déjà `lastModified`).
- **Défilement du navigateur perçu comme saccadé** : `BrowserViewModel`
  lançait deux coroutines séparées à l'ouverture (liste d'affichage +
  réindexation), chacune refaisant son propre aller-retour Room — fusionnées
  en une seule pour réduire le travail concurrent au moment précis où
  l'utilisateur commence à faire défiler l'écran. **Non vérifié** que ça
  résout complètement le ressenti de saccade : pas de profileur disponible
  dans cet environnement de développement (pas de device/émulateur), à
  confirmer par l'utilisateur.

**Corrections/ajouts post-phase-6, round 4 (2026-07-03, quatrième retour de
test réel)** :
- **Extension de fichier optionnelle dans les liens `[[cible|zkId]]`**
  (`Repository.includeExtensionInLinks`, par dépôt, défaut `false`) :
  certains outils Zettelkasten tiers (QOwnNotes, Zettelnotes) résolvent leurs
  liens wiki sans l'extension `.txt`/`.t2t`/`.md` — la réparation de liens
  rajoutait systématiquement `.txt`, cassant l'interopérabilité avec ces
  outils sur un dépôt partagé. Voir `ZettelkastenLinks.linkTarget`/
  `stripNoteExtension` et SKILLS.md.
- **`AppDatabase` v4 -> v5 avec une vraie `Migration`, pas
  `fallbackToDestructiveMigration()`** pour ce bump : `repositories` contient
  maintenant de la donnée utilisateur réelle et non triviale à reconstruire
  (dépôt déjà enregistré par l'utilisateur) — voir SKILLS.md et le
  commentaire de `AppDatabase.kt`. Les changements de schéma futurs sur
  `Repository` devraient suivre le même principe ; `Note`/`NoteFts`/`Link`
  restent sur le fallback destructeur (projection reconstructible).
- **Icône clé à molette remplacée par un bouton "Options" (⋮) en bout de
  barre d'appli** (demande explicite : "mettre l'option à l'extrême
  droite") — ouvre un dialogue "Options du dépôt" avec : renommer le dépôt
  (nouveau, `BrowserViewModel.renameRepository`), réparer les liens (repris
  tel quel, avec son indicateur de chargement), et le réglage
  d'extension ci-dessus.
- **Commentaires txt2tags (lignes `%...`) plus grisés** dans l'éditeur —
  alpha réduit sur `onSurfaceVariant` plutôt qu'opacité pleine.
- **Police de l'éditeur configurable** (famille + taille), réglages globaux
  dans Réglages > Éditeur — porté depuis `writhdeck-android/AppConfig.kt`
  (`EDITOR_FONTS`, alias Android génériques résolus par
  `Typeface.create(familyName, style)`, aucune police embarquée). Version
  simplifiée : pas de `FontManager`/dossiers de polices custom comme
  writhdeck-android, non demandé ici.

**Ajout post-phase-6, round 5 (2026-07-03) — détection de modification
externe** : avant ce round, l'éditeur n'avait aucune notion de "le fichier a
changé sur le disque depuis que je l'ai ouvert" — toute sauvegarde (manuelle,
autosave, ou via la confirmation de sortie) écrivait sans condition,
écrasant silencieusement un changement fait par un autre processus (édition
sur ordinateur via synchronisation, un autre outil, etc.). Ajouté :
`EditorState.Loaded.baselineMtime` (le mtime SAF tel que nous l'avons
vu/écrit en dernier) comparé au mtime réel du fichier avant chaque
sauvegarde et à la reprise de l'app (`LifecycleEventEffect(ON_RESUME)` ->
`checkForExternalChanges`). Sans modification locale non enregistrée :
rechargement silencieux (rien à perdre). Avec modification locale en cours :
dialogue "Fichier modifié en dehors de Zettelium" avec trois choix —
Écraser avec mes modifications / Recharger (abandonne les modifications
locales) / Annuler. Voir SKILLS.md pour le détail d'implémentation
(`ExternalConflict`, `EditorViewModel.save`/`checkForExternalChanges`/
`resolveConflict*`).

**Ajout post-phase-6, round 6 (2026-07-03) — internationalisation FR/EN** :
toutes les chaînes visibles par l'utilisateur ont été extraites vers
`res/values/strings.xml` (français, langue par défaut) et
`res/values-en/strings.xml` (anglais) — plus aucun littéral français en dur
dans le code Kotlin. Nouveau réglage "Langue" (Réglages > Langue,
`AppSettings.appLanguage` : Système/Français/English) qui change la langue
de l'interface **indépendamment de la langue système** — d'autres langues
s'ajouteront plus tard (liste volontairement ouverte). Implémenté via
`AppCompatDelegate.setApplicationLocales()` (API AndroidX moderne), **pas**
le `attachBaseContext`/`Configuration.setLocale()` manuel de
`writhdeck-android` — déviation délibérée : `AppCompatDelegate` gère seul la
persistance, la resynchronisation avec Réglages système (Android 13+,
Réglages > Apps > Langues) et la recréation automatique de l'activité, sans
plomberie manuelle. `MainActivity` est passée de `ComponentActivity` à
`AppCompatActivity` : Google ne garantit la recréation automatique à l'appel
de `setApplicationLocales()` que pour ce cas. Voir SKILLS.md pour la
convention à suivre pour toute nouvelle chaîne visible ajoutée plus tard.

**Ajout post-phase-6, round 7 (2026-07-03) — table des matières** :
nouvelle icône dans l'éditeur (barre d'appli) ouvrant une feuille modale
listant les titres de la note, indentés par niveau — tap pour y naviguer,
repris de `writhdeck-android`. `parser/Txt2TagsToc.kt` dérive les entrées en
reprenant *exactement* la même détection de titre que
`Txt2TagsParser.matchHeading` (même banque `Txt2TagsRegexes`, même ordre de
précédence title/numtitle/markdownHeading) via un scan séparé et léger —
volontairement **pas** un champ de position ajouté à `Heading` lui-même
(casserait l'égalité structurelle utilisée par `Txt2TagsParserTest`).
Navigation : en édition, `FlingEditText.setSelection(charOffset)` suffit —
ce widget gère son propre défilement comme un `EditText` natif (voir la
note dans `FlingEditText.kt`), pas de calcul de scroll manuel nécessaire,
même technique que `writhdeck-android`. En aperçu, la `LazyColumn` défile
jusqu'au bloc `Heading` correspondant via `LazyListState` hissé
(`PreviewContent(..., listState = ...)`) et une correspondance d'index entre
entrées de TOC et blocs `Heading` de l'AST (ordre garanti identique par
construction). Barre d'appli rééquilibrée au passage : "insérer un ID"/
"insérer un lien" déplacés dans le menu "Plus d'actions" pour faire de la
place à l'icône TOC (actions jugées moins fréquentes que
naviguer/prévisualiser/enregistrer).

**Corrections post-phase-6, round 8 (2026-07-03, retour de test réel)** :
- **`TocPanel`/`BacklinksPanel` ne défilaient pas au-delà d'un certain
  nombre d'entrées** (dès que le haut de la feuille modale atteignait le
  haut de l'écran, les dernières entrées devenaient inatteignables) : les
  deux utilisaient un `Column` + `forEach` plutôt qu'un conteneur
  défilant. Remplacés par `LazyColumn` (`ModalBottomSheet` fournit des
  contraintes de hauteur bornées à son contenu, donc un `LazyColumn` sans
  modifier de taille explicite défile correctement dedans).
- **Icône backlinks trop proche visuellement de la nouvelle icône TOC** :
  changée pour une icône de chaîne (`Icons.Filled.Link`) — ne fait plus
  doublon avec aucune icône visible dans la barre d'appli puisque
  "insérer un lien" a été déplacé dans le menu "Plus d'actions" au round 7.
- **La coloration syntaxique disparaissait après un aller-retour en
  aperçu** : basculer en aperçu retire l'`AndroidView`/`FlingEditText` de la
  composition (le `return@Scaffold` du mode aperçu saute son bloc) ; en
  revenant en édition, un `FlingEditText` neuf est recréé sans aucun span.
  L'effet qui calcule et applique les spans ne se relançait pas puisque ses
  clés (contenu, couleurs) n'avaient pas changé. `previewMode` ajouté à la
  liste des clés du `LaunchedEffect` — corrige le symptôme.
- **Date/heure de dernière modification affichée pour chaque fichier**
  dans le navigateur de dépôt (demande explicite, comparaison avec l'appli
  Markor) — `NoteFile.lastModified` déjà disponible (requête SAF groupée),
  formaté via `DateFormat` localisé (une seule instance mémoïsée pour toute
  la liste, pas reconstruite par ligne).
- **Défilement du navigateur de dépôt toujours signalé comme peu fluide**
  (3ᵉ retour sur ce point, cette fois avec Markor comme comparaison directe)
  malgré la fusion des coroutines au round 3. Pas de nouvelle piste
  concrète identifiée par simple lecture du code cette fois — **non
  résolu**, pas de profileur disponible dans cet environnement de
  développement pour aller plus loin. Voir SKILLS.md pour ce qui a déjà
  été exclu comme cause probable.

**Corrections post-phase-6, round 9 (2026-07-03, retour de test réel)** :
- **`SettingsScreen` impossible à faire défiler jusqu'en bas** : la
  `Column` racine n'avait pas de `verticalScroll` — sur un écran plus
  petit que le contenu (ou pire, clavier virtuel ouvert pour le champ
  motif d'ID Zettelkasten, qui réduit d'autant la hauteur utile sous
  `adjustResize`), les derniers réglages (motif d'ID) devenaient
  inatteignables. `Modifier.verticalScroll(rememberScrollState())` ajouté
  après le `.padding(padding)` du Scaffold.
- **Date/heure sous le nom de fichier (`BrowserScreen`) alignée sur la
  couleur des commentaires txt2tags** (retour utilisateur : trop
  contrastée par défaut) : `onSurfaceVariant.copy(alpha = 0.55f)`, même
  valeur que `commentColor` dans `EditorScreen.kt`, plutôt que la couleur
  par défaut (plus foncée) du `supportingContent` de `ListItem`.
- **Défilement du navigateur de dépôt (4ᵉ retour sur ce point)** : pas de
  nouvelle cause identifiée par lecture de code (les deux tentatives
  précédentes avaient déjà écarté la recomposition du corps de
  `BrowserScreen` pendant le scroll — voir SKILLS.md). Tentative d'accès
  adb au device de l'utilisateur pour profiler en direct : bloquée par un
  problème de permissions USB local (groupe `plugdev` manquant côté
  utilisateur Linux), non résolue faute de mot de passe sudo disponible
  dans cet environnement — **toujours non résolu**, nécessite un profilage
  sur device réel (Options développeur > Profil de rendu GPU, ou Android
  Studio Profiler) pour progresser.

**Round 10 (2026-07-03) — saccade du navigateur : cause identifiée (accès
adb débloqué), + 4 nouvelles fonctionnalités** :
- **Le "défilement peu fluide" du navigateur (5 retours consécutifs,
  rounds 3/8/9) n'était pas un bug de code** : `adb` fonctionnel cette fois
  (`plugdev` réglé côté utilisateur). `dumpsys gfxinfo` sur le build debug
  installé montre ~27 % de frames saccadées avec **"Slow UI thread" sur
  95 % d'entre elles et un GPU quasi inactif** (90ᵉ percentile GPU = 4 ms) —
  donc un coût CPU, pas un problème de rendu. `top -H` pendant un scroll
  montre le thread UI à 70-100 % d'un cœur **et** "Jit thread pool"
  simultanément à 35-40 % (JIT à la volée), tous les threads
  IO/arrière-plan (indexeur inclus) à ~0 % — écarte définitivement
  l'hypothèse de contention avec `Indexer` (déjà suspectée mais jamais
  vérifiée aux rounds précédents). Un build **release** signé localement
  (keystore debug, `apksigner`, pas de `signingConfig` de prod dans le
  projet) installé et testé sur le même device : **plus aucune saccade
  perceptible**, confirmé par l'utilisateur. Conclusion : coût de
  compilation/exécution du bytecode Compose en build **debug**
  (`debuggable=true`, pas de baseline profile) sur ce device, pas un
  défaut du code de `BrowserScreen`/`Indexer` — les 5 rounds de relecture
  de code n'avaient rien à trouver côté app. **Ne pas rouvrir cette piste
  sur la base d'un test fait avec `./gradlew assembleDebug`** ; le
  ressenti de fluidité doit être jugé sur un build release.
- **Clavier virtuel recouvrant le champ motif d'ID** (`SettingsScreen`,
  malgré le `verticalScroll` du round 9) : même cause que l'éditeur
  (round 2) — `adjustResize` seul ne suffit pas sous edge-to-edge
  (`decorFitsSystemWindows = false`), rien ne signalait au scroll jusqu'où
  descendre. `Modifier.imePadding()` ajouté sur la `Column` racine (plus
  simple que le calcul manuel `WindowInsets.ime` de l'éditeur, qui doit
  composer avec un `AndroidView` — ici une `Column` Compose pure suffit
  avec le modifier dédié).
- **Création de nouveau fichier dans le navigateur** (absente jusqu'ici) :
  bouton flottant "+" (`BrowserScreen`, inspiré du FAB de
  writhdeck-android) ouvrant un dialogue de nom de fichier ;
  `SafRepositoryAccess.createNoteFile` (mimetype
  `application/octet-stream`, pas `text/plain` — évite qu'un
  `DocumentsProvider` renomme le fichier pour faire correspondre son
  extension à un mimetype qu'il connaît, problème pour `.t2t` qui n'est
  pas une extension `text/plain` reconnue). Contrairement à
  writhdeck-android (qui ne fait que rafraîchir la liste), la nouvelle
  note s'ouvre directement dans l'éditeur.
- **Menu contextuel du long appui / sélection dans l'éditeur** (absent
  jusqu'ici) : `ActionMode.Callback` natif posé sur `FlingEditText`
  (`customSelectionActionModeCallback`/`customInsertionActionModeCallback`)
  — s'ajoute au menu système Couper/Copier/Coller plutôt que de le
  remplacer, mécanisme repris de writhdeck-android. Actions : Titre (un
  seul niveau, pas H1/H2/H3 comme writhdeck-android — demande utilisateur
  au singulier), Gras, Italique, Commentaire (fonctions pures dans
  `EditorFormatting.kt`, testées indépendamment de la vue), et bascule du
  correcteur orthographique. Correcteur : simple drapeau
  `inputType`/`TYPE_TEXT_FLAG_NO_SUGGESTIONS` réappliqué dans le bloc
  `update`, **pas** la session `SpellCheckerSession` custom scopée au
  viewport de writhdeck-android (limite acceptée : le correcteur natif ne
  souligne le texte chargé via `setText()` qu'après une première retouche
  par mot, contre un soulignage immédiat pour writhdeck-android) — non
  demandé, complexité jugée disproportionnée par rapport au besoin exprimé.
- **Apparence de l'éditeur personnalisable** : marges horizontale/verticale
  et interligne (`EditText.setPadding`/`setLineSpacing`, réglages dans
  Réglages > Éditeur) ; 8 thèmes de couleurs (fond/texte/sélection/titre/
  commentaire/balisage, variante sombre+claire chacun) portés à l'identique
  de `writhdeck-android/ColorSchemes.kt` (`default`, `solarized`,
  `gruvbox`, `everforest`, `nord`, `alt01`, `alt02`, `retro`) dans
  `EditorColorSchemes.kt` — sentinelle `"material"` (défaut) préservant le
  comportement historique (couleurs dérivées de `MaterialTheme.colorScheme`
  de l'appli). Variante sombre/claire résolue par `resolveDarkTheme`
  (extrait de `ZetteliumTheme.kt`, partagé pour ne pas dupliquer la
  résolution de `ThemeMode`). Pas d'éditeur de couleurs personnalisées
  (`SchemeConfigScreen` de writhdeck-android) — demande utilisateur
  "rajoute les mêmes thèmes", pas "permets d'en créer de nouveaux".

**Round 10bis (2026-07-03, retour immédiat sur le round 10)** :
- **Éditeur et navigateur n'affichaient plus le même fond par défaut** :
  `surfaceColor` (sentinelle "material") utilisait `MaterialTheme.colorScheme
  .surface`, mais `Scaffold` (utilisé par `BrowserScreen` comme par
  `EditorScreen`) peint son fond par défaut avec `.background`, pas
  `.surface` — un écart normalement invisible tant que l'éditeur restait
  TRANSPARENT (avant le round 10), devenu visible dès que l'éditeur peint
  explicitement sa propre couleur de fond (nécessaire pour que les thèmes
  fixes s'affichent réellement). Corrigé : `.background` au lieu de
  `.surface` pour la sentinelle "material".
- **Menu contextuel étendu à la parité complète avec writhdeck-android**
  (retour explicite : "je veux le même") : `EditorFormatting.toggleHeading`
  prend maintenant un niveau (1-3, comme le menu writhdeck — pas les 5
  niveaux que permettrait la syntaxe txt2tags, non demandés), + Souligné
  (`__..__`) et Barré (`--..--`), en plus de Gras/Italique/Commentaire/
  correcteur déjà présents.
- **Barre d'appli de l'éditeur teintée avec le thème de couleurs actif**
  (retour : "il faut que ça reste cohérent avec la bande du haut") — même
  mécanisme que la couleur de dépôt dans `BrowserScreen`
  (`TopAppBarDefaults.centerAlignedTopAppBarColors`), mais à partir des
  couleurs du schéma actif plutôt que d'un calcul de contraste générique.
- **Création de thèmes personnalisés** (retour : "rajoute aussi la
  création de thèmes perso") — écran `EditorThemesScreen.kt` (liste +
  éditeur), porté quasi à l'identique de `writhdeck-android/
  SchemeConfigScreen.kt` (retour explicite : rapprocher l'UI de zettelium
  de celle de writhdeck-android pour cet écran précis — voir la question
  posée à l'utilisateur, portée limitée aux écrans réglages/thèmes) :
  liste avec pastilles de prévisualisation + dupliquer/modifier/
  supprimer/sélectionner, éditeur à onglets Sombre/Clair (6 couleurs par
  onglet, pas 8 comme writhdeck-android qui a une barre d'outils
  thématisée en plus — zettelium n'en a pas), `ColorPickerDialog.kt` (roue
  teinte/saturation + barre de teinte + champ hexa) porté tel quel.
  Persistance dans `AppSettings.customEditorSchemes` (JSON via `org.json`,
  déjà dans le SDK Android — pas de nouvelle dépendance), pas une table
  Room (préférence UI, pas donnée métier — même raisonnement que le reste
  d'`AppSettings`). Nouvelle route de navigation `editorThemes`, accessible
  depuis Réglages > Éditeur > "Modifier les couleurs du thème" (dropdown +
  aperçu de pastilles sombre/clair + bouton, porté du `SchemesTab` de
  writhdeck-android/SettingsScreen.kt).
- **Suppression d'une note par clic long** dans `BrowserScreen` (retour
  explicite) : `combinedClickable` (clic = ouvrir, clic long = confirmation
  de suppression), `SafRepositoryAccess.deleteNoteFile` (SAF) puis
  réindexation complète du dépôt en arrière-plan pour purger la note (et
  ses backlinks) de Room/FTS — cohérent avec "Room = projection
  reconstructible", pas de suppression ciblée par URI dans chaque table.
- **Icône de disquette systématique sur les actions "enregistrer les
  options"** (retour explicite : "on sait ainsi qu'on a bien sauvegardé
  les options") — bouton de fermeture de `RepositoryOptionsDialog` (et son
  icône de confirmation de renommage) et bouton d'enregistrement de
  `EditorThemeEditor` : tous deux affichent maintenant une icône
  `Icons.Filled.Save`, pas seulement du texte.
- **Clarifié avec l'utilisateur** : "Pour 'thème de l'application', que cela
  suive le thème actuel avec la couleur" — confirmé qu'il s'agissait de
  suivre fidèlement le thème Material3 actif de l'appli (clair/sombre,
  couleur dynamique), déjà vrai par construction et renforcé par la
  correction `.background` ci-dessus. Pas de propagation de
  `Repository.colorTag` dans l'éditeur — la décision phase 6 ("pas de
  propagation à Editor/Search") reste en vigueur, non remise en cause.

**Round 11 (2026-07-03) — sauvegarde du curseur + durabilité de la
configuration** :
- **Position du curseur restaurée à l'ouverture d'une note** (retour
  explicite : "rajoute aussi un système de sauvegarde du curseur comme
  writhdeck-android") — `NoteCursorStore.kt` (offset de caractère par URI
  de document, pas une paire ligne/colonne comme writhdeck-android : sa
  contrainte de conversion ligne/colonne vient de son moteur Tcl, zettelium
  travaille directement sur une `String` Kotlin, la conversion est inutile
  ici). Sauvegardé en quittant l'éditeur (`DisposableEffect(Unit) {
  onDispose { ... } }`, même mécanisme que writhdeck-android), restauré à
  l'ouverture (`EditorViewModel.initialCursorOffset`, retombe sur la fin du
  contenu si aucune position connue — comportement historique).
- **`SharedPreferences` (utilisée pour tous les réglages jusqu'ici, y
  compris les nouveaux curseurs ci-dessus) ne survit pas à une
  désinstallation** — vécu directement pendant le test du build release
  (round 10, la liste de dépôts était repartie à zéro). Retour utilisateur
  explicite : "il faudrait que cela soit dans un .ini comme writhdeck, cela
  éviterait de tout perdre". writhdeck-android résout ça avec
  `java.io.File` sur un dossier fixe (`writhdeck.ini` + `.writhdeck.json`)
  — **explicitement interdit ici** (CLAUDE.md, "Ne jamais faire" : SAF
  obligatoire). Solution retenue (question posée à l'utilisateur, deux
  choix confirmés) :
  - `IniConfigStore.kt` : format `.ini` minimal (`[section]` + `clé =
    valeur`), pur (pas d'accès disque) — porte le *format* de
    `writhdeck.ini`, pas son mécanisme d'accès.
  - `DurableConfigSync.kt` : écrit `zettelium.ini` (réglages scalaires
    d'`AppSettings`) et `zettelium_state.json` (positions de curseur +
    noms des dépôts connus) à la racine du dépôt **primaire** — le premier
    dépôt ajouté (`RepositoryDao.getFirst`, `id` minimal), pas un dossier
    de config dédié (question posée à l'utilisateur : "premier dépôt
    ajouté" préféré à "dossier dédié séparé", pour éviter une étape de
    configuration supplémentaire). Écriture déclenchée après chaque
    modification de réglage (`AppSettings.scheduleDurableExport()`, un
    scope `CoroutineScope(SupervisorJob() + Dispatchers.IO)` dédié au
    singleton — pas `GlobalScope` brut, mais le même esprit "best-effort,
    vit aussi longtemps que le process" ; `AppSettings` n'a pas de
    `viewModelScope` à emprunter) et après sauvegarde de curseur/ajout-
    suppression-renommage de dépôt.
  - **Ne synchronise pas le contenu des thèmes personnalisés**
    (`AppSettings.customEditorSchemes`, round 10bis) — seul le nom du
    thème actif (`editor_color_scheme`) est mirroré ; un thème perso créé
    puis perdu à la désinstallation retomberait silencieusement sur le
    thème "material" (le lookup `EDITOR_COLOR_SCHEMES[key]` renvoie `null`
    pour une clé inconnue, déjà géré). Limite connue, pas comblée cette
    session — pas explicitement demandé, et le format `.ini` scalaire ne
    s'y prête pas directement (aurait fallu l'ajouter au JSON d'état).
  - **Limite non contournable, actée avec l'utilisateur avant
    implémentation** : les permissions SAF elles-mêmes sont TOUJOURS
    révoquées à la désinstallation (contrainte de la plateforme Android,
    aucune app ne peut y échapper) — restaurer depuis `zettelium.ini`/
    `zettelium_state.json` redonne réglages + positions de curseur +
    liste des noms de dépôts à re-proposer, mais **chaque dossier doit
    être ré-autorisé une fois** via le sélecteur système. Pas de
    recréation automatique de lignes `Repository` pour les noms
    retrouvés — un `treeUri` restauré sans permission SAF valide serait
    inutilisable ; `RepositoryPickerViewModel.addRepository` détecte la
    présence de ces fichiers dans un dossier fraîchement ajouté et affiche
    `RestoreConfigDialog` (liste des noms connus, purement informatif —
    l'utilisateur les re-ajoute normalement via "+").

**Round 11bis (2026-07-03) — sous-dossiers** : jusqu'ici, `BrowserScreen`/
`Indexer` ne connaissaient que la racine d'un dépôt (`listNoteFiles()`
ignorait explicitement `MIME_TYPE_DIR`) — retour utilisateur explicite : "il
faudra pouvoir gérer les sous-dossiers".
- **`SafRepositoryAccess`** : `listNoteFiles()` remplacé par deux méthodes
  distinctes selon l'usage — `listChildren(parentDocumentId)` (UN niveau,
  dossiers + fichiers, pour la navigation de `BrowserScreen`) et
  `listAllNoteFilesRecursive()` (parcours récursif complet, pour
  l'indexation — recherche/tags/backlinks doivent couvrir tout l'arbre, pas
  seulement la racine). `NoteFile.folderPath` porte le chemin relatif
  (vide à la racine). `createNoteFile` accepte un `parentDocumentId`
  optionnel. `backups/` (voir `BackupManager`) est explicitement exclu des
  deux (constante `SafRepositoryAccess.BACKUPS_DIR_NAME`) — sinon les
  copies horodatées apparaîtraient comme des notes normales.
- **`Note.folderPath`** (nouveau champ, DB v5 -> v6, fallback destructeur —
  `notes` reste une projection reconstructible) : rempli par
  `Indexer.indexRepository` (parcours récursif) ; `Indexer.indexNote`
  (réindexation incrémentale au save) préserve le `folderPath` existant
  via `NoteDao.getByUri` plutôt que de le redéterminer — une sauvegarde ne
  déplace jamais le fichier.
- **`BrowserScreen`** : navigation par dossier façon gestionnaire de
  fichiers classique — `BrowserState.Loaded.path` (fil d'Ariane implicite,
  liste de `FolderEntry` depuis la racine), taper un dossier descend
  (`BrowserViewModel.navigateInto`), retour (flèche de la barre ET bouton/
  geste Android, `BackHandler`) remonte d'un niveau
  (`navigateUp()` renvoie `false` à la racine, seul cas où l'écran se
  quitte réellement — décision prise sans reconfirmation utilisateur,
  convention universelle des gestionnaires de fichiers). Titre de la barre
  d'appli = nom du dossier courant en sous-dossier, nom du dépôt à la
  racine. Nouveau fichier ("+") créé dans le dossier actuellement affiché,
  pas toujours à la racine.
- **`SearchScreen`** : reste volontairement une recherche **sur tout le
  dépôt** (pas scopée au dossier navigué) — c'était déjà son comportement
  avant les sous-dossiers, non remis en cause. Les résultats affichent
  maintenant le chemin de sous-dossier (`Note.folderPath`) en plus du
  titre, pour distinguer deux notes de même nom dans des dossiers
  différents.
- **Pas de création de sous-dossier depuis l'appli** (seulement navigation
  dans des dossiers existants, créés en dehors de Zettelium) — non demandé
  cette session, périmètre volontairement limité à "gérer" (naviguer/
  indexer/rechercher), pas "créer".

**Round 12 (2026-07-03) — motif d'ID Zettelkasten personnalisé "ignoré"** :
retour utilisateur avec un motif `id\d{8}x\d{6}` ne détectant pas
`id20260326x222824` dans une note existante. Vérifié : la regex est
correcte et matche bien cette chaîne (testé isolément) — **pas un bug de
motif**, un bug de cache. `Indexer.indexRepository` ne reparse un fichier
que si son mtime SAF a changé depuis la dernière indexation (optimisation
round "réindexation incrémentale", ~20s pour 360 fichiers sinon) ; si une
note avait déjà été indexée *avant* que l'utilisateur ne configure ce motif
personnalisé (donc avec `\d{14}` par défaut, qui ne matche pas
`id20260326x222824` — pas 14 chiffres consécutifs), son `Note.zkId` restait
figé à `null` indéfiniment, le changement de réglage ne touchant aucun
fichier donc ne déclenchant aucune réindexation. Corrigé :
`Indexer.indexRepository(repository, forceFull = true)` (nouveau
paramètre, contourne le cache mtime) appelé sur tous les dépôts depuis
`AppSettings.setIdPattern` — débouncé 500 ms (`setIdPattern` est appelé à
chaque frappe dans le champ Réglages, pas de bouton "valider" séparé ;
sans débounce, taper un motif de 20 caractères aurait déclenché 20
réindexations complètes de tous les dépôts, exactement le coût que le
cache incrémental existe pour éviter).

**Round 12bis (2026-07-03) — le correctif round 12 ne s'appliquait pas
rétroactivement** : retour utilisateur "il ne veut plus suivre les liens
alors que cela fonctionnait avant", exemple `[[fichier|id20260326x212630]]`.
Base de données extraite du téléphone (`adb exec-out run-as ... cat
databases/zettelium.db`) et inspectée directement (`sqlite3`) : sur 362
notes, seulement 6 avaient un `zkId` non nul, alors que la table `links`
référence des dizaines d'ID (`culture.livres.gracq` aurait dû porter
`id20260326x212630`, `zkId` restait `NULL`). Cause : le déclenchement round
12 (`AppSettings.setIdPattern` -> réindexation forcée) ne se produit que
quand cette fonction est **appelée**, c'est-à-dire quand l'utilisateur
retape le motif dans le champ Réglages — l'utilisateur avait configuré son
motif *avant* la mise à jour de l'appli contenant le correctif round 12,
donc `setIdPattern` n'a jamais été rappelée après coup, donc jamais
réindexé. **Rendu auto-guérissant** : `AppSettings.needsIdPatternReindex
(repositoryId)`/`markIdPatternIndexed(repositoryId, pattern)` (JSON
`SharedPreferences`, clé = `repositoryId` — **par dépôt**, pas un simple
booléen global, sinon réindexer un premier dépôt marquerait à tort tous
les autres comme "déjà à jour" sans qu'ils aient été réellement repassés).
`Indexer.indexRepository` compare maintenant, à chaque ouverture de
dépôt (pas seulement sur action explicite dans Réglages), le motif actuel
au motif utilisé lors de la dernière passe complète *de ce dépôt* et force
`effectiveForceFull` si ça diverge — corrige l'état déjà cassé sans action
de l'utilisateur, à la prochaine ouverture du navigateur. Les deux
mécanismes (round 12 : déclenchement proactif sur `setIdPattern` ; round
12bis : vérification à l'ouverture) coexistent : le premier donne un
retour immédiat si l'éditeur est déjà ouvert sur une note au moment du
changement de réglage, le second est le filet de sécurité qui couvre tous
les autres cas (dont celui-ci).

**Round 12ter (2026-07-03) — la vraie cause du round 12bis : espace
parasite dans le motif d'ID** : le motif round 12bis restait sans effet
après réouverture du dépôt. Diagnostic en direct : base de données ET
`SharedPreferences` extraites du téléphone (`adb exec-out run-as
com.zettelium.app cat databases/zettelium.db` / `.../shared_prefs/
zettelium_settings.xml`), lues avec `sqlite3` en local. Le contenu réel de
la note (`notes_fts.body`) contenait bien `id20260326x212630` en toutes
lettres, en début de ligne — mais `id_pattern` dans les préférences valait
`" id\d{8}x\d{6}"` (**espace en tête**, invisible dans le champ de
Réglages). Un ID étant toujours en début de ligne (précédé d'un saut de
ligne, jamais d'une espace littérale), ce motif ne pouvait matcher
**aucune** note du dépôt — d'où les 6 notes sur 362 avec un `zkId`
(probablement les seules dont l'ID apparaît par coïncidence après une
espace ailleurs dans le texte). Corrigé : `AppSettings.idPattern` est
maintenant nettoyé (`.trim()`) au chargement **et** à l'écriture
(`setIdPattern`) — le nettoyage au chargement change la valeur en mémoire
sans que l'utilisateur retape quoi que ce soit, ce qui fait diverger
`idPattern.value` du `last_indexed_id_pattern` déjà enregistré (round
12bis) et redéclenche automatiquement une passe complète au prochain
lancement. Méthode de diagnostic à retenir : quand un motif "ne matche
pas" alors qu'il est mathématiquement correct (vérifié isolément), suspecter
la valeur *réellement stockée* plutôt que la logique de matching — un
espace de tête/fin est le piège classique d'un champ de saisie mobile.

**Round 12quater (2026-07-03) — navigation : suivre des liens empilait les
notes** : retour utilisateur — suivre 3 liens `[[cible|zkId]]` de suite
puis appuyer sur "retour" repassait par les 3 notes intermédiaires une par
une avant de revenir au navigateur, au lieu d'y retourner directement.
Cause : `EditorScreen.onOpenNote` (déclenché par un clic sur un lien
Zettelkasten dans l'aperçu, ou sur un backlink) empilait une nouvelle
entrée `editor` sur la pile de navigation à chaque note ouverte depuis
l'éditeur, au lieu de remplacer l'entrée courante. Corrigé dans
`AppNavigation.kt` : `navController.navigate(...) { popUpTo(Routes.EDITOR)
{ inclusive = true } }` — retire l'entrée éditeur courante avant d'empiler
la nouvelle, donc jamais plus d'une seule entrée éditeur sur la pile,
quel que soit le nombre de liens suivis. Ne concerne QUE la navigation
lien-à-lien depuis l'éditeur (`onOpenNote` du composable `EDITOR`) — ouvrir
une note depuis le navigateur de fichiers ou la recherche empile toujours
normalement (retour = navigateur/recherche, comportement inchangé et
correct).

**Round 13 (2026-07-04) — renommer une note + thème de l'aperçu** :
- **Renommer une note** (demande explicite : "rajoute renommer, en plus de
  supprimer"), depuis deux points d'entrée :
  - Clic long sur un fichier dans `BrowserScreen` : le clic long ouvre
    désormais un petit menu d'actions (Renommer / Supprimer) au lieu de
    déclencher directement la suppression — `fileForActions` puis
    `fileToRename`/`fileToDelete`. `BrowserViewModel.renameNote` renomme via
    SAF puis réindexe le dépôt.
  - Menu "Plus d'actions" (⋮) de l'éditeur : `EditorViewModel.renameNote`
    écrit d'abord les modifications en cours (le renommage SAF conserve le
    contenu sur disque mais pas les édits en mémoire), renomme, réindexe
    (`forceFull = true`), puis **rouvre la note sur sa nouvelle URI** via
    `onOpenNote` — l'URI d'un `EditorViewModel` est un paramètre immuable de
    son `Factory`, il faut recréer l'écran ; `onOpenNote` depuis l'éditeur
    remplace l'entrée de pile (round 12quater), donc "retour" ramène bien au
    navigateur.
  - `SafRepositoryAccess.renameNoteFile` = `DocumentsContract.renameDocument`
    (renvoie la NOUVELLE URI, elle change avec le nom sous SAF) ; conserve
    l'extension de note si le nouveau nom n'en porte pas déjà une reconnue,
    même logique que `createNoteFile`. Room se met à jour tout seul :
    `Indexer.indexRepository` purge l'ancienne URI (`removedUris`) et indexe
    la nouvelle — cohérent avec "Room = projection reconstructible".
- **L'aperçu (preview) reprend le thème de couleurs actif de l'éditeur**
  (demande explicite : "garder le même thème que lors de l'édition") :
  `PreviewContent` accepte un `PreviewTheme` optionnel (fond/texte/titre/
  lien/commentaire/fond de code/bordure de tableau) construit par
  `EditorScreen` à partir des mêmes couleurs que le `FlingEditText`. Fond
  peint sur la `LazyColumn`, couleur de texte propagée via
  `LocalContentColor`. `null` (sentinelle "material") = couleurs Material
  par défaut, déjà cohérentes avec l'édition.
- **Bug corrigé au passage : les thèmes personnalisés ne s'appliquaient pas
  à l'éditeur** — `EditorScreen` cherchait le schéma actif uniquement dans
  `EDITOR_COLOR_SCHEMES` (palettes portées de writhdeck-android), jamais
  dans `AppSettings.customEditorSchemes` (thèmes créés par l'utilisateur au
  round 10bis). Un thème perso sélectionné retombait donc silencieusement
  sur "material". Lookup élargi : `EDITOR_COLOR_SCHEMES[key] ?:
  customEditorSchemes[key]`.
- Build **release** signé avec le keystore debug (`zipalign` + `apksigner`,
  pas de `signingConfig` de prod dans le projet — voir round 10) et
  installé/vérifié sur le device de l'utilisateur (`adb`). `./gradlew test`
  passe (56 tests). **Non testé fonctionnellement sur device par Claude**
  (pas d'interaction UI possible) — à confirmer par l'utilisateur.

**Round 14 (2026-07-04) — déplacer une note (sous-dossier ou autre dépôt)** :
demande utilisateur après validation du round 13.
- Nouvelle action **"Déplacer"** dans le menu du clic long d'un fichier
  (`BrowserScreen`, à côté de Renommer/Supprimer). Ouvre `MoveNoteDialog.kt`
  (nouveau) : sélecteur du dépôt de destination (si plusieurs dépôts
  enregistrés) + navigation dans son arborescence de sous-dossiers (fil
  d'Ariane, "remonter", tap pour descendre), bouton "Déplacer ici" ciblant
  le dossier affiché. Désactivé quand la cible = emplacement actuel (même
  dépôt + même dossier) — sinon doublon suffixé inutile.
- `BrowserViewModel.moveNote` : **copie du contenu + suppression de la
  source**, PAS `DocumentsContract.moveDocument` — ce dernier n'est pas
  garanti entre deux arbres SAF distincts (deux dépôts = deux `treeUri`,
  potentiellement deux `DocumentsProvider`), alors que
  `readDocument`/`createNoteFile`/`writeDocument`/`deleteNoteFile`
  fonctionnent uniformément intra- comme inter-dépôt. La source n'est
  supprimée qu'après écriture réussie de la destination (sinon perte).
  L'URI change (nouveau document) ; réindexation complète de la source ET
  de la destination pour resynchroniser Room (projection reconstructible).
- `BrowserViewModel.repositories` (liste de tous les dépôts, destinations
  possibles) chargée via `RepositoryDao.getAllOnce()` **après** l'affichage
  de la liste de fichiers, pour ne pas alourdir le premier rendu/défilement.
- Déplacement offert **seulement depuis le navigateur** (pas l'éditeur) :
  c'est là que vit la gestion de fichiers ; non demandé côté éditeur.
- Build release signé (keystore debug) installé/vérifié sur device
  (`versionName 2026-07-04b`). `./gradlew test` passe. **Non testé
  fonctionnellement par Claude.**

**Round 14bis (2026-07-04, retour de test réel) — crash à la validation du
déplacement vers un sous-dossier** : `SafRepositoryAccess.createNoteFile`
utilisait `DocumentFile.fromSingleUri(...).createFile(...)` quand le parent
était un sous-dossier (`parentDocumentId != null`) — or `fromSingleUri`
renvoie un `SingleDocumentFile` dont `createFile()` lève
`UnsupportedOperationException` (nœud "document unique", pas un répertoire
d'arbre). L'exception remontait hors de la coroutine de `moveNote` et
plantait l'app. Bug **latent** : la création d'une note en sous-dossier via
le "+" aurait planté de la même façon, mais l'utilisateur n'avait jusque-là
créé des notes qu'à la racine (parent `null` -> `root()`, chemin qui
fonctionnait). Corrigé en passant par l'API bas niveau
`DocumentsContract.createDocument` sur l'URI de document **arbre** du parent
(`buildDocumentUriUsingTree`), qui fonctionne uniformément racine comme
sous-dossier — et enveloppé dans `runCatching` (renvoie `null` à l'échec, pas
d'exception propagée). Leçon : ne jamais appeler `createFile`/`listFiles`/
`createDirectory` sur un `DocumentFile.fromSingleUri` — ces méthodes ne sont
supportées que sur un `DocumentFile` issu d'un **tree** URI.

**Round 15 (2026-07-10) — perte de contenu par le bouton/geste retour Android,
dans des contextes non systématiques** : retour utilisateur — quitter
l'éditeur via retour perdait parfois le contenu tapé sans jamais afficher la
confirmation "Enregistrer les modifications ?", de façon non reproductible à
volonté. Cause identifiée par lecture de code (pas de repro directe possible,
pas de device dans cet environnement) : `EditorScreen.handleBack` décidait
d'après `state.dirty`, une valeur Compose qui ne devient vraie qu'une fois le
`TextWatcher` de `FlingEditText` ayant propagé la dernière frappe à
`viewModel.updateContent` *et* la recomposition ayant eu lieu. Un retour
(surtout un geste bord d'écran) ferme aussi le clavier virtuel, ce qui peut
déclencher la finalisation IME du mot en cours (autocorrection/prédictif) au
même instant — sur certains claviers/appareils, ce commit final n'a pas
encore atteint `viewModel.state` au moment où `handleBack` le lit, donc
`dirty` restait figé à `false` alors que le widget natif portait déjà du
texte non enregistré. Corrigé : `handleBack` relit d'abord directement
`editorRef[0].text` (la source de vérité immédiate, jamais en retard) et le
pousse dans `viewModel.updateContent` avant de trancher sur `viewModel.state`
(pas le `state` figé en haut de la fonction) — élimine la fenêtre de course
plutôt que de dépendre du timing de la recomposition. `editorRef` déplacé
plus haut dans `EditorScreen` (avant `handleBack`, qui le référence
désormais) — Kotlin n'autorise pas la référence anticipée à un `val` local.
Non vérifiable sur device réel dans cet environnement ; à confirmer par
l'utilisateur, en particulier avec le clavier/la méthode de saisie qui
déclenchait le problème.

**Round 15bis (2026-07-10) — titres surdimensionnés après collage, presse-papier
sans style demandé** : retour utilisateur — coller un ancien texte contenant
`== titre niveau 2 ==` l'affichait bien plus gros qu'un niveau 2 (comme un
niveau 1, voire plus), corrigé seulement en quittant l'éditeur puis en
rouvrant la note ; par ailleurs les titres copiés depuis Zettelium
apparaissaient stylés (couleur/taille) dans le presse-papier, alors que
l'utilisateur veut du texte brut uniquement, sans interprétation.
Cause commune aux deux symptômes : `EditText` copie par défaut la sous-séquence
`Spanned` réelle (donc avec les spans `SyntaxHeadingSpan`/`SyntaxSizeSpan`
posés par [applySyntaxSpansToEditable] pour le rendu visuel) dans
`ClipData`, et coller réinsère ces spans (les siens ou ceux d'une source
externe quelconque) tels quels dans l'`Editable` — [applySyntaxSpansToEditable]
ne retirait alors que ses propres classes (`getSpans(...,
SyntaxHeadingSpan::class.java)` etc.), jamais des spans étrangers du même
type de base (`ForegroundColorSpan`/`RelativeSizeSpan`) : un `RelativeSizeSpan`
collé se retrouvait donc empilé avec celui recalculé par-dessus pour le bon
niveau — les proportions se **multiplient** entre spans qui se chevauchent,
d'où un titre bien plus gros que prévu. Sortir de l'éditeur "corrigeait" le
symptôme seulement parce que `FlingEditText` est recréé via `setText()` sur
`EditorState.Loaded.content`, une `String` simple sans aucun span
(`EditorViewModel.updateContent` appelle `.toString()` sur l'`Editable` à
chaque frappe) — pas une vraie correction, un contournement accidentel de la
persistance du bug. Corrigé à deux niveaux :
- `FlingEditText.onTextContextMenuItem` intercepte désormais copier/couper
  (écrit directement `ClipData.newPlainText` à partir de la sélection en
  texte brut, jamais le `Spanned` sous-jacent) et redirige coller vers
  `pasteAsPlainText` (mécanisme standard de la plateforme depuis l'API 23,
  minSdk 26 ici) plutôt que `paste` — dépouille toute mise en forme, qu'elle
  vienne de Zettelium lui-même ou d'une source externe, à la fois à la copie
  et au collage.
- [applySyntaxSpansToEditable] retire maintenant TOUT `ForegroundColorSpan`/
  `RelativeSizeSpan` présent dans l'`Editable` avant de réappliquer les
  siens (pas seulement ses propres sous-classes) — défense en profondeur au
  cas où un span étranger arriverait par un canal non couvert par le point
  précédent (menu système, accessibilité, etc.) ; l'éditeur ne doit jamais
  porter de style qui ne vienne pas de la coloration syntaxique elle-même.
Non vérifiable sur device réel dans cet environnement ; à confirmer par
l'utilisateur.

**Round 16 (2026-07-10) — revue de code (8 agents, 10 correctifs)** : première
revue systématique du code existant (pas un retour de test utilisateur) —
8 agents en parallèle (3 angles correction, reuse, simplification,
efficacité, altitude, conventions CLAUDE.md), résultats vérifiés directement
en relisant le code avant correction. Le plus critique :
- **Migration Room 5→6 manquante** (`AppDatabase.kt`) : seule `MIGRATION_4_5`
  était enregistrée alors que la base est en version 6 (`Note.folderPath`,
  round 11bis) — sans chemin de migration complet, Room retombe sur
  `fallbackToDestructiveMigration()`, qui efface **toute** la base
  (`repositories` inclus), exactement ce que `MIGRATION_4_5` avait été écrite
  pour éviter. `MIGRATION_5_6` ajoutée : recrée `notes`/`notes_fts`/`links`
  (projection reconstructible, pas de perte réelle) sans toucher
  `repositories`.
- `EditorViewModel.performSave` avalait l'exception d'écriture SAF sans
  vérifier le résultat et effaçait `dirty` quand même (perte silencieuse) —
  `save`/`ExternalConflict.onSaved` portent maintenant un `Boolean` de
  succès, un snackbar "Échec de l'enregistrement" apparaît côté UI.
- `checkForExternalChanges` tranchait sur un `current.dirty` capturé AVANT
  la suspension IO — une frappe pendant l'attente pouvait être écrasée par
  un rechargement silencieux depuis le disque. Relit l'état après la
  suspension.
- `BrowserViewModel.createNote` n'appelait jamais l'indexeur (contrairement
  à delete/rename/move) : une note créée en sous-dossier restait sans ligne
  Room jusqu'au prochain reindex complet, réapparaissant à la racine dans la
  recherche entre-temps. Indexée immédiatement avec le bon `folderPath`.
- `moveNote` traitait "copie réussie mais suppression de la source échouée"
  comme un échec total, alors que la note existe déjà en double à ce
  stade — nouveau `MoveOutcome.COPIED_BUT_SOURCE_KEPT` avec message dédié.
- `Txt2TagsToc`/`Txt2TagsParser.matchHeading` divergeaient sur les titres au
  texte vide (l'un les filtrait, l'autre non), cassant la correspondance
  1-pour-1 entre entrées de TOC et blocs `Heading` dont dépend la navigation
  TOC → preview.
- `EditorFormatting.toggleHeading` utilisait une regex ad hoc sans
  backreference (`^(=+)...=+$`) au lieu de `Txt2TagsRegexes.title` — pouvait
  traiter une ligne à marqueurs déséquilibrés (`"== foo ="`) comme un titre
  existant, contrairement au vrai parseur. Réutilise maintenant la même
  regex (préserve aussi le label `[...]` au reformatage).
- `EditorViewModel.renameNote` ne réinitialisait ni `dirty`/`baselineMtime`
  ni n'annulait l'autosave en attente après avoir flushé le contenu — un
  autosave différé pouvait se déclencher sur une URI/`baselineMtime` déjà
  périmée pendant le renommage/reindex.
- `LinkRepair.repairAllLinks` compilait une regex et rescannait le contenu
  complet pour CHAQUE zkId connu du dépôt, pour CHAQUE note (O(N×M) —
  probable cause réelle de la lenteur déjà "corrigée" au round "réparer les
  liens" par un simple indicateur de chargement, pas une vraie
  optimisation) : ne scanne plus qu'une fois par note (regex générique déjà
  utilisée par l'indexeur) et ne répare que les zkId réellement référencés.
- `Indexer.indexRepository`/`indexNote` n'avaient aucune synchronisation par
  dépôt — plusieurs déclencheurs concurrents (ouverture, delete/rename/move,
  changement de motif d'ID) pouvaient interlacer leurs transactions et
  ressusciter des lignes que l'autre venait de purger. Verrou
  (`kotlinx.coroutines.sync.Mutex`) par `repositoryId`, partagé entre toutes
  les instances d'`Indexer` (pas un champ d'instance).

`./gradlew test` passe (154 tests, debug+release) après les 10 correctifs.
**Non vérifié sur device réel** — en particulier le point migration, à
confirmer avant de considérer un appareil déjà sur une base v5 comme
définitivement sûr.

**Round 17 (2026-07-10) — quatre évolutions (demande explicite, pas un
retour de bug)** : après la revue round 16, quatre pistes d'amélioration
identifiées par lecture du code (gaps concrets, pas des idées en l'air) et
choisies par l'utilisateur parmi une liste plus large proposée (incluait
aussi : partage rapide `ACTION_SEND`, raccourcis d'application, widget,
undo/redo dédié, modèles de note, graphe de liens — non retenues cette
session, à reproposer si utile).
- **Recherche multi-dépôts** (`SearchScreen`) : nouveau sélecteur de portée
  "Ce dépôt" / "Tous les dépôts" (`SearchScope`), affiché seulement s'il y a
  plus d'un dépôt enregistré. Nouvelles requêtes `NoteDao.*AllRepositories`
  (mêmes jointures FTS, sans filtre `repositoryId`). `onOpenNote` de
  `SearchScreen` porte désormais le `repositoryId` propre au résultat
  cliqué (pas celui, ambiant, du dépôt d'où l'écran a été ouvert) — un
  résultat en portée globale peut appartenir à un autre dépôt ;
  `AppNavigation.kt` mis à jour en conséquence. Nom du dépôt affiché à côté
  de chaque résultat en portée globale (`SearchViewModel.repositoryNames`,
  chargé une fois via `RepositoryDao.getAllOnce()`).
- **Navigateur de tags** (`TagBrowserPanel.kt`, nouveau) : bouton dans la
  barre d'appli de `SearchScreen` (visible en mode `#Tag` seulement) ouvrant
  une feuille modale listant tous les tags distincts de la portée courante
  avec leur nombre d'occurrences, triés du plus fréquent au moins fréquent.
  `NoteDao.getAllTagStrings(AllRepositories)` renvoie les chaînes
  `notes_fts.tags` brutes (espace-séparées, pas de table dédiée) ;
  l'agrégation (split + comptage) se fait en Kotlin
  (`SearchViewModel.loadTagCounts`), pas en SQL. Tap un tag remplit le champ
  de recherche et lance la recherche.
- **Restauration depuis une sauvegarde** (menu "Plus d'actions" de
  l'éditeur, à côté de "Créer une sauvegarde") :
  `SafRepositoryAccess.listBackupsFor(fileName)` liste les sauvegardes
  existantes de la note ouverte (préfixe `<base>_`, réutilise
  `queryChildren` — pas de N+1). `BackupRestoreSheet.kt` (nouveau, même
  pattern `LazyColumn` que `TocPanel`/`BacklinksPanel`) affiche la liste
  triée de la plus récente à la plus ancienne. `EditorViewModel
  .restoreBackup` charge le contenu choisi **comme une frappe normale**
  (`updateContent` : marque `dirty`, planifie l'autosave) plutôt que
  d'écraser directement le fichier — délibéré, pour que l'utilisateur
  garde la main via "Enregistrer" (et les garde-fous existants : conflit
  externe, confirmation de sortie) au lieu d'un remplacement irréversible
  en un tap.
- **Rendu des images dans l'aperçu** (`PreviewScreen.kt`) : un paragraphe
  réduit à une seule `Image` (cas courant, image seule sur sa ligne) est
  désormais rendu comme un vrai bitmap SAF plutôt que l'espace réservé
  textuel historique. `collectImagePaths` parcourt l'AST pour lister les
  chemins d'image référencés ; `EditorViewModel.resolveImagePaths` les
  résout en URI SAF (gère `.`/`..`, marche depuis le `folderPath` de la
  note — nouvelle méthode `SafRepositoryAccess.resolveRelativeImage`) hors
  thread principal, mémoïsé par contenu (`LaunchedEffect` dans
  `EditorScreen`, pas recalculé à chaque bascule aperçu/édition).
  `PreviewImageView` décode le bitmap (`BitmapFactory`, pas de nouvelle
  dépendance — pas de Coil/Glide) de façon asynchrone. Une image mêlée à du
  texte dans un même paragraphe, ou dont le chemin ne résout à rien
  (fichier manquant/déplacé), retombe sur l'espace réservé textuel existant
  — `AnnotatedString` ne permet pas d'incruster un Composable arbitraire au
  fil du texte sans l'API `InlineTextContent`, jugée disproportionnée pour
  ce cas résiduel.

`./gradlew test` passe (154 tests) après les 4 évolutions. **Non testé
fonctionnellement sur device par Claude** (pas d'interaction UI possible
dans cet environnement) — à confirmer par l'utilisateur, en particulier le
rendu d'image (dépend du provider SAF réel) et la recherche multi-dépôts
avec plusieurs dépôts effectivement enregistrés.

**Round 18 (2026-07-10) — script de build signé, option "date", génération
d'ID désynchronisée du motif de détection, doublons `zettelium (N).ini`** :
- `compile_apk_release.sh` réécrit en script bash complet et autonome (
  `set -euo pipefail`, localise le SDK via `local.properties`/`$ANDROID_HOME`,
  prend le `build-tools` le plus récent disponible, génère `zettelium.jks` une
  seule fois s'il est absent, `assembleRelease` → `zipalign` → `apksigner
  sign` → `apksigner verify`) — avant ce round, le script référençait encore
  des identifiants writhdeck (`writhdeck.jks`) et des flavors (`full`/`free`)
  qui n'existent pas dans ce projet (résidu de copie, jamais adapté),
  corrigé une première fois en préambule de ce round, puis complété ici avec
  les mots de passe non-interactifs (`--ks-pass`/`--key-pass`, sinon
  `apksigner` reste bloqué en attente d'une saisie clavier dans un script) et
  l'étape `zipalign` (recommandée avant la signature v2/v3 — l'aligner APRÈS
  signature invaliderait la signature). Le keystore (`zettelium.jks`, alias
  `zettelium`, mot de passe `zettelium123`) est une clé **locale/dev**, pas
  une clé de production — à ne jamais utiliser pour une publication Play
  Store réelle (Play App Signing recommandé le moment venu).
- **Option "Date" dans le menu contextuel du long appui** (`EditorScreen.kt`,
  à côté de Titre/Gras/Italique/.../Commentaire) : insère `LocalDate.now()`
  au format ISO (`java.time.LocalDate.toString()`, ex. `2026-07-10`) à la
  position du curseur, via la fonction `insertAtCursor` déjà utilisée pour
  l'ID/le lien Zettelkasten (pas un nouveau mécanisme). **Noté pour plus
  tard** (pas demandé cette session) : une vraie barre d'outils pourrait
  remplacer à terme ce menu contextuel pour un accès plus rapide à ce genre
  d'options (Titre/Gras/Italique/Date/...), qui nécessitent aujourd'hui une
  sélection + un appui long à chaque fois.
- **Bug corrigé : "insérer un ID" ignorait le motif de détection configuré**
  (`AppSettings.idPattern`) — `ZettelkastenLinks.generateId()` produisait
  TOUJOURS un horodatage nu à 14 chiffres, sans lien avec un motif
  personnalisé (ex. `id%Y%M%Dx%h%m%s` → notes réelles nommées
  `id20260326x212630`, voir rounds 12/12bis/12ter) : une note NOUVELLEMENT
  créée via ce bouton recevait un ID que son propre motif de détection ne
  reconnaissait pas, cassant la résolution de ses propres backlinks dès la
  création. Corrigé en ajoutant un second réglage, distinct du motif de
  détection (une regex arbitraire n'est pas inversible en général vers un
  générateur) : `AppSettings.idGenerationFormat` (tokens `%Y%M%D%h%m%s`,
  défaut identique au comportement historique), utilisé par
  `ZettelkastenLinks.generateId(format = ...)`. `SettingsScreen` affiche les
  deux réglages l'un sous l'autre avec un aperçu en direct de l'ID que
  génèrerait le format actuel et s'il correspond ou non au motif de
  détection configuré — aide visuelle plutôt que déduction automatique
  (mécanismes fondamentalement différents : substitution de tokens vs regex
  arbitraire). Exporté/importé par `DurableConfigSync` comme le reste des
  réglages scalaires.
- **Bug corrigé : une dizaine de `zettelium (1).ini`, `zettelium (2).ini`,
  etc. créés dans le dépôt primaire, tous à la même minute** (retour
  utilisateur direct) — `DurableConfigSync.scheduleSettingsExport`/
  `scheduleStateExport` lançaient une nouvelle coroutine d'écriture à CHAQUE
  appel (chaque frappe dans un champ de Réglages texte, ex. le motif d'ID),
  sans debounce ni synchronisation. Plusieurs coroutines concurrentes pour
  le MÊME fichier pouvaient chacune faire un `findFile` (fichier pas encore
  créé par la précédente, encore en vol) puis un `createFile` — la plupart
  des `DocumentsProvider` refusent d'écraser un fichier existant du même nom
  lors d'un `createFile` et suffixent silencieusement `" (1)"`, `" (2)"`,
  etc. au lieu d'échouer bruyamment, d'où la série de fichiers observée.
  Corrigé à deux niveaux : debounce 500 ms (un seul job en vol par fichier,
  même principe que `scheduleFullReindexAllRepositories`) ET un
  `kotlinx.coroutines.sync.Mutex` autour de `writeRootFile` (protège aussi le
  cas, plus rare, de deux fichiers DIFFÉRENTS exportés au même instant).
  **Les doublons déjà créés sur l'appareil de l'utilisateur ne sont pas
  nettoyés automatiquement** (fichiers sur un dépôt SAF réel, hors de portée
  de cet environnement) — à supprimer manuellement via un gestionnaire de
  fichiers externe.

`./gradlew test` passe (155 tests, +1 pour `generateId` avec format
personnalisé). **Non testé fonctionnellement sur device par Claude.**

**Round 19 (2026-07-11) — quatre retours de test réel** :
- **Filtre par ID Zettelkasten dans le sélecteur "insérer un lien"**
  (`ZkLinkPickerDialog`) : le champ de filtre ne matchait que le nom de
  fichier — il matche maintenant AUSSI le zkId (affiché sous chaque nom
  depuis toujours), cas d'usage explicite : coller un ID copié depuis une
  autre fiche. Libellé du champ mis à jour ("Filtrer par nom ou ID").
- **"Suivre le lien" dans le menu contextuel du long appui en mode
  édition** : quand le curseur (ou une sélection, ex. `loisir.jardin` ou
  l'ID sélectionnés dans `[[loisir.jardin|id...]]`) chevauche un lien
  Zettelkasten, une entrée "Suivre le lien" apparaît EN TÊTE du menu
  (ordre 0, demande explicite "en haut") et ouvre la fiche liée — même
  résolution par zkId que le clic dans l'aperçu. Détection par
  `ZettelkastenLinks.linkAt(content, selStart, selEnd)` (nouveau helper
  pur, chevauchement inclusif — un curseur juste avant `[[` ou juste après
  `]]` compte, le long appui n'a pas la précision d'un clic souris), 4
  tests unitaires ajoutés.
- **Garde-fou "Enregistrer les modifications ?" généralisé à TOUTES les
  sorties de la note** (`requestLeave(action)` remplace le booléen
  `showExitConfirmation` dédié au seul retour) : suivre un lien (nouveau
  menu contextuel, clic dans l'aperçu, backlink) avec des modifications
  non enregistrées affiche désormais la même confirmation que le bouton
  retour — avant ce round, ces trois chemins de navigation perdaient
  silencieusement les modifications en cours (la navigation remplace
  l'entrée éditeur de la pile, round 12quater, donc détruit le ViewModel
  et son contenu en mémoire). Bug latent corrigé au passage, pas
  seulement pour le nouveau chemin.
- **Réglages accessibles depuis n'importe quelle fiche** (retour : "le
  menu réglages n'est disponible que sur la page d'accueil") : entrée
  "Réglages" ajoutée en fin du menu "Plus d'actions" (⋮) de l'éditeur —
  simple empilement de la route `settings`, l'éditeur reste dans la pile
  (ViewModel et contenu non enregistré survivent à l'aller-retour, pas de
  garde-fou nécessaire ici).
- **Curseur remonté au-dessus du clavier virtuel à son apparition** (retour :
  taper dans la partie basse de l'écran laissait le curseur caché sous le
  clavier, il fallait faire défiler à la main) : le padding IME des rounds
  2/10 rendait le bas *atteignable* au scroll mais ne déclenchait aucun
  défilement automatique — la fenêtre ne se redimensionne pas (Scaffold
  ignore l'IME), seule la zone utile rétrécit, donc l'`EditText` n'avait
  aucune raison de ramener le curseur en vue. Corrigé dans le bloc
  `update` de l'`AndroidView` : à chaque variation de l'inset IME
  (`extraBottomPx`, suivi via `lastImeBottomPx` pour ignorer les
  recompositions sans changement), `bringPointIntoView(selectionStart)`
  est posté — cette API TextView calcule la zone visible hors padding
  (donc au-dessus du clavier) et ne fait rien si le curseur y est déjà.

`./gradlew test` passe (159 tests, +4 pour `linkAt`). **Non testé
fonctionnellement sur device par Claude** — à confirmer par l'utilisateur,
en particulier la remontée du curseur (dépend du timing réel de l'animation
IME sur device).

**Round 19bis (2026-07-11, retour immédiat) — texte de l'aperçu toujours
noir malgré le thème** : le corps de note (paragraphes, listes, tableaux,
définitions) restait noir en aperçu quel que soit le thème de couleurs de
l'éditeur — alors que le round 13 propageait bien la couleur de texte via
`CompositionLocalProvider(LocalContentColor provides ...)`. Cause :
`InlineText` (le point de rendu unique de tout le texte inline de la
preview) repose sur `ClickableText`, un composant **foundation** — seul le
`Text` de **Material3** lit `LocalContentColor` ; pour foundation, une
couleur non spécifiée dans le `TextStyle` retombe sur du noir pur. Le
`LocalContentColor` du round 13 n'a donc jamais eu d'effet sur ces blocs —
seuls les titres (couleur explicite `colors.heading`) et les puces de liste
(`Text` Material3) suivaient déjà le thème, ce qui a masqué le bug tant que
le thème par défaut (texte sombre sur fond clair) était utilisé. Corrigé
dans `InlineText` : si `style.color` n'est pas spécifiée, elle est résolue
explicitement depuis `LocalContentColor.current` — un seul point de
correction pour tous les types de bloc. Leçon : `LocalContentColor` est une
convention **Material**, pas un mécanisme foundation — tout usage direct de
`BasicText`/`ClickableText` doit résoudre sa couleur lui-même.

**Round 20 (2026-07-12) — bande de suggestions du clavier virtuel toujours
vide + nouvelle ligne cachée sous le clavier** : deux retours de test réel,
même origine racine.
- **Bande de suggestions/correction (au-dessus du clavier virtuel, ex.
  Gboard) toujours vide dans l'éditeur** (comparaison explicite : Markor en
  affiche) : `EditorScreen.kt`, bloc `update` de l'`AndroidView`,
  `editText.inputType = ...` était réaffecté SANS CONDITION à chaque
  recomposition — or `update` se relance à CHAQUE frappe, car
  `EditorViewModel.updateContent` réassigne `state` (lu en haut du
  composable via `val state = viewModel.state`), donc toute la fonction
  `EditorScreen` recompose sur chaque caractère tapé. Réaffecter
  `inputType`, même à une valeur strictement identique, fait redémarrer la
  connexion IME côté clavier virtuel — le clavier n'a alors jamais le temps
  de terminer son calcul de suggestions avant d'être interrompu par la
  frappe suivante. Corrigé en ne réaffectant `inputType` que si la valeur
  désirée diffère de la valeur actuelle (`if (editText.inputType !=
  desiredInputType)`).
- **Nouvelle ligne (retour à la ligne) cachée sous le clavier, ne remonte
  pas automatiquement** : `bringPointIntoView` (round 19) n'était appelé
  que quand `extraBottomPx` (inset IME) changeait — donc seulement à
  l'apparition/disparition du clavier, jamais pendant la frappe une fois le
  clavier déjà ouvert à une hauteur stable, alors que c'est exactement le
  cas d'un retour à la ligne en cours de frappe. Ajouté un appel
  `post { bringPointIntoView(selectionStart.coerceAtLeast(0)) }` dans
  `afterTextChanged` du `TextWatcher` (en plus de celui déclenché par la
  variation d'inset IME, conservé) — no-op si le curseur est déjà visible,
  donc sans effet perceptible sur les frappes qui ne déplacent pas le
  curseur hors champ.
- Les deux symptômes partagent la même cause structurelle : le bloc
  `update` d'`AndroidView` se relance à chaque frappe dans cet éditeur (State
  Compose réassigné sur `state`, pas un `StateFlow` throttlé) — toute
  instruction qui y modifie une propriété de vue avec un effet de bord
  (redémarrage IME, relayout, etc.) doit vérifier si un changement réel est
  nécessaire avant de l'appliquer, plutôt que de supposer qu'`update` ne
  s'exécute qu'aux "vrais" changements.

`./gradlew test` passe (159 tests, inchangé — comportement de vue native, pas
couvert par les tests JVM). **Non testé fonctionnellement sur device par
Claude** (pas d'interaction UI possible dans cet environnement) — à
confirmer par l'utilisateur, en particulier avec Gboard (comparaison directe
avec Markor) et un clavier tiers si utilisé.

**Round 21 (2026-07-12) — extensions de fichier reconnues comme notes,
configurables** : retour utilisateur explicite ("comme dans writhdeck-android")
— le navigateur/l'indexation/la création de note ne reconnaissaient que
`.txt`/`.t2t`/`.md`, codés en dur, sans aucun champ pour les étendre (ex.
`.text`, `.zettel`, dépôt partagé avec un outil tiers ayant sa propre
convention). writhdeck-android a un champ équivalent (`AppConfig.browserFilter`,
`Réglages > ... > "Filtre de fichiers"`), mais en glob complet
(`*.txt *.t2t *.md *.ini`) — zettelium reste sur de simples suffixes,
cohérent avec le mécanisme `endsWith` déjà en place (`isNoteFileName`), pas
de moteur de glob ajouté pour ce besoin.
- `AppSettings.noteExtensions` (nouveau réglage global, `SharedPreferences`,
  exporté/importé par `DurableConfigSync` comme les autres réglages
  scalaires) : chaîne libre séparée par virgules et/ou espaces (défaut
  `"txt, t2t, md"`). `noteExtensionsList()` la normalise (suffixes
  minuscules avec point de tête, entrées vides ignorées) et retombe sur la
  liste historique si l'utilisateur vide le champ par erreur — ne jamais
  filtrer TOUS les fichiers du dépôt silencieusement.
- `SafRepositoryAccess.isNoteFileName`/`NOTE_EXTENSIONS` : passé d'une
  fonction *statique* (companion object, liste figée) à une méthode
  d'instance qui relit `AppSettings.getInstance(context).noteExtensionsList()`
  à chaque appel — gouverne à la fois `listChildren`/`listAllNoteFilesRecursive`
  (navigateur + indexation, donc recherche/tags/backlinks) et le choix de
  l'extension par défaut ajoutée à un nom sans extension reconnue
  (`createNoteFile`/`renameNoteFile`, désormais la PREMIÈRE extension
  configurée plutôt que `.txt` codé en dur).
- `AppSettings.setNoteExtensions` déclenche une réindexation complète
  débouncée de tous les dépôts (`scheduleFullReindexAllRepositories`,
  mécanisme déjà en place pour `setIdPattern`, round 12) — sinon un fichier
  auparavant filtré (extension pas encore reconnue) ne réapparaîtrait qu'à
  sa prochaine modification, à cause du cache incrémental par mtime de
  l'indexeur.
- `ZettelkastenLinks.stripNoteExtension`/`linkTarget` (utilisés pour
  construire le libellé d'un lien `[[cible|zkId]]` quand
  `Repository.includeExtensionInLinks` est faux) prennent maintenant un
  paramètre `extensions` optionnel (défaut = l'ancienne liste figée,
  `DEFAULT_NOTE_EXTENSIONS`) plutôt que de rester figés sur `.txt`/`.t2t`/
  `.md` — sinon une note avec une extension nouvellement configurée (ex.
  `.text`) aurait gardé son extension dans ses liens malgré le réglage par
  dépôt. `ZettelkastenLinks` reste un module pur sans `Context` (testable en
  JVM pur) : c'est aux 3 appelants (`EditorViewModel.refreshZettelkasten`,
  `EditorScreen` sélecteur de lien, `LinkRepair.repairAllLinks`) de fournir
  `AppSettings.noteExtensionsList()`.
- Nouveau champ Réglages > "Fichiers" (nouvelle section, avant
  "Zettelkasten" — la reconnaissance de fichier est plus fondamentale que
  les fonctions Zettelkasten qui s'appuient dessus), même style que le champ
  motif d'ID (`OutlinedTextField` + texte d'aide `bodySmall`).

`./gradlew assembleDebug test` passent (159 tests, inchangé — aucun test
JVM ne couvrait `SafRepositoryAccess`/le flux de réglages, dépendant du
Context Android). **Non testé fonctionnellement sur device par Claude.**

**Round 22 (2026-07-13) — trois retours sur le système de thèmes de couleurs
de l'éditeur (round 21 était file d'attente, indépendant)** :
- **Aperçu de thème (Réglages > Éditeur) incomplet** : les pastilles
  sombre/clair affichées à côté du sélecteur de thème
  (`SettingsScreen.kt`) ne montraient que fond/titre/commentaire/balisage —
  la couleur de texte (avant-plan) et la couleur de sélection étaient
  absentes de la liste, donnant l'impression que modifier la couleur de
  texte d'un thème n'avait aucun effet alors qu'elle était en réalité bien
  appliquée dans l'éditeur réel. Les deux couleurs manquantes ajoutées aux
  deux listes (sombre/clair).
- **Bug réel corrigé : éditer un thème par défaut EN PLACE (sans le
  renommer) n'était jamais pris en compte dans l'éditeur, alors que le
  dupliquer sous un nouveau nom fonctionnait** — `EditorScreen.kt`
  résolvait `customColorScheme` via `EDITOR_COLOR_SCHEMES[clé] ?:
  customEditorSchemes[clé]` (palette figée cherchée EN PREMIER). Modifier
  un thème comme "default" en place écrit pourtant bien la palette éditée
  dans `customEditorSchemes` sous la MÊME clé (`EditorThemesScreen
  .onSave`) — mais ce lookup renvoyait toujours la palette figée
  d'origine, la palette personnalisée n'étant jamais consultée pour une
  clé qui existe aussi dans `EDITOR_COLOR_SCHEMES`. Dupliquer fonctionnait
  par accident : un nouveau nom n'existe pas dans la palette figée, donc
  le `?:` retombait correctement sur `customEditorSchemes`.
  `EditorThemesScreen.kt` (liste + aperçu) avait déjà le bon ordre
  (`EDITOR_COLOR_SCHEMES + customSchemes`, le perso l'emporte) — seul le
  point de rendu réel dans `EditorScreen.kt` avait l'ordre inversé.
  Corrigé en inversant la priorité (`customEditorSchemes[clé] ?:
  EDITOR_COLOR_SCHEMES[clé]`).
- **Onglet Sombre/Clair de l'éditeur de thème présélectionné** selon le
  mode de thème effectif actuel (`resolveDarkTheme(settings)`, même
  résolution que `ZetteliumTheme`/l'éditeur de note) plutôt que toujours
  "Sombre" par défaut — `EditorThemeEditor` reçoit désormais un
  `initialTab`.
- **Nouveau réglage `AppSettings.noteExtensionsFilterDisabled`** (Réglages
  > Fichiers, à la suite du champ d'extensions du round 21, demande
  explicite) : une bascule "Désactiver tous les filtres" qui, une fois
  activée, fait considérer TOUT fichier d'un dépôt comme une note (hors
  `backups/`, toujours exclu séparément car c'est un dossier, pas une
  extension) — additif au champ existant, pas un remplacement (un dépôt
  partagé avec des fichiers non-note qu'on veut filtrer reste un cas
  d'usage valide). `SafRepositoryAccess.isNoteFileName` court-circuite le
  test d'extension quand ce réglage est actif ; déclenche la même
  réindexation complète débouncée que `setNoteExtensions` (round 21) ;
  exporté/importé par `DurableConfigSync` comme réglage scalaire
  supplémentaire ; champ de texte des extensions grisé dans
  `SettingsScreen` quand la bascule est active.

`./gradlew compileDebugKotlin test` passent (159 tests, inchangé — aucun
nouveau test JVM, tout ce round touche soit de l'UI Compose soit
`SafRepositoryAccess`, dépendants du Context Android comme le round 21).
**Non testé fonctionnellement sur device par Claude.**

**Round 22 (2026-07-13) — renforcement de la couverture de tests** : pas un
retour de bug, une revue de la couverture existante après le premier commit
git du projet (jusque-là non versionné). Modules purs sans dépendance
Android/Context déjà couverts (`ZettelkastenLinks`, `TagExtractor`,
`IniConfigStore`, `EditorFormatting`, le parseur txt2tags) mais avec des
fonctions publiques jamais testées ou des cas limites absents :
- `Txt2TagsSummaryTest.kt` (nouveau) : `plainText` (aplatissement de tous
  les types d'`Inline`, y compris imbriqués) et `extractTitle` (priorité
  titre > paragraphe > repli, titres/paragraphes vides ignorés).
- `ZettelkastenLinksTest.kt` : ajout de `stripLinks`, `stripNoteExtension`
  (extensions par défaut, liste personnalisée, casse), `linkTarget`
  (`includeExtension` vrai/faux) — fonctions du round 21 (extensions de
  fichier configurables) restées sans test.
- `EditorFormattingTest.kt` : `toggleHeading` avec label `[...]` préservé
  au changement de niveau et niveau hors bornes (clamp), `wrapInline`
  quand le marqueur n'est présent que d'un seul côté (ne doit pas être
  pris pour un encadrement existant), `toggleLinePrefix` sur des lignes
  partiellement préfixées et avec une ligne vide au milieu.

`LinkRepair`/`Indexer`/`SafRepositoryAccess`/`BackupManager`/
`DurableConfigSync`/`AppSettings`/`NoteCursorStore` restent non testés en
JVM pur : ils dépendent tous d'un `Context` Android
(`SharedPreferences`/SAF/Room), et `testImplementation` ne porte que
`junit:junit` (pas de Robolectric/mock du framework Android) — les
couvrir demanderait d'ajouter cette dépendance, non fait ici faute de
demande explicite. `./gradlew test` passe (105 tests JVM purs, +26 par
rapport à avant ce round).

**Round 23 (2026-07-14) — réorganisation des réglages + saisie numérique
directe** : demande explicite de l'utilisateur ("il faut pouvoir entrer une
valeur pour choisir taille police, marges etc"), appliquée aux deux
plateformes à la fois (voir aussi zettelium-web/CLAUDE.md round 9) pour
garder les deux écrans de réglages structurellement alignés.
- **`IntStepperRow`/`FloatStepperRow`** (nouveaux composables privés,
  `SettingsScreen.kt`) : remplacent les paires `IconButton` Remove/Add +
  `Text` en lecture seule pour taille de police, marge horizontale, marge
  verticale et interligne — le `Text` central devient un `OutlinedTextField`
  éditable (`KeyboardType.Number`/`Decimal`, `ImeAction.Done`), validé à la
  perte de focus ou à la touche Terminé (`onFocusChanged`/`KeyboardActions`),
  clampé aux mêmes bornes que les boutons +/-. Les boutons +/- restent
  disponibles pour l'ajustement fin.
- **Réorganisation des sections** (demande explicite d'ordre) :
  **Thème** (mode Système/Clair/Sombre, couleur dynamique Android 12+,
  palette de l'éditeur + aperçu + "Modifier les couleurs" — ce dernier bloc
  déplacé ici depuis la section Éditeur) → **Éditeur** (police, taille,
  marges, interligne, sauvegarde automatique — déplacée ici depuis le haut
  de l'écran) → **Langue** → **Fichiers** → **Zettelkasten**.
  `./gradlew compileDebugKotlin --rerun-tasks` et `./gradlew test`
  (159 tests JVM purs, inchangé — ce round ne touche que des composables
  Compose, aucune logique pure nouvelle) passent après réorganisation.
  **Non testé fonctionnellement sur device** (pas d'émulateur dans cet
  environnement) — à confirmer par l'utilisateur, en particulier le
  comportement du clavier numérique et le clamp à la perte de focus.

**Round 24 (2026-07-16) — recherche dans le texte en cours d'édition +
saut à la première occurrence depuis une recherche de contenu** : demande
explicite, appliquée aux deux plateformes à la fois (voir aussi
zettelium-web/CLAUDE.md round 14 pour le miroir côté web).
- **Barre de recherche dans l'éditeur** (`EditorSearchBar.kt`, nouveau),
  ouverte depuis le menu "Plus d'actions" -> "Rechercher" (masquée en mode
  aperçu, comme insérer ID/lien) : affichée sous la barre d'appli (slot
  `topBar` du `Scaffold`, dans un `Column` avec la `CenterAlignedTopAppBar`)
  plutôt qu'en feuille modale, pour rester visible pendant qu'on navigue
  les correspondances. `EditorSearch.findMatches(text, query)` (nouveau,
  `EditorSearch.kt`, fonction pure testée en JVM — même esprit que
  `EditorFormatting.kt`) renvoie les décalages de chaque occurrence
  (insensible à la casse). **Déviation délibérée de zettelium-web** : pas
  de surlignage de TOUTES les correspondances via des spans — le
  `FlingEditText` natif affiche déjà sa propre sélection en surbrillance
  (`setHighlightColor`), donc `jumpToMatch` se contente de déplacer la
  sélection sur la correspondance courante (`EditText.setSelection(start,
  end)`, qui fait défiler tout seul jusqu'à la rendre visible — même
  raisonnement que `navigateToToc`) ; répliquer le mécanisme d'overlay web
  aurait été une complexité inutile sur un widget qui gère déjà cet
  affichage lui-même. Compteur "position/total" (`%1$d/%2$d`), ou le texte
  "Aucun résultat" existant (`search_no_results`, réutilisé) si la requête
  ne matche rien.
- **Focus automatique du champ de recherche seulement à une ouverture "à
  vide"** (`LaunchedEffect(showSearch) { if (showSearch && searchQuery
  .isEmpty()) searchFocusRequester.requestFocus() }`) : une ouverture avec
  une requête déjà présente vient forcément du point suivant, où le focus
  doit rester sur l'éditeur (déjà donné par `jumpToMatch`), pas revenir sur
  le champ de recherche — condition dérivée de l'état existant plutôt
  qu'un booléen dédié en plus, pour éviter une course entre deux
  `LaunchedEffect` concurrents.
- **Recherche de CONTENU (`SearchScreen`) -> saut direct à la première
  occurrence** : `onOpenNote` gagne un 4e paramètre (`String?`, le terme
  cherché — non nul seulement en mode `SearchMode.CONTENT`) ; transmis par
  `AppNavigation.kt` en paramètre de requête optionnel sur la route
  éditeur (`editor/{...}?searchQuery={searchQuery}`, `NavType.StringType`
  nullable) plutôt qu'un nouveau segment de chemin obligatoire, pour ne pas
  casser les deux autres points d'entrée de l'éditeur (navigateur de
  fichiers, suivi de lien) qui continuent de naviguer sans ce paramètre
  (défaut `null`). `EditorScreen` reçoit `initialSearchQuery: String? =
  null` ; un `LaunchedEffect(Unit)` posé dans la branche `EditorState
  .Loaded` (donc qui ne s'exécute qu'une fois pour la durée de vie de
  cette composition, pas à chaque frappe qui réassigne `state`) ouvre la
  recherche et saute à la première correspondance dès que le contenu est
  chargé.
- **Tests** : `EditorSearchTest.kt` (4 cas — occurrences multiples
  insensibles à la casse, requête vide, aucune correspondance,
  correspondances adjacentes non chevauchantes). `./gradlew assembleDebug
  test` passent (109 tests JVM debug, +4). **Non testé fonctionnellement
  sur device** (pas d'émulateur dans cet environnement) — à confirmer par
  l'utilisateur, en particulier le focus du champ de recherche et le
  défilement natif de `FlingEditText` sur une correspondance lointaine
  dans un document long.

**Round 24bis (2026-07-16, retour de test réel) — le clavier virtuel se
fermait à chaque lettre tapée dans la recherche** : `jumpToMatch` (appelée
par `runSearch` à CHAQUE frappe via `onQueryChange`, voir round 24)
appelait `editor.requestFocus()` sans condition — déplaçait le focus texte
du champ de recherche Compose (`OutlinedTextField`) vers la vue native
`FlingEditText` après chaque lettre, un changement de cible pour l'IME qui
ferme le clavier au lieu de continuer à afficher les suggestions pour la
frappe suivante (même famille de piège que le round 20 : redémarrer la
connexion IME sans raison réelle). Le principe "ne pas voler le focus au
champ de recherche pendant la frappe" était déjà documenté et respecté côté
zettelium-web (`selectMatch`, round 13/14) — oublié ici en portant la
logique côté Android. Corrigé : `jumpToMatch`/`runSearch` prennent un
paramètre `focusEditor: Boolean = false` ; seul l'appel du saut initial
depuis une recherche de CONTENU (`LaunchedEffect(Unit)`, pas de frappe en
cours dans le champ à ce moment-là) passe `focusEditor = true`. Next/Prev
et la frappe elle-même laissent désormais le focus sur le champ de
recherche — `EditText.setSelection` continue de faire défiler la
correspondance en vue sans avoir besoin du focus. `./gradlew assembleDebug
test` passent (109 tests, inchangé — correction de comportement de focus,
pas de nouvelle logique pure). **Non vérifiable sans device** dans cet
environnement — corrigé par lecture de code à partir du symptôme rapporté,
à confirmer par l'utilisateur.

**Round 25 (2026-07-23) — "garder l'écran allumé"** : demande explicite,
porté du même réglage dans `~/src/scores` (`FLAG_KEEP_SCREEN_ON`).
`AppSettings.keepScreenOnEnabled` (réglage global, `SharedPreferences`,
exporté/importé par `DurableConfigSync` comme les autres réglages
scalaires) ; `MainActivity` applique/retire `WindowManager.LayoutParams
.FLAG_KEEP_SCREEN_ON` sur `window` via un `LaunchedEffect(keepScreenOn)` —
s'applique à toute l'appli, pas seulement à l'éditeur. Deux points d'accès
pour le même réglage (pas un état par note) : Réglages > Éditeur (`Switch`,
juste après "Sauvegarde automatique") et le menu "Plus d'actions" (⋮) d'une
fiche, juste en dessous de "Restaurer une sauvegarde" (demande explicite de
placement) — `DropdownMenuItem` avec icône case à cocher
(`Icons.Filled.CheckBox`/`CheckBoxOutlineBlank`) reflétant l'état courant,
qui bascule le réglage global sans fermer irrémédiablement la fiche.
`./gradlew compileDebugKotlin test` passent (159 tests, inchangé — pas de
nouvelle logique pure, uniquement `MainActivity`/réglages/menu). **Non
testé fonctionnellement sur device par Claude** (pas d'émulateur dans cet
environnement) — à confirmer par l'utilisateur.

**Round 26 (2026-07-23) — trois écarts de parité avec zettelium-web + annuler/rétablir
dédiés** : suite à une question exploratoire ("que proposes-tu d'autre ?"), l'utilisateur a
retenu 3 des écarts de parité identifiés en comparant avec zettelium-web/CLAUDE.md, plus une
demande indépendante ("undo/redo dédiés") ; les modèles de note ont été explicitement écartés
("on peut créer une note modèle et la dupliquer").
- **"Nouvelle note" depuis le menu d'actions d'un fichier** (`BrowserScreen`, clic long) :
  simple entrée supplémentaire ouvrant le MÊME dialogue que le bouton "+" — contrairement à
  zettelium-web (où le fichier ciblé peut venir d'un résultat de recherche récursive, donc
  d'un dossier différent de celui affiché), ce menu n'existe ici que pour les fichiers du
  dossier COURAMMENT affiché : la note créée atterrit forcément au même endroit que via "+",
  aucune logique de résolution de dossier cible séparée n'était nécessaire.
  - **Dupliquer** (`BrowserViewModel.duplicateNote`) : copie dans le même dossier sous
  `<base>_copy<ext>`. Vérifie la collision de nom AVANT de créer (contre `BrowserState
  .Loaded.files`, le dossier affiché) plutôt que de laisser
  `DocumentsContract.createDocument` auto-suffixer silencieusement en cas de collision
  (`" (1)"`, etc. — piège déjà rencontré avec les doublons `zettelium (N).ini`, voir round
  18) : bloque avec un message dédié à la place.
- **"Aller à l'ID Zettelkasten"** (menu "Plus d'actions" de l'éditeur, masqué en aperçu comme
  rechercher/insérer ID/lien) : `ZettelkastenLinks.findBodyIdOccurrence(content, idRegex)`
  (nouveau, pur, testé) localise la première occurrence de l'ID PROPRE de la note dans le
  corps, en sautant celles qui chevauchent un lien `[[cible|id]]` existant — même précédence
  que `extractId` (le nom de fichier gagne outright : si l'ID vient du nom, message dédié
  plutôt que de chercher quand même dans le texte). `EditorViewModel.goToId`/`GoToIdResult`
  distingue "l'ID vient du nom de fichier" de "aucun ID du tout"/"non trouvé dans le corps"
  (ce dernier cas ne devrait en théorie pas se produire, sauf si le motif de détection a
  changé sans réindexation entre-temps).
- **Annuler/rétablir dédiés** (`EditorUndoStack.kt`, nouveau module pur testé en JVM) :
  `EditText` n'expose aucun mécanisme d'annulation fiable multi-plateforme (contrairement à
  un `<textarea>` web, qui s'appuie sur `execCommand('undo')` natif du navigateur — voir
  zettelium-web/CLAUDE.md). Chaque entrée de la pile est un INSTANTANÉ complet du contenu, pas
  un diff (le contenu est déjà porté en entier comme une seule `String`, cohérent avec le
  reste de l'éditeur) ; les frappes consécutives (insertion/suppression d'UN seul caractère,
  moins de 750 ms d'écart) sont coalescées en une seule entrée pour qu'"annuler" défasse des
  groupes de frappe plutôt qu'un caractère à la fois — tout changement multi-caractères
  (collage, mise en forme, insertion d'ID/lien/date, restauration de sauvegarde) reste
  systématiquement sa propre étape. Placé question posée à l'utilisateur : icônes dédiées
  dans la barre d'appli vs menu "Plus d'actions" vs menu contextuel du long appui — l'
  utilisateur a choisi le menu "Plus d'actions" (en tête de liste, avant Rechercher),
  cohérent avec la convention déjà en place pour les actions fréquentes de cet écran.
  `EditorViewModel.undo()`/`redo()` se contentent de réassigner `state.content` : la
  réconciliation déjà en place dans `EditorScreen` (l'`AndroidView.update`, qui compare le
  texte affiché à `state.content` et appelle `setText` en cas de divergence — mécanisme
  existant pour `restoreBackup`/le rechargement externe) applique le changement au widget
  natif sans code supplémentaire ; le `TextWatcher` déclenché en retour rappelle bien
  `updateContent`, mais avec un texte déjà à jour, donc sans effet (pas de double entrée).
  Pile réinitialisée à chaque (re)chargement complet du contenu depuis le disque (ouverture,
  rechargement après conflit externe) — annuler au-delà n'aurait pas de sens.
  **Bug détecté et corrigé par le premier passage de tests** (pas en lecture de code) : le
  sentinel initial `lastEditAtMillis = 0L` (pour "pas d'édition précédente") coalesçait à
  tort la toute première frappe après construction/undo si `nowMillis` était proche de 0 —
  invisible en usage réel (`System.currentTimeMillis()` est toujours un grand nombre) mais
  révélé immédiatement par un test unitaire utilisant des petits timestamps. Corrigé en
  `Long?` nullable (`null` = pas de frappe précédente, jamais coalescé) plutôt qu'un sentinel
  numérique — plus robuste, indépendant de l'échelle des timestamps réels.

`./gradlew compileDebugKotlin test` passent (172 tests, +13 : 3 pour
`findBodyIdOccurrence`, 7 pour `EditorUndoStack`). **Non testé fonctionnellement sur device
par Claude** (pas d'émulateur dans cet environnement) — à confirmer par l'utilisateur, en
particulier le ressenti du regroupement des frappes à l'annulation et le repositionnement du
curseur après un annuler/rétablir (clampé sur la position courante, pas recalculé à l'endroit
exact de l'édition défaite — simplification assumée, cohérente avec `restoreBackup`).

**Round 27 (2026-07-29) — recherche sur la page d'accueil + notes chiffrées façon
QOwnNotes** : deux demandes explicites indépendantes.
- **Recherche accessible directement depuis la page d'accueil**
  (`RepositoryPickerScreen`) : nouvelle icône dans la barre d'appli (avant l'icône
  Réglages), route `Routes.SEARCH_ALL` (`"search"`, sans `repositoryId`) distincte de
  `Routes.SEARCH` (`"search/{repositoryId}"`, inchangée pour les points d'entrée existants
  — navigateur/recherche depuis un dépôt). `SearchScreen`/`SearchViewModel.repositoryId`
  passe de `Long` à `Long?` : `null` (pas de dépôt ambiant) force la portée
  `SearchScope.ALL_REPOSITORIES` dès l'initialisation et masque le sélecteur "Ce dépôt"/
  "Tous les dépôts" (rien à choisir sans dépôt ambiant) — la portée "tous les dépôts"
  existait déjà depuis le round 17, seul le point d'entrée sans dépôt était manquant.
- **Notes chiffrées compatibles QOwnNotes** (`qon-crypto: 2`, exemple fourni par
  l'utilisateur — une note synchronisée/partagée avec cet outil) : parité complète
  déchiffrer + rechiffrer (pas une simple vue en lecture seule), mot de passe **jamais
  persisté**, redemandé à chaque ouverture de note — les deux choisis explicitement par
  l'utilisateur parmi les options proposées.
  - `crypto/NoteCrypto.kt` (nouveau, pur, testé en JVM — `NoteCryptoTest.kt`, 8 tests) :
    format et primitives reconstitués en lisant le code source réel de QOwnNotes sur
    GitHub (`pbek/QOwnNotes`, `src/entities/note.cpp` + `src/libraries/botan/
    botanwrapper.cpp`, fonctions `encryptNoteText`/`decryptEncryptedNoteText`/
    `EncryptV2`/`DecryptV2`) plutôt que déduits de l'exemple fourni — PBKDF2-HMAC-SHA1
    (300 000 itérations, 64 octets dérivés : 32 = clé AES, 32 = clé MAC), AES-256-CBC-
    PKCS7, HMAC-SHA1(macKey, nonce ‖ texte chiffré) vérifié avant tout déchiffrement.
    PBKDF2 est réimplémenté à la main (RFC 8018, via `javax.crypto.Mac`) plutôt que via
    `SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")` — voir SKILLS.md pour le
    raisonnement (encodage du mot de passe non-ASCII non garanti identique à l'UTF-8 de
    Qt/Botan avec l'API `PBEKeySpec`/`char[]`). `findEncryptedBlock` détecte les
    marqueurs `<!-- BEGIN ENCRYPTED TEXT --`/`-- END ENCRYPTED TEXT -->` (mêmes
    marqueurs que l'exemple fourni) ; `buildDecryptedText`/`encryptNoteText`
    reconstruisent le texte complet (titre en clair + corps) — voir SKILLS.md pour la
    limite connue et volontaire sur les espacements (une ligne vide de plus après un
    cycle chiffrer→déchiffrer, fidèle au comportement réel de QOwnNotes, pas une
    régression de cette traduction).
  - `EditorViewModel` : nouvel état `EditorState.PasswordRequired` (bloc chiffré détecté
    à l'ouverture, avant tout déchiffrement) et `EditorState.Loaded.isEncrypted` — le
    `content` affiché/édité reste TOUJOURS le texte en clair (édition, undo, recherche,
    TOC portent dessus sans changement), seule l'écriture sur disque
    (`toDiskContent`, appelé par `performSave` ET par le flush pré-renommage de
    `renameNote` — oublié dans une première passe, aurait silencieusement déchiffré la
    note au premier renommage) rechiffre à la volée avec un nouveau salt/nonce à chaque
    fois (jamais réutilisés, comme QOwnNotes). Le mot de passe de session
    (`cryptoPassword`) vit dans un champ privé du ViewModel, PAS dans `EditorState` —
    évite qu'il apparaisse dans un `toString()`/log accidentel de l'état Compose.
    `reloadFromDisk` (conflit externe) réutilise le mot de passe déjà connu de la
    session s'il fonctionne encore (pas une "nouvelle ouverture"), sinon re-demande.
  - UI (`EditorDialogs.kt`) : `NotePasswordDialog` (déverrouillage, affiche une erreur
    sans effacer la saisie si le mot de passe est incorrect) ; `EncryptNoteDialog`
    (mot de passe + confirmation — une faute de frappe à l'encryption rendrait la note
    illisible) ; `DecryptNoteConfirmDialog` (retrait définitif du chiffrement). Menu
    "Plus d'actions" de l'éditeur : "Chiffrer la note"/"Déchiffrer la note" selon l'état
    courant (jamais les deux) ; icône cadenas non cliquable dans la barre d'appli quand
    la note ouverte est chiffrée (retour visuel, inspiré de QOwnNotes).
  - Les autres surfaces (navigateur, recherche, indexation, déplacer/renommer/
    dupliquer/supprimer une note) n'ont pas changé : elles opèrent sur les octets bruts
    du fichier (SAF `readDocument`/`writeDocument`, jamais de déchiffrement), donc une
    note chiffrée s'y comporte comme n'importe quel autre fichier — seul le titre (les
    1-2 premières lignes, gardées en clair par construction du format) reste identifiable
    dans les listes/résultats de recherche, le corps chiffré n'est ni indexé en clair ni
    cherchable par contenu (attendu, même limite que QOwnNotes lui-même).

`./gradlew assembleDebug test` passent (127 tests JVM, +8 pour `NoteCryptoTest`).
**Non testé fonctionnellement sur device par Claude** (pas d'émulateur dans cet
environnement) — à confirmer par l'utilisateur, en particulier avec une vraie note
chiffrée par QOwnNotes lui-même (interopérabilité réelle, pas seulement le round-trip
interne testé ici) et un mot de passe contenant des accents.

**Round 28 (2026-07-29) — favoris (clic long, "comme renommer etc")** : demande
explicite ; question posée à l'utilisateur sur l'emplacement de stockage (deux options :
réutiliser `zettelium_state.json` vs un nouveau fichier dédié à la `.zettelium.json`
suggéré par l'utilisateur lui-même, à la writhdeck-android) — **réutiliser
`zettelium_state.json` retenu**, sur ma recommandation.
- `data/storage/NoteFavoritesStore.kt` (nouveau) : calqué explicitement sur
  `NoteCursorStore` (round 11) — même nature de donnée (par-note, pas du contenu de
  note, doit survivre à une désinstallation). `SharedPreferences` (`Set<String>` d'URI
  SAF) = source de vérité locale rapide ; `DurableConfigSync.exportState`/
  `importIfAvailable` mirroré pour ajouter un tableau `"favorites"` à
  `zettelium_state.json` (pas de nouveau fichier dans le dépôt primaire) — même
  raisonnement que pour les curseurs : pas de contenu de note, mais une préférence
  utilisateur trop précieuse pour rester seulement en `SharedPreferences`/Room (effacés
  à la désinstallation). `RestoreResult`/le dialogue "Configuration retrouvée" mentionnent
  désormais aussi le nombre de favoris restaurés, en plus des positions de curseur.
- **L'URI (clé du favori) change au renommage/déplacement d'une note** — même piège
  que `Link`/backlinks (CLAUDE.md, "clée par `fromDocumentUri`, pas par `noteId`") : sans
  transfert explicite, un favori "disparaîtrait" silencieusement à un renommage.
  `NoteFavoritesStore.rekey(oldUri, newUri)` appelé aux trois points qui changent déjà
  l'URI d'une note existante : `BrowserViewModel.renameNote`, `BrowserViewModel.moveNote`
  (seulement pour l'issue `MOVED` — un `COPIED_BUT_SOURCE_KEPT` laisse le favori sur la
  source, ne le duplique pas sur la copie), et `EditorViewModel.renameNote` (second
  chemin de renommage, menu "Plus d'actions" de l'éditeur, distinct du clic long dans
  `BrowserScreen`). `BrowserViewModel.deleteNote` nettoie l'entrée au lieu de la laisser
  orpheline. Une note **dupliquée** ne reprend PAS le favori de l'originale (décision
  volontaire : c'est une note distincte, comportement cohérent avec le reste de
  `duplicateNote`, qui ne copie aucun autre état dérivé non plus).
- **UI** (`BrowserScreen.kt`) : étoile pleine (`Icons.Filled.Star`) en `trailingContent`
  de chaque note favorite dans la liste — indicateur seul, pas cliquable (le clic long
  reste le seul point d'entrée pour basculer, demande utilisateur explicite). Bascule
  ajoutée en tête du menu d'actions du clic long (avant Renommer/Déplacer/Dupliquer/
  Nouvelle note/Supprimer) — seule action de ce menu qui s'applique en un seul tap sans
  ouvrir de dialogue supplémentaire, placée en premier pour cette raison. Aucun toggle
  favori ajouté côté éditeur (menu "Plus d'actions") — non demandé, cohérent avec
  "clic long... comme pour renommer" qui ne mentionne que `BrowserScreen`.
- Pas de section Réglages ni de tri "favoris d'abord" ajoutés — non demandés cette
  session, périmètre volontairement limité à ce qui a été explicitement demandé.
- Pas de nouveau test JVM (même limite déjà documentée pour `NoteCursorStore`/
  `AppSettings` : dépend de `Context`/`SharedPreferences`, hors de portée de
  `testImplementation` = `junit:junit` seul, pas de Robolectric).

`./gradlew compileDebugKotlin test assembleDebug` passent (127 tests, inchangé — aucune
nouvelle logique pure). **Non testé fonctionnellement sur device par Claude** (pas
d'émulateur dans cet environnement) — à confirmer par l'utilisateur, en particulier le
transfert du favori à travers un renommage/déplacement réel et la restauration depuis
`zettelium_state.json` après réinstallation.

**Round 29 (2026-07-29) — raccourcis d'application** : suite à une question exploratoire
("que pourrait-on rajouter d'autre ?"), l'utilisateur a retenu ce seul item parmi 4 pistes
proposées (toutes issues de la liste déjà identifiée au round 17, "à reproposer si
utile") — partage rapide `ACTION_SEND`, widget d'écran d'accueil et graphe de liens non
retenus cette session, à reproposer si utile. Synergie explicite avec les favoris (round 28,
juste avant).
- **Raccourci STATIQUE "Nouvelle note"** (`res/xml/shortcuts.xml`, déclaré une fois pour
  toutes, référencé depuis `AndroidManifest.xml` via `<meta-data
  android:name="android.app.shortcuts">`) : ouvre l'appli sur le navigateur du dépôt
  **primaire** (même notion que `DurableConfigSync`, le premier dépôt ajouté —
  `RepositoryDao.getFirst()`) avec le dialogue "Nouvelle note" déjà ouvert
  (`BrowserScreen.initialShowNewNoteDialog`, nouveau paramètre, même convention que
  `EditorScreen.initialSearchQuery` du round 24 — un paramètre de requête optionnel sur la
  route plutôt qu'un nouveau segment de chemin). Aucun dépôt enregistré : simple
  démarrage normal (écran d'accueil), pas d'erreur.
- **Raccourcis DYNAMIQUES pour les notes favorites** (`data/storage/NoteShortcuts.kt`,
  nouveau, `ShortcutManagerCompat`) : jusqu'à 4 raccourcis, reconstruits INTÉGRALEMENT
  (pas patchés) à chaque mutation de `NoteFavoritesStore` — un renommage change à la fois
  l'id du raccourci (= URI du document) et son libellé, `setDynamicShortcuts` remplace
  l'ensemble en un appel, aucun raccourci orphelin à nettoyer à la main. Triés par
  `lastModified` décroissant (l'ordre d'un `Set<String>` issu de `SharedPreferences.
  getStringSet` n'est PAS garanti stable d'un lancement à l'autre) ; nouvelle requête
  `NoteDao.getByUris(documentUris)` (pas de scope `repositoryId`, les favoris sont globaux)
  pour résoudre URI -> nom de fichier/dépôt. Rafraîchi (`refreshFavoriteShortcuts`,
  `runCatching`, best-effort — jamais bloquant) après CHAQUE point qui touche déjà
  `NoteFavoritesStore` : `BrowserViewModel.toggleFavorite`/`deleteNote`/`renameNote`/
  `moveNote` (factorisés dans un nouveau `notifyFavoritesChanged()` privé),
  `EditorViewModel.renameNote`, et `DurableConfigSync.importIfAvailable` (restauration
  après réinstallation — best-effort limité aux favoris dont le dépôt est déjà réindexé à
  cet instant, typiquement seulement celui qu'on vient de ré-ajouter).
- **Ouverture directe d'une note depuis un raccourci dynamique** : `NoteShortcuts
  .openNoteIntent` porte `repositoryId`/`documentUri`/`documentName` en extras (déjà connus
  au moment de la construction du raccourci, pas de résolution asynchrone nécessaire côté
  navigation, contrairement au raccourci statique). `MainActivity` résout l'intent
  (`resolveDeepLink`, `NoteShortcuts.kt`) en un `PendingDeepLink` (`OpenNote`/`NewNote`,
  scellé) exposé comme état Compose (`mutableStateOf`, pas juste lu une fois dans
  `onCreate`) ; `AppNavigation` reçoit ce `pendingDeepLink` et navigue une seule fois via
  `LaunchedEffect(pendingDeepLink)`, puis le "consomme" (callback `onDeepLinkConsumed`,
  remis à `null`) pour ne pas re-naviguer à chaque recomposition/rotation d'écran.
- **`android:launchMode="singleTask"` ajouté sur `MainActivity`** (absent avant ce round,
  défaut `"standard"`) : sans ça, taper un raccourci pendant que l'appli est déjà ouverte
  aurait empilé une SECONDE instance de l'Activity (deux piles de navigation Compose
  distinctes, état dupliqué) au lieu de réutiliser la même — `onNewIntent` (nouveau,
  `MainActivity`) reçoit l'intent du raccourci sur l'instance existante et met à jour le
  même état `pendingDeepLink`.
- **Icônes** (`res/drawable/ic_shortcut_new_note.xml`/`ic_shortcut_favorite.xml`,
  vectorielles, silhouette simple) : même esprit que `ic_launcher_monochrome.xml`
  ("silhouette simplifiée... complexité non justifiée pour une icône annexe qu'on ne peut
  pas visualiser sans device") — page+"+" et étoile (même glyph que l'indicateur favori de
  `BrowserScreen`), pas de tentative de reproduire fidèlement les icônes Material Design
  vectorielles utilisées ailleurs dans l'appli (accès au path data exact non garanti).

`./gradlew compileDebugKotlin test assembleDebug` passent (127 tests, inchangé — aucune
nouvelle logique pure testable en JVM, tout ce round touche `ShortcutManagerCompat`/
`Intent`/Compose, dépendants du framework Android). **Non testé fonctionnellement sur
device par Claude** (pas d'émulateur dans cet environnement, et les raccourcis
d'application ne sont de toute façon visibles qu'au vrai appui long sur l'icône du
launcher, pas simulable ici) — à confirmer par l'utilisateur : le raccourci statique
apparaît-il bien à l'appui long, les raccourcis dynamiques se mettent-ils à jour en
ajoutant/retirant un favori, `singleTask` ne casse-t-il pas un autre flux de navigation
existant (ex. reprise après mise en arrière-plan prolongée).

**Round 30 (2026-07-29) — évaluation de s-expressions dans le menu contextuel** : demande
explicite, port direct de `~/src/scite/sexpr_eval.lua` (évaluateur Lisp-like utilisé dans
SciTE — tokenizer/parser/évaluateur sur la grammaire `expr := nombre | symbole | "(" expr*
")"`, table de fonctions ouverte).
- `ui/SExprEval.kt` (nouveau, pur, testé en JVM — `SExprEvalTest.kt`, 16 tests) : même
  algorithme que la version Lua (tokenizer par caractères, parser récursif descendant,
  évaluateur qui résout le premier élément d'une liste comme nom de fonction), même table
  de fonctions (`+ * - / mod min max abs sqrt expt floor ceil`), même formatage ("6" pas
  "6.0" pour un résultat entier, sinon la représentation par défaut). Différence
  volontaire avec l'original : `SExprEval.evaluate` renvoie un type scellé
  (`Success`/`Failure`) au lieu d'imprimer une erreur sur la console SciTE (qui n'existe
  pas ici) — c'est à l'appelant (`EditorScreen`) de décider quoi faire de l'échec.
- **Menu contextuel du long appui** (`EditorScreen.kt`) : entrée "Évaluer" ajoutée en fin
  de liste (après "Date"), visible SEULEMENT quand la sélection courante n'est pas vide
  (`editText.selectionStart != editText.selectionEnd`) — contrairement aux autres actions
  de ce menu (Titre/Gras/.../Date, qui basculent la ligne ou insèrent au curseur sans
  sélection), évaluer une sélection vide n'a pas de sens ; la version SciTE gérait ce cas
  avec un message d'erreur runtime, ici l'option est simplement absente du menu.
- **Remplacement du texte** : réutilise `insertAtCursor` (déjà utilisé pour ID/lien/date),
  qui opère déjà sur la sélection courante de l'`EditText` — pas de nouveau mécanisme.
  Succès : la sélection devient `"<expression> = <résultat>"` (identique au comportement
  SciTE, ex. `(+ 75 1581 1000)` → `(+ 75 1581 1000) = 2656`). Échec (parenthèse manquante,
  fonction inconnue, etc.) : snackbar avec le message d'erreur, texte de l'éditeur
  inchangé — pas de modification silencieuse ou partielle.

`./gradlew compileDebugKotlin test assembleDebug` passent (143 tests, +16 pour
`SExprEvalTest`). **Vérifié fonctionnellement sur device par l'utilisateur** ("tout
fonctionne très bien", 2026-07-29) — couvre l'ensemble des rounds 27 à 30 (notes
chiffrées, recherche depuis la page d'accueil, favoris, raccourcis d'application,
évaluation de s-expressions).

**Round 31 (2026-07-30) — deux notations d'évaluation supplémentaires (RPN + infixe),
autodétection sans ambiguïté** : suite au round 30 (évaluation de s-expressions préfixe style
Lisp), l'utilisateur a demandé une notation RPN/Forth (`34 12 -`) — question posée sur
l'opportunité d'une autodétection vs un second menu, autodétection retenue, puis l'utilisateur
a demandé d'ajouter EN PLUS une notation infixe façon calculatrice (`34-12=`) tout en gardant
le RPN, avec le `=` final rendu OBLIGATOIRE pour lever toute ambiguïté entre les deux (RPN
n'en porte jamais).
- `ui/RpnEval.kt` (nouveau, pur, testé — `RpnEvalTest.kt`, 9 tests) : évaluateur à pile
  classique — chaque nombre est empilé, chaque opérateur dépile 2 opérandes (binaire :
  `+ - * / mod min max expt`) ou 1 (unaire : `abs sqrt floor ceil`) et empile le résultat ;
  `34 12 -` = 34 - 12 = 22 (le premier poussé est le premier terme, comme sur une pile Forth
  réelle) ; échec si la pile ne contient pas exactement un élément en fin de calcul (expression
  incomplète ou surnuméraire), pas de résultat partiel silencieux.
- `ui/InfixEval.kt` (nouveau, pur, testé — `InfixEvalTest.kt`, 10 tests) : analyseur descendant
  récursif standard avec précédence classique (`^` associatif à droite > `* / mod` > `+ -`),
  parenthèses de regroupement, moins unaire — `parseExpr` → `parseTerm` → `parsePower` →
  `parseUnary` → `parseAtom`, chaque niveau délègue au suivant (plus prioritaire) avant de
  consommer son propre opérateur, la précédence est donc encodée dans l'imbrication plutôt que
  dans une table externe. **Le `=` final est obligatoire** (`evaluate` échoue immédiatement
  s'il est absent, avant même de tokenizer) : c'est le seul signal qui distingue une expression
  infixe d'une expression RPN, les deux pouvant sinon se ressembler superficiellement (nombres
  et opérateurs séparés par des espaces).
- `ui/MathExprEval.kt` (nouveau) : point d'entrée unique appelé depuis `EditorScreen`
  (remplace l'appel direct à `SExprEval.evaluate`), dispatch sur la FORME de la sélection —
  `=` final → infixe ; sinon `(` en tête → préfixe Lisp (`SExprEval`, round 30, inchangé) ;
  sinon → RPN. Les trois formes sont mutuellement exclusives par construction (un `=` final
  gagne même sur une sélection qui commence aussi par une parenthèse, ex. `(3+4)*2=` — testé
  dans `MathExprEvalTest.kt`, 5 tests), donc pas de cas où deux évaluateurs pourraient se
  disputer la même sélection.
- **`SExprEval.formatNumber` passé de `private` à `internal`** (seul changement dans le fichier
  round 30) pour être partagé par les trois évaluateurs sans dupliquer le même formatage
  ("6" pas "6.0" pour un résultat entier) trois fois — `RpnEval`/`InfixEval` l'appellent via
  `SExprEval.formatNumber(...)`.
- Aucun nouveau texte visible ajouté : le libellé de menu "Évaluer" (`editor_ctx_eval_sexpr`,
  round 30) et le message d'erreur (`editor_eval_sexpr_error`) restent génériques et
  s'appliquent identiquement aux trois notations, pas de distinction UI nécessaire — l'utilisateur
  voit juste "Évaluer" échouer ou réussir selon la forme de sa sélection.

`./gradlew compileDebugKotlin testDebugUnitTest assembleDebug` passent (167 tests, +24 : 9 pour
`RpnEvalTest`, 10 pour `InfixEvalTest`, 5 pour `MathExprEvalTest`). **Non testé
fonctionnellement sur device par Claude** (pas d'émulateur dans cet environnement) — à
confirmer par l'utilisateur, en particulier le ressenti de l'autodétection entre les trois
formes (notamment qu'une sélection RPN commençant par un nombre négatif, ex. `-5 3 +`, ne
soit pas confondue avec autre chose) et la précédence infixe sur des cas réels.

**Round 32 (2026-07-30) — gestion des listes** : demande explicite ("je voudrais aussi pouvoir
gérer des listes") — question posée à l'utilisateur sur la portée exacte (le parseur gère déjà
`-`/`+`/`:` imbriqués depuis la phase 3, mais l'éditeur n'offrait aucune assistance de saisie
pour eux), les 4 pistes proposées ont toutes été retenues : continuation auto à l'Entrée,
bouton "Liste" dans le menu contextuel, cases à cocher, indentation/désindentation dédiée.
- **Continuation automatique du marqueur de liste à l'Entrée**
  (`EditorFormatting.continueListOnNewline`, pur, testé) : taper Entrée dans un item non vide
  (`-`/`+`/`:`) reconduit le même marqueur (indent et type identiques) sur la nouvelle ligne ;
  taper Entrée sur un item VIDE (juste le marqueur) le retire au lieu de le reconduire —
  convention "ligne vide = sortir de la liste" (Notion, Markor, etc.), pas de marqueurs vides
  qui s'empilent indéfiniment. Câblé dans `EditorScreen`, `TextWatcher.onTextChanged` (PAS
  `afterTextChanged` seul) : seul `onTextChanged` reçoit `before`/`count`, nécessaires pour
  distinguer une frappe Entrée ISOLÉE (`before == 0 && count == 1`, un seul `"\n"` inséré) d'un
  collage multi-lignes, qui ne doit PAS déclencher de continuation. `afterTextChanged`
  consomme ce signal et, si `continueListOnNewline` retourne un résultat, remplace tout le
  texte de l'`Editable` (`s.replace(0, s.length, newText)` — pas un simple `insert`, la
  continuation peut aussi RETIRER du texte sur sortie de liste) ; ce `replace` redéclenche le
  `TextWatcher` en réentrance, mais le signal ayant déjà été consommé (remis à `null` avant le
  `replace`), l'appel réentrant retombe sur le chemin normal (`viewModel.updateContent`) sans
  boucle ni double entrée dans la pile annuler/rétablir.
- **`listMarkerOf` (privé, `EditorFormatting.kt`) doit essayer DEUX grammaires**, pas une
  seule : `Txt2TagsRegexes.list`/`numlist`/`deflist` (grammaire d'ouverture du parseur, exige
  un contenu non vide après le marqueur — leur lookahead échoue sur une ligne "- " sans rien
  derrière) PUIS `Txt2TagsRegexes.listClose` (marqueur seul, la même regex que le parseur
  utilise pour repérer la fin d'une liste) — sans ce second essai, une ligne "- " vide n'était
  reconnue comme item de liste par AUCUNE regex, cassant silencieusement la sortie de liste
  (bug détecté par le premier passage de tests, pas en lecture de code — un test avec un item
  vide échouait en retournant `null` au lieu du résultat attendu).
- **Bouton "Liste"/"Case à cocher" dans le menu contextuel** : réutilisent tels quels
  `EditorFormatting.toggleLinePrefix` (déjà utilisé pour "Commentaire", round 6quinquies) avec
  les préfixes `"- "` et `"- [ ] "` respectivement — aucune nouvelle fonction de formatage
  nécessaire, juste deux nouvelles entrées de menu.
- **Indentation/désindentation dédiées** (`EditorFormatting.indentListLines`/
  `dedentListLines`, pur, testé) : ajoutent/retirent 2 espaces (`LIST_INDENT_UNIT`) avant le
  marqueur de chaque ligne de liste couverte par la sélection — les lignes qui n'en sont pas
  restent inchangées (pas d'indentation générique de paragraphe). Reconnaissance de ligne de
  liste volontairement plus permissive que la grammaire stricte du parseur (regex
  `^( *)([-+:]) `, sans lookahead de contenu) : suffisant pour cet usage (juste repérer QUELLES
  lignes indenter), pas besoin de distinguer ouverture/fermeture ici.
- **Cases à cocher `- [ ] tâche` / `- [x] tâche`** (`parser/Txt2TagsChecklist.kt`, pur, testé
  — 13 tests) : convention Zettelium comme `#tag`/`[[cible|zkId]]`, **pas** de la syntaxe
  txt2tags d'origine et **pas** un champ ajouté à `ListItem` — la case est reconnue a
  posteriori depuis le texte parsé (`parseCheckbox`, réservé aux listes NON ordonnées ; une
  liste numérotée n'a pas vocation à porter des tâches). Rendue comme un vrai `Checkbox`
  Material3 dans l'aperçu (`PreviewScreen.checkboxOf`, dérivé directement de l'AST — pas
  besoin de position pour l'AFFICHAGE, l'état coché est déjà dans le texte parsé), tap pour
  basculer (`EditorViewModel.toggleChecklistItem`, traité comme une frappe normale via
  `updateContent` — dirty/autosave/pile annuler-rétablir gratuits, même raisonnement que
  `restoreBackup`).
  - **La bascule au tap a par contre BESOIN d'une position dans le texte source**
    (`Txt2TagsChecklist.toggle(source, index)`) — et cette position ne peut PAS être stockée
    dans l'AST (même contrainte que `Txt2TagsToc` avec `Heading`, round 6quater : casserait
    l'égalité structurelle des tests). Résolu par la MÊME technique que la TOC : deux parcours
    SÉPARÉS et INDÉPENDANTS garantis dans le même ordre "par construction" — `toggle` scanne
    le texte source ligne par ligne (haut en bas, peu importe l'imbrication) pendant que
    `assignIndices` parcourt l'AST en profondeur (item courant avant ses enfants, liste
    ordonnée traversée mais jamais indexée) ; un item enfant est TOUJOURS situé après la ligne
    de son parent dans le texte source, donc les deux ordres coïncident par construction.
  - **`assignIndices` retourne un `IdentityHashMap<ListItem, Int>`, pas une `Map` par égalité
    structurelle** : deux items au texte strictement identique (ex. deux "- [ ] " vides) sont
    des occurrences DISTINCTES dans le document — une `Map` normale les aurait confondues
    (dernière écriture gagne), faisant basculer la MAUVAISE case au clic.
  - **Calculé une seule fois sur l'AST complet dans `EditorScreen`
    (`remember(blocks) { Txt2TagsChecklist.assignIndices(blocks) }`), jamais pendant la
    composition de la `LazyColumn` de l'aperçu** : ses items hors-écran ne sont pas composés,
    donc un compteur incrémenté PENDANT le rendu (comme une première approche envisagée)
    donnerait des indices faux dès qu'un bloc au-dessus n'est pas encore composé — même piège,
    même solution que la correspondance TOC ↔ `Heading` du round 6quater.

`./gradlew compileDebugKotlin testDebugUnitTest assembleDebug` passent (190 tests, +23 : 10
pour les nouvelles fonctions `EditorFormattingTest`, 13 pour `Txt2TagsChecklistTest`). **Non
testé fonctionnellement sur device par Claude** (pas d'émulateur dans cet environnement) — à
confirmer par l'utilisateur, en particulier le ressenti de la continuation auto à l'Entrée
(le point le plus sensible au timing réel de l'IME, dans la lignée des rounds 15/19bis/20 déjà
rencontrés sur ce `TextWatcher`) et le tap sur une case à cocher dans l'aperçu.

**Round 33 (2026-07-30) — mise en forme du résultat "Évaluer" différenciée par notation** :
retour utilisateur sur le round 31 (les 3 notations d'évaluation) — la convention unique
"`expression = résultat`" héritée du port SciTE (round 30) ne convient qu'à la forme préfixe
Lisp :
- **RPN (Forth)** : le résultat est désormais ajouté sur une NOUVELLE LIGNE sous la sélection,
  sans "=" (ex. `34 12 -` → `34 12 -\n22`) — demande explicite, cohérente avec la lecture d'une
  pile Forth comme une suite d'opérations empilées plutôt qu'une égalité algébrique.
- **Infixe** : le "=" final fait déjà partie de la sélection (obligatoire pour cette forme,
  round 31) — un second "=" serait redondant. Le résultat est ajouté à sa droite après un
  simple espace (ex. `34-12=` → `34-12= 22`).
- **Préfixe (Lisp)** : comportement historique inchangé, `expression = résultat` sur la même
  ligne (ex. `(+ 1 2)` → `(+ 1 2) = 3`).
- `MathExprEval.formatResult(expression, result)` (nouveau) porte cette mise en forme,
  factorisée derrière la MÊME classification par forme que `evaluate` (`Notation` privé,
  `notationOf`) — un seul point de vérité pour "quelle notation ?", pas deux `when` qui
  auraient pu diverger entre décider QUELLE notation évaluer et décider COMMENT afficher son
  résultat. `EditorScreen` appelle `MathExprEval.formatResult(expression, result)` au lieu de
  construire `"$expression = ${result.resultText}"` en dur.

`./gradlew compileDebugKotlin testDebugUnitTest assembleDebug` passent (193 tests, +3 pour
`formatResult` dans `MathExprEvalTest`). **Non testé fonctionnellement sur device par Claude**
(pas d'émulateur dans cet environnement) — à confirmer par l'utilisateur.

**Round 34 (2026-07-30, retour de test réel) — deux correctifs sur les cases à cocher (round
32)** :
- **`- []` (crochets vides, sans espace) n'était pas reconnu comme case à cocher** —
  `Txt2TagsChecklist.CHECKBOX_MARK` exigeait exactement un caractère entre les crochets
  (`^\[([ xX])\]`), donc "[]" (zéro caractère) ne matchait jamais, contrairement à "[ ]" (un
  espace) qui fonctionnait déjà correctement (vérifié isolément par un test JVM direct sur le
  parseur + `Txt2TagsChecklist` avant ce correctif — la chaîne de traitement complète était
  saine pour la forme avec espace). Corrigé en rendant le groupe optionnel
  (`^\[([ xX]?)\]`) — "[]" et "[ ]" se comportent désormais identiquement (tous deux décochés
  tant qu'aucun `x`/`X` n'est présent), demande utilisateur explicite ("les deux formes
  doivent se comporter à l'identique"). `toggle()` réutilise la même regex, donc corrigé du
  même coup sans changement séparé.
- **Continuation à l'Entrée (round 32) ne préservait pas la convention case à cocher** :
  continuer un item `- [ ] tâche` insérait juste `"- "` sur la ligne suivante (comportement
  générique de liste), perdant la case dès le deuxième item d'une liste de tâches — retour
  utilisateur explicite ("je voudrais que la ligne suivante suive le même schéma").
  `EditorFormatting.continueListOnNewline` insère désormais une case FRAÎCHE et systématiquement
  décochée (`"- [ ] "`, jamais l'état coché de la ligne précédente) quand l'item continué est
  une case à cocher — restreint aux listes non ordonnées (marqueur `-`, via
  `marker.prefix.dropLast(1).lastOrNull() == '-'`), même restriction que le rendu preview
  (`PreviewScreen.checkboxOf`) : une liste numérotée (`+`) n'a pas vocation à porter des
  tâches, sa continuation reste `"+ "` telle quelle. La détection "item VIDE → sortir de la
  liste" (déjà en place round 32) tient compte de ce cas : un item `"- [ ] "` sans libellé
  (case sans texte après) compte comme vide au même titre qu'un `"- "` nu, via
  `Txt2TagsChecklist.parseCheckbox(marker.content)?.second?.isEmpty()` plutôt que
  `marker.content.isEmpty()` directement.

`./gradlew compileDebugKotlin testDebugUnitTest assembleDebug` passent (200 tests, +7 : 2 pour
`Txt2TagsChecklistTest` (forme "[]", `toggle`), 5 pour `EditorFormattingTest`
(`continueListOnNewline` avec case à cocher, checkbox+item vide, forme "[]", liste numérotée
non affectée)). **Non testé fonctionnellement sur device par Claude** (pas d'émulateur dans cet
environnement) — à confirmer par l'utilisateur ; en particulier si "- [ ] test" (avec espace,
déjà vérifié logiquement correct de bout en bout par un test JVM avant ce round) reste
invisible en aperçu après réinstallation d'un build à jour, il faudra creuser plus loin côté
device (capture d'écran utile) plutôt que côté logique pure, qui a été revérifiée saine ici.

**Round 35 (2026-07-30, retour de test réel) — clavier recouvrant l'aperçu, coche décalée** :
la première partie confirme que le correctif round 34 a résolu l'affichage/la bascule des
cases à cocher (comportement fonctionnel validé) ; deux défauts visuels distincts restaient.
- **Le clavier virtuel recouvrait le bas du texte en mode aperçu** : contrairement à
  l'éditeur (`AndroidView` natif, calcul manuel de l'inset IME via `WindowInsets.ime` +
  `bringPointIntoView`, rounds 2/10/19/20), l'aperçu (`PreviewContent`, `LazyColumn` Compose
  pure) n'avait AUCUN traitement de l'inset clavier — `Scaffold` ne redimensionne son contenu
  que pour les barres système, jamais pour l'IME. Le clavier peut rester ouvert en basculant
  de l'édition vers l'aperçu (aucun retrait explicite du focus à ce moment), d'où le texte
  masqué en bas. Corrigé par `Modifier.imePadding()` sur le modifier de `PreviewContent` dans
  `EditorScreen.kt` — pas de calcul manuel nécessaire ici (contrairement à l'éditeur, qui doit
  composer avec un `AndroidView`) : c'est du Compose pur, le modifier dédié suffit, même
  technique que le correctif `SettingsScreen` du round 10bis.
- **La coche apparaissait décalée vers le bas par rapport au texte de l'item** : `Checkbox`
  Material3 réserve par défaut une cible tactile ~48dp centrée sur son glyphe visible ~20dp —
  dans un `Row(verticalAlignment = Alignment.Top)`, ce padding interne pousse le glyphe
  nettement sous le sommet du texte (contrairement au marqueur `•`/numéro, un simple `Text`
  sans cible tactile élargie). Corrigé en contraignant la taille du `Checkbox`
  (`Modifier.size(24.dp)`, avant le padding de fin) — les contraintes de mise en page
  imposées par le parent empêchent alors le glyphe d'être centré dans une cible tactile plus
  grande que ce qui lui est réellement alloué, rapprochant son sommet de celui du texte.
  Cible tactile réduite en conséquence (24dp au lieu de ~48dp) : compromis jugé acceptable
  pour un élément dans une liste déjà scrollable, pas un bouton d'action isolé.

Aucun nouveau test JVM (retouches Compose/modifiers pures, aucune nouvelle logique). `./gradlew
compileDebugKotlin testDebugUnitTest assembleDebug` passent (200 tests, inchangé). **Non
testé fonctionnellement sur device par Claude** (pas d'émulateur dans cet environnement) — à
confirmer par l'utilisateur.

**Round 36 (2026-07-30) — blocs de code ```` ``` ```` avec identifiant de langage (style
Markdown/GitHub) + éditeur qui n'interprète plus leur contenu** : demande explicite. Le
parseur reconnaissait DÉJÀ une clôture ```` ``` ````/```` ``` ```` NUE (sans rien après les
trois apostrophes inverses, ex. bloc txt2tags classique) comme bloc `CodeBlock` verbatim
(`Txt2TagsRegexes.blockVerbOpen`, déjà présent avant ce round) — le vrai manque, identifié en
relisant la regex plutôt que supposé : une ligne d'ouverture avec un identifiant de langage
COLLÉ aux apostrophes (ex. ```` ```kotlin ````, convention Markdown/GitHub très répandue) ne
matchait NI la forme nue NI la forme "une ligne" txt2tags (```` ``` code ````, qui exige un
ESPACE après les trois apostrophes) — elle tombait donc en paragraphe normal, entièrement
réinterprétée.
- **`Txt2TagsRegexes.blockVerbOpen`** : `^```\s*$` → `^```(\S*)\s*$` (identifiant de langage
  optionnel, un seul token collé, cohérent avec la convention Markdown). **`blockVerbClose`
  n'est plus un simple alias de `blockVerbOpen`** (c'était le cas avant ce round, comme
  `blockRawOpen`/`blockRawClose` et `blockTaggedOpen`/`blockTaggedClose` le restent) : la
  fermeture doit rester STRICTE (nue) — accepter aussi un langage en fermeture n'aurait aucun
  sens et aurait pu laisser passer une ligne de clôture avec du texte parasite. `"""`/`'''`
  n'ont pas cette convention de langage dans l'écosystème Markdown, donc non touchées.
- **Coloration syntaxique de l'éditeur (`SyntaxHighlighting.kt`) rendue consciente des blocs
  de code** — jusqu'ici une passe strictement "regex par ligne" (limite déjà documentée,
  PLAN.md section 2) qui appliquait quand même la coloration gras/italique/souligné/barré et
  même titre/commentaire À L'INTÉRIEUR d'un bloc de code existant (y compris la forme nue
  ```` ``` ```` déjà supportée par le parseur) — incohérent avec l'aperçu, qui traite déjà tout
  `CodeBlock` comme du texte opaque (`PreviewScreen.CodeBlockView`, simple `Text` monospace
  sur les lignes brutes, aucun passage par `Txt2TagsInline`). Corrigé par un état minimal
  ouvert/fermé porté d'une itération de ligne à l'autre (`codeBlockCloseFor`, réutilise les
  MÊMES trois paires de délimiteurs que `Txt2TagsParser` — pas de logique dupliquée) : aucune
  ligne à l'intérieur d'un bloc de code (ouverture et fermeture comprises) ne reçoit de span,
  qu'il s'agisse de titre/commentaire/gras/italique/souligné/barré — "pas d'interprétation
  markdown ou txt2tags à l'intérieur", demande utilisateur explicite. Une forme "une ligne"
  (```` ``` code ````/`""" code`/`''' code`) est traitée de la même façon (pas de span sur
  cette ligne) sans affecter l'état d'ouverture/fermeture des lignes suivantes — cohérent avec
  le parseur, où elle produit un `CodeBlock` autonome d'une seule ligne, pas un bloc ouvert.
- **`Txt2TagsParserTest.kt`** : 2 tests ajoutés — bloc avec langage (`kotlin`) réellement non
  interprété (`//`/`**` littéraux dans les lignes collectées), et une ligne de clôture
  "parasite" (```` ```texte ````, pas nue) traitée comme du CONTENU du bloc plutôt qu'une vraie
  fermeture, conforme à la restriction "fermeture stricte" ci-dessus.
- **`SyntaxHighlightingTest.kt`** (nouveau, la coloration syntaxique n'avait aucun test
  jusqu'ici — fonction pure, testable en JVM malgré son nom "Android-ish", pas de dépendance
  `Context`) : 8 tests — forme nue et forme avec langage sans span, titre/commentaire dans un
  bloc sans span, markup hors bloc toujours stylé normalement, markup qui reprend après
  fermeture, bloc jamais refermé opaque jusqu'à l'EOF (cohérent avec `consumeBlock` du
  parseur), forme "une ligne" sans span, et `"""`/`'''` qui suppriment aussi l'interprétation.

`./gradlew compileDebugKotlin testDebugUnitTest assembleDebug` passent (210 tests, +10).
**Non testé fonctionnellement sur device par Claude** (pas d'émulateur dans cet
environnement) — à confirmer par l'utilisateur, en particulier le ressenti en tapant un bloc
```` ```langage ```` dans l'éditeur (le contenu ne doit plus scintiller de couleur markup
pendant la frappe) et le rendu de l'aperçu pour ce même bloc.

**Round 37 (2026-08-03) — bruit binaire dans les résultats de calcul (`3.5 - 3.2` →
`0.2999999999999998`)** : retour utilisateur direct, même correctif appliqué en parallèle
côté `zettelium-web` (voir son `CLAUDE.md`, round 35). `SExprEval.formatNumber` (partagée par
les trois notations — préfixe Lisp round 30, RPN/infixe round 31 — via `MathExprEval`)
formatait tout résultat non entier avec `n.toString()` brut, exposant la représentation
IEEE 754 réelle du `Double` plutôt que la valeur "attendue" — `3.5 - 3.2` n'est
mathématiquement pas représentable exactement en binaire, stocké comme
`0.29999999999999982236431605997495353221893310546875`. Corrigé en arrondissant à 12
chiffres significatifs avant formatage : `BigDecimal(n).round(MathContext(12))
.stripTrailingZeros().toPlainString()` — `BigDecimal(n)` capture la valeur binaire exacte
(bruit compris), `round(MathContext(12))` l'arrondit à 12 chiffres significatifs (assez pour
la précision réelle d'un `Double`, ~15-17 chiffres, tout en absorbant le bruit résiduel d'une
poignée d'opérations), `stripTrailingZeros()` retire les zéros de queue introduits par
l'arrondi, `toPlainString()` (pas `toString()`) évite la notation scientifique de
`BigDecimal` pour les petites valeurs. Cas `NaN`/infini court-circuités avant `BigDecimal`
(qui ne peut pas les représenter) et retombent sur `n.toString()` comme avant — cas résiduel
(division par zéro), pas concerné par le bruit de précision. Le cas entier (déjà géré
séparément) n'est pas affecté. 3 tests ajoutés, un par notation (`SExprEvalTest`/
`RpnEvalTest`/`InfixEvalTest`), miroir exact du correctif et des tests côté `zettelium-web`.

`./gradlew compileDebugKotlin testDebugUnitTest assembleDebug` passent (213 tests, +3).
**Non testé fonctionnellement sur device par Claude** (pas d'émulateur dans cet
environnement) — à confirmer par l'utilisateur avec l'exemple original (`3.5 3.2 -` en RPN,
qui est la notation où le bug a été signalé).

**Round 38 (2026-08-03) — deux améliorations sur les notes chiffrées (round 27)** : demande
explicite.
- **Coche "Masquer le mot de passe"** (`NotePasswordDialog`/`EncryptNoteDialog`,
  `EditorDialogs.kt`) : cochée par défaut (comportement historique inchangé, mot de passe
  masqué), décochée révèle le texte en clair — `visualTransformation` bascule entre
  `PasswordVisualTransformation()` et `VisualTransformation.None` selon l'état de la coche.
  `EncryptNoteDialog` a une seule coche partagée pour ses deux champs (mot de passe +
  confirmation), pas une par champ — la confirmation existe justement pour compenser
  l'absence de visibilité, les deux champs étant révélés ensemble ça reste cohérent.
- **Annuler la demande de mot de passe ne quitte plus la note**
  (`EditorViewModel.viewEncryptedWithoutPassword`, nouveau) : jusqu'ici,
  `NotePasswordDialog.onDismiss` valait `onBack` (retour au navigateur, rien n'avait encore
  été chargé). Demande explicite : afficher la note quand même (titre en clair + bloc
  chiffré intact tel quel dans le texte), permettre d'éditer le texte AUTOUR du bloc
  chiffré sans le déchiffrer. `pendingRawContent`/`pendingMtime` (déjà mémorisés par
  `applyLoadedContent` avant de passer en `PasswordRequired`) alimentent directement un
  `EditorState.Loaded(isEncrypted = true)` sans passer par `NoteCrypto.decrypt` —
  `cryptoPassword` reste `null`, donc `toDiskContent` (déjà écrit ainsi depuis le round 27)
  retombe sur son embranchement existant "pas de mot de passe connu -> réécrire le contenu
  tel quel" : le bloc chiffré traverse un enregistrement intact tant que l'utilisateur ne le
  modifie pas lui-même à la main dans l'éditeur (aucune protection en écriture sur cette
  zone — non demandé, l'utilisateur a explicitement anticipé "on peut entrer du texte en
  dehors de la zone chiffrée" comme un compromis acceptable). L'icône cadenas de la barre
  d'appli reste affichée dans cet état (`isEncrypted = true`), cohérent avec "la note est
  toujours chiffrée sur le disque, juste pas déverrouillée dans cette session".

`./gradlew compileDebugKotlin testDebugUnitTest assembleDebug` passent (213 tests, inchangé
— retouches UI/état ViewModel, aucune nouvelle logique pure testable en JVM). **Non testé
fonctionnellement sur device par Claude** (pas d'émulateur dans cet environnement) — à
confirmer par l'utilisateur, en particulier le rendu de la coche dans les deux dialogues et
le comportement d'édition autour du bloc chiffré après avoir annulé la demande de mot de
passe.

**Round 39 (2026-08-03) — première version d'un système de greffons JS** : demande
explicite ("un peu comme le fait KOReader"), étude complète (Lua vs WASM vs JS, voir
`~/src/zettelium/zettelium-plugins/CLAUDE.md`) puis implémentation d'une v1 minimale le même
jour, en parallèle avec `zettelium-web` (même contrat de greffon des deux côtés).
- **Contrat du greffon** : un fichier `.js` dans le nouveau sous-dossier `plugins/` du dépôt
  (exclu de la navigation/l'indexation comme `backups/` — `SafRepositoryAccess
  .PLUGINS_DIR_NAME`, exclusion ajoutée à `listChildren`/`walk`) assigne un objet global
  `Plugin` avec une fonction `action(text)` qui reçoit le texte complet de la note et
  renvoie le texte transformé. Nouvelle méthode `SafRepositoryAccess.listPluginFiles()`
  (même technique que `listBackupsFor` : repérer le sous-dossier par une requête SAF, puis
  lister son contenu par une seconde, pas de N+1).
- **`plugin/PluginHost.kt`** (nouveau package) : exécute le script dans un moteur QuickJS
  isolé, une instance jetable par appel (`QuickJs.create().use { ... }`), `engine.get
  ("Plugin", PluginAction::class.java)` pour appeler `Plugin.action` depuis Kotlin — même
  mécanisme que l'exemple `Utf8`/`fromHex` de la bibliothèque. `null` en cas d'exception JS
  ou de `Plugin`/`Plugin.action` absent, jamais d'exception propagée.
- **Bibliothèque QuickJS — trois essayées avant de trouver la bonne** (voir le détail dans
  le CLAUDE.md des greffons) : `io.github.dokar3:quickjs-kt` (la plus moderne, mais exige
  `compileSdk 36` — ce projet est encore sur 35, AGP 8.7.2 ne supporte de toute façon pas
  36) rejetée après un échec de build réel (`checkDebugAarMetadata`) ; `zhanghai/
  quickjs-java` jamais trouvé publié sous ce nom sur Maven Central ; `app.cash.quickjs
  :quickjs-android:0.9.2` retenue — dernière version publiée avant que le dépôt d'origine
  ne pivote vers Zipline (système différent, orienté Kotlin/JS compilé, pas des scripts
  écrits à la main). Bibliothèque figée/non maintenue mais résout et compile sans problème
  contre `compileSdk 35`, API simple suffisante au besoin. **À reconsidérer** : si
  `compileSdk`/AGP sont bump un jour pour d'autres raisons, repasser à `quickjs-kt`.
- **UI** : nouvelle entrée "Greffons" dans le menu "Plus d'actions" (⋮), juste après
  "Restaurer une sauvegarde" — `EditorViewModel.loadPlugins`/`runPlugin` (même structure que
  `loadBackups`/`restoreBackup`), `PluginRunSheet.kt` (nouveau, `LazyColumn` dans un
  `ModalBottomSheet`, copié de `BackupRestoreSheet.kt`). Le résultat charge comme une frappe
  normale (`updateContent` : marque `dirty`, passe par la pile annuler/rétablir), jamais une
  écriture directe du fichier.
- **Hors périmètre v1** (noté dans le CLAUDE.md des greffons, pas oublié) : cycle de vie
  automatique (`onNoteOpen`/`onNoteSave`), entrée dans le menu contextuel du long appui,
  stockage propre au greffon, extension du parseur txt2tags.

`./gradlew compileDebugKotlin testDebugUnitTest assembleDebug` passent (213 tests, inchangé
— `PluginHost.kt` dépend de la bibliothèque QuickJS native, non testable en JVM pur, même
limite déjà documentée pour `SafRepositoryAccess`/`AppSettings`). **Non testé
fonctionnellement sur device par Claude** (pas d'émulateur dans cet environnement,
uniquement vérifié par compilation réelle) — à confirmer par l'utilisateur : écrire un
greffon `plugins/majuscules.js` dans un dépôt réel, vérifier qu'il apparaît dans le menu et
transforme bien le texte de la note ouverte.

**Round 40 (2026-08-04) — greffons : insertion au curseur** : retour utilisateur sur l'exemple
`todays-date.js` (round 39, plugins partagés avec `zettelium-web`, documentés dans
`~/src/zettelium/zettelium-plugins/CLAUDE.md`) — "je veux que cela s'insère au curseur" plutôt
qu'à la fin de la note. Le contrat v1 (`action(text)`) ne donnait au greffon aucun moyen de
savoir où était le curseur ; étendu de façon rétrocompatible plutôt que remplacé.
- **`PluginAction.action` prend un second paramètre `cursor: Int`** (`plugin/PluginHost.kt`,
  `PluginHost.runAction(source, text, cursor)`) — un greffon JS qui ignore ce paramètre
  (écrit pour la v1 initiale, ex. "Majuscules") continue de fonctionner à l'identique, un
  paramètre positionnel surnuméraire n'a aucun effet en JS.
- **`ui/PluginCursor.kt`** (nouveau, pur, testé — `PluginCursorTest.kt`, 4 tests) :
  `PLUGIN_CURSOR_MARKER = "{{cursor}}"` et `stripPluginCursorMarker(result, fallbackCursor)`
  — un greffon peut inclure ce marqueur UNE FOIS dans le texte qu'il renvoie pour indiquer où
  replacer le curseur ; l'hôte le retire et calcule la position correspondante, ou retombe sur
  `fallbackCursor` (la position d'avant l'exécution, clampée à la nouvelle longueur) si absent
  — comportement historique préservé pour un greffon qui ne s'en soucie pas.
- **`EditorViewModel.runPlugin` ne mute plus `state.content` elle-même** (n'appelle plus
  `updateContent`) : elle renvoie désormais le texte BRUT produit par le greffon (avec le
  marqueur éventuel) via son callback. C'est `EditorScreen` (le seul endroit qui connaît la
  vue `FlingEditText` réelle) qui retire le marqueur et applique le résultat via
  `applyFormatting` — même mécanisme que le menu contextuel du long appui (mutation directe de
  l'`Editable`, propagée par le `TextWatcher` existant vers `updateContent`) — plutôt que de
  laisser la réconciliation générique `AndroidView.update` (qui ne fait que clamper l'ancienne
  position de curseur à la nouvelle longueur, sans connaître de position cible précise)
  décider où retombe le curseur.
- **`examples/todays-date.js` mis à jour** (fichier partagé avec `zettelium-web`, aucune
  API spécifique à une plateforme) : découpe `text` à `cursor`, insère le titre daté entre les
  deux moitiés, place `"{{cursor}}"` juste après.
- **Miroir côté `zettelium-web`** : `Plugins.runAction(source, text, cursor)` (`plugins.js`,
  passe `cursor` au Worker, `Plugin.action(text, cursor)` côté script) et
  `Plugins.stripCursorMarker`/`CURSOR_MARKER` (même convention `"{{cursor}}"`) ;
  `editor.js` applique le résultat via `applyFormattingResult` (remplacement de plage
  `[0, ancienne longueur)` par `execCommand('insertText')`, intégré à l'undo natif du
  navigateur comme les autres actions de mise en forme) au lieu de `replaceAllContent`
  (qui laissait toujours le curseur en fin de note, sans position ciblée).

`./gradlew compileDebugKotlin testDebugUnitTest assembleDebug` passent (217 tests, +4 pour
`PluginCursorTest`). `make all` (bundle web) et `node test/run.js` (209 tests, inchangé —
`plugins.js` reste hors périmètre `node:test`, dépend de `Worker`/`Blob`) passent aussi ; un
chargement headless Chrome du bundle reconstruit ne montre aucune erreur JS. **Non testé
fonctionnellement sur device/navigateur réel par Claude** — à confirmer par l'utilisateur
avec `todays-date.js` réinstallé dans un dépôt réel : le curseur doit se retrouver juste
après le titre inséré, pas à la fin de la note.

**Round 41 (2026-08-11) - recherche multi-mots : phrase query FTS5 au lieu
d'un ET implicite entre tokens** : retour utilisateur (via le portage Tcl,
qui vérifiait sa propre recherche) - "je veux que la recherche multi-mots
fonctionne comme la version web et Tcl" (les deux font déjà une recherche
de sous-chaîne littérale). `buildMatchQuery` (`SearchScreen.kt`, lignes
64-72) transformait chaque mot en préfixe FTS5 (`"$it*"`) puis les joignait
par un espace - en FTS5, plusieurs tokens séparés par un espace dans MATCH
sont un ET implicite SANS exigence d'adjacence : "à voir" matchait une note
contenant "voir" au tout début et "à" tout seul bien plus loin, aussi
longtemps que les deux apparaissaient quelque part.
- Corrigé en phrase query FTS5 (`"$phrase"*`, tokens joints par un espace
  À L'INTÉRIEUR des guillemets, `*` final HORS des guillemets) - exige
  l'adjacence des tokens dans l'ordre, garde le préfixe sur le dernier mot
  pour la recherche au fil de la frappe. Seule `buildMatchQuery` a changé -
  les 6 requêtes `NoteDao.kt` qui consomment `matchQuery` (nom/contenu/tag
  × dépôt actif/tous les dépôts) reçoivent toutes le même paramètre déjà
  formaté, rien à toucher côté DAO.
- **Vérifié directement en SQLite FTS5** (`sqlite3` CLI, pas seulement relu)
  avec les DEUX syntaxes possibles (`"a voir"*` et `"a voir*"`, confirmées
  équivalentes) sur les mêmes données de test que le round 8 Tcl (une note
  avec "à voir" adjacent matche, une note avec "voir"...et "à" séparés
  plus loin ne matche pas) - résultat identique caractère pour caractère
  aux deux autres plateformes. `./gradlew --offline testDebugUnitTest`
  passe (compile proprement, aucune régression sur les 217 tests
  existants) - aucun test dédié à `buildMatchQuery` n'existait avant ce
  round (fonction `private`, jamais couverte), pas ajouté ici non plus
  (scope : corriger le comportement, pas ajouter l'infrastructure de test
  qui manquait déjà avant).

**Round 42 (2026-08-29) - revue de sécurité du chiffrement de notes (round 27) + correctif
sauvegarde manuelle** : question directe de l'utilisateur ("qu'est-ce qui me prouve que
c'est sécurisé ?"), pas un retour de bug.
- **Interopérabilité réelle avec QOwnNotes confirmée par l'utilisateur** (test bidirectionnel
  sur un vrai QOwnNotes : note chiffrée dans QOwnNotes relue dans zettelium, et l'inverse) -
  lève la réserve laissée ouverte au round 27 ("non testé... avec une vraie note chiffrée par
  QOwnNotes lui-même"). Les tests JVM (`NoteCryptoTest.kt`) ne couvrent toujours qu'un
  round-trip interne (chiffrer puis déchiffrer avec le même code) - la preuve d'interop
  réelle reste un test manuel de l'utilisateur, pas automatisée.
- **Bug de sécurité trouvé et corrigé en relisant le code (pas par un retour de test)** :
  `EditorViewModel.createBackup()` passait `current.content` (le texte TOUJOURS déchiffré en
  mémoire, voir round 27) directement à `BackupManager.backup()`, sans repasser par
  `toDiskContent()` - une sauvegarde manuelle ("Créer une sauvegarde") d'une note chiffrée
  écrivait donc son corps EN CLAIR dans `<dépôt>/backups/`, contournant entièrement le
  chiffrement. Corrigé en faisant passer `createBackup` par `toDiskContent()`, comme
  `performSave`. Corrélat nécessaire : une sauvegarde d'une note chiffrée est désormais
  elle-même chiffrée, donc `restoreBackup()` doit déchiffrer avec le mot de passe de session
  avant de charger le contenu dans l'éditeur (sinon le bloc `qon-crypto` brut serait chargé
  tel quel comme "texte" de la note) - `NoteCrypto.findEncryptedBlock`/`decrypt`/
  `buildDecryptedText` réutilisés tels quels (même logique que `applyLoadedContent`/`unlock`).
  Si le mot de passe de session est inconnu (cas `viewEncryptedWithoutPassword`), retombe sur
  le contenu brut tel quel - même limite déjà acceptée pour ce cas au round 38.
- **Durabilité de l'écriture sur disque (question distincte de l'utilisateur) : filet de
  sécurité "fichier temporaire + remplacement au dernier moment"** — `SafRepositoryAccess
  .writeDocument` ouvre le document en mode `"wt"` (write+truncate) DIRECTEMENT sur l'URI
  cible, sans passer par un fichier temporaire ni renommage : **pas d'écriture atomique**. Le
  contenu à écrire est déjà entièrement calculé en mémoire avant l'appel (pas de risque de
  contenu mal généré), mais si le processus est interrompu pendant la fenêtre
  ouverture-troncature/écriture/fermeture (app tuée, batterie coupée, stockage plein,
  permission SAF révoquée en cours d'écriture, fournisseur SAF tiers qui plante - ex. un
  client de sync cloud), le fichier peut rester tronqué/vide, sans aucun recours automatique.
  Question de l'utilisateur : est-ce que le pattern "écrire dans un fichier temporaire, puis
  remplacer au dernier moment" (pratique standard des éditeurs de texte, ex. `rename(2)` sur
  un système de fichiers POSIX) s'applique ici. **Nuance SAF importante, pas cachée à
  l'utilisateur** : ce pattern repose normalement sur `rename()`, une opération atomique qui
  remplace un fichier EN PLACE (même chemin/inode) sans jamais copier d'octets. SAF n'expose
  aucune opération équivalente qui fusionne deux DOCUMENTS (deux IDs distincts) en un seul -
  `DocumentsContract.renameDocument` ne fait que renommer un document existant, il ne peut pas
  faire disparaître un document B en donnant son contenu à un document A tout en conservant
  l'ID de A. Or l'ID/URI du document DOIT rester stable (backlinks/favoris/curseur en
  dépendent, clés par URI - voir round 11/28/17.5). Solution retenue, la meilleure approximation
  atteignable via le contrat SAF sans changer l'URI : `SafRepositoryAccess.writeDocumentSafely`
  écrit d'abord [content] intégralement dans un fichier de secours NEUF
  (`backups/.staging-<nomFichier>`, jamais tronqué puisqu'il n'existe pas encore - donc zéro
  risque pour l'original pendant CETTE étape), puis seulement ensuite écrase le document
  existant via `writeDocument` (toujours en mode `"wt"`, donc cette DERNIÈRE étape reste
  elle-même non-atomique - inévitable sans support `rename()` natif du provider) ; le fichier
  de secours n'est supprimé qu'après le succès confirmé de cette écriture principale - s'il
  échoue ou est interrompu, le fichier de secours reste sur le disque comme copie récupérable
  (nettoyage manuel via un gestionnaire de fichiers, pas de "restaurer" automatique dédié pour
  l'instant). `content` passé est déjà les octets réellement écrits par l'appelant (chiffré si
  la note l'est, voir `toDiskContent`) - **jamais de texte en clair supplémentaire créé**,
  demande explicite de l'utilisateur. Câblé sur les 3 points qui écrasent une note EXISTANTE :
  `EditorViewModel.performSave`, le flush pré-renommage de `EditorViewModel.renameNote`, et
  `LinkRepair.repairNote` (repositoryTreeUri récupéré une fois par appel de
  `repairAllLinks`/`repairBacklinksFor`, pas par note). Les écritures de `BrowserScreen
  .moveNote`/`duplicateNote` et `BackupManager.backup` créent toujours un document NEUF (jamais
  d'écrasement d'un fichier existant) - pas concernées, pas de filet de sécurité nécessaire.
  **Pas encore compilé/testé à cette date** (demande explicite de l'utilisateur de ne pas
  compiler tout de suite, d'autres sujets à traiter dans la même session) - à vérifier au
  prochain passage `./gradlew compileDebugKotlin testDebugUnitTest`.

**Round 43 (2026-08-29) - menu par dépôt sur l'écran d'accueil, suppression désormais
confirmée** : demande explicite, glissée dans la même session que le round 42 pendant que le
correctif d'écriture durable était en cours. `RepositoryPickerScreen` affichait deux icônes
permanentes par ligne (palette de couleur, suppression) - retour utilisateur : la couleur ne se
change quasiment jamais (pas besoin de l'avoir "sous les yeux" en permanence), et la
suppression n'avait **aucune confirmation** alors qu'un tap malencontreux retire immédiatement
le dépôt de la liste (round 4bis n'avait ajouté qu'un menu "Options du dépôt" équivalent côté
`BrowserScreen`, jamais répliqué ici). Les deux icônes remplacées par un seul bouton `⋮`
(`Icons.Filled.MoreVert`, même convention que `BrowserScreen`/`EditorScreen` "Plus d'actions" -
l'utilisateur a dit "hamburger" mais la conviction du reste de l'appli pour ce genre de menu
contextuel par ligne est déjà le kebab `⋮`, pas l'icône ☰ habituellement réservée à un tiroir
de navigation ; substitution non signalée séparément à l'utilisateur, à corriger si le glyphe
exact importe) ouvrant un `DropdownMenu` (`DropdownMenuItem` "Couleur du dépôt" / "Retirer le
dépôt"). Le retrait ouvre désormais une `AlertDialog` de confirmation (`repo_picker_remove_*`,
même structure que `browser_delete_note_*` du round 26) précisant explicitement que **seul le
lien vers le dossier est retiré, jamais son contenu réel** (le dépôt reste un simple
enregistrement Room + permission SAF - voir "La source de vérité, ce sont les fichiers texte"
dans les décisions structurantes) - distinction jugée nécessaire vu la confusion possible avec
une suppression de fichiers.
**Pas encore compilé/testé à cette date** (même raison que le round 42, session encore en
cours) - à vérifier au prochain passage `./gradlew compileDebugKotlin testDebugUnitTest`.

**Round 44 (2026-08-29) - réordonnancement des dépôts par glisser-déposer, case à cocher
perdue au changement de mode aperçu/édition, mode aperçu non persistant** : trois demandes/
retours indépendants dans le même message.
- **Réordonnancement des dépôts sur la page d'accueil** (`RepositoryPickerScreen`, demande
  explicite : "clic maintien sur nom du dépôt, puis glisser au-dessus ou en dessous des
  autres") : `Repository.order` existait déjà dans le schéma (présent depuis le commit
  initial, `observeAll` trie déjà `ORDER BY order ASC, id ASC`) mais n'était encore écrit
  nulle part - champ dormant, aucune migration Room nécessaire. Glisser-déposer implémenté à
  la main (pas de nouvelle dépendance) : `detectDragGesturesAfterLongPress` posé sur le
  `Text` du nom (pas toute la ligne - suit la formulation précise de la demande, laisse le
  reste de la ligne intact pour le clic normal "ouvrir le dépôt" et le bouton `⋮`), état de
  glissé local (`localOrder`/`draggedId`/`dragOffsetPx`/`itemHeightPx`, ce dernier mesuré via
  `onSizeChanged`, pas une hauteur codée en dur) recalé sur `repositories` (source Room) à
  chaque changement externe. Item glissé positionné à la main (`Modifier.offset` +
  `zIndex(1f)`), les voisins qu'il dépasse `animateItem()` (API Compose Foundation 1.7,
  remplace `animateItemPlacement()` déprécié - confirmé par la version résolue dans le cache
  Gradle local) pour glisser proprement à sa place. Persisté au relâché
  (`RepositoryPickerViewModel.reorderRepositories`, réassigne `order` à l'index de chaque
  dépôt dans une transaction Room, comme `Indexer` le fait déjà ailleurs) - mêmes noms de
  variables/mécanisme que `zettelium-web` (`moveRepository`, boutons haut/bas plutôt que
  glisser côté web) mais **décision divergente assumée** : contrairement au web (où
  "primaire" = premier dépôt de la liste affichée, `order` 0), le "dépôt primaire" Android
  reste déterminé par `RepositoryDao.getFirst()` (id minimal, indépendant de `order` -
  voir CLAUDE.md/round 11) : réordonner visuellement ne change donc jamais quel dépôt reçoit
  le miroir durable des réglages. `order` reste une pure préférence d'affichage comme
  `colorTag` (non exporté par `DurableConfigSync`, même précédent).
- **Bug corrigé : cocher une case dans l'aperçu, enregistrer, puis quitter redemandait
  "Enregistrer les modifications ?" ET annulait la case déjà cochée** - cause : `editorRef[0]`
  (référence au `FlingEditText` natif, lue par `requestLeave`/`handleBack` pour resynchroniser
  le contenu avant de trancher sur `dirty`, voir round 15) n'était JAMAIS remise à `null` en
  basculant vers l'aperçu, alors qu'un commentaire existant affirmait déjà (à tort) "en mode
  aperçu, `editorRef[0]` est nul" - l'`AndroidView` quitte bien la composition (early
  `return@Scaffold` avant son appel), mais rien ne nettoyait la référence locale : elle
  continuait de pointer vers le `FlingEditText` maintenant hors composition, figé sur le texte
  d'AVANT le passage en aperçu. `toggleChecklistItem` (déclenché par un tap sur une case dans
  l'aperçu) mute `state.content` directement, sans jamais toucher ce widget zombie - donc
  `requestLeave` relisait ensuite ce texte périmé (sans la case cochée) et l'écrasait dans le
  ViewModel via `updateContent`, ce qui à la fois remettait `dirty` à `true` (texte différent
  de l'état courant déjà enregistré) ET annulait la case. Corrigé avec `onRelease =
  { editorRef[0] = null }` sur l'`AndroidView` (paramètre dédié de Compose pour "cette vue ne
  sera plus utilisée après avoir quitté la composition", jamais câblé jusqu'ici) - rend enfin
  vraie l'hypothèse du commentaire préexistant plutôt que de le contredire silencieusement.
- **Mode aperçu rendu persistant, plutôt que réinitialisé à chaque note/écran** (retour
  explicite : "le mode prévisualisation devrait rester fixe même lorsqu'on change de page ou
  de note, il faut la décocher explicitement") : `previewMode` était un simple
  `remember { mutableStateOf(false) }` local à `EditorScreen` - une nouvelle instance de
  composable/ViewModel à chaque note ouverte (nouvelle URI dans la route) le réinitialisait
  systématiquement à `false`. Déplacé dans `AppSettings.previewModeEnabled` (réglage global
  `SharedPreferences`, même forme que `spellCheckEnabled`/`keepScreenOnEnabled` : pas un état
  par note ni par dépôt), mirroré dans `DurableConfigSync` par cohérence avec tous les autres
  réglages scalaires (même si son enjeu de durabilité est mineur comparé à la police/aux
  marges). L'icône de bascule aperçu/édition dans la barre d'appli lit et écrit ce réglage au
  lieu d'un état Compose local - un seul site de mutation, `appSettings` remonté plus haut
  dans le composable (avant sa première utilisation) plutôt que dupliqué.

`./gradlew --offline compileDebugKotlin testDebugUnitTest assembleDebug` passent (217 tests
JVM, inchangé - aucune nouvelle logique pure testable en JVM, les trois changements touchent
Compose/`AndroidView`/Room, dépendants du framework Android). Couvre au passage la vérification
de compilation restée en suspens des rounds 42/43 (chiffrement : sauvegarde manuelle passant
par `toDiskContent`, écriture durable via fichier de secours ; menu `⋮`/confirmation de
suppression sur la page d'accueil) - tout compile proprement ensemble. **Non testé
fonctionnellement sur device par Claude** (pas d'émulateur dans cet environnement) - à
confirmer par l'utilisateur, en particulier : le geste de glissé (cible tactile actuellement
limitée au nom du dépôt, pas toute la ligne - à élargir si trop précis en usage réel), le
défilement de la `LazyColumn` pendant un glissé proche du bord visible, et le comportement de
la case à cocher/du mode aperçu persistant sur plusieurs allers-retours entre notes.

**Round 45 (2026-08-29) - hashtags cliquables en aperçu, recherche par sous-chaîne, tri
favoris dans la recherche** : trois demandes indépendantes dans le même message.
- **`#tag` détecté et cliquable en mode aperçu** : jusqu'ici les tags n'existaient que pour
  l'indexation (`TagExtractor`, phase 4), pas comme élément de l'AST du parseur - un `#tag`
  dans le texte n'était qu'un fragment de `Text` ordinaire en aperçu, jamais stylisé ni
  cliquable. Nouveau type `HashTag` (`parser/Txt2TagsAst.kt`), reconnu dans
  `Txt2TagsInline.findEarliest` via `Txt2TagsRegexes.hashTag` - regex désormais PARTAGÉE avec
  `TagExtractor.extract` (qui utilisait sa propre copie privée jusque-là) : la même
  définition sert à la fois à décider ce qui est indexé ET ce qui est cliquable, pour ne
  jamais afficher un tag cliquable qui listerait des résultats différents de ce qu'on voit
  visuellement souligné. Rendu (`PreviewScreen.appendInlines`) : même traitement visuel qu'un
  lien Zettelkasten (couleur de lien du thème + soulignement), annotation de chaîne dédiée
  (`HASH_TAG_TAG`) distincte de `ZK_LINK_TAG` pour que `InlineText.onClick` sache lequel des
  deux a été tapé. `onOpenTag` (nouveau paramètre, threadé à travers `PreviewContent`/
  `BlockView`/`ListNodeView`/`DefinitionListView`/`TableView`, même pattern que `onOpenZkLink`
  déjà en place - pas de refactor vers un objet de callbacks groupés, deux paramètres ne
  justifient pas cette abstraction supplémentaire) navigue vers `SearchScreen` en mode #Tag
  pré-rempli avec ce tag (nouveaux paramètres `initialMode`/`initialQuery` sur
  `SearchViewModel`/`SearchScreen`, mêmes noms de paramètre de requête optionnels sur la route
  `Routes.SEARCH` que `searchQuery` sur `Routes.EDITOR`) - scope par défaut "ce dépôt" (même
  comportement que les autres points d'entrée de recherche depuis un dépôt), simple
  empilement de navigation (pas de `popUpTo` comme `onOpenNote` : "retour" depuis la
  recherche doit ramener à la note qui portait le tag). Passe par `requestLeave` (comme un
  lien Zettelkasten) - demande confirmation si des modifications ne sont pas encore
  enregistrées avant de quitter la note. **Bug latent trouvé en ajoutant `HashTag` au type
  scellé `Inline`** : deux `when` exhaustifs préexistants (`Txt2TagsSummary.plainText`,
  utilisé pour le TITRE indexé d'une note ; `PreviewScreen.appendInlines`) n'avaient PAS de
  branche `else` - sans branche `HashTag` explicite, le texte d'un tag aurait été
  silencieusement supprimé du titre indexé ou de l'aperçu (un `when` non exhaustif sur
  statement reste un avertissement, pas une erreur, en Kotlin - aurait donc compilé "avec
  succès" tout en perdant du texte). Corrigé en ajoutant `is HashTag -> append("#" +
  inline.name)` aux deux ; détecté en relisant chaque `when(inline)` du projet après l'ajout
  du type, pas par un échec de compilation.
- **Recherche par sous-chaîne, pas seulement par préfixe** : `buildMatchQuery` (round 41)
  construit une requête FTS4 en phrase-préfixe - "clav" ne matchait que "clavier" (préfixe),
  jamais "déclaver" (le motif est au milieu du mot). FTS4 ne supporte QUE le préfixe (pas de
  tokenizer trigram comme FTS5), et `MATCH` ne peut pas être combiné à `OR` dans la même
  requête sur une table virtuelle FTS (vérifié directement en sqlite3 : "unable to use
  function MATCH in the requested context"). Ajout de 6 nouvelles requêtes `NoteDao.searchBy
  {Name,Content,Tag}Substring[AllRepositories]` sur `LOWER(colonne) LIKE '%motif%' ESCAPE '\'`
  (le `\` échappe les `_` du motif, joker LIKE natif qui aurait pu matcher n'importe quel
  caractère sur un tag/nom de fichier en `snake_case`) - requêtes SÉPARÉES des 6 requêtes
  MATCH existantes, fusionnées/dédoublonnées côté Kotlin (`SearchViewModel.runSearch`, FTS
  d'abord car généralement plus pertinent, puis sous-chaîne en complément). **Limite assumée,
  documentée dans le code plutôt que contournée** : `LOWER()` de SQLite ne plie que la casse
  ASCII (vérifié : `LOWER('ÉCRIRE')` renvoie `'Écrire'`, pas `'écrire'`) - contrairement au
  tokenizer `unicode61` de la recherche FTS existante, qui retire déjà les diacritiques (donc
  "ecrire" matchait déjà "écrire" via FTS, ça continue de fonctionner) ; alternative écartée
  (colonnes normalisées - minuscules + diacritiques retirés - précalculées à l'indexation)
  jugée disproportionnée par rapport à la demande ("juste une partie de mot"), qui ne
  mentionnait pas les accents. La couche substring ajoutée est donc une amélioration additive
  (plus de résultats qu'avant), pas une régression du comportement accent-insensible déjà en
  place côté FTS.
- **Tri "favoris d'abord" dans la recherche** : question posée à l'utilisateur sur la
  présentation (bouton bascule dans la barre d'appli vs toujours actif vs réglage dans
  Réglages) - bouton bascule choisi. Nouvelle icône étoile (`Icons.Filled.Star`/`StarBorder`,
  même convention que le favori de `BrowserScreen`) dans la barre d'appli de `SearchScreen`,
  visible dans TOUS les modes/portées (contrairement à l'icône "parcourir les tags", visible
  seulement en mode #Tag) - `SearchViewModel.sortFavoritesFirst`/`toggleFavoritesSort`,
  `results.sortedByDescending { favoritesStore.isFavorite(it.documentUri) }` (tri STABLE de
  Kotlin : les favoris remontent en tête, le reste garde son ordre habituel par nom) appliqué
  après la fusion préfixe+sous-chaîne ci-dessus. Fonctionne dans les deux portées (ce dépôt /
  tous les dépôts) - les favoris ne sont déjà pas scopés par dépôt (`NoteFavoritesStore`,
  round 28).

`./gradlew --offline compileDebugKotlin testDebugUnitTest` passent (221 tests JVM, +4 : 3
pour `Txt2TagsInlineTest` (hashtag mêlé à du texte, précédé d'un caractère de mot non
reconnu, symbole `#` seul non reconnu), 1 pour `Txt2TagsSummaryTest` (`plainText` garde le
marqueur `#`)). Build release signé (keystore local) construit, mais **l'installation sur
l'appareil de l'utilisateur a échoué** (`adb` ne détectait plus l'appareil, câble débranché
entre-temps) - jamais réellement livré sur device avant le round 46 ci-dessous, qui corrige
un bug découvert par l'utilisateur en testant ce même round. **Non testé fonctionnellement
sur device par Claude.**

**Round 46 (2026-08-29, retour immédiat) - la recherche par préfixe FTS était cassée depuis
le round 41** : retour utilisateur très concret ("inform" ne trouve pas "informatique") sur
la fonctionnalité de recherche par sous-chaîne du round 45 - creusé en profondeur plutôt que
supposé être un problème de build non livré (voir round 45 ci-dessus), et un vrai bug de
fond a été trouvé, bien plus grave que prévu.
- **Cause identifiée par test direct en sqlite3, sur le VRAI schéma de l'application**
  (`CREATE VIRTUAL TABLE notes_fts USING FTS4(...)`, sans tokenizer explicite) : la
  construction de requête du round 41 (`buildMatchQuery`, `"token1 token2"*` - une "phrase
  query" avec `*` final pour garder le préfixe sur le dernier mot) avait été présentée comme
  "vérifiée directement en SQLite FTS5". Rejouée ici contre une vraie table FTS4 : `body
  MATCH '"inform"*'` ne trouve RIEN dans un texte contenant "informatique", alors que `body
  MATCH 'inform*'` (préfixe simple, non guillemeté) le trouve bien. **`"phrase"*` ne fait pas
  de préfixe sur le dernier terme en FTS4 - c'est une syntaxe FTS5 uniquement**, absente de
  la documentation FTS3/4 ; le round 41 avait dû être vérifié par erreur contre une table
  FTS5 plutôt que la vraie table FTS4 de l'appli. Conséquence concrète, en production depuis
  le round 41 (2026-08-11) : toute recherche où le DERNIER mot tapé n'est pas encore complet
  - le cas normal en tapant au fil de la frappe - ne remontait plus AUCUN résultat. Une
  recherche à un seul mot COMPLET fonctionnait par coïncidence (le "préfixe" du dernier
  terme coïncide alors avec le mot entier), ce qui a masqué le bug pendant deux semaines.
- **Fausse piste écartée avant la vraie cause** : la couche `LIKE` ajoutée au round 45
  (recherche par sous-chaîne) aurait dû, à elle seule, trouver "informatique" pour "inform" -
  vérifié isolément en sqlite3, elle fonctionne bien. Le premier soupçon (l'utilisateur
  testait encore l'ancien APK, l'installation ayant échoué juste avant, voir round 45) était
  donc plausible mais insuffisant : le bug MATCH existait indépendamment, et regagnerait de
  toute façon le dessus dès que l'installation aurait réussi, puisque le round 45 gardait le
  chemin FTS comme requête "principale" fusionnée avec `LIKE` en complément.
- **Corrigé en remplaçant `MATCH` par `LIKE` PARTOUT, pas en le gardant en complément** :
  supprimé `buildMatchQuery` et les 6 requêtes `NoteDao.*` basées sur `MATCH`, gardé
  uniquement les 6 requêtes `LIKE` du round 45 (renommées sans le suffixe `Substring`,
  devenues les requêtes de recherche à part entière) - plus de fusion/dédoublonnage cité
  dans `SearchViewModel.runSearch`, une seule requête par mode/portée, code strictement plus
  simple qu'avant le round 45. Un `LIKE '%mot1 mot2%'` (jetons joints par un espace) exige
  déjà l'adjacence dans l'ordre - couvre donc le problème initial du round 41 ("à voir" ne
  doit pas matcher "voir" et "à" séparés) tout aussi bien qu'une phrase query FTS, sans les
  limites de FTS4.
- **La justification "accents" du round 45 pour garder `MATCH` en position privilégiée était
  elle-même fausse, vérifiée aussi en sqlite3** : `notes_fts` n'a jamais eu de tokenizer
  Unicode (`USING FTS4(...)` sans `tokenize=unicode61` dans `AppDatabase.kt`) - la recherche
  `MATCH` qu'on supprime ici n'a donc JAMAIS été insensible aux accents (`MATCH 'ecrire'` ne
  trouvait déjà pas un texte contenant "écrire", vérifié). Passer à `LIKE` seul ne régresse
  donc rien sur ce point non plus : les commentaires de code du round 45 affirmant le
  contraire (tokenizer `unicode61` "déjà en place") étaient une supposition jamais vérifiée
  contre le vrai schéma - corrigés au passage dans `NoteDao.kt`/`SearchScreen.kt`.
- **Méthode à retenir** : quand un comportement SQL "vérifié en sqlite3" s'avère faux en
  production, rejouer la vérification contre le VRAI schéma de la table (`CREATE VIRTUAL
  TABLE` exact, y compris l'absence de tokenizer explicite) plutôt que contre une table
  reconstituée à la main avec des hypothèses implicites (FTS5 au lieu de FTS4, tokenizer
  Unicode supposé présent) - deux affirmations "vérifiées" du round 41/45 se sont révélées
  fausses ici pour cette raison précise.

`./gradlew --offline compileDebugKotlin testDebugUnitTest` passent (221 tests JVM, inchangé
- correctif de requêtes SQL/logique de recherche, aucun nouveau test JVM ajouté, comme pour
`buildMatchQuery` déjà avant ce round : ce fichier dépend de Compose/Android, hors de portée
`testImplementation = junit:junit` seul ; la vérification s'est faite directement en sqlite3
contre le schéma réel, pas par un test JVM). Build release signé reconstruit et installé sur
l'appareil de l'utilisateur (`adb`, reconnecté après l'échec du round 45). **Non testé
fonctionnellement sur device par Claude** - à confirmer par l'utilisateur avec l'exemple
"inform"/"informatique" en particulier.

**Round 47 (2026-08-29, retour de test réel) - glissé des dépôts parfois capricieux** :
retour utilisateur sur le réordonnancement par glisser-déposer du round 44 - "le glissé
fonctionne mais parfois c'est un peu capricieux". Pas d'action immédiate (demande explicite :
"on verra ça plus tard") - simplement noté ici pour ne pas le perdre. Pistes déjà identifiées
dans le code au round 44 comme sources plausibles, à explorer en priorité si le sujet est
rouvert : la cible tactile du glissé est limitée au `Text` du nom du dépôt (pas toute la
ligne), et `itemHeightPx` (seuil de permutation avec le voisin) n'est mesuré qu'après le
premier affichage de chaque ligne via `onSizeChanged` - un glissé démarré avant que cette
mesure soit disponible pour l'item concerné retomberait sans permuter (retour anticipé dans
`onDrag`), ce qui pourrait ressembler à un glissé "qui ne répond pas" par moments. Non
vérifié - à investiguer avec l'utilisateur (quel geste précis produit le comportement
capricieux) avant de tenter un correctif à l'aveugle.

**Round 48 (2026-09-01) - pilote d'un inventaire d'UI comparable Android/desktop/web (dump
`SemanticsNode`) : premier test INSTRUMENTÉ de ce projet, vérifié sur un vrai téléphone
connecté**. Demande explicite de l'utilisateur, suite au même pilote côté zettelium-desktop
(Compose Desktop) et zettelium-web (CDP/accessibilité) - même écran pilote partout :
`EditorScreen`. Premier round de ce projet où une étape a pu être vérifiée fonctionnellement
sur un appareil réel par Claude (toujours documenté comme impossible jusqu'ici, faute
d'émulateur dans l'environnement habituel) - téléphone de l'utilisateur (`M2012K11AG`,
LineageOS, API 36/Android 16) connecté en USB et visible via `adb`.

- **Gap de testabilité comblé, nécessaire pour le pilote** : `AppDatabase
  .useInMemoryDatabaseForTests(context)` (nouveau, `@VisibleForTesting`) bascule le
  singleton Room vers une base EN MÉMOIRE jetable. Non négociable : un test instrumenté
  tourne dans le MÊME process que l'appli réellement installée - sans ce garde-fou,
  `AppDatabase.getInstance` aurait figé le singleton sur le vrai `zettelium.db` de
  l'utilisateur (dépôts/notes indexées réels, installé depuis le 2026-07-10).
- **Piège de signature de build, découvert avant de casser quoi que ce soit** : le
  téléphone avait la version RELEASE installée (signée avec `zettelium.jks`, le keystore
  de dev committé et documenté "pas une clé de production" dans `compile_apk_release.sh`,
  round 18) - un premier essai de `connectedDebugAndroidTest` a échoué avec
  `INSTALL_FAILED_UPDATE_INCOMPATIBLE` (signature du debug par défaut d'Android ≠ signature
  déjà installée). Corrigé en signant le build type `debug` avec CE MÊME keystore
  (`app/build.gradle.kts`, `signingConfigs { create("dev") { ... } }`, appliqué UNIQUEMENT à
  `debug` - jamais `release`, qui reste signé exclusivement par le script externe, pour ne
  pas risquer de le casser en signant deux fois) - évite toute désinstallation FORCÉE par
  incompatibilité, sans avoir besoin de connaître un vrai secret de production (aucun
  n'existe pour ce projet).
- **Version `androidx.test`/espresso de la BOM Compose 2024.09.03 trop ancienne pour Android
  16** : `espresso-core` transitif plante avec `NoSuchMethodException:
  InputManager.getInstance` (réflexion interne cassée par un changement d'API très récent,
  problème d'écosystème pas une erreur de config) - corrigé en forçant les dernières
  versions publiées (`androidx.test.ext:junit:1.3.0`, `androidx.test:runner:1.7.0`,
  `androidx.test.espresso:espresso-core:3.7.0`).
- **Effet de bord non anticipé, découvert en le vivant** : `connectedDebugAndroidTest`
  DÉSINSTALLE l'appli-sous-test une fois le test terminé (constaté systématiquement sur
  plusieurs lancements, signature identique ou pas) - jamais documenté comme tel dans les
  suppositions initiales ("je pensais que la version de debug resterait installée"). Sans
  gravité réelle (aucune note n'est stockée dans l'appli elle-même, seulement la liste des
  dépôts/autorisations SAF) mais nécessite de réinstaller ensuite (`./install_apk.sh`) et de
  re-sélectionner le(s) dossier(s) - fait deux fois pendant ce round, avec l'accord explicite
  de l'utilisateur à chaque fois avant de lancer le test.
- **Fausse piste explorée puis écartée, avec preuve directe (pas une supposition)** :
  `waitForIdle()` (Android, backé par Espresso - PAS le même mécanisme que le
  `SkikoComposeUiTest` desktop, sans timeout intégré) semblait initialement sûr par
  construction (Espresso a son propre timeout borné), mais un premier essai avec
  `mainClock.autoAdvance = false` + `waitUntil` bloquait la note en "Chargement"
  indéfiniment (`ProgressBarRangeInfo` toujours présent après 5s). Diagnostiqué par un log
  temporaire direct sur `EditorViewModel.state` (retiré après coup, jamais laissé en
  production) : l'état passait bien à `Loaded` avec le BON contenu à un moment donné, mais
  ni `waitForIdle()` ni un sondage sur le texte affiché ne le détectaient de façon fiable -
  le mécanisme d'"idle" de Compose/Espresso ne suit pas une coroutine `Dispatchers.IO`
  lancée par un ViewModel indépendamment de la composition elle-même. Remplacé par un
  sondage direct et borné (vraie boucle `Thread.sleep` sur le thread de test, interrogeant
  l'arbre de sémantique RÉEL toutes les 200ms), qui contourne complètement ce mécanisme de
  synchronisation plutôt que de essayer de le comprendre plus avant.
- **Limite structurelle découverte et acceptée, pas contournée** : le contenu texte de la
  note n'apparaît JAMAIS dans le dump `SemanticsNode`, même une fois l'état confirmé
  `Loaded` avec le bon contenu (vérifié par le même log temporaire) - parce que l'éditeur
  Android (contrairement à desktop) utilise une VRAIE vue Android (`FlingEditText`, un
  `EditText` enveloppé via `AndroidView`), pas un composant Compose natif comme
  `BasicTextField` - son contenu n'est pas exposé par l'API `SemanticsNode` de Compose sans
  un pont d'accessibilité supplémentaire, hors périmètre de ce pilote. Le test attend
  l'absence de `ProgressBarRangeInfo` (signal atteignable, confirme la sortie de l'état
  "Chargement") plutôt que l'apparition du texte - capture donc fidèlement la barre d'appli/
  TOC/backlinks une fois calculés, mais pas le contenu du champ d'édition lui-même. À
  documenter comme limite connue si ce pilote sert un jour à un vrai diff inter-plateformes.
- **Résultat final, vérifié en l'exécutant réellement sur l'appareil** (`BUILD SUCCESSFUL`,
  pas juste compilé) : 11 nœuds de sémantique exposés - bouton Retour, titre de la note,
  boutons Table des matières/Backlinks/Aperçu/Enregistrer (désactivé, rien à enregistrer)/
  Plus d'actions. Reproductible sur plusieurs lancements consécutifs.

`./gradlew :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin` -> `BUILD
SUCCESSFUL` ; `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.zettelium.app.ui.EditorScreenSemanticsTest`
-> `BUILD SUCCESSFUL` sur le vrai téléphone de l'utilisateur, plusieurs fois de suite après
les corrections ci-dessus. Appli réinstallée (`./install_apk.sh`) après chaque lancement du
test - l'utilisateur devra rouvrir l'appli et re-sélectionner son/ses dépôt(s), ses notes
elles-mêmes n'ayant jamais été touchées.

**Round 49 (2026-09-06) - extension du pilote d'inventaire d'UI à `BrowserScreen`/
`SettingsScreen` + unification du mécanisme "favoris" sur les 3 plateformes** : suite
explicite du round 48, demande de l'utilisateur après comparaison de la barre d'outils de
`EditorScreen` (quasi identique partout, rien à corriger) - étendre l'inventaire à d'autres
écrans, puis agir sur les vrais écarts trouvés.

- **`SettingsScreenSemanticsTest.kt`** (nouveau, même famille qu'`EditorScreenSemanticsTest`)
  : sans risque particulier, `AppSettings.getInstance` lit les VRAIES `SharedPreferences` de
  l'appli installée mais aucun setter n'est jamais appelé - `AppDatabase
  .useInMemoryDatabaseForTests` gardé par précaution (`AppSettings` y fait référence en
  interne).
- **`BrowserScreenSemanticsTest.kt`** (nouveau) - contrairement à `EditorScreen` (simple
  lecture `file://`), `BrowserScreen` liste un dépôt via `DocumentFile.fromTreeUri`, une
  vraie autorisation SAF qu'un test ne peut pas obtenir par lui-même. Décision explicite de
  l'utilisateur : pointer vers un des VRAIS dépôts déjà autorisés sur l'appareil plutôt que
  d'inventer un mécanisme fragile - treeUri lu en LECTURE SEULE dans le `zettelium.db` réel
  (via `run-as`, nécessite un build `debug` - voir piège ci-dessous), jamais modifié.
- **Piège découvert en le vivant : le premier lancement combiné des deux nouveaux tests
  (`-Pandroid.testInstrumentationRunnerArguments.class=Classe1,Classe2`) a échoué avec
  `IllegalStateException: No compose hierarchies found in the app` sur LES DEUX tests**,
  alors que chacun tourne sans problème lancé SEUL. Cause non creusée plus avant (pas
  nécessaire : lancer les tests un par un suffit et reste la pratique déjà établie côté
  desktop/web pour ce pilote) - à savoir si jamais un futur script veut lancer plusieurs
  classes de ce type de test en une seule invocation.
- **Effet de bord découvert en le vivant, plus large que documenté au round 48** :
  `connectedDebugAndroidTest` désinstalle l'appli après CHAQUE invocation, y compris une
  invocation qui a échoué - le premier essai combiné (raté) a donc déjà désinstallé l'appli
  et révoqué l'autorisation SAF persistée du dépôt réel utilisé pour `BrowserScreenSemanticsTest`,
  AVANT même le premier lancement individuel réussi de ce test. Le dump obtenu montre donc un
  dépôt "gitnotes" vide ("Aucune note dans ce dépôt.") alors qu'il contient bien des fichiers
  `.txt` à la racine (confirmé par `adb shell ls`, sans l'appli) - l'autorisation SAF avait
  simplement disparu entre l'extraction du treeUri et le lancement du test. Accepté tel quel
  (la structure de la barre d'outils, l'objectif réel de ce pilote, reste valide et
  observable même dépôt vide) plutôt que de relancer un nouveau cycle désinstallation/
  réautorisation pour un contenu de ligne qu'on connaît déjà par le code source.
- **Comparaison croisée avec les dumps équivalents desktop/web (voir leurs CLAUDE.md,
  rounds 9/41) - écarts réels trouvés, décision utilisateur sur lesquels corriger** :
  - Bouton "Rafraîchir" absent de `BrowserScreen` (confirmé absent du dump ET du code source
    - aucun bouton, aucun pull-to-refresh) alors que desktop/web en ont un explicite - **non
    corrigé**, l'utilisateur a choisi de ne pas y toucher pour l'instant.
  - "Ajouter aux favoris" : trois mécanismes différents sur les 3 plateformes (desktop :
    bouton étoile toujours visible ; Android : clic long sans AUCUNE affordance visible,
    round 28 ; web : dans le menu "⋮" par ligne + étoile passive) - **unifié sur le mécanisme
    desktop** (voir ci-dessous) sur demande explicite de l'utilisateur.
- **Correctif "favoris" (`BrowserScreen.kt`)** : la ligne de fichier expose maintenant un
  `IconButton` étoile TOUJOURS VISIBLE et cliquable directement (`viewModel.toggleFavorite`),
  remplaçant l'ancien indicateur passif (`trailingContent` conditionnel, non cliquable).
  L'entrée "favori" du dialogue de clic long est retirée (devenue redondante) - renommer/
  supprimer y restent inchangés. `R.string.browser_favorite_desc` (devenu orphelin) supprimé
  des deux fichiers `strings.xml`.

`./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:assembleDebug` -> `BUILD
SUCCESSFUL`. `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.zettelium.app.ui.SettingsScreenSemanticsTest`
et `...BrowserScreenSemanticsTest` (lancés séparément) -> `BUILD SUCCESSFUL` sur le vrai
téléphone de l'utilisateur. Appli réinstallée en debug (signé avec le même keystore que la
release, round 48) le temps de ces tests puis réinstallée en `release` via `./install_apk.sh`
en fin de round - l'utilisateur devra rouvrir l'appli et re-sélectionner son/ses dépôt(s).

**Round 50 (2026-09-06, même journée) - bouton Rafraîchir + "couleur du dépôt"/"retirer le
dépôt" dans "Options du dépôt"** : suite directe du round 49, demande explicite de
l'utilisateur après la comparaison desktop/web/Android de `BrowserScreen` :
- **Bouton Rafraîchir** : `BrowserViewModel.refresh()` (nouveau, public) rappelle
  `loadFolder(cheminActuel)` (jusqu'ici `private`, appelée seulement à l'ouverture/en
  changeant de dossier) - relit SEULEMENT le dossier courant, ne relance PAS la
  réindexation recherche/tags/backlinks (déjà faite à l'ouverture du dépôt), comme desktop.
  Bouton `Icons.Filled.Refresh` ajouté en dernière position de la barre d'outils (après
  "Options du dépôt"), même ordre que desktop.
- **"Couleur du dépôt"/"Retirer le dépôt" dans "Options du dépôt"** : jusqu'ici accessibles
  seulement depuis le menu "⋮" par ligne de `RepositoryPickerScreen` (l'écran liste des
  dépôts) - maintenant aussi depuis l'intérieur du dépôt qu'on est en train de parcourir,
  sans avoir à en sortir. Deux méthodes ajoutées à `BrowserViewModel` (`setColorTag`,
  `removeRepository` - même nettoyage FTS/notes orphelins que
  `RepositoryPickerViewModel.removeRepository`, `onRemoved` calque appelé avec `onBack` du
  composable puisque le dépôt affiché n'existe plus après suppression).
  `RepositoryColorPickerDialog`/`parseColorTag` (`RepositoryPickerScreen.kt`) rendus non-
  `private` pour être réutilisés depuis `BrowserScreen.kt` (même package, fichier différent)
  plutôt que dupliqués. Réutilise les strings `repo_picker_color_desc`/`repo_picker_remove_*`
  existantes, pas de nouvelle string dupliquée pour ce libellé.

`./gradlew :app:compileDebugKotlin :app:testDebugUnitTest` -> `BUILD SUCCESSFUL`, aucune
régression sur les tests JVM préexistants.

**Round 51 (2026-09-10) - clic long sur ligne vide, greffons partagés entre dépôts +
dossier plugins/ visible** : trois retours utilisateur testés en direct sur device.
- **Clic long sur ligne vide sélectionnait toute la ligne** (`FlingEditText.kt`) : repli
  natif AOSP (`Editor.selectCurrentWord`, faute de mot sous le doigt) qui surlignait toute
  la largeur sans rien de vraiment sélectionnable. Annuler la sélection elle-même fermait
  aussi le menu contextuel (testé, rejeté) - le vrai correctif masque juste le surlignage
  (`setHighlightColor(TRANSPARENT)`) quand le contenu sélectionné est entièrement blanc,
  sélection/ActionMode natifs inchangés en dessous.
- **Greffons partagés entre dépôts** (`AppSettings.globalPluginsRepositoryId`, nouvelle
  section "Greffons" dans Réglages) : un dépôt "source" désigné voit son `plugins/` fusionné
  dans le menu "Greffons" de TOUS les dépôts (`EditorViewModel.loadPlugins`) - dépôt courant
  prioritaire en cas de nom de fichier identique. Fusion à deux (courant + un seul désigné),
  pas N-vers-N entre tous les dépôts.
- **`plugins/` n'est plus exclu de la navigation/l'indexation** (`SafRepositoryAccess`,
  `PLUGINS_DIR_NAME`) - demande explicite "chaque dossier neutre", contrairement à
  `backups/` (zips horodatés, pas du contenu à éditer, reste exclu). Les `.js` s'y affichent
  comme notes normales si leur extension est reconnue (`Réglages > Fichiers`, ajouter `js`
  ou désactiver le filtre).
- **Menu "Greffons" affiche `Plugin.name` plutôt que le nom de fichier** : `PluginHost
  .readName` évalue le script pour lire `Plugin.name` (repli sur le nom de fichier si
  absent/invalide) ; `PluginEntry` (nouveau, `plugin/PluginHost.kt`) remplace `NoteFile`
  dans `EditorViewModel.loadPlugins`/`PluginRunSheet`.

`./gradlew compileDebugKotlin testDebugUnitTest assembleDebug` -> `BUILD SUCCESSFUL`. Les
trois correctifs vérifiés en direct par l'utilisateur sur son téléphone (pas seulement la
compilation) : sélection de ligne vide, dépôt de greffons partagés, dossier `plugins/`
navigable, nom de greffon affiché.

**Round 52 (2026-09-11) - recherche insensible aux accents (nom/contenu/tag), réglage
casse/accents, "x" pour effacer le champ de recherche** : demande explicite, appliquée le
même jour aux 3 plateformes (voir `zettelium-web/CLAUDE.md` round 44, `zettelium-desktop
/CLAUDE.md` round 12).
- **`SQLite LOWER() ne replie que la casse ASCII, jamais les accents`** (vérifié en
  sqlite3 : `LOWER('ÉCRIRE')` -> `'Écrire'`) et `notes_fts` n'a pas de tokenizer Unicode -
  impossible de faire le repli accent en SQL sans étendre le schéma. Plutôt que migrer
  `notes_fts` (colonnes repliées + réindexation complète de tous les dépôts, risque non
  négligeable sur une vraie base utilisateur), la recherche insensible (nouveau défaut)
  charge les candidats bruts déjà en base (`NoteDao.getAllNotes`/`getAllWithBodyFor
  Repository`/`getAllWithTagsForRepository` + variantes "tous les dépôts", nouveaux -
  `NoteWithBody`/`NoteWithTags`, `@Embedded Note` + colonne FTS) et filtre en Kotlin via
  `SearchScreen.foldForSearch` (`java.text.Normalizer` NFD + retrait des marques
  combinantes `\p{Mn}+` + minuscules) - même technique que `Browser.foldForSearch` (web) et
  `Indexer.foldForSearch` (desktop), portée à l'identique. Le mode "sensible" (réglage
  désactivé) garde intégralement l'ancien chemin SQL `LIKE`, inchangé.
- **`AppSettings.searchAccentSensitive`** (défaut `false` = insensible), nouvelle section
  "Recherche" dans Réglages (entre Fichiers et Zettelkasten, même ordre que web/desktop),
  exportée dans `zettelium.ini` (pas de souci d'UUID contrairement à `globalPlugins
  RepositoryId`).
- **"x" pour vider le champ** (`SearchScreen`, `trailingIcon` conditionnel sur
  `OutlinedTextField`, visible seulement si non vide) - absent jusqu'ici, contrairement au
  web qui l'avait déjà (round 22).
- **Coût CPU jugé négligeable** (question explicite de l'utilisateur) : la normalisation
  Unicode est une passe linéaire sur du texte déjà lu depuis la base (aucune E/S disque
  supplémentaire, `body`/`tags` vivent déjà dans `notes_fts`) - le scan Kotlin en mode
  insensible est du même ordre de grandeur que l'ancien `LIKE` SQL à l'échelle réelle de
  l'appli (~360 fichiers).
- 4 tests JVM (`SearchFoldTest.kt`, nouveau) : repli accent+casse par défaut, texte
  inchangé en mode sensible, correspondance "Départ.txt"/"depart", non-correspondance en
  mode sensible.

`./gradlew compileDebugKotlin testDebugUnitTest assembleDebug` -> `BUILD SUCCESSFUL`,
**225/225 tests JVM passent** (+4). **Confirmé par l'utilisateur sur son téléphone** :
recherche par nom/contenu/tag avec et sans accents, réglage "sensible à la casse et aux
accents", bouton "x" du champ de recherche - tout fonctionne comme attendu.

**Round 53 (2026-09-11) - résultats de recherche : extrait de contenu réel au lieu du
titre, mode "Nom" ne matche plus le titre** : deux bugs réels signalés par l'utilisateur
après usage du round 52, même jour, portés aux 3 plateformes (voir `zettelium-web
/CLAUDE.md` round 45, `zettelium-desktop/CLAUDE.md` round 13).
- **Mode "Nom" matchait aussi `note.title`** (première ligne/titre détecté) - régression
  introduite round 52 : le chemin Kotlin (recherche insensible) copiait par erreur le
  comportement du `matchesQuery` web ("name OR title"), alors que le chemin SQL `LIKE`
  d'origine (mode sensible) n'a JAMAIS matché que `fileName`. Retiré - un résultat "Nom"
  correspond maintenant strictement au nom de fichier, sur les deux chemins.
- **Les résultats de recherche affichaient TOUJOURS `note.title`** (première ligne/titre
  détecté), y compris en mode Contenu - donnant l'impression trompeuse de "la ligne où
  ça a été trouvé" alors que c'était juste le titre générique, sans rapport avec la
  position réelle de la correspondance (bug réel, pas juste un gap ergonomique).
- **`SearchScreen.contentExcerpt`** (nouveau, pur, testé) : extrait de **10 mots avant/10
  mots après** la correspondance (pas une ligne entière, potentiellement très longue, ni
  un nombre de caractères fixe) - fenêtre large en caractères d'abord (400, pour ne jamais
  scanner tout le document), affinée ensuite en mots exactement ; ignore les sauts de
  ligne (`\s+` collapsé), toujours replié casse+accents pour LOCALISER la correspondance
  même en mode "sensible" (un repli plus permissif ne peut que trouver AU MOINS la même
  correspondance).
- **`NoteDao.searchByContent`/`searchByContentAllRepositories` renvoient maintenant
  `NoteWithBody`** (`notes.*, notes_fts.body AS body` - `body` était déjà dans la table,
  simple ajout à la projection SQL, aucune migration) au lieu de `Note` seul - nécessaire
  pour calculer l'extrait aussi bien en mode sensible (SQL `LIKE`) qu'insensible (Kotlin).
  `SearchViewModel.contentExcerpts: Map<Long, String>` (nouveau) calculé UNIQUEMENT en mode
  Contenu, affiché à la place du titre dans `supportingContent` ; repli sur `note.title` si
  `contentExcerpt` renvoie `null` (édge case de tokenisation, très rare).
- 4 tests JVM (`SearchFoldTest.kt`) : `contentExcerpt` sans correspondance -> `null`,
  centrage + repli casse/accents, troncature à 10 mots de chaque côté avec `…`, sauts de
  ligne aplatis en une seule ligne.

`./gradlew compileDebugKotlin testDebugUnitTest assembleDebug` -> `BUILD SUCCESSFUL`,
**229/229 tests JVM passent** (+4). **Non testé sur device réel par Claude** - à confirmer
par l'utilisateur : recherche par contenu affichant bien le contexte autour du terme
(pas le titre), recherche par nom ne remontant plus de note dont seul le titre matche.

**Round 54 (2026-09-14) - clavier virtuel saccadé sur les gros fichiers, portage des
correctifs anti-blocage de writhdeck-android** : demande explicite de l'utilisateur
("gérer les gros fichiers et que ... l'affichage du clavier virtuel ne soit pas trop lent
et saccadé"), après audit du travail (non committé) fait côté `writhdeck-android` sur ce
même problème.
- **Cause réelle trouvée dans `EditorScreen.kt`** : `extraBottomPx` (padding bas ajouté à
  l'`EditText` pour compenser le clavier) était calculé depuis une lecture DIRECTE de
  `WindowInsets.ime.getBottom(density)` en composition. Cet inset anime à chaque frame
  pendant l'apparition/la fermeture du clavier (~20-30 frames par transition) - chaque
  frame recomposait donc tout l'écran et relançait le bloc `update` de l'`AndroidView`, qui
  réappliquait SANS AUCUNE garde `setTextColor`/`setBackgroundColor`/`setHighlightColor`/
  `setPadding`/`setLineSpacing`/`typeface =`/`textSize =` - tous des appels natifs coûteux
  qui invalident la mise en page de l'`EditText` (donc de `DynamicLayout`, plus cher sur un
  gros fichier). Le round 20 avait déjà noté que ce bloc `update` se relance aussi à CHAQUE
  frappe (`state` réassigné par `updateContent`) sans avoir vérifié le reste des setters
  pour le même défaut - c'est exactement ce défaut, jamais suivi jusqu'ici.
- **`settledImeBottomPx`** (nouveau, `snapshotFlow { WindowInsets.ime.getBottom(density) }`
  `.debounce(120)`) remplace la lecture directe - une seule recomposition/`setPadding` par
  transition clavier au lieu d'une par frame. Porté tel quel de writhdeck-android
  (`EditorScreen.kt`, travail non committé côté ce dépôt au moment du portage).
- **`EditorNativeStyle`** (nouveau, mirroring `EditorStyle`/`lastStyle` de writhdeck-android) :
  regroupe couleurs/marges/interligne/police/taille dans un `data class` comparé à la
  dernière valeur appliquée (`lastNativeStyle`, `remember`) - les setters natifs coûteux ne
  sont réappliqués qu'aux vrais changements, plus à chaque frappe ni à chaque frame
  d'animation du clavier. `setPadding` reste réappliqué séparément (comme avant, via
  `lastImeBottomPx`) car il doit rester réactif à `extraBottomPx` indépendamment du reste.
- **`hasPhysicalKeyboard()`** (porté de writhdeck-android) : désactive
  `showSoftInputOnFocus` tant qu'un clavier physique est réellement présent - évite qu'un
  clavier Bluetooth/USB connecté ne réserve quand même de la place pour le clavier virtuel
  au focus (`adjustResize`), ce qui décale/rétrécit le viewport de `DynamicLayout`.
- **`FlingEditText.kt`** (gros fichiers) : porté de writhdeck-android (lui-même inspiré de
  Markor) - Autofill/Content Capture désactivés (`importantForAutofill`,
  `setImportantForContentCapture`, API 29+), `sendAccessibilityEventUnchecked`/
  `getAutofillType` court-circuités au-delà de 10 000 caractères, et
  `onCreateInputConnection` enveloppe l'`InputConnection` pour plafonner
  `getTextBeforeCursor`/`getTextAfterCursor` à 4000 caractères (défensif : un IME qui
  réclamerait une fenêtre de contexte énorme ne doit jamais scanner tout un gros document).
  writhdeck-android note ne pas avoir isolé la cause exacte d'un blocage de plusieurs
  secondes à l'apparition du clavier sur un très gros document (`atrace` : énormément
  d'appels `calculateBounds` dans le pipeline de rendu natif, cause encore non identifiée
  côté writhdeck-android) - ces correctifs restent défensifs, sans coût sur un fichier
  normal, et n'ont pas la prétention de garantir que ce blocage-là n'existe pas aussi ici.

`./gradlew compileDebugKotlin testDebugUnitTest` -> `BUILD SUCCESSFUL`, aucune régression
sur les tests JVM préexistants (aucun nouveau test - changement de performance pur, pas de
logique nouvelle à couvrir). **Non testé sur device réel par Claude** (aucun téléphone
connecté pendant ce round) - à confirmer par l'utilisateur : frappe fluide sur un gros
fichier, apparition/fermeture du clavier virtuel non saccadée.

**Round 54bis (2026-09-14, même journée) - position du curseur jamais réellement conservée**
: retour utilisateur après test sur device (téléphone connecté, apk release réinstallé) -
"la position n'est toujours pas mémorisée", confirmé reproductible à 100% (pas
intermittent), quel que soit l'ordre défilement/édition/sauvegarde/sortie.
- **Diagnostic par logs** (pas de device disponible aux sessions précédentes pour ce genre
  de bug - voir [[feedback-debugging-without-logs]], mise à jour : un `adb root` a fonctionné
  sur ce téléphone, donc `Log.d` + `adb logcat` redeviennent utilisables quand un appareil
  est branché, y compris pour un build release non-debuggable puisque `run-as` échoue mais
  pas `logcat`). 4 `Log.d` temporaires posés (`factory`, `onDispose`, `onRelease`,
  `NoteCursorStore.getCursor/saveCursor`), build release recompilé (`isMinifyEnabled=false`
  en release donc pas de risque que R8 supprime les `Log.d`), réinstallé, logs capturés en
  direct pendant que l'utilisateur reproduisait sur son téléphone.
- **Cause confirmée par les logs** : `onRelease = { editorRef[0] = null }` sur l'`AndroidView`
  de l'éditeur (ajouté round 44 pour un tout autre bug, voir round 44 ci-dessus) s'exécute
  AVANT le `DisposableEffect(Unit) { onDispose { viewModel.saveCursorPosition(editorRef[0]
  ?.selectionStart ?: 0) } }` déclaré plus haut dans la fonction (round 11) - Compose
  désenregistre les effets d'une composition quittée dans l'ordre INVERSE de leur
  composition, et l'`AndroidView` est composé après ce `DisposableEffect`. Résultat : à
  CHAQUE sortie de l'éditeur, `editorRef[0]` est déjà `null` au moment de lire
  `selectionStart`, donc la position sauvegardée est TOUJOURS `0`, quel que soit
  l'emplacement réel du curseur - confirmé mot pour mot par les logs (`onRelease` puis
  `onDispose: editorRef[0]=NULL` puis `saveCursor: offset=0`, dans cet ordre, à chaque
  cycle observé).
- **Corrigé** : nouveau `lastKnownSelection` (`remember { intArrayOf(0) }`, déclaré à côté
  de `editorRef`) tenu à jour en continu via `FlingEditText.selectionChangeListener`
  (existait déjà sur la classe depuis le portage initial, jamais câblé dans
  `EditorScreen.kt`) - initialisé à la restauration (`factory`) à la même valeur que
  `restoredCursor`, puis mis à jour à chaque déplacement du curseur pendant l'édition.
  `onDispose` lit maintenant `editorRef[0]?.selectionStart ?: lastKnownSelection[0]`
  (préfère la vue si elle est encore vivante, sinon retombe sur la dernière valeur connue -
  jamais sur `0` en dur). N'affecte que le chemin de sauvegarde ; la restauration
  elle-même (`factory`, `NoteCursorStore.getCursor`) s'est révélée correcte dans les logs
  (`restoredCursor`/`readBack` correspondaient bien à la valeur stockée).
- Bug présent depuis le round 44 (2026-08-29, ajout de `onRelease`) sans être remarqué
  pendant ~2 semaines/9 rounds - plausible : une position de curseur perdue est un défaut
  silencieux (retombe sur la fin du contenu ou 0, jamais un crash ni un message d'erreur),
  contrairement au bug de case à cocher que `onRelease` corrigeait à l'origine.

`./gradlew compileDebugKotlin testDebugUnitTest` -> `BUILD SUCCESSFUL`, aucune régression.
**Corrigé et vérifié en conditions réelles** : logs de diagnostic retirés après confirmation
de la cause, apk release recompilé et réinstallé - restauration à confirmer par
l'utilisateur sur son prochain cycle ouverture/édition/fermeture.

**Round 54ter (2026-09-14, même journée) - correctif du round 54bis confirmé par
l'utilisateur ("oui je confirme que c'est bien corrigé"), puis nouveau retour immédiat :
cliquer une entrée de la table des matières ne déplace rien à l'écran tant qu'on n'a pas
retouché l'écran une seconde fois** - même symptôme visuel que le bug de curseur (la
sélection change bien en interne, mais rien ne le montre), cause différente et plus
simple : `EditText.setSelection` ne fait PAS défiler `FlingEditText` jusqu'à rendre la
position visible - il change juste la sélection logique, sans toucher au `scrollY`. Un
commentaire préexistant (au-dessus de `jumpToMatch`) affirmait à tort le contraire
("`EditText.setSelection` fait défiler tout seul jusqu'à la rendre visible"), affirmation
jamais vérifiée - `navigateToToc`/`goToId`/`jumpToMatch` en héritaient tous les trois,
contrairement au `TextWatcher` (après frappe) et au correctif de padding IME, qui, eux,
appelaient déjà `bringPointIntoView` explicitement (voir "AndroidView EditText" plus haut
dans ce fichier). Les trois fonctions appellent maintenant `editor.post { editor
.bringPointIntoView(target) }` juste après `setSelection` (`post` : après que la nouvelle
sélection a été prise en compte par la disposition, même motif que les deux usages
préexistants). Le commentaire erroné corrigé plutôt que laissé contredire silencieusement
le vrai comportement.

`./gradlew compileDebugKotlin testDebugUnitTest` -> `BUILD SUCCESSFUL`. Apk release
recompilé et réinstallé - à confirmer par l'utilisateur : la table des matières, "Aller à
l'ID", et le saut vers un résultat de recherche défilent maintenant directement vers la
position visée.

**Round 55 (2026-09-17) - sélecteur d'image + reconnaissance de la syntaxe markdown pour
les images, demande explicite utilisateur.** Deux ajouts :

- Menu "Plus d'actions" de l'éditeur -> "Insérer une image" : Photo Picker système
  (`ActivityResultContracts.PickVisualMedia`, pas d'`ACTION_GET_CONTENT`/`ACTION_PICK`,
  aucune permission de stockage nécessaire). Le fichier choisi est COPIÉ dans le MÊME
  dossier que la note ouverte (nouveau `SafRepositoryAccess.copyFileInto`, même API bas
  niveau `DocumentsContract.createDocument` que `createNoteFile` plutôt que
  `DocumentFile.createFile` - voir la doc de `createNoteFile`), jamais référencé par son
  URI `content://` d'origine (éphémère, sans permission persistante). Nom du fichier copié
  : celui fourni par le Photo Picker s'il porte déjà une extension reconnue, sinon un nom
  généré à partir du mimetype - une collision de nom est gérée par SAF lui-même (suffixe
  automatique, voir SKILLS.md - comportement voulu ici, pas un bug à contourner). La
  syntaxe `[nom]` est ensuite insérée au curseur comme
  n'importe quelle autre insertion (`insertAtCursor`).
- Extension Zettelium (pas dans txt2tags d'origine) : reconnaissance de la syntaxe markdown
  `![alt](chemin.ext)` en plus de `[chemin]`, deuxième exception au principe "Markdown
  seulement pour les titres ATX" de CLAUDE.md (décision explicite demandée par
  l'utilisateur - question soulevée en cours de route : est-ce qu'il ne vaudrait pas mieux
  passer par le système de greffons plutôt que le parseur natif, pour éviter tout risque de
  collision avec la syntaxe txt2tags ? Écarté : les greffons JS (`PluginHost.runAction`)
  sont des transformateurs de texte déclenchés manuellement au curseur, sans aucun accès au
  pipeline de parsing/AST qu'utilise l'aperçu (`Txt2TagsInline`/`Txt2TagsParser`) - un
  greffon pourrait au mieux convertir la syntaxe à la demande, jamais la faire rendre
  comme une vraie image dans l'aperçu à chaque frappe. Et la collision redoutée n'existe
  pas de toute façon : `Txt2TagsInline.findEarliest` retient toujours le match commençant
  le plus à gauche, et le `!` de la syntaxe markdown précède toujours la position où
  `img`/`linkmark` pourraient matcher à l'intérieur des mêmes crochets - vérifié par
  construction et par test (`markdown image reference`/`mixed with text`/`without alt
  text` dans `Txt2TagsInlineTest`), quel que soit le contenu du texte alternatif).
  Extensions reconnues factorisées entre les deux syntaxes (`Txt2TagsRegexes.IMG_EXTENSIONS`).

`./gradlew compileDebugKotlin testDebugUnitTest` -> `BUILD SUCCESSFUL`. Pas encore testé
par l'utilisateur sur son propre appareil (Photo Picker, copie SAF effective, rendu de
l'image markdown dans l'aperçu).


## Recherche : résultats visibles au-dessus du clavier

`SearchScreen` : ajout de `imePadding()` sur la `Column` de contenu (même technique que
`SettingsScreen`). Sous `adjustResize` + edge-to-edge, le clavier recouvrait le bas de la
liste de résultats ; la `LazyColumn` (`fillMaxSize`) se redimensionne maintenant avec le
clavier, donc tous les résultats restent atteignables sans le replier.

## Aperçu : sélection et copie de texte

`PreviewContent` : la `LazyColumn` est désormais enveloppée dans un `SelectionContainer`
(le `modifier` de l'appelant s'applique au conteneur, le fond reste sur la `LazyColumn`).
Appui long = sélection + menu copier ; le tap sur un lien Zettelkasten / `#tag`
(`ClickableText`) reste inchangé. Limite connue : la sélection ne franchit pas les
éléments hors-écran de la `LazyColumn`.

## Clic long sur ligne vide : curseur seul + menu Coller

`FlingEditText` : le clic long sur une ligne vide sélectionne nativement le `\n` (deux poignées
sur deux lignes, menu Couper/Copier/Coller). Une sélection entièrement blanche apparue depuis
un curseur simple est réduite à un curseur (`collapseBlankSelection`, via `post`), comme Markor,
puis un `ActionMode.Callback2` flottant maison (Coller si presse-papier non vide + Tout
sélectionner, suivis des actions de l'éditeur - titres, case à cocher, date... - déléguées à
`customInsertionActionModeCallback` ; ordres de menu >= 0 obligatoires, un ordre négatif plante)
est affiché sur le curseur, car la réduction ferme le menu natif (round 51).
Fermé au prochain toucher ou changement de sélection. Essais écartés : simuler un tap sur le
curseur (rien ne s'affiche), décaler le point d'appui hors du texte pour forcer le mode
"insertion" natif (AOSP sélectionne quand même le `\n` ici). Testé sur appareil : Coller insère.

## Réglages d'aperçu (Réglages > Aperçu)

Suite à la demande "modifier le rendu en prévisualisation, peut-être via un css" : option
retenue par l'utilisateur = réglages dans l'app (pas de feuille de style CSS - l'aperçu est du
Compose natif, pas du HTML). Cinq réglages, indépendants de ceux de l'éditeur :
police (`""` = système, sinon la liste `EDITOR_FONTS`), taille (défaut 14 sp), échelle des titres
(x1,0), interligne (x1,0 = natif, sinon multiplicateur de ~1,2 x la taille), marge horizontale
(16 dp). Les défauts reproduisent exactement le rendu d'avant.
- `AppSettings.preview*` + export/import `DurableConfigSync` (clés `preview_*` de l'`.ini`).
- `PreviewStyle` + `LocalPreviewStyle` (`PreviewScreen.kt`) : lu par `InlineText` (taille, police,
  hauteur de ligne), les titres (taille = base x échelle) et les blocs de code (13 sp mis à
  l'échelle de la taille) ; `ProvideTextStyle` couvre les puces de liste (`Text` Material3).
  `PreviewContent(style = ...)` reçoit le style depuis `EditorScreen`.
- Vérifié sur appareil : taille 20 / titres 1,5 / interligne 1,4 -> rendu conforme ; valeurs
  remises aux défauts ensuite.
Non fait : marge verticale, espacement entre blocs, couleurs propres à l'aperçu (celles du
thème d'éditeur restent utilisées, voir `PreviewTheme`).

## Import de polices personnalisées

Demande : "possible aussi d'importer ses propres polices ?" - option retenue par l'utilisateur :
bouton d'import dans Réglages (pas de dossier `fonts/` dans le dépôt).
- `CustomFonts.kt` : copie le `.ttf`/`.otf`/`.ttc` choisi (`OpenDocument`, `*/*`) dans
  `filesDir/fonts/` (stockage privé de l'app), valide avec `Typeface.Builder(file).build()`,
  cache de `Typeface`. Référence `"custom:<fichier>"` dans `editorFontFamily`/`previewFontFamily`.
  Police disparue -> monospace (éditeur) / police système (aperçu).
- Réglages : les deux menus de police (Éditeur et Aperçu) partagent `FontMenuItems` : polices
  génériques, polices importées (icône corbeille ; supprimer une police en cours d'usage remet
  monospace / défaut), "Importer une police…". Une police importée est sélectionnée pour le menu
  qui a lancé l'import. Toast si fichier invalide.
- `EditorScreen` et `PreviewScreen` résolvent via `CustomFonts` (plus de `Typeface.create` direct).
Limites : la référence `custom:` est synchronisée par l'`.ini` mais pas le fichier de police
(sur un autre appareil : repli sur la police par défaut, à réimporter) ; gras/italique
synthétisés (une seule police par fichier). Vérifié sur appareil (DejaVu Serif) : import,
rendu dans l'éditeur, suppression ; rendu dans l'aperçu non essayé visuellement.

## Greffons : contrat v2 (choix, sélection, affichage) - 2026-10-08

Voir `../zettelium-plugins/CLAUDE.md` ("Contrat v2"). `PluginHost.runAction` renvoie un
`PluginOutcome` (`plugin/PluginOutcome.kt`) et accepte `selection`/`choice` (appel via
l'interface `PluginRunner` sur `var __zHost = { run: ... }`, même mécanisme `engine.get` que
l'ancien `PluginAction`) ; `readChoices` lit `Plugin.choices`. UI : `PluginChoiceSheet` (second
bottom sheet après le choix du greffon), `PluginDisplayDialog` (Canvas Compose, noir sur blanc),
messages via le snackbar. Exemple `zettelium-plugins/examples/barcodes.js`.
Vérifié : `compileDebugKotlin` + `testDebugUnitTest` (240 tests, +4 `PluginOutcomeTest`).
**Non exécuté sur appareil** (aucun téléphone branché) : le chemin QuickJS (`__zHost.run`) et
le rendu des deux nouvelles vues restent à confirmer (copier `barcodes.js` dans `plugins/`,
sélectionner du texte, Plus d'actions > Greffons > Code-barres).

## Dernière note rouverte au lancement - 2026-10-11

`AppSettings.lastOpenedNote` (dépôt, URI, nom) écrit à l'ouverture de l'éditeur ;
`AppNavigation` rouvre le navigateur du dépôt puis la note au lancement à froid (une fois, via
`rememberSaveable`, sauf raccourci d'application ; ignoré si la note ou le dépôt a disparu). Le
curseur (déjà mémorisé par `NoteCursorStore`) est désormais aussi enregistré à `ON_PAUSE`, car
fermer l'appli depuis les récents tue le processus sans passer par `onDispose`.
`compileDebugKotlin` OK, non testé sur appareil.

## Greffons : vue HTML (partitions ABC) et activation par case à cocher - 2026-10-08

Voir `../zettelium-plugins/CLAUDE.md`. Nouveau retour de greffon `{display: {kind: "html"}}`
(`PluginOutcome.Html`, protocole `H`), affiché par `PluginHtmlDialog` (WebView plein écran, CSP
`default-src 'none'`, réseau/fichiers bloqués). Greffon `abc-music.js` (abcjs embarqué). Feuille
"Greffons" : icône de réglage > cases à cocher, `AppSettings.disabledPlugins` (par nom de fichier).
`compileDebugKotlin` + tests OK, APK release installé. Non testé sur le téléphone (rendu, son,
case à cocher). Copies de test déposées dans `/sdcard/Download/` (`abc-music.js`, `barcodes.js`).

Suite (2026-10-08) : `PluginHtmlDialog` remplacé par `PluginHtmlOverlay` (superposition dans la
fenêtre de l'activité, plein écran avec masquage des barres système) car le `Dialog` était décalé
par l'encoche caméra en paysage ; validé par l'utilisateur sur son téléphone. `abc-music.js` : plus
de menu au lancement, mode de tablature et zoom dans la page.

## Recherche : plus de bande au-dessus du clavier - 2026-10-12

`SearchScreen` : la hauteur de la barre de navigation était comptée deux fois quand le clavier était ouvert (padding du `Scaffold` + `imePadding`), d'où une large bande ; la marge fixe de 16 dp en bas ajoutait du vide clavier fermé. Maintenant : `Scaffold(contentWindowInsets = systemBars.only(Horizontal))`, `imePadding()` sans padding bas sur la colonne, et la liste passe sous la barre de navigation avec un `contentPadding` de fin (inset barre de navigation hors clavier + 8 dp) pour atteindre le dernier résultat. Vérifié sur le téléphone (APK release) : clavier ouvert, la liste touche le clavier ; clavier fermé, la liste va jusqu'au bord. `SettingsScreen` utilise la même technique (`imePadding` après le padding du Scaffold), non modifié.

Suite (2026-10-12) : même correction des insets pour `SettingsScreen` (`contentWindowInsets` horizontal seulement, fin du contenu défilant = max(barre de navigation, clavier) via `windowInsetsPadding(navigationBars.union(ime))`) et pour l'aperçu de l'éditeur (`consumeWindowInsets(padding)` avant `imePadding()`, le clavier ne recompte plus la barre de navigation). Recherche : le texte secondaire des résultats (dépôt, dossier, extrait ou titre) est limité à 3 lignes (`maxLines = 3`, ellipse) et décalé de 16 dp vers la droite. Vérifié sur le téléphone (APK release) : recherche de contenu "2021" (3 lignes max, décalé), réglages avec clavier ouvert (aucune bande). Aperçu de l'éditeur non vérifié sur l'appareil (compile seulement).

**Round 56 (2026-10-30) - onglets de notes**

Demande : ouvrir plusieurs notes en même temps. Décisions de l'utilisateur : bande d'onglets en bas (Android : masquée clavier ouvert, compteur dans la barre du haut), un lien suivi REMPLACE l'onglet courant, et un appui long sur un lien de l'aperçu propose "onglet courant" / "nouvel onglet".
- `OpenTabsStore` (SharedPreferences, JSON, 10 onglets max, évince le plus ancien inactif) : liste (dépôt, URI, nom) + onglet actif. Il y a toujours UNE seule entrée `EDITOR` dans la pile (`showTab` = `popUpTo(EDITOR){inclusive}`, comme le suivi de lien du round 12quater) : changer d'onglet détruit le `EditorViewModel` (undo perdu, curseur conservé par `NoteCursorStore`, modifications protégées par `requestLeave`). Alternative écartée : un ViewModel vivant par onglet (`viewModel(key=uri)`), plus invasif pour 1500 lignes d'`EditorScreen` liées aux paramètres de route.
- Ouvrir depuis le navigateur ou la recherche ajoute/active un onglet. Renommage/déplacement/suppression depuis `BrowserScreen` mettent la liste à jour. Au lancement : les onglets disparus sont retirés, l'onglet actif est rouvert (ancien `lastOpenedNote` migré en premier onglet).
- UI : `EditorTabBar` (`bottomBar` du Scaffold, visible si 2+ onglets ET clavier fermé via `derivedStateOf` sur `WindowInsets.ime`), bouton compteur (`BadgedBox`) dans la barre du haut ouvrant `EditorTabList` (feuille). Appui long sur un lien Zettelkasten : `InlineText` de `PreviewScreen` remplace `ClickableText` par `Text` + `detectTapGestures` UNIQUEMENT pour les paragraphes contenant un lien (sinon la sélection par appui long du `SelectionContainer` serait perturbée).
- Non vérifié sur appareil : `compileDebugKotlin` + `testDebugUnitTest` seulement (le `androidTest` ne compile pas hors ligne ; son appel d'`EditorScreen` a été mis à jour à la main). À confirmer : cohabitation de l'appui long et de la sélection de texte de l'aperçu, saut de mise en page à l'apparition/disparition de la bande avec le clavier, pas de test unitaire de `OpenTabsStore` (dépend de SharedPreferences).

Suite (même jour, après relecture) : la bande reçoit `navigationBarsPadding()` (le `bottomBar` d'un Scaffold edge-to-edge ne reçoit aucun inset) ; entrée "Suivre le lien dans un nouvel onglet" ajoutée au menu `ActionMode` de l'éditeur (le seul appui long de l'aperçu n'est pas accessible en mode édition). Aucun téléphone connecté pendant cette session : rien vérifié sur appareil.

## 2026-11-28 : espagnol et allemand

Ajout de `values-es` et `values-de`, de `AppLanguage.SPANISH/GERMAN`, des deux chaînes d'insertion d'image manquantes en anglais, et correction de l'aide du motif d'ID (ancien défaut annoncé). Compilation et tests unitaires passés, non essayé sur le téléphone.

## 2026-11-29 : report des nouveautés desktop

1. Greffons : 6e paramètre `noteName`, résultat `{newNote:{name,selectStart}}` (même contrat que desktop). Vérifier l'existence avant `createDocument` (SAF suffixe "(1)").
2. Bouton "Valeur par défaut" sous les deux champs d'ID.
3. Aide : `res/raw{,-en,-es,-de}/help.t2t` (Android), `src/help.js` (web). À tenir à jour avec les menus.
4. Menu ⋮ du dépôt déroulant, avec Réglages et Aide. 5. Mode de démarrage (startupMode : last_note, last_repo, home).
6. Sélecteur d'extension des nouvelles notes (déplace l'extension en tête de liste).
7. Thème unique (Android ; couleurs dynamiques prioritaires, choisir une palette les coupe ; le web l'avait déjà). 8. Réglages : sous-page "Éditeur et aperçu".
Compilé, tests unitaires et APK release OK ; RIEN vérifié à l'écran sur téléphone (aucun appareil détecté par adb le 2026-11-29).
Publication sur https://github.com/luginf/zettelium-android (public, historique réécrit avec l'adresse noreply ; keystore et fichiers locaux exclus).

## 2026-11-29 : clavier, sous-menus, balisage préféré

- Clavier fermé en passant en aperçu et à l'arrivée sur la liste des notes ou des dépôts (`ui/Keyboard.kt`).
- Menu ⋮ de l'éditeur : sous-menus Maintenance et Zettelkasten (ce dernier à l'essai, absent en aperçu). "Déchiffrer" devient "Retirer le chiffrement de la note".
- Réglage `markup_preference` (txt2tags par défaut, ou markdown) pour titres, italique, barré, commentaire. La liste reste `- ` (valide en markdown, seule reconnue par la continuation et l'aperçu).
- Aperçu, coloration, table des matières suivent la préférence : txt2tags (comme avant, titres `#` compris) ou markdown (`*italique*`, `~~barré~~`, ligne `<!-- -->`, sans `=` `+` `//` `--` `%` `%%%`). Desktop et web non portés.
- "Partager" déplacé en fin du menu de sélection.
- Non vérifié sur téléphone.
- Aperçu : le titre de niveau 1 de la note liée précède chaque lien Zettelkasten ("Titre - lien"), réglage `preview_link_titles` (activé par défaut). Non vérifié sur téléphone.

## 2026-11-29 : tags, greffons en ligne

- Sous-menu Zettelkasten : icône "123" pour "Insérer un ID", nouvelle entrée "Insérer un tag" (`TagPickerDialog`).
- Greffons, mode "gérer" (ou liste vide) : recherche en ligne (`plugin/PluginCatalog.kt`, dépôt GitHub zettelium-plugins) et installation sans écrasement, dans le dépôt de greffons partagés s'il y en a un.
- Nouvelle permission `INTERNET`, utilisée seulement par cette recherche (la vue HTML des greffons garde `blockNetworkLoads`).
- Non vérifié sur téléphone.

2026-11-29 (suite) : liste des onglets, "Fermer tous les autres onglets" ; réglage `tabs_enabled`
(désactivé : ni barre, ni compteur, ni "nouvel onglet" ; l'appli ne retient qu'une note, les autres
onglets sont oubliés à la prochaine ouverture). Message de recherche de greffons : mentionne les
autorisations (LineageOS coupe le réseau d'une appli installée sans INTERNET, blocage conservé à la
mise à jour qui l'ajoute, d'après l'observation sur le téléphone).

## 2026-11-29 - booléens `yes`/`no` dans `zettelium.ini`

`IniConfigStore.yesNo`/`bool` (Android et desktop) : écriture `yes`/`no` comme web et tcl, lecture de
`true`/`false` conservée. Les versions antérieures (2026-11-29l, desktop 1.2.0) ignorent `yes`/`no`.

## Images jointes (2026-11-29)

- Logique pure `parser/Attachments.kt` (noms, chemins relatifs, réécriture des liens, plan de renommage), commune aux ports.
- Une image n'est jamais une note (listing et indexation), même avec « tous les fichiers » ; l'éditeur refuse images et contenus avec octet nul.
- Réglages `list_images`, `image_location` (`note`/`media`, `media/` à la racine), `image_naming` (`original`/`id`), `image_max_kb`.
- Renommage : menu du texte sur un lien d'image, ou greffon (`renameImages`) ; liens corrigés dans toutes les notes. Les notes chiffrées ne sont pas corrigées.
- Confirmation par image : « Renommer a en b ? » Oui / Non / Tous (Tous : liste puis dernière confirmation). Échap, Retour ou clic hors du dialogue : rien n'est renommé.

## À étudier plus tard : titre coupé dans l'éditeur

Constaté le 2026-11-29 (visible sur `docs/screenshot.png`) : avec le compteur d'onglets et les icônes,
le nom du fichier de la barre du haut se réduit à « tes / t.ze ». Non urgent. Piste d'Alan : le nom
affiché dans l'onglet suffit peut-être (retirer le titre du haut) ; sans onglets multiples, garder
quand même le nom en bas.

## 2026-11-30 - consommation de batterie

Signalement : 8 % pour 14 min d'usage (non reproduit ni vérifié après coup).

- `DocumentFile.findFile` (une requête SAF par fichier) remplacé par `SafRepositoryAccess.findChild`
  (une requête par dossier) : écriture sécurisée, `backups/`, `zettelium.ini`/état. Une requête en
  échec lève une exception au lieu de passer pour « absent », pour ne pas créer de doublon « (1) ».
- Éditeur : analyse complète, liens et images en aperçu seulement ; table des matières calculée hors
  fil principal après 300 ms.
- Réparation des backlinks : une fois par (ID, cible) et par éditeur ouvert, plus à chaque sauvegarde.

Mesuré sur téléphone, note courte, dépôt de quelques centaines de fichiers : au repos et en arrière-plan,
CPU nul avant comme après ; frappe sans différence ; 10 sauvegardes, CPU total (appli, fournisseur de
fichiers, indexeur de médias) de 13,9 s à 10,2-11,5 s. L'indexeur de médias reste le premier poste
(écriture double de sécurité, conservée). « Garder l'écran allumé » reste inchangé (voulu).

Non essayé sur appareil : réparation des backlinks, lecture du `.ini`/état à l'ajout d'un dépôt.

## Logo et minuteur de greffon (2026-12-03)

- Icône : logo de `../logo/zettelium_logo.png`. Icône adaptative : fond blanc
  (`ic_launcher_background`), premier plan et monochrome = traits noirs en PNG
  (`drawable-{m,h,xh,xxh,xxxh}dpi`, logo sur 64 dp des 108 dp, dans la zone sûre de 66 dp). Les anciens
  vecteurs `ic_launcher_foreground.xml`/`ic_launcher_monochrome.xml` sont supprimés. APK release
  construit, pas installé (téléphone non branché) : rognage par le lanceur non vu.
- Minuteur de greffon (`plugin/PluginTimer.kt`, identique au desktop ; `ui/PluginTimerBar.kt`) : bande
  sous la barre de l'éditeur, horloge montée dans `AppNavigation` (`PluginTimerTicker`), état global
  `PluginTimerState`, bip `ToneGenerator`. Demande explicite de l'utilisateur, malgré la règle « pas de
  minuteur » du CLAUDE.md (qui visait l'app elle-même : ici c'est un greffon). Compilé, `PluginTimerTest`
  vert ; non essayé sur téléphone.


- Logo (2026-12-03, suite) : favicon web et icône desktop (fenêtre, AppImage/deb, .ico) = `logo/zettelium_logo_alt.png` (Z dans un cercle, dehors transparent). Icône Android inchangée (logo normal, validée sur le téléphone). L'aide affiche le logo normal et « Zettelium » en tête (élément en tête de la liste qui défile) ; idem en tête des README (`docs/logo.png`).

- Minuteur et greffons (2026-12-03, suite) : clic droit (web : aussi appui long ; Android : appui long) sur le minuteur = insère le temps affiché au curseur, sans pause. Réglages, "Gérer les greffons" : même boîte en mode gestion seule, pour le dépôt des greffons partagés, sinon le dernier dépôt ouvert, sinon le premier. Bouton corbeille (boîte de l'éditeur et des réglages) : confirmation, fichier effacé, réglages du greffon oubliés (désactivé, ordre, couleur). Toujours pas de mise à jour : un greffon installé n'est jamais remplacé.

- Mise à jour des greffons (2026-12-03, suite) : la liste en ligne propose "Mettre à jour" quand le fichier publié diffère du fichier installé (confirmation, écrasement), sauf si les deux ont une date `version: "AAAA-MM-JJ"` et que celle en ligne n'est pas plus récente. Logique : `PluginVersion` (Android/desktop), `PluginCatalog.updateAvailable` (web). Voir zettelium-plugins/CLAUDE.md.

- Noms de fichiers (2026-12-03) : audit espaces/accents. Notes : RAS (config, recherche, liens, renommage, ID). Images : `\p{M}` ajouté aux motifs (chemin d'image, tag, nom généré) pour les accents décomposés NFD (fichiers venus d'un Mac) ; `Attachments.decode` décode `%20`/`%XX` dans `resolve` et au chargement, pour `![](photo%20été.png)`. Un espace brut reste impossible dans `[a b.png]` (lien txt2tags « a » vers « b.png ») et dans `![](a b.png)` ; il passe dans la forme CommonMark `![](<a b.png>)` (groupe `apath`, aussi reconnue par `Attachments.imageRefs` pour le renommage).

## Images : zoom et taille choisie à l'import (2026-12-05)

- Clic (appui sur Android) sur une image de l'aperçu, ou sur une image du navigateur : visionneur plein écran (`ZoomableImageDialog` / `Images.zoomView`). Molette (desktop, web), pincement (Android, web), glisser, double clic = 1x / 2,5x, Échap ou Retour ferme. Android décode à `ImageFiles.MAX_SIDE` (4096) pour le zoom, 2048 dans l'aperçu.
- Desktop : `detectTapGestures` et non `clickable` sur l'image de l'aperçu (le focus pris au clic faisait défiler l'aperçu).
- Image trop lourde : le dialogue affiche poids et dimensions, propose une limite en Ko (préremplie par le réglage) ou un grand côté en pixels (`Attachments.suggestedSide` : 1600 ou les trois quarts). `shrink(..., maxSide)` : un seul redimensionnement (`Attachments.fitSide`) et un seul encodage. Rien n'est mémorisé dans le .ini.
- Vérifié : desktop sous xvfb (ouverture, molette, glisser, Échap), web par CDP (molette, glisser, double clic, pincement tactile, dialogue de taille). Android : compilé et testé, pas essayé sur téléphone.

## Images dans l'éditeur (2026-12-05)

- Réglage `editor_image_preview` (yes/no, non par défaut), à côté des réglages d'images : une ligne réduite à une image (`[chemin]`, `![alt](chemin)`, `Attachments.imageLines`, même règle que l'aperçu) affiche l'image dessous, au plus 240 dp de haut et la largeur du texte. Le texte n'est pas modifié. Un clic/appui ouvre le visionneur plein écran.
- Desktop (`EditorImages.kt`) : `OffsetMapping.Identity` gardé. Le `\n` qui suit la ligne reçoit un `ParagraphStyle` à part ; un paragraphe d'un seul `\n` donne deux lignes vides dans Compose, chacune prend la moitié de la hauteur. Les images sont posées par-dessus le champ (`onTextLayout`). Flèches haut/bas : `Attachments.arrowNearImage` (sans cela, Haut restait bloqué sous l'image). Une ligne d'image en toute fin de note (sans `\n`) n'a pas d'aperçu. Un `ParagraphStyle` sur la ligne elle-même ajoutait des lignes vides parasites (écarté).
- Android (`EditorImageSpan.kt`) : `LineHeightSpan` + `LineBackgroundSpan` sur la ligne, `\n` compris ; posé dans le même passage différé (300 ms) que la coloration ; bitmaps décodés à 1024 px une fois par chemin. Appui : `FlingEditText.imageTapListener`, l'appui est annulé pour l'EditText (ni curseur ni clavier).
- Web : non fait. Le `<textarea>` a une hauteur de ligne unique et `#ed-highlight` doit rester aligné dessus ; la clé est seulement lue et réécrite dans `zettelium.ini` pour ne pas l'effacer.
- Vérifié : desktop sous xvfb (image affichée, frappe au-dessus, flèches, clic sur le texte, clic sur l'image). Android : compilé et testé, pas essayé sur téléphone.


## Round - Gestion des images et orphelines (2026-12-06)

- Menu ⋮ de l'éditeur, Maintenance, "Gérer les images" : onglet "Cette note" (effacer une image à la fois : la ligne de lien est retirée du texte par `applyNewText`, donc annulable, et le fichier est effacé) et onglet "Orphelines" (dépôt, aucune case cochée d'avance, confirmation avec nombre et Ko). Menu du dépôt : "Images orphelines". Android (`ImageManager.kt`, `ImageAudit.kt`, `scanImagesAndNotes`) et web (`image-manager.js`) ont le même outil.
- Effacement définitif, après confirmation. Détection volontairement prudente (`Attachments.mentionedImageNames` : un nom d'image cité n'importe où, même sans lien ou après une espace, compte comme utilisé). Fichiers réels analysés (pas l'index), `backups/` et `plugins/` ignorés. Notes chiffrées ou illisibles comptées, avertissement affiché.
- Correctif d'images décalées dans l'éditeur : Android, `EditorImageSpan` implémente `UpdateLayout` (sinon les lignes ne sont pas remesurées à la pose du span) ; desktop, l'overlay attend que le layout porte tous les `ParagraphStyle`.
- Vérifié : desktop sous xvfb (dialogue, effacement d'une image, orphelines, cases, confirmation) ; web par CDP sur un dépôt OPFS ; Android : compilé et testé, pas essayé sur téléphone.


## Round - Tabulations, barre d'outils, menu d'onglet (2026-12-08)

- Tabulations : `TabArrowSpan` (`SyntaxHighlighting.kt`) dessine une flèche grise sur 4 espaces, 3000 spans au plus par note.
- Réglage `editor_toolbar` (non par défaut) : `EditorToolbar.kt` au-dessus du clavier ; le Column suit l'IME (`imePadding`) et l'éditeur natif n'ajoute plus de marge basse dans ce mode.
- `applyFormatting` ne remplace plus que la plage modifiée (préfixe/suffixe communs) et rétablit `scrollY` : le texte ne saute plus. Vérifié par Alan sur téléphone.
- Appui long sur un onglet : "Fermer tous les autres onglets" (éditeur et navigateur).
- Démarrage avec une note de 500 Ko active : `layout(0, 0, largeur écran, 0)` avant `setText` évite le double calcul de `DynamicLayout` (6 s vers 1,3 s). Image sous son lien : espace compensé par l'interligne, ancrage sur la ligne de base.

## Round - Nombre de notes par dépôt et par dossier (2026-12-17)

- Compteur à droite de chaque dépôt (accueil) et de chaque sous-dossier (navigateur), sous-dossiers compris, comme sur web et desktop.
- Calculé depuis l'index Room (`NoteDao.observeFolderCounts`, `GROUP BY repositoryId, folderPath`, agrégé vers les dossiers parents par `FolderCounts.aggregate`) : aucun parcours SAF, mis à jour en direct. Contrepartie : un dépôt pas encore indexé affiche 0 ; les images et `backups/` ne sont pas indexés donc pas comptés.
- Chaîne `folder_count_desc` (description TalkBack) en fr/en/es/de. Test : `FolderCountsTest`. Compilé et testé en JVM, pas essayé sur téléphone.

## Round - Teinte, favoris dans le dépôt, balisage personnalisé, Maintenance (2026-12-18)

- Teinte des noms selon la dernière modification (`noteAgeAlpha`, interrupteur et trois seuils en jours dans les réglages, défaut 7/30/180) ; fond distinct des favoris.
- Favoris partagés entre plateformes par `zettelium.json` à la racine du dépôt (`RepoSettingsFile`) : lu/synchronisé à l'ouverture du dépôt, mis à jour à chaque bascule ; jamais d'écrasement d'un fichier illisible. Alternative écartée : tombstones (retirer = relire/réécrire suffit).
- Balisage personnalisé (`CustomSyntax`, clé `custom_syntax`, séparateur `¦`) : copie du desktop ; la tabulation a été écartée comme séparateur (casse le .ini durable).
- Menu Maintenance de l'éditeur : « Informations » (taille, date) et « Supprimer la note » (`EditorViewModel.noteInfo/deleteNote`).
- Compilé et testé en JVM (`CustomSyntaxTest` 6/6), release installée sur le téléphone, rien vu à l'écran au moment de l'écriture.

## Round - Greffons trop récents, taille de l'interface (2026-12-26)

- Greffon déclarant `api: N` supérieur à `PluginApi.CURRENT` : non exécuté, message « Veuillez mettre à jour
  Zettelium… », signalé dans la liste, ni installé ni mis à jour depuis la liste en ligne.
- Taille de l'interface : `densityDpi` multiplié dans `MainActivity.attachBaseContext`, puis `recreate()`. Choisi
  plutôt que `LocalDensity` : l'éditeur est un `EditText` natif, qui ne suivrait pas la densité de Compose. Le
  curseur est ramené à l'écran après la recréation (`BringIntoViewRequester`, `rememberSaveable`).
- Niveau 7 : le balisage de l'éditeur est passé aux greffons (`markup`) ; les options enregistrées que le greffon
  ne déclare plus sont conservées (`PluginSettings.withOptions`).
- Compilé et testé en JVM (`PluginApiTest`), pas essayé sur téléphone.
