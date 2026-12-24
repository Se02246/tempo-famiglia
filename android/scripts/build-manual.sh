#!/usr/bin/env bash
# Build manuale APK Tempo Famiglia senza daemon Gradle
# (richiesto in sandbox dove Gradle fallisce con DaemonInitialConnectException).
# Mantiene ~/workspace/toolchain/ in sola lettura; tutti i file temporanei stanno in android/build-manual/.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
APP_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
REPO_ROOT="$(cd "$APP_ROOT/.." && pwd)"
TC="$HOME/workspace/toolchain"
if [ -d "$TC/android-sdk/build-tools/36.0.0" ]; then
  BT="$TC/android-sdk/build-tools/36.0.0"
else
  BT="$TC/android-sdk/build-tools/35.0.0"
fi
ANDROID_JAR="$TC/android-sdk/platforms/android-36/android.jar"
if [ ! -f "$ANDROID_JAR" ]; then
  echo "ERRORE: Android SDK Platform 36 mancante ($ANDROID_JAR). Impossibile compilare APK targetSdk 36 localmente." >&2
  exit 1
fi
export JAVA_HOME="$TC/jdk"
export PATH="$JAVA_HOME/bin:$PATH"

B="$APP_ROOT/build-manual"
DIST_APK="$REPO_ROOT/dist/tempo-famiglia-v1.12-debug.apk"
PKG_NAME="it.mereu.tempofamiglia"

rm -rf "$B"
mkdir -p "$B"/{aar,flats,gen,rclasses,classes,dex} "$REPO_ROOT/dist"

echo "== 1. Estrazione AAR da toolchain/deps/lib =="
PKGS=""
for aar in "$TC"/deps/lib/*.aar; do
  name=$(basename "$aar" .aar)
  mkdir -p "$B/aar/$name"
  unzip -q -o "$aar" -d "$B/aar/$name"
  pkg=$(grep -o 'package="[^"]*"' "$B/aar/$name/AndroidManifest.xml" 2>/dev/null | head -1 | cut -d'"' -f2 || true)
  if [ -n "$pkg" ] && [ "$pkg" != "$PKG_NAME" ]; then
    PKGS="$PKGS:$pkg"
  fi
done
PKGS=${PKGS#:}

echo "== 2. aapt2 compile risorse =="
"$BT/aapt2" compile --dir "$APP_ROOT/app/src/main/res" -o "$B/flats/app.zip"
for d in "$B"/aar/*/res; do
  [ -d "$d" ] || continue
  name=$(basename "$(dirname "$d")")
  if [ -n "$(ls -A "$d" 2>/dev/null)" ]; then
    "$BT/aapt2" compile --dir "$d" -o "$B/flats/$name.zip" 2>/dev/null || echo "  (risorsa $name saltata)"
  fi
done

echo "== 3. Preparazione manifest di build =="
python3 - "$APP_ROOT/app/src/main/AndroidManifest.xml" "$B/AndroidManifest.xml" "$PKG_NAME" <<'EOF'
import sys
src = open(sys.argv[1], encoding="utf-8").read()
pkg = sys.argv[3]

# Inserisce package e uses-sdk
src = src.replace(
    'xmlns:tools="http://schemas.android.com/tools">',
    f'xmlns:tools="http://schemas.android.com/tools"\n    package="{pkg}">\n    <uses-sdk android:minSdkVersion="29" android:targetSdkVersion="36" />',
    1
)
src = src.replace('<application', '<application android:extractNativeLibs="true"', 1)

provider = f'''
        <provider
            android:name="androidx.startup.InitializationProvider"
            android:authorities="{pkg}.androidx-startup"
            android:exported="false">
            <meta-data
                android:name="androidx.lifecycle.ProcessLifecycleInitializer"
                android:value="androidx.startup" />
        </provider>
    </application>'''
src = src.replace('</application>', provider, 1)
open(sys.argv[2], "w", encoding="utf-8").write(src)
EOF

