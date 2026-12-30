/*
 * PatchworkToolbox graphical panel (added on top of Lumina Client,
 * GPL-3.0-or-later; UNTESTED on device).
 *
 * Primary UI: a floating in-game button opens a Compose panel with
 * item spawning (Chinese names), enchantment editing (Chinese
 * names), an NBT tree editor (expand/collapse, typed nodes,
 * Mojangson text editing, reset — modelled on the old Toolbox
 * editor) and shulker-box import (pick a folder once via the system
 * folder picker, then tap .txt/.lua files from a scrollable list).
 * Chat commands (.nbt/.enchant/.give) remain a fallback only.
 * Item choices come from the session item registry the server sent
 * (StartGamePacket / ItemComponentPacket), so the list always
 * matches the connected server/protocol version.
 */
package com.project.lumina.client.overlay.mods

import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.project.lumina.client.game.module.impl.misc.NbtToolboxElement
import com.project.lumina.client.game.module.impl.misc.toolbox.ChineseNames
import com.project.lumina.client.game.module.impl.misc.toolbox.MojangsonParser
import com.project.lumina.client.game.module.impl.misc.toolbox.NbtKind
import com.project.lumina.client.game.module.impl.misc.toolbox.NbtNode
import com.project.lumina.client.game.module.impl.misc.toolbox.NbtParseException
import com.project.lumina.client.game.module.impl.misc.toolbox.NbtTree
import com.project.lumina.client.overlay.manager.OverlayManager
import com.project.lumina.client.overlay.manager.OverlayWindow
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Small draggable floating button that opens the Toolbox panel. */
class ToolboxFloatingButton(
    private val onClick: () -> Unit
) : OverlayWindow() {

    private val _layoutParams by lazy {
        super.layoutParams.apply {
            x = 16
            y = 220
        }
    }

    override val layoutParams: WindowManager.LayoutParams
        get() = _layoutParams

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val width = context.resources.displayMetrics.widthPixels
        val height = context.resources.displayMetrics.heightPixels
        Card(
            onClick = onClick,
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xCC1B1B1F)),
            modifier = Modifier
                .padding(4.dp)
                .pointerInput(Unit) {
                    detectDragGestures { _, dragAmount ->
                        _layoutParams.x =
                            (_layoutParams.x + dragAmount.x.toInt()).coerceIn(0, width - 120)
                        _layoutParams.y =
                            (_layoutParams.y + dragAmount.y.toInt()).coerceIn(0, height - 80)
                        windowManager.updateViewLayout(composeView, _layoutParams)
                    }
                }
        ) {
            Text(
                text = "工具箱",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
    }
}

class ToolboxPanelOverlay(
    private val element: NbtToolboxElement,
    private val onDismiss: () -> Unit
) : OverlayWindow() {

    private val _layoutParams by lazy {
        super.layoutParams.apply {
            width = WindowManager.LayoutParams.MATCH_PARENT
            height = WindowManager.LayoutParams.MATCH_PARENT
            gravity = Gravity.CENTER
            // Focusable so text fields can take keyboard input; the
            // base overlay params are FLAG_NOT_FOCUSABLE.
            flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        }
    }

    override val layoutParams: WindowManager.LayoutParams
        get() = _layoutParams

    private fun dismiss() {
        OverlayManager.dismissOverlayWindow(this)
        onDismiss()
    }

    @Composable
    override fun Content() {
        // Tab lives in the element so returning from the system
        // folder/file picker lands back on the same tab.
        var tab by remember { mutableStateOf(element.panelTab) }
        LaunchedEffect(tab) { element.panelTab = tab }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x66000000))
                .clickable { dismiss() },
            contentAlignment = Alignment.Center
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xF21E1E24)),
                modifier = Modifier
                    .fillMaxWidth(0.96f)
                    .heightIn(max = 680.dp)
                    .clickable(enabled = false) {}
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "PatchworkToolbox 缝合怪工具箱",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = { dismiss() }) { Text("关闭") }
                    }
                    Text(
                        "手持: ${element.heldDescription()}",
                        color = Color(0xFFBDBDBD),
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        listOf("刷物品", "附魔编辑", "NBT树", "盒子导入")
                            .forEachIndexed { index, label ->
                                if (index == tab) {
                                    Button(onClick = { tab = index }) { Text(label) }
                                } else {
                                    OutlinedButton(onClick = { tab = index }) { Text(label) }
                                }
                            }
                    }
                    Spacer(Modifier.height(10.dp))
                    when (tab) {
                        0 -> GiveTab(element)
                        1 -> EnchantTab(element)
                        2 -> NbtTab(element)
                        else -> BoxTab(element) { tab = 2 }
                    }
                    if (element.statusMessage.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(element.statusMessage, color = Color(0xFF9CCC65), fontSize = 13.sp)
                    }
                    Text(
                        "提示: 刷物品/改附魔/NBT 只在信任客户端的服务端生效" +
                            "（如去反作弊无政府服）；权威服务器会回滚。未真机实测。",
                        color = Color(0xFF9E9E9E),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
    }
}

