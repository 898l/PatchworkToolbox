package org.cloudburstmc.protocol.bedrock.netty.codec.packet;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToMessageCodec;
import io.netty.util.internal.logging.InternalLogger;
import io.netty.util.internal.logging.InternalLoggerFactory;
import org.cloudburstmc.protocol.bedrock.PacketDirection;
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodec;
import org.cloudburstmc.protocol.bedrock.codec.BedrockCodecHelper;
import org.cloudburstmc.protocol.bedrock.codec.compat.BedrockCompat;
import org.cloudburstmc.protocol.bedrock.data.PacketRecipient;
import org.cloudburstmc.protocol.bedrock.netty.BedrockPacketWrapper;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.UnknownPacket;

import java.util.List;

import static java.util.Objects.requireNonNull;

public abstract class BedrockPacketCodec extends MessageToMessageCodec<ByteBuf, BedrockPacketWrapper> {
    private static final InternalLogger log = InternalLoggerFactory.getInstance(BedrockPacketCodec.class);
    public static final String NAME = "bedrock-packet-codec";

    /**
     * PatchworkToolbox: notified when a packet cannot be decoded by
     * the selected codec's serializer and is passed through raw
     * (see decode). Lets the relay diagnostics timeline record it
     * without this module depending on the relay.
     */
    public interface DecodeFailureListener {
        void onDecodeFailure(int packetId, String detail);
    }

    private static volatile DecodeFailureListener decodeFailureListener;

    public static void setDecodeFailureListener(DecodeFailureListener listener) {
        decodeFailureListener = listener;
    }

    private BedrockCodec codec = BedrockCompat.CODEC;
    private BedrockCodecHelper helper = codec.createHelper();

    private PacketRecipient inboundRecipient;

    @Override
    public void handlerAdded(ChannelHandlerContext ctx) throws Exception {
        PacketDirection attribute = ctx.channel().attr(PacketDirection.ATTRIBUTE).get();
        if (attribute != null) {
            this.inboundRecipient = attribute.getInbound();
        }
    }

    @Override
    protected final void encode(ChannelHandlerContext ctx, BedrockPacketWrapper msg, List<Object> out) throws Exception {
        if (msg.getPacketBuffer() != null) {
            // We have a pre-encoded packet buffer, just use that.
            out.add(msg.retain());
        } else {
            ByteBuf buf = ctx.alloc().buffer(128);
            try {
                BedrockPacket packet = msg.getPacket();
                msg.setPacketId(getPacketId(packet));
                encodeHeader(buf, msg);
                this.codec.tryEncode(helper, buf, packet);

                msg.setPacketBuffer(buf.retain());
                out.add(msg.retain());
            } catch (Throwable t) {
                if (log.isDebugEnabled()) {
                    log.debug("Error encoding packet {}", msg.getPacket(), t);
                }
                throw t;
            } finally {
                buf.release();
            }
        }
    }

    @Override
    protected final void decode(ChannelHandlerContext ctx, ByteBuf msg, List<Object> out) throws Exception {
        BedrockPacketWrapper wrapper = BedrockPacketWrapper.create();
        wrapper.setPacketBuffer(msg.retainedSlice());
        try {
            int index = msg.readerIndex();
            this.decodeHeader(msg, wrapper);
            wrapper.setHeaderLength(msg.readerIndex() - index);
            wrapper.setPacket(this.codec.tryDecode(helper, msg, wrapper.getPacketId(), this.inboundRecipient));
            out.add(wrapper.retain());
        } catch (Throwable t) {
            // PatchworkToolbox fix: previously a decode failure threw
            // out of the pipeline and the packet was silently lost —
            // it never reached the relay's forwarding code, so a
            // single unparseable login/spawn packet (serializer
            // mismatch, java.awt.Color on Android, multi-version
            // server variant fields) hung the client loading screen
            // forever while the server believed it had been sent.
            // The relay forwards raw bytes anyway; decoding is only
            // for observation. So pass the packet through as an
            // UnknownPacket carrying the exact payload instead.
            // Header decoding is trivial (varint) and happens before
            // this point; if even that failed there is nothing sane
            // to forward, so only recover when a packet id is known.
            if (wrapper.getHeaderLength() <= 0) {
                throw t;
            }
            log.warn("Failed to decode packet id {} with codec {}, forwarding raw",
                    wrapper.getPacketId(), this.codec.getProtocolVersion(), t);
            DecodeFailureListener listener = decodeFailureListener;
            if (listener != null) {
                try {
                    listener.onDecodeFailure(wrapper.getPacketId(),
                            t.getClass().getSimpleName() + ": " + t.getMessage());
                } catch (Throwable ignored) {
                    // Diagnostics must never break forwarding.
                }
            }
            UnknownPacket unknown = new UnknownPacket();
            unknown.setPacketId(wrapper.getPacketId());
            unknown.setPayload(wrapper.getPacketBuffer().retainedSlice()
                    .skipBytes(wrapper.getHeaderLength()));
            wrapper.setPacket(unknown);
            out.add(wrapper.retain());
        } finally {
            wrapper.release();
        }
    }

    public abstract void encodeHeader(ByteBuf buf, BedrockPacketWrapper msg);

    public abstract void decodeHeader(ByteBuf buf, BedrockPacketWrapper msg);

    public final int getPacketId(BedrockPacket packet) {
        if (packet instanceof UnknownPacket) {
            return ((UnknownPacket) packet).getPacketId();
        }
        return this.codec.getPacketDefinition(packet.getClass()).getId();
    }

    public final void setCodec(BedrockCodec codec) {
        this.codec = requireNonNull(codec, "Codec cannot be null");
        this.helper = codec.createHelper();
    }

    public final BedrockCodec getCodec() {
        return codec;
    }

    public BedrockCodecHelper getHelper() {
        return helper;
    }
}
