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

import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.project.lumina.client.activity.BoxFilePickerActivity
import com.project.lumina.client.application.AppContext
import com.project.lumina.client.constructors.CheatCategory
import com.project.lumina.client.constructors.Element
import com.project.lumina.client.game.InterceptablePacket
import com.project.lumina.client.game.module.impl.misc.toolbox.BoxFileParser
import com.project.lumina.client.game.module.impl.misc.toolbox.BoxFileStore
import com.project.lumina.client.game.module.impl.misc.toolbox.BoxFolderStore
import com.project.lumina.client.game.module.impl.misc.toolbox.ChineseNames
import com.project.lumina.client.game.module.impl.misc.toolbox.NbtNode
import com.project.lumina.client.game.module.impl.misc.toolbox.NbtTree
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

    /** NBT tree editor state (B). Root is mutated by the panel. */
    var editorRoot by mutableStateOf<NbtNode?>(null)
        private set
    var editorSourceLabel by mutableStateOf("未载入")
        private set
    private var editorSnapshot: NbtNode? = null

    /** Box-file import state (C). */
    class BoxPreview(
        val fileName: String,
        val root: NbtNode,
        val interpreted: NbtTree.Interpreted,
        val sourceDescription: String
    )

    var boxPreview by mutableStateOf<BoxPreview?>(null)
        private set
    var boxError by mutableStateOf<String?>(null)
        private set
    var recentBoxes by mutableStateOf<List<BoxFileStore.RecentBox>>(emptyList())
        private set

    /** Panel tab kept here so returning from the system picker
     *  lands back on the box-import tab instead of resetting. */
    var panelTab by mutableStateOf(0)

    /** Box folder (SAF tree) state: pick once, then tap from list. */
    var boxFolderName by mutableStateOf<String?>(null)
        private set
    var boxFolderFiles by mutableStateOf<List<BoxFolderStore.BoxFolderFile>>(emptyList())
        private set
    var boxFolderScanning by mutableStateOf(false)
        private set
    var boxFolderNotice by mutableStateOf<String?>(null)
        private set
    private var boxFolderLoaded = false
    private val mainHandler = Handler(Looper.getMainLooper())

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
        refreshRecentBoxes()
        // Remembered box folder: list it automatically, no re-picking.
        if (!boxFolderLoaded && BoxFolderStore.savedTreeUri() != null) {
            refreshBoxFolder()
        }
        val overlay = ToolboxPanelOverlay(this) { panel = null }
        panel = overlay
        OverlayManager.showOverlayWindow(overlay)
    }

    private fun hidePanel() {
        // Clear the reference too: dismissOverlayWindow does not run
        // the overlay's onDismiss callback, and showPanel() would
        // otherwise think the panel is still up (box import flow).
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
        if (!isSessionCreated) return feedback("还没进服，先进服再刷物品")
        val item = ItemData.builder()
            .definition(definition)
            .count(count.coerceIn(1, 64))
            .build()
        giveItemData(item, toBackpack)
    }

    /** Shared give path for plain items, edited NBT and box files. */
    fun giveItemData(item: ItemData, toBackpack: Boolean) {
        if (!isSessionCreated) return feedback("还没进服，先进服再刷物品")
        if (!toBackpack) {
            reportHeldItem(item)
            feedback("已刷到手持: ${describe(item)}（信任型服务端才生效，未实测）")
            return
        }
        val inventory = session.localPlayer.inventory
        val slot = (0 until 36).firstOrNull {
            inventory.content[it].isNull || inventory.content[it].count == 0
        } ?: return feedback("背包没有空格，先腾一个格子")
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

    /** Full enchant catalog with Chinese names (D). */
    fun enchantCatalog(): List<ChineseNames.EnchantInfo> = ChineseNames.ENCHANTS

    fun enchantName(id: Short): String = ChineseNames.enchantChinese(id)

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

    // ---- B: NBT tree editor ----

    val isInServer: Boolean get() = isSessionCreated

    fun loadHeldIntoEditor() {
        if (!isSessionCreated) {
            return feedback("还没进服：可以先点「新建潜影盒/箱子模板」编辑，进服后再应用到手持")
        }
        val hand = session.localPlayer.inventory.hand
        if (hand.isNull || hand.count == 0) {
            return feedback("手里没东西：先拿着物品再载入，或点「新建潜影盒/箱子模板」")
        }
        setEditorRoot(NbtTree.rootFromItem(hand), "手持 ${describe(hand)}")
        feedback("已载入手持物品到 NBT 树")
    }

    fun loadEditorTemplate(shulker: Boolean) {
        setEditorRoot(
            NbtTree.template(shulker),
            if (shulker) "新建空白潜影盒模板" else "新建空白箱子模板"
        )
        feedback("已新建${if (shulker) "潜影盒" else "箱子"}模板，编辑后点「应用到手持」")
    }

    fun setEditorRoot(root: NbtNode, sourceLabel: String) {
        editorRoot = root
        editorSnapshot = root.deepCopy()
        editorSourceLabel = sourceLabel
    }

    /** Reset = restore the snapshot taken when the root was loaded. */
    fun resetEditor() {
        val snapshot = editorSnapshot ?: return feedback("还没载入任何物品，无可重置")
        editorRoot = snapshot.deepCopy()
        feedback("已重置到载入时的状态（$editorSourceLabel）")
    }

    fun applyEditorToHand() {
        val root = editorRoot ?: return feedback("NBT 树是空的，先载入手持或新建模板")
        applyInterpretedToHand(NbtTree.interpret(root))
    }

    private fun applyInterpretedToHand(interpreted: NbtTree.Interpreted) {
        val item = buildItem(interpreted) ?: return
        giveItemData(item, toBackpack = false)
        if (interpreted.warnings.isNotEmpty()) {
            feedback(
                "已应用到手持: ${describe(item)}；注意：" +
                    interpreted.warnings.joinToString("；") +
                    "（Block/WasPickedUp 仅展示不应用）"
            )
        }
    }

    /**
     * Interpreted fields -> ItemData using the session registry.
     * Null + feedback when not in a server or the id is unknown here.
     */
    fun buildItem(interpreted: NbtTree.Interpreted): ItemData? {
        if (!isSessionCreated) {
            feedback("还没进服：物品列表来自服务器注册表，进服后才能应用/刷出")
            return null
        }
        val identifier = interpreted.identifier ?: run {
            feedback("没有物品 id，无法应用")
            return null
        }
        val definition = itemDefinitions.firstOrNull { it.identifier == identifier }
            ?: run {
                feedback(
                    "当前服务器物品列表里没有 $identifier" +
                        "（版本对不上或 id 写错了），已取消"
                )
                return null
            }
        return ItemData.builder()
            .definition(definition)
            .count(interpreted.count)
            .damage(interpreted.damage)
            .tag(interpreted.tag)
            .build()
    }

    // ---- C: box-file import ----

    fun refreshRecentBoxes() {
        recentBoxes = runCatching { BoxFileStore.list() }.getOrDefault(emptyList())
    }

    /**
     * Pick the box folder once via the system folder picker
     * (ACTION_OPEN_DOCUMENT_TREE). The grant is persisted, so later
     * panel opens list the folder directly.
     */
    fun requestBoxFolderPick() {
        panelTab = 3
        BoxFilePickerActivity.pendingTreeCallback = { treeUri, folderName, error ->
            when {
                treeUri != null -> {
                    BoxFolderStore.saveFolder(Uri.parse(treeUri), folderName)
                    boxFolderName = folderName
                    boxError = null
                    refreshBoxFolder()
                }
                error != null -> {
                    boxError = error
                    feedback(error)
                }
            }
            showPanel()
        }
        hidePanel()
        try {
            val intent = Intent(AppContext.instance, BoxFilePickerActivity::class.java)
                .putExtra(
                    BoxFilePickerActivity.EXTRA_MODE,
                    BoxFilePickerActivity.MODE_TREE
                )
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            AppContext.instance.startActivity(intent)
        } catch (e: Exception) {
            BoxFilePickerActivity.pendingTreeCallback = null
            boxError = "打不开文件夹选择器：${e.message}。也可以用下方「单个文件导入」。"
            feedback(boxError!!)
            showPanel()
        }
    }

    /** (Re)scan the remembered folder on a background thread. */
    fun refreshBoxFolder() {
        val treeUri = BoxFolderStore.savedTreeUri() ?: run {
            boxFolderName = null
            boxFolderFiles = emptyList()
            boxFolderNotice = null
            return
        }
        boxFolderName = BoxFolderStore.savedFolderName() ?: boxFolderName
        if (boxFolderScanning) return
        boxFolderScanning = true
        Thread {
            val result = BoxFolderStore.scan(treeUri)
            mainHandler.post {
                boxFolderScanning = false
                boxFolderLoaded = true
                boxFolderName = result.folderName
                boxFolderFiles = result.files
                boxFolderNotice = when {
                    result.error != null -> result.error
                    result.files.isEmpty() ->
                        "这个文件夹（含子文件夹）里没有 .txt/.lua 盒子文件，" +
                            "确认盒子放在这里，或点「更换文件夹」选别的路径。"
                    result.truncated ->
                        "文件太多，只列出前 ${result.files.size} 个" +
                            "（子文件夹最多深入 ${BoxFolderStore.MAX_DEPTH} 层、" +
                            "最多 ${BoxFolderStore.MAX_FILES} 个），" +
                            "可以把盒子集中到一个文件夹再选。"
                    else -> null
                }
                if (result.error != null) boxError = result.error
            }
        }.start()
    }

    /** Tap a listed box file: read + parse + preview, no picker. */
    fun loadBoxFolderFile(file: BoxFolderStore.BoxFolderFile) {
        boxError = null
        feedback("正在加载 ${file.displayName}…")
        Thread {
            val (content, error) = BoxFolderStore.readText(file.uriString)
            mainHandler.post {
                when {
                    content != null ->
                        onBoxText(file.displayName, content, saveRecent = true)
                    error != null -> {
                        boxError = error
                        feedback(error)
                    }
                }
            }
        }.start()
    }

    /**
     * Hide the panel (overlay would cover the system picker) and open
     * SAF via the trampoline activity; result reopens the panel.
     */
    fun requestBoxImport() {
        panelTab = 3
        BoxFilePickerActivity.pendingCallback = { fileName, content, error ->
            when {
                content != null -> onBoxText(fileName ?: "盒子文件", content, saveRecent = true)
                error != null -> {
                    boxError = error
                    feedback(error)
                }
            }
            showPanel()
        }
        hidePanel()
        try {
            val intent = Intent(AppContext.instance, BoxFilePickerActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            AppContext.instance.startActivity(intent)
        } catch (e: Exception) {
            BoxFilePickerActivity.pendingCallback = null
            boxError = "打不开文件选择器：${e.message}。也可以把盒子内容粘贴到下方文本框解析。"
            feedback(boxError!!)
            showPanel()
        }
    }

    /** Parse box text (from SAF, recent cache, or pasted text). */
    fun onBoxText(fileName: String, content: String, saveRecent: Boolean) {
        when (val outcome = BoxFileParser.parse(fileName, content)) {
            is BoxFileParser.Outcome.Ok -> {
                val result = outcome.result
                boxPreview = BoxPreview(
                    fileName, result.root, result.interpreted, result.sourceDescription
                )
                boxError = null
                if (saveRecent) {
                    recentBoxes = runCatching {
                        BoxFileStore.save(fileName, content)
                    }.getOrDefault(recentBoxes)
                }
                val id = result.interpreted.identifier ?: ""
                feedback(
                    "已解析 $fileName：${ChineseNames.itemLabel(id)} x${result.interpreted.count}" +
                        "（${result.sourceDescription}），点「刷到手持」"
                )
            }
            is BoxFileParser.Outcome.Failed -> {
                boxPreview = null
                boxError = outcome.chineseError
                feedback("盒子文件解析失败，看面板里的说明")
            }
        }
    }

    fun loadRecentBox(box: BoxFileStore.RecentBox) {
        val content = BoxFileStore.read(box)
        if (content == null) {
            boxError = "最近导入的缓存读不到了（${box.displayName}），请重新导入文件"
            refreshRecentBoxes()
            return
        }
        onBoxText(box.displayName, content, saveRecent = false)
    }

    fun deleteRecentBox(box: BoxFileStore.RecentBox) {
        recentBoxes = runCatching { BoxFileStore.delete(box) }.getOrDefault(recentBoxes)
        feedback("已删除最近导入：${box.displayName}")
    }

    fun applyBoxPreview(toBackpack: Boolean) {
        val preview = boxPreview ?: return feedback("还没导入盒子文件")
        val item = buildItem(preview.interpreted) ?: return
        giveItemData(item, toBackpack)
        if (preview.interpreted.warnings.isNotEmpty()) {
            feedback(
                "已刷出 ${describe(item)}；注意：" +
                    preview.interpreted.warnings.joinToString("；")
            )
        }
    }

    /** Send the parsed box into the NBT tree editor for tweaking. */
    fun editBoxInTree() {
        val preview = boxPreview ?: return feedback("还没导入盒子文件")
        val root = preview.root.deepCopy()
        if (root.name != "Root") root.name = "Root"
        setEditorRoot(root, "盒子文件 ${preview.fileName}")
        feedback("已把盒子放进 NBT 树，切到「NBT树」页编辑")
    }

    fun clearBoxPreview() {
        boxPreview = null
        boxError = null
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
                val enchId = ENCHANT_IDS[args[1].lowercase()]
                    ?: ChineseNames.ENCHANTS.firstOrNull {
                        it.chinese == args[1] || it.aliases.split(" ").contains(args[1])
                    }?.id
                    ?: args[1].toShortOrNull()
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
        val zh = ChineseNames.itemChinese(item.definition.identifier)
        val label = if (zh != null) "$zh ${item.definition.identifier}"
            else item.definition.identifier
        return "$label x${item.count} [$tagKeys]"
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
