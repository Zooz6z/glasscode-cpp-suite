package com.zeyadsaber.glasscodecpp.compiler

import kotlin.math.abs

/**
 * Built-in 100% Offline C++ Static Linter & Lightweight Subset Evaluator.
 * Runs completely on-device with zero internet and zero Termux dependency.
 * Clearly reports when full C++23 features require Termux ARM64 clang++ or Cloud GCC.
 */
object OfflineCppEngine {

    fun lintCode(code: String): List<String> {
        val issues = mutableListOf<String>()
        var braces = 0
        var parens = 0
        var brackets = 0
        var inBlockComment = false
        val lines = code.lines()

        for ((idx, rawLine) in lines.withIndex()) {
            val lineNo = idx + 1
            var inStr = false
            var inChar = false
            var i = 0
            while (i < rawLine.length) {
                val c = rawLine[i]
                if (inBlockComment) {
                    if (c == '*' && i + 1 < rawLine.length && rawLine[i + 1] == '/') {
                        inBlockComment = false
                        i += 2
                    } else i++
                    continue
                }
                if (!inStr && !inChar && c == '/' && i + 1 < rawLine.length && rawLine[i + 1] == '/') break
                if (!inStr && !inChar && c == '/' && i + 1 < rawLine.length && rawLine[i + 1] == '*') {
                    inBlockComment = true
                    i += 2
                    continue
                }
                if (!inChar && c == '"' && (i == 0 || rawLine[i - 1] != '\\')) {
                    inStr = !inStr
                } else if (!inStr && c == '\'' && (i == 0 || rawLine[i - 1] != '\\')) {
                    inChar = !inChar
                } else if (!inStr && !inChar) {
                    when (c) {
                        '{' -> braces++
                        '}' -> {
                            braces--
                            if (braces < 0) issues.add("Line $lineNo: Unexpected closing brace '}'")
                        }
                        '(' -> parens++
                        ')' -> {
                            parens--
                            if (parens < 0) issues.add("Line $lineNo: Unexpected closing parenthesis ')'")
                        }
                        '[' -> brackets++
                        ']' -> {
                            brackets--
                            if (brackets < 0) issues.add("Line $lineNo: Unexpected closing bracket ']'")
                        }
                    }
                }
                i++
            }
            if (inStr) issues.add("Line $lineNo: Unterminated string literal")
        }

        if (braces > 0) issues.add("EOF: Missing $braces closing brace(s) '}'")
        if (parens > 0) issues.add("EOF: Missing $parens closing parenthesis ')'")
        if (brackets > 0) issues.add("EOF: Missing $brackets closing bracket ']'")
        if (inBlockComment) issues.add("EOF: Unterminated /* block comment")

        if ((code.contains("cout") || code.contains("cin")) &&
            !code.contains("<iostream>") && !code.contains("<bits/stdc++.h>")
        ) {
            issues.add("Warning: Uses cout/cin without #include <iostream>")
        }
        return issues
    }

    fun evaluateSubset(code: String, stdinText: String): CompileResult {
        val t0 = System.currentTimeMillis()
        val lint = lintCode(code)
        val hardErrors = lint.filterNot { it.startsWith("Warning:") }
        if (hardErrors.isNotEmpty()) {
            return CompileResult(
                engineName = "Offline Built-in Analyzer",
                exitCode = 1,
                stdout = "",
                stderr = "",
                compilerDiagnostics = hardErrors.joinToString("\n"),
                elapsedMs = System.currentTimeMillis() - t0
            )
        }

        val mainStart = Regex("int\\s+main\\s*\\([^)]*\\)\\s*\\{").find(code)
        if (mainStart == null) {
            return CompileResult(
                engineName = "Offline Built-in Evaluator",
                exitCode = 1,
                stdout = "",
                stderr = "No 'int main()' entry point found.",
                compilerDiagnostics = lint.joinToString("\n"),
                elapsedMs = System.currentTimeMillis() - t0
            )
        }

        val tokens = ArrayDeque(stdinText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() })
        val vars = linkedMapOf<String, Any>()
        val stdout = StringBuilder()
        val warnings = mutableListOf<String>()
        warnings.addAll(lint)

        // Extract main body lines
        val bodyText = extractBraceBlock(code, mainStart.range.last)
        val statements = bodyText.lines().map { it.substringBefore("//").trim() }.filter { it.isNotEmpty() }

