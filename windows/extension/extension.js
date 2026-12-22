const vscode = require('vscode');
const path = require('path');
const fs = require('fs');
const { spawnSync } = require('child_process');

let terminal = null;
let outputChannel = null;

function getOutputChannel() {
  if (!outputChannel) outputChannel = vscode.window.createOutputChannel('GlassCode C++ Judge');
  return outputChannel;
}

function getOrCreateTerminal() {
  if (!terminal || terminal.exitStatus !== undefined) {
    terminal = vscode.window.createTerminal({
      name: 'GlassCode C++',
      iconPath: new vscode.ThemeIcon('terminal')
    });
  }
  terminal.show(true);
  return terminal;
}

function detectToolchain() {
  const probe = (cmd, arg) => {
    try {
      const r = spawnSync(cmd, [arg], { encoding: 'utf8', timeout: 2500 });
      if (r.status === 0 && r.stdout) return r.stdout.split('\n')[0].trim();
    } catch (_) {}
    return 'Not detected in PATH';
  };
  return {
    gpp: probe('g++', '--version'),
    cmake: probe('cmake', '--version'),
    ninja: probe('ninja', '--version')
  };
}

function getCompilerConfig() {
  const cfg = vscode.workspace.getConfiguration('glasscode.cpp');
  const compiler = cfg.get('compiler', 'g++');
  const std = cfg.get('standard', 'c++23');
  const opt = cfg.get('optimization', '-O2');
  const rawFlags = cfg.get('extraFlags', ['-Wall', '-Wextra', '-Wshadow']);
  const flags = Array.isArray(rawFlags)
    ? rawFlags.flatMap(f => String(f).trim().split(/\s+/)).filter(Boolean)
    : String(rawFlags).trim().split(/\s+/).filter(Boolean);
  return { compiler, std, opt, flags };
}

function quoteWin(p) {
  return `"${p.replace(/"/g, '\\"')}"`;
}

async function runActiveCpp() {
  const editor = vscode.window.activeTextEditor;
  if (!editor) {
    vscode.window.showWarningMessage('Open a .cpp file first.');
    return;
  }
  await editor.document.save();
  const filePath = editor.document.fileName;
  const dir = path.dirname(filePath);
  const baseName = path.basename(filePath, path.extname(filePath));
  const outExe = path.join(dir, `${baseName}.exe`);
  const { compiler, std, opt, flags } = getCompilerConfig();
  const flagArgs = [`-std=${std}`, opt, ...flags].join(' ');
  const term = getOrCreateTerminal();
  term.sendText(`${compiler} ${flagArgs} ${quoteWin(filePath)} -o ${quoteWin(outExe)} && ${quoteWin(outExe)}`, true);
}

async function runCppWithInputJudge() {
  const editor = vscode.window.activeTextEditor;
  if (!editor) {
    vscode.window.showWarningMessage('Open a .cpp file first.');
    return;
  }
  await editor.document.save();
  const filePath = editor.document.fileName;
  const dir = path.dirname(filePath);
  const baseName = path.basename(filePath, path.extname(filePath));
  const outExe = path.join(dir, `${baseName}.exe`);
  const inputPath = path.join(dir, 'input.txt');
  const expectedPath = path.join(dir, 'expected.txt');

  if (!fs.existsSync(inputPath)) {
    fs.writeFileSync(inputPath, '5\n12 7 25 3 19\n', 'utf8');
    const doc = await vscode.workspace.openTextDocument(inputPath);
    await vscode.window.showTextDocument(doc, vscode.ViewColumn.Beside);
    vscode.window.showInformationMessage('Created input.txt next to your file. Edit it and press Shift+F6 again!');
    return;
  }

  const ch = getOutputChannel();
  ch.clear();
  ch.show(true);
  const { compiler, std, opt, flags } = getCompilerConfig();
  const compileArgs = [`-std=${std}`, opt, ...flags, filePath, '-o', outExe];
  ch.appendLine(`[Compile] ${compiler} ${compileArgs.join(' ')}`);

  const comp = spawnSync(compiler, compileArgs, { encoding: 'utf8' });
  if (comp.status !== 0) {
    ch.appendLine('[CE] Compilation Failed:');
    ch.appendLine(comp.stderr || comp.stdout || String(comp.error || 'Unknown error'));
    return;
  }

  const stdinData = fs.readFileSync(inputPath, 'utf8');
  const t0 = Date.now();
  const run = spawnSync(outExe, [], { input: stdinData, encoding: 'utf8', timeout: 5000 });
  const elapsed = Date.now() - t0;

  if (run.error && run.error.code === 'ETIMEDOUT') {
    ch.appendLine('[TLE] Time Limit Exceeded (>5000 ms)');
    return;
  }
  if (run.status !== 0) {
    ch.appendLine(`[RE] Exit Code ${run.status} (${elapsed} ms)`);
    if (run.stderr) ch.appendLine(run.stderr);
    return;
  }

  const actual = (run.stdout || '').replace(/\r\n/g, '\n').trim();
  ch.appendLine(`[Output] (${elapsed} ms):\n${actual}`);
  if (fs.existsSync(expectedPath)) {
    const expected = fs.readFileSync(expectedPath, 'utf8').replace(/\r\n/g, '\n').trim();
    ch.appendLine(actual === expected ? '\n[VERDICT] ACCEPTED (AC)' : `\n[VERDICT] WRONG ANSWER (WA)\n--- Expected ---\n${expected}`);
  }
}

