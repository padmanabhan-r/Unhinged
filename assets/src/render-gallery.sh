#!/bin/sh
# Renders the 3:2 cover and gallery images into assets/gallery/ with headless Chrome.
# Needs web/node_modules (for the fonts): run `npm ci` in web/ first.
#   sh assets/src/render-gallery.sh          the cover without the QR code
#   sh assets/src/render-gallery.sh live     the cover with the QR code (once the app is on Google Play)
set -e
here=$(cd "$(dirname "$0")" && pwd)
out="$here/../gallery"
chrome="${CHROME:-/Applications/Google Chrome.app/Contents/MacOS/Google Chrome}"
profile=$(mktemp -d)
mkdir -p "$out"

shot() { # name, page with its query
  "$chrome" --headless=new --disable-gpu --hide-scrollbars --user-data-dir="$profile" \
    --window-size=1500,1000 --force-device-scale-factor=2 --virtual-time-budget=5000 \
    --screenshot="$out/$1.png" "file://$here/$2" >/dev/null 2>&1
  sips -s format jpeg -s formatOptions 88 "$out/$1.png" --out "$out/$1.jpg" >/dev/null
  rm "$out/$1.png"
}

if [ "$1" = "live" ]; then shot 01-cover "cover.html?qr=1"; else shot 01-cover "cover.html"; fi
i=1
for name in desktop home log notes offrails days editor next change noted import coach week history settings welcome android; do
  shot "$(printf '%02d' $((i + 1)))-$name" "gallery.html?i=$i"
  i=$((i + 1))
done
rm -rf "$profile"
ls -l "$out"
