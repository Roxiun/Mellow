package com.roxiun.mellow.feature.replay;

import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.gamestate.GameSnapshot;
import com.roxiun.mellow.net.AsyncExecutor;
import com.roxiun.mellow.net.MainThreadDispatcher;
import com.roxiun.mellow.util.ChatUtils;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import net.hypixel.data.type.GameType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S01PacketJoinGame;
import net.minecraft.network.play.server.S02PacketChat;
import net.minecraft.network.play.server.S06PacketUpdateHealth;
import net.minecraft.network.play.server.S07PacketRespawn;
import net.minecraft.network.play.server.S09PacketHeldItemChange;
import net.minecraft.network.play.server.S0CPacketSpawnPlayer;
import net.minecraft.network.play.server.S13PacketDestroyEntities;
import net.minecraft.network.play.server.S1FPacketSetExperience;
import net.minecraft.network.play.server.S2DPacketOpenWindow;
import net.minecraft.network.play.server.S2EPacketCloseWindow;
import net.minecraft.network.play.server.S2FPacketSetSlot;
import net.minecraft.network.play.server.S30PacketWindowItems;
import net.minecraft.network.play.server.S32PacketConfirmTransaction;
import net.minecraft.network.play.server.S37PacketStatistics;
import net.minecraft.network.play.server.S39PacketPlayerAbilities;
import net.minecraft.network.play.server.S43PacketCamera;
import net.minecraft.network.play.server.S45PacketTitle;
import net.minecraft.util.IChatComponent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Manages BedWars replay pre-buffering, batched disk recording, catalog operations, and playback. */
public final class ReplayManager {

    private static final Logger LOGGER = LogManager.getLogger("Mellow");
    private static final long PREBUFFER_WINDOW_NANOS = 90_000_000_000L;
    private static final int PREBUFFER_MAX_PACKETS = 40_000;
    private static final int PACKET_BATCH_SIZE = 64;
    private static final ReplayManager INSTANCE = new ReplayManager();

    private final Object stateLock = new Object();
    private final Minecraft mc = Minecraft.getMinecraft();
    private final ReplayIo io = new ReplayIo();
    private final Deque<PendingFrame> pendingFrames = new ArrayDeque<>();
    private final ReplayLocalPlayerPacketRecorder pendingLocalRecorder = new ReplayLocalPlayerPacketRecorder();

    private long transitionDeadlineMs;
    private boolean recordingFailed;
    private RecordingSession activeRecording;
    private volatile ReplayPlaybackSession activePlayback;
    private GameSnapshot lastSnapshot = GameSnapshot.empty();
    private volatile boolean replayBrowserOpenRequested;

    public static ReplayManager getInstance() {
        return INSTANCE;
    }

    private ReplayManager() {}

    // Recording policy helpers (merged from ReplayRecordingPolicy).
    static boolean shouldBuffer(GameSnapshot snapshot, long transitionDeadline, long now) {
        if (snapshot != null && snapshot.isLobby()) return false;
        if (snapshot != null && snapshot.getGameType() != null) {
            return snapshot.getGameType() == GameType.BEDWARS && !snapshot.isLobby();
        }
        return now < transitionDeadline;
    }

    static boolean isRecordableMatch(GameSnapshot s) {
        return s != null && s.isInBedwarsMatch();
    }

    static boolean isBedwarsSession(GameSnapshot s) {
        return s != null && s.isInBedwarsSession();
    }

    public void onGameSnapshot(GameSnapshot snapshot) {
        if (snapshot == null) return;
        synchronized (stateLock) {
            if (isPlaybackActive()) {
                lastSnapshot = snapshot;
                return;
            }
            boolean nowInSession = isBedwarsSession(snapshot);
            if (!isRecordingEnabled() && activeRecording != null) {
                stopRecording(true);
            } else if (activeRecording == null && !recordingFailed && nowInSession && isRecordableMatch(snapshot)) {
                startRecording(snapshot);
            } else if (activeRecording != null && !nowInSession) {
                stopRecording(true);
            }
            if (activeRecording != null) {
                activeRecording.updateSnapshot(snapshot);
            }
            lastSnapshot = snapshot;
            if (!shouldBufferNow()) {
                clearPendingFrames();
            }
        }
    }

