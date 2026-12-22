const vscode = require('vscode');
const path = require('path');
const fs = require('fs');
const { spawnSync } = require('child_process');

let terminal = null;
let outputChannel = null;

function getOutputChannel() {
  if (!outputChannel) {
    outputChannel = vscode.window.createOutputChannel('GlassCode C++ Judge');
  }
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
    ch.appendLine(`[TLE] Time Limit Exceeded (>5000 ms)`);
    return;
  }
  if (run.status !== 0) {
    ch.appendLine(`[RE] Exit Code ${run.status} (${elapsed} ms)`);
    if (run.stderr) ch.appendLine(run.stderr);
    return;
  }

  const actual = (run.stdout || '').replace(/\r\n/g, '\n').trim();
  ch.appendLine(`[Output] (${elapsed} ms):`);
  ch.appendLine(actual);

  if (fs.existsSync(expectedPath)) {
    const expected = fs.readFileSync(expectedPath, 'utf8').replace(/\r\n/g, '\n').trim();
    if (actual === expected) {
      ch.appendLine('\n[VERDICT] ACCEPTED (AC)');
    } else {
      ch.appendLine('\n[VERDICT] WRONG ANSWER (WA)');
      ch.appendLine('--- Expected ---\n' + expected);
      ch.appendLine('--- Actual ---\n' + actual);
    }
  }
}

async function buildAndRunCmake() {
  const folders = vscode.workspace.workspaceFolders;
  if (!folders || !folders.length) {
    vscode.window.showWarningMessage('Open a workspace folder containing CMakeLists.txt.');
    return;
  }
  const root = folders[0].uri.fsPath;
  const cmakeFile = path.join(root, 'CMakeLists.txt');
  if (!fs.existsSync(cmakeFile)) {
    const choice = await vscode.window.showWarningMessage(
      'No CMakeLists.txt found. Create a full C++23 CMake + Ninja + clangd + LLDB project?',
      'Create Project',
      'Cancel'
    );
    if (choice === 'Create Project') await createCmakeProject();
    return;
  }

  await vscode.workspace.saveAll();
  const term = getOrCreateTerminal();
  const buildDir = path.join(root, 'build');
  const cmd = [
    `cmake -S ${quoteWin(root)} -B ${quoteWin(buildDir)} -G Ninja -DCMAKE_BUILD_TYPE=Debug -DCMAKE_EXPORT_COMPILE_COMMANDS=ON`,
    `cmake --build ${quoteWin(buildDir)} --parallel`
  ].join(' && ');
  term.sendText(cmd, true);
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
set(CMAKE_CXX_EXTENSIONS OFF)
set(CMAKE_EXPORT_COMPILE_COMMANDS ON)

add_executable(app
    src/main.cpp
    src/core.cpp
)

target_include_directories(app PRIVATE \${CMAKE_CURRENT_SOURCE_DIR}/include)
target_compile_options(app PRIVATE -Wall -Wextra -Wpedantic)
`, 'utf8');

  fs.writeFileSync(path.join(root, 'include', 'core.hpp'), `#pragma once
#include <string>
#include <vector>

namespace core {
    long long fast_sum(const std::vector<long long>& nums);
    std::string banner();
}
`, 'utf8');

  fs.writeFileSync(path.join(root, 'src', 'core.cpp'), `#include "core.hpp"
#include <numeric>

namespace core {
    long long fast_sum(const std::vector<long long>& nums) {
        return std::accumulate(nums.begin(), nums.end(), 0LL);
    }
    std::string banner() {
        return "GlassCode C++23 Multi-File Engine (CMake + Ninja + clangd)";
    }
}
`, 'utf8');

  fs.writeFileSync(path.join(root, 'src', 'main.cpp'), `#include <iostream>
#include <vector>
#include "core.hpp"

int main() {
    std::ios::sync_with_stdio(false);
    std::cin.tie(nullptr);

    std::cout << core::banner() << "\\n";
    std::vector<long long> vals = {10, 20, 30, 40, 50};
    std::cout << "Total: " << core::fast_sum(vals) << "\\n";
    return 0;
}
`, 'utf8');

  fs.writeFileSync(path.join(root, '.clangd'), `CompileFlags:
  CompilationDatabase: build
  Add: [-std=c++23, -Wall, -Wextra]
Diagnostics:
  UnusedIncludes: Strict
`, 'utf8');

  fs.writeFileSync(path.join(root, '.vscode', 'launch.json'), JSON.stringify({
    version: '0.2.0',
    configurations: [
      {
        type: 'lldb',
        request: 'launch',
        name: 'Debug CMake App (CodeLLDB)',
        program: '${workspaceFolder}/build/app.exe',
        args: [],
        cwd: '${workspaceFolder}'
      }
    ]
  }, null, 2), 'utf8');

  const doc = await vscode.workspace.openTextDocument(path.join(root, 'src', 'main.cpp'));
  await vscode.window.showTextDocument(doc);
  vscode.window.showInformationMessage('Scaffolded C++23 CMake + Ninja + clangd + CodeLLDB project!');
}

async function createEcpcFile() {
  const doc = await vscode.workspace.openTextDocument({
    language: 'cpp',
    content: `#include <bits/stdc++.h>
using namespace std;

using ll = long long;
#define all(x) (x).begin(), (x).end()

void solve() {
    int n;
    cin >> n;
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

function activate(context) {
  context.subscriptions.push(
    vscode.commands.registerCommand('glasscode.runCpp', runActiveCpp),
    vscode.commands.registerCommand('glasscode.runWithInput', runCppWithInputJudge),
    vscode.commands.registerCommand('glasscode.buildCmake', buildAndRunCmake),
    vscode.commands.registerCommand('glasscode.newCmakeProject', createCmakeProject),
    vscode.commands.registerCommand('glasscode.newEcpcFile', createEcpcFile)
  );

  const runBtn = vscode.window.createStatusBarItem(vscode.StatusBarAlignment.Left, 102);
  runBtn.text = '$(play) Run C++';
  runBtn.tooltip = 'Compile & Run Active C++ File (F6)';
  runBtn.command = 'glasscode.runCpp';
  runBtn.show();

  const cpBtn = vscode.window.createStatusBarItem(vscode.StatusBarAlignment.Left, 101);
  cpBtn.text = '$(beaker) CP Judge';
  cpBtn.tooltip = 'Compile & Test against input.txt / expected.txt (Shift+F6)';
  cpBtn.command = 'glasscode.runWithInput';
  cpBtn.show();

  const cmakeBtn = vscode.window.createStatusBarItem(vscode.StatusBarAlignment.Left, 100);
  cmakeBtn.text = '$(tools) Build CMake';
  cmakeBtn.tooltip = 'Build Large C++ Project with CMake + Ninja (Ctrl+Shift+B)';
  cmakeBtn.command = 'glasscode.buildCmake';
  cmakeBtn.show();

  context.subscriptions.push(runBtn, cpBtn, cmakeBtn);
}

function deactivate() {
  if (terminal) terminal.dispose();
  if (outputChannel) outputChannel.dispose();
}

module.exports = { activate, deactivate };
