# GlassCode C++ Suite (Unified Windows + Android Monorepo)

- `windows/` — **GlassCode C++ Studio Pro** (Deep-patched VSCodium MIT core, Optical Liquid Glass DOM injection, Real Material Icons, WinLibs GCC/GDB/CMake/Ninja, Inno Setup `.exe` + Portable `.zip`).
- `android/` — **GlassCode C++ Mobile** (Jetpack Compose, `Haze 1.6.10` Liquid Glass, `Sora Editor 0.23.6`, Dual Wandbox/Godbolt + Offline Termux ARM64).
- `.github/workflows/build-all-platforms.yml` — **Single Unified CI Build Guard Workflow** building Windows (`EXE` + `ZIP`) and Android (`APK`) in parallel with one consolidated error summary.
