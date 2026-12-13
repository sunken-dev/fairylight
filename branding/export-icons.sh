#!/usr/bin/env bash
# Exports every app image from the original logo (logo.svg in the repository root), so the
# app icon, themed icon, splash screen and in-app logo always match it. Needs Nix; nothing is
# installed permanently (nix run).
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
res="$root/app/src/main/res"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

magick() { nix run nixpkgs#imagemagick -- "$@"; }
rsvg() { nix run nixpkgs#librsvg -- "$@"; }

# Render large, then crop to the visible artwork (alpha of at least 50 %).
rsvg -w 2508 -h 2508 "$root/logo.svg" -o "$tmp/full.png"
bbox="$(magick "$tmp/full.png" -alpha extract -threshold 50% -format '%@' info:)"
magick "$tmp/full.png" -crop "$bbox" +repage "$tmp/art.png"
dims="$(magick "$tmp/art.png" -format '%w %h' info:)"
w="${dims% *}"
h="${dims#* }"

# In-app logo (welcome screen).
mkdir -p "$res/drawable-nodpi"
magick "$tmp/art.png" -resize 768x768 "$res/drawable-nodpi/ic_logo.png"

# Adaptive icon layers: 108 dp canvas; the artwork's diagonal stays inside the 66 dp safe circle.
for density in mdpi:1 hdpi:1.5 xhdpi:2 xxhdpi:3 xxxhdpi:4; do
  name="${density%%:*}"
  factor="${density##*:}"
  canvas="$(awk "BEGIN { printf \"%d\", 108 * $factor + 0.5 }")"
  size="$(awk "BEGIN { d = sqrt($w * $w + $h * $h); s = 66 * $factor / d; printf \"%dx%d\", $w * s, $h * s }")"
  dir="$res/drawable-$name"
  mkdir -p "$dir"
  magick "$tmp/art.png" -resize "$size" -gravity center -background none -extent "${canvas}x${canvas}" "$dir/ic_launcher_foreground.png"
  # Themed icon and notification icon: one colour, the logo's shape only.
  magick "$dir/ic_launcher_foreground.png" -channel RGB -evaluate set 100% +channel "$dir/ic_launcher_monochrome.png"
done

echo "Icons exported from logo.svg"
