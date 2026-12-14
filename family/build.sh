#!/bin/bash
# Compile the family UI against the exact Cobalt Android ABI, keeping the published runtime intact.
set -euo pipefail
cd "$(dirname "$0")"
abi=${1:-arm}
mode=${2:-test}
case "$abi" in
    arm) digest=72a3527f520db3a1b414916ad96481244e451c41e272ae33344ae5e79abb37dd ;;
    arm64) digest=4e3df211abb243cb06b06ba3676fe62c3d5b59baa47c1a0050cb180b3493e539 ;;
    *) exit 2 ;;
esac
[[ "$mode" == test || "$mode" == release ]] || exit 2
sdk=${ANDROID_HOME:-$HOME/Library/Android/sdk}
export PATH="$sdk/build-tools/37.0.0:$PATH"
android="$sdk/platforms/android-36/android.jar"
mkdir -p tools dist build
obtain() {
    if [[ ! -f "$1" ]]; then curl -fLsS --retry 2 "$3" -o "$1.download"; mv "$1.download" "$1"; fi
    echo "$2  $1" | shasum -a256 -c -
}
obtain tools/apktool.jar dbf930b076c6b9be08d57c449cacefc3bdd6b71ebd59b3066fc0e1f5b14f9423 https://github.com/iBotPeaches/Apktool/releases/download/v3.0.3/apktool_3.0.3.jar
obtain "tools/cobalt-$abi.apk" "$digest" "https://github.com/reisxd/TizenTubeCobalt/releases/download/v2.0.3/cobalt-$abi.apk"
work="$PWD/build/$abi-$mode"
mkdir -p "$work"
temp=$(mktemp -d "$work/work.XXXXXXXX")
trap 'rm -rf "$temp"' EXIT
mkdir -p "$temp"/{api,classes,dex}
apktool() { java -jar tools/apktool.jar "$@" -p "$PWD/build/framework"; }
if [[ ! -f "$work/base/AndroidManifest.xml" ]]; then
    apktool d --no-src -o "$temp/base" "tools/cobalt-$abi.apk"
    mv "$temp/base" "$work/base"
fi
base="$work/base"
python3 configure.py "$base" "$mode"
python3 prepare.py
mkdir -p "$base/assets/abc"
cp -R assets/abc/. "$base/assets/abc/"
# Optional import from an earlier local install, never part of the tracked catalog.
python3 - "$base/assets/abc/rachel.json" <<'PYTHON'
import json, os, sys
from pathlib import Path
file = Path(sys.argv[1])
data = json.loads(file.read_text())
ids = {entry["videoId"] for entry in data["episodes"]}
selected = [v for v in os.environ.get("FAMILY_RECENT_IDS", "").split(",") if v in ids]
if selected:
    data["initialRecent"] = ",".join(dict.fromkeys(selected))
    file.write_text(json.dumps(data, ensure_ascii=False))
PYTHON
cp icons/banner-mdpi.png "$base/res/drawable/app_banner"
for dpi in hdpi xhdpi xxhdpi xxxhdpi; do
    cp "icons/banner-$dpi.png" "$base/res/drawable-$dpi/app_banner"
done
for dpi in mdpi hdpi xhdpi xxhdpi xxxhdpi; do
    cp "icons/$dpi.png" "$base/res/mipmap-$dpi/ic_app"
done
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$android" -d "$temp/api" $(find api -name '*.java')
javac -encoding UTF-8 --release 8 -cp "$android:$temp/api" -d "$temp/classes" src/dev/cobalt/app/*.java
jar cf "$temp/family.jar" -C "$temp/classes" .
jar cf "$temp/api.jar" -C "$temp/api" .
d8 --lib "$android" --classpath "$temp/api.jar" --min-api 24 --release --output "$temp/dex" "$temp/family.jar"
cp "$temp/dex/classes.dex" "$base/classes4.dex"
apktool b "$base" -o "$temp/base.apk"
zipalign -P 16 -f 4 "$temp/base.apk" "$temp/aligned.apk"
key="$HOME/.android/keystores/kidsenglish-release"
export FAMILY_SIGN_PASS=$(sed -n 's/^storePassword=//p' "$key.properties")
out="dist/FamilyTizenTube-$abi-$mode.apk"
apksigner sign --ks "$key.jks" --ks-key-alias kidsenglish --ks-pass env:FAMILY_SIGN_PASS --out "$out" "$temp/aligned.apk"
unset FAMILY_SIGN_PASS
apksigner verify "$out"
zipalign -c -P 16 4 "$out"
python3 verify.py "$out" "tools/cobalt-$abi.apk"
unzip -Z1 "$out" |grep '^classes4.dex$'
shasum -a 256 "$out"
