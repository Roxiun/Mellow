package com.roxiun.mellow.feature.replay;

import com.mojang.authlib.GameProfile;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.item.ItemStack;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.server.S04PacketEntityEquipment;
import net.minecraft.network.play.server.S0BPacketAnimation;
import net.minecraft.network.play.server.S0CPacketSpawnPlayer;
import net.minecraft.network.play.server.S13PacketDestroyEntities;
import net.minecraft.network.play.server.S14PacketEntity;
import net.minecraft.network.play.server.S18PacketEntityTeleport;
import net.minecraft.network.play.server.S19PacketEntityHeadLook;
import net.minecraft.network.play.server.S1CPacketEntityMetadata;
import net.minecraft.network.play.server.S20PacketEntityProperties;
import net.minecraft.util.MathHelper;
import net.minecraft.world.WorldSettings;

/** Synthesizes serverbound-equivalent entity packets for the local player so they appear in replays. */
final class ReplayLocalPlayerPacketRecorder {

    interface FrameSink {
        void accept(ReplayData.PacketFrame frame) throws Exception;
    }

    private static final int EQUIPMENT_SLOTS = 5;

    private boolean playerListAdded;
    private boolean spawned;
    private int entityId = Integer.MIN_VALUE;
    private UUID playerUuid;
    private String playerName = "";
    private int serverPosX;
    private int serverPosY;
    private int serverPosZ;
    private byte yaw;
    private byte pitch;
    private byte headYaw;
    private boolean swingInProgress;
    private int swingProgressInt;
    private int hurtTime;
    private byte[] metadataPayload;
    private byte[] attributesPayload;
    private final ItemStack[] equipment = new ItemStack[EQUIPMENT_SLOTS];

    ReplayLocalPlayerPacketRecorder() {}

    private ReplayLocalPlayerPacketRecorder(ReplayLocalPlayerPacketRecorder other) {
        this.playerListAdded = other.playerListAdded;
        this.spawned = other.spawned;
        this.entityId = other.entityId;
        this.playerUuid = other.playerUuid;
        this.playerName = other.playerName;
        this.serverPosX = other.serverPosX;
        this.serverPosY = other.serverPosY;
        this.serverPosZ = other.serverPosZ;
        this.yaw = other.yaw;
        this.pitch = other.pitch;
        this.headYaw = other.headYaw;
        this.swingInProgress = other.swingInProgress;
        this.swingProgressInt = other.swingProgressInt;
        this.hurtTime = other.hurtTime;
        this.metadataPayload = other.metadataPayload;
        this.attributesPayload = other.attributesPayload;
        for (int i = 0; i < EQUIPMENT_SLOTS; i++) {
            this.equipment[i] = other.equipment[i] == null ? null : other.equipment[i].copy();
        }
    }

    ReplayLocalPlayerPacketRecorder copy() {
        return new ReplayLocalPlayerPacketRecorder(this);
    }

    void reset() {
        playerListAdded = false;
        spawned = false;
        entityId = Integer.MIN_VALUE;
        playerUuid = null;
        playerName = "";
        serverPosX = serverPosY = serverPosZ = 0;
        yaw = pitch = headYaw = 0;
        swingInProgress = false;
        swingProgressInt = 0;
        hurtTime = 0;
        metadataPayload = null;
        attributesPayload = null;
        Arrays.fill(equipment, null);
    }

    void observeOutboundPacket(
        Packet<?> packet,
        EntityPlayerSP player,
        NetworkPlayerInfo playerInfo,
        FrameSink sink
    ) throws Exception {
        if (!(packet instanceof C03PacketPlayer) || player == null) return;
        GameProfile profile = resolveProfileRef(player, playerInfo);
        if (!isValidProfile(profile)) return;

        ensureInitialized(player, playerInfo, profile, sink);
        C03PacketPlayer move = (C03PacketPlayer) packet;
        int nextX = move.isMoving() ? toServerCoord(move.getPositionX()) : serverPosX;
        int nextY = move.isMoving() ? toServerCoord(move.getPositionY()) : serverPosY;
        int nextZ = move.isMoving() ? toServerCoord(move.getPositionZ()) : serverPosZ;
        byte nextYaw = move.getRotating() ? toAngleByte(move.getYaw()) : yaw;
        byte nextPitch = move.getRotating() ? toAngleByte(move.getPitch()) : pitch;
        emitMovement(nextX, nextY, nextZ, nextYaw, nextPitch, move.isOnGround(), move.isMoving(), move.getRotating(), sink);
    }

    void capture(EntityPlayerSP player, NetworkPlayerInfo playerInfo, FrameSink sink) throws Exception {
        if (player == null) return;
        GameProfile profile = resolveProfileRef(player, playerInfo);
        if (!isValidProfile(profile)) return;

        ensureInitialized(player, playerInfo, profile, sink);
        if (spawned) {
            emitMovement(
                toServerCoord(player.posX), toServerCoord(player.posY), toServerCoord(player.posZ),
                toAngleByte(player.rotationYaw), toAngleByte(player.rotationPitch),
                player.onGround, true, true, sink
            );
            syncMetadata(player, sink, false);
            syncAttributes(player, sink, false);
            syncEquipment(player, sink, false);
            byte nextHead = toAngleByte(player.rotationYawHead);
            if (nextHead != headYaw) {
                sink.accept(ReplayPacketCodec.encode(new S19PacketEntityHeadLook(player, nextHead)));
                headYaw = nextHead;
            }
        }
        syncAnimations(player, sink);
    }

