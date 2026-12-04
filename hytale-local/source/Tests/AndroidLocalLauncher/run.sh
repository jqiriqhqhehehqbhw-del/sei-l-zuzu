#!/bin/sh
set -eu
root="$(cd "$(dirname "$0")/../.." && pwd)"
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
javac --release 11 -d "$out" "$root/Sources/Hyprism.Android/Java/org/hyprism/launcher/WindowsFiles.java" "$root/Tests/AndroidLocalLauncher/WindowsFilesTest.java"
java -cp "$out" org.hyprism.launcher.WindowsFilesTest
