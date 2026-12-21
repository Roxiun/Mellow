package com.roxiun.mellow.feature.replay;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Disk-backed temporary spool for streaming replay captures without holding match packets in RAM. */
final class ReplayRecordingSpool implements Closeable {

    static final class IndexEntry {
        final int timestampMs;
        final int packetIndex;

        IndexEntry(int timestampMs, int packetIndex) {
            this.timestampMs = timestampMs;
            this.packetIndex = packetIndex;
        }
    }

    private final File directory;
    private final File packetsFile;
    private final File chatsFile;
    private final File scoreboardsFile;
    private final File localSnapshotsFile;
    private final List<String> packetTypes = new ArrayList<>();
    private final Map<String, Integer> packetTypeIds = new LinkedHashMap<>();
    private final List<IndexEntry> indexEntries = new ArrayList<>();
    private final DataOutputStream packetsOut;
    private final DataOutputStream chatsOut;
    private final DataOutputStream scoreboardsOut;
    private final DataOutputStream localSnapshotsOut;

    private int packetCount;
    private int chatCount;
    private int scoreboardCount;
    private int localSnapshotCount;
    private int nextSecondMark;
    private boolean closed;

    ReplayRecordingSpool(File replayRoot) throws IOException {
        File tempRoot = new File(replayRoot, ".tmp");
        if (!tempRoot.exists()) {
            tempRoot.mkdirs();
        }
        this.directory = Files.createTempDirectory(tempRoot.toPath(), "recording-").toFile();
        this.packetsFile = new File(directory, "packets.tmp");
        this.chatsFile = new File(directory, "chats.tmp");
        this.scoreboardsFile = new File(directory, "scoreboards.tmp");
        this.localSnapshotsFile = new File(directory, "locals.tmp");
        this.packetsOut = openOutput(packetsFile);
        this.chatsOut = openOutput(chatsFile);
        this.scoreboardsOut = openOutput(scoreboardsFile);
        this.localSnapshotsOut = openOutput(localSnapshotsFile);
    }

    void appendPacket(ReplayData.PacketFrame frame) throws IOException {
        ensureOpen();
        int timestamp = frame == null ? 0 : frame.getTimestampMs();
        while (timestamp >= nextSecondMark) {
            indexEntries.add(new IndexEntry(nextSecondMark, packetCount));
            nextSecondMark += 1000;
        }
        int typeId = ensurePacketTypeId(frame == null ? "" : frame.getClassName());
        packetsOut.writeInt(timestamp);
        packetsOut.writeInt(typeId);
        byte[] payload = frame == null || frame.getPayload() == null ? new byte[0] : frame.getPayload();
        packetsOut.writeInt(payload.length);
        packetsOut.write(payload);
        packetCount++;
    }

    void appendChat(ReplayData.ChatEvent event) throws IOException {
        ensureOpen();
        chatsOut.writeInt(event == null ? 0 : event.getTimestampMs());
        writeString(chatsOut, event == null ? "" : event.getComponentJson());
        chatsOut.writeByte(event == null ? 0 : (event.getType() & 0xFF));
        chatCount++;
    }

    void appendScoreboard(ReplayData.ScoreboardFrame frame) throws IOException {
        ensureOpen();
        scoreboardsOut.writeInt(frame == null ? 0 : frame.getTimestampMs());
        writeString(scoreboardsOut, frame == null ? "" : frame.getTitle());
        List<String> lines = frame == null ? Collections.emptyList() : frame.getLines();
        scoreboardsOut.writeInt(lines.size());
        for (String line : lines) {
            writeString(scoreboardsOut, line);
        }
        scoreboardCount++;
    }

    void appendLocalSnapshot(ReplayData.LocalPlayerSnapshot snapshot) throws IOException {
        ensureOpen();
        localSnapshotsOut.writeInt(snapshot == null ? 0 : snapshot.getTimestampMs());
        localSnapshotsOut.writeDouble(snapshot == null ? 0.0D : snapshot.getX());
        localSnapshotsOut.writeDouble(snapshot == null ? 0.0D : snapshot.getY());
        localSnapshotsOut.writeDouble(snapshot == null ? 0.0D : snapshot.getZ());
        localSnapshotsOut.writeFloat(snapshot == null ? 0.0F : snapshot.getYaw());
        localSnapshotsOut.writeFloat(snapshot == null ? 0.0F : snapshot.getPitch());
        localSnapshotsOut.writeBoolean(snapshot != null && snapshot.isSneaking());
        localSnapshotsOut.writeBoolean(snapshot != null && snapshot.isSprinting());
        localSnapshotCount++;
    }

    int getPacketCount() { return packetCount; }
    int getChatCount() { return chatCount; }
    int getScoreboardCount() { return scoreboardCount; }
    int getLocalSnapshotCount() { return localSnapshotCount; }
    List<String> getPacketTypes() { return Collections.unmodifiableList(packetTypes); }
    List<IndexEntry> getIndexEntries() { return Collections.unmodifiableList(indexEntries); }

    DataInputStream openPacketsInput() throws IOException { finish(); return openInput(packetsFile); }
    DataInputStream openChatsInput() throws IOException { finish(); return openInput(chatsFile); }
    DataInputStream openScoreboardsInput() throws IOException { finish(); return openInput(scoreboardsFile); }
    DataInputStream openLocalSnapshotsInput() throws IOException { finish(); return openInput(localSnapshotsFile); }

    void finish() throws IOException {
        if (closed) return;
        IOException failure = null;
        failure = closeQuietly(packetsOut, failure);
        failure = closeQuietly(chatsOut, failure);
        failure = closeQuietly(scoreboardsOut, failure);
        failure = closeQuietly(localSnapshotsOut, failure);
        closed = true;
        if (failure != null) throw failure;
    }

    void discard() {
        try { finish(); } catch (IOException ignored) {}
        ReplayIo.deleteRecursively(directory);
    }

    @Override
    public void close() throws IOException {
        finish();
    }

    private int ensurePacketTypeId(String className) {
        String safe = className == null ? "" : className;
        Integer existing = packetTypeIds.get(safe);
        if (existing != null) return existing;
        int id = packetTypes.size();
        packetTypeIds.put(safe, id);
        packetTypes.add(safe);
        return id;
    }

    private void ensureOpen() throws IOException {
        if (closed) throw new IOException("Replay recording spool is already closed.");
    }

    private static DataOutputStream openOutput(File file) throws IOException {
        return new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file), 16_384));
    }

    private static DataInputStream openInput(File file) throws IOException {
        return new DataInputStream(new BufferedInputStream(new FileInputStream(file), 16_384));
    }

    private static IOException closeQuietly(Closeable c, IOException existing) {
        try {
            c.close();
            return existing;
        } catch (IOException e) {
            return existing == null ? e : existing;
        }
    }

    private static void writeString(DataOutputStream out, String value) throws IOException {
        byte[] bytes = (value == null ? "" : value).getBytes(StandardCharsets.UTF_8);
        out.writeInt(bytes.length);
        out.write(bytes);
    }
}
