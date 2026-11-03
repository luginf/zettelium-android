#!/usr/bin/env bash
# Compilation + signature d'un APK release, sans Android Studio.
#
# Pas de signingConfig de prod dans le projet (voir CLAUDE.md, round 10) —
# signature locale avec un keystore "debug-like" généré une fois par ce script
# (zettelium.jks, à la racine du projet). Ce n'est PAS une clé de production :
# pour publier sur le Play Store, il faudra une vraie clé de release gérée
# séparément (Play App Signing), pas celle-ci.
#
# Usage : ./compile_apk_release.sh
# Sortie : zettelium-release-signed.apk (à la racine du projet)
#
# Autres commandes utiles :
#   ./gradlew assembleDebug   # → app/build/outputs/apk/debug/zettelium-debug.apk
#   ./gradlew installDebug    # compile + installe via adb (appareil connecté)
#   ./gradlew bundleRelease   # génère un .aab (Play Store) au lieu d'un .apk
#   ./install_apk.sh          # installe l'APK déjà compilé (release signé si présent,
#                             # sinon debug) sur un appareil branché en USB

set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"

KEYSTORE="zettelium.jks"
KEY_ALIAS="zettelium"
KEYSTORE_PASS="zettelium123"
UNSIGNED_APK="app/build/outputs/apk/release/zettelium-release.apk"
ALIGNED_APK="zettelium-release-aligned.apk"
SIGNED_APK="zettelium-release-signed.apk"

# --- Localise le SDK Android (local.properties, sinon $ANDROID_HOME/$ANDROID_SDK_ROOT) ---
SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -f local.properties ]; then
    PROP_SDK_DIR="$(sed -n 's/^sdk.dir=//p' local.properties)"
    [ -n "$PROP_SDK_DIR" ] && SDK_DIR="$PROP_SDK_DIR"
fi
if [ -z "$SDK_DIR" ] || [ ! -d "$SDK_DIR" ]; then
    echo "Impossible de localiser le SDK Android (ni local.properties, ni \$ANDROID_HOME)." >&2
    exit 1
fi

# --- build-tools le plus récent disponible ---
BUILD_TOOLS_DIR="$(find "$SDK_DIR/build-tools" -maxdepth 1 -mindepth 1 -type d | sort -V | tail -1)"
APKSIGNER="$BUILD_TOOLS_DIR/apksigner"
ZIPALIGN="$BUILD_TOOLS_DIR/zipalign"
if [ ! -x "$APKSIGNER" ] || [ ! -x "$ZIPALIGN" ]; then
    echo "apksigner/zipalign introuvables sous $BUILD_TOOLS_DIR." >&2
    exit 1
fi

# --- Génère le keystore local une seule fois, si absent ---
if [ ! -f "$KEYSTORE" ]; then
    echo "Aucun $KEYSTORE — génération d'un nouveau keystore local (dev uniquement)."
    keytool -genkeypair -v -keystore "$KEYSTORE" -keyalg RSA -keysize 2048 \
        -validity 10000 -alias "$KEY_ALIAS" \
        -storepass "$KEYSTORE_PASS" -keypass "$KEYSTORE_PASS" \
        -dname "CN=Zettelium, OU=Dev, O=Zettelium, L=, ST=, C=FR"
fi

./gradlew assembleRelease

"$ZIPALIGN" -f -p 4 "$UNSIGNED_APK" "$ALIGNED_APK"

"$APKSIGNER" sign \
    --ks "$KEYSTORE" \
    --ks-pass "pass:$KEYSTORE_PASS" \
    --key-pass "pass:$KEYSTORE_PASS" \
    --ks-key-alias "$KEY_ALIAS" \
    --out "$SIGNED_APK" \
    "$ALIGNED_APK"
rm -f "$ALIGNED_APK"

"$APKSIGNER" verify "$SIGNED_APK"

printf "\n=>\n\n%s\n\n" "$SIGNED_APK"