// ---- 刷物品 (Chinese primary, identifier subtitle, bilingual search) ----

@Composable
private fun GiveTab(element: NbtToolboxElement) {
    var query by remember { mutableStateOf("") }
    var count by remember { mutableStateOf(64f) }
    var selected by remember { mutableStateOf<ItemDefinition?>(null) }
    val all = element.itemDefinitions
    val commonIds = remember {
        listOf(
            "minecraft:diamond_sword", "minecraft:netherite_sword",
            "minecraft:diamond_pickaxe", "minecraft:netherite_pickaxe",
            "minecraft:elytra", "minecraft:totem_of_undying",
            "minecraft:enchanted_golden_apple", "minecraft:golden_apple",
            "minecraft:ender_pearl", "minecraft:shulker_box",
            "minecraft:bedrock", "minecraft:command_block",
            "minecraft:barrier", "minecraft:tnt", "minecraft:obsidian",
            "minecraft:diamond_block", "minecraft:netherite_ingot"
        )
    }
    val shown = remember(query, all) {
        val q = query.trim()
        val base = if (q.isEmpty()) {
            val common = commonIds.mapNotNull { id -> all.firstOrNull { it.identifier == id } }
            common + all.filter { it !in common }
        } else {
            all.filter { ChineseNames.itemMatches(it.identifier, q) }
        }
        base.take(200)
    }
    Column {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("搜索物品 (中文或英文，如 钻石剑 / diamond / 潜影盒)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (all.isEmpty()) {
            Text(
                "物品列表为空：先进服，列表来自服务器下发的物品注册表，" +
                    "与当前协议版本对应。",
                color = Color(0xFFFFCC80),
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
        LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
            itemsIndexed(shown, key = { _, def -> def.identifier + ":" + def.runtimeId }) { _, def ->
                val isSelected = selected?.identifier == def.identifier
                val zh = ChineseNames.itemChinese(def.identifier)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selected = def }
                        .padding(vertical = 5.dp, horizontal = 4.dp)
                ) {
                    Text(
                        text = (if (isSelected) "▶ " else "") +
                            (zh ?: def.identifier.substringAfter(':')),
                        color = if (isSelected) Color(0xFF9CCC65) else Color.White,
                        fontSize = 15.sp
                    )
                    Text(
                        text = def.identifier,
                        color = Color(0xFF9E9E9E),
                        fontSize = 11.sp
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("数量 ${count.roundToInt()}", color = Color.White, fontSize = 14.sp)
            Slider(
                value = count,
                onValueChange = { count = it },
                valueRange = 1f..64f,
                steps = 62,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { selected?.let { element.giveItem(it, count.roundToInt(), false) } },
                enabled = selected != null
            ) { Text("刷到手持") }
            OutlinedButton(
                onClick = { selected?.let { element.giveItem(it, count.roundToInt(), true) } },
                enabled = selected != null
            ) { Text("刷到背包空格") }
        }
    }
}

// ---- 附魔编辑 (Chinese primary, English id subtitle, bilingual search) ----

@Composable
private fun EnchantTab(element: NbtToolboxElement) {
    var query by remember { mutableStateOf("") }
    var levelText by remember { mutableStateOf("255") }
    var selected by remember { mutableStateOf<ChineseNames.EnchantInfo?>(null) }
    val enchants = remember { element.enchantCatalog() }
    val shown = enchants.filter { it.matches(query) }
    val held = element.heldEnchants()
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        if (held.isNotEmpty()) {
            Text(
                "手持已有附魔: " + held.joinToString(", ") { (id, lvl) ->
                    "${ChineseNames.enchantChinese(id)} $lvl"
                },
                color = Color(0xFFBDBDBD),
                fontSize = 12.sp
            )
            Spacer(Modifier.height(6.dp))
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("搜索附魔 (中文或英文，如 锋利 / sharpness / 保护)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
            itemsIndexed(shown, key = { _, e -> e.id.toInt() }) { _, ench ->
                val isSelected = selected?.id == ench.id
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selected = ench }
                        .padding(vertical = 5.dp, horizontal = 4.dp)
                ) {
                    Text(
                        text = (if (isSelected) "▶ " else "") + ench.chinese,
                        color = if (isSelected) Color(0xFF9CCC65) else Color.White,
                        fontSize = 15.sp
                    )
                    Text(
                        text = "${ench.english} (id ${ench.id})",
                        color = Color(0xFF9E9E9E),
                        fontSize = 11.sp
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = levelText,
                onValueChange = { levelText = it.filter { c -> c.isDigit() || c == '-' } },
                label = { Text("等级 (可超原版, 上限32767)") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            listOf(10, 100, 255, 32767).forEach { preset ->
                OutlinedButton(onClick = { levelText = preset.toString() }) {
                    Text(preset.toString())
                }
                Spacer(Modifier.width(4.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            Button(
                onClick = {
                    val sel = selected ?: return@Button
                    val level = levelText.toIntOrNull() ?: return@Button
                    element.applyEnchant(sel.id, level)
                },
                enabled = selected != null
            ) { Text("应用到手持") }
            OutlinedButton(
                onClick = { selected?.let { element.removeEnchant(it.id) } },
                enabled = selected != null
            ) { Text("移除该附魔") }
            OutlinedButton(onClick = { element.clearEnchants() }) { Text("清空全部附魔") }
        }
    }
}

// ---- B: NBT tree editor ----

private class TreeRow(val node: NbtNode, val parent: NbtNode?, val depth: Int)

private fun flattenTree(
    root: NbtNode,
    expanded: Set<NbtNode>,
    out: MutableList<TreeRow> = mutableListOf(),
    parent: NbtNode? = null,
    depth: Int = 0
): List<TreeRow> {
    out += TreeRow(root, parent, depth)
    if (root.kind.isContainer && root in expanded) {
        for (child in root.children) flattenTree(child, expanded, out, root, depth + 1)
    }
    return out
}

/** Default expansion: root plus its container children (Toolbox-like). */
private fun defaultExpanded(root: NbtNode): Set<NbtNode> {
    val set = mutableSetOf(root)
    root.children.filter { it.kind.isContainer }.forEach { set += it }
    return set
}

@Composable
private fun NbtTab(element: NbtToolboxElement) {
    val root = element.editorRoot
    var treeVersion by remember { mutableIntStateOf(0) }
    var expanded by remember { mutableStateOf<Set<NbtNode>>(emptySet()) }
    var editingRow by remember { mutableStateOf<TreeRow?>(null) }
    var addingTo by remember { mutableStateOf<NbtNode?>(null) }
    var showMojangson by remember { mutableStateOf(false) }
    var craftCount by remember { mutableStateOf(64f) }
    var renameText by remember { mutableStateOf("") }

    LaunchedEffect(root) {
        expanded = if (root != null) defaultExpanded(root) else emptySet()
        treeVersion++
    }

    Box {
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Text(
            "来源: ${element.editorSourceLabel}" +
                if (!element.isInServer) "（未进服，可先编辑模板，进服后应用）" else "",
            color = Color(0xFFBDBDBD),
            fontSize = 12.sp
        )
        Spacer(Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            Button(onClick = { element.loadHeldIntoEditor() }) { Text("载入手持") }
            OutlinedButton(onClick = { element.loadEditorTemplate(true) }) {
                Text("新建潜影盒")
            }
            OutlinedButton(onClick = { element.loadEditorTemplate(false) }) {
                Text("新建箱子")
            }
            OutlinedButton(
                onClick = { showMojangson = true },
                enabled = root != null
            ) { Text("编辑Mojangson") }
            OutlinedButton(
                onClick = { element.resetEditor() },
                enabled = root != null
            ) { Text("重置") }
            Button(
                onClick = { element.applyEditorToHand() },
                enabled = root != null
            ) { Text("应用到手持") }
        }
        Spacer(Modifier.height(8.dp))
        if (root == null) {
            Text(
                "NBT 树是空的。进服拿着物品点「载入手持」，" +
                    "或点「新建潜影盒/箱子」先编辑模板（未进服也能编辑）。" +
                    "也可以去「盒子导入」页加载 .txt/.lua 盒子文件。",
                color = Color(0xFFFFCC80),
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 10.dp)
            )
        } else {
            // treeVersion read so mutations recompose the rows.
            val rows = remember(root, expanded, treeVersion) {
                flattenTree(root, expanded)
            }
            val capped = rows.take(800)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .background(Color(0xFF141419), RoundedCornerShape(8.dp))
                    .padding(vertical = 4.dp)
            ) {
                itemsIndexed(capped) { _, row ->
                    TreeRowView(
                        row = row,
                        isExpanded = row.node in expanded,
                        onToggle = {
                            expanded = if (row.node in expanded) {
                                expanded - row.node
                            } else expanded + row.node
                        },
                        onEdit = { editingRow = row },
                        onAdd = { addingTo = row.node },
                        onDelete = {
                            row.parent?.children?.remove(row.node)
                            row.parent?.let { renumberList(it) }
                            treeVersion++
                        }
                    )
                }
            }
            if (rows.size > capped.size) {
                Text(
                    "节点太多，只显示前 ${capped.size} 行，请折叠一些节点再看。",
                    color = Color(0xFFFFCC80),
                    fontSize = 12.sp
                )
            }
            Text(
                "点值可编辑；C=Compound L=List B=Byte S=Short I=Int Lg=Long " +
                    "F=Float D=Double T=String BA/IA/LA=数组。" +
                    "应用时以 Name/Count/Damage/tag 为准，Block/WasPickedUp 仅展示。",
                color = Color(0xFF9E9E9E),
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "已复制: ${element.copiedDescription ?: "无（先拿着物品点复制）"}",
            color = Color.White,
            fontSize = 14.sp
        )
        if (element.craftArmed) {
            Text(
                "合成替换已待命：去合成任意物品，下一次合成结果会被替换。",
                color = Color(0xFFFFCC80),
                fontSize = 13.sp
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            OutlinedButton(onClick = { element.copyHeld() }) { Text("复制手持 NBT") }
            OutlinedButton(onClick = { element.pasteCopied() }) { Text("粘贴到手持") }
            OutlinedButton(onClick = { element.armCraft(craftCount.roundToInt()) }) {
                Text("待命合成替换 (Gatyo 式)")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("合成数量 ${craftCount.roundToInt()}", color = Color.White, fontSize = 14.sp)
            Slider(
                value = craftCount,
                onValueChange = { craftCount = it },
                valueRange = 1f..64f,
                steps = 62,
                modifier = Modifier.weight(1f)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = renameText,
                onValueChange = { renameText = it },
                label = { Text("手持物品改名") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { element.renameHeld(renameText) }) { Text("改名") }
        }
    }

    editingRow?.let { row ->
        EditNodeDialog(
            row = row,
            onDismiss = { editingRow = null },
            onDone = {
                editingRow = null
                treeVersion++
            }
        )
    }
    addingTo?.let { parent ->
        AddNodeDialog(
            parent = parent,
            onDismiss = { addingTo = null },
            onDone = {
                addingTo = null
                expanded = expanded + parent
                treeVersion++
            }
        )
    }
    if (showMojangson && root != null) {
        MojangsonDialog(
            root = root,
            onDismiss = { showMojangson = false },
            onParsed = { parsed ->
                showMojangson = false
                element.setEditorRoot(parsed, element.editorSourceLabel + "（Mojangson编辑）")
            }
        )
    }
    }
}

private fun renumberList(parent: NbtNode) {
    if (parent.kind == NbtKind.LIST) {
        parent.children.forEachIndexed { i, child -> child.name = "[$i]" }
    }
}

@Composable
private fun TreeRowView(
    row: TreeRow,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onAdd: () -> Unit,
    onDelete: () -> Unit
) {
    val node = row.node
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (6 + row.depth * 16).dp, end = 4.dp, top = 3.dp, bottom = 3.dp)
    ) {
        // Type badge, Toolbox-style letter in a box.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(30.dp)
                .height(24.dp)
                .border(1.dp, Color(0xFFBDBDBD), RoundedCornerShape(4.dp))
                .clickable(enabled = node.kind.isContainer) { onToggle() }
        ) {
            Text(
                text = if (node.name == "Root" && row.depth == 0) "R" else node.kind.badge,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(6.dp))
        if (node.kind.isContainer) {
            Text(
                text = if (isExpanded) "▼" else "▶",
                color = Color.White,
                fontSize = 13.sp,
                modifier = Modifier
                    .clickable { onToggle() }
                    .padding(horizontal = 2.dp)
            )
        }
        Text(
            text = node.name,
            color = Color.White,
            fontSize = 14.sp,
            modifier = Modifier.clickable(enabled = !node.kind.isContainer) { onEdit() }
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = node.preview(),
            color = Color(0xFFBDBDBD),
            fontSize = 13.sp,
            maxLines = 1,
            modifier = Modifier
                .weight(1f)
                .clickable(enabled = !node.kind.isContainer) { onEdit() }
        )
        if (node.kind.isContainer) {
            TextButton(onClick = onAdd) { Text("＋子节点", fontSize = 12.sp) }
        } else {
            TextButton(onClick = onEdit) { Text("编辑", fontSize = 12.sp) }
        }
        if (row.parent != null) {
            TextButton(onClick = onDelete) {
                Text("删除", color = Color(0xFFEF9A9A), fontSize = 12.sp)
            }
        }
    }
}


/**
 * In-panel modal card. A real AlertDialog would need its own window
 * token, which is unreliable from a WindowManager overlay hosting
 * Compose; this renders inside the panel instead.
 */
@Composable
private fun PanelDialog(
    title: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xAA000000))
            .clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF26262E)),
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .heightIn(max = 560.dp)
                .clickable(enabled = false) {}
        ) {
            Column(
                modifier = Modifier
                    .padding(14.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    title,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                content()
                Spacer(Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = onConfirm) { Text(confirmText) }
                }
            }
        }
    }
}

