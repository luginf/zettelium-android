# Zettelium

Application Android de Zettelkasten en syntaxe txt2tags native (support
limité de Markdown, notamment pour les titres), avec dépôts multiples
(dossiers physiques via SAF) et recherche par nom/contenu/tag.

Voir `PLAN.md` pour le plan d'action complet (décisions d'architecture,
phasage, modèle de données) et `SKILLS.md` pour la référence développeur
(conventions de code, structure du projet, comment lancer/tester).

## Statut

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

## Décisions structurantes (ne pas revenir dessus sans discussion)

- **Application autonome**, PAS un plugin/module de `../writerdeck/writhdeck-android/`.
  Ce dernier utilise `java.io.File` + `MANAGE_EXTERNAL_STORAGE` sur une racine
  unique et n'a ni vrai parseur txt2tags, ni recherche, ni tags, ni liens —
  incompatible avec les besoins de zettelium. Le code de writhdeck-android est
  réutilisé par **copie/adaptation**, jamais par dépendance de module.
- **Stockage = SAF** (`ACTION_OPEN_DOCUMENT_TREE`, `DocumentFile`,
  `takePersistableUriPermission`), pas d'API `File` brute, pour supporter des
  dépôts multiples indépendants et rester compatible scoped storage / Play
  Store.
- **La source de vérité, ce sont les fichiers texte**, jamais la base Room.
  L'index Room/FTS (recherche, tags, backlinks) est une projection
  reconstructible par réindexation complète d'un dépôt — ne jamais stocker de
  donnée métier uniquement en base.
- **Le parseur txt2tags est un scanner à machine d'états ligne par ligne**
  (banque de regex + une classe "Master" par type de construction : titres,
  listes, tableaux, blocs), pas un parseur récursif descendant — cohérent
  avec toutes les implémentations txt2tags existantes et avec un usage
  éditeur (recalcul incrémental possible).
- **Markdown n'est supporté que pour les titres ATX** (`#`...`######`) en
  plus des titres txt2tags (`= Titre =`), pas pour le reste de la syntaxe.
  Ne pas étendre le support Markdown au-delà sans décision explicite.

## Documentation

Ce projet suit la convention de la famille writerdeck : documenter chaque
décision non triviale dans CLAUDE.md/SKILLS.md au fil de l'eau, plutôt que de
compter sur l'historique de conversation. Mettre à jour ces fichiers quand une
décision structurante change.

## Ne jamais faire

- Ne jamais commiter au nom de l'utilisateur sans demande explicite.
- Ne jamais utiliser `java.io.File` directement sur les dossiers de dépôts
  (toujours passer par `DocumentFile`/SAF) — sauf éventuellement pour le
  répertoire de config interne de l'app (`filesDir`), qui n'est pas un dépôt
  utilisateur.
- Ne pas réintroduire les fonctionnalités hors-périmètre de writhdeck-android
  (minuteur, stats d'écriture, second espace de travail, scratchpad) sans
  demande explicite — ce ne sont pas des besoins d'un zettelkasten.
