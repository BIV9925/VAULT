#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"

SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/opt/android-sdk}}"
ANDROID_JAR="${ANDROID_JAR:-$SDK_ROOT/platforms/android-36/android.jar}"
BUILD_TOOLS="${BUILD_TOOLS:-$SDK_ROOT/build-tools/36.0.0}"

# AAPT from Debian 13 is too old for modern android.jar resource tables.
# Prefer the newer native ARM64 AOSP AAPT2; never fall back to obsolete Debian AAPT1/AAPT2.
AAPT2="${AAPT2:-}"
if [[ -z "$AAPT2" ]]; then
  for candidate in \
    "/usr/local/bin/aapt2-arm64-v8a" \
    "$(command -v aapt2 2>/dev/null || true)" \
    "${PREFIX:-/nonexistent}/bin/aapt2" \
    "/data/data/com.termux/files/usr/bin/aapt2" \
    "$BUILD_TOOLS/aapt2"; do
    if [[ -n "$candidate" && -x "$candidate" ]]; then AAPT2="$candidate"; break; fi
  done
fi

# Keystore passwords: default to the Android debug-key convention, override with KS_PASS / KEY_PASS if you changed them.
KS_PASS="${KS_PASS:-android}"
KEY_PASS="${KEY_PASS:-$KS_PASS}"

for tool in javac zip; do
  if ! command -v "$tool" >/dev/null 2>&1; then
    echo "Missing required tool: $tool  (install with: apt install -y default-jdk-headless zip)" >&2
    exit 1
  fi
done

D8="$BUILD_TOOLS/d8"
ZIPALIGN="$BUILD_TOOLS/zipalign"
APKSIGNER="$BUILD_TOOLS/apksigner"

for f in "$ANDROID_JAR" "$D8" "$ZIPALIGN" "$APKSIGNER"; do
  if [[ ! -f "$f" ]]; then echo "Missing required SDK file: $f" >&2; exit 1; fi
done
if [[ -z "$AAPT2" || ! -x "$AAPT2" ]]; then
  cat >&2 <<'MSG'
ERROR: AAPT2 for ARM64 was not found.
The Debian /usr/bin/aapt is an obsolete AAPT1 and cannot read the Android 36
resource table. Do not point AAPT2 to /usr/bin/aapt.

Install the newer ARM64 AOSP AAPT2 inside Debian:
  wget -O /usr/local/bin/aapt2-arm64-v8a https://github.com/Commit451/android-arm-build-tools/releases/download/platform-tools-37.0.0/aapt2
  chmod +x /usr/local/bin/aapt2-arm64-v8a

Then build with:
  AAPT2=/usr/local/bin/aapt2-arm64-v8a bash build.sh
MSG
  exit 1
fi

if ! "$AAPT2" version >/dev/null 2>&1; then
  echo "AAPT2 was found but cannot run from this Debian environment: $AAPT2" >&2
  echo "Check its ARM64/glibc runtime dependencies, then retry." >&2
  exit 1
fi

# Fail early if this AAPT2 build cannot parse the selected Android platform.
if ! "$AAPT2" dump resources "$ANDROID_JAR" >/dev/null 2>&1; then
  cat >&2 <<'MSG'
ERROR: This AAPT2 binary cannot read the selected Android platform android.jar.
The older Debian AAPT2 and some AAPT2 2.19 builds reject Android 36 resource tables.
Install the newer ARM64 AOSP AAPT2 binary and retry:
  wget -O /usr/local/bin/aapt2-arm64-v8a https://github.com/Commit451/android-arm-build-tools/releases/download/platform-tools-37.0.0/aapt2
  chmod +x /usr/local/bin/aapt2-arm64-v8a
  AAPT2=/usr/local/bin/aapt2-arm64-v8a bash build.sh
MSG
  exit 1
fi

