package com.roxiun.mellow.feature.replay;

import com.mojang.authlib.GameProfile;
import com.roxiun.mellow.util.ChatUtils;
import com.roxiun.mellow.util.PlayerUtils;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S01PacketJoinGame;
import net.minecraft.network.play.server.S07PacketRespawn;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S0CPacketSpawnPlayer;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;

/** Drives offline replay world playback, scrubbing, hotbar controls (cached), and player teleporting. */
public final class ReplayPlaybackSession {

    public static final int REPLAY_VIEWER_ENTITY_ID = -310_001;
    private static final int REPLAY_LOCAL_PLAYER_ENTITY_ID = -310_002;
    private static final double[] SPEEDS = { 0.25D, 0.5D, 1.0D, 2.0D, 4.0D };
    private static final int DYE_GRAY = 8;
    private static final int DYE_PINK = 9;
    private static final String UNASSIGNED_SORT_KEY = "\uFFFF";
    private static final Pattern NON_ALPHA = Pattern.compile("[^a-z]");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private static final String SLOW_HEAD_URL = "http://textures.minecraft.net/texture/c3e4b533e4ba2dff7c0fa90f67e8bef36428b6cb06c45262631b0b25db85b";
    private static final String BACK_HEAD_URL = "http://textures.minecraft.net/texture/c4e490e1658bfde4d4ef1ea7cd646c5353377905a1369b86ee966746ae25ca7";
    private static final String FWD_HEAD_URL = "http://textures.minecraft.net/texture/98f293f294980d732f523321c34a4cdcc3e6f9e36c9320e150f1cce31aa5";
    private static final String FAST_HEAD_URL = "http://textures.minecraft.net/texture/60b55f74681c68283a1c1ce51f1c83b52e2971c91ee34efcb598df3990a7e7";

    private final Minecraft mc = Minecraft.getMinecraft();
    private final ReplayData.LoadedReplay replay;
    private final Runnable stopCallback;
    private final boolean allowLegacyFallbackPlayers;
    private final boolean usesLegacyLocalSnapshots;

    // Lazily cached hotbar ItemStacks (avoids 80 Base64 encodes + 80 MD5 hashes + 400 NBT allocs/sec!).
    private ItemStack itemCompass;
    private ItemStack itemSlow;
    private ItemStack itemBack;
    private ItemStack itemPlay;
    private ItemStack itemPause;
    private ItemStack itemForward;
    private ItemStack itemFast;
    private ItemStack itemExit;

    private ReplayNetHandlerPlayClient netHandler;
    private EntityOtherPlayerMP localReplayPlayer;
    private ReplayData.ScoreboardFrame currentScoreboard;
    private int packetIndex;
    private int chatIndex;
    private int scoreboardIndex;
    private int localSnapshotIndex;
    private int currentTimeMs;
    private boolean paused;
    private boolean viewerPositionInitialized;
    private int speedIndex = 2;
    private String lastTeleportedPlayerName = "";
    private boolean stopRequested;
    private boolean bootstrapPacketOpen;
    private boolean worldBootstrapped;

    enum SeekMode { NONE, FORWARD, REBUILD }

    static final class TeleportTarget {
        private final String name;
        private final String displayName;
        private final String teamSortKey;
        private final String teamLabel;

        TeleportTarget(String name, String displayName, String teamSortKey, String teamLabel) {
            this.name = name;
            this.displayName = displayName;
            this.teamSortKey = teamSortKey;
            this.teamLabel = teamLabel;
        }

        String getName() { return name; }
        String getDisplayName() { return displayName; }
        String getTeamSortKey() { return teamSortKey; }
        String getTeamLabel() { return teamLabel; }
    }

    private static final class ViewerTransform {
        final double x, y, z;
        final float yaw, pitch;

        ViewerTransform(double x, double y, double z, float yaw, float pitch) {
            this.x = x; this.y = y; this.z = z; this.yaw = yaw; this.pitch = pitch;
        }
    }

    public ReplayPlaybackSession(ReplayData.LoadedReplay replay, Runnable stopCallback) {
        this.replay = replay;
        this.stopCallback = stopCallback;
        this.allowLegacyFallbackPlayers = !hasRecordedPlayerSpawns(replay);
        this.usesLegacyLocalSnapshots = replay.getMetadata().getRecordedPlayerEntityId() == null
            && !replay.getLocalSnapshots().isEmpty();
    }

