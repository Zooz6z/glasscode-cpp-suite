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

// 1. Deep-rebrand product.json (MIT VSCodium -> GlassCode C++ Studio, Open VSX intact, zero telemetry)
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

// 2. Locate workbench.html and inject Optical Liquid Glass CSS directly into VS Code's core DOM
const workbenchCandidates = [
  'out/vs/code/electron-sandbox/workbench/workbench.html',
  'out/vs/code/electron-browser/workbench/workbench.html',
  'out/vs/workbench/workbench.desktop.main.html'
];

const cssSourcePath = path.resolve(process.cwd(), 'styles', 'liquid-glass-workbench.css');
const cssContent = fs.existsSync(cssSourcePath)
  ? fs.readFileSync(cssSourcePath, 'utf8')
  : '/* GlassCode Liquid Glass fallback */';

const cssTargetRel = 'out/vs/code/electron-sandbox/workbench/glasscode-liquid-glass.css';
const cssTargetAbs = path.join(appRoot, cssTargetRel);
fs.mkdirSync(path.dirname(cssTargetAbs), { recursive: true });
fs.writeFileSync(cssTargetAbs, cssContent, 'utf8');

let patchedWorkbenchRel = null;
for (const rel of workbenchCandidates) {
  const full = path.join(appRoot, rel);
  if (fs.existsSync(full)) {
    let html = fs.readFileSync(full, 'utf8');
    const marker = '<!-- GLASSCODE-LIQUID-GLASS -->';
    if (!html.includes(marker)) {
      const linkTag = `${marker}\n\t\t<link rel="stylesheet" href="./glasscode-liquid-glass.css" />`;
      if (html.includes('</head>')) {
        html = html.replace('</head>', `\t${linkTag}\n\t</head>`);
      } else {
        html += `\n${linkTag}\n`;
      }
      fs.writeFileSync(full, html, 'utf8');
    }
    patchedWorkbenchRel = rel;
    console.log('[OK] Injected Optical Liquid Glass stylesheet into:', rel);
    break;
  }
}

// 3. Recompute SHA-256 base64 checksums in product.json so VS Code shows ZERO "corrupt installation" warnings
if (product.checksums && typeof product.checksums === 'object' && patchedWorkbenchRel) {
  const shortKey = patchedWorkbenchRel.replace(/^out\//, '');
  const buf = fs.readFileSync(path.join(appRoot, patchedWorkbenchRel));
  const hash = crypto.createHash('sha256').update(buf).digest('base64').replace(/=+$/, '');
  if (shortKey in product.checksums) {
    product.checksums[shortKey] = hash;
    console.log('[OK] Updated product.json checksum for:', shortKey);
  }
}

fs.writeFileSync(productJsonPath, JSON.stringify(product, null, 2), 'utf8');
console.log('[OK] Deep-patched product.json for GlassCode C++ Studio.');
