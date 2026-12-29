/*
 * PatchworkToolbox — editable NBT tree + Mojangson (SNBT) text
 * parser/printer (added on top of Lumina Client, GPL-3.0-or-later;
 * UNTESTED on device).
 *
 * The tree mirrors the old Toolbox editor shape: a Root compound with
 * Name / Count / Damage / WasPickedUp / Block / tag children. Only
 * Name (or Block.name), Count, Damage and tag are applied back to an
 * ItemData; Block/WasPickedUp are shown for familiarity and ignored
 * on apply (reported to the user).
 *
 * The text parser is deliberately lenient so one code path covers
 * Mojangson/SNBT, JSON and Lua table literals (box files): ':' or
 * '=' separators, quoted/bare/[bracketed] keys, single/double/long
 * bracket strings, number suffixes b/s/l/f/d, true/false, typed
 * arrays [B;..]/[I;..]/[L;..], trailing commas, -- and // comments.
 * It only parses data; Lua code is never executed.
 */
package com.project.lumina.client.game.module.impl.misc.toolbox

import org.cloudburstmc.nbt.NbtList
import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtMapBuilder
import org.cloudburstmc.nbt.NbtType
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData

enum class NbtKind(val badge: String, val chinese: String) {
    COMPOUND("C", "复合标签 Compound"),
    LIST("L", "列表 List"),
    BYTE("B", "字节 Byte"),
    SHORT("S", "短整型 Short"),
    INT("I", "整型 Int"),
    LONG("Lg", "长整型 Long"),
    FLOAT("F", "单精度 Float"),
    DOUBLE("D", "双精度 Double"),
    STRING("T", "字符串 String"),
    BYTE_ARRAY("BA", "字节数组 ByteArray"),
    INT_ARRAY("IA", "整型数组 IntArray"),
    LONG_ARRAY("LA", "长整型数组 LongArray");

    val isContainer: Boolean get() = this == COMPOUND || this == LIST
}

/**
 * One editable NBT node. Container children live in [children];
 * scalar/array payload in [value] (Byte/Short/Int/Long/Float/Double/
 * String/ByteArray/IntArray/LongArray). List children are named by
 * index ("[0]") and must all share [listElementKind] when known.
 */
class NbtNode(
    var name: String,
    var kind: NbtKind,
    var value: Any? = null,
    val children: MutableList<NbtNode> = mutableListOf(),
    var listElementKind: NbtKind? = null
) {
    fun child(name: String): NbtNode? = children.firstOrNull { it.name == name }

    fun deepCopy(): NbtNode = NbtNode(
        name, kind,
        when (val v = value) {
            is ByteArray -> v.copyOf()
            is IntArray -> v.copyOf()
            is LongArray -> v.copyOf()
            else -> v
        },
        children.map { it.deepCopy() }.toMutableList(),
        listElementKind
    )

    /** Short scalar preview for a tree row; containers show child count. */
    fun preview(): String = when (kind) {
        NbtKind.COMPOUND -> "{${children.size} 项}"
        NbtKind.LIST -> "[${children.size} 项]"
        NbtKind.BYTE_ARRAY -> "[${(value as? ByteArray)?.size ?: 0} 字节]"
        NbtKind.INT_ARRAY -> "[${(value as? IntArray)?.size ?: 0} 个Int]"
        NbtKind.LONG_ARRAY -> "[${(value as? LongArray)?.size ?: 0} 个Long]"
        NbtKind.STRING -> value?.toString() ?: ""
        else -> value?.toString() ?: ""
    }

    /** Editable text form of a scalar/array value (no type suffix). */
    fun valueText(): String = when (val v = value) {
        is ByteArray -> v.joinToString(",")
        is IntArray -> v.joinToString(",")
        is LongArray -> v.joinToString(",")
        null -> ""
        else -> v.toString()
    }

    companion object {
        fun compound(name: String, children: List<NbtNode> = emptyList()) =
            NbtNode(name, NbtKind.COMPOUND, null, children.toMutableList())

        fun list(name: String, elementKind: NbtKind?, children: List<NbtNode> = emptyList()) =
            NbtNode(name, NbtKind.LIST, null, children.toMutableList(), elementKind)

        fun scalar(name: String, kind: NbtKind, value: Any?) = NbtNode(name, kind, value)

        fun defaultValue(kind: NbtKind): Any? = when (kind) {
            NbtKind.BYTE -> 0.toByte()
            NbtKind.SHORT -> 0.toShort()
            NbtKind.INT -> 0
            NbtKind.LONG -> 0L
            NbtKind.FLOAT -> 0f
            NbtKind.DOUBLE -> 0.0
            NbtKind.STRING -> ""
            NbtKind.BYTE_ARRAY -> ByteArray(0)
            NbtKind.INT_ARRAY -> IntArray(0)
            NbtKind.LONG_ARRAY -> LongArray(0)
            NbtKind.COMPOUND, NbtKind.LIST -> null
        }

        /** Validate + parse user-typed text for [kind]; error string or value. */
        fun parseValueText(kind: NbtKind, text: String): Pair<Any?, String?> {
            val t = text.trim()
            return try {
                val v: Any? = when (kind) {
                    NbtKind.BYTE -> t.removeSuffix("b").removeSuffix("B").toByte()
                    NbtKind.SHORT -> t.removeSuffix("s").removeSuffix("S").toShort()
                    NbtKind.INT -> t.toInt()
                    NbtKind.LONG -> t.removeSuffix("l").removeSuffix("L").toLong()
                    NbtKind.FLOAT -> t.removeSuffix("f").removeSuffix("F").toFloat()
                    NbtKind.DOUBLE -> t.removeSuffix("d").removeSuffix("D").toDouble()
                    NbtKind.STRING -> text
                    NbtKind.BYTE_ARRAY -> if (t.isEmpty()) ByteArray(0)
                        else t.split(",").map { it.trim().toByte() }.toByteArray()
                    NbtKind.INT_ARRAY -> if (t.isEmpty()) IntArray(0)
                        else t.split(",").map { it.trim().toInt() }.toIntArray()
                    NbtKind.LONG_ARRAY -> if (t.isEmpty()) LongArray(0)
                        else t.split(",").map { it.trim().toLong() }.toLongArray()
                    NbtKind.COMPOUND, NbtKind.LIST ->
                        return null to "复合/列表节点不能直接填值，请展开后编辑子节点"
                }
                v to null
            } catch (e: NumberFormatException) {
                null to when (kind) {
                    NbtKind.BYTE -> "Byte 须是 -128..127 的整数"
                    NbtKind.SHORT -> "Short 须是 -32768..32767 的整数"
                    NbtKind.INT -> "Int 须是整数"
                    NbtKind.LONG -> "Long 须是整数"
                    NbtKind.FLOAT, NbtKind.DOUBLE -> "须是小数，如 1.5"
                    NbtKind.BYTE_ARRAY, NbtKind.INT_ARRAY, NbtKind.LONG_ARRAY ->
                        "数组用英文逗号分隔整数，如 1,2,3"
                    else -> "格式不对"
                }
            }
        }
    }
}