async function buildAndRunCmake() {
  const folders = vscode.workspace.workspaceFolders;
  if (!folders || !folders.length) {
    vscode.window.showWarningMessage('Open a workspace folder containing CMakeLists.txt.');
    return;
  }
  const root = folders[0].uri.fsPath;
  if (!fs.existsSync(path.join(root, 'CMakeLists.txt'))) {
    const choice = await vscode.window.showWarningMessage('No CMakeLists.txt found. Scaffold a C++23 CMake project?', 'Create Project', 'Cancel');
    if (choice === 'Create Project') await createCmakeProject();
    return;
  }
  await vscode.workspace.saveAll();
  const term = getOrCreateTerminal();
  const buildDir = path.join(root, 'build');
  term.sendText(`cmake -S ${quoteWin(root)} -B ${quoteWin(buildDir)} -G Ninja -DCMAKE_BUILD_TYPE=Debug -DCMAKE_EXPORT_COMPILE_COMMANDS=ON && cmake --build ${quoteWin(buildDir)} --parallel`, true);
}

async function createCmakeProject() {
  const folders = vscode.workspace.workspaceFolders;
  if (!folders || !folders.length) {
    vscode.window.showErrorMessage('Open an empty folder in GlassCode first.');
    return;
  }
  const root = folders[0].uri.fsPath;
  fs.mkdirSync(path.join(root, 'src'), { recursive: true });
  fs.mkdirSync(path.join(root, 'include'), { recursive: true });
  fs.mkdirSync(path.join(root, '.vscode'), { recursive: true });

  fs.writeFileSync(path.join(root, 'CMakeLists.txt'), `cmake_minimum_required(VERSION 3.24)
project(GlassCodeApp VERSION 1.0 LANGUAGES CXX)
set(CMAKE_CXX_STANDARD 23)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_EXPORT_COMPILE_COMMANDS ON)
add_executable(app src/main.cpp src/core.cpp)
target_include_directories(app PRIVATE \${CMAKE_CURRENT_SOURCE_DIR}/include)
target_compile_options(app PRIVATE -Wall -Wextra -Wpedantic)
`, 'utf8');
  fs.writeFileSync(path.join(root, 'include', 'core.hpp'), `#pragma once\n#include <string>\nnamespace core { std::string banner(); }\n`, 'utf8');
  fs.writeFileSync(path.join(root, 'src', 'core.cpp'), `#include "core.hpp"\nnamespace core { std::string banner() { return "GlassCode C++23 Multi-File Engine Ready"; } }\n`, 'utf8');
  fs.writeFileSync(path.join(root, 'src', 'main.cpp'), `#include <iostream>\n#include "core.hpp"\nint main() { std::cout << core::banner() << "\\n"; return 0; }\n`, 'utf8');
  fs.writeFileSync(path.join(root, '.clangd'), `CompileFlags:\n  CompilationDatabase: build\n  Add: [-std=c++23, -Wall, -Wextra]\n`, 'utf8');

  const doc = await vscode.workspace.openTextDocument(path.join(root, 'src', 'main.cpp'));
  await vscode.window.showTextDocument(doc);
  vscode.window.showInformationMessage('Created C++23 CMake + Ninja + clangd project!');
}

async function createEcpcFile() {
  const doc = await vscode.workspace.openTextDocument({
    language: 'cpp',
    content: `#include <bits/stdc++.h>
using namespace std;
using ll = long long;
#define all(x) (x).begin(), (x).end()

void solve() {
    int n; cin >> n;
    vector<ll> a(n);
    for (auto &x : a) cin >> x;
    sort(all(a));
    for (int i = 0; i < n; ++i) cout << a[i] << (i + 1 == n ? '\\n' : ' ');
}

int main() {
    ios::sync_with_stdio(false);
    cin.tie(nullptr);
    int t = 1;
    if (cin >> t) while (t--) solve();
    return 0;
}
`
  });
  await vscode.window.showTextDocument(doc);
}