    public void onInboundPacket(Packet<?> packet) {
        if (packet == null || isPlaybackActive() || !isRecordingEnabled() || shouldSkipPacket(packet)) {
            return;
        }
        synchronized (stateLock) {
            if (packet instanceof S01PacketJoinGame || (packet instanceof S07PacketRespawn && activeRecording == null)) {
                stopRecording(true);
                recordingFailed = false;
                clearPendingFrames();
                lastSnapshot = GameSnapshot.empty();
                transitionDeadlineMs = System.currentTimeMillis() + 10_000L;
            }
            if (activeRecording == null && !shouldBufferNow()) return;
            long nowNanos = System.nanoTime();
            try {
                ReplayData.PacketFrame frame = ReplayPacketCodec.encode(0, packet);
                if (activeRecording != null) {
                    activeRecording.addPacket(nowNanos, frame);
                    activeRecording.observeInboundPacket(packet);
                    abortRecordingIfFailed();
                } else {
                    pendingFrames.addLast(new PendingFrame(nowNanos, frame));
                    trimPendingFrames(nowNanos);
                }
            } catch (Exception ignored) {}
        }
    }

    public void onChatReceived(IChatComponent component, byte type) {
        if (component == null) return;
        synchronized (stateLock) {
            if (activeRecording == null || !recordChatEnabled()) return;
            activeRecording.addChat(component, type);
            abortRecordingIfFailed();
        }
    }

    public void onOutboundPacket(Packet<?> packet) {
        if (packet == null || isPlaybackActive() || !isRecordingEnabled()) return;
        EntityPlayerSP player = mc.thePlayer;
        if (player == null || mc.getNetHandler() == null) return;
        synchronized (stateLock) {
            if (activeRecording == null && !shouldBufferNow()) return;
            long nowNanos = System.nanoTime();
            try {
                if (activeRecording != null) {
                    activeRecording.observeOutboundPacket(nowNanos, packet);
                    abortRecordingIfFailed();
                } else {
                    pendingLocalRecorder.observeOutboundPacket(
                        packet, player, mc.getNetHandler().getPlayerInfo(player.getUniqueID()),
                        frame -> pendingFrames.addLast(new PendingFrame(nowNanos, frame))
                    );
                    trimPendingFrames(nowNanos);
                }
            } catch (Exception ignored) {}
        }
    }

    public void onClientTick(GameSnapshot snapshot) {
        if (replayBrowserOpenRequested && !(mc.currentScreen instanceof GuiChat)) {
            replayBrowserOpenRequested = false;
            mc.displayGuiScreen(new ReplayBrowserGui(this));
        }
        ReplayPlaybackSession playback = activePlayback;
        if (playback != null && playback.hasLostPlaybackWorld()) {
            playback.stop(false);
        }
        synchronized (stateLock) {
            if (activeRecording != null) {
                activeRecording.captureTick(snapshot);
                abortRecordingIfFailed();
            } else if (!isPlaybackActive() && shouldBufferNow()) {
                capturePendingLocalPlayer();
            } else if (!pendingFrames.isEmpty()) {
                clearPendingFrames();
            }
        }
        playback = activePlayback;
        if (playback != null) {
            playback.tick();
        }
    }

    public void onWorldChange() {
        synchronized (stateLock) {
            if (isPlaybackActive()) return;
            recordingFailed = false;
            transitionDeadlineMs = System.currentTimeMillis() + 10_000L;
            if (mc.theWorld == null) {
                clearPendingFrames();
                transitionDeadlineMs = 0L;
            }
            pendingLocalRecorder.reset();
            if (activeRecording != null) {
                stopRecording(true);
            }
        }
    }

    public void onShutdown() {
        synchronized (stateLock) {
            if (activeRecording != null) {
                stopRecording(false);
            }
        }
    }

    public boolean isPlaybackActive() {
        ReplayPlaybackSession session = activePlayback;
        return session != null && session.isActive();
    }

    public List<String> getHudLines() {
        ReplayPlaybackSession session = activePlayback;
        return session == null ? Collections.emptyList() : session.buildHudLines();
    }

    public boolean handlePlaybackControlClick(int mouseButton) {
        ReplayPlaybackSession session = activePlayback;
        return session != null && session.handleHeldControlClick(mouseButton);
    }

    public boolean teleportToPlayer(String name) {
        ReplayPlaybackSession session = activePlayback;
        return session != null && session.teleportToPlayer(name);
    }

    public void openReplayBrowser() {
        replayBrowserOpenRequested = true;
    }