object NbtTree {

    // ---- ItemData <-> Root tree ----

    /** Root tree for a held item, Toolbox-style (Block/Count/tag/...). */
    fun rootFromItem(item: ItemData): NbtNode {
        val children = mutableListOf<NbtNode>()
        children += NbtNode.compound(
            "Block",
            listOf(
                NbtNode.scalar("name", NbtKind.STRING, item.definition.identifier),
                NbtNode.compound("states"),
                NbtNode.scalar("version", NbtKind.INT, 0)
            )
        )
        children += NbtNode.scalar("Count", NbtKind.BYTE, item.count.coerceIn(-128, 127).toByte())
        item.tag?.let { children += nodeFromMap("tag", it) }
            ?: children.add(NbtNode.compound("tag"))
        children += NbtNode.scalar("Damage", NbtKind.SHORT, item.damage.toShort())
        children += NbtNode.scalar("WasPickedUp", NbtKind.BYTE, 0.toByte())
        children += NbtNode.scalar("Name", NbtKind.STRING, item.definition.identifier)
        return NbtNode.compound("Root", children)
    }

    /** Blank editable templates for use before joining / empty-handed. */
    fun template(shulker: Boolean): NbtNode {
        val id = if (shulker) "minecraft:shulker_box" else "minecraft:chest"
        val tagChildren = if (shulker) {
            listOf(NbtNode.list("Items", NbtKind.COMPOUND))
        } else emptyList()
        return NbtNode.compound(
            "Root",
            listOf(
                NbtNode.compound(
                    "Block",
                    listOf(
                        NbtNode.scalar("name", NbtKind.STRING, id),
                        NbtNode.compound("states"),
                        NbtNode.scalar("version", NbtKind.INT, 0)
                    )
                ),
                NbtNode.scalar("Count", NbtKind.BYTE, 1.toByte()),
                NbtNode.compound("tag", tagChildren),
                NbtNode.scalar("Damage", NbtKind.SHORT, 0.toShort()),
                NbtNode.scalar("WasPickedUp", NbtKind.BYTE, 0.toByte()),
                NbtNode.scalar("Name", NbtKind.STRING, id)
            )
        )
    }

    data class Interpreted(
        val identifier: String?,
        val count: Int,
        val damage: Int,
        val tag: NbtMap?,
        val warnings: List<String>,
        val customName: String?,
        val insideCount: Int?
    )