mkdir -p libs build/gen build/classes build/dex build/apk dist
BC="libs/bcprov-jdk18on-1.80.jar"
# Official Maven Central jar (SHA-256). Any other copy (e.g. a Debian repack) is refused.
BC_SHA256="e8ad209f8c58d291a37ca9750e9e9fac60596956c983e49dd8282381dd8b3249"
if [[ ! -f "$BC" ]]; then
  echo "Downloading pinned Bouncy Castle dependency..."
  if command -v curl >/dev/null 2>&1; then
    curl -fL "https://repo1.maven.org/maven2/org/bouncycastle/bcprov-jdk18on/1.80/bcprov-jdk18on-1.80.jar" -o "$BC"
  elif command -v wget >/dev/null 2>&1; then
    wget -O "$BC" "https://repo1.maven.org/maven2/org/bouncycastle/bcprov-jdk18on/1.80/bcprov-jdk18on-1.80.jar"
  else
    echo "Install curl or wget, or place $BC manually." >&2; exit 1
  fi
fi

if [[ "$(sha256sum "$BC" | cut -d' ' -f1)" != "$BC_SHA256" ]]; then
  echo "ERROR: $BC is not the official Bouncy Castle 1.80 jar from Maven Central." >&2
  echo "Delete it and run build.sh again; the official jar is downloaded automatically." >&2
  exit 1
fi

VERSION="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' app/src/main/AndroidManifest.xml | head -n1)"
OUT_APK="dist/Vault-${VERSION}.apk"

rm -rf build/gen/* build/classes/* build/dex/* build/apk/*
rm -f build/compiled-res.zip build/resources.ap_

# AAPT2 compiles XML/drawables first, then links them against the Android platform.
"$AAPT2" compile --dir app/src/main/res -o build/compiled-res.zip
"$AAPT2" link -o build/resources.ap_ \
  -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml \
  --java build/gen \
  --min-sdk-version 26 \
  --target-sdk-version 35 \
  build/compiled-res.zip

find app/src/main/java build/gen -name '*.java' -print > build/sources.txt
# Compile against the host JDK so javac can resolve LambdaMetafactory for Java lambdas.
# Android APIs and Bouncy Castle remain on the compile classpath; D8 performs Android desugaring.
javac -Xlint:-options -encoding UTF-8 -source 8 -target 8 \
  -classpath "$ANDROID_JAR:$BC" -d build/classes @build/sources.txt

find build/classes -name '*.class' -print > build/class_files.txt
mapfile -t CLASS_FILES < build/class_files.txt
"$D8" --min-api 26 --lib "$ANDROID_JAR" --output build/dex \
  "${CLASS_FILES[@]}" "$BC"

cp build/resources.ap_ build/apk/Vault-unsigned.apk
(
  cd build/dex
  # Include every DEX shard (D8 may emit classes2.dex, classes3.dex, etc.).
  zip -q -r ../apk/Vault-unsigned.apk ./*.dex
)

# The signing keystore is never stored in the repository. Default location: build/vault-debug.keystore
# (build/ is ignored by git), or point VAULT_KEYSTORE to it.
KEYSTORE="${VAULT_KEYSTORE:-build/vault-debug.keystore}"
if [[ ! -f "$KEYSTORE" ]]; then
  echo "ERROR: Vault signing keystore not found: $KEYSTORE" >&2
  echo "Copy your existing vault-debug.keystore there, or set VAULT_KEYSTORE=/path/to/it (see BUILD.md)." >&2
  echo "A new key is NOT generated automatically because it would prevent updating the installed app." >&2
  exit 1
fi

"$ZIPALIGN" -f 4 build/apk/Vault-unsigned.apk build/apk/Vault-aligned.apk
"$ZIPALIGN" -c -v 4 build/apk/Vault-aligned.apk
"$APKSIGNER" sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KEY_PASS" \
  --out "$OUT_APK" build/apk/Vault-aligned.apk
"$APKSIGNER" verify --verbose "$OUT_APK"

echo
echo "Build complete: $ROOT/$OUT_APK"