    public void open() {
        paused = false;
        restartFrom(0, false, null);
        ChatUtils.sendMessage("§dOpened replay §f" + replay.getMetadata().getReplayId()
            + "§7. Left-click the compass to cycle players or right-click it for the player list.");
    }

    public void tick() {
        if (!isActive()) return;
        if (stopRequested) {
            stop(true);
            return;
        }
        if (mc.thePlayer != null) {
            prepareViewer(mc.thePlayer);
            populateHotbar();
        }
        int duration = replay.getMetadata().getDurationMs();
        if (!paused) {
            currentTimeMs = Math.min(duration, currentTimeMs + (int) Math.round(50.0D * SPEEDS[speedIndex]));
        }
        applyPacketsUpTo(currentTimeMs);
        advanceChatsTo(currentTimeMs, true);
        advanceScoreboardTo(currentTimeMs);
        updateLocalReplayPlayer(currentTimeMs);
        initializeViewerPosition();
        updateReplayProgressBar();
        if (!paused && currentTimeMs >= duration) {
            paused = true;
            ChatUtils.sendMessage("§7Replay reached the end.");
        }
    }

    public boolean isActive() {
        return netHandler != null;
    }

    public void stop(boolean unloadWorld) {
        lastTeleportedPlayerName = "";
        stopRequested = false;
        localReplayPlayer = null;
        currentScoreboard = null;
        viewerPositionInitialized = false;
        packetIndex = chatIndex = scoreboardIndex = localSnapshotIndex = currentTimeMs = 0;
        worldBootstrapped = false;
        netHandler = null;
        if (unloadWorld) {
            unloadReplayWorld();
        }
        if (stopCallback != null) {
            stopCallback.run();
        }
    }

    public boolean hasLostPlaybackWorld() {
        return isActive() && worldBootstrapped && mc.theWorld == null;
    }

    public void togglePause() {
        if (paused && currentTimeMs >= replay.getMetadata().getDurationMs()) {
            restartFrom(0, false, null);
            paused = false;
            ChatUtils.sendMessage("§7Replay restarted.");
            return;
        }
        paused = !paused;
        ChatUtils.sendMessage(paused ? "§7Replay paused." : "§7Replay resumed.");
    }

    public void changeSpeed(int delta) {
        int next = speedIndex + delta;
        if (next < 0 || next >= SPEEDS.length) return;
        speedIndex = next;
        ChatUtils.sendMessage("§7Replay speed set to §f" + speedLabel() + "§7.");
    }

    public void skipBySeconds(int seconds) {
        seekTo(currentTimeMs + seconds * 1000);
    }

    public void seekTo(int targetMs) {
        int clamped = Math.max(0, Math.min(replay.getMetadata().getDurationMs(), targetMs));
        SeekMode mode = resolveSeekMode(currentTimeMs, clamped);
        if (mode == SeekMode.NONE) {
            ChatUtils.sendMessage("§7Jumped to §f" + formatTime(currentTimeMs) + "§7.");
            return;
        }
        boolean wasPaused = paused;
        ViewerTransform preserved = captureViewerTransform();
        String preservedTarget = lastTeleportedPlayerName;
        int preservedSlot = mc.thePlayer != null && mc.thePlayer.inventory != null
            ? Math.max(0, Math.min(8, mc.thePlayer.inventory.currentItem)) : 0;

        if (mode == SeekMode.REBUILD) {
            restartFrom(clamped, true, preserved);
        } else {
            applyPacketsUpTo(clamped);
            advanceChatsTo(clamped, false);
            advanceScoreboardTo(clamped);
            updateLocalReplayPlayer(clamped);
            restoreViewerTransform(preserved);
            currentTimeMs = clamped;
        }
        lastTeleportedPlayerName = preservedTarget;
        if (mc.thePlayer != null && mc.thePlayer.inventory != null) {
            mc.thePlayer.inventory.currentItem = preservedSlot;
        }
        updateReplayProgressBar();
        paused = wasPaused;
        ChatUtils.sendMessage("§7Jumped to §f" + formatTime(currentTimeMs) + "§7.");
    }