    private void ensureInitialized(
        EntityPlayerSP player,
        NetworkPlayerInfo playerInfo,
        GameProfile profile,
        FrameSink sink
    ) throws Exception {
        if (entityId != Integer.MIN_VALUE
            && (entityId != player.getEntityId()
                || !profile.getId().equals(playerUuid)
                || !profile.getName().equals(playerName))) {
            if (spawned) {
                sink.accept(ReplayPacketCodec.encode(new S13PacketDestroyEntities(entityId)));
            }
            reset();
        }
        if (entityId == Integer.MIN_VALUE) {
            entityId = player.getEntityId();
            playerUuid = profile.getId();
            playerName = profile.getName();
        }
        if (!playerListAdded) {
            sink.accept(ReplayPacketCodec.playerListAdd(
                ReplayNetHandlerPlayClient.copyProfile(profile),
                playerInfo == null ? WorldSettings.GameType.SURVIVAL : playerInfo.getGameType(),
                playerInfo == null ? 0 : playerInfo.getResponseTime(),
                playerInfo == null ? null : playerInfo.getDisplayName()
            ));
            playerListAdded = true;
        }
        if (!spawned) {
            sink.accept(ReplayPacketCodec.encode(new S0CPacketSpawnPlayer(player)));
            serverPosX = toServerCoord(player.posX);
            serverPosY = toServerCoord(player.posY);
            serverPosZ = toServerCoord(player.posZ);
            yaw = toAngleByte(player.rotationYaw);
            pitch = toAngleByte(player.rotationPitch);
            headYaw = toAngleByte(player.rotationYawHead);
            syncMetadata(player, sink, true);
            syncAttributes(player, sink, true);
            syncEquipment(player, sink, true);
            sink.accept(ReplayPacketCodec.encode(new S19PacketEntityHeadLook(player, headYaw)));
            spawned = true;
        }
    }

    private void emitMovement(
        int nextX,
        int nextY,
        int nextZ,
        byte nextYaw,
        byte nextPitch,
        boolean onGround,
        boolean allowMove,
        boolean allowLook,
        FrameSink sink
    ) throws Exception {
        boolean moved = allowMove && (nextX != serverPosX || nextY != serverPosY || nextZ != serverPosZ);
        boolean looked = allowLook && (nextYaw != yaw || nextPitch != pitch);
        if (!moved && !looked) return;

        Packet<?> packet = moved
            ? new S18PacketEntityTeleport(entityId, nextX, nextY, nextZ, nextYaw, nextPitch, onGround)
            : new S14PacketEntity.S16PacketEntityLook(entityId, nextYaw, nextPitch, onGround);
        sink.accept(ReplayPacketCodec.encode(packet));
        serverPosX = nextX;
        serverPosY = nextY;
        serverPosZ = nextZ;
        yaw = nextYaw;
        pitch = nextPitch;
    }

    private void syncMetadata(EntityPlayerSP player, FrameSink sink, boolean force) throws Exception {
        ReplayData.PacketFrame frame = ReplayPacketCodec.encode(
            new S1CPacketEntityMetadata(entityId, player.getDataWatcher(), true)
        );
        if (force || !Arrays.equals(frame.getPayload(), metadataPayload)) {
            sink.accept(frame);
            metadataPayload = frame.getPayload();
        }
    }

    private void syncAttributes(EntityPlayerSP player, FrameSink sink, boolean force) throws Exception {
        ReplayData.PacketFrame frame = ReplayPacketCodec.encode(
            new S20PacketEntityProperties(entityId, player.getAttributeMap().getAllAttributes())
        );
        if (force || !Arrays.equals(frame.getPayload(), attributesPayload)) {
            sink.accept(frame);
            attributesPayload = frame.getPayload();
        }
    }

    private void syncEquipment(EntityPlayerSP player, FrameSink sink, boolean force) throws Exception {
        for (int slot = 0; slot < EQUIPMENT_SLOTS; slot++) {
            ItemStack next = player.getEquipmentInSlot(slot);
            if (force || !ItemStack.areItemStacksEqual(next, equipment[slot])) {
                sink.accept(ReplayPacketCodec.encode(new S04PacketEntityEquipment(entityId, slot, next)));
                equipment[slot] = next == null ? null : next.copy();
            }
        }
    }

    private void syncAnimations(EntityPlayerSP player, FrameSink sink) throws Exception {
        if (player.isSwingInProgress && (!swingInProgress || player.swingProgressInt < swingProgressInt)) {
            sink.accept(ReplayPacketCodec.encode(new S0BPacketAnimation(player, 0)));
        }
        if (player.hurtTime > 0 && player.hurtTime == player.maxHurtTime && player.hurtTime > hurtTime) {
            sink.accept(ReplayPacketCodec.encode(new S0BPacketAnimation(player, 1)));
        }
        swingInProgress = player.isSwingInProgress;
        swingProgressInt = player.swingProgressInt;
        hurtTime = player.hurtTime;
    }

    private static GameProfile resolveProfileRef(EntityPlayerSP player, NetworkPlayerInfo info) {
        if (info != null && info.getGameProfile() != null) return info.getGameProfile();
        return player.getGameProfile();
    }

    private static boolean isValidProfile(GameProfile profile) {
        return profile != null && profile.getId() != null
            && profile.getName() != null && !profile.getName().trim().isEmpty();
    }

    private static int toServerCoord(double value) {
        return MathHelper.floor_double(value * 32.0D);
    }

    private static byte toAngleByte(float angle) {
        return (byte) ((int) (angle * 256.0F / 360.0F));
    }
}
