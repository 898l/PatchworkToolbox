/*
 * PatchworkToolbox connection diagnostics (added on top of Lumina
 * Client, GPL-3.0-or-later).
 *
 * Independent singleton recording a stage timeline for the relay /
 * overlay so a stuck loading screen (e.g. MC hanging at 42%) can be
 * diagnosed from a screenshot or copied text instead of guesswork.
 * It distinguishes the cases that look identical on screen:
 *   - relay running but MC never connected to it (local world /
 *     game-start loading: the relay is not in the path at all),
 *   - MC connected, login/resource-pack/spawn sequence stalled at a
 *     specific milestone packet,
 *   - packets swallowed by a listener or lost to a decode failure.
 *
 * The toolbox panel can read [snapshotText] / [revision] later; the
 * standalone diagnostics overlay already does. No credentials, tokens
 * or packet payloads are recorded — only names, stages and counts.
 */
package com.project.lumina.relay.diagnostics

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

object ConnectionDiagnostics {

    enum class Direction(val label: String) {
        FROM_CLIENT("MC客户端->中继"),
        FROM_SERVER("目标服->中继")
    }

    data class Event(val timeMs: Long, val stage: String, val detail: String)

    private const val MAX_EVENTS = 300

    private val lock = Any()
    private val events = ArrayDeque<Event>()
    private val revisionCounter = AtomicLong(0)

    /** Bumped on every recorded change; UI polls this to refresh. */
    val revision: Long get() = revisionCounter.get()

    // ---- Relay / overlay state ----
    @Volatile var relayRunning: Boolean = false; private set
    @Volatile var relayBindAddress: String? = null; private set
    @Volatile var remoteTarget: String? = null; private set
    @Volatile var overlayShowing: Boolean = false; private set
    @Volatile var overlayDetail: String = ""; private set

    // ---- Session / negotiation state ----
    @Volatile var clientSessionSeen: Boolean = false; private set
    @Volatile var serverSessionSeen: Boolean = false; private set
    @Volatile var clientProtocolReported: Int? = null; private set
    @Volatile var codecProtocolSelected: Int? = null; private set
    @Volatile var codecMinecraftVersion: String? = null; private set
    @Volatile var serverCompressionThreshold: Int? = null; private set
    @Volatile var serverCompressionAlgorithm: String? = null; private set
    @Volatile var serverEncryptionEnabled: Boolean = false; private set
    @Volatile var disconnectReason: String? = null; private set

    // ---- Packet flow state ----
    @Volatile var lastStage: String = "未启动"; private set
    @Volatile var lastStageTimeMs: Long = 0; private set
    @Volatile var lastClientPacket: String? = null; private set
    @Volatile var lastClientPacketTimeMs: Long = 0; private set
    @Volatile var lastServerPacket: String? = null; private set
    @Volatile var lastServerPacketTimeMs: Long = 0; private set
    @Volatile var clientPacketCount: Long = 0; private set
    @Volatile var serverPacketCount: Long = 0; private set
    @Volatile var interceptedCount: Long = 0; private set
    @Volatile var decodeFailureCount: Long = 0; private set

    /**
     * Login/spawn milestone packets mapped to a human stage label.
     * Anything not listed only updates last-packet/count, so the
     * timeline is not flooded by chunk/entity traffic.
     */
    private val milestones: Map<String, String> = mapOf(
        "RequestNetworkSettingsPacket" to "MC请求网络设置(上报协议版本)",
        "NetworkSettingsPacket" to "网络设置/压缩协商",
        "LoginPacket" to "MC发送Login",
        "ServerToClientHandshakePacket" to "服务端加密握手",
        "ClientToServerHandshakePacket" to "客户端加密握手应答",
        "PlayStatusPacket" to "PlayStatus(登录成功/出生状态)",
        "ResourcePacksInfoPacket" to "服务端下发资源包信息",
        "ResourcePackClientResponsePacket" to "MC资源包应答",
        "ResourcePackStackPacket" to "服务端下发资源包栈",
        "ResourcePackChunkRequestPacket" to "MC请求资源包分片",
        "ResourcePackChunkDataPacket" to "服务端下发资源包分片",
        "StartGamePacket" to "StartGame(世界参数/物品表)",
        "ItemComponentPacket" to "ItemComponent(物品组件)",
        "BiomeDefinitionListPacket" to "BiomeDefinitionList(生物群系定义)",
        "AvailableEntityIdentifiersPacket" to "AvailableEntityIdentifiers",
        "CreativeContentPacket" to "CreativeContent(创造物品栏)",
        "CraftingDataPacket" to "CraftingData(合成表)",
        "AvailableCommandsPacket" to "AvailableCommands(指令表)",
        "RequestChunkRadiusPacket" to "MC请求区块半径",
        "ChunkRadiusUpdatedPacket" to "服务端确认区块半径",
        "LevelChunkPacket" to "服务端下发区块",
        "SetLocalPlayerAsInitializedPacket" to "MC已初始化本地玩家(已进服)",
        "DisconnectPacket" to "Disconnect(断开)"
    )

