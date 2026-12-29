package com.project.lumina.relay

import com.project.lumina.relay.diagnostics.ConnectionDiagnostics
import com.project.lumina.relay.handler.SessionCloseHandler
import com.project.lumina.relay.listener.LuminaRelayPacketListener
import io.netty.util.internal.PlatformDependent
import org.cloudburstmc.protocol.bedrock.BedrockClientSession
import org.cloudburstmc.protocol.bedrock.BedrockPeer
import org.cloudburstmc.protocol.bedrock.BedrockServerSession
import org.cloudburstmc.protocol.bedrock.netty.BedrockPacketWrapper
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket
import org.cloudburstmc.protocol.bedrock.packet.UnknownPacket
import java.util.Queue

class LuminaRelaySession(peer: BedrockPeer, subClientId: Int, val luminaRelay: LuminaRelay) {
    val server = ServerSession(peer, subClientId)
    val listeners: MutableList<LuminaRelayPacketListener> = ArrayList()
    private val packetQueue: Queue<Pair<BedrockPacket, Boolean>> = PlatformDependent.newMpscQueue()

    /** Listener-error keys already reported, so a per-packet throw cannot flood diagnostics. */
    private val reportedListenerErrors: MutableSet<String> =
        java.util.Collections.synchronizedSet(mutableSetOf())

    init {
        // ServerSession faces the MC client: its creation means MC
        // actually connected to the relay (vs. local-world loading,
        // where this never happens).
        ConnectionDiagnostics.onClientSessionCreated(
            "from=${peer.socketAddress} subClientId=$subClientId"
        )
    }

    var client: ClientSession? = null
        internal set(value) {
            value?.apply {
                codec = server.codec
                peer.codecHelper.apply {
                    blockDefinitions = server.peer.codecHelper.blockDefinitions
                    itemDefinitions = server.peer.codecHelper.itemDefinitions
                    cameraPresetDefinitions = server.peer.codecHelper.cameraPresetDefinitions
                    encodingSettings = server.peer.codecHelper.encodingSettings
                }
                packetQueue.forEach { (packet, immediate) ->
                    if (immediate) sendPacketImmediately(packet) else sendPacket(packet)
                }
                packetQueue.clear()
                ConnectionDiagnostics.onServerConnected(
                    "to=${peer.socketAddress} codec=${codec.protocolVersion}" +
                        " queuedPacketsFlushed"
                )
            }
            field = value
        }

    fun clientBound(packet: BedrockPacket) = server.sendPacket(packet)
    fun clientBoundImmediately(packet: BedrockPacket) = server.sendPacketImmediately(packet)

    fun serverBound(packet: BedrockPacket) =
        client?.sendPacket(packet) ?: packetQueue.add(packet to false)

    fun serverBoundImmediately(packet: BedrockPacket) =
        client?.sendPacketImmediately(packet) ?: packetQueue.add(packet to true)

    private fun createDisconnectHandler(isServer: Boolean) = SessionCloseHandler { reason ->
        ConnectionDiagnostics.onDisconnect(
            "${if (isServer) "目标服侧" else "MC侧"}: $reason"
        )
        runCatching {
            (if (isServer) server else client)?.disconnect()
            listeners.forEach { it.onDisconnect(reason) }
        }
    }

    /**
     * NOTE on naming: the listener callbacks are origin-based, not
     * destination-based. beforeClientBound fires for packets that
     * came FROM the MC client (forwarded serverBound);
     * beforeServerBound fires for packets that came FROM the target
     * server (forwarded clientBound). [direction] records the true
     * origin for diagnostics.
     */
    private fun processPacket(wrapper: BedrockPacketWrapper,
                              direction: ConnectionDiagnostics.Direction,
                              beforeFunc: (LuminaRelayPacketListener) -> Boolean,
                              sendFunc: (BedrockPacket) -> Unit,
                              afterFunc: (LuminaRelayPacketListener) -> Unit) {
        val packetName = wrapper.packet.javaClass.simpleName
        ConnectionDiagnostics.packet(direction, packetName)

        listeners.forEach { listener ->
            val intercepted = runCatching { beforeFunc(listener) }
                .onFailure { error ->
                    val key = "${listener.javaClass.simpleName}:$packetName:${error.javaClass.simpleName}"
                    if (reportedListenerErrors.add(key)) {
                        ConnectionDiagnostics.error(
                            "监听器异常(包继续转发)",
                            IllegalStateException(
                                "${listener.javaClass.simpleName} 处理 $packetName 时抛出: ${error.message}",
                                error
                            )
                        )
                    }
                }
                .getOrDefault(false)
            if (intercepted) {
                ConnectionDiagnostics.intercepted(
                    direction, packetName, listener.javaClass.simpleName
                )
                return
            }
        }

        runCatching {
            UnknownPacket().apply {
                payload = wrapper.packetBuffer.retainedSlice().skipBytes(wrapper.headerLength)
                packetId = wrapper.packetId
            }.let(sendFunc)
        }.onFailure {
            ConnectionDiagnostics.error("转发失败 ${direction.label} $packetName", it)
            if (it is NoClassDefFoundError && it.message?.contains("java/awt/Color") == true) {
                return
            }
        }

        listeners.forEach {
            runCatching { afterFunc(it) }
        }
    }

    inner class ServerSession(peer: BedrockPeer, subClientId: Int) : BedrockServerSession(peer, subClientId) {
        init { packetHandler = createDisconnectHandler(false) }

        override fun onPacket(wrapper: BedrockPacketWrapper) = processPacket(
            wrapper,
            ConnectionDiagnostics.Direction.FROM_CLIENT,
            { it.beforeClientBound(wrapper.packet) },
            ::serverBound,
            { it.afterClientBound(wrapper.packet) }
        )
    }

    inner class ClientSession(peer: BedrockPeer, subClientId: Int) : BedrockClientSession(peer, subClientId) {
        init { packetHandler = createDisconnectHandler(true) }

        override fun onPacket(wrapper: BedrockPacketWrapper) = processPacket(
            wrapper,
            ConnectionDiagnostics.Direction.FROM_SERVER,
            { it.beforeServerBound(wrapper.packet) },
            ::clientBound,
            { it.afterServerBound(wrapper.packet) }
        )
    }
}