    public boolean teleportToPlayer(String playerName) {
        if (playerName == null || playerName.trim().isEmpty()) return false;
        Entity entity = findPlayerEntity(playerName.trim());
        if (entity == null) return false;
        if (mc.thePlayer != null) {
            mc.thePlayer.setPositionAndRotation(entity.posX, entity.posY + 2.0D, entity.posZ, entity.rotationYaw, entity.rotationPitch);
            viewerPositionInitialized = true;
        }
        lastTeleportedPlayerName = entity.getName();
        ChatUtils.sendMessage("§7Teleported to §f" + entity.getName() + "§7.");
        return true;
    }

    public List<TeleportTarget> getTeleportTargets() {
        if (mc.theWorld == null) return Collections.emptyList();
        Map<String, TeleportTarget> byName = new LinkedHashMap<>();
        for (Object obj : mc.theWorld.playerEntities) {
            if (obj instanceof EntityPlayer && obj != mc.thePlayer) {
                addTeleportTarget(byName, (EntityPlayer) obj);
            }
        }
        if (localReplayPlayer != null) {
            addTeleportTarget(byName, localReplayPlayer);
        }
        return sortTeleportTargets(new ArrayList<>(byName.values()));
    }

    public boolean handleHeldControlClick(int mouseButton) {
        if (!isActive() || mc.thePlayer == null) return false;
        switch (mc.thePlayer.inventory.currentItem) {
            case 0: return handleTeleportControl(mouseButton);
            case 2: changeSpeed(-1); return true;
            case 3: skipBySeconds(-5); return true;
            case 4: togglePause(); return true;
            case 5: skipBySeconds(5); return true;
            case 6: changeSpeed(1); return true;
            case 8: stopRequested = true; return true;
            default: return false;
        }
    }

    public List<String> buildHudLines() {
        if (!isActive()) return Collections.emptyList();
        List<String> lines = new ArrayList<>();
        lines.add("§5§lReplay");
        lines.add("§7Map: §f" + safe(replay.getMetadata().getMap()));
        lines.add("§7Mode: §f" + safe(replay.getMetadata().getMode()));
        lines.add("§7Time: §f" + formatTime(currentTimeMs) + "§7 / §f" + formatTime(replay.getMetadata().getDurationMs()));
        lines.add("§7Speed: §f" + speedLabel());
        lines.add("§7State: §f" + (paused ? "Paused" : "Playing"));
        if (currentScoreboard != null) {
            if (!currentScoreboard.getTitle().isEmpty()) {
                lines.add(" ");
                lines.add(currentScoreboard.getTitle());
            }
            List<String> boardLines = currentScoreboard.getLines();
            int limit = Math.min(boardLines.size(), 8);
            for (int i = 0; i < limit; i++) lines.add(boardLines.get(i));
        }
        return lines;
    }

    public void prepareViewer(EntityPlayer viewer) {
        viewer.capabilities.allowFlying = true;
        viewer.capabilities.isFlying = true;
        viewer.capabilities.disableDamage = true;
        viewer.noClip = true;
        viewer.fallDistance = 0.0F;
    }

    public void onJoinGame(S01PacketJoinGame packetIn) {
        localReplayPlayer = null;
        viewerPositionInitialized = false;
        worldBootstrapped = true;
    }

    public void onRespawn(S07PacketRespawn packetIn) {
        localReplayPlayer = null;
        viewerPositionInitialized = false;
    }

    public void onViewerPosition(S08PacketPlayerPosLook packetIn) {
        if (mc.thePlayer == null || viewerPositionInitialized) return;
        mc.thePlayer.setPositionAndRotation(packetIn.getX(), packetIn.getY(), packetIn.getZ(), packetIn.getYaw(), packetIn.getPitch());
        viewerPositionInitialized = true;
    }

    public boolean shouldProcessWorldBootstrapPacket() { return bootstrapPacketOpen; }
    public boolean allowLegacyFallbackPlayers() { return allowLegacyFallbackPlayers; }

