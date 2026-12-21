#!/usr/bin/env bash
# Interface = exactly what web build produces, minus sw.js. Web source untouched.
set -euo pipefail; cd "$(dirname "$0")/.."
DST="$PWD/sur/dist/interface"; rm -rf "$DST"; mkdir -p "$DST"
cp index.html app.js parser.worker.js zip.js styles.css icon.svg manifest.webmanifest "$DST/"
test -f "$DST/index.html"; test ! -e "$DST/sw.js"
echo "interface files: $(find "$DST" -type f | wc -l) bytes: $(du -sb "$DST" | cut -f1)"