    /**
     * Read a Root/item compound (from the tree editor or a box file)
     * into item fields. Accepts Name/id, Count/count, Damage/damage,
     * tag/Tag, Block.name fallback. A root that is only a tag (has
     * Items/display/ench but no id) defaults to a shulker box with a
     * warning. Unknown root keys are reported, not silently dropped.
     */
    fun interpret(root: NbtNode): Interpreted {
        val warnings = mutableListOf<String>()
        var node = root
        // Unwrap one wrapper level: {item:{...}} / {data:{...}}
        if (node.kind == NbtKind.COMPOUND && node.child("Name") == null &&
            node.child("id") == null && node.children.size == 1
        ) {
            val only = node.children[0]
            if (only.kind == NbtKind.COMPOUND &&
                (only.child("Name") != null || only.child("id") != null ||
                    only.child("tag") != null || only.child("Items") != null)
            ) {
                warnings += "已自动展开外层 ${only.name} 节点"
                node = only
            }
        }
        if (node.kind == NbtKind.LIST) {
            warnings += "文件是列表，已作为潜影盒 Items 内容处理"
            val tag = NbtNode.compound(
                "tag",
                listOf(NbtNode.list("Items", NbtKind.COMPOUND, node.children))
            )
            return finish("minecraft:shulker_box", 1, 0, tag, warnings)
        }
        if (node.kind != NbtKind.COMPOUND) {
            return Interpreted(null, 1, 0, null,
                listOf("根节点不是复合标签 Compound，无法当物品解析"), null, null)
        }
        val nameNode = node.child("Name") ?: node.child("id") ?: node.child("Id")
        val blockName = node.child("Block")?.child("name")?.value as? String
        var identifier = (nameNode?.value as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: blockName?.trim()?.takeIf { it.isNotEmpty() }
        val tagNode = node.child("tag") ?: node.child("Tag")
        val looksLikeTag = tagNode == null &&
            (node.child("Items") != null || node.child("display") != null ||
                node.child("ench") != null)
        val effectiveTag: NbtNode? = when {
            tagNode != null -> tagNode
            looksLikeTag -> NbtNode.compound("tag", node.children.toList())
            else -> null
        }
        if (identifier == null) {
            identifier = "minecraft:shulker_box"
            warnings += "文件里没有物品 id/Name，已默认按潜影盒处理"
        }
        if (!identifier.contains(':')) identifier = "minecraft:$identifier"
        val count = numberValue(node.child("Count") ?: node.child("count"))?.toInt() ?: 1
        val damage = numberValue(node.child("Damage") ?: node.child("damage"))?.toInt() ?: 0
        val known = setOf(
            "Name", "id", "Id", "Count", "count", "Damage", "damage",
            "tag", "Tag", "Block", "WasPickedUp", "Slot"
        )
        if (!looksLikeTag) {
            val unknown = node.children.map { it.name }.filter { it !in known }
            if (unknown.isNotEmpty()) {
                warnings += "根节点未知字段已忽略: ${unknown.joinToString(", ")}"
            }
        }
        return finish(identifier, count, damage, effectiveTag, warnings)
    }

    private fun finish(
        identifier: String, count: Int, damage: Int,
        tagNode: NbtNode?, warnings: MutableList<String>
    ): Interpreted {
        if (tagNode != null) normalizeTag(tagNode)
        val tagMap = tagNode?.takeIf { it.children.isNotEmpty() }?.let { mapFromNode(it) }
        val customName = tagNode?.child("display")?.child("Name")?.value as? String
        val inside = tagNode?.child("Items")?.children?.size
        if (count !in 1..127) warnings += "数量 $count 超出 1..127，应用时会被限制"
        return Interpreted(
            identifier, count.coerceIn(1, 127), damage, tagMap,
            warnings, customName?.takeIf { it.isNotBlank() }, inside
        )
    }

    fun numberValue(node: NbtNode?): Number? = node?.value as? Number

    /**
     * Lua/JSON box files write every number as a plain integer, but
     * Bedrock expects specific widths in well-known spots (ench
     * id/lvl Short, Items Count/Slot Byte, Damage Short). Coerce
     * those in place before building the NbtMap; other numbers are
     * left exactly as authored/edited.
     */
    private fun normalizeTag(node: NbtNode) {
        if (node.kind != NbtKind.COMPOUND) return
        for (child in node.children) {
            when {
                child.name == "ench" && child.kind == NbtKind.LIST -> {
                    child.listElementKind = NbtKind.COMPOUND
                    child.children.forEach { entry ->
                        coerceNumber(entry.child("id"), NbtKind.SHORT)
                        coerceNumber(entry.child("lvl"), NbtKind.SHORT)
                    }
                }
                child.name == "Items" && child.kind == NbtKind.LIST -> {
                    child.listElementKind = NbtKind.COMPOUND
                    child.children.forEach { entry ->
                        coerceNumber(entry.child("Count"), NbtKind.BYTE)
                        coerceNumber(entry.child("Slot"), NbtKind.BYTE)
                        coerceNumber(entry.child("Damage"), NbtKind.SHORT)
                        entry.child("tag")?.let { normalizeTag(it) }
                    }
                }
                child.kind == NbtKind.COMPOUND -> normalizeTag(child)
                child.kind == NbtKind.LIST ->
                    child.children.forEach { normalizeTag(it) }
            }
        }
    }

    private fun coerceNumber(node: NbtNode?, kind: NbtKind) {
        val number = node?.value as? Number ?: return
        node.kind = kind
        node.value = when (kind) {
            NbtKind.BYTE -> number.toByte()
            NbtKind.SHORT -> number.toShort()
            NbtKind.INT -> number.toInt()
            NbtKind.LONG -> number.toLong()
            else -> number
        }
    }

    // ---- NbtMap <-> node ----

    fun nodeFromMap(name: String, map: NbtMap): NbtNode {
        val children = map.entries.map { (key, value) -> nodeFromValue(key, value) }
        return NbtNode.compound(name, children)
    }

    fun nodeFromValue(name: String, value: Any?): NbtNode = when (value) {
        is NbtMap -> nodeFromMap(name, value)
        is NbtList<*> -> {
            val elemKind = kindOfNbtType(value.type)
            val kids = value.mapIndexed { i, v -> nodeFromValue("[$i]", v) }
            NbtNode.list(name, elemKind, kids)
        }
        is Byte -> NbtNode.scalar(name, NbtKind.BYTE, value)
        is Short -> NbtNode.scalar(name, NbtKind.SHORT, value)
        is Int -> NbtNode.scalar(name, NbtKind.INT, value)
        is Long -> NbtNode.scalar(name, NbtKind.LONG, value)
        is Float -> NbtNode.scalar(name, NbtKind.FLOAT, value)
        is Double -> NbtNode.scalar(name, NbtKind.DOUBLE, value)
        is String -> NbtNode.scalar(name, NbtKind.STRING, value)
        is ByteArray -> NbtNode.scalar(name, NbtKind.BYTE_ARRAY, value.copyOf())
        is IntArray -> NbtNode.scalar(name, NbtKind.INT_ARRAY, value.copyOf())
        is LongArray -> NbtNode.scalar(name, NbtKind.LONG_ARRAY, value.copyOf())
        is Boolean -> NbtNode.scalar(name, NbtKind.BYTE, if (value) 1.toByte() else 0.toByte())
        else -> NbtNode.scalar(name, NbtKind.STRING, value?.toString() ?: "")
    }

    fun mapFromNode(node: NbtNode): NbtMap {
        val builder = NbtMap.builder()
        for (child in node.children) putNode(builder, child.name, child)
        return builder.build()
    }

    private fun putNode(builder: NbtMapBuilder, name: String, node: NbtNode) {
        when (node.kind) {
            NbtKind.COMPOUND -> builder.putCompound(name, mapFromNode(node))
            NbtKind.LIST -> {
                val elemKind = node.listElementKind
                    ?: node.children.firstOrNull()?.kind
                    ?: NbtKind.COMPOUND
                val values = node.children.map { listValue(it) }
                @Suppress("UNCHECKED_CAST")
                builder.put(name, NbtList(nbtTypeOf(elemKind), values as java.util.Collection<Any>))
            }
            NbtKind.BYTE -> builder.putByte(name, (node.value as? Number)?.toByte() ?: 0)
            NbtKind.SHORT -> builder.putShort(name, (node.value as? Number)?.toShort() ?: 0)
            NbtKind.INT -> builder.putInt(name, (node.value as? Number)?.toInt() ?: 0)
            NbtKind.LONG -> builder.putLong(name, (node.value as? Number)?.toLong() ?: 0L)
            NbtKind.FLOAT -> builder.putFloat(name, (node.value as? Number)?.toFloat() ?: 0f)
            NbtKind.DOUBLE -> builder.putDouble(name, (node.value as? Number)?.toDouble() ?: 0.0)
            NbtKind.STRING -> builder.putString(name, node.value?.toString() ?: "")
            NbtKind.BYTE_ARRAY -> builder.putByteArray(
                name, (node.value as? ByteArray) ?: ByteArray(0))
            NbtKind.INT_ARRAY -> builder.putIntArray(
                name, (node.value as? IntArray) ?: IntArray(0))
            NbtKind.LONG_ARRAY -> builder.putLongArray(
                name, (node.value as? LongArray) ?: LongArray(0))
        }
    }

    private fun listValue(node: NbtNode): Any = when (node.kind) {
        NbtKind.COMPOUND -> mapFromNode(node)
        NbtKind.LIST -> {
            val elemKind = node.listElementKind
                ?: node.children.firstOrNull()?.kind ?: NbtKind.COMPOUND
            @Suppress("UNCHECKED_CAST")
            NbtList(nbtTypeOf(elemKind), node.children.map { listValue(it) } as java.util.Collection<Any>)
        }
        NbtKind.BYTE -> (node.value as? Number)?.toByte() ?: 0.toByte()
        NbtKind.SHORT -> (node.value as? Number)?.toShort() ?: 0.toShort()
        NbtKind.INT -> (node.value as? Number)?.toInt() ?: 0
        NbtKind.LONG -> (node.value as? Number)?.toLong() ?: 0L
        NbtKind.FLOAT -> (node.value as? Number)?.toFloat() ?: 0f
        NbtKind.DOUBLE -> (node.value as? Number)?.toDouble() ?: 0.0
        NbtKind.STRING -> node.value?.toString() ?: ""
        NbtKind.BYTE_ARRAY -> (node.value as? ByteArray) ?: ByteArray(0)
        NbtKind.INT_ARRAY -> (node.value as? IntArray) ?: IntArray(0)
        NbtKind.LONG_ARRAY -> (node.value as? LongArray) ?: LongArray(0)
    }

    private fun kindOfNbtType(type: NbtType<*>?): NbtKind? = when (type) {
        NbtType.BYTE -> NbtKind.BYTE
        NbtType.SHORT -> NbtKind.SHORT
        NbtType.INT -> NbtKind.INT
        NbtType.LONG -> NbtKind.LONG
        NbtType.FLOAT -> NbtKind.FLOAT
        NbtType.DOUBLE -> NbtKind.DOUBLE
        NbtType.STRING -> NbtKind.STRING
        NbtType.BYTE_ARRAY -> NbtKind.BYTE_ARRAY
        NbtType.INT_ARRAY -> NbtKind.INT_ARRAY
        NbtType.LONG_ARRAY -> NbtKind.LONG_ARRAY
        NbtType.LIST -> NbtKind.LIST
        NbtType.COMPOUND -> NbtKind.COMPOUND
        else -> null
    }

    @Suppress("UNCHECKED_CAST")
    private fun nbtTypeOf(kind: NbtKind): NbtType<Any> = when (kind) {
        NbtKind.BYTE -> NbtType.BYTE
        NbtKind.SHORT -> NbtType.SHORT
        NbtKind.INT -> NbtType.INT
        NbtKind.LONG -> NbtType.LONG
        NbtKind.FLOAT -> NbtType.FLOAT
        NbtKind.DOUBLE -> NbtType.DOUBLE
        NbtKind.STRING -> NbtType.STRING
        NbtKind.BYTE_ARRAY -> NbtType.BYTE_ARRAY
        NbtKind.INT_ARRAY -> NbtType.INT_ARRAY
        NbtKind.LONG_ARRAY -> NbtType.LONG_ARRAY
        NbtKind.LIST -> NbtType.LIST
        NbtKind.COMPOUND -> NbtType.COMPOUND
    } as NbtType<Any>

    // ---- Mojangson (SNBT) printing ----

    fun toMojangson(node: NbtNode, indent: Int = 0): String {
        val sb = StringBuilder()
        writeNode(sb, node, indent)
        return sb.toString()
    }

    private fun writeNode(sb: StringBuilder, node: NbtNode, indent: Int) {
        when (node.kind) {
            NbtKind.COMPOUND -> {
                if (node.children.isEmpty()) { sb.append("{}"); return }
                sb.append("{\n")
                node.children.forEachIndexed { i, child ->
                    sb.append("  ".repeat(indent + 1))
                    sb.append(quoteKey(child.name)).append(": ")
                    writeNode(sb, child, indent + 1)
                    if (i < node.children.lastIndex) sb.append(',')
                    sb.append('\n')
                }
                sb.append("  ".repeat(indent)).append('}')
            }
            NbtKind.LIST -> {
                if (node.children.isEmpty()) { sb.append("[]"); return }
                val scalarList = node.children.all { !it.kind.isContainer }
                if (scalarList && node.children.size <= 8) {
                    sb.append('[')
                    node.children.forEachIndexed { i, child ->
                        if (i > 0) sb.append(", ")
                        writeNode(sb, child, indent)
                    }
                    sb.append(']')
                    return
                }
                sb.append("[\n")
                node.children.forEachIndexed { i, child ->
                    sb.append("  ".repeat(indent + 1))
                    writeNode(sb, child, indent + 1)
                    if (i < node.children.lastIndex) sb.append(',')
                    sb.append('\n')
                }
                sb.append("  ".repeat(indent)).append(']')
            }
            NbtKind.BYTE -> sb.append(node.value).append('b')
            NbtKind.SHORT -> sb.append(node.value).append('s')
            NbtKind.INT -> sb.append(node.value)
            NbtKind.LONG -> sb.append(node.value).append('L')
            NbtKind.FLOAT -> sb.append(node.value).append('f')
            NbtKind.DOUBLE -> sb.append(node.value).append('d')
            NbtKind.STRING -> sb.append(quoteString(node.value?.toString() ?: ""))
            NbtKind.BYTE_ARRAY -> sb.append("[B;")
                .append((node.value as? ByteArray)?.joinToString(",") { "${it}b" } ?: "")
                .append(']')
            NbtKind.INT_ARRAY -> sb.append("[I;")
                .append((node.value as? IntArray)?.joinToString(",") ?: "")
                .append(']')
            NbtKind.LONG_ARRAY -> sb.append("[L;")
                .append((node.value as? LongArray)?.joinToString(",") { "${it}L" } ?: "")
                .append(']')
        }
    }

    private fun quoteKey(key: String): String =
        if (key.matches(Regex("[A-Za-z0-9._+\\-]+"))) key else quoteString(key)

    private fun quoteString(s: String): String = buildString {
        append('"')
        for (c in s) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(c)
            }
        }
        append('"')
    }
}

