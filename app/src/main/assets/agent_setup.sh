# One-time toolchain setup, run by the setup_build_env tool inside the agent's own Linux prefix.
# Needs: java, curl, unzip (baked into the bootstrap) and internet. Safe to re-run.
set -u
SDK="$HOME/android-sdk"
CMDLINE_URL="https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"
PLATFORMS="platforms;android-36"
BUILD_TOOLS="build-tools;36.0.0"

echo "[check] java"
command -v java >/dev/null || { echo "java not found in the bootstrap. Rebuild it with openjdk-17 (see BOOTSTRAP.md)."; exit 10; }
java -version 2>&1 | head -1
for t in curl unzip; do command -v $t >/dev/null || { echo "$t missing in bootstrap"; exit 11; }; done

mkdir -p "$SDK/cmdline-tools" "$HOME/.gradle"
if [ ! -x "$SDK/cmdline-tools/latest/bin/sdkmanager" ]; then
  echo "[sdk] downloading command-line tools"
  curl -fL --retry 3 -o "$TMPDIR/cmdline.zip" "$CMDLINE_URL" || { echo "download failed"; exit 12; }
  rm -rf "$SDK/cmdline-tools/latest" "$SDK/cmdline-tools/cmdline-tools"
  unzip -q -o "$TMPDIR/cmdline.zip" -d "$SDK/cmdline-tools" || exit 13
  mv "$SDK/cmdline-tools/cmdline-tools" "$SDK/cmdline-tools/latest" || exit 14
  rm -f "$TMPDIR/cmdline.zip"
fi
# sdkmanager is a plain shell script with a /usr/bin/env shebang: always call it through sh.
SM="sh $SDK/cmdline-tools/latest/bin/sdkmanager --sdk_root=$SDK"

echo "[sdk] accepting licenses"
yes | $SM --licenses >/dev/null 2>&1
echo "[sdk] installing $PLATFORMS and $BUILD_TOOLS (about 1 GB, please wait)"
$SM "$PLATFORMS" "$BUILD_TOOLS" || { echo "sdkmanager failed"; exit 15; }

# Google's build-tools ship x86-64 binaries that cannot run on the phone. Gradle needs a native aapt2
# for this CPU: the bootstrap has one, so point AGP at it for every project.
G="$HOME/.gradle/gradle.properties"
touch "$G"
grep -q '^android.aapt2FromMavenOverride' "$G" || echo "android.aapt2FromMavenOverride=$PREFIX/bin/aapt2" >> "$G"
grep -q '^org.gradle.jvmargs' "$G" || echo "org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8" >> "$G"
[ -x "$PREFIX/bin/aapt2" ] || echo "[warn] $PREFIX/bin/aapt2 is missing: add 'aapt2' to the bootstrap packages."

touch "$HOME/.agent_ready"
echo "[done] build environment ready"
