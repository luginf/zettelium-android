#!/usr/bin/env bash
# Installe l'APK sur un appareil Android connecté en USB (adb install).
#
# Usage : ./install_apk.sh [chemin_apk]
#   Sans argument : zettelium-release-signed.apk (voir compile_apk_release.sh) si
#   présent, sinon le dernier APK debug (./gradlew assembleDebug).
#
# Prérequis côté téléphone : débogage USB activé (Réglages > Options développeur) ET
# ce poste autorisé (popup "Autoriser le débogage USB ?" au premier branchement, ou
# après un changement de clé adb) — sans ça `adb devices` affiche "unauthorized" et
# l'installation échoue (le script le détecte et l'indique).

set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"

# --- Localise adb ($PATH, sinon SDK via local.properties/$ANDROID_HOME) ---
ADB="$(command -v adb || true)"
if [ -z "$ADB" ]; then
    SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
    if [ -f local.properties ]; then
        PROP_SDK_DIR="$(sed -n 's/^sdk.dir=//p' local.properties)"
        [ -n "$PROP_SDK_DIR" ] && SDK_DIR="$PROP_SDK_DIR"
    fi
    if [ -n "${SDK_DIR:-}" ] && [ -x "$SDK_DIR/platform-tools/adb" ]; then
        ADB="$SDK_DIR/platform-tools/adb"
    fi
fi
if [ -z "$ADB" ]; then
    echo "adb introuvable (ni dans \$PATH, ni sous le SDK Android)." >&2
    exit 1
fi

# --- Détermine l'APK à installer ---
APK="${1:-}"
if [ -z "$APK" ]; then
    if [ -f "zettelium-release-signed.apk" ]; then
        APK="zettelium-release-signed.apk"
    else
        APK="$(find app/build/outputs/apk/debug -name '*.apk' 2>/dev/null | sort -V | tail -1)"
        if [ -z "$APK" ]; then
            echo "Aucun APK trouvé. Compile d'abord : ./gradlew assembleDebug (ou ./compile_apk_release.sh)." >&2
            exit 1
        fi
        echo "Aucun zettelium-release-signed.apk — utilisation du build debug : $APK"
    fi
fi
if [ ! -f "$APK" ]; then
    echo "APK introuvable : $APK" >&2
    exit 1
fi

# --- Vérifie qu'un appareil est prêt (adb devices : "<serial>\t<state>" par ligne) ---
DEVICE_STATE="$("$ADB" devices | awk 'NR>1 && $1!="" {print $2; exit}')"
if [ "$DEVICE_STATE" = "unauthorized" ]; then
    echo "Appareil détecté mais NON autorisé — accepte la popup \"Autoriser le débogage USB ?\" sur le téléphone, puis relance ce script." >&2
    exit 1
fi
if [ -z "$DEVICE_STATE" ]; then
    echo "Aucun appareil détecté par adb — vérifie le câble USB et que le débogage USB est activé (Réglages > Options développeur)." >&2
    exit 1
fi

echo "Installation de $APK sur l'appareil ($DEVICE_STATE)..."
"$ADB" install -r "$APK"