class NbtParseException(message: String, val position: Int) : Exception(message) {
    /** "第X行第Y列" for [source]. */
    fun locationIn(source: String): String {
        val upto = source.take(position.coerceIn(0, source.length))
        val line = upto.count { it == '\n' } + 1
        val col = position - (upto.lastIndexOf('\n'))
        return "第${line}行第${col}列"
    }
}

/**
 * Lenient SNBT / JSON / Lua-table parser. Parses one value; trailing
 * non-space content is an error (callers extracting fragments from a
 * larger file slice the fragment first). Never executes code.
 */
class MojangsonParser(private val text: String) {
    private var pos = 0

    fun parseRoot(name: String = "Root"): NbtNode {
        skipSpaceAndComments()
        val node = parseValue(name)
        skipSpaceAndComments()
        if (pos < text.length) {
            throw NbtParseException("后面还有多余内容: ${text.substring(pos, minOf(pos + 20, text.length))}", pos)
        }
        return node
    }

    /** Parse a value and return node + end offset (for fragment scans). */
    fun parseValueAt(name: String): Pair<NbtNode, Int> {
        val node = parseValue(name)
        return node to pos
    }

    private fun error(message: String): Nothing = throw NbtParseException(message, pos)

    private fun peek(): Char? = text.getOrNull(pos)

