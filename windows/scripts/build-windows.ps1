<#
.SYNOPSIS
  Builds GlassCode C++ Studio Pro (Windows x64) with Deep VSCodium Patching,
  Optical Liquid Glass DOM injection, Real Material Icons, clangd/CMake/Ninja/LLDB,
  and optional WinLibs offline GCC 14 toolchain.
#>
param(
    [switch]$IncludeToolchain
)
$ErrorActionPreference = "Stop"

$RepoRoot = Split-Path -Parent $PSScriptRoot
$OutDir = Join-Path $RepoRoot "dist\GlassCode-CPP"
$ToolchainDir = Join-Path $OutDir "toolchain"
$DataDir = Join-Path $OutDir "data"
$UserSettingsDir = Join-Path $DataDir "user-data\User"
$ExtDir = Join-Path $DataDir "extensions\zeyadsaberdev.glasscode-cpp-studio-2.0.0"

Write-Host "[1/6] Preparing directories..." -ForegroundColor Cyan
New-Item -ItemType Directory -Force -Path $OutDir, $ToolchainDir, $UserSettingsDir, $ExtDir | Out-Null

Write-Host "[2/6] Fetching latest MIT VSCodium Windows x64 release..." -ForegroundColor Cyan
$vscRelease = Invoke-RestMethod -Uri "https://api.github.com/repos/VSCodium/vscodium/releases/latest" -Headers @{ "User-Agent" = "GlassCode-Builder" }
$vscAsset = $vscRelease.assets | Where-Object { $_.name -match "VSCodium-win32-x64-.*\.zip$" } | Select-Object -First 1
if (-not $vscAsset) { throw "VSCodium Windows x64 zip not found." }

$vscZip = Join-Path $env:TEMP $vscAsset.name
if (-not (Test-Path $vscZip)) {
    Invoke-WebRequest -Uri $vscAsset.browser_download_url -OutFile $vscZip
}
Expand-Archive -Path $vscZip -DestinationPath $OutDir -Force

Write-Host "[3/6] Running Deep Core Patcher (product.json + Liquid Glass DOM + SHA-256 Checksum)..." -ForegroundColor Cyan
Push-Location $RepoRoot
node "scripts\patch-vscodium-core.mjs" $OutDir
Pop-Location

Write-Host "[4/6] Installing GlassCode Pro Extension & Settings..." -ForegroundColor Cyan
Copy-Item -Path (Join-Path $RepoRoot "extension\*") -Destination $ExtDir -Recurse -Force
Copy-Item -Path (Join-Path $RepoRoot "config\settings.json") -Destination (Join-Path $UserSettingsDir "settings.json") -Force

Write-Host "[5/6] Installing Real VS Code Extensions (Material Icons, clangd, CMake, Error Lens, CodeLLDB)..." -ForegroundColor Cyan
$codiumCmd = Join-Path $OutDir "bin\codium.cmd"
$extensions = @(
    "pkief.material-icon-theme",
    "llvm-vs-code-extensions.vscode-clangd",
    "twxs.cmake",
    "ms-vscode.cmake-tools",
    "usernamehw.errorlens",
    "vadimcn.vscode-lldb"
)
foreach ($ext in $extensions) {
    Write-Host "  -> $ext" -ForegroundColor Gray
    & $codiumCmd --install-extension $ext --force
}

if ($IncludeToolchain) {
    Write-Host "[6/6] Bundling Portable WinLibs GCC + GDB + CMake + Ninja + LLVM..." -ForegroundColor Cyan
    $wlRel = Invoke-RestMethod -Uri "https://api.github.com/repos/brechtsanders/winlibs_mingw/releases/latest" -Headers @{ "User-Agent" = "GlassCode-Builder" }
    $wlAsset = $wlRel.assets | Where-Object { $_.name -match "winlibs-x86_64-posix-seh-gcc-.*-ucrt-.*\.zip$" } | Select-Object -First 1
    if (-not $wlAsset) { throw "WinLibs x86_64 UCRT zip not found." }
    $wlZip = Join-Path $env:TEMP $wlAsset.name
    if (-not (Test-Path $wlZip)) {
        Invoke-WebRequest -Uri $wlAsset.browser_download_url -OutFile $wlZip
    }
    Expand-Archive -Path $wlZip -DestinationPath $ToolchainDir -Force
} else {
    Write-Host "[6/6] Skipping offline WinLibs download (pass -IncludeToolchain to bundle GCC/CMake/Ninja)." -ForegroundColor Yellow
}

$launcher = @"
@echo off
setlocal
set "ROOT=%~dp0"
if exist "%ROOT%toolchain\mingw64\bin" set "PATH=%ROOT%toolchain\mingw64\bin;%PATH%"
start "" "%ROOT%VSCodium.exe" %*
"@
Set-Content -Path (Join-Path $OutDir "GlassCode-CPP.cmd") -Value $launcher -Encoding ASCII
Write-Host "GlassCode C++ Studio Pro built successfully at: $OutDir" -ForegroundColor Green
