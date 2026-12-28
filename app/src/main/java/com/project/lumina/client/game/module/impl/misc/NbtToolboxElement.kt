/*
 * Toolbox Reborn — NBT module (added on top of Lumina Client, GPLv3;
 * UNTESTED on device as of first build)
 *
 * Version coverage: uses only packet types present across Lumina's whole
 * codec range (protocol 291 / Bedrock 1.7.0 .. 898 / 1.21.130).
 * .nbt copy/info/paste and .enchant ride MobEquipmentPacket + TextPacket,
 * which exist in every supported codec. .nbt craft needs
 * ItemStackRequestPacket/CraftResultsDeprecatedAction, which only exist
 * from protocol 407 (Bedrock 1.16.0) up; on older clients that packet
 * never arrives, so craft simply never triggers (copy/enchant still work
 * in principle). Nothing here is hard-coded to the 1.21.130 wire format —
 * each codec serializes these packets for its own protocol version.
 *
 * Original code written for this project. Functionality is inspired by the
 * *ideas* of Gatyo Client's Aether (.nbt copy / .nbt craft) and the old
 * Toolbox (edit held item / enchantments); no closed-source code from either
 * was copied. Intended to be dropped into Lumina Client (GPLv3) — see
 * INTEGRATION.md. If distributed as part of Lumina, GPLv3 applies.
 *
 * Commands (typed in chat, intercepted locally, never sent to the server):
 *   .nbt copy            remember the held item (definition + NBT tag)
 *   .nbt info            show what is remembered
 *   .nbt paste           put the remembered item into the hand slot
 *                        (MobEquipmentPacket; only sticks on servers that
 *                         trust client-reported held items, e.g. the user's
 *                         modified Nukkit-MOT anarchy server)
 *   .nbt craft [1-64]    arm: replace the result of the NEXT crafting
 *                        ItemStackRequest with the remembered item
 *                        (CraftResultsDeprecatedAction resultItems swap).
 *                        Authoritative servers recompute recipe results and
 *                        will ignore/reject this; untested everywhere.
 *   .enchant <id|name> <level>
 *                        rewrite the held item's "ench" NBT list and report
 *                        it via MobEquipmentPacket (same trust caveat).
 *
 * Known gaps (phase 1):
 *   - .give of arbitrary items is NOT implemented: at packet layer there is
 *     no way to create an item ex nihilo on a server-authoritative server.
 *     .nbt paste is the closest equivalent on a trusting server.
 *   - Client inventory UI may not refresh after MobEquipmentPacket alone;
 *     an InventorySlotPacket client-bound refresh still needs field checks
 *     against the target protocol version.
 *   - Direction: NetBound dispatches beforePacketBound for BOTH directions,
 *     so outbound chat is recognised the same way CmdListener does it
 *     (TextPacket whose sourceName is the proxy player). Verify on device.
 */
package com.project.lumina.client.game.module.impl.misc

import android.util.Log
import com.project.lumina.client.constructors.CheatCategory
import com.project.lumina.client.constructors.Element
import com.project.lumina.client.game.InterceptablePacket
import org.cloudburstmc.nbt.NbtMap
import org.cloudburstmc.nbt.NbtType
import org.cloudburstmc.protocol.bedrock.data.inventory.ItemData
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.request.ItemStackRequest
import org.cloudburstmc.protocol.bedrock.data.inventory.itemstack.request.action.CraftResultsDeprecatedAction
import org.cloudburstmc.protocol.bedrock.packet.ItemStackRequestPacket
import org.cloudburstmc.protocol.bedrock.packet.MobEquipmentPacket
import org.cloudburstmc.protocol.bedrock.packet.TextPacket