    private fun skipSpaceAndComments() {
        while (pos < text.length) {
            val c = text[pos]
            when {
                c.isWhitespace() -> pos++
                c == '-' && text.getOrNull(pos + 1) == '-' -> {
                    // Lua comment: --[[ block ]] or -- line
                    if (text.startsWith("--[[", pos)) {
                        val end = text.indexOf("]]", pos + 4)
                        pos = if (end < 0) text.length else end + 2
                    } else {
                        val end = text.indexOf('\n', pos)
                        pos = if (end < 0) text.length else end + 1
                    }
                }
                c == '/' && text.getOrNull(pos + 1) == '/' -> {
                    val end = text.indexOf('\n', pos)
                    pos = if (end < 0) text.length else end + 1
                }
                c == '/' && text.getOrNull(pos + 1) == '*' -> {
                    val end = text.indexOf("*/", pos + 2)
                    pos = if (end < 0) text.length else end + 2
                }
                else -> return
            }
        }
    }

    private fun expect(c: Char, what: String) {
        skipSpaceAndComments()
        if (peek() != c) error("期望 $what，实际是 '${peek() ?: "文件结束"}'")
        pos++
    }

    fun parseValue(name: String): NbtNode {
        skipSpaceAndComments()
        return when (val c = peek() ?: error("文件提前结束，期望一个值")) {
            '{' -> parseCompoundOrTable(name)
            '[' -> parseListOrArray(name)
            '"', '\'' -> NbtNode.scalar(name, NbtKind.STRING, parseQuoted())
            else -> {
                if (text.startsWith("[[", pos)) {
                    NbtNode.scalar(name, NbtKind.STRING, parseLongString())
                } else parseBare(name, c)
            }
        }
    }

