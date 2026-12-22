param(
    [switch]$IncludeToolchain
)
$ErrorActionPreference = "Stop"

$RepoRoot = Split-Path -Parent $PSScriptRoot
$OutDir = Join-Path $RepoRoot "dist\GlassCode-CPP"
$ToolchainDir = Join-Path $OutDir "toolchain"
$DataDir = Join-Path $OutDir "data"
$UserSettingsDir = Join-Path $DataDir "user-data\User"
$ExtDir = Join-Path $DataDir "extensions\zeyadsaberdev.glasscode-cpp-studio-2.1.0"

Write-Host "[1/7] Preparing directories..." -ForegroundColor Cyan
New-Item -ItemType Directory -Force -Path $OutDir, $ToolchainDir, $UserSettingsDir, $ExtDir | Out-Null

Write-Host "[2/7] Fetching MIT VSCodium Windows x64 core..." -ForegroundColor Cyan
$vscRelease = Invoke-RestMethod -Uri "https://api.github.com/repos/VSCodium/vscodium/releases/latest" -Headers @{ "User-Agent" = "GlassCode-Builder" }
$vscAsset = $vscRelease.assets | Where-Object { $_.name -match "VSCodium-win32-x64-.*\.zip$" } | Select-Object -First 1
if (-not $vscAsset) { throw "VSCodium Windows x64 zip not found." }
$vscZip = Join-Path $env:TEMP $vscAsset.name
if (-not (Test-Path $vscZip)) { Invoke-WebRequest -Uri $vscAsset.browser_download_url -OutFile $vscZip }
Expand-Archive -Path $vscZip -DestinationPath $OutDir -Force

Write-Host "[3/7] Rebranding Executable -> GlassCode.exe & Embedding Real Icon + PE Metadata..." -ForegroundColor Cyan
$oldExe = Join-Path $OutDir "VSCodium.exe"
$newExe = Join-Path $OutDir "GlassCode.exe"
if (Test-Path $oldExe) { Move-Item -Force $oldExe $newExe }

$rceditExe = Join-Path $env:TEMP "rcedit-x64.exe"
if (-not (Test-Path $rceditExe)) {
    $rcRel = Invoke-RestMethod -Uri "https://api.github.com/repos/electron/rcedit/releases/latest" -Headers @{ "User-Agent" = "GlassCode-Builder" }
    $rcAsset = $rcRel.assets | Where-Object { $_.name -eq "rcedit-x64.exe" } | Select-Object -First 1
    if ($rcAsset) { Invoke-WebRequest -Uri $rcAsset.browser_download_url -OutFile $rceditExe }
}
if (Test-Path $rceditExe) {
    $icoFile = Join-Path $RepoRoot "assets\glasscode.ico"
    & $rceditExe $newExe `
        --set-icon $icoFile `
        --set-version-string "ProductName" "GlassCode C++ Studio" `
        --set-version-string "FileDescription" "GlassCode C++ Studio IDE" `
        --set-version-string "CompanyName" "Eng. Zeyad Saber" `
        --set-version-string "OriginalFilename" "GlassCode.exe"
    Write-Host "[OK] Embedded GlassCode icon & PE metadata into GlassCode.exe" -ForegroundColor Green
}

Write-Host "[4/7] Running Deep Core Patcher (product.json + CSP-Proof Liquid Glass CSS + Checksums)..." -ForegroundColor Cyan
Push-Location $RepoRoot
node "scripts\patch-vscodium-core.mjs" $OutDir
Pop-Location

Write-Host "[5/7] Installing GlassCode Control Center Extension & Settings..." -ForegroundColor Cyan
Copy-Item -Path (Join-Path $RepoRoot "extension\*") -Destination $ExtDir -Recurse -Force
Copy-Item -Path (Join-Path $RepoRoot "config\settings.json") -Destination (Join-Path $UserSettingsDir "settings.json") -Force

Write-Host "[6/7] Installing Real VS Code Extensions (Material Icons, clangd, CMake, Error Lens, CodeLLDB)..." -ForegroundColor Cyan
# Point bin\codium.cmd temporarily to GlassCode.exe for CLI extension installs
$codiumCmd = Join-Path $OutDir "bin\codium.cmd"
if (Test-Path $codiumCmd) {
    (Get-Content $codiumCmd -Raw) -replace "VSCodium\.exe", "GlassCode.exe" | Set-Content $codiumCmd -Encoding ASCII
}
foreach ($ext in @(
    "pkief.material-icon-theme",
    "llvm-vs-code-extensions.vscode-clangd",
    "twxs.cmake",
    "ms-vscode.cmake-tools",
    "usernamehw.errorlens",
    "vadimcn.vscode-lldb"
)) {
    Write-Host "  -> $ext" -ForegroundColor Gray
    & $codiumCmd --install-extension $ext --force
}

if ($IncludeToolchain) {
    Write-Host "[7/7] Bundling Offline WinLibs GCC + GDB + CMake + Ninja..." -ForegroundColor Cyan
    $wlRel = Invoke-RestMethod -Uri "https://api.github.com/repos/brechtsanders/winlibs_mingw/releases/latest" -Headers @{ "User-Agent" = "GlassCode-Builder" }
    $wlAsset = $wlRel.assets | Where-Object { $_.name -match "winlibs-x86_64-posix-seh-gcc-.*-ucrt-.*\.zip$" } | Select-Object -First 1
    if (-not $wlAsset) { throw "WinLibs x86_64 UCRT zip not found." }
    $wlZip = Join-Path $env:TEMP $wlAsset.name
    if (-not (Test-Path $wlZip)) { Invoke-WebRequest -Uri $wlAsset.browser_download_url -OutFile $wlZip }
    Expand-Archive -Path $wlZip -DestinationPath $ToolchainDir -Force
}

$launcher = @"
@echo off
setlocal
set "ROOT=%~dp0"
if exist "%ROOT%toolchain\mingw64\bin" set "PATH=%ROOT%toolchain\mingw64\bin;%PATH%"
start "" "%ROOT%GlassCode.exe" %*
"@
Set-Content -Path (Join-Path $OutDir "GlassCode-CPP.cmd") -Value $launcher -Encoding ASCII
Write-Host "GlassCode C++ Studio built successfully at: $OutDir" -ForegroundColor Green