class NbtToolboxElement : Element(
    name = "NbtToolbox",
    category = CheatCategory.Misc,
    // Default on so the .nbt/.enchant chat commands work without first
    // hunting for the toggle in the Misc tab (added for Toolbox Reborn).
    defaultEnabled = true
) {
    private var copiedItem: ItemData? = null
    private var craftArmedCount: Int? = null

    override fun beforePacketBound(interceptablePacket: InterceptablePacket) {
        if (!isEnabled || !isSessionCreated) return
        when (val packet = interceptablePacket.packet) {
            is TextPacket -> {
                val message = packet.message.toString().trim()
                if ((message.startsWith(".nbt") || message.startsWith(".enchant")) &&
                    session.isProxyPlayer(packet.sourceName)
                ) {
                    interceptablePacket.intercept()
                    handleCommand(message)
                }
            }
            is ItemStackRequestPacket -> {
                val count = craftArmedCount ?: return
                val template = copiedItem ?: return
                // Swap the deprecated craft-result payload for the copied
                // item. The CraftRecipeAction itself is left untouched, so
                // the server still sees a normal recipe craft; whether the
                // claimed result is honoured is entirely server-side.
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
                    feedback("§aNBT craft 已注入合成结果 x$count（服务端是否接受未验证）")
                }
            }
        }
    }

    private fun handleCommand(message: String) {
        val args = message.split(" ").filter { it.isNotBlank() }
        when {
            args.size >= 2 && args[0] == ".nbt" && args[1] == "copy" -> {
                val hand = session.localPlayer.inventory.hand
                if (hand.isNull || hand.count == 0) {
                    feedback("§c手里没东西，先拿着要复制的物品")
                    return
                }
                copiedItem = hand.toBuilder().build()
                feedback("§a已复制手持物品: ${describe(hand)}")
            }
            args.size >= 2 && args[0] == ".nbt" && args[1] == "info" -> {
                val item = copiedItem
                feedback(if (item == null) "§e还没复制物品，先 .nbt copy" else "§a已存: ${describe(item)}")
            }
            args.size >= 2 && args[0] == ".nbt" && args[1] == "paste" -> {
                val item = copiedItem ?: return feedback("§c还没复制物品，先 .nbt copy")
                reportHeldItem(item)
                feedback("§a已把已存物品报为手持（信任型服务端才生效，未实测）")
            }
            args.size >= 2 && args[0] == ".nbt" && args[1] == "craft" -> {
                if (copiedItem == null) return feedback("§c还没复制物品，先 .nbt copy")
                val count = (args.getOrNull(2)?.toIntOrNull() ?: 1).coerceIn(1, 64)
                craftArmedCount = count
                feedback("§e已待命 x$count：现在去合成任意物品，下一次合成结果会被替换")
            }
            args.size >= 3 && args[0] == ".enchant" -> {
                val enchId = ENCHANT_IDS[args[1].lowercase()] ?: args[1].toShortOrNull()
                val level = args[2].toIntOrNull()
                if (enchId == null || level == null) {
                    feedback("§c用法: .enchant <附魔名|id> <等级>，如 .enchant sharpness 255")
                    return
                }
                enchantHeld(enchId, level.coerceIn(-32768, 32767).toShort())
            }
            else -> feedback("§e命令: .nbt copy|info|paste|craft [数量] / .enchant <名|id> <等级>")
        }
    }

    private fun enchantHeld(enchId: Short, level: Short) {
        val hand = session.localPlayer.inventory.hand
        if (hand.isNull || hand.count == 0) return feedback("§c手里没东西")
        val oldTag = hand.tag ?: NbtMap.EMPTY
        val ench = (oldTag.getList("ench", NbtType.COMPOUND)?.toMutableList() ?: mutableListOf())
            .filter { it.getShort("id") != enchId }
            .toMutableList()
        ench.add(
            NbtMap.builder()
                .putShort("id", enchId)
                .putShort("lvl", level)
                .build()
        )
        val newTag = oldTag.toBuilder()
            .putList("ench", NbtType.COMPOUND, ench)
            .build()
        reportHeldItem(hand.toBuilder().tag(newTag).build())
        feedback("§a已改手持附魔 id=$enchId lvl=$level（信任型服务端才生效，未实测）")
    }

    /** Report [item] as the held item and mirror it in the local inventory model. */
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
        Log.i("NbtToolbox", "reported held item ${describe(item)} slot=${inventory.heldItemSlot}")
    }

    private fun describe(item: ItemData): String {
        val tagKeys = item.tag?.keys?.joinToString(",") ?: "无NBT"
        return "${item.definition.identifier} x${item.count} [$tagKeys]"
    }

    private fun feedback(message: String) {
        session.displayClientMessage(message, TextPacket.Type.RAW)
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
            "swift_sneak" to 37
        )
    }
}