    public List<ReplayData.CatalogEntry> listReplays() {
        return io.listReplays(mc.mcDataDir);
    }

    public void listReplaysAsync(Consumer<List<ReplayData.CatalogEntry>> callback) {
        File dataDir = mc.mcDataDir;
        AsyncExecutor.getInstance().replayIo(() -> {
            List<ReplayData.CatalogEntry> entries = io.listReplays(dataDir);
            MainThreadDispatcher.run(() -> callback.accept(entries));
        });
    }

    public boolean openReplay(String token) {
        ReplayData.CatalogEntry entry = resolveReplayEntry(token);
        if (entry == null) return false;
        openReplayAsync(entry, null);
        return true;
    }

    /** Decompresses replay off the render thread and launches playback on the client thread. */
    public void openReplayAsync(ReplayData.CatalogEntry entry, Consumer<Boolean> onResult) {
        if (entry == null) {
            if (onResult != null) onResult.accept(Boolean.FALSE);
            return;
        }
        File directory = entry.getDirectory();
        AsyncExecutor.getInstance().replayIo(() -> {
            try {
                ReplayData.LoadedReplay replay = io.loadReplay(directory);
                MainThreadDispatcher.run(() -> {
                    launchPlayback(replay);
                    if (onResult != null) onResult.accept(Boolean.TRUE);
                });
            } catch (Exception e) {
                LOGGER.error("Failed to open replay {}", directory.getName(), e);
                MainThreadDispatcher.run(() -> {
                    ChatUtils.sendMessage("§cFailed to open replay: §f" + describeException(e));
                    if (onResult != null) onResult.accept(Boolean.FALSE);
                });
            }
        });
    }

    private void launchPlayback(ReplayData.LoadedReplay replay) {
        ReplayPlaybackSession previous;
        synchronized (stateLock) {
            if (activeRecording != null) stopRecording(true);
            clearPendingFrames();
            previous = activePlayback;
            activePlayback = null;
        }
        if (previous != null) {
            previous.stop(true);
        }
        ReplayPlaybackSession[] ref = new ReplayPlaybackSession[1];
        ref[0] = new ReplayPlaybackSession(replay, () -> {
            synchronized (stateLock) {
                if (activePlayback == ref[0]) activePlayback = null;
            }
        });
        activePlayback = ref[0];
        ref[0].open();
    }

    public boolean deleteReplay(String token) {
        ReplayData.CatalogEntry entry = resolveReplayEntry(token);
        return entry != null && io.deleteReplay(entry.getDirectory());
    }

    public ReplayData.CatalogEntry resolveReplayEntry(String token) {
        List<ReplayData.CatalogEntry> replays = listReplays();
        if (replays.isEmpty()) return null;
        if (token == null || token.trim().isEmpty()) return replays.get(0);
        String trimmed = token.trim();
        try {
            int idx = Integer.parseInt(trimmed);
            if (idx >= 1 && idx <= replays.size()) return replays.get(idx - 1);
        } catch (NumberFormatException ignored) {}
        for (ReplayData.CatalogEntry entry : replays) {
            if (trimmed.equalsIgnoreCase(entry.getMetadata().getReplayId())) {
                return entry;
            }
        }
        return null;
    }

    public void sendReplayList(ICommandSender sender) {
        listReplaysAsync(entries -> {
            if (entries.isEmpty()) {
                ChatUtils.sendCommandMessage(sender, "§7No saved replays yet.");
                return;
            }
            List<String> lines = new ArrayList<>();
            lines.add("§d§lMellow Replays");
            int limit = Math.min(entries.size(), 10);
            for (int i = 0; i < limit; i++) {
                ReplayData.Metadata meta = entries.get(i).getMetadata();
                lines.add("§8[" + (i + 1) + "] §f" + meta.getReplayId()
                    + " §7- §f" + safe(meta.getMap())
                    + " §7(§f" + safe(meta.getMode()) + "§7)");
            }
            ChatUtils.sendMultilineCommandMessage(sender, lines);
        });
    }

    private boolean shouldBufferNow() {
        return isRecordingEnabled() && !recordingFailed
            && shouldBuffer(lastSnapshot, transitionDeadlineMs, System.currentTimeMillis());
    }

    private void clearPendingFrames() {
        pendingFrames.clear();
        pendingLocalRecorder.reset();
    }