async function toggleLiquidTheme() {
  const cfg = vscode.workspace.getConfiguration('workbench');
  const cur = cfg.get('colorTheme', '');
  const next = cur.includes('Porcelain')
    ? 'GlassCode Obsidian (Liquid Glass Dark)'
    : 'GlassCode Porcelain (Liquid Glass Light)';
  await cfg.update('colorTheme', next, vscode.ConfigurationTarget.Global);
  vscode.window.showInformationMessage(`Theme switched to ${next}`);
}

function buildDashboardHtml(webview, extensionUri, compact = false) {
  const logoUri = webview.asWebviewUri(vscode.Uri.joinPath(extensionUri, 'media', 'glasscode.png'));
  const tc = detectToolchain();
  const cfg = getCompilerConfig();
  return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8" />
<style>
  :root { --bg: #0b0f14; --card: rgba(255,255,255,0.05); --border: rgba(255,255,255,0.12); --accent: #38bdf8; --green: #22c55e; --text: #f1f5f9; --muted: #94a3b8; }
  body { margin: 0; padding: ${compact ? '12px' : '28px 32px'}; font-family: 'Segoe UI', Inter, sans-serif; color: var(--text); background: radial-gradient(circle at 12% 10%, rgba(56,189,248,0.14), transparent 55%), var(--bg); }
  .hero { display: flex; align-items: center; gap: 14px; margin-bottom: 18px; }
  .hero img { width: ${compact ? '42px' : '64px'}; height: ${compact ? '42px' : '64px'}; border-radius: 14px; box-shadow: 0 10px 28px rgba(0,0,0,0.5); }
  h1 { margin: 0; font-size: ${compact ? '16px' : '24px'}; letter-spacing: -0.02em; }
  .sub { color: var(--muted); font-size: 12px; margin-top: 3px; }
  .grid { display: grid; grid-template-columns: ${compact ? '1fr' : 'repeat(auto-fit, minmax(220px, 1fr))'}; gap: 10px; margin-bottom: 16px; }
  .card { background: var(--card); border: 1px solid var(--border); border-radius: 14px; padding: 12px 14px; backdrop-filter: blur(20px); box-shadow: inset 0 1px 0 rgba(255,255,255,0.12); }
  .btn { width: 100%; display: flex; align-items: center; justify-content: space-between; padding: 10px 12px; border-radius: 10px; border: 1px solid var(--border); background: rgba(255,255,255,0.06); color: var(--text); font-weight: 600; font-size: 12.5px; cursor: pointer; margin-bottom: 8px; }
  .btn:hover { background: rgba(56,189,248,0.16); border-color: rgba(56,189,248,0.45); }
  .btn.primary { background: linear-gradient(180deg, #22c55e, #16a34a); border-color: rgba(255,255,255,0.22); color: #fff; }
  .mono { font-family: Consolas, 'JetBrains Mono', monospace; font-size: 11px; color: var(--muted); word-break: break-word; }
  .tag { font-size: 10px; padding: 2px 7px; border-radius: 999px; background: rgba(56,189,248,0.18); color: var(--accent); font-family: monospace; }
</style>
</head>
<body>
  <div class="hero">
    <img src="${logoUri}" alt="GlassCode C++" />
    <div>
      <h1>GlassCode C++ Studio</h1>
      <div class="sub">Optical Liquid Glass IDE • By Eng. Zeyad Saber</div>
    </div>
  </div>
  <div class="grid">
    <div class="card">
      <button class="btn primary" onclick="send('runCpp')"><span>▶ Compile &amp; Run C++</span><span class="tag" style="background:rgba(0,0,0,0.25);color:#fff;">F6</span></button>
      <button class="btn" onclick="send('runWithInput')"><span>🧪 CP Judge (input.txt)</span><span class="tag">Shift+F6</span></button>
      <button class="btn" onclick="send('buildCmake')"><span>⚙ Build CMake + Ninja</span><span class="tag">Ctrl+Shift+B</span></button>
    </div>
    <div class="card">
      <button class="btn" onclick="send('newEcpcFile')"><span>⚡ New ECPC C++23 File</span><span class="tag">CP</span></button>
      <button class="btn" onclick="send('newCmakeProject')"><span>📁 New Large CMake Project</span><span class="tag">C++23</span></button>
      <button class="btn" onclick="send('toggleTheme')"><span>🌓 Switch Obsidian / Porcelain</span><span class="tag">Glass</span></button>
    </div>
  </div>
  <div class="card">
    <div style="font-weight:600;font-size:12px;margin-bottom:6px;">Active Native Toolchain (${cfg.std.toUpperCase()} • ${cfg.opt})</div>
    <div class="mono"><b>g++:</b> ${tc.gpp}<br/><b>cmake:</b> ${tc.cmake}<br/><b>ninja:</b> ${tc.ninja}</div>
  </div>
  <script>
    const vscode = acquireVsCodeApi();
    function send(cmd) { vscode.postMessage({ cmd }); }
  </script>
</body>
</html>`;
}

function handleWebviewMsg(msg) {
  if (!msg || !msg.cmd) return;
  const map = {
    runCpp: 'glasscode.runCpp',
    runWithInput: 'glasscode.runWithInput',
    buildCmake: 'glasscode.buildCmake',
    newEcpcFile: 'glasscode.newEcpcFile',
    newCmakeProject: 'glasscode.newCmakeProject',
    toggleTheme: 'glasscode.toggleTheme'
  };
  if (map[msg.cmd]) vscode.commands.executeCommand(map[msg.cmd]);
}

function openDashboard(context) {
  const panel = vscode.window.createWebviewPanel(
    'glasscodeDashboard',
    'GlassCode C++ Studio',
    vscode.ViewColumn.One,
    { enableScripts: true, localResourceRoots: [vscode.Uri.joinPath(context.extensionUri, 'media')] }
  );
  panel.iconPath = vscode.Uri.joinPath(context.extensionUri, 'media', 'glasscode.png');
  panel.webview.html = buildDashboardHtml(panel.webview, context.extensionUri, false);
  panel.webview.onDidReceiveMessage(handleWebviewMsg);
}

function activate(context) {
  context.subscriptions.push(
    vscode.commands.registerCommand('glasscode.openDashboard', () => openDashboard(context)),
    vscode.commands.registerCommand('glasscode.runCpp', runActiveCpp),
    vscode.commands.registerCommand('glasscode.runWithInput', runCppWithInputJudge),
    vscode.commands.registerCommand('glasscode.buildCmake', buildAndRunCmake),
    vscode.commands.registerCommand('glasscode.newCmakeProject', createCmakeProject),
    vscode.commands.registerCommand('glasscode.newEcpcFile', createEcpcFile),
    vscode.commands.registerCommand('glasscode.toggleTheme', toggleLiquidTheme)
  );

  // Register GlassCode C++ Sidebar Control Center
  context.subscriptions.push(
    vscode.window.registerWebviewViewProvider('glasscode.controlCenter', {
      resolveWebviewView(webviewView) {
        webviewView.webview.options = {
          enableScripts: true,
          localResourceRoots: [vscode.Uri.joinPath(context.extensionUri, 'media')]
        };
        webviewView.webview.html = buildDashboardHtml(webviewView.webview, context.extensionUri, true);
        webviewView.webview.onDidReceiveMessage(handleWebviewMsg);
      }
    })
  );

  const items = [
    { text: '$(home) GlassCode', tip: 'Open GlassCode C++ Studio Dashboard', cmd: 'glasscode.openDashboard', prio: 103 },
    { text: '$(play) Run C++', tip: 'Compile & Run Active C++ File (F6)', cmd: 'glasscode.runCpp', prio: 102 },
    { text: '$(beaker) CP Judge', tip: 'Run against input.txt / expected.txt (Shift+F6)', cmd: 'glasscode.runWithInput', prio: 101 },
    { text: '$(tools) Build CMake', tip: 'Build Large C++ Project (Ctrl+Shift+B)', cmd: 'glasscode.buildCmake', prio: 100 }
  ];
  for (const it of items) {
    const sb = vscode.window.createStatusBarItem(vscode.StatusBarAlignment.Left, it.prio);
    sb.text = it.text;
    sb.tooltip = it.tip;
    sb.command = it.cmd;
    sb.show();
    context.subscriptions.push(sb);
  }

  // Open GlassCode Studio Dashboard automatically when launched with no open editor
  if (!vscode.window.activeTextEditor) {
    openDashboard(context);
  }
}

function deactivate() {
  if (terminal) terminal.dispose();
  if (outputChannel) outputChannel.dispose();
}

module.exports = { activate, deactivate };
