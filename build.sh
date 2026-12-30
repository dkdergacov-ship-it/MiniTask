#!/data/data/com.termux/files/usr/bin/bash
# Сборка MiniTask в Termux:  pkg install openjdk-17 aapt d8 apksigner zip && bash build.sh
set -e
P="$(cd "$(dirname "$0")" && pwd)"
SRC="$P/src/com/minitask/app"

JAR="$PREFIX/share/aapt/android.jar"
[ -f "$JAR" ] || JAR="$(find "$HOME" "$PREFIX/share" -name android.jar 2>/dev/null | head -n 1)"
[ -f "$JAR" ] || { echo "Не найден android.jar"; exit 1; }
KEY="$(find "$HOME" -name minitask.keystore 2>/dev/null | head -n 1)"
[ -f "$KEY" ] || KEY="$(find "$HOME/storage/shared/" -name minitask.keystore 2>/dev/null | head -n 1)"
[ -f "$KEY" ] || { echo "Не найден minitask.keystore. Как создать свой ключ, написано в README."; exit 1; }

B="$P/build"
rm -rf "$B"
mkdir -p "$B/classes" "$B/dex"
echo "Компиляция..."
javac -encoding UTF-8 -source 8 -target 8 -classpath "$JAR" -d "$B/classes" "$SRC"/*.java
d8 --min-api 23 --lib "$JAR" --output "$B/dex" $(find "$B/classes" -name '*.class')
aapt package -f -M "$P/AndroidManifest.xml" -S "$P/res" -I "$JAR" -F "$B/unsigned.apk" \
  --min-sdk-version 23 --target-sdk-version 33 --version-code 23 --version-name 2.4
zip -j -q "$B/unsigned.apk" "$B/dex/classes.dex"
if command -v zipalign >/dev/null; then
  zipalign -f 4 "$B/unsigned.apk" "$B/aligned.apk"
else
  cp "$B/unsigned.apk" "$B/aligned.apk"
fi
echo "Подпись: введите пароль от keystore"
apksigner sign --ks "$KEY" --out "$B/MiniTask.apk" "$B/aligned.apk"
apksigner verify "$B/MiniTask.apk"
if [ -d "$HOME/storage/downloads" ]; then cp "$B/MiniTask.apk" "$HOME/storage/downloads/MiniTask.apk"; fi
echo "ГОТОВО: $B/MiniTask.apk"