    private void startRecording(GameSnapshot snapshot) {
        if (!isRecordingEnabled()) return;
        try {
            activeRecording = new RecordingSession(snapshot, pendingFrames, pendingLocalRecorder.copy());
            pendingLocalRecorder.reset();
            ChatUtils.sendMessage("§7Started recording replay for §f" + safe(snapshot.getMap()) + "§7.");
        } catch (Exception e) {
            recordingFailed = true;
            LOGGER.error("Failed to start replay recording", e);
            ChatUtils.sendMessage("§cFailed to start replay recording: §f" + describeException(e));
        }
    }

    private void stopRecording(boolean notifyPlayer) {
        RecordingSession session = activeRecording;
        activeRecording = null;
        if (session == null) return;
        session.flushBatch();
        if (!session.hasPackets) {
            session.discard();
            return;
        }
        ReplayData.Metadata metadata = session.finalizeMetadata();
        File dataDir = mc.mcDataDir;
        int maxReplays = Mellow.config == null ? 0 : Mellow.config.maxStoredReplays;
        session.writer.finish((spool, failure) -> {
            try {
                if (failure != null) throw failure;
                File directory = io.createReplayDirectory(dataDir, metadata);
                io.saveReplay(directory, metadata, spool);
                io.pruneOldest(dataDir, maxReplays);
                if (notifyPlayer) {
                    String replayId = directory.getName();
                    int durationSec = metadata.getDurationMs() / 1000;
                    MainThreadDispatcher.run(() ->
                        ChatUtils.sendMessage("§7Saved replay §f" + replayId + "§7 (" + durationSec + "s).")
                    );
                }
            } catch (Exception e) {
                LOGGER.error("Failed to save replay", e);
                if (notifyPlayer) {
                    MainThreadDispatcher.run(() ->
                        ChatUtils.sendMessage("§cFailed to save replay: §f" + describeException(e))
                    );
                }
            }
        });
    }

    private void abortRecordingIfFailed() {
        RecordingSession session = activeRecording;
        if (session == null || session.writer.getFailure() == null) return;
        activeRecording = null;
        recordingFailed = true;
        clearPendingFrames();
        String msg = safe(session.writer.getFailure().getMessage());
        session.discard();
        ChatUtils.sendMessage("§cStopped replay recording: §f" + msg);
    }

    private void trimPendingFrames(long nowNanos) {
        while (pendingFrames.size() > PREBUFFER_MAX_PACKETS) {
            pendingFrames.removeFirst();
        }
        while (!pendingFrames.isEmpty() && nowNanos - pendingFrames.peekFirst().capturedNanos > PREBUFFER_WINDOW_NANOS) {
            pendingFrames.removeFirst();
        }
    }

    private void capturePendingLocalPlayer() {
        EntityPlayerSP player = mc.thePlayer;
        if (player == null || mc.getNetHandler() == null) return;
        long nowNanos = System.nanoTime();
        try {
            pendingLocalRecorder.capture(
                player, mc.getNetHandler().getPlayerInfo(player.getUniqueID()),
                frame -> pendingFrames.addLast(new PendingFrame(nowNanos, frame))
            );
            trimPendingFrames(nowNanos);
        } catch (Exception ignored) {}
    }

    private static boolean isRecordingEnabled() {
        return Mellow.config != null && Mellow.config.enableReplayRecording;
    }

    private static boolean recordChatEnabled() {
        return Mellow.config == null || Mellow.config.recordChatInReplays;
    }

    private static boolean shouldSkipPacket(Packet<?> packet) {
        return packet instanceof S02PacketChat
            || packet instanceof S06PacketUpdateHealth
            || packet instanceof S09PacketHeldItemChange
            || packet instanceof S1FPacketSetExperience
            || packet instanceof S2DPacketOpenWindow
            || packet instanceof S2EPacketCloseWindow
            || packet instanceof S2FPacketSetSlot
            || packet instanceof S30PacketWindowItems
            || packet instanceof S32PacketConfirmTransaction
            || packet instanceof S37PacketStatistics
            || packet instanceof S39PacketPlayerAbilities
            || packet instanceof S43PacketCamera
            || packet instanceof S45PacketTitle;
    }

    private static String describeException(Exception e) {
        if (e == null) return "Unknown error";
        String msg = e.getMessage();
        return msg != null && !msg.trim().isEmpty() ? e.getClass().getSimpleName() + ": " + msg : e.getClass().getSimpleName();
    }

