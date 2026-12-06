# Runs inside the agent's own Linux prefix (BuildShell). Tokens @SRC@ @NAME@ @TASKS@ are replaced by the app.
SRC='@SRC@'
NAME='@NAME@'
DST="$HOME/agent_builds/$NAME"

cd "$SRC" || { echo "project folder not found: $SRC"; exit 2; }
[ -f gradlew ] || { echo "gradlew not found in $SRC"; exit 3; }

echo "[sync] $SRC -> $DST"
mkdir -p "$DST"
# Drop old sources (so deleted files disappear) but keep build caches for speed.
find "$DST" -maxdepth 3 -type d -name src -prune -exec rm -rf {} + 2>/dev/null
tar --exclude=./build --exclude=./app/build --exclude=./.gradle --exclude=./.git \
    --exclude=./local.properties -cf - . | tar -xf - -C "$DST" || { echo "sync failed"; exit 4; }
rm -f "$DST/local.properties"

# If the requested compileSdk platform is not installed, use the newest installed one.
BG="$DST/app/build.gradle.kts"
if [ -f "$BG" ] && [ -n "$ANDROID_HOME" ]; then
  N=$(grep -oE 'compileSdk *= *[0-9]+' "$BG" | grep -oE '[0-9]+$' | head -1)
  if [ -n "$N" ] && [ ! -d "$ANDROID_HOME/platforms/android-$N" ]; then
    M=$(ls "$ANDROID_HOME/platforms" 2>/dev/null | grep -E '^android-[0-9]+$' | sed 's/android-//' | sort -n | tail -1)
    if [ -n "$M" ]; then
      sed -i -E "s/(compileSdk *= *)$N/\1$M/" "$BG"
      echo "[note] compileSdk $N -> $M for this build (platform android-$N is not installed in the agent SDK)"
    fi
  fi
fi

cd "$DST" || exit 5
MARK=$(mktemp)
echo "[build] sh ./gradlew @TASKS@"
sh ./gradlew @TASKS@ --console=plain
RC=$?

if [ $RC -eq 0 ] && [ -d "$DST/app/build/outputs/apk" ]; then
  mkdir -p "$SRC/app/build/outputs/apk"
  ( cd "$DST/app/build/outputs/apk" && find . -name '*.apk' -newer "$MARK" -exec cp --parents {} "$SRC/app/build/outputs/apk/" \; )
  echo "[done] APK copied back to $SRC/app/build/outputs/apk"
fi
rm -f "$MARK"
exit $RC
