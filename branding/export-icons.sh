#!/usr/bin/env bash
# Exports every app image from the original logo (logo.svg in the repository root), so the
# app icon, themed icon, splash screen and in-app logo always match it. Needs Nix; nothing is
# installed permanently (nix run).
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
res="$root/app/src/main/res"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

# Without dates in the PNG files the output is identical on every run, so git shows only real changes.
# The in-app images are lossless WebP: the same pixels as PNG in about half the bytes.
magick() { nix run nixpkgs#imagemagick -- "$@" ; }
lossless=(-define webp:lossless=true -define webp:exact=true -define webp:method=6)
strip_dates() { for f in "$@"; do nix run nixpkgs#imagemagick -- "$f" -define png:exclude-chunks=date,time +set date:create +set date:modify "$f"; done; }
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
magick "$tmp/art.png" -resize 768x768 "${lossless[@]}" "$res/drawable-nodpi/ic_logo.webp"

# Notification icon: one colour, the logo's shape only, inside the 66 dp safe area of a 108 dp canvas.
for density in mdpi:1 hdpi:1.5 xhdpi:2 xxhdpi:3 xxxhdpi:4; do
  name="${density%%:*}"
  factor="${density##*:}"
  canvas="$(awk "BEGIN { printf \"%d\", 108 * $factor + 0.5 }")"
  size="$(awk "BEGIN { d = sqrt($w * $w + $h * $h); s = 66 * $factor / d; printf \"%dx%d\", $w * s, $h * s }")"
  dir="$res/drawable-$name"
  mkdir -p "$dir"
  magick "$tmp/art.png" -resize "$size" -gravity center -background none -extent "${canvas}x${canvas}" -channel RGB -evaluate set 100% +channel "$dir/ic_launcher_monochrome.png"
done

# Hold button layers, cut from logo.png along its outlines (all at the same size and offset):
# wings move, the body is tinted from grey to white, the rays brighten (see BulbButton.kt).
src="$root/logo.png"
layer_mask() { magick -size 1254x1254 xc:black -fill white "$@"; }
layer_mask -draw "polygon 150,360 522,360 538,430 572,505 592,522 578,550 525,612 470,655 150,660" "$tmp/wl.png"
layer_mask -draw "polygon 1104,360 732,360 716,430 682,505 662,522 676,550 729,612 784,655 1104,660" "$tmp/wr.png"
layer_mask -draw "rectangle 0,665 1254,1254" -fill black -draw "ellipse 627,680 100,160 0,360" "$tmp/rays.png"
magick "$src" -alpha off -colorspace gray -threshold 80% "$tmp/light.png"
layer_mask -draw "ellipse 627,662 66,132 0,360" "$tmp/bodyarea.png"
magick "$tmp/light.png" "$tmp/bodyarea.png" -compose multiply -composite "$tmp/body.png"
magick "$tmp/wl.png" "$tmp/wr.png" -compose lighten -composite "$tmp/rays.png" -compose lighten -composite \
  "$tmp/body.png" -compose lighten -composite -negate "$tmp/base.png"
for layer in wl wr rays body base; do
  magick "$src" \( +clone -alpha extract "$tmp/$layer.png" -compose multiply -composite \) -alpha off -compose CopyOpacity -composite \
    -crop 940x780+157+240 +repage -resize 75% "${lossless[@]}" "$res/drawable-nodpi/firefly_$layer.webp"
done

strip_dates "$res"/drawable-*dpi/ic_launcher_monochrome.png

echo "Icons exported from logo.svg"
