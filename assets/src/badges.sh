#!/bin/sh
# Downloads every README badge listed in assets/badges/badges.txt into assets/badges/, so GitHub serves them from
# the repo instead of through its image proxy. Run from anywhere after editing a line in badges.txt.
set -e
cd "$(dirname "$0")/../badges"
grep -v '^#' badges.txt | while read -r file url; do
  [ -n "$file" ] || continue
  curl -fsS -o "$file.tmp" "$url"
  grep -q '<svg' "$file.tmp" && mv "$file.tmp" "$file" || { rm -f "$file.tmp"; echo "not an image: $url" >&2; exit 1; }
done
echo "badges: $(ls *.svg | wc -l | tr -d ' ') in assets/badges/"