    private void restartFrom(int targetMs, boolean announceRebuild, ViewerTransform preserved) {
        unloadReplayWorld();
        netHandler = new ReplayNetHandlerPlayClient(
            mc, null, new ReplayNetHandlerPlayClient.OfflineNetworkManager(), this, replay.getMetadata().getReplayId()
        );
        packetIndex = chatIndex = scoreboardIndex = localSnapshotIndex = currentTimeMs = 0;
        localReplayPlayer = null;
        currentScoreboard = null;
        viewerPositionInitialized = false;
        lastTeleportedPlayerName = "";
        stopRequested = false;
        worldBootstrapped = false;

        bootstrapPacketOpen = true;
        try {
            processPacket(new S01PacketJoinGame(
                REPLAY_VIEWER_ENTITY_ID, WorldSettings.GameType.CREATIVE, false, 0,
                EnumDifficulty.NORMAL, 20, WorldType.DEFAULT, true
            ));
        } finally {
            bootstrapPacketOpen = false;
        }
        applyPacketsUpTo(targetMs);
        advanceChatsTo(targetMs, false);
        advanceScoreboardTo(targetMs);
        updateLocalReplayPlayer(targetMs);
        if (!restoreViewerTransform(preserved)) {
            initializeViewerPosition();
        }
        currentTimeMs = targetMs;
        if (announceRebuild && targetMs > 0) {
            ChatUtils.sendMessage("§7Rebuilt replay state at §f" + formatTime(targetMs) + "§7.");
        }
    }

    private void populateHotbar() {
        if (mc.thePlayer == null) return;
        if (itemCompass == null) {
            itemCompass = namedItem(Items.compass, 0, "§dTeleport Players");
            itemSlow = texturedHead(SLOW_HEAD_URL, "§dSlow Down");
            itemBack = texturedHead(BACK_HEAD_URL, "§dBack 5s");
            itemPlay = namedItem(Items.dye, DYE_GRAY, "§dPlay");
            itemPause = namedItem(Items.dye, DYE_PINK, "§dPause");
            itemForward = texturedHead(FWD_HEAD_URL, "§dForward 5s");
            itemFast = texturedHead(FAST_HEAD_URL, "§dSpeed Up");
            itemExit = namedItem(Items.bed, 0, "§cExit Replay");
        }
        ItemStack[] inv = mc.thePlayer.inventory.mainInventory;
        inv[0] = itemCompass;
        inv[1] = null;
        inv[2] = itemSlow;
        inv[3] = itemBack;
        inv[4] = paused ? itemPlay : itemPause;
        inv[5] = itemForward;
        inv[6] = itemFast;
        inv[7] = null;
        inv[8] = itemExit;
    }

    private void applyPacketsUpTo(int targetMs) {
        List<ReplayData.PacketFrame> packets = replay.getPackets();
        while (packetIndex < packets.size()) {
            ReplayData.PacketFrame frame = packets.get(packetIndex);
            if (frame.getTimestampMs() > targetMs) break;
            packetIndex++;
            try { processPacket(ReplayPacketCodec.decode(frame)); } catch (Exception ignored) {}
        }
    }

    private void advanceChatsTo(int targetMs, boolean emit) {
        List<ReplayData.ChatEvent> chats = replay.getChats();
        while (chatIndex < chats.size()) {
            ReplayData.ChatEvent event = chats.get(chatIndex);
            if (event.getTimestampMs() > targetMs) break;
            chatIndex++;
            if (!emit || mc.ingameGUI == null) continue;
            IChatComponent component = IChatComponent.Serializer.jsonToComponent(event.getComponentJson());
            mc.ingameGUI.getChatGUI().printChatMessage(component == null ? new ChatComponentText("") : component);
        }
    }

    private void advanceScoreboardTo(int targetMs) {
        List<ReplayData.ScoreboardFrame> boards = replay.getScoreboards();
        while (scoreboardIndex < boards.size() && boards.get(scoreboardIndex).getTimestampMs() <= targetMs) {
            currentScoreboard = boards.get(scoreboardIndex++);
        }
    }

