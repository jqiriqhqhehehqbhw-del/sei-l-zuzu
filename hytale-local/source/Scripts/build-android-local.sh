#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
set -eu
root="$(cd "$(dirname "$0")/.." && pwd)"
: "${ANDROID_HOME:?Set ANDROID_HOME}"
: "${JAVA_HOME:?Set JAVA_HOME}"
mkdir -p "$HOME/.android"
if [ ! -f "$HOME/.android/debug.keystore" ]; then
    "$JAVA_HOME/bin/keytool" -genkeypair -noprompt -keystore "$HOME/.android/debug.keystore" -storepass android -keypass android -alias androiddebugkey -dname 'CN=Android Debug,O=Android,C=US' -keyalg RSA -keysize 2048 -validity 10000
fi
sh "$root/Tests/AndroidLocalLauncher/run.sh"
loader="$root/Sources/Hyprism.MachOLoader"
sh "$loader/deps.sh"
sh "$loader/build.sh"
sh "$loader/server/fetch-jdk.sh" "$JAVA_HOME"
sh "$loader/server/build-natives.sh"
sh "$loader/android/build-bundle.sh"
dotnet publish "$root/Sources/Hyprism.Android/Hyprism.Android.csproj" -c Release -p:AndroidSdkDirectory="$ANDROID_HOME" -p:JavaSdkDirectory="$JAVA_HOME"
find "$root/Sources/Hyprism.Android/bin/Release" -name '*Signed.apk' -print
