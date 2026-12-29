/*
 * PatchworkToolbox — shulker-box file import (added on top of Lumina
 * Client, GPL-3.0-or-later; UNTESTED on device).
 *
 * Accepts the .txt/.lua box files people share for the old Toolbox:
 *   - pure Mojangson/SNBT or JSON text
 *   - Lua files embedding the data as a table literal
 *     (return {...}, local box = {...}, assignment, ...)
 *   - Lua files embedding SNBT/JSON inside string literals,
 *     including ".." concatenation of string pieces
 * The largest/best-scoring parseable fragment wins. Lua code is only
 * scanned as text; it is NEVER executed.
 */
package com.project.lumina.client.game.module.impl.misc.toolbox

object BoxFileParser {

    data class Result(
        val root: NbtNode,
        val interpreted: NbtTree.Interpreted,
        /** How the data was found, for the preview line. */
        val sourceDescription: String
    )

    sealed class Outcome {
        data class Ok(val result: Result) : Outcome()
        data class Failed(val chineseError: String) : Outcome()
    }

    private data class Candidate(
        val node: NbtNode,
        val score: Int,
        val description: String
    )

    private const val MAX_TEXT = 8 * 1024 * 1024
    private const val MAX_BRACE_ATTEMPTS = 400

    fun parse(fileName: String, rawText: String): Outcome {
        if (rawText.isBlank()) {
            return Outcome.Failed("文件是空的。期望内容：潜影盒的 Mojangson/SNBT、JSON，或 lua 里嵌的表/字符串。")
        }
        if (rawText.length > MAX_TEXT) {
            return Outcome.Failed("文件太大（${rawText.length / 1024}KB，上限 8MB），不像盒子文件。")
        }
        // Strip BOM / zero-width noise some editors add.
        val text = rawText.trimStart('\uFEFF', '\u200B').trim()
        val candidates = mutableListOf<Candidate>()
        var firstError: String? = null

        fun tryParse(fragment: String, description: String) {
            val trimmed = fragment.trim()
            if (trimmed.length < 2) return
            try {
                val node = MojangsonParser(trimmed).parseRoot("Root")
                if (node.kind == NbtKind.COMPOUND || node.kind == NbtKind.LIST) {
                    candidates += Candidate(node, score(node, trimmed.length), description)
                }
            } catch (e: NbtParseException) {
                if (firstError == null) {
                    firstError = "${e.message}（${e.locationIn(trimmed)}）"
                }
            } catch (e: StackOverflowError) {
                if (firstError == null) firstError = "嵌套太深，解析放弃"
            }
        }

        // 1) Whole file as SNBT/JSON/Lua table.
        tryParse(text, "整个文件")
        // 2) Common wrappers: return {...} / local x = ... / x = ...
        val unwrapped = unwrapAssignment(text)
        if (unwrapped != null && unwrapped != text) {
            tryParse(unwrapped, "return/赋值后的内容")
        }
        // 3) String literals inside Lua (and ".." concatenations).
        val strings = extractStringLiterals(text)
        for (s in strings) {
            if (s.contains('{')) tryParse(s, "lua 字符串里的 SNBT/JSON")
        }
        if (strings.size in 2..200) {
            val joined = strings.joinToString("")
            if (joined.contains('{') && joined.length <= MAX_TEXT) {
                tryParse(joined, "lua 字符串拼接后")
            }
        }
        // 4) Balanced {...} fragments anywhere (largest first).
        if (candidates.none { it.score >= GOOD_SCORE }) {
            for (fragment in balancedFragments(text)) {
                tryParse(fragment, "文件中的 {...} 片段")
                if (candidates.any { it.score >= GOOD_SCORE }) break
            }
        }

        val best = candidates.maxWithOrNull(
            compareBy<Candidate> { it.score }
        ) ?: return Outcome.Failed(
            "没解析出盒子数据。第一处报错：${firstError ?: "没有找到 {...} 结构"}。" +
                "期望格式：纯 Mojangson/SNBT（如 {Name:\"minecraft:shulker_box\",Count:1b,tag:{Items:[...]}}）、" +
                "JSON，或 lua 里 return/赋值一个表、或把 SNBT 放在字符串里。" +
                "注意：本工具只解析数据，不会运行 lua 代码；" +
                "如果文件靠运行 lua 函数现场拼数据（循环/变量运算），请先在原 Toolbox 里导出成纯数据再导入。"
        )
        val interpreted = NbtTree.interpret(best.node)
        if (interpreted.identifier == null) {
            return Outcome.Failed(
                "解析出了数据（${best.description}），但当物品读失败：" +
                    interpreted.warnings.joinToString("；") +
                    "。期望根节点含 Name/id、Count、tag 等字段。"
            )
        }
        return Outcome.Ok(Result(best.node, interpreted, best.description))
    }

    private const val GOOD_SCORE = 1000

