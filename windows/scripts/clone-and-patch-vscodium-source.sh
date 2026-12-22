#!/usr/bin/env bash
set -euo pipefail

# Clones upstream VSCodium/vscodium and overlays GlassCode C++ branding & patches
TARGET_DIR="${1:-vscodium-upstream}"
if [ ! -d "$TARGET_DIR" ]; then
  git clone --depth 1 https://github.com/VSCodium/vscodium.git "$TARGET_DIR"
fi

mkdir -p "$TARGET_DIR/patches/user"
cp -f patches/glasscode-win11-acrylic.patch "$TARGET_DIR/patches/user/glasscode-win11-acrylic.patch"

node -e '
const fs = require("fs");
const p = process.argv[1];
const prod = JSON.parse(fs.readFileSync(p, "utf8"));
prod.nameShort = "GlassCode C++";
prod.nameLong = "GlassCode C++ Studio";
prod.applicationName = "glasscode";
prod.dataFolderName = ".glasscode-cpp";
prod.win32DirName = "GlassCode C++";
prod.win32NameVersion = "GlassCode C++ Studio";
fs.writeFileSync(p, JSON.stringify(prod, null, 2));
console.log("Patched upstream VSCodium product.json");
' "$TARGET_DIR/product.json"

echo "Upstream VSCodium cloned & patched in $TARGET_DIR"
