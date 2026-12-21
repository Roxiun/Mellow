package com.roxiun.mellow.feature.replay;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.Packet;
import net.minecraft.network.PacketBuffer;
import net.minecraft.network.play.server.S38PacketPlayerListItem;
import net.minecraft.network.play.server.S3FPacketCustomPayload;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.WorldSettings;

/**
 * Encodes and decodes Minecraft 1.8.9 packets for replay storage with cached reflection,
 * O(1) mapping tables, and thread-local scratch buffers.
 */
public final class ReplayPacketCodec {

    private static final int SCRATCH_MAX_CAPACITY = 65_536;
    private static final ThreadLocal<ByteBuf> SCRATCH_BUF = ThreadLocal.withInitial(() -> Unpooled.buffer(256));
    private static final ConcurrentHashMap<Class<?>, String> CANONICAL_BY_CLASS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Constructor<?>> CONSTRUCTORS = new ConcurrentHashMap<>();

    //? if ornithe {
    private static final java.util.Map<String, String> CANONICAL_TO_INTERMEDIARY = new java.util.HashMap<>();
    private static final java.util.Map<String, String> INTERMEDIARY_TO_CANONICAL = new java.util.HashMap<>();
    static {
        java.util.Properties props = new java.util.Properties();
        try (java.io.InputStream input = ReplayPacketCodec.class.getResourceAsStream("/mellow-packet-types.properties")) {
            if (input == null) throw new IllegalStateException("Missing replay packet mappings");
            props.load(input);
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
        for (String canonical : props.stringPropertyNames()) {
            String intermediary = props.getProperty(canonical);
            CANONICAL_TO_INTERMEDIARY.put(canonical, intermediary);
            INTERMEDIARY_TO_CANONICAL.put(intermediary, canonical);
        }
    }
    //?}

    private ReplayPacketCodec() {}

    /** Format v2 stores canonical MCP class names across both Forge and Ornithe. */
    public static String typeName(Class<?> packetClass) {
        return CANONICAL_BY_CLASS.computeIfAbsent(packetClass, cls -> {
            //? if ornithe {
            String intermediary = net.fabricmc.loader.api.FabricLoader.getInstance()
                .getMappingResolver()
                .unmapClassName("intermediary", cls.getName());
            String canonical = INTERMEDIARY_TO_CANONICAL.get(intermediary);
            if (canonical == null) {
                throw new IllegalArgumentException("Unsupported replay packet: " + cls.getName());
            }
            return canonical;
            //?} else {
            /*return cls.getName();
            *///?}
        });
    }

    public static ReplayData.PacketFrame encode(Packet<?> packet) throws Exception {
        return encode(0, packet);
    }

    public static ReplayData.PacketFrame encode(int timestampMs, Packet<?> packet) throws Exception {
        ByteBuf raw = borrowScratch();
        PacketBuffer buffer = new PacketBuffer(raw);
        if (packet instanceof S3FPacketCustomPayload) {
            S3FPacketCustomPayload custom = (S3FPacketCustomPayload) packet;
            PacketBuffer data = custom.getBufferData();
            buffer.writeString(custom.getChannelName());
            // Vanilla writePacketData mutates the live payload's reader index.
            buffer.writeBytes(data, data.readerIndex(), data.readableBytes());
        } else {
            packet.writePacketData(buffer);
        }
        byte[] payload = drainBytes(raw);
        return new ReplayData.PacketFrame(timestampMs, typeName(packet.getClass()), payload);
    }

    public static ReplayData.PacketFrame playerListAdd(
        GameProfile profile,
        WorldSettings.GameType gameMode,
        int ping,
        IChatComponent displayName
    ) throws IOException {
        ByteBuf raw = borrowScratch();
        PacketBuffer buffer = new PacketBuffer(raw);
        buffer.writeEnumValue(S38PacketPlayerListItem.Action.ADD_PLAYER);
        buffer.writeVarIntToBuffer(1);
        buffer.writeUuid(profile.getId());
        buffer.writeString(profile.getName());
        buffer.writeVarIntToBuffer(profile.getProperties().size());
        for (Property property : profile.getProperties().values()) {
            buffer.writeString(property.getName());
            buffer.writeString(property.getValue());
            if (property.hasSignature()) {
                buffer.writeBoolean(true);
                buffer.writeString(property.getSignature());
            } else {
                buffer.writeBoolean(false);
            }
        }
        buffer.writeVarIntToBuffer((gameMode == null ? WorldSettings.GameType.SURVIVAL : gameMode).getID());
        buffer.writeVarIntToBuffer(Math.max(0, ping));
        if (displayName == null) {
            buffer.writeBoolean(false);
        } else {
            buffer.writeBoolean(true);
            buffer.writeChatComponent(displayName);
        }
        return new ReplayData.PacketFrame(0, typeName(S38PacketPlayerListItem.class), drainBytes(raw));
    }

    public static Packet<?> decode(ReplayData.PacketFrame frame) throws Exception {
        Constructor<?> ctor = constructorFor(frame.getClassName());
        Packet<?> packet = (Packet<?>) ctor.newInstance();
        PacketBuffer buffer = new PacketBuffer(Unpooled.wrappedBuffer(frame.getPayload()));
        try {
            packet.readPacketData(buffer);
            return packet;
        } finally {
            buffer.release();
        }
    }

    private static Constructor<?> constructorFor(String canonical) throws Exception {
        Constructor<?> cached = CONSTRUCTORS.get(canonical);
        if (cached != null) {
            return cached;
        }
        //? if ornithe {
        String intermediary = CANONICAL_TO_INTERMEDIARY.get(canonical);
        if (intermediary == null) {
            throw new IllegalArgumentException("Unknown replay packet: " + canonical);
        }
        String runtimeName = net.fabricmc.loader.api.FabricLoader.getInstance()
            .getMappingResolver()
            .mapClassName("intermediary", intermediary);
        Class<?> rawClass = Class.forName(runtimeName);
        //?} else {
        /*Class<?> rawClass = Class.forName(canonical);
        *///?}
        if (!Packet.class.isAssignableFrom(rawClass)) {
            throw new IllegalArgumentException("Not a replay packet: " + canonical);
        }
        Constructor<?> ctor = rawClass.getDeclaredConstructor();
        ctor.setAccessible(true);
        Constructor<?> prev = CONSTRUCTORS.putIfAbsent(canonical, ctor);
        return prev != null ? prev : ctor;
    }

    private static ByteBuf borrowScratch() {
        ByteBuf buf = SCRATCH_BUF.get();
        if (buf.capacity() > SCRATCH_MAX_CAPACITY) {
            buf = Unpooled.buffer(256);
            SCRATCH_BUF.set(buf);
        } else {
            buf.clear();
        }
        return buf;
    }

    private static byte[] drainBytes(ByteBuf raw) {
        byte[] payload = new byte[raw.readableBytes()];
        raw.readBytes(payload);
        return payload;
    }
}