    private static String safe(String value) {
        return value == null || value.trim().isEmpty() ? "Unknown" : value;
    }

    private static final class PendingFrame {
        final long capturedNanos;
        final ReplayData.PacketFrame frame;

        PendingFrame(long capturedNanos, ReplayData.PacketFrame frame) {
            this.capturedNanos = capturedNanos;
            this.frame = frame;
        }
    }

    private final class RecordingSession {

        private final ReplayData.Metadata metadata = new ReplayData.Metadata();
        private final Set<Integer> knownRemotePlayers = new HashSet<>();
        private final ReplayLocalPlayerPacketRecorder localRecorder;
        private final ReplayRecordingWriter writer;
        private final long baseNanos;
        private List<ReplayData.PacketFrame> packetBatch = new ArrayList<>(PACKET_BATCH_SIZE);
        private boolean hasPackets;
        private String lastBoardTitle = "";
        private List<String> lastBoardLines = Collections.emptyList();

        RecordingSession(GameSnapshot snapshot, Deque<PendingFrame> pending, ReplayLocalPlayerPacketRecorder localRecorder) {
            long nowNanos = System.nanoTime();
            long nowWall = System.currentTimeMillis();
            this.baseNanos = pending.isEmpty() ? nowNanos : pending.peekFirst().capturedNanos;
            long startedWall = nowWall - Math.max(0L, (nowNanos - baseNanos) / 1_000_000L);
            this.localRecorder = localRecorder;
            File dataDir = mc.mcDataDir;
            this.writer = new ReplayRecordingWriter(AsyncExecutor.getInstance()::replayIo, () -> io.createRecordingSpool(dataDir));

            metadata.setStartedAt(startedWall);
            EntityPlayerSP player = mc.thePlayer;
            if (player != null) {
                metadata.setViewerName(player.getName());
                metadata.setViewerUuid(player.getUniqueID());
                metadata.setRecordedPlayerEntityId(player.getEntityId());
                metadata.setRecordedPlayerUuid(player.getUniqueID());
                metadata.setRecordedPlayerName(player.getName());
            }
            updateSnapshot(snapshot);

            List<ReplayData.PacketFrame> initial = new ArrayList<>(pending.size());
            String spawnType = ReplayPacketCodec.typeName(S0CPacketSpawnPlayer.class);
            String destroyType = ReplayPacketCodec.typeName(S13PacketDestroyEntities.class);
            for (PendingFrame pf : pending) {
                int ts = toRelativeMs(pf.capturedNanos);
                initial.add(new ReplayData.PacketFrame(ts, pf.frame.getClassName(), pf.frame.getPayload()));
                metadata.setDurationMs(Math.max(metadata.getDurationMs(), ts));
                if (spawnType.equals(pf.frame.getClassName()) || destroyType.equals(pf.frame.getClassName())) {
                    try { observeInboundPacket(ReplayPacketCodec.decode(pf.frame)); } catch (Exception ignored) {}
                }
            }
            hasPackets = !initial.isEmpty();
            if (!initial.isEmpty()) {
                writer.write(spool -> {
                    for (ReplayData.PacketFrame f : initial) spool.appendPacket(f);
                });
            }
            pendingFrames.clear();
            captureVisiblePlayers(nowNanos);
            captureLocalPlayer(nowNanos);
            flushBatch();
        }

        void updateSnapshot(GameSnapshot snapshot) {
            metadata.setMap(snapshot.getMap());
            metadata.setMode(snapshot.getMode());
            metadata.setServerName(snapshot.getServerName());
            metadata.setGameType(snapshot.getGameType() == null ? "" : snapshot.getGameType().name().toLowerCase(Locale.ROOT));
        }

        void addPacket(long capturedNanos, ReplayData.PacketFrame frame) {
            int ts = toRelativeMs(capturedNanos);
            hasPackets = true;
            metadata.setDurationMs(Math.max(metadata.getDurationMs(), ts));
            packetBatch.add(new ReplayData.PacketFrame(ts, frame.getClassName(), frame.getPayload()));
            if (packetBatch.size() >= PACKET_BATCH_SIZE) {
                flushBatch();
            }
        }

        void flushBatch() {
            if (packetBatch.isEmpty()) return;
            List<ReplayData.PacketFrame> batch = packetBatch;
            packetBatch = new ArrayList<>(PACKET_BATCH_SIZE);
            writer.write(spool -> {
                for (ReplayData.PacketFrame f : batch) spool.appendPacket(f);
            });
        }

