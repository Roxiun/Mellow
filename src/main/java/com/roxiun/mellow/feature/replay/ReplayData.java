package com.roxiun.mellow.feature.replay;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Replay domain models serialized in v2 replay directories (meta.json field names are persisted). */
public final class ReplayData {

    private ReplayData() {}

    public static final class Metadata {
        // Serialized directly to meta.json — keep field names stable for format compatibility.
        private String replayId;
        private String map;
        private String mode;
        private String serverName;
        private String gameType;
        private long startedAt;
        private long endedAt;
        private int durationMs;
        private int packetCount;
        private UUID viewerUuid;
        private String viewerName;
        private Integer recordedPlayerEntityId;
        private UUID recordedPlayerUuid;
        private String recordedPlayerName;
        private int formatVersion = 1;

        public String getReplayId() { return replayId; }
        public void setReplayId(String replayId) { this.replayId = replayId; }
        public String getMap() { return map == null ? "" : map; }
        public void setMap(String map) { this.map = map; }
        public String getMode() { return mode == null ? "" : mode; }
        public void setMode(String mode) { this.mode = mode; }
        public String getServerName() { return serverName == null ? "" : serverName; }
        public void setServerName(String serverName) { this.serverName = serverName; }
        public String getGameType() { return gameType == null ? "" : gameType; }
        public void setGameType(String gameType) { this.gameType = gameType; }
        public long getStartedAt() { return startedAt; }
        public void setStartedAt(long startedAt) { this.startedAt = startedAt; }
        public long getEndedAt() { return endedAt; }
        public void setEndedAt(long endedAt) { this.endedAt = endedAt; }
        public int getDurationMs() { return durationMs; }
        public void setDurationMs(int durationMs) { this.durationMs = durationMs; }
        public int getPacketCount() { return packetCount; }
        public void setPacketCount(int packetCount) { this.packetCount = packetCount; }
        public UUID getViewerUuid() { return viewerUuid; }
        public void setViewerUuid(UUID viewerUuid) { this.viewerUuid = viewerUuid; }
        public String getViewerName() { return viewerName == null ? "" : viewerName; }
        public void setViewerName(String viewerName) { this.viewerName = viewerName; }
        public Integer getRecordedPlayerEntityId() { return recordedPlayerEntityId; }
        public void setRecordedPlayerEntityId(Integer id) { this.recordedPlayerEntityId = id; }
        public UUID getRecordedPlayerUuid() { return recordedPlayerUuid; }
        public void setRecordedPlayerUuid(UUID uuid) { this.recordedPlayerUuid = uuid; }
        public String getRecordedPlayerName() { return recordedPlayerName == null ? "" : recordedPlayerName; }
        public void setRecordedPlayerName(String name) { this.recordedPlayerName = name; }
        public int getFormatVersion() { return formatVersion; }
        public void setFormatVersion(int formatVersion) { this.formatVersion = formatVersion; }
    }

    public static final class CatalogEntry {
        private final File directory;
        private final Metadata metadata;

        public CatalogEntry(File directory, Metadata metadata) {
            this.directory = directory;
            this.metadata = metadata;
        }

        public File getDirectory() { return directory; }
        public Metadata getMetadata() { return metadata; }
    }

    public static final class PacketFrame {
        private final int timestampMs;
        private final String className;
        private final byte[] payload;

        public PacketFrame(int timestampMs, String className, byte[] payload) {
            this.timestampMs = timestampMs;
            this.className = className;
            this.payload = payload;
        }

        public int getTimestampMs() { return timestampMs; }
        public String getClassName() { return className; }
        public byte[] getPayload() { return payload; }
    }

    public static final class ChatEvent {
        private final int timestampMs;
        private final String componentJson;
        private final byte type;

        public ChatEvent(int timestampMs, String componentJson, byte type) {
            this.timestampMs = timestampMs;
            this.componentJson = componentJson;
            this.type = type;
        }

        public int getTimestampMs() { return timestampMs; }
        public String getComponentJson() { return componentJson; }
        public byte getType() { return type; }
    }

    public static final class ScoreboardFrame {
        private final int timestampMs;
        private final String title;
        private final List<String> lines;

        public ScoreboardFrame(int timestampMs, String title, List<String> lines) {
            this.timestampMs = timestampMs;
            this.title = title == null ? "" : title;
            this.lines = lines == null ? Collections.emptyList() : new ArrayList<>(lines);
        }

        public int getTimestampMs() { return timestampMs; }
        public String getTitle() { return title; }
        public List<String> getLines() { return lines; }
    }

    public static final class LocalPlayerSnapshot {
        private final int timestampMs;
        private final double x;
        private final double y;
        private final double z;
        private final float yaw;
        private final float pitch;
        private final boolean sneaking;
        private final boolean sprinting;

        public LocalPlayerSnapshot(
            int timestampMs,
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            boolean sneaking,
            boolean sprinting
        ) {
            this.timestampMs = timestampMs;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.sneaking = sneaking;
            this.sprinting = sprinting;
        }

        public int getTimestampMs() { return timestampMs; }
        public double getX() { return x; }
        public double getY() { return y; }
        public double getZ() { return z; }
        public float getYaw() { return yaw; }
        public float getPitch() { return pitch; }
        public boolean isSneaking() { return sneaking; }
        public boolean isSprinting() { return sprinting; }
    }

    public static final class LoadedReplay {
        private final File directory;
        private final Metadata metadata;
        private final List<PacketFrame> packets;
        private final List<ChatEvent> chats;
        private final List<ScoreboardFrame> scoreboards;
        private final List<LocalPlayerSnapshot> localSnapshots;

        public LoadedReplay(
            File directory,
            Metadata metadata,
            List<PacketFrame> packets,
            List<ChatEvent> chats,
            List<ScoreboardFrame> scoreboards,
            List<LocalPlayerSnapshot> localSnapshots
        ) {
            this.directory = directory;
            this.metadata = metadata;
            this.packets = packets;
            this.chats = chats;
            this.scoreboards = scoreboards;
            this.localSnapshots = localSnapshots;
        }

        public File getDirectory() { return directory; }
        public Metadata getMetadata() { return metadata; }
        public List<PacketFrame> getPackets() { return packets; }
        public List<ChatEvent> getChats() { return chats; }
        public List<ScoreboardFrame> getScoreboards() { return scoreboards; }
        public List<LocalPlayerSnapshot> getLocalSnapshots() { return localSnapshots; }
    }
}