    private void updateLocalReplayPlayer(int targetMs) {
        if (!usesLegacyLocalSnapshots) {
            localReplayPlayer = null;
            return;
        }
        List<ReplayData.LocalPlayerSnapshot> snapshots = replay.getLocalSnapshots();
        ReplayData.LocalPlayerSnapshot snapshot = null;
        while (localSnapshotIndex < snapshots.size() && snapshots.get(localSnapshotIndex).getTimestampMs() <= targetMs) {
            snapshot = snapshots.get(localSnapshotIndex++);
        }
        if (snapshot == null) {
            if (localSnapshotIndex > 0 && localSnapshotIndex <= snapshots.size()) {
                snapshot = snapshots.get(localSnapshotIndex - 1);
            } else return;
        }
        if (mc.theWorld == null) return;
        if (localReplayPlayer == null) {
            localReplayPlayer = new EntityOtherPlayerMP(mc.theWorld, new GameProfile(resolveRecordedPlayerUuid(), resolveRecordedPlayerName()));
            localReplayPlayer.setEntityId(REPLAY_LOCAL_PLAYER_ENTITY_ID);
            localReplayPlayer.setPositionAndRotation(snapshot.getX(), snapshot.getY(), snapshot.getZ(), snapshot.getYaw(), snapshot.getPitch());
            mc.theWorld.addEntityToWorld(REPLAY_LOCAL_PLAYER_ENTITY_ID, localReplayPlayer);
        } else {
            localReplayPlayer.setPositionAndRotation2(snapshot.getX(), snapshot.getY(), snapshot.getZ(), snapshot.getYaw(), snapshot.getPitch(), 3, true);
        }
        localReplayPlayer.setSneaking(snapshot.isSneaking());
        localReplayPlayer.setSprinting(snapshot.isSprinting());
        localReplayPlayer.rotationYawHead = snapshot.getYaw();
        localReplayPlayer.renderYawOffset = snapshot.getYaw();
        if (!viewerPositionInitialized && mc.thePlayer != null) {
            mc.thePlayer.setPositionAndRotation(snapshot.getX(), snapshot.getY() + 2.0D, snapshot.getZ(), snapshot.getYaw(), snapshot.getPitch());
            viewerPositionInitialized = true;
        }
    }

    private void initializeViewerPosition() {
        if (viewerPositionInitialized || mc.thePlayer == null || mc.theWorld == null) return;
        Integer recordedId = replay.getMetadata().getRecordedPlayerEntityId();
        Entity anchor = recordedId != null ? mc.theWorld.getEntityByID(recordedId) : null;
        if (anchor == null) anchor = localReplayPlayer;
        if (anchor == null) return;
        mc.thePlayer.setPositionAndRotation(anchor.posX, anchor.posY + 2.0D, anchor.posZ, anchor.rotationYaw, anchor.rotationPitch);
        viewerPositionInitialized = true;
    }

    private void updateReplayProgressBar() {
        if (mc.thePlayer == null) return;
        int duration = replay.getMetadata().getDurationMs();
        float progress = duration <= 0 ? 0.0F : Math.max(0.0F, Math.min(1.0F, (float) currentTimeMs / duration));
        mc.thePlayer.experience = progress;
        mc.thePlayer.experienceLevel = 0;
        mc.thePlayer.experienceTotal = 0;
    }

    private ViewerTransform captureViewerTransform() {
        if (mc.thePlayer == null || mc.theWorld == null || !worldBootstrapped) return null;
        return new ViewerTransform(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ, mc.thePlayer.rotationYaw, mc.thePlayer.rotationPitch);
    }

    private boolean restoreViewerTransform(ViewerTransform preserved) {
        if (preserved == null || mc.thePlayer == null || mc.theWorld == null) return false;
        mc.thePlayer.setPositionAndRotation(preserved.x, preserved.y, preserved.z, preserved.yaw, preserved.pitch);
        viewerPositionInitialized = true;
        return true;
    }

    private boolean handleTeleportControl(int mouseButton) {
        List<TeleportTarget> targets = getTeleportTargets();
        if (targets.isEmpty()) {
            ChatUtils.sendMessage("§cNo replay players are currently available to teleport to.");
            return true;
        }
        if (mouseButton == 1) {
            mc.displayGuiScreen(new ReplayTeleportPickerGui(this));
            return true;
        }
        if (mouseButton != 0) return false;
        int nextIdx = 0;
        if (!lastTeleportedPlayerName.isEmpty()) {
            for (int i = 0; i < targets.size(); i++) {
                if (targets.get(i).name.equalsIgnoreCase(lastTeleportedPlayerName)) {
                    nextIdx = (i + 1) % targets.size();
                    break;
                }
            }
        }
        TeleportTarget target = targets.get(nextIdx);
        if (!teleportToPlayer(target.name)) {
            ChatUtils.sendMessage("§cReplay player not available: §f" + target.name);
        }
        return true;
    }

