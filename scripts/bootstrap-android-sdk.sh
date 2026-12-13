#!/usr/bin/env bash
# Installs the Android SDK into .android-sdk/ inside the repository and points
# local.properties at it. Nothing is written outside the repository.
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
sdk_root="$repo_root/.android-sdk"
tools_version="15641748"
platform="platforms;android-37.2"
build_tools="build-tools;37.0.0"

case "$(uname -s)" in
  Darwin) os="mac";   sha1="b62a5d8cf63ded173b47be867be4ee058ceda6df" ;;
  Linux)  os="linux"; sha1="63523a02a975a81102238566f2a16c057d52301e" ;;
  *) echo "Unsupported OS: $(uname -s)" >&2; exit 1 ;;
esac

sdkmanager="$sdk_root/cmdline-tools/latest/bin/sdkmanager"

if [[ ! -x "$sdkmanager" ]]; then
  archive="commandlinetools-$os-${tools_version}_latest.zip"
  tmp="$(mktemp -d)"
  trap 'rm -rf "$tmp"' EXIT
  echo "Downloading $archive"
  curl -fsSL "https://dl.google.com/android/repository/$archive" -o "$tmp/$archive"
  echo "$sha1  $tmp/$archive" | shasum -a 1 -c -
  unzip -q "$tmp/$archive" -d "$tmp"
  mkdir -p "$sdk_root/cmdline-tools"
  rm -rf "$sdk_root/cmdline-tools/latest"
  mv "$tmp/cmdline-tools" "$sdk_root/cmdline-tools/latest"
fi

yes | "$sdkmanager" --sdk_root="$sdk_root" --licenses > /dev/null || true
"$sdkmanager" --sdk_root="$sdk_root" "platform-tools" "$platform" "$build_tools"

printf 'sdk.dir=%s\n' "$sdk_root" > "$repo_root/local.properties"
echo "Android SDK ready in $sdk_root"
