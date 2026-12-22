# GlassCode C++ Studio Pro (Deep VSCodium Fork & Windows Installer)

A full-power Windows 10/11 C++ IDE built directly on **VSCodium (MIT-licensed VS Code core)** with deep core patching, **100% VS Code Extensions**, **Real Material File Icons + Codicons**, **Optical Liquid Glass UI**, and **Offline WinLibs GCC + GDB + CMake + Ninja + `clangd`**.

## What Makes It Stronger Than Stock VS Code for C++
1. **Deep Core Patcher (`scripts/patch-vscodium-core.mjs`)**: Rebrands `product.json` to `GlassCode C++ Studio`, injects `styles/liquid-glass-workbench.css` directly into VS Code's compiled `workbench.html`, and recomputes SHA-256 checksums so there is zero *"corrupt installation"* warning.
2. **Real Windows `.exe` Installer (`installer/glasscode-setup.iss`)**: Inno Setup 6 installer with Explorer right-click *"Open with GlassCode C++"* for files and folders.
3. **Zero-Config C++23 & Large Projects**:
   - `F6` — Compile & run single `.cpp` files (`-std=c++23 -O2 -Wall -Wextra -Wshadow`).
   - `Shift+F6` — Built-in **CP Judge** (`input.txt` + `expected.txt` with `AC / WA / RE / TLE` verdicts & ms timing).
   - `Ctrl+Shift+B` — Large multi-file **CMake + Ninja** parallel build + `compile_commands.json` for `clangd`.
4. **Full Upstream Source Clone (`scripts/clone-and-patch-vscodium-source.sh`)**: Clones `VSCodium/vscodium` directly and overlays GlassCode branding + Electron Win11 Acrylic / Win10 safe fallback patch.

## Build on GitHub Actions (Recommended for Windows 10)
1. Push this folder to a GitHub repository.
2. Run **Actions → Build GlassCode C++ Pro (Windows EXE + Portable ZIP)**.
3. Download `GlassCode-CPP-Setup-x64.exe` and `GlassCode-CPP-Portable-x64.zip` from the workflow artifacts.

## Build Locally on Windows 10/11
```powershell
powershell -ExecutionPolicy Bypass -File .\scriptsuild-windows.ps1 -IncludeToolchain
```
