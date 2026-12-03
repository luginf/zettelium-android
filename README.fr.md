<p align="center"><img src="docs/logo.png" alt="Zettelium" width="128"></p>

# Zettelium pour Android

*[English version](README.md)*

Un Zettelkasten pour fichiers texte, en syntaxe txt2tags ou markdown.
Un dépôt est un dossier de l'appareil, chaque note est un fichier texte : pas de base
de données privée, vos fichiers restent lisibles partout.

<img src="docs/screenshot.png" alt="Zettelium pour Android, table des matières ouverte" width="320">

- Plusieurs dépôts, recherche par nom, contenu ou `#tag`
- Liens entre notes par ID, rétroliens, réparation des liens après renommage
- Aperçu, cases à cocher cliquables, onglets, palettes de couleurs
- Greffons en JavaScript ([zettelium-plugins](https://github.com/luginf/zettelium-plugins))
- Chiffrement de notes compatible QOwnNotes, sauvegardes manuelles
- Français, anglais, espagnol et allemand

Android 8.0 ou plus récent.

## Compilation

Nécessite le SDK Android (`ANDROID_HOME`) et un JDK 17 ou plus récent.

    ./gradlew assembleDebug     # app/build/outputs/apk/debug/
    ./compile_apk_release.sh    # APK release signé, crée un keystore local s'il manque

## Autres versions

- [Zettelium Desktop](https://github.com/luginf/zettelium-desktop) (Linux, Windows)
- [Zettelium Web](https://github.com/luginf/zettelium-web) (dans le navigateur, [essayer en ligne](https://luginf.github.io/zettelium-web/zettelium.html))
- [Zettelium Plugins](https://github.com/luginf/zettelium-plugins) (greffons JavaScript pour toutes les versions)

## Licence

BSD 2 clauses, voir `LICENSE`.