    private Entity findPlayerEntity(String name) {
        if (mc.theWorld == null) return null;
        for (Object obj : mc.theWorld.playerEntities) {
            if (obj instanceof EntityPlayer && obj != mc.thePlayer && ((EntityPlayer) obj).getName().equalsIgnoreCase(name)) {
                return (EntityPlayer) obj;
            }
        }
        return localReplayPlayer != null && name.equalsIgnoreCase(localReplayPlayer.getName()) ? localReplayPlayer : null;
    }

    private void addTeleportTarget(Map<String, TeleportTarget> targetsByName, EntityPlayer player) {
        if (player.getName() == null) return;
        String trimmed = player.getName().trim();
        if (trimmed.isEmpty()) return;
        String key = trimmed.toLowerCase(Locale.ROOT);
        if (targetsByName.containsKey(key)) return;
        ScorePlayerTeam team = mc.theWorld != null && mc.theWorld.getScoreboard() != null
            ? mc.theWorld.getScoreboard().getPlayersTeam(trimmed) : null;
        String grouped = resolveGroupedTeamName(team);
        String sortKey = grouped.isEmpty() ? UNASSIGNED_SORT_KEY : grouped.toLowerCase(Locale.ROOT);
        String prefix = team == null || team.getColorPrefix() == null || team.getColorPrefix().isEmpty() ? "§7" : team.getColorPrefix();
        targetsByName.put(key, new TeleportTarget(
            trimmed,
            team == null ? trimmed : ScorePlayerTeam.formatPlayerName(team, trimmed),
            sortKey,
            prefix + (grouped.isEmpty() ? "Unassigned" : grouped)
        ));
    }

    private static String resolveGroupedTeamName(ScorePlayerTeam team) {
        if (team == null) return "";
        String normalized = normalizeHypixelTeamName(team.getRegisteredName(), team.getColorPrefix());
        if (!normalized.isEmpty()) return normalized;
        String reg = toTitleCase(ChatUtils.stripFormatting(team.getRegisteredName()).replace('_', ' '));
        return !reg.isEmpty() ? reg : toTitleCase(ChatUtils.stripFormatting(team.getColorPrefix()).replace('_', ' '));
    }

    static List<TeleportTarget> sortTeleportTargets(List<TeleportTarget> targets) {
        List<TeleportTarget> sorted = new ArrayList<>(targets);
        sorted.sort(Comparator.comparing(TeleportTarget::getTeamSortKey)
            .thenComparing(t -> t.name.toLowerCase(Locale.ROOT))
            .thenComparing(TeleportTarget::getName));
        return sorted;
    }

    static String normalizeHypixelTeamName(String rawTeamName, String colorPrefix) {
        String normalized = normalizeHypixelTeamToken(rawTeamName);
        if (!normalized.isEmpty()) return normalized;
        normalized = normalizeHypixelTeamToken(colorPrefix);
        if (!normalized.isEmpty()) return normalized;
        switch (PlayerUtils.extractColorCode(colorPrefix)) {
            case 'c': case '4': return "Red";
            case '9': case '1': return "Blue";
            case 'a': case '2': return "Green";
            case 'e': case '6': return "Yellow";
            case 'b': case '3': return "Aqua";
            case 'f': return "White";
            case 'd': case '5': return "Pink";
            case '7': case '8': return "Gray";
            default: return "";
        }
    }

    private static String normalizeHypixelTeamToken(String value) {
        if (value == null) return "";
        String n = NON_ALPHA.matcher(ChatUtils.stripFormatting(value).toLowerCase(Locale.ROOT)).replaceAll("");
        if (n.isEmpty()) return "";
        if (n.equals("r") || n.contains("red")) return "Red";
        if (n.equals("b") || n.contains("blue")) return "Blue";
        if (n.equals("g") || n.contains("green")) return "Green";
        if (n.equals("y") || n.contains("yellow")) return "Yellow";
        if (n.equals("a") || n.contains("aqua") || n.contains("cyan")) return "Aqua";
        if (n.equals("w") || n.contains("white")) return "White";
        if (n.equals("p") || n.contains("pink") || n.contains("lightpurple") || n.contains("magenta")) return "Pink";
        if (n.equals("gr") || n.contains("gray") || n.contains("grey") || n.contains("silver")) return "Gray";
        return "";
    }