    /** {k:v, k2=v2, ["k3"]=v3, [0]=v, positional...} */
    private fun parseCompoundOrTable(name: String): NbtNode {
        expect('{', "'{'")
        val keyed = mutableListOf<NbtNode>()
        val positional = mutableListOf<NbtNode>()
        skipSpaceAndComments()
        if (peek() == '}') {
            pos++
            return NbtNode.compound(name)
        }
        while (true) {
            skipSpaceAndComments()
            val save = pos
            val key = tryParseKey()
            if (key != null) {
                skipSpaceAndComments()
                if (peek() == ':' || peek() == '=') {
                    pos++
                    keyed += parseValue(key)
                } else {
                    // It was a bare positional value, not a key.
                    pos = save
                    positional += parseValue("[${positional.size}]")
                }
            } else {
                positional += parseValue("[${positional.size}]")
            }
            skipSpaceAndComments()
            when (peek()) {
                ',', ';' -> {
                    pos++
                    skipSpaceAndComments()
                    if (peek() == '}') { pos++; break }
                }
                '}' -> { pos++; break }
                else -> error("期望 ',' 或 '}'，实际是 '${peek() ?: "文件结束"}'")
            }
        }
        return when {
            keyed.isNotEmpty() && positional.isEmpty() -> NbtNode.compound(name, keyed)
            positional.isNotEmpty() && keyed.isEmpty() -> {
                val elemKind = positional.firstOrNull()?.kind
                positional.forEachIndexed { i, n -> n.name = "[$i]" }
                NbtNode.list(name, elemKind, positional)
            }
            else -> {
                // Mixed Lua table: keep positional under numeric keys.
                positional.forEachIndexed { i, n -> n.name = i.toString() }
                NbtNode.compound(name, keyed + positional)
            }
        }
    }

