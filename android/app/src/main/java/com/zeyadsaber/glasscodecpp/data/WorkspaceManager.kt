package com.zeyadsaber.glasscodecpp.data

import android.content.Context
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class WorkspaceNode(
    val relativePath: String,
    val name: String,
    val isDirectory: Boolean,
    val depth: Int,
    val sizeBytes: Long
)

data class CppTemplate(
    val id: String,
    val title: String,
    val defaultFileName: String,
    val description: String,
    val code: String
)

object WorkspaceManager {
    private const val ROOT_NAME = "GlassCodeWorkspace"

    fun rootDir(context: Context): File {
        val dir = File(context.filesDir, ROOT_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
            seedDefaultProject(dir)
        } else if (dir.listFiles().isNullOrEmpty()) {
            seedDefaultProject(dir)
        }
        return dir
    }

    private fun seedDefaultProject(root: File) {
        File(root, "main.cpp").writeText(
            """#include <iostream>
#include <vector>
#include <algorithm>
#include <numeric>
#include <ranges>
#include <chrono>
#include "include/math_utils.hpp"

using namespace std;

int main() {
    ios::sync_with_stdio(false);
    cin.tie(nullptr);

    auto start = chrono::high_resolution_clock::now();
    cout << "=== GlassCode C++ Studio Pro v3.0 ===\n";
    cout << "C++ Standard (__cplusplus): " << __cplusplus << "\n";

    int n;
    if (!(cin >> n) || n <= 0) {
        cout << "No valid stdin provided.\n";
        return 0;
    }

    vector<long long> a(n);
    for (int i = 0; i < n; ++i) cin >> a[i];

    ranges::sort(a);
    long long total = MathUtils::sum(a);

    cout << "Sorted      : ";
    for (long long x : a) cout << x << ' ';
    cout << "\nEven Squares: ";
    for (long long x : a | views::filter([](long long v) { return v % 2 == 0; })
                         | views::transform([](long long v) { return v * v; })) {
        cout << x << ' ';
    }

    auto end = chrono::high_resolution_clock::now();
    auto us = chrono::duration_cast<chrono::microseconds>(end - start).count();

    cout << "\nSum         : " << total
         << "\nMin / Max   : " << a.front() << " / " << a.back()
         << "\nElapsed     : " << us << " us\n";
    return 0;
}
"""
        )
        val incDir = File(root, "include").apply { mkdirs() }
        File(incDir, "math_utils.hpp").writeText(
            """#pragma once
#include <vector>

namespace MathUtils {
    inline long long sum(const std::vector<long long>& v) {
        long long s = 0;
        for (long long x : v) s += x;
        return s;
    }
}
"""
        )
    }

