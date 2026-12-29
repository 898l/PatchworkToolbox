package com.project.lumina.relay.listener

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.project.lumina.relay.LuminaRelaySession
import com.project.lumina.relay.diagnostics.ConnectionDiagnostics
import com.project.lumina.relay.util.*
import org.cloudburstmc.protocol.bedrock.data.PacketCompressionAlgorithm
import org.cloudburstmc.protocol.bedrock.data.auth.AuthType
import org.cloudburstmc.protocol.bedrock.data.auth.CertificateChainPayload
import org.cloudburstmc.protocol.bedrock.packet.*
import org.cloudburstmc.protocol.bedrock.util.EncryptionUtils
import java.security.KeyPair
import java.util.Base64

open class EncryptedLoginPacketListener : LuminaRelayPacketListener {

    protected var keyPair: KeyPair = EncryptionUtils.createKeyPair()
    protected var loginPacket: LoginPacket? = null
    lateinit var luminaRelaySession: LuminaRelaySession

    override fun beforeClientBound(packet: BedrockPacket): Boolean {
        if (packet is LoginPacket) {
            try {

                val extraData = extractExtraData(packet)

                val newChain = forgeAuthData(keyPair, extraData)

                packet.authPayload = CertificateChainPayload(listOf(newChain), AuthType.SELF_SIGNED)

                val skinData = extractSkinData(packet)
                packet.clientJwt = forgeSkinData(keyPair, skinData)

            } catch (e: Exception) {
                e.printStackTrace()
                ConnectionDiagnostics.error("Login改写失败", e)
                luminaRelaySession.server.disconnect("Authentication failed")
                return false
            }

            ConnectionDiagnostics.event(
                "Login已改写",
                "authType=${(packet.authPayload as? CertificateChainPayload)?.authType} 准备连接目标服"
            )
            loginPacket = packet
            connectServer()
            return true
        }
        return false
    }

    override fun beforeServerBound(packet: BedrockPacket): Boolean {
        when (packet) {
            is NetworkSettingsPacket -> {
                val threshold = packet.compressionThreshold
                ConnectionDiagnostics.setServerNetworkSettings(
                    threshold.toInt(), packet.compressionAlgorithm.toString()
                )
                if (threshold > 0) {
                    luminaRelaySession.client!!.setCompression(packet.compressionAlgorithm)
                } else {
                    luminaRelaySession.client!!.setCompression(PacketCompressionAlgorithm.NONE)
                }


                loginPacket?.let {
                    ConnectionDiagnostics.event("发送Login到目标服", "协议=${it.protocolVersion}")
                    luminaRelaySession.serverBoundImmediately(it)
                } ?: run {
                    luminaRelaySession.server.disconnect("LoginPacket is null")
                }
                return true
            }

            is ServerToClientHandshakePacket -> {
                try {

                    val jwtSplit = packet.jwt.split(".")
                    val headerObject = JsonParser.parseString(
                        base64Decode(jwtSplit[0]).toString(Charsets.UTF_8)
                    ).asJsonObject
                    val payloadObject = JsonParser.parseString(
                        base64Decode(jwtSplit[1]).toString(Charsets.UTF_8)
                    ).asJsonObject

                    val serverKey = EncryptionUtils.parseKey(headerObject.get("x5u").asString)


                    val key = EncryptionUtils.getSecretKey(
                        keyPair.private,
                        serverKey,
                        base64Decode(payloadObject.get("salt").asString)
                    )


                    luminaRelaySession.client!!.enableEncryption(key)
                    ConnectionDiagnostics.setEncryption(true)


                    luminaRelaySession.serverBoundImmediately(ClientToServerHandshakePacket())
                } catch (e: Exception) {
                    e.printStackTrace()
                    ConnectionDiagnostics.error("加密握手失败", e)
                    luminaRelaySession.server.disconnect("Encryption handshake failed")
                }
                return true
            }
        }
        return false
    }

    protected fun connectServer() {
        luminaRelaySession.luminaRelay.connectToServer {

            val packet = RequestNetworkSettingsPacket()
            packet.protocolVersion = luminaRelaySession.server.codec.protocolVersion
            ConnectionDiagnostics.event(
                "向目标服请求网络设置", "上报协议=${packet.protocolVersion}"
            )
            luminaRelaySession.serverBoundImmediately(packet)
        }
    }


    private fun extractExtraData(packet: LoginPacket): JsonObject {
        val extraData = JsonObject()

        if (packet.authPayload is CertificateChainPayload) {
            val chain = (packet.authPayload as CertificateChainPayload).chain


            chain.forEach { jwt ->
                val payload = jwtPayload(jwt)
                if (payload?.has("extraData") == true) {
                    val data = payload.getAsJsonObject("extraData")

                    data.entrySet().forEach { (key, value) ->
                        extraData.add(key, value)
                    }
                    return extraData
                }
            }
        }


        extraData.addProperty("displayName", "LuminaUser")
        extraData.addProperty("identity", "00000000-0000-0000-0000-000000000000")

        return extraData
    }


    private fun extractSkinData(packet: LoginPacket): JsonObject {
        return jwtPayload(packet.clientJwt ?: "")
            ?: JsonObject().apply {
                addProperty("SkinId", "")
                addProperty("SkinData", "")
            }
    }
}