        void addChat(IChatComponent component, byte type) {
            ReplayData.ChatEvent event = new ReplayData.ChatEvent(
                toRelativeMs(System.nanoTime()), IChatComponent.Serializer.componentToJson(component), type
            );
            writer.write(spool -> spool.appendChat(event));
        }

        void captureTick(GameSnapshot snapshot) {
            long nowNanos = System.nanoTime();
            captureVisiblePlayers(nowNanos);
            captureLocalPlayer(nowNanos);
            flushBatch();
            captureScoreboard(snapshot, nowNanos);
            metadata.setEndedAt(System.currentTimeMillis());
            metadata.setDurationMs(Math.max(metadata.getDurationMs(), toRelativeMs(nowNanos)));
        }

        void observeInboundPacket(Packet<?> packet) {
            if (packet instanceof S0CPacketSpawnPlayer) {
                int id = ((S0CPacketSpawnPlayer) packet).getEntityID();
                if (mc.thePlayer == null || id != mc.thePlayer.getEntityId()) knownRemotePlayers.add(id);
            } else if (packet instanceof S13PacketDestroyEntities) {
                int[] ids = ((S13PacketDestroyEntities) packet).getEntityIDs();
                if (ids != null) for (int id : ids) knownRemotePlayers.remove(id);
            }
        }

        void observeOutboundPacket(long capturedNanos, Packet<?> packet) {
            EntityPlayerSP player = mc.thePlayer;
            if (player == null || mc.getNetHandler() == null) return;
            try {
                localRecorder.observeOutboundPacket(
                    packet, player, mc.getNetHandler().getPlayerInfo(player.getUniqueID()),
                    frame -> addPacket(capturedNanos, frame)
                );
            } catch (Exception ignored) {}
        }

        private void captureLocalPlayer(long capturedNanos) {
            EntityPlayerSP player = mc.thePlayer;
            if (player == null || mc.getNetHandler() == null) return;
            try {
                localRecorder.capture(
                    player, mc.getNetHandler().getPlayerInfo(player.getUniqueID()),
                    frame -> addPacket(capturedNanos, frame)
                );
            } catch (Exception ignored) {}
        }

        private void captureScoreboard(GameSnapshot snapshot, long nowNanos) {
            String title = snapshot == null ? "" : snapshot.getScoreboardTitle();
            List<String> lines = snapshot == null ? Collections.emptyList() : snapshot.getScoreboardLines();
            if (safe(title).equals(safe(lastBoardTitle)) && lines.equals(lastBoardLines)) return;
            List<String> copy = new ArrayList<>(lines);
            ReplayData.ScoreboardFrame frame = new ReplayData.ScoreboardFrame(toRelativeMs(nowNanos), title, copy);
            writer.write(spool -> spool.appendScoreboard(frame));
            lastBoardTitle = title;
            lastBoardLines = copy;
        }

        private void captureVisiblePlayers(long capturedNanos) {
            if (mc.theWorld == null || mc.thePlayer == null || mc.getNetHandler() == null) return;
            for (Object obj : mc.theWorld.playerEntities) {
                if (!(obj instanceof EntityPlayer) || obj == mc.thePlayer) continue;
                EntityPlayer p = (EntityPlayer) obj;
                int entityId = p.getEntityId();
                if (knownRemotePlayers.contains(entityId)) continue;
                if (p.getGameProfile() == null || p.getGameProfile().getId() == null
                    || p.getGameProfile().getName() == null || p.getGameProfile().getName().trim().isEmpty()) {
                    continue;
                }
                if (mc.getNetHandler().getPlayerInfo(p.getUniqueID()) == null) continue;
                try {
                    addPacket(capturedNanos, ReplayPacketCodec.encode(0, new S0CPacketSpawnPlayer(p)));
                    knownRemotePlayers.add(entityId);
                } catch (Exception ignored) {}
            }
        }

        private int toRelativeMs(long nowNanos) {
            return (int) Math.max(0L, (nowNanos - baseNanos) / 1_000_000L);
        }

        ReplayData.Metadata finalizeMetadata() {
            metadata.setEndedAt(Math.max(metadata.getEndedAt(), System.currentTimeMillis()));
            return metadata;
        }

        void discard() {
            packetBatch.clear();
            writer.finish((spool, failure) -> {});
        }
    }
}