    /** Key forms: bare, "quoted", 'quoted', ["quoted"], [123]. Null if none. */
    private fun tryParseKey(): String? {
        skipSpaceAndComments()
        val c = peek() ?: return null
        return when {
            c == '"' || c == '\'' -> {
                val save = pos
                val s = try { parseQuoted() } catch (e: NbtParseException) { pos = save; return null }
                skipSpaceAndComments()
                if (peek() == ':' || peek() == '=') s else { pos = save; null }
            }
            c == '[' -> {
                val save = pos
                pos++
                skipSpaceAndComments()
                val inner = peek()
                val key: String? = when {
                    inner == '"' || inner == '\'' ->
                        try { parseQuoted() } catch (e: NbtParseException) { null }
                    inner != null && (inner.isDigit() || inner == '-') -> {
                        val start = pos
                        if (peek() == '-') pos++
                        while (peek()?.isDigit() == true) pos++
                        text.substring(start, pos)
                    }
                    else -> null
                }
                skipSpaceAndComments()
                if (key != null && peek() == ']') {
                    pos++
                    skipSpaceAndComments()
                    if (peek() == ':' || peek() == '=') key else { pos = save; null }
                } else { pos = save; null }
            }
            c.isLetter() || c == '_' -> {
                val save = pos
                val start = pos
                while (peek()?.let { it.isLetterOrDigit() || it in "_.-+" } == true) pos++
                val word = text.substring(start, pos)
                skipSpaceAndComments()
                if (peek() == ':' || peek() == '=') word else { pos = save; null }
            }
            else -> null
        }
    }

    /** [v, v] list, or typed arrays [B;..] [I;..] [L;..]. */
    private fun parseListOrArray(name: String): NbtNode {
        if (text.startsWith("[[", pos)) {
            return NbtNode.scalar(name, NbtKind.STRING, parseLongString())
        }
        expect('[', "'['")
        skipSpaceAndComments()
        val typeChar = peek()
        if ((typeChar == 'B' || typeChar == 'I' || typeChar == 'L') &&
            text.getOrNull(pos + 1) == ';'
        ) {
            pos += 2
            val numbers = mutableListOf<Long>()
            skipSpaceAndComments()
            if (peek() == ']') {
                pos++
            } else {
                while (true) {
                    skipSpaceAndComments()
                    val start = pos
                    if (peek() == '-' || peek() == '+') pos++
                    while (peek()?.isDigit() == true) pos++
                    if (peek() in listOf('b', 'B', 's', 'S', 'l', 'L')) pos++
                    val raw = text.substring(start, pos).trimEnd('b', 'B', 's', 'S', 'l', 'L')
                    numbers += raw.toLongOrNull() ?: error("数组元素不是整数: $raw")
                    skipSpaceAndComments()
                    when (peek()) {
                        ',' -> pos++
                        ']' -> { pos++; break }
                        else -> error("期望 ',' 或 ']'，实际是 '${peek() ?: "文件结束"}'")
                    }
                }
            }
            return when (typeChar) {
                'B' -> NbtNode.scalar(name, NbtKind.BYTE_ARRAY,
                    numbers.map { it.toByte() }.toByteArray())
                'I' -> NbtNode.scalar(name, NbtKind.INT_ARRAY,
                    numbers.map { it.toInt() }.toIntArray())
                else -> NbtNode.scalar(name, NbtKind.LONG_ARRAY, numbers.toLongArray())
            }
        }
        val items = mutableListOf<NbtNode>()
        skipSpaceAndComments()
        if (peek() == ']') {
            pos++
            return NbtNode.list(name, null)
        }
        while (true) {
            items += parseValue("[${items.size}]")
            skipSpaceAndComments()
            when (peek()) {
                ',' -> {
                    pos++
                    skipSpaceAndComments()
                    if (peek() == ']') { pos++; break }
                }
                ']' -> { pos++; break }
                else -> error("期望 ',' 或 ']'，实际是 '${peek() ?: "文件结束"}'")
            }
        }
        // Homogeneous numeric list from JSON stays a list; element kind
        // from first item (mixed kinds are kept as-is for the editor).
        return NbtNode.list(name, items.firstOrNull()?.kind, items)
    }

