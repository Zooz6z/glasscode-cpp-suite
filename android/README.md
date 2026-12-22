# GlassCode C++ Mobile (Android — Jetpack Compose + Sora Editor + Haze Liquid Glass)

Native Android C++23 IDE with:
- **Optical Liquid Glass UI** powered by `dev.chrisbanes.haze:haze:1.6.10` + `haze-materials:1.6.10` (Obsidian Dark & Porcelain Light — zero generic purple).
- **120fps Code Editor** powered by `io.github.Rosemoe.sora-editor:editor:0.23.6` + mobile C++ symbol bar (`{ }`, `::`, `->`, `<<`, `TAB`).
- **Dual Compiler Engine**:
  1. **Zero-Setup Cloud C++23** (Wandbox GCC HEAD + Godbolt GCC 14.2 auto-failover with properly split flags).
  2. **Offline ARM64 Native C++23** via **Termux** (`clang++` / `cmake` / `ninja`).

## Build APK on GitHub Actions
Push this folder to GitHub (`Zooz6z/glasscode-cpp-android`) and download `GlassCode-CPP-Android-APK` from the **Actions** tab.
