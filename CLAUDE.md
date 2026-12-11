# Zettelium

Application Android de Zettelkasten en syntaxe txt2tags native (support
limité de Markdown, notamment pour les titres), avec dépôts multiples
(dossiers physiques via SAF) et recherche par nom/contenu/tag.

Voir `PLAN.md` pour le plan d'action complet (décisions d'architecture,
phasage, modèle de données), `SKILLS.md` pour la référence développeur
(conventions de code, structure du projet, comment lancer/tester), et
`HISTORY.md` pour le détail de chaque phase/round de développement (le
"pourquoi" de chaque changement — à consulter avant de reproposer une
fonctionnalité ou de rouvrir un sujet déjà tranché).

## Statut

Application complète et mature : phases 1 à 6 du plan (voir PLAN.md
section 8) implémentées, suivies de 55 rounds de retours de test réel et
d'évolutions (voir `HISTORY.md` pour le détail round par round). Dernier
round : 55 (2026-09-17).

Dernier état de build connu : `./gradlew compileDebugKotlin
testDebugUnitTest assembleDebug` — voir `HISTORY.md` pour le compte de
tests JVM à jour. **Round 48/49 : trois tests INSTRUMENTÉS** (`EditorScreenSemanticsTest`,
`SettingsScreenSemanticsTest`, `BrowserScreenSemanticsTest`, tous `androidTest`) exécutés
avec succès sur un vrai téléphone connecté en USB (pilote d'un inventaire d'UI comparable
Android/desktop/web, étendu round 49 à deux écrans de plus). Reste vrai pour tout le reste
de l'appli (aucun autre écran/flux n'a d'équivalent instrumenté) — toujours à confirmer par
l'utilisateur sur son propre matériel pour tout changement UI qui ne passe pas par un de ces
trois tests. Round 49 a aussi unifié le mécanisme "favoris" de `BrowserScreen` avec
desktop/web (bouton étoile toujours visible, plus de clic long sans affordance).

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
- **Markdown n'est supporté que pour les titres ATX** (`#`...`######`) et les
  images (`![alt](chemin)`, round 55), en plus de la syntaxe txt2tags
  correspondante (`= Titre =`, `[chemin]`), pas pour le reste. Ne pas étendre
  le support Markdown au-delà sans décision explicite. Ces deux extensions
  ne collisionnent jamais avec la syntaxe txt2tags d'origine : la
  résolution inline retient toujours le match qui commence le plus à
  gauche, et le marqueur `!`/`#` de la syntaxe markdown précède toujours
  celui de la construction txt2tags équivalente sur la même portion de
  texte (voir `Txt2TagsInline.findEarliest`).

## Documentation

Ce projet suit la convention de la famille writerdeck : documenter chaque
décision non triviale au fil de l'eau plutôt que de compter sur
l'historique de conversation. Répartition entre les trois fichiers :

- `CLAUDE.md` (ce fichier) — décisions structurantes stables et état
  courant résumé. Reste court ; ne pas y ajouter de compte-rendu de round.
- `HISTORY.md` — un paragraphe par round de développement/retour
  utilisateur (cause identifiée, correctif, alternative écartée). C'est ici
  que va le détail au fil de l'eau.
- `SKILLS.md` — référence développeur (conventions de code, structure du
  projet, comment lancer/tester).

## Ne jamais faire

- Ne jamais commiter au nom de l'utilisateur sans demande explicite.
- Ne jamais utiliser `java.io.File` directement sur les dossiers de dépôts
  (toujours passer par `DocumentFile`/SAF) — sauf éventuellement pour le
  répertoire de config interne de l'app (`filesDir`), qui n'est pas un dépôt
  utilisateur.
- Ne pas réintroduire les fonctionnalités hors-périmètre de writhdeck-android
  (minuteur, stats d'écriture, second espace de travail, scratchpad) sans
  demande explicite — ce ne sont pas des besoins d'un zettelkasten.

## Langues (2026-11-28)

Interface en FR, EN, ES, DE (traductions ES/DE non relues par un natif). Chaînes : `res/values{,-en,-es,-de}/strings.xml` et `AppLanguage`. Glossaire commun : CLAUDE.md de zettelium-desktop.

## TOC épinglée (2026-12-11)

Épingle dans la feuille TOC : panneau `PinnedTocPanel` à droite (édition et aperçu), 40 % de la largeur, borné 140-220dp. Réglage `toc_pinned` (même clé que desktop). Une fois épinglée, le bouton TOC masque/réaffiche (`tocHidden`, non persisté). Section en cours surlignée ; un titre choisi monte en haut de la vue ; un clavier fermé le reste. Installé et validé sur téléphone le 2026-12-11.