    fun reset(reason: String) {
        synchronized(lock) { events.clear() }
        clientSessionSeen = false
        serverSessionSeen = false
        clientProtocolReported = null
        codecProtocolSelected = null
        codecMinecraftVersion = null
        serverCompressionThreshold = null
        serverCompressionAlgorithm = null
        serverEncryptionEnabled = false
        disconnectReason = null
        lastClientPacket = null
        lastServerPacket = null
        lastClientPacketTimeMs = 0
        lastServerPacketTimeMs = 0
        clientPacketCount = 0
        serverPacketCount = 0
        interceptedCount = 0
        decodeFailureCount = 0
        setStage("已重置")
        event("诊断重置", reason)
    }

    fun event(stage: String, detail: String = "") {
        synchronized(lock) {
            events.addLast(Event(System.currentTimeMillis(), stage, detail))
            while (events.size > MAX_EVENTS) events.removeFirst()
        }
        revisionCounter.incrementAndGet()
    }

    fun error(stage: String, throwable: Throwable) {
        event(stage, "异常: ${throwable.javaClass.simpleName}: ${throwable.message ?: ""}")
    }

    private fun setStage(stage: String) {
        lastStage = stage
        lastStageTimeMs = System.currentTimeMillis()
    }

    fun setRelayState(running: Boolean, bindAddress: String?, target: String?) {
        relayRunning = running
        if (bindAddress != null) relayBindAddress = bindAddress
        if (target != null) remoteTarget = target
        if (running) setStage("中继已启动,等待MC连接")
        revisionCounter.incrementAndGet()
    }

    fun setOverlayState(showing: Boolean, detail: String) {
        overlayShowing = showing
        overlayDetail = detail
        event("悬浮窗", if (showing) "已显示($detail)" else "已隐藏($detail)")
    }

    fun onClientSessionCreated(detail: String) {
        clientSessionSeen = true
        setStage("MC已连接中继(RakNet)")
        event("MC连接中继", detail)
    }

    fun onServerConnected(detail: String) {
        serverSessionSeen = true
        setStage("中继已连接目标服(RakNet)")
        event("中继连接目标服", detail)
    }

    fun setProtocol(clientReported: Int, codecProtocol: Int, codecMinecraft: String) {
        clientProtocolReported = clientReported
        codecProtocolSelected = codecProtocol
        codecMinecraftVersion = codecMinecraft
        val mismatch = if (clientReported != codecProtocol)
            " ⚠上报与选定codec不一致(回落)" else ""
        event(
            "协议协商",
            "MC上报=$clientReported, relay选定codec=$codecProtocol (MC $codecMinecraft)$mismatch"
        )
    }

    fun setServerNetworkSettings(threshold: Int, algorithm: String) {
        serverCompressionThreshold = threshold
        serverCompressionAlgorithm = algorithm
        event("服务端网络设置", "压缩阈值=$threshold, 算法=$algorithm")
    }

    fun setEncryption(enabled: Boolean) {
        serverEncryptionEnabled = enabled
        event("加密", if (enabled) "与目标服加密已启用" else "加密未启用")
    }

    fun onDisconnect(reason: String) {
        disconnectReason = reason
        setStage("已断开")
        event("断开", reason)
    }

