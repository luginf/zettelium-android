# Fiche Play Store — Zettelium

Contenu prêt à coller dans la Play Console (PLAN.md phase 6, "Icône, fiche
Play Store"). Les captures d'écran et le feature graphic (1024x500) ne sont
**pas** inclus ici : ils demandent de faire tourner l'appli sur un vrai
device pour les capturer, ce qui n'est pas possible dans cet environnement de
développement (voir SKILLS.md/CLAUDE.md — pas d'émulateur ici, l'utilisateur
teste sur son propre matériel). À produire séparément avant publication.

## Titre

Zettelium

## Description courte (80 caractères max)

Zettelkasten txt2tags : dépôts multiples, liens entre notes, recherche

(69 caractères)

## Description complète

Zettelium est une application de Zettelkasten (méthode des fiches reliées)
qui écrit vos notes en texte brut, syntaxe txt2tags — jamais dans un format
propriétaire ni une base de données fermée. Vos fichiers restent lisibles et
éditables avec n'importe quel éditeur de texte, sur n'importe quel appareil.

Fonctionnalités principales :

• Dépôts multiples — organisez vos notes dans plusieurs dossiers
  indépendants, chacun étant un simple dossier de fichiers texte accessible
  depuis n'importe quel gestionnaire de fichiers.

• Éditeur txt2tags — mise en forme légère (titres, gras, italique, listes,
  tableaux, blocs de code, liens) avec aperçu instantané. Les titres Markdown
  (# à ######) sont également reconnus.

• Liens Zettelkasten — reliez vos notes avec la syntaxe [[fichier|id]] ;
  Zettelium détecte automatiquement les identifiants et répare les liens
  cassés si vous renommez une note.

• Panneau de backlinks — retrouvez en un instant toutes les notes qui
  pointent vers celle que vous consultez.

• Recherche — par nom de fichier, par contenu ou par #tag, au sein d'un
  dépôt.

• Sauvegarde automatique et sauvegardes manuelles horodatées.

• Thème clair/sombre, couleurs dynamiques (Material You) sur Android 12+, et
  une couleur d'identification par dépôt.

Aucun compte, aucun cloud, aucune télémétrie : vos notes restent des
fichiers texte sur votre appareil (ou dans le stockage de votre choix via le
sélecteur de dossier Android).

## Catégorie suggérée

Productivité

## Mots-clés suggérés

zettelkasten, notes, txt2tags, markdown, texte brut, prise de notes, liens,
backlinks, wiki personnel

## Assets encore à produire (hors périmètre de cette fiche)

- Icône haute résolution 512x512 (l'icône adaptive de l'app existe déjà,
  voir `app/src/main/res/drawable/ic_launcher_foreground.xml` — à exporter
  en PNG 512x512 pour la fiche Play Store).
- Feature graphic 1024x500.
- Captures d'écran (au moins 2, téléphone) : navigateur de dépôt, éditeur
  avec aperçu, recherche, panneau de backlinks.