    private static String toTitleCase(String value) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(trimmed.length());
        for (String part : WHITESPACE.split(trimmed)) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) sb.append(part.substring(1).toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    private static ItemStack namedItem(Item item, int metadata, String name) {
        ItemStack stack = new ItemStack(item, 1, metadata);
        stack.setStackDisplayName(name);
        return stack;
    }

    private static ItemStack texturedHead(String textureUrl, String name) {
        ItemStack stack = namedItem(Items.skull, 3, name);
        stack.setTagCompound(withSkullOwnerTag(stack.getTagCompound(), textureUrl));
        return stack;
    }

    static NBTTagCompound withSkullOwnerTag(NBTTagCompound tag, String textureUrl) {
        NBTTagCompound merged = tag == null ? new NBTTagCompound() : tag;
        String encoded = Base64.getEncoder().encodeToString(
            ("{\"textures\":{\"SKIN\":{\"url\":\"" + textureUrl + "\"}}}").getBytes(StandardCharsets.UTF_8)
        );
        NBTTagCompound owner = new NBTTagCompound();
        owner.setString("Id", UUID.nameUUIDFromBytes(textureUrl.getBytes(StandardCharsets.UTF_8)).toString());
        owner.setString("Name", "MellowReplay");
        NBTTagCompound props = new NBTTagCompound();
        NBTTagList textures = new NBTTagList();
        NBTTagCompound tex = new NBTTagCompound();
        tex.setString("Value", encoded);
        textures.appendTag(tex);
        props.setTag("textures", textures);
        owner.setTag("Properties", props);
        merged.setTag("SkullOwner", owner);
        return merged;
    }

    static SeekMode resolveSeekMode(int currentTimeMs, int targetTimeMs) {
        if (targetTimeMs == currentTimeMs) return SeekMode.NONE;
        return targetTimeMs > currentTimeMs ? SeekMode.FORWARD : SeekMode.REBUILD;
    }

    private static boolean hasRecordedPlayerSpawns(ReplayData.LoadedReplay data) {
        String spawnType = ReplayPacketCodec.typeName(S0CPacketSpawnPlayer.class);
        for (ReplayData.PacketFrame frame : data.getPackets()) {
            if (spawnType.equals(frame.getClassName())) return true;
        }
        return false;
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    private void processPacket(Packet<?> packet) {
        ((Packet) packet).processPacket(netHandler);
    }

    private UUID resolveRecordedPlayerUuid() {
        if (replay.getMetadata().getRecordedPlayerUuid() != null) return replay.getMetadata().getRecordedPlayerUuid();
        if (replay.getMetadata().getViewerUuid() != null) return replay.getMetadata().getViewerUuid();
        return UUID.nameUUIDFromBytes(("mellow-replay-" + replay.getMetadata().getReplayId()).getBytes(StandardCharsets.UTF_8));
    }

    private String resolveRecordedPlayerName() {
        String name = replay.getMetadata().getRecordedPlayerName();
        if (name.trim().isEmpty()) name = replay.getMetadata().getViewerName();
        return name.trim().isEmpty() ? "ReplayPlayer" : name;
    }

    private void unloadReplayWorld() {
        if (mc.theWorld != null || mc.getNetHandler() != null) {
            if (mc.theWorld != null) mc.theWorld.sendQuittingDisconnectingPacket();
            mc.loadWorld(null);
        }
        mc.displayGuiScreen(null);
    }

    private String speedLabel() {
        double speed = SPEEDS[speedIndex];
        return speed == (int) speed ? ((int) speed) + "x" : String.format(Locale.ROOT, "%.2fx", speed);
    }

    private static String formatTime(int timeMs) {
        int sec = Math.max(0, timeMs / 1000);
        return String.format(Locale.ROOT, "%02d:%02d", sec / 60, sec % 60);
    }

    private static String safe(String value) {
        return value == null || value.trim().isEmpty() ? "Unknown" : value;
    }
}
