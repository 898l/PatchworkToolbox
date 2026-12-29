package com.project.lumina.relay.listener

import com.project.lumina.relay.LuminaRelaySession
import com.project.lumina.relay.definition.Definitions
import com.project.lumina.relay.diagnostics.ConnectionDiagnostics
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec
import org.cloudburstmc.protocol.bedrock.codec.v313.serializer.BiomeDefinitionListSerializer_v313
import org.cloudburstmc.protocol.bedrock.codec.v729.serializer.InventoryContentSerializer_v729
import org.cloudburstmc.protocol.bedrock.codec.v729.serializer.InventorySlotSerializer_v729
import org.cloudburstmc.protocol.bedrock.data.EncodingSettings
import org.cloudburstmc.protocol.bedrock.data.PacketCompressionAlgorithm
import org.cloudburstmc.protocol.bedrock.packet.*

@Suppress("MemberVisibilityCanBePrivate")
class AutoCodecPacketListener(
    val luminaRelaySession: LuminaRelaySession,
    val patchCodec: Boolean = true
) : LuminaRelayPacketListener {

    companion object {
        init {
            System.loadLibrary("lunaris")
        }

        @JvmStatic external fun pickProtocolCodec(protocolVersion: Int): BedrockCodec
    }

    private fun patchCodecIfNeeded(codec: BedrockCodec): BedrockCodec {
        return if (patchCodec && codec.protocolVersion > 729) {
            codec.toBuilder()
                .updateSerializer(InventoryContentPacket::class.java, InventoryContentSerializer_v729.INSTANCE)
                .updateSerializer(InventorySlotPacket::class.java, InventorySlotSerializer_v729.INSTANCE)
                .updateSerializer(BiomeDefinitionListPacket::class.java, BiomeDefinitionListSerializer_v313.INSTANCE)
                .build()
        } else {
            codec
        }
    }

    override fun beforeClientBound(packet: BedrockPacket): Boolean {
        if (packet is RequestNetworkSettingsPacket) {
            val protocolVersion = packet.protocolVersion
            val bedrockCodec = patchCodecIfNeeded(pickProtocolCodec(protocolVersion))
            // Record reported-vs-selected: a fallback (e.g. client
            // newer than the newest codec) is a prime hang suspect.
            ConnectionDiagnostics.setProtocol(
                protocolVersion,
                bedrockCodec.protocolVersion,
                bedrockCodec.minecraftVersion
            )
            luminaRelaySession.server.codec = bedrockCodec
            luminaRelaySession.server.peer.codecHelper.apply {
                itemDefinitions = Definitions.itemDefinitions
                blockDefinitions = Definitions.blockDefinitions
                cameraPresetDefinitions = Definitions.cameraPresetDefinitions
                encodingSettings = EncodingSettings.builder()
                    .maxListSize(Int.MAX_VALUE)
                    .maxByteArraySize(Int.MAX_VALUE)
                    .maxNetworkNBTSize(Int.MAX_VALUE)
                    .maxItemNBTSize(Int.MAX_VALUE)
                    .maxStringLength(Int.MAX_VALUE)
                    .build()
            }

            val networkSettingsPacket = NetworkSettingsPacket()
            networkSettingsPacket.compressionThreshold = 0
            networkSettingsPacket.compressionAlgorithm = PacketCompressionAlgorithm.ZLIB

            luminaRelaySession.clientBoundImmediately(networkSettingsPacket)
            luminaRelaySession.server.setCompression(PacketCompressionAlgorithm.ZLIB)
            ConnectionDiagnostics.event(
                "回复MC网络设置",
                "压缩阈值=0 算法=ZLIB (中继对MC侧)"
            )
            return true
        }
        return false
    }
}