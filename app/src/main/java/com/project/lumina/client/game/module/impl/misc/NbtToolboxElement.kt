/*
 * PatchworkToolbox — Toolbox module (added on top of Lumina Client,
 * GPL-3.0-or-later; UNTESTED on device).
 *
 * Primary UI is graphical: a floating in-game "工具箱" button opens
 * ToolboxPanelOverlay (item spawning / enchantment editing / NBT
 * actions). Chat commands are kept only as a fallback:
 *   .give <item> [count]     .enchant <id|name> <level>
 *   .nbt copy|info|paste|craft [1-64]
 *
 * Item choices come from the session item registry sent by the server
 * (StartGamePacket.itemDefinitions, updated by ItemComponentPacket), so
 * they always match the connected protocol version (codec range
 * 291 / Bedrock 1.7.0 .. 898 / 1.21.130). Enchant/NBT/give ride
 * MobEquipmentPacket + InventorySlotPacket refresh, present in every
 * supported codec; .nbt craft needs ItemStackRequestPacket (407+).
 *
 * Original code. Functionality inspired by the *ideas* of Gatyo
 * Client's Aether and the old Toolbox; no closed-source code copied.
 * Everything here only sticks on servers that trust client-reported
 * inventory (e.g. a de-anti-cheated Nukkit-MOT anarchy server);
 * authoritative servers roll it back.
 */
package com.project.lumina.client.game.module.impl.misc

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.project.lumina.client.constructors.CheatCategory
import com.project.lumina.client.constructors.Element
import com.project.lumina.client.game.InterceptablePacket
import com.project.lumina.client.overlay.manager.OverlayManager
import com.project.lumina.client.overlay.mods.ToolboxFloatingButton
import com.project.lumina.client.overlay.mods.ToolboxPanelOverlay
import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtType
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.request.ItemStackRequest
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.request.action.CraftResultsDeprecatedAction
import org.cloudburstmc.protocol.bedrock.data.inventory.transaction.InventoryActionData
import org.cloudburstmc.protocol.bedrock.data.inventory.transaction.InventorySource
import org.cloudburstmc.protocol.bedrock.data.inventory.transaction.InventoryTransactionType
import org.cloudburstmc.protocol.bedrock.packet.InventorySlotPacket
import org.cloudburstmc.protocol.bedrock.packet.InventoryTransactionPacket
import org.cloudburstmc.protocol.bedrock.packet.ItemComponentPacket
import org.cloudburstmc.protocol.bedrock.packet.ItemStackRequestPacket
import org.cloudburstmc.protocol.bedrock.packet.MobEquipmentPacket
import org.cloudburstmc.protocol.bedrock.packet.StartGamePacket
import org.cloudburstmc.protocol.bedrock.packet.TextPacket