    fun listTree(context: Context): List<WorkspaceNode> {
        val root = rootDir(context)
        val out = mutableListOf<WorkspaceNode>()
        fun walk(dir: File, prefix: String, depth: Int) {
            val children = dir.listFiles()?.sortedWith(
                compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() }
            ) ?: return
            for (f in children) {
                if (f.name.startsWith(".glasscode")) continue
                val rel = if (prefix.isEmpty()) f.name else "$prefix/${f.name}"
                out.add(
                    WorkspaceNode(
                        relativePath = rel,
                        name = f.name,
                        isDirectory = f.isDirectory,
                        depth = depth,
                        sizeBytes = if (f.isFile) f.length() else 0L
                    )
                )
                if (f.isDirectory) walk(f, rel, depth + 1)
            }
        }
        walk(root, "", 0)
        return out
    }

    fun resolveSafe(context: Context, relativePath: String): File {
        val clean = relativePath.replace('\\', '/').trim('/')
        require(!clean.contains("..")) { "Invalid path" }
        return File(rootDir(context), clean)
    }

    fun readFile(context: Context, relativePath: String): String {
        val f = resolveSafe(context, relativePath)
        return if (f.exists() && f.isFile) f.readText() else ""
    }

    fun writeFile(context: Context, relativePath: String, content: String) {
        val f = resolveSafe(context, relativePath)
        f.parentFile?.mkdirs()
        f.writeText(content)
    }

    fun createFile(context: Context, relativePath: String, initialContent: String = ""): Result<String> = runCatching {
        val clean = relativePath.replace('\\', '/').trim('/')
        require(clean.isNotEmpty() && !clean.contains("..")) { "Invalid file name" }
        val target = resolveSafe(context, clean)
        require(!target.exists()) { "File already exists: $clean" }
        target.parentFile?.mkdirs()
        target.writeText(initialContent)
        clean
    }

    fun createFolder(context: Context, relativePath: String): Result<String> = runCatching {
        val clean = relativePath.replace('\\', '/').trim('/')
        require(clean.isNotEmpty() && !clean.contains("..")) { "Invalid folder name" }
        val target = resolveSafe(context, clean)
        require(!target.exists()) { "Folder already exists: $clean" }
        if (!target.mkdirs()) error("Could not create folder")
        clean
    }

    fun renameEntry(context: Context, oldRelativePath: String, newNameOnly: String): Result<String> = runCatching {
        val cleanName = newNameOnly.trim().replace('/', '_').replace('\\', '_')
        require(cleanName.isNotEmpty() && !cleanName.contains("..")) { "Invalid new name" }
        val oldFile = resolveSafe(context, oldRelativePath)
        require(oldFile.exists()) { "Item not found" }
        val parent = oldFile.parentFile ?: rootDir(context)
        val newFile = File(parent, cleanName)
        require(!newFile.exists()) { "An item named '$cleanName' already exists" }
        if (!oldFile.renameTo(newFile)) error("Rename failed")
        val rootPath = rootDir(context).absolutePath
        newFile.absolutePath.removePrefix(rootPath).trimStart('/')
    }

    fun deleteEntry(context: Context, relativePath: String): Result<Unit> = runCatching {
        val target = resolveSafe(context, relativePath)
        if (!target.exists()) return@runCatching
        val ok = if (target.isDirectory) target.deleteRecursively() else target.delete()
        if (!ok) error("Delete failed")
    }

    fun duplicateFile(context: Context, relativePath: String): Result<String> = runCatching {
        val src = resolveSafe(context, relativePath)
        require(src.exists() && src.isFile) { "Source file not found" }
        val base = src.nameWithoutExtension
        val ext = src.extension.let { if (it.isNotEmpty()) ".$it" else "" }
        var idx = 1
        var dest = File(src.parentFile, "${base}_copy$ext")
        while (dest.exists()) {
            idx++
            dest = File(src.parentFile, "${base}_copy$idx$ext")
        }
        src.copyTo(dest)
        val rootPath = rootDir(context).absolutePath
        dest.absolutePath.removePrefix(rootPath).trimStart('/')
    }

    fun getAllSourceFiles(context: Context): Map<String, String> {
        val map = linkedMapOf<String, String>()
        listTree(context).filter { !it.isDirectory }.forEach { node ->
            map[node.relativePath] = readFile(context, node.relativePath)
        }
        return map
    }

    fun exportWorkspaceZip(context: Context, outputStream: OutputStream): Result<Int> = runCatching {
        val files = listTree(context).filter { !it.isDirectory }
        ZipOutputStream(outputStream).use { zos ->
            for (node in files) {
                zos.putNextEntry(ZipEntry(node.relativePath))
                zos.write(readFile(context, node.relativePath).toByteArray())
                zos.closeEntry()
            }
        }
        files.size
    }

    val TEMPLATES = listOf(
        CppTemplate(
            id = "cpp23_main",
            title = "C++23 Standard Main",
            defaultFileName = "main.cpp",
            description = "Clean C++23 entry point with Fast I/O",
            code = "#include <iostream>\n#include <vector>\n\nusing namespace std;\n\nint main() {\n    ios::sync_with_stdio(false);\n    cin.tie(nullptr);\n\n    cout << \"Hello from GlassCode C++23!\\n\";\n    return 0;\n}\n"
        ),
        CppTemplate(
            id = "ecpc_cp",
            title = "ECPC / Competitive Programming",
            defaultFileName = "solution.cpp",
            description = "Fast I/O, multi-testcases, ll/vi macros",
            code = "#include <bits/stdc++.h>\nusing namespace std;\n\nusing ll = long long;\n#define all(x) (x).begin(), (x).end()\n\nvoid solve() {\n    int n;\n    if (!(cin >> n)) return;\n    vector<ll> a(n);\n    for (ll &x : a) cin >> x;\n    sort(all(a));\n    for (int i = 0; i < n; ++i) cout << a[i] << (i + 1 == n ? '\\n' : ' ');\n}\n\nint main() {\n    ios::sync_with_stdio(false);\n    cin.tie(nullptr);\n    int t = 1;\n    // cin >> t;\n    while (t--) solve();\n    return 0;\n}\n"
        ),
        CppTemplate(
            id = "header_hpp",
            title = "C++ Header (.hpp)",
            defaultFileName = "utils.hpp",
            description = "Header file with #pragma once and namespace",
            code = "#pragma once\n#include <vector>\n\nnamespace Utils {\n    inline int clampValue(int v, int lo, int hi) {\n        return v < lo ? lo : (v > hi ? hi : v);\n    }\n}\n"
        ),
        CppTemplate(
            id = "oop_class",
            title = "OOP Class & RAII",
            defaultFileName = "entity.hpp",
            description = "Modern C++ class with constructor & const methods",
            code = "#pragma once\n#include <string>\n\nclass Entity {\npublic:\n    explicit Entity(std::string name, int level = 1)\n        : name_(std::move(name)), level_(level) {}\n\n    const std::string& name() const noexcept { return name_; }\n    int level() const noexcept { return level_; }\n    void levelUp() noexcept { ++level_; }\n\nprivate:\n    std::string name_;\n    int level_;\n};\n"
        ),
        CppTemplate(
            id = "graph_bfs",
            title = "Graph BFS / Shortest Path",
            defaultFileName = "bfs.cpp",
            description = "Adjacency list + BFS distance array",
            code = "#include <iostream>\n#include <vector>\n#include <queue>\nusing namespace std;\n\nint main() {\n    ios::sync_with_stdio(false);\n    cin.tie(nullptr);\n    int n, m;\n    if (!(cin >> n >> m)) return 0;\n    vector<vector<int>> adj(n + 1);\n    for (int i = 0; i < m; ++i) {\n        int u, v;\n        cin >> u >> v;\n        adj[u].push_back(v);\n        adj[v].push_back(u);\n    }\n    vector<int> dist(n + 1, -1);\n    queue<int> q;\n    dist[1] = 0;\n    q.push(1);\n    while (!q.empty()) {\n        int u = q.front(); q.pop();\n        for (int v : adj[u]) {\n            if (dist[v] == -1) {\n                dist[v] = dist[u] + 1;\n                q.push(v);\n            }\n        }\n    }\n    for (int i = 1; i <= n; ++i) cout << i << \": \" << dist[i] << '\\n';\n    return 0;\n}\n"
        ),
        CppTemplate(
            id = "segtree",
            title = "Iterative Segment Tree",
            defaultFileName = "segtree.cpp",
            description = "O(log N) point update & range sum query",
            code = "#include <iostream>\n#include <vector>\nusing namespace std;\n\nstruct SegTree {\n    int n;\n    vector<long long> t;\n    explicit SegTree(int n) : n(n), t(2 * n, 0) {}\n    void update(int p, long long v) {\n        for (t[p += n] = v; p > 1; p >>= 1) t[p >> 1] = t[p] + t[p ^ 1];\n    }\n    long long query(int l, int r) const {\n        long long res = 0;\n        for (l += n, r += n; l < r; l >>= 1, r >>= 1) {\n            if (l & 1) res += t[l++];\n            if (r & 1) res += t[--r];\n        }\n        return res;\n    }\n};\n\nint main() {\n    SegTree st(5);\n    for (int i = 0; i < 5; ++i) st.update(i, (i + 1) * 10);\n    cout << \"Sum [1, 4): \" << st.query(1, 4) << '\\n';\n    return 0;\n}\n"
        ),
        CppTemplate(
            id = "cmake",
            title = "CMakeLists.txt",
            defaultFileName = "CMakeLists.txt",
            description = "Modern CMake 3.20+ C++23 build file",
            code = "cmake_minimum_required(VERSION 3.20)\nproject(GlassCodeApp LANGUAGES CXX)\n\nset(CMAKE_CXX_STANDARD 23)\nset(CMAKE_CXX_STANDARD_REQUIRED ON)\n\nadd_executable(app main.cpp)\ntarget_include_directories(app PRIVATE include)\n"
        )
    )
}