@Composable
private fun EditNodeDialog(row: TreeRow, onDismiss: () -> Unit, onDone: () -> Unit) {
    val node = row.node
    val parent = row.parent
    var nameText by remember { mutableStateOf(node.name) }
    var valueText by remember { mutableStateOf(node.valueText()) }
    var error by remember { mutableStateOf<String?>(null) }
    val nameEditable = parent?.kind == NbtKind.COMPOUND
    PanelDialog(
        title = "编辑 ${node.kind.chinese}",
        confirmText = "确定",
        onDismiss = onDismiss,
        onConfirm = {
            val newName = nameText.trim()
            if (nameEditable) {
                if (newName.isEmpty()) {
                    error = "节点名不能为空"
                    return@PanelDialog
                }
                if (newName != node.name && parent != null &&
                    parent.children.any { it !== node && it.name == newName }
                ) {
                    error = "同级已有叫 $newName 的节点"
                    return@PanelDialog
                }
            }
            val (value, parseError) = NbtNode.parseValueText(node.kind, valueText)
            if (parseError != null) {
                error = parseError
                return@PanelDialog
            }
            if (nameEditable) node.name = newName
            node.value = value
            onDone()
        }
    ) {
        if (nameEditable) {
            OutlinedTextField(
                value = nameText,
                onValueChange = { nameText = it },
                label = { Text("节点名") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
        }
        OutlinedTextField(
            value = valueText,
            onValueChange = { valueText = it },
            label = {
                Text(
                    when (node.kind) {
                        NbtKind.BYTE -> "值 (Byte, -128..127)"
                        NbtKind.SHORT -> "值 (Short, -32768..32767)"
                        NbtKind.INT -> "值 (Int 整数)"
                        NbtKind.LONG -> "值 (Long 整数)"
                        NbtKind.FLOAT, NbtKind.DOUBLE -> "值 (小数)"
                        NbtKind.STRING -> "值 (字符串)"
                        NbtKind.BYTE_ARRAY, NbtKind.INT_ARRAY,
                        NbtKind.LONG_ARRAY -> "值 (逗号分隔整数)"
                        else -> "值"
                    }
                )
            },
            singleLine = node.kind != NbtKind.STRING,
            modifier = Modifier.fillMaxWidth()
        )
        error?.let {
            Text(it, color = Color(0xFFEF9A9A), fontSize = 13.sp)
        }
    }
}

@Composable
private fun AddNodeDialog(parent: NbtNode, onDismiss: () -> Unit, onDone: () -> Unit) {
    var nameText by remember { mutableStateOf("") }
    var kind by remember {
        mutableStateOf(
            if (parent.kind == NbtKind.LIST) {
                parent.listElementKind ?: parent.children.firstOrNull()?.kind
                    ?: NbtKind.COMPOUND
            } else NbtKind.STRING
        )
    }
    var valueText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    PanelDialog(
        title = if (parent.kind == NbtKind.LIST) "给 ${parent.name} 添加元素"
            else "给 ${parent.name} 添加子节点",
        confirmText = "添加",
        onDismiss = onDismiss,
        onConfirm = {
            val name = if (parent.kind == NbtKind.LIST) {
                "[${parent.children.size}]"
            } else nameText.trim()
            if (parent.kind == NbtKind.COMPOUND) {
                if (name.isEmpty()) {
                    error = "节点名不能为空"
                    return@PanelDialog
                }
                if (parent.children.any { it.name == name }) {
                    error = "已有叫 $name 的子节点"
                    return@PanelDialog
                }
            }
            val node = when {
                kind == NbtKind.COMPOUND -> NbtNode.compound(name)
                kind == NbtKind.LIST -> NbtNode.list(name, NbtKind.COMPOUND)
                valueText.isBlank() && kind != NbtKind.STRING ->
                    NbtNode.scalar(name, kind, NbtNode.defaultValue(kind))
                else -> {
                    val (value, parseError) = NbtNode.parseValueText(kind, valueText)
                    if (parseError != null) {
                        error = parseError
                        return@PanelDialog
                    }
                    NbtNode.scalar(name, kind, value)
                }
            }
            parent.children += node
            if (parent.kind == NbtKind.LIST && parent.listElementKind == null) {
                parent.listElementKind = kind
            }
            onDone()
        }
    ) {
        if (parent.kind == NbtKind.COMPOUND) {
            OutlinedTextField(
                value = nameText,
                onValueChange = { nameText = it },
                label = { Text("节点名 (如 display / ench / 自定义)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
        }
        Text("类型:", color = Color.White, fontSize = 13.sp)
        NbtKind.entries.chunked(4).forEach { chunk ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                chunk.forEach { k ->
                    if (k == kind) {
                        Button(onClick = { kind = k }) { Text(k.badge, fontSize = 12.sp) }
                    } else {
                        OutlinedButton(onClick = { kind = k }) {
                            Text(k.badge, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        Text(kind.chinese, color = Color(0xFFBDBDBD), fontSize = 12.sp)
        if (!kind.isContainer) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = valueText,
                onValueChange = { valueText = it },
                label = { Text("初始值 (可留空=默认值)") },
                singleLine = kind != NbtKind.STRING,
                modifier = Modifier.fillMaxWidth()
            )
        }
        error?.let {
            Text(it, color = Color(0xFFEF9A9A), fontSize = 13.sp)
        }
    }
}

@Composable
private fun MojangsonDialog(
    root: NbtNode,
    onDismiss: () -> Unit,
    onParsed: (NbtNode) -> Unit
) {
    var text by remember { mutableStateOf(NbtTree.toMojangson(root)) }
    var error by remember { mutableStateOf<String?>(null) }
    PanelDialog(
        title = "编辑Mojangson",
        confirmText = "解析并替换",
        onDismiss = onDismiss,
        onConfirm = {
            try {
                val parsed = MojangsonParser(text).parseRoot("Root")
                if (parsed.kind != NbtKind.COMPOUND) {
                    error = "根节点必须是复合标签 {...}，现在解析出的是 ${parsed.kind.chinese}"
                } else {
                    onParsed(parsed)
                }
            } catch (e: NbtParseException) {
                error = "解析失败：${e.message}（${e.locationIn(text)}）"
            } catch (e: StackOverflowError) {
                error = "解析失败：嵌套太深"
            }
        }
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Root 的 Mojangson/SNBT 文本") },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 180.dp, max = 320.dp)
        )
        error?.let {
            Text(it, color = Color(0xFFEF9A9A), fontSize = 13.sp)
        }
        Text(
            "解析失败会指出行列；解析成功将替换整棵树（重置可恢复到载入时）。",
            color = Color(0xFF9E9E9E),
            fontSize = 11.sp
        )
    }
}

// ---- C: box-file import ----

@Composable
private fun BoxTab(element: NbtToolboxElement, goToTree: () -> Unit) {
    var pasteText by remember { mutableStateOf("") }
    var folderQuery by remember { mutableStateOf("") }
    val preview = element.boxPreview
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Text(
            "加载原 Toolbox 的盒子文件（.txt/.lua 潜影盒）：选一次盒子所在文件夹，" +
                "之后这里直接列出全部盒子、上下翻、点一个加载。只解析数据，不运行 lua 代码。",
            color = Color(0xFFBDBDBD),
            fontSize = 12.sp
        )
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            Button(onClick = { element.requestBoxFolderPick() }) {
                Text(
                    if (element.boxFolderName == null) "添加：选择盒子文件夹"
                    else "更换文件夹"
                )
            }
            if (element.boxFolderName != null) {
                OutlinedButton(
                    onClick = { element.refreshBoxFolder() },
                    enabled = !element.boxFolderScanning
                ) { Text("刷新列表") }
            }
            OutlinedButton(onClick = { element.requestBoxImport() }) {
                Text("单个文件导入（备用）")
            }
            if (preview != null) {
                OutlinedButton(onClick = { element.clearBoxPreview() }) {
                    Text("清除预览")
                }
            }
        }
        Text(
            "点选择后面板会先收起，选完自动回来并列出盒子；若没回来，点悬浮「工具箱」按钮。" +
                "文件夹只选一次，授权会记住，下次打开直接列。",
            color = Color(0xFF9E9E9E),
            fontSize = 11.sp
        )
        // ---- Folder box list (old Toolbox "添加" popup style) ----
        Spacer(Modifier.height(10.dp))
        when {
            element.boxFolderName == null -> Text(
                "还没选盒子文件夹。点上方「添加：选择盒子文件夹」，用系统选择器选到" +
                    "放盒子文件（.txt/.lua）的那个文件夹，子文件夹里的也会一并列出。",
                color = Color(0xFFFFCC80),
                fontSize = 12.sp
            )
            else -> {
                Text(
                    "文件夹：${element.boxFolderName}" +
                        if (element.boxFolderScanning) "（扫描中…）"
                        else "（${element.boxFolderFiles.size} 个盒子）",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                element.boxFolderNotice?.let { notice ->
                    Text(notice, color = Color(0xFFFFCC80), fontSize = 12.sp)
                }
                if (element.boxFolderFiles.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = folderQuery,
                        onValueChange = { folderQuery = it },
                        label = { Text("搜索盒子文件名") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    val shown = element.boxFolderFiles.filter {
                        folderQuery.isBlank() ||
                            it.displayName.contains(folderQuery, ignoreCase = true) ||
                            it.relativeDir.contains(folderQuery, ignoreCase = true)
                    }
                    if (shown.isEmpty()) {
                        Text(
                            "没有匹配「$folderQuery」的盒子，换个关键词或清空搜索。",
                            color = Color(0xFF9E9E9E),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    } else {
                        val dateFormat = remember {
                            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
                        }
                        Spacer(Modifier.height(6.dp))
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 160.dp, max = 340.dp)
                                .background(
                                    Color(0xFF26262E),
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 8.dp)
                        ) {
                            itemsIndexed(
                                shown,
                                key = { _, file -> file.uriString }
                            ) { _, file ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { element.loadBoxFolderFile(file) }
                                        .padding(vertical = 8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            file.displayName,
                                            color = Color.White,
                                            fontSize = 14.sp
                                        )
                                        val meta = buildString {
                                            if (file.relativeDir.isNotEmpty()) {
                                                append(file.relativeDir).append(" · ")
                                            }
                                            if (file.sizeBytes >= 0) {
                                                append(formatBoxSize(file.sizeBytes))
                                            }
                                            if (file.modifiedMillis > 0) {
                                                if (isNotEmpty()) append(" · ")
                                                append(
                                                    dateFormat.format(
                                                        Date(file.modifiedMillis)
                                                    )
                                                )
                                            }
                                        }
                                        if (meta.isNotEmpty()) {
                                            Text(
                                                meta,
                                                color = Color(0xFF9E9E9E),
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    Button(
                                        onClick = { element.loadBoxFolderFile(file) }
                                    ) { Text("加载") }
                                }
                            }
                        }
                        Text(
                            "点任意一个直接加载预览，不用再逐个走文件选择器。列表可上下翻。",
                            color = Color(0xFF9E9E9E),
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
        element.boxError?.let { err ->
            Spacer(Modifier.height(8.dp))
            Text(err, color = Color(0xFFEF9A9A), fontSize = 13.sp)
        }
        if (preview != null) {
            val interpreted = preview.interpreted
            val identifier = interpreted.identifier ?: ""
            Spacer(Modifier.height(10.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF26262E)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        "预览: ${preview.fileName}",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "${ChineseNames.itemLabel(identifier)} x${interpreted.count}" +
                            if (interpreted.damage != 0) " Damage=${interpreted.damage}" else "",
                        color = Color.White,
                        fontSize = 14.sp
                    )
                    Text(identifier, color = Color(0xFF9E9E9E), fontSize = 11.sp)
                    interpreted.customName?.let {
                        Text("自定义名: $it", color = Color(0xFFBDBDBD), fontSize = 12.sp)
                    }
                    interpreted.insideCount?.let {
                        Text("盒内物品: $it 件", color = Color(0xFFBDBDBD), fontSize = 12.sp)
                    }
                    Text(
                        "来源: ${preview.sourceDescription}",
                        color = Color(0xFF9E9E9E),
                        fontSize = 11.sp
                    )
                    interpreted.warnings.forEach { warning ->
                        Text("注意: $warning", color = Color(0xFFFFCC80), fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        Button(onClick = { element.applyBoxPreview(false) }) {
                            Text("刷到手持")
                        }
                        OutlinedButton(onClick = { element.applyBoxPreview(true) }) {
                            Text("刷到背包空格")
                        }
                        OutlinedButton(onClick = {
                            element.editBoxInTree()
                            goToTree()
                        }) { Text("在NBT树编辑") }
                    }
                    if (!element.isInServer) {
                        Text(
                            "未进服：先预览/编辑，进服后再刷出（物品列表来自服务器）。",
                            color = Color(0xFFFFCC80),
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("最近导入", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        if (element.recentBoxes.isEmpty()) {
            Text(
                "还没有导入过。导入成功的文件会缓存到这里，下次一键加载。",
                color = Color(0xFF9E9E9E),
                fontSize = 12.sp
            )
        } else {
            val format = remember { SimpleDateFormat("MM-dd HH:mm", Locale.CHINA) }
            element.recentBoxes.forEach { box ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(box.displayName, color = Color.White, fontSize = 14.sp)
                        Text(
                            format.format(Date(box.savedAtMillis)),
                            color = Color(0xFF9E9E9E),
                            fontSize = 11.sp
                        )
                    }
                    Button(onClick = { element.loadRecentBox(box) }) { Text("加载") }
                    Spacer(Modifier.width(6.dp))
                    OutlinedButton(onClick = { element.deleteRecentBox(box) }) {
                        Text("删除")
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("粘贴内容解析（文件选择器不好用时备用）", color = Color.White, fontSize = 14.sp)
        OutlinedTextField(
            value = pasteText,
            onValueChange = { pasteText = it },
            label = { Text("粘贴 SNBT / JSON / lua 盒子内容") },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 80.dp, max = 160.dp)
        )
        Spacer(Modifier.height(6.dp))
        OutlinedButton(
            onClick = { element.onBoxText("粘贴内容", pasteText, saveRecent = false) },
            enabled = pasteText.isNotBlank()
        ) { Text("解析粘贴内容") }
    }
}

private fun formatBoxSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(Locale.CHINA, "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.CHINA, "%.1f MB", bytes / (1024.0 * 1024.0))
}
