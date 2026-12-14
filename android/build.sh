#!/usr/bin/env bash
# 无 Gradle 构建：aapt2 -> javac -> d8 -> zipalign -> apksigner
# 环境变量：
#   UPDATE_REPO=owner/repo      更新源仓库（默认读 update-repo.txt）
#   KEYSTORE_PATH/PASS/ALIAS    签名证书（默认 ./keystore.jks / zombiesiege / game）
set -euo pipefail
cd "$(dirname "$0")"

# ---- 工具链 ----
if [ -z "${JAVA_HOME:-}" ] || [ ! -x "$JAVA_HOME/bin/javac" ]; then
  JB=$(command -v javac || true)
  [ -n "$JB" ] && JAVA_HOME=$(dirname "$(dirname "$(readlink -f "$JB")")")
fi
if [ -z "${JAVA_HOME:-}" ] || [ ! -x "$JAVA_HOME/bin/javac" ]; then
  for cand in /usr/lib/jvm/java-17-openjdk-arm64 /usr/lib/jvm/java-17-openjdk-amd64; do
    if [ -x "$cand/bin/javac" ]; then JAVA_HOME=$cand; break; fi
  done
fi
[ -x "${JAVA_HOME:-/nonexistent}/bin/javac" ] || { echo "找不到 JDK 17" >&2; exit 1; }

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
BT="${BUILD_TOOLS:-$SDK/build-tools/34.0.0}"
PLAT="${ANDROID_PLATFORM:-$SDK/platforms/android-34/android.jar}"
[ -x "$BT/aapt2" ] || { echo "找不到 build-tools: $BT" >&2; exit 1; }
[ -f "$PLAT" ] || { echo "找不到 android.jar: $PLAT" >&2; exit 1; }

# 官方 aapt2/zipalign 只有 x86-64 版；arm64 主机用 qemu 跑
QEMU=""
if [ "$(uname -m)" != "x86_64" ] && [ -x /usr/bin/qemu-x86_64-static ]; then
  QEMU=/usr/bin/qemu-x86_64-static
  export QEMU_LD_PREFIX="${QEMU_LD_PREFIX:-/tmp/x86debs/root}"
fi
run_tool() { if [ -n "$QEMU" ]; then "$QEMU" "$@"; else "$@"; fi; }

# ---- 版本 + 更新源 ----
VC=$(sed -n 's/^versionCode=//p' app/version.properties | tr -d '[:space:]')
VN=$(sed -n 's/^versionName=//p' app/version.properties | tr -d '[:space:]')
REPO="${UPDATE_REPO:-}"
if [ -z "$REPO" ] && [ -f update-repo.txt ]; then
  REPO=$(grep -vE '^[[:space:]]*(#|$)' update-repo.txt | head -n1 | tr -d '[:space:]' || true)
fi
echo "版本 v$VN ($VC)，更新源: ${REPO:-未配置}"

KS="${KEYSTORE_PATH:-keystore.jks}"
KSPASS="${KEYSTORE_PASS:-zombiesiege}"
KEYALIAS="${KEY_ALIAS:-game}"
KEYPASS="${KEY_PASS:-$KSPASS}"

OUT=build
rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/gensrc/com/dsh/zombiesiege" "$OUT/classes" "$OUT/dex"

cat > "$OUT/gensrc/com/dsh/zombiesiege/UpdateConfig.java" <<JAVA
package com.dsh.zombiesiege;

/** 构建时自动生成，来源：update-repo.txt 或 UPDATE_REPO 环境变量。 */
public final class UpdateConfig {
    public static final String REPO = "$REPO";
    private UpdateConfig() {}
}
JAVA

echo "-- aapt2"
run_tool "$BT/aapt2" compile --dir app/res -o "$OUT/res.zip"
run_tool "$BT/aapt2" link -o "$OUT/base.apk" \
  -I "$PLAT" \
  --manifest app/AndroidManifest.xml \
  --java "$OUT/gen" \
  --min-sdk-version 23 --target-sdk-version 34 \
  --replace-version --version-code "$VC" --version-name "$VN" \
  "$OUT/res.zip"

echo "-- javac"
find app/src "$OUT/gen" "$OUT/gensrc" -name '*.java' > "$OUT/sources.txt"
"$JAVA_HOME/bin/javac" -source 17 -target 17 -nowarn -encoding UTF-8 \
  -classpath "$PLAT" \
  -d "$OUT/classes" @"$OUT/sources.txt"

echo "-- d8"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$JAVA_HOME/bin/java" -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 \
  --release --min-api 23 --lib "$PLAT" --output "$OUT/dex" @"$OUT/classes.txt"

echo "-- package"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q -X "../unsigned.apk" classes.dex)

echo "-- align + sign"
run_tool "$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
if [ ! -f "$KS" ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KS" -storepass "$KSPASS" \
    -keypass "$KEYPASS" -alias "$KEYALIAS" -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Zombie Siege, O=DSH, C=CN" >/dev/null 2>&1
fi
"$JAVA_HOME/bin/java" -jar "$BT/lib/apksigner.jar" sign \
  --ks "$KS" --ks-pass "pass:$KSPASS" --key-pass "pass:$KEYPASS" --ks-key-alias "$KEYALIAS" \
  --out "$OUT/zombie-siege.apk" "$OUT/aligned.apk"
"$JAVA_HOME/bin/java" -jar "$BT/lib/apksigner.jar" verify --print-certs "$OUT/zombie-siege.apk" | head -2
ls -lh "$OUT/zombie-siege.apk"
