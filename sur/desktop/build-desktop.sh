#!/usr/bin/env bash
set -uo pipefail
exec > >(tee /tmp/sur-desktop.log) 2>&1
set -e
on_exit(){ c=$?; sleep 1; if [ $c -ne 0 ]; then echo "::error::$(tail -c 1500 /tmp/sur-desktop.log | tr '\n' ' ')"; fi; }; trap on_exit EXIT
cd "$(dirname "$0")/../.."
if python3 --version >/dev/null 2>&1; then PYBIN=python3; else PYBIN=python; fi
OS=$(uname -s)
mkdir -p sur/dist/bundle && tar -xzf sur/dist/sur-bundle.tar.gz -C sur/dist/bundle
mkdir -p sur/desktop-tauri/bundled && cp -R sur/dist/bundle/interface/. sur/desktop-tauri/bundled/
cp sur/dist/bundle/bundled-release.json sur/desktop-tauri/bundled/
python3 -c "import base64,pathlib;p=pathlib.Path('sur/desktop-tauri/src-tauri/icons');(p/'icon.png').write_bytes(base64.b64decode((p/'icon.png.b64').read_text()))" || python -c "import base64,pathlib;p=pathlib.Path('sur/desktop-tauri/src-tauri/icons');(p/'icon.png').write_bytes(base64.b64decode((p/'icon.png.b64').read_text()))"
if [ "$OS" = Linux ]; then
  sudo apt-get update
  sudo apt-get install -y libwebkit2gtk-4.1-dev build-essential file libxdo-dev libssl-dev libayatana-appindicator3-dev librsvg2-dev patchelf
fi
command -v cargo >/dev/null || { curl -fsSL https://sh.rustup.rs | sh -s -- -y --profile minimal; . "$HOME/.cargo/env"; }
rustc --version; node --version

# --- Embed the universal bundle INSIDE the binary (single-file portable).
# Previously bundled/ was copied next to the exe in a zip and the exe alone
# was empty (Tauri --no-bundle does not embed bundle.resources). Now the
# bundle is zipped to src-tauri/bundled.zip and include_bytes!-embedded by
# main.rs; the sur:// protocol serves it from memory. One .exe runs alone.
"$PYBIN" - <<'PYEOF'
import zipfile, pathlib, sys
src=pathlib.Path("sur/desktop-tauri/bundled")
out=pathlib.Path("sur/desktop-tauri/src-tauri/bundled.zip")
names=sorted(str(p.relative_to(src)) for p in src.rglob("*") if p.is_file())
assert "index.html" in names, "bundled/index.html missing"
assert "bundled-release.json" in names, "bundled/bundled-release.json missing"
assert not any(n.endswith("sw.js") for n in names), "sw.js must not ship in container bundle"
with zipfile.ZipFile(out,"w",zipfile.ZIP_DEFLATED) as z:
    for n in names: z.write(src/n,n)
print(f"embedded bundle: {len(names)} files, {out.stat().st_size} bytes -> {out}")
PYEOF
cd sur/desktop-tauri
npm install --no-audit --no-fund
npx tauri icon src-tauri/icons/icon.png || true
npx tauri build --no-bundle
cd ../..
mkdir -p sur/desktop/dist
EXE=sur/desktop-tauri/src-tauri/target/release/chatgptbackup-sur
[ -f "$EXE.exe" ] && EXE="$EXE.exe"
ls -l "$EXE"
case "$OS" in Linux) L=linux-x64;; Darwin) L=macos-$(uname -m);; *) L=windows-x64;; esac
BUNDLE_ZIP_BYTES=$(stat -c%s sur/desktop-tauri/src-tauri/bundled.zip 2>/dev/null || stat -f%z sur/desktop-tauri/src-tauri/bundled.zip)
EXE_BYTES=$(stat -c%s "$EXE" 2>/dev/null || stat -f%z "$EXE")
echo "binary bytes=$EXE_BYTES embedded-bundle-zip bytes=$BUNDLE_ZIP_BYTES"
# Embedded proof: binary must be larger than the bundle it contains.
[ "$EXE_BYTES" -gt "$BUNDLE_ZIP_BYTES" ] || { echo "::error::binary ($EXE_BYTES) not larger than embedded bundle ($BUNDLE_ZIP_BYTES); bundle not embedded"; exit 1; }
[ "$EXE_BYTES" -ge 1000000 ] || { echo "::error::binary suspiciously small: $EXE_BYTES bytes"; exit 1; }
if [ "$L" = "windows-x64" ]; then
  # Single portable .exe, direct download. No Authenticode certificate:
  # honestly unsigned (SmartScreen warning expected), labelled in filename.
  OUT="sur/desktop/dist/ChatGPTBackup-windows-x64-unsigned-portable.exe"
  cp "$EXE" "$OUT"
  # PE assertion: MZ header + PE signature offset sane.
  "$PYBIN" - "$OUT" <<'PYEOF'
import struct,sys,pathlib
d=pathlib.Path(sys.argv[1]).read_bytes()
assert d[:2]==b"MZ", "not a PE executable (no MZ header)"
off=struct.unpack_from("<I",d,0x3c)[0]
assert d[off:off+4]==b"PE\0\0", "PE signature missing"
print(f"PE OK: {sys.argv[1]} {len(d)} bytes, PE header at {off}")
PYEOF
  ls -l sur/desktop/dist/
  echo "VERIFY OK: single-file Windows portable $OUT (embedded bundle, unsigned Authenticode)"
else
  D="sur/desktop/dist/ChatGPTBackup-$L-unsigned-portable"; mkdir -p "$D"
  cp "$EXE" "$D/"
  "$PYBIN" -c "import shutil,sys;shutil.make_archive(sys.argv[1],'zip','sur/desktop/dist',sys.argv[2])" "$D" "$(basename "$D")"
  rm -rf "$D"; ls -l sur/desktop/dist/
  # Zip must contain ONLY the single binary (bundle is embedded, no folder).
  "$PYBIN" - "$D.zip" <<'PYEOF'
import zipfile,sys
names=[n for n in zipfile.ZipFile(sys.argv[1]).namelist() if not n.endswith("/")]
assert len(names)==1, f"expected single binary in zip, got {names}"
assert "bundled/" not in names[0], names
print("zip OK single binary:",names)
PYEOF
  echo "VERIFY OK: $D.zip single embedded-bundle binary (unsigned)"
fi