    /** Prefer fragments that look like items and are large. */
    private fun score(node: NbtNode, textLength: Int): Int {
        var s = minOf(textLength, 200_000) / 100
        fun hasKey(n: NbtNode, key: String): Boolean =
            n.kind == NbtKind.COMPOUND && n.child(key) != null
        if (hasKey(node, "Name") || hasKey(node, "id")) s += 500
        if (hasKey(node, "tag") || hasKey(node, "Tag")) s += 300
        if (hasKey(node, "Count")) s += 200
        if (hasKey(node, "Block")) s += 100
        if (hasKey(node, "Items")) s += 400
        val tag = node.child("tag") ?: node.child("Tag")
        if (tag != null && hasKey(tag, "Items")) s += 400
        if (node.kind == NbtKind.LIST) s += 50
        return s
    }

    /** Strip leading `return`, `local name =`, `name =`, `name = [[` etc. */
    private fun unwrapAssignment(text: String): String? {
        var t = text.trim()
        // Drop leading Lua comments.
        while (t.startsWith("--")) {
            val nl = t.indexOf('\n')
            if (nl < 0) return null
            t = t.substring(nl + 1).trim()
        }
        val returnMatch = Regex("(?s)^return\\s+(.*)$").matchEntire(t)
        if (returnMatch != null) return returnMatch.groupValues[1].trim().removeSuffix(";")
        val assignMatch = Regex("(?s)^(local\\s+)?[A-Za-z_]\\w*(\\s*\\.\\s*[A-Za-z_]\\w*)*\\s*=\\s*(.*)$")
            .matchEntire(t)
        if (assignMatch != null) return assignMatch.groupValues[3].trim().removeSuffix(";")
        return null
    }

    /**
     * All string literal contents in file order: "...", '...', [[...]].
     * Escapes are decoded the same way the SNBT parser decodes them.
     */
    private fun extractStringLiterals(text: String): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < text.length && out.size < 500) {
            val c = text[i]
            when {
                c == '-' && text.getOrNull(i + 1) == '-' -> {
                    // Skip Lua comments so quoted text inside isn't picked.
                    if (text.startsWith("--[[", i)) {
                        val end = text.indexOf("]]", i + 4)
                        i = if (end < 0) text.length else end + 2
                    } else {
                        val end = text.indexOf('\n', i)
                        i = if (end < 0) text.length else end + 1
                    }
                }
                text.startsWith("[[", i) -> {
                    val end = text.indexOf("]]", i + 2)
                    if (end < 0) break
                    out += text.substring(i + 2, end).removePrefix("\n")
                    i = end + 2
                }
                c == '"' || c == '\'' -> {
                    val sb = StringBuilder()
                    i++
                    var closed = false
                    while (i < text.length) {
                        val ch = text[i++]
                        when {
                            ch == c -> { closed = true; break }
                            ch == '\\' && i < text.length -> {
                                when (val e = text[i++]) {
                                    'n' -> sb.append('\n')
                                    't' -> sb.append('\t')
                                    'r' -> sb.append('\r')
                                    'u' -> {
                                        val hex = text.substring(i, minOf(i + 4, text.length))
                                        val code = hex.toIntOrNull(16)
                                        if (code != null && hex.length == 4) {
                                            sb.append(code.toChar()); i += 4
                                        } else sb.append('u')
                                    }
                                    else -> sb.append(e)
                                }
                            }
                            ch == '\n' && c == '\'' -> break // unterminated
                            else -> sb.append(ch)
                        }
                    }
                    if (closed && sb.isNotEmpty()) out += sb.toString()
                }
                else -> i++
            }
        }
        return out
    }

    /**
     * Balanced {...} substrings, largest first, ignoring braces inside
     * strings/comments. Bounded attempts so huge lua files stay fast.
     */
    private fun balancedFragments(text: String): List<String> {
        val starts = mutableListOf<Int>()
        var i = 0
        while (i < text.length && starts.size < MAX_BRACE_ATTEMPTS) {
            when {
                text.startsWith("--[[", i) || text.startsWith("[[", i) -> {
                    val end = text.indexOf("]]", i + 2)
                    i = if (end < 0) text.length else end + 2
                }
                text[i] == '"' || text[i] == '\'' -> {
                    val quote = text[i++]
                    while (i < text.length) {
                        val ch = text[i++]
                        if (ch == '\\') i++
                        else if (ch == quote) break
                    }
                }
                text[i] == '{' -> { starts += i; i++ }
                else -> i++
            }
        }
        val fragments = mutableListOf<String>()
        for (start in starts) {
            var depth = 0
            var j = start
            var inString: Char? = null
            while (j < text.length) {
                val ch = text[j]
                when {
                    inString != null -> {
                        if (ch == '\\') j++
                        else if (ch == inString) inString = null
                    }
                    ch == '"' || ch == '\'' -> inString = ch
                    ch == '{' -> depth++
                    ch == '}' -> {
                        depth--
                        if (depth == 0) break
                    }
                }
                j++
            }
            if (depth == 0 && j < text.length) {
                fragments += text.substring(start, j + 1)
            }
        }
        return fragments.sortedByDescending { it.length }.take(60)
    }
}