echo "== 4. aapt2 link =="
"$BT/aapt2" link -I "$ANDROID_JAR" --manifest "$B/AndroidManifest.xml" \
  --java "$B/gen" --extra-packages "$PKGS" --auto-add-overlay \
  --min-sdk-version 29 --target-sdk-version 36 \
  --version-code 13 --version-name 1.12 \
  -o "$B/unsigned.apk" "$B"/flats/*.zip

echo "== 5. javac R.java =="
find "$B/gen" -name '*.java' > "$B/r-sources.txt"
javac -cp "$ANDROID_JAR" -d "$B/rclasses" @"$B/r-sources.txt"

echo "== 6. Costruzione classpath =="
CP="$ANDROID_JAR:$B/rclasses"
for j in "$TC"/deps/lib/*.jar; do
  case "$j" in *compose-compiler-plugin*|*compiler-embeddable*) continue;; esac
  CP="$CP:$j"
done
for d in "$B"/aar/*; do
  [ -f "$d/classes.jar" ] && CP="$CP:$d/classes.jar"
  for j in "$d"/libs/*.jar; do [ -f "$j" ] && CP="$CP:$j"; done
done

echo "== 7. kotlinc (Kotlin 2.0.21 + Compose Compiler) =="
mapfile -t KT_FILES < <(find "$APP_ROOT/app/src/main/java" -name '*.kt' | sort)
echo "File Kotlin da compilare: ${#KT_FILES[@]}"
L="$TC/deps/lib"
K="$TC/kotlinc/lib"
java -Xmx2048m -cp "$L/kotlin-compiler-embeddable-2.0.21.jar:$L/kotlin-stdlib-2.0.21.jar:$L/annotations-13.0.jar:$L/kotlinx-coroutines-core-jvm-1.7.3.jar:$K/trove4j.jar" \
  org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect \
  -cp "$CP" -jvm-target 17 -Xplugin="$K/compose-compiler.jar" \
  -d "$B/classes" "${KT_FILES[@]}"

echo "== 8. d8 dex =="
(cd "$B/classes" && jar cf "$B/app-classes.jar" .)
(cd "$B/rclasses" && jar cf "$B/r-classes.jar" .)
DEXIN=("$B/app-classes.jar" "$B/r-classes.jar")
for j in "$TC"/deps/lib/*.jar; do
  case "$j" in *compose-compiler-plugin*|*compiler-embeddable*|*annotations-13*) continue;; esac
  DEXIN+=("$j")
done
for d in "$B"/aar/*; do
  [ -f "$d/classes.jar" ] && DEXIN+=("$d/classes.jar")
  for j in "$d"/libs/*.jar; do [ -f "$j" ] && DEXIN+=("$j"); done
done
"$BT/d8" --release --min-api 29 --lib "$ANDROID_JAR" --output "$B/dex" "${DEXIN[@]}"
ls -lh "$B/dex"

echo "== 9. Packaging runtime (dex + META-INF/services + lib + assets) =="
cp "$B/unsigned.apk" "$B/app.apk"
(cd "$B/dex" && zip -q "$B/app.apk" *.dex)

mkdir -p "$B/pkg/META-INF/services" "$B/pkg/lib" "$B/pkg/assets"
for j in "$TC"/deps/lib/*.jar; do
  case "$j" in *compose-compiler-plugin*|*compiler-embeddable*|*annotations-13*) continue;; esac
  for svc in $(unzip -Z1 "$j" 'META-INF/services/*' 2>/dev/null | grep -v '/$' || true); do
    unzip -p "$j" "$svc" >> "$B/pkg/$svc"
    echo "" >> "$B/pkg/$svc"
  done
done
for d in "$B"/aar/*; do
  if [ -d "$d/jni" ]; then cp -r "$d/jni/." "$B/pkg/lib/"; fi
  if [ -d "$d/assets" ]; then cp -r "$d/assets/." "$B/pkg/assets/"; fi
  for j in "$d"/libs/*.jar; do
    [ -f "$j" ] || continue
    for svc in $(unzip -Z1 "$j" 'META-INF/services/*' 2>/dev/null | grep -v '/$' || true); do
      unzip -p "$j" "$svc" >> "$B/pkg/$svc"
      echo "" >> "$B/pkg/$svc"
    done
  done
done
echo "Servizi/asset/lib impacchettati:"
find "$B/pkg" -type f | sort
(cd "$B/pkg" && zip -q -r "$B/app.apk" META-INF assets && zip -q -0 -r "$B/app.apk" lib)

echo "== 10. zipalign + apksigner (debug keystore in sola lettura) =="
"$BT/zipalign" -f -p 4 "$B/app.apk" "$B/app-aligned.apk"
"$BT/apksigner" sign --ks "$TC/debug.keystore" --ks-pass pass:android --key-pass pass:android \
  --out "$DIST_APK" "$B/app-aligned.apk"

"$BT/apksigner" verify --verbose "$DIST_APK"
ls -lh "$DIST_APK"
echo "BUILD_MANUAL_OK"
