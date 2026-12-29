package com.project.lumina.relay.listener

import com.project.lumina.relay.LuminaRelaySession
import com.project.lumina.relay.diagnostics.ConnectionDiagnostics
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket
import org.cloudburstmc.protocol.bedrock.packet.BiomeDefinitionListPacket

/**
 * PatchworkToolbox fix: this listener used to swallow every
 * BiomeDefinitionListPacket on Android (java.awt.Color is absent, so
 * its AWT check always fired) and send an empty fallback packet in
 * the WRONG direction — the listener callbacks are origin-based
 * (beforeServerBound = packet came FROM the target server, heading
 * to the MC client), but the fallback was sent serverBound, i.e.
 * back to the server. The MC client therefore never received biome
 * definitions during the spawn sequence, a plausible cause of the
 * loading screen hanging part-way.
 *
 * No interception is needed at all: LuminaRelaySession forwards the
 * raw packet bytes (UnknownPacket passthrough), so the AWT-using
 * data classes are never re-encoded. For protocol <= 729 the
 * serializer is plain NBT and does not touch AWT either; for newer
 * codecs AutoCodecPacketListener already swaps in the NBT
 * serializer. So: observe for diagnostics, always pass through.
 */
@Suppress("MemberVisibilityCanBePrivate")
class BiomeDefinitionListPacketListener(
    val luminaRelaySession: LuminaRelaySession
) : LuminaRelayPacketListener {

    override fun beforeServerBound(packet: BedrockPacket): Boolean {
        if (packet is BiomeDefinitionListPacket) {
            ConnectionDiagnostics.event(
                "BiomeDefinitionList",
                "目标服->MC 原样转发(definitions=${packet.definitions != null}, biomes=${packet.biomes != null})"
            )
        }
        return false
    }
}
