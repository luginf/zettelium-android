<p align="center"><img src="docs/logo.png" alt="Zettelium" width="128"></p>

# Zettelium for Android

*[Version française](README.fr.md)*

A Zettelkasten for plain text files, using the txt2tags or markdown syntax.
A repository is a folder on your device, each note is a text file: no private database,
your files stay readable anywhere.

<img src="docs/screenshot.png" alt="Zettelium for Android with the table of contents open" width="320">

- Several repositories, search by name, content or `#tag`
- Links between notes by ID, backlinks, link repair after renames
- Preview, clickable checklists, tabs, color themes
- Plugins in JavaScript ([zettelium-plugins](https://github.com/luginf/zettelium-plugins))
- QOwnNotes-compatible note encryption, manual backups
- French, English, Spanish and German

Android 8.0 or later.

## Build

Requires the Android SDK (`ANDROID_HOME`) and JDK 17 or later.

    ./gradlew assembleDebug     # app/build/outputs/apk/debug/
    ./compile_apk_release.sh    # signed release APK, creates a local keystore if none

## Other versions

- [Zettelium Desktop](https://github.com/luginf/zettelium-desktop) (Linux, Windows)
- [Zettelium Web](https://github.com/luginf/zettelium-web) (in the browser, [try it online](https://luginf.github.io/zettelium-web/zettelium.html))
- [Zettelium Plugins](https://github.com/luginf/zettelium-plugins) (JavaScript plugins for all versions)

The design notes (`CLAUDE.md`, `PLAN.md`, `HISTORY.md`) are in French.

## License

2-clause BSD, see `LICENSE`.