        var idx = 0
        var unsupportedFound = false
        while (idx < statements.size) {
            val line = statements[idx]
            when {
                line.startsWith("ios::") || line.startsWith("cin.tie") || line.startsWith("using ") -> Unit
                line.startsWith("return ") -> break
                // Simple cout << ... ;
                line.startsWith("cout") || line.startsWith("std::cout") -> {
                    val expr = line.substringAfter("<<").trimEnd(';').trim()
                    val parts = splitTopLevelStream(expr)
                    for (p in parts) {
                        val t = p.trim()
                        when {
                            t == "endl" || t == "std::endl" -> stdout.append('\n')
                            t.startsWith("\"") && t.endsWith("\"") -> stdout.append(unescape(t.substring(1, t.length - 1)))
                            t.startsWith("'") && t.endsWith("'") -> stdout.append(unescape(t.substring(1, t.length - 1)))
                            else -> stdout.append(evalExpr(t, vars))
                        }
                    }
                }
                // Simple cin >> a >> b;
                line.startsWith("cin") || line.startsWith("std::cin") -> {
                    val expr = line.substringAfter(">>").trimEnd(';').trim()
                    for (vName in expr.split(">>").map { it.trim() }) {
                        val tok = tokens.removeFirstOrNull() ?: "0"
                        vars[vName] = tok.toLongOrNull() ?: tok.toDoubleOrNull() ?: tok
                    }
                }
                // Variable declarations: int/long long/double/string/auto x = expr;
                Regex("^(int|long\\s+long|long|double|float|auto|string|std::string|bool)\\s+([A-Za-z_]\\w*)\\s*(=\\s*(.+))?;$").matches(line) -> {
                    val m = Regex("^(int|long\\s+long|long|double|float|auto|string|std::string|bool)\\s+([A-Za-z_]\\w*)\\s*(?:=\\s*(.+))?;$").find(line)!!
                    val name = m.groupValues[2]
                    val rhs = m.groupValues[3].trim()
                    vars[name] = if (rhs.isEmpty()) 0L else evalExpr(rhs, vars)
                }
                // Assignment: x = expr;
                Regex("^([A-Za-z_]\\w*)\\s*=\\s*(.+);$").matches(line) -> {
                    val m = Regex("^([A-Za-z_]\\w*)\\s*=\\s*(.+);$").find(line)!!
                    vars[m.groupValues[1]] = evalExpr(m.groupValues[2].trim(), vars)
                }
                line == "{" || line == "}" -> Unit
                else -> unsupportedFound = true
            }
            idx++
        }

        if (unsupportedFound) {
            warnings.add(
                "Note: Built-in Evaluator handles basic offline C++ (cout/cin/variables/math). " +
                    "For full C++23 STL, ranges, loops & multi-file headers offline, switch to 'Offline Termux clang++' (pkg install clang) or 'Auto' mode."
            )
        }

        return CompileResult(
            engineName = "Offline Built-in Evaluator",
            exitCode = 0,
            stdout = stdout.toString(),
            stderr = "",
            compilerDiagnostics = warnings.joinToString("\n"),
            elapsedMs = System.currentTimeMillis() - t0
        )
    }

    private fun extractBraceBlock(code: String, openBraceIdx: Int): String {
        var depth = 0
        val sb = StringBuilder()
        for (i in openBraceIdx until code.length) {
            val c = code[i]
            if (c == '{') {
                depth++
                if (depth == 1) continue
            } else if (c == '}') {
                depth--
                if (depth == 0) break
            }
            if (depth >= 1) sb.append(c)
        }
        return sb.toString()
    }

    private fun splitTopLevelStream(expr: String): List<String> {
        val parts = mutableListOf<String>()
        val cur = StringBuilder()
        var inStr = false
        var i = 0
        while (i < expr.length) {
            val c = expr[i]
            if (c == '"' && (i == 0 || expr[i - 1] != '\\')) inStr = !inStr
            if (!inStr && c == '<' && i + 1 < expr.length && expr[i + 1] == '<') {
                parts.add(cur.toString())
                cur.clear()
                i += 2
            } else {
                cur.append(c)
                i++
            }
        }
        if (cur.isNotEmpty()) parts.add(cur.toString())
        return parts
    }

    private fun evalExpr(raw: String, vars: Map<String, Any>): Any {
        val s = raw.trim()
        if (s == "__cplusplus") return 202302L
        if (s.startsWith("\"") && s.endsWith("\"")) return unescape(s.substring(1, s.length - 1))
        if (s.toLongOrNull() != null) return s.toLong()
        if (s.toDoubleOrNull() != null) return s.toDouble()
        vars[s]?.let { return it }

        // Basic binary arithmetic: +, -, *, /, %
        for (op in listOf("+", "-", "*", "/", "%")) {
            val pos = s.lastIndexOf(op)
            if (pos > 0) {
                val l = evalExpr(s.substring(0, pos), vars).toString().toDoubleOrNull()
                val r = evalExpr(s.substring(pos + 1), vars).toString().toDoubleOrNull()
                if (l != null && r != null) {
                    val res = when (op) {
                        "+" -> l + r
                        "-" -> l - r
                        "*" -> l * r
                        "/" -> if (abs(r) < 1e-12) 0.0 else l / r
                        "%" -> if (r.toLong() == 0L) 0.0 else (l.toLong() % r.toLong()).toDouble()
                        else -> 0.0
                    }
                    return if (res % 1.0 == 0.0) res.toLong() else res
                }
            }
        }
        return s
    }

    private fun unescape(s: String): String {
        return s.replace("\\n", "\n").replace("\\t", "\t").replace("\\\"", "\"").replace("\\\\", "\\")
    }
}
