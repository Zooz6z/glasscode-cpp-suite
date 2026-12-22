package com.zeyadsaber.glasscodecpp.editor

import android.os.Bundle
import com.zeyadsaber.glasscodecpp.extensions.VsixSnippet
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager
import io.github.rosemoe.sora.lang.analysis.SimpleAnalyzeManager
import io.github.rosemoe.sora.lang.completion.CompletionHelper
import io.github.rosemoe.sora.lang.completion.CompletionItemKind
import io.github.rosemoe.sora.lang.completion.CompletionPublisher
import io.github.rosemoe.sora.lang.completion.SimpleCompletionItem
import io.github.rosemoe.sora.lang.styling.MappedSpans
import io.github.rosemoe.sora.lang.styling.Styles
import io.github.rosemoe.sora.lang.styling.TextStyle
import io.github.rosemoe.sora.text.CharPosition
import io.github.rosemoe.sora.text.ContentReference
import io.github.rosemoe.sora.util.MyCharacter
import io.github.rosemoe.sora.widget.SymbolPairMatch
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

class CppGlassLanguage(
    @Volatile var autoCompleteEnabled: Boolean = true,
    @Volatile var customSnippets: List<VsixSnippet> = emptyList(),
    @Volatile var projectSymbolsProvider: () -> Set<String> = { emptySet() }
) : EmptyLanguage() {

    private val analyzer = CppSyntaxAnalyzer()
    private val pairs = SymbolPairMatch.DefaultSymbolPairs()

    override fun getAnalyzeManager(): AnalyzeManager = analyzer

    override fun getSymbolPairs(): SymbolPairMatch = pairs

    override fun useTab(): Boolean = false

    override fun requireAutoComplete(
        content: ContentReference,
        position: CharPosition,
        publisher: CompletionPublisher,
        extraArguments: Bundle
    ) {
        if (!autoCompleteEnabled) return
        val prefix = CompletionHelper.computePrefix(content, position) { ch ->
            MyCharacter.isJavaIdentifierPart(ch) || ch == '#' || ch == ':'
        }
        if (prefix.isEmpty()) return
        val lower = prefix.lowercase()
        val seen = HashSet<String>()

        // 1. Imported .vsix snippets
        for (snip in customSnippets) {
            if (snip.prefix.lowercase().startsWith(lower) && seen.add("snip:${snip.prefix}")) {
                publisher.addItem(
                    SimpleCompletionItem(
                        snip.prefix,
                        "VSIX Snippet • ${snip.description}",
                        prefix.length,
                        snip.body
                    ).kind(CompletionItemKind.Snippet)
                )
            }
        }

        // 2. Built-in C++23 & Competitive Programming Snippets
        for ((trigger, desc, body) in BUILTIN_SNIPPETS) {
            if (trigger.lowercase().startsWith(lower) && seen.add("bs:$trigger")) {
                publisher.addItem(
                    SimpleCompletionItem(trigger, desc, prefix.length, body)
                        .kind(CompletionItemKind.Snippet)
                )
            }
        }

        // 3. C++23 Keywords
        for (kw in CPP_KEYWORDS) {
            if (kw.startsWith(lower) && kw != prefix && seen.add("kw:$kw")) {
                publisher.addItem(
                    SimpleCompletionItem(kw, "C++ Keyword", prefix.length, kw)
                        .kind(CompletionItemKind.Keyword)
                )
            }
        }

        // 4. STL Types & Standard Identifiers
        for (stl in CPP_STL_TYPES) {
            if (stl.lowercase().startsWith(lower) && stl != prefix && seen.add("stl:$stl")) {
                publisher.addItem(
                    SimpleCompletionItem(stl, "STL / C++23", prefix.length, stl)
                        .kind(CompletionItemKind.Class)
                )
            }
        }

        // 5. Dynamic Identifiers from current file + open project files
        val localIds = extractIdentifiers(content.reference.toString())
        val allIds = localIds + projectSymbolsProvider()
        for (id in allIds) {
            if (id.length >= 2 && id.lowercase().startsWith(lower) && id != prefix && seen.add("id:$id")) {
                publisher.addItem(
                    SimpleCompletionItem(id, "Project Symbol", prefix.length, id)
                        .kind(CompletionItemKind.Identifier)
                )
            }
        }
    }

    private class CppSyntaxAnalyzer : SimpleAnalyzeManager<Void?>() {
        override fun analyze(text: StringBuilder, delegate: Delegate<Void?>): Styles {
            val styles = Styles()
            val spans = MappedSpans.Builder()
            val src = text.toString()
            val lines = src.split('\n')

            var inBlockComment = false

            for (lineIdx in lines.indices) {
                if (delegate.isCancelled) break
                val line = lines[lineIdx]
                val len = line.length
                var i = 0

                if (len == 0) {
                    spans.addIfNeeded(lineIdx, 0, TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL))
                    continue
                }

                // Preprocessor directive check (#include, #define, #pragma, etc.)
                val trimmedStart = line.indexOfFirst { !it.isWhitespace() }
                if (!inBlockComment && trimmedStart >= 0 && line[trimmedStart] == '#') {
                    spans.addIfNeeded(lineIdx, 0, TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL))
                    spans.addIfNeeded(lineIdx, trimmedStart, TextStyle.makeStyle(EditorColorScheme.ANNOTATION, 0, true, false, false))
                    val angleStart = line.indexOf('<', trimmedStart)
                    val quoteStart = line.indexOf('"', trimmedStart)
                    val litStart = when {
                        angleStart >= 0 && quoteStart >= 0 -> minOf(angleStart, quoteStart)
                        angleStart >= 0 -> angleStart
                        quoteStart >= 0 -> quoteStart
                        else -> -1
                    }
                    if (litStart > trimmedStart) {
                        spans.addIfNeeded(lineIdx, litStart, TextStyle.makeStyle(EditorColorScheme.LITERAL))
                    }
                    continue
                }

                while (i < len) {
                    if (inBlockComment) {
                        spans.addIfNeeded(lineIdx, i, TextStyle.makeStyle(EditorColorScheme.COMMENT, 0, false, true, false))
                        val endIdx = line.indexOf("*/", i)
                        if (endIdx >= 0) {
                            i = endIdx + 2
                            inBlockComment = false
                        } else {
                            i = len
                        }
                        continue
                    }

                    val ch = line[i]
                    when {
                        // Single-line comment
                        ch == '/' && i + 1 < len && line[i + 1] == '/' -> {
                            spans.addIfNeeded(lineIdx, i, TextStyle.makeStyle(EditorColorScheme.COMMENT, 0, false, true, false))
                            i = len
                        }
                        // Block comment start
                        ch == '/' && i + 1 < len && line[i + 1] == '*' -> {
                            spans.addIfNeeded(lineIdx, i, TextStyle.makeStyle(EditorColorScheme.COMMENT, 0, false, true, false))
                            inBlockComment = true
                            i += 2
                        }
                        // String or char literal
                        ch == '"' || ch == '\'' -> {
                            spans.addIfNeeded(lineIdx, i, TextStyle.makeStyle(EditorColorScheme.LITERAL))
                            val quote = ch
                            i++
                            while (i < len) {
                                if (line[i] == '\\' && i + 1 < len) {
                                    i += 2
                                } else if (line[i] == quote) {
                                    i++
                                    break
                                } else {
                                    i++
                                }
                            }
                        }
                        // Numeric literal
                        ch.isDigit() -> {
                            spans.addIfNeeded(lineIdx, i, TextStyle.makeStyle(EditorColorScheme.LITERAL))
                            i++
                            while (i < len && (line[i].isLetterOrDigit() || line[i] == '.' || line[i] == '\'' || line[i] == '_')) {
                                i++
                            }
                        }
                        // Identifier / Keyword / STL Type / Function call
                        ch.isLetter() || ch == '_' -> {
                            val start = i
                            i++
                            while (i < len && (line[i].isLetterOrDigit() || line[i] == '_')) {
                                i++
                            }
                            val word = line.substring(start, i)
                            var nextNonWs = i
                            while (nextNonWs < len && line[nextNonWs] == ' ') nextNonWs++
                            val isCall = nextNonWs < len && line[nextNonWs] == '('

                            val style = when {
                                word in CPP_KEYWORDS -> TextStyle.makeStyle(EditorColorScheme.KEYWORD, 0, true, false, false)
                                word in CPP_STL_TYPES -> TextStyle.makeStyle(EditorColorScheme.IDENTIFIER_VAR)
                                isCall -> TextStyle.makeStyle(EditorColorScheme.FUNCTION_NAME)
                                else -> TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL)
                            }
                            spans.addIfNeeded(lineIdx, start, style)
                        }
                        // Operators & Punctuation
                        ch in OPERATOR_CHARS -> {
                            spans.addIfNeeded(lineIdx, i, TextStyle.makeStyle(EditorColorScheme.OPERATOR))
                            i++
                        }
                        else -> {
                            spans.addIfNeeded(lineIdx, i, TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL))
                            i++
                        }
                    }
                }
            }

            styles.spans = spans.build()
            return styles
        }
    }

    companion object {
        private val OPERATOR_CHARS = setOf('+', '-', '*', '/', '%', '=', '!', '<', '>', '&', '|', '^', '~', '?', ':', ';', ',', '.', '(', ')', '{', '}', '[', ']')

        val CPP_KEYWORDS = setOf(
            "alignas", "alignof", "and", "and_eq", "asm", "auto", "bitand", "bitor", "bool", "break",
            "case", "catch", "char", "char8_t", "char16_t", "char32_t", "class", "compl", "concept",
            "const", "consteval", "constexpr", "constinit", "const_cast", "continue", "co_await",
            "co_return", "co_yield", "decltype", "default", "delete", "do", "double", "dynamic_cast",
            "else", "enum", "explicit", "export", "extern", "false", "float", "for", "friend", "goto",
            "if", "inline", "int", "long", "mutable", "namespace", "new", "noexcept", "not", "not_eq",
            "nullptr", "operator", "or", "or_eq", "private", "protected", "public", "register",
            "reinterpret_cast", "requires", "return", "short", "signed", "sizeof", "static",
            "static_assert", "static_cast", "struct", "switch", "template", "this", "thread_local",
            "throw", "true", "try", "typedef", "typeid", "typename", "union", "unsigned", "using",
            "virtual", "void", "volatile", "wchar_t", "while", "xor", "xor_eq", "override", "final"
        )

        val CPP_STL_TYPES = setOf(
            "std", "string", "string_view", "vector", "array", "deque", "list", "forward_list",
            "set", "multiset", "unordered_set", "map", "multimap", "unordered_map",
            "stack", "queue", "priority_queue", "pair", "tuple", "bitset", "optional", "variant", "any",
            "span", "expected", "shared_ptr", "unique_ptr", "weak_ptr", "function", "thread", "mutex",
            "atomic", "future", "promise", "chrono", "ranges", "views", "filesystem",
            "cout", "cin", "cerr", "clog", "endl", "getline", "stringstream", "ifstream", "ofstream",
            "size_t", "int8_t", "int16_t", "int32_t", "int64_t", "uint8_t", "uint16_t", "uint32_t", "uint64_t",
            "sort", "stable_sort", "lower_bound", "upper_bound", "binary_search", "accumulate",
            "min", "max", "minmax", "swap", "reverse", "unique", "next_permutation", "gcd", "lcm",
            "make_pair", "make_tuple", "make_shared", "make_unique", "move", "forward", "printf", "scanf"
        )

        val BUILTIN_SNIPPETS = listOf(
            Triple("main", "C++23 main() entry", "int main() {\n    ios::sync_with_stdio(false);\n    cin.tie(nullptr);\n\n    return 0;\n}"),
            Triple("fastio", "Fast I/O setup", "ios::sync_with_stdio(false);\ncin.tie(nullptr);"),
            Triple("fori", "Indexed for loop", "for (int i = 0; i < n; ++i) {\n    \n}"),
            Triple("forj", "Nested j loop", "for (int j = 0; j < m; ++j) {\n    \n}"),
            Triple("foreach", "Range-based for", "for (const auto& x : container) {\n    \n}"),
            Triple("inc", "#include <iostream>", "#include <iostream>"),
            Triple("bits", "#include <bits/stdc++.h>", "#include <bits/stdc++.h>"),
            Triple("vec", "std::vector<long long>", "vector<long long> a(n);"),
            Triple("all", "begin/end range", "a.begin(), a.end()"),
            Triple("cout", "Print line to stdout", "cout <<  << '\\n';"),
            Triple("class", "C++ Class skeleton", "class MyClass {\npublic:\n    MyClass() = default;\nprivate:\n    \n};"),
            Triple("struct", "C++ Struct skeleton", "struct Node {\n    int val = 0;\n};"),
            Triple("lambda", "C++ Lambda expression", "[&](auto x) {\n    return x;\n}"),
            Triple("pragma", "Header guard #pragma once", "#pragma once\n")
        )

        fun extractIdentifiers(code: String): Set<String> {
            val regex = Regex("\\b[A-Za-z_][A-Za-z0-9_]{1,40}\\b")
            return regex.findAll(code).map { it.value }.filter { it !in CPP_KEYWORDS }.toSet()
        }

        fun formatCppCode(raw: String, indentSpaces: Int = 4): String {
            val unit = " ".repeat(indentSpaces.coerceIn(2, 8))
            val out = StringBuilder()
            var depth = 0
            for (rawLine in raw.lines()) {
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty()) {
                    out.append('\n')
                    continue
                }
                val startsClosing = trimmed.startsWith("}")
                val isLabel = trimmed.endsWith(":") && (
                    trimmed.startsWith("public:") || trimmed.startsWith("private:") ||
                        trimmed.startsWith("protected:") || trimmed.startsWith("case ") || trimmed.startsWith("default:")
                    )
                val isPreprocessor = trimmed.startsWith("#")

                if (startsClosing && depth > 0) depth--
                val effectiveDepth = when {
                    isPreprocessor -> 0
                    isLabel -> (depth - 1).coerceAtLeast(0)
                    else -> depth
                }
                out.append(unit.repeat(effectiveDepth)).append(trimmed).append('\n')

                // Count net braces outside strings/comments
                var inStr = false
                var i = 0
                while (i < trimmed.length) {
                    val c = trimmed[i]
                    if (c == '/' && i + 1 < trimmed.length && trimmed[i + 1] == '/' && !inStr) break
                    if (c == '"' && (i == 0 || trimmed[i - 1] != '\\')) inStr = !inStr
                    if (!inStr) {
                        if (c == '{') depth++
                        else if (c == '}' && !(startsClosing && i == 0)) depth = (depth - 1).coerceAtLeast(0)
                    }
                    i++
                }
            }
            return out.toString().trimEnd() + "\n"
        }
    }
}