class NbtToolboxElement : Element(
    name = "NbtToolbox",
    category = CheatCategory.Misc,
    defaultEnabled = true
) {
    private var copiedItem: ItemData? = null
    private var craftArmedCount: Int? = null

    // ---- State read by ToolboxPanelOverlay (Compose) ----
    var itemDefinitions by mutableStateOf<List<ItemDefinition>>(emptyList())
        private set
    var copiedDescription by mutableStateOf<String?>(null)
        private set
    var statusMessage by mutableStateOf("")
        private set
    var craftArmed by mutableStateOf(false)
        private set

    private var floatingButton: ToolboxFloatingButton? = null
    private var panel: ToolboxPanelOverlay? = null

    override fun onEnabled() {
        super.onEnabled()
        showFloatingButton()
    }

    override fun onDisabled() {
        hidePanel()
        floatingButton?.let { OverlayManager.dismissOverlayWindow(it) }
        floatingButton = null
        super.onDisabled()
    }

    private fun showFloatingButton() {
        if (floatingButton != null) return
        val button = ToolboxFloatingButton(onClick = { showPanel() })
        floatingButton = button
        OverlayManager.showOverlayWindow(button)
    }

    private fun showPanel() {
        if (panel != null) return
        val overlay = ToolboxPanelOverlay(this) { panel = null }
        panel = overlay
        OverlayManager.showOverlayWindow(overlay)
    }

    private fun hidePanel() {
        panel?.let { OverlayManager.dismissOverlayWindow(it) }
        panel = null
    }

    override fun beforePacketBound(interceptablePacket: InterceptablePacket) {
        if (!isEnabled) return
        // The floating button must exist once we are in game even if the
        // module was enabled before the session/overlay started.
        if (isSessionCreated) showFloatingButton()
        when (val packet = interceptablePacket.packet) {
            is StartGamePacket -> {
                if (packet.itemDefinitions.isNotEmpty()) {
                    itemDefinitions = packet.itemDefinitions
                        .filter { it.identifier != "minecraft:air" }
                        .sortedBy { it.identifier }
                    Log.i("NbtToolbox", "item registry: ${itemDefinitions.size} items")
                }
            }
            is ItemComponentPacket -> {
                if (packet.items.isNotEmpty()) {
                    val merged = (itemDefinitions + packet.items)
                        .distinctBy { it.identifier }
                        .filter { it.identifier != "minecraft:air" }
                        .sortedBy { it.identifier }
                    itemDefinitions = merged
                }
            }
            is TextPacket -> {
                if (!isSessionCreated) return
                val message = packet.message.toString().trim()
                if ((message.startsWith(".nbt") || message.startsWith(".enchant") ||
                        message.startsWith(".give")) &&
                    session.isProxyPlayer(packet.sourceName)
                ) {
                    interceptablePacket.intercept()
                    handleCommand(message)
                }
            }
            is ItemStackRequestPacket -> {
                val count = craftArmedCount ?: return
                val template = copiedItem ?: return
                var swapped = false
                val newRequests = packet.requests.map { request ->
                    val newActions = request.actions.map { action ->
                        if (action is CraftResultsDeprecatedAction) {
                            swapped = true
                            CraftResultsDeprecatedAction(
                                arrayOf(template.toBuilder().count(count).build()),
                                action.timesCrafted
                            )
                        } else action
                    }
                    ItemStackRequest(
                        request.requestId,
                        newActions.toTypedArray(),
                        request.filterStrings,
                        request.textProcessingEventOrigin
                    )
                }
                if (swapped) {
                    packet.requests.clear()
                    packet.requests.addAll(newRequests)
                    craftArmedCount = null
                    craftArmed = false
                    feedback("NBT craft 已注入合成结果 x$count（服务端是否接受未验证）")
                }
            }
        }
    }

    // ---- Graphical-panel actions (also used by fallback commands) ----

    fun heldDescription(): String {
        if (!isSessionCreated) return "未进服"
        val hand = session.localPlayer.inventory.hand
        return if (hand.isNull || hand.count == 0) "空手" else describe(hand)
    }

    fun giveItem(definition: ItemDefinition, count: Int, toBackpack: Boolean) {
        if (!isSessionCreated) return feedback("还没进服")
        val item = ItemData.builder()
            .definition(definition)
            .count(count.coerceIn(1, 64))
            .build()
        if (!toBackpack) {
            reportHeldItem(item)
            feedback("已刷到手持: ${describe(item)}（信任型服务端才生效，未实测）")
            return
        }
        val inventory = session.localPlayer.inventory
        val slot = (0 until 36).firstOrNull {
            inventory.content[it].isNull || inventory.content[it].count == 0
        } ?: return feedback("背包没有空格")
        val old = inventory.content[slot]
        inventory.content[slot] = item
        // Tell the server via a normal inventory transaction and refresh
        // the client slot; authoritative servers will reject/roll back.
        val transaction = InventoryTransactionPacket().apply {
            transactionType = InventoryTransactionType.NORMAL
            runtimeEntityId = session.localPlayer.runtimeEntityId
            actions.add(
                InventoryActionData(
                    InventorySource.fromContainerWindowId(0), slot, old, item
                )
            )
        }
        session.serverBound(transaction)
        refreshClientSlot(slot, item)
        feedback("已刷到背包槽位 $slot: ${describe(item)}（信任型服务端才生效，未实测）")
    }

    fun enchantCatalog(): List<Pair<String, Short>> =
        ENCHANT_IDS.entries.map { it.key to it.value }.sortedBy { it.second }

    fun enchantName(id: Short): String =
        ENCHANT_IDS.entries.firstOrNull { it.value == id }?.key ?: "id$id"

    fun heldEnchants(): List<Pair<Short, Short>> {
        if (!isSessionCreated) return emptyList()
        val hand = session.localPlayer.inventory.hand
        val list = hand.tag?.getList("ench", NbtType.COMPOUND) ?: return emptyList()
        return list.map { it.getShort("id") to it.getShort("lvl") }
    }

    fun applyEnchant(enchId: Short, level: Int) {
        val hand = heldOrNull() ?: return
        val ench = currentEnchList(hand)
            .filter { it.getShort("id") != enchId }
            .toMutableList()
        ench.add(
            NbtMap.builder()
                .putShort("id", enchId)
                .putShort("lvl", level.coerceIn(-32768, 32767).toShort())
                .build()
        )
        reportHeldItem(withEnchList(hand, ench))
        feedback("已改手持附魔 ${enchantName(enchId)} lvl=$level（信任型服务端才生效，未实测）")
    }

    fun removeEnchant(enchId: Short) {
        val hand = heldOrNull() ?: return
        val ench = currentEnchList(hand).filter { it.getShort("id") != enchId }
        reportHeldItem(withEnchList(hand, ench))
        feedback("已移除手持附魔 ${enchantName(enchId)}（未实测）")
    }

    fun clearEnchants() {
        val hand = heldOrNull() ?: return
        reportHeldItem(withEnchList(hand, emptyList()))
        feedback("已清空手持全部附魔（未实测）")
    }

    fun copyHeld() {
        val hand = heldOrNull() ?: return
        copiedItem = hand.toBuilder().build()
        copiedDescription = describe(hand)
        feedback("已复制手持物品: ${describe(hand)}")
    }

    fun pasteCopied() {
        if (!isSessionCreated) return feedback("还没进服")
        val item = copiedItem ?: return feedback("还没复制物品，先点「复制手持 NBT」")
        reportHeldItem(item)
        feedback("已把已存物品报为手持（信任型服务端才生效，未实测）")
    }

    fun armCraft(count: Int) {
        if (copiedItem == null) return feedback("还没复制物品，先点「复制手持 NBT」")
        craftArmedCount = count.coerceIn(1, 64)
        craftArmed = true
        feedback("已待命 x${craftArmedCount}：去合成任意物品，下一次合成结果会被替换")
    }

    fun renameHeld(name: String) {
        val hand = heldOrNull() ?: return
        if (name.isBlank()) return feedback("名字不能为空")
        val oldTag = hand.tag ?: NbtMap.EMPTY
        val display = (oldTag.getCompound("display") ?: NbtMap.EMPTY).toBuilder()
            .putString("Name", name)
            .build()
        val newTag = oldTag.toBuilder().putCompound("display", display).build()
        reportHeldItem(hand.toBuilder().tag(newTag).build())
        feedback("已改名: $name（信任型服务端才生效，未实测）")
    }

    // ---- Fallback chat commands ----

    private fun handleCommand(message: String) {
        val args = message.split(" ").filter { it.isNotBlank() }
        when {
            args.size >= 2 && args[0] == ".nbt" && args[1] == "copy" -> copyHeld()
            args.size >= 2 && args[0] == ".nbt" && args[1] == "info" ->
                feedback(copiedDescription?.let { "已存: $it" } ?: "还没复制物品")
            args.size >= 2 && args[0] == ".nbt" && args[1] == "paste" -> pasteCopied()
            args.size >= 2 && args[0] == ".nbt" && args[1] == "craft" ->
                armCraft(args.getOrNull(2)?.toIntOrNull() ?: 1)
            args.size >= 3 && args[0] == ".enchant" -> {
                val enchId = ENCHANT_IDS[args[1].lowercase()] ?: args[1].toShortOrNull()
                val level = args[2].toIntOrNull()
                if (enchId == null || level == null) {
                    feedback("用法: .enchant <附魔名|id> <等级>")
                } else applyEnchant(enchId, level)
            }
            args.size >= 2 && args[0] == ".give" -> {
                val wanted = args[1].lowercase()
                val def = itemDefinitions.firstOrNull {
                    it.identifier.lowercase() == wanted ||
                        it.identifier.lowercase() == "minecraft:$wanted"
                } ?: itemDefinitions.firstOrNull {
                    it.identifier.lowercase().contains(wanted)
                }
                if (def == null) {
                    feedback("物品列表里没找到 $wanted（先进服，列表来自服务器注册表）")
                } else {
                    giveItem(def, args.getOrNull(2)?.toIntOrNull() ?: 64, false)
                }
            }
            else -> feedback("图形菜单点悬浮「工具箱」按钮；指令备用: .give/.enchant/.nbt")
        }
    }

    // ---- Helpers ----

    private fun heldOrNull(): ItemData? {
        if (!isSessionCreated) {
            feedback("还没进服")
            return null
        }
        val hand = session.localPlayer.inventory.hand
        if (hand.isNull || hand.count == 0) {
            feedback("手里没东西，先拿着物品")
            return null
        }
        return hand
    }

    private fun currentEnchList(hand: ItemData): List<NbtMap> =
        hand.tag?.getList("ench", NbtType.COMPOUND)?.toList() ?: emptyList()

    private fun withEnchList(hand: ItemData, ench: List<NbtMap>): ItemData {
        val oldTag = hand.tag ?: NbtMap.EMPTY
        val newTag = oldTag.toBuilder()
            .putList("ench", NbtType.COMPOUND, ench)
            .build()
        return hand.toBuilder().tag(newTag).build()
    }

    /** Report [item] as held, mirror locally, refresh the client slot UI. */
    private fun reportHeldItem(item: ItemData) {
        val inventory = session.localPlayer.inventory
        inventory.hand = item
        val packet = MobEquipmentPacket().apply {
            runtimeEntityId = session.localPlayer.runtimeEntityId
            this.item = item
            inventorySlot = inventory.heldItemSlot
            hotbarSlot = inventory.heldItemSlot
            containerId = 0
        }
        session.serverBound(packet)
        refreshClientSlot(inventory.heldItemSlot, item)
        Log.i("NbtToolbox", "reported held item ${describe(item)} slot=${inventory.heldItemSlot}")
    }

    private fun refreshClientSlot(slot: Int, item: ItemData) {
        try {
            val packet = InventorySlotPacket().apply {
                containerId = 0
                this.slot = slot
                this.item = item
            }
            session.clientBound(packet)
        } catch (e: Exception) {
            Log.w("NbtToolbox", "client slot refresh failed: ${e.message}")
        }
    }

    private fun describe(item: ItemData): String {
        val tagKeys = item.tag?.keys?.joinToString(",") ?: "无NBT"
        return "${item.definition.identifier} x${item.count} [$tagKeys]"
    }

    private fun feedback(message: String) {
        statusMessage = message
        if (isSessionCreated) {
            session.displayClientMessage("§a[工具箱] §r$message", TextPacket.Type.RAW)
        }
    }

    companion object {
        // Bedrock enchantment ids (subset; numeric ids always accepted).
        private val ENCHANT_IDS: Map<String, Short> = mapOf(
            "protection" to 0, "fire_protection" to 1, "feather_falling" to 2,
            "blast_protection" to 3, "projectile_protection" to 4, "thorns" to 5,
            "respiration" to 6, "depth_strider" to 7, "aqua_affinity" to 8,
            "sharpness" to 9, "smite" to 10, "bane_of_arthropods" to 11,
            "knockback" to 12, "fire_aspect" to 13, "looting" to 14,
            "efficiency" to 15, "silk_touch" to 16, "unbreaking" to 17,
            "fortune" to 18, "power" to 19, "punch" to 20, "flame" to 21,
            "infinity" to 22, "luck_of_the_sea" to 23, "lure" to 24,
            "frost_walker" to 25, "mending" to 26, "binding" to 27,
            "vanishing" to 28, "impaling" to 29, "riptide" to 30,
            "loyalty" to 31, "channeling" to 32, "multishot" to 33,
            "piercing" to 34, "quick_charge" to 35, "soul_speed" to 36,
            "swift_sneak" to 37, "density" to 38, "breach" to 39,
            "wind_burst" to 40
        )
    }
}