    /** Record one packet crossing the relay (either direction). */
    fun packet(direction: Direction, packetName: String) {
        val now = System.currentTimeMillis()
        when (direction) {
            Direction.FROM_CLIENT -> {
                clientPacketCount++
                lastClientPacket = packetName
                lastClientPacketTimeMs = now
            }
            Direction.FROM_SERVER -> {
                serverPacketCount++
                lastServerPacket = packetName
                lastServerPacketTimeMs = now
            }
        }
        milestones[packetName]?.let { stage ->
            // LevelChunk repeats constantly; only the first one is a
            // milestone worth a timeline entry.
            if (packetName == "LevelChunkPacket" && lastStage.startsWith("服务端下发区块")) {
                return
            }
            setStage(stage)
            event(stage, "${direction.label}: $packetName")
        }
        revisionCounter.incrementAndGet()
    }

    /** A listener returned true: the packet was NOT forwarded raw. */
    fun intercepted(direction: Direction, packetName: String, listenerName: String) {
        interceptedCount++
        event("包被拦截", "${direction.label}: $packetName 被 $listenerName 拦截(未原样转发)")
    }

    /** Serializer could not decode a packet; it is forwarded raw. */
    fun decodeFailure(packetId: Int, detail: String) {
        decodeFailureCount++
        event("解码失败(已原样转发)", "packetId=$packetId $detail")
    }

    private fun fmtTime(timeMs: Long): String =
        if (timeMs <= 0) "-" else SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(timeMs))

    private fun agoSeconds(timeMs: Long, now: Long): String =
        if (timeMs <= 0) "-" else "${(now - timeMs) / 1000}s前"

    /**
     * One-screen summary + timeline, suitable for screenshot or
     * copy/paste. This is the API the toolbox panel can embed later.
     */
    fun snapshotText(): String {
        val now = System.currentTimeMillis()
        val sb = StringBuilder()
        sb.appendLine("=== PatchworkToolbox 连接诊断 ===")
        sb.appendLine("生成时间: ${fmtTime(now)}")
        sb.appendLine(
            "中继: ${if (relayRunning) "运行中" else "未运行"}" +
                " 监听=${relayBindAddress ?: "-"}" +
                " 目标服=${remoteTarget ?: "-"}"
        )
        sb.appendLine("悬浮窗: ${if (overlayShowing) "显示中" else "未显示"} $overlayDetail")
        sb.appendLine(
            "MC是否连接过中继: ${if (clientSessionSeen) "是" else "否"}" +
                " / 中继是否连接过目标服: ${if (serverSessionSeen) "是" else "否"}"
        )
        if (relayRunning && !clientSessionSeen) {
            sb.appendLine(
                "提示: MC尚未连接中继。若此时MC卡在打开游戏/本地世界加载," +
                    "中继未参与转发;可能相关的是中继占用UDP ${relayBindAddress ?: "19132"}" +
                    "(与MC本地世界/LAN端口冲突)或悬浮窗抢焦点。"
            )
        }
        sb.appendLine(
            "协议: MC上报=${clientProtocolReported ?: "-"}" +
                " relay选定codec=${codecProtocolSelected ?: "-"}" +
                " (MC ${codecMinecraftVersion ?: "-"})" +
                " 服务端压缩=阈值${serverCompressionThreshold ?: "-"}/${serverCompressionAlgorithm ?: "-"}" +
                " 加密=${if (serverEncryptionEnabled) "开" else "关/未知"}"
        )
        sb.appendLine("当前阶段: $lastStage (${fmtTime(lastStageTimeMs)}, ${agoSeconds(lastStageTimeMs, now)})")
        sb.appendLine(
            "最后MC包: ${lastClientPacket ?: "-"} (${agoSeconds(lastClientPacketTimeMs, now)})" +
                " 共$clientPacketCount 个"
        )
        sb.appendLine(
            "最后目标服包: ${lastServerPacket ?: "-"} (${agoSeconds(lastServerPacketTimeMs, now)})" +
                " 共$serverPacketCount 个"
        )
        sb.appendLine("被拦截包: $interceptedCount 个 / 解码失败(已原样转发): $decodeFailureCount 个")
        disconnectReason?.let { sb.appendLine("断开原因: $it") }
        sb.appendLine("--- 阶段时间线(最近80条) ---")
        val snapshot = synchronized(lock) { events.toList() }
        snapshot.takeLast(80).forEach { e ->
            sb.appendLine("${fmtTime(e.timeMs)} [${e.stage}] ${e.detail}")
        }
        return sb.toString()
    }
}