    private fun parseQuoted(): String {
        val quote = text[pos]
        pos++
        val sb = StringBuilder()
        while (pos < text.length) {
            val c = text[pos++]
            when {
                c == quote -> return sb.toString()
                c == '\\' && pos < text.length -> {
                    when (val e = text[pos++]) {
                        'n' -> sb.append('\n')
                        't' -> sb.append('\t')
                        'r' -> sb.append('\r')
                        'u' -> {
                            val hex = text.substring(pos, minOf(pos + 4, text.length))
                            val code = hex.toIntOrNull(16)
                            if (code != null && hex.length == 4) {
                                sb.append(code.toChar()); pos += 4
                            } else sb.append('u')
                        }
                        else -> sb.append(e)
                    }
                }
                else -> sb.append(c)
            }
        }
        error("字符串没有结束引号 $quote")
    }

    private fun parseLongString(): String {
        // Lua [[ ... ]] (also [==[ ... ]==] simplified to plain [[ ]])
        pos += 2
        if (peek() == '\n') pos++
        val end = text.indexOf("]]", pos)
        if (end < 0) error("Lua 长字符串 [[ 没有对应的 ]]")
        val s = text.substring(pos, end)
        pos = end + 2
        return s
    }

    private fun parseBare(name: String, first: Char): NbtNode {
        val start = pos
        // ':' included so unquoted minecraft:chest parses as one string.
        while (peek()?.let { it.isLetterOrDigit() || it in "._+-:" } == true) pos++
        val raw = text.substring(start, pos).trimEnd(':')
        if (raw.isEmpty()) error("看不懂的内容: '${first}'")
        return when (raw.lowercase()) {
            "true" -> NbtNode.scalar(name, NbtKind.BYTE, 1.toByte())
            "false" -> NbtNode.scalar(name, NbtKind.BYTE, 0.toByte())
            "null", "nil" -> NbtNode.scalar(name, NbtKind.STRING, "")
            else -> parseNumberOrString(name, raw)
        }
    }

    private fun parseNumberOrString(name: String, raw: String): NbtNode {
        val suffix = raw.last()
        val body = if (suffix in "bBsSlLfFdD" && raw.length > 1 &&
            (raw[raw.length - 2].isDigit() || raw[raw.length - 2] == '.')
        ) raw.dropLast(1) else raw
        val hasSuffix = body.length != raw.length
        return try {
            when {
                hasSuffix && (suffix == 'b' || suffix == 'B') ->
                    NbtNode.scalar(name, NbtKind.BYTE, body.toByte())
                hasSuffix && (suffix == 's' || suffix == 'S') ->
                    NbtNode.scalar(name, NbtKind.SHORT, body.toShort())
                hasSuffix && (suffix == 'l' || suffix == 'L') ->
                    NbtNode.scalar(name, NbtKind.LONG, body.toLong())
                hasSuffix && (suffix == 'f' || suffix == 'F') ->
                    NbtNode.scalar(name, NbtKind.FLOAT, body.toFloat())
                hasSuffix && (suffix == 'd' || suffix == 'D') ->
                    NbtNode.scalar(name, NbtKind.DOUBLE, body.toDouble())
                body.contains('.') || body.contains('e', true) ->
                    NbtNode.scalar(name, NbtKind.DOUBLE, body.toDouble())
                else -> {
                    val asLong = body.toLong()
                    if (asLong in Int.MIN_VALUE..Int.MAX_VALUE) {
                        NbtNode.scalar(name, NbtKind.INT, asLong.toInt())
                    } else {
                        NbtNode.scalar(name, NbtKind.LONG, asLong)
                    }
                }
            }
        } catch (e: NumberFormatException) {
            // Unquoted SNBT string (e.g. minecraft:chest is quoted in
            // practice, but bare words appear in hand-written files).
            if (raw.all { it.isLetterOrDigit() || it in "_.-+" } &&
                raw.any { it.isLetter() }
            ) {
                NbtNode.scalar(name, NbtKind.STRING, raw)
            } else {
                error("数字格式不对: $raw")
            }
        }
    }
}
