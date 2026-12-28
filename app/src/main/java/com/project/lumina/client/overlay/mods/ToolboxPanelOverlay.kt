/*
 * PatchworkToolbox graphical panel (added on top of Lumina Client,
 * GPL-3.0-or-later; UNTESTED on device).
 *
 * This is the primary UI for the Toolbox features: a floating in-game
 * button opens a Compose panel with item spawning, enchantment editing
 * and NBT actions. Chat commands (.nbt/.enchant/.give) remain as a
 * fallback only. Item choices come from the session item registry the
 * server sent (StartGamePacket / ItemComponentPacket), so the list
 * always matches the connected server/protocol version; before joining
 * a server the list is empty and the panel says so.
 */
package com.project.lumina.client.overlay.mods

import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.project.lumina.client.overlay.manager.OverlayManager
import com.project.lumina.client.overlay.manager.OverlayWindow
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition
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
            // Focusable so the search / rename text fields can take keyboard
            // input; the base overlay params are FLAG_NOT_FOCUSABLE.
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
        var tab by remember { mutableStateOf(0) }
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
                    .fillMaxWidth(0.94f)
                    .heightIn(max = 640.dp)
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("刷物品", "附魔编辑", "NBT").forEachIndexed { index, label ->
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
                        else -> NbtTab(element)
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
        val q = query.trim().lowercase()
        val base = if (q.isEmpty()) {
            val common = commonIds.mapNotNull { id -> all.firstOrNull { it.identifier == id } }
            common + all.filter { it !in common }
        } else {
            all.filter { it.identifier.lowercase().contains(q) }
        }
        base.take(200)
    }
    Column {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("搜索物品 (如 diamond / sword / shulker)") },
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
            items(shown, key = { it.identifier + ":" + it.runtimeId }) { def ->
                val isSelected = selected?.identifier == def.identifier
                Text(
                    text = (if (isSelected) "▶ " else "") + def.identifier,
                    color = if (isSelected) Color(0xFF9CCC65) else Color.White,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selected = def }
                        .padding(vertical = 6.dp, horizontal = 4.dp)
                )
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

@Composable
private fun EnchantTab(element: NbtToolboxElement) {
    var query by remember { mutableStateOf("") }
    var levelText by remember { mutableStateOf("255") }
    var selected by remember { mutableStateOf<Pair<String, Short>?>(null) }
    val enchants = remember { element.enchantCatalog() }
    val shown = enchants.filter { it.first.contains(query.trim().lowercase()) }
    val held = element.heldEnchants()
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        if (held.isNotEmpty()) {
            Text(
                "手持已有附魔: " + held.joinToString(", ") { (id, lvl) ->
                    "${element.enchantName(id)} $lvl"
                },
                color = Color(0xFFBDBDBD),
                fontSize = 12.sp
            )
            Spacer(Modifier.height(6.dp))
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("搜索附魔 (如 sharpness / protection)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
            items(shown, key = { it.second.toInt() }) { (name, id) ->
                val isSelected = selected?.second == id
                Text(
                    text = (if (isSelected) "▶ " else "") + "$name (id $id)",
                    color = if (isSelected) Color(0xFF9CCC65) else Color.White,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selected = name to id }
                        .padding(vertical = 6.dp, horizontal = 4.dp)
                )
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val sel = selected ?: return@Button
                    val level = levelText.toIntOrNull() ?: return@Button
                    element.applyEnchant(sel.second, level)
                },
                enabled = selected != null
            ) { Text("应用到手持") }
            OutlinedButton(
                onClick = { selected?.let { element.removeEnchant(it.second) } },
                enabled = selected != null
            ) { Text("移除该附魔") }
            OutlinedButton(onClick = { element.clearEnchants() }) { Text("清空全部附魔") }
        }
    }
}

@Composable
private fun NbtTab(element: NbtToolboxElement) {
    var craftCount by remember { mutableStateOf(64f) }
    var renameText by remember { mutableStateOf("") }
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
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
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { element.copyHeld() }) { Text("复制手持 NBT") }
            OutlinedButton(onClick = { element.pasteCopied() }) { Text("粘贴到手持") }
        }
        Spacer(Modifier.height(12.dp))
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
        Button(onClick = { element.armCraft(craftCount.roundToInt()) }) {
            Text("待命合成替换 (Gatyo 式)")
        }
        Spacer(Modifier.height(14.dp))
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
}
