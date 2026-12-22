import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';

const distDir = process.argv[2];
if (!distDir || !fs.existsSync(distDir)) {
  console.error('Usage: node scripts/patch-vscodium-core.mjs <path-to-extracted-vscodium-dir>');
  process.exit(1);
}

const appRoot = path.join(distDir, 'resources', 'app');
const productJsonPath = path.join(appRoot, 'product.json');
if (!fs.existsSync(productJsonPath)) {
  console.error('product.json not found at:', productJsonPath);
  process.exit(1);
}

// 1. Deep-rebrand product.json
const product = JSON.parse(fs.readFileSync(productJsonPath, 'utf8'));
product.nameShort = 'GlassCode C++';
product.nameLong = 'GlassCode C++ Studio';
product.applicationName = 'glasscode';
product.dataFolderName = '.glasscode-cpp';
product.win32DirName = 'GlassCode C++';
product.win32NameVersion = 'GlassCode C++ Studio';
product.win32RegValueName = 'GlassCodeCPP';
product.win32AppUserModelId = 'ZeyadSaberDev.GlassCodeCPP';
product.win32ShellNameShort = 'GlassCode C++';
product.urlProtocol = 'glasscode';
product.reportIssueUrl = 'https://github.com/ZeyadSaberDev';
product.extensionsGallery = {
  serviceUrl: 'https://open-vsx.org/vscode/gallery',
  itemUrl: 'https://open-vsx.org/vscode/item',
  resourceUrlTemplate: 'https://open-vsx.org/vscode/unpkg/{publisher}/{name}/{version}/{path}',
  controlUrl: '',
  recommendationsUrl: ''
};

// 2. Replace internal win32 icons inside resources/app/resources/win32/
const win32ResDir = path.join(appRoot, 'resources', 'win32');
const icoSrc = path.resolve(process.cwd(), 'assets', 'glasscode.ico');
const pngSrc = path.resolve(process.cwd(), 'assets', 'glasscode.png');
if (fs.existsSync(win32ResDir)) {
  if (fs.existsSync(icoSrc)) {
    fs.copyFileSync(icoSrc, path.join(win32ResDir, 'code.ico'));
  }
  if (fs.existsSync(pngSrc)) {
    for (const targetPng of ['code_70x70.png', 'code_150x150.png']) {
      fs.copyFileSync(pngSrc, path.join(win32ResDir, targetPng));
    }
  }
  console.log('[OK] Replaced internal Windows icon resources.');
}

// 3. CSP-Proof Optical Liquid Glass injection directly into workbench.desktop.main.css
const cssSourcePath = path.resolve(process.cwd(), 'styles', 'liquid-glass-workbench.css');
const cssContent = fs.existsSync(cssSourcePath)
  ? fs.readFileSync(cssSourcePath, 'utf8')
  : '/* GlassCode Liquid Glass */';

const mainCssRel = 'out/vs/workbench/workbench.desktop.main.css';
const mainCssAbs = path.join(appRoot, mainCssRel);
const marker = '/* GLASSCODE-LIQUID-GLASS-INJECTED */';

if (fs.existsSync(mainCssAbs)) {
  let existingCss = fs.readFileSync(mainCssAbs, 'utf8');
  if (!existingCss.includes(marker)) {
    existingCss += `\n\n${marker}\n${cssContent}\n`;
    fs.writeFileSync(mainCssAbs, existingCss, 'utf8');
  }
  // Recompute exact SHA-256 base64 checksum in product.json
  if (product.checksums && typeof product.checksums === 'object') {
    const shortKey = mainCssRel.replace(/^out\//, '');
    const buf = fs.readFileSync(mainCssAbs);
    const hash = crypto.createHash('sha256').update(buf).digest('base64').replace(/=+$/, '');
    if (shortKey in product.checksums) {
      product.checksums[shortKey] = hash;
      console.log('[OK] Updated product.json SHA-256 checksum for:', shortKey);
    }
  }
  console.log('[OK] Injected CSP-proof Optical Liquid Glass CSS into:', mainCssRel);
}

fs.writeFileSync(productJsonPath, JSON.stringify(product, null, 2), 'utf8');
console.log('[OK] Deep-patched product.json for GlassCode C++ Studio.');
