package com.roxiun.mellow.feature.replay;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import org.tukaani.xz.LZMA2Options;
import org.tukaani.xz.XZInputStream;
import org.tukaani.xz.XZOutputStream;

/** Persists and loads format v2 replays (XZ-compressed streams with legacy GZIP v2 read support). */
public final class ReplayIo {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String META_FILE = "meta.json";
    private static final String PACKETS_FILE = "packets.bin";
    private static final String EVENTS_FILE = "events.bin";
    private static final String INDEX_FILE = "index.bin";
    private static final int FORMAT_VERSION_V2 = 2;
    private static final int PACKETS_MAGIC = 0x4D52504B; // MRPK
    private static final int EVENTS_MAGIC = 0x4D524556; // MREV
    private static final byte EVENT_CHAT = 1;
    private static final byte EVENT_SCOREBOARD = 2;
    private static final byte EVENT_LOCAL_PLAYER = 3;
    private static final int XZ_COMPRESSION_PRESET = 4;
    private static final byte[] XZ_HEADER = { (byte) 0xFD, '7', 'z', 'X', 'Z', 0x00 };
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");
    private static final Pattern EDGE_DASH = Pattern.compile("(^-|-$)");

    public File getReplayRoot(File mcDataDir) {
        File root = new File(mcDataDir, "mellow-replays");
        if (!root.exists()) {
            root.mkdirs();
        }
        return root;
    }

    public ReplayRecordingSpool createRecordingSpool(File mcDataDir) throws IOException {
        return new ReplayRecordingSpool(getReplayRoot(mcDataDir));
    }

    public File createReplayDirectory(File mcDataDir, ReplayData.Metadata metadata) {
        File root = getReplayRoot(mcDataDir);
        String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT)
            .format(new Date(metadata.getStartedAt()));
        String suffix = sanitize(metadata.getMap());
        String baseId = stamp + "_" + (suffix.isEmpty() ? "bedwars" : suffix);
        File directory = new File(root, baseId);
        int counter = 2;
        while (directory.exists()) {
            directory = new File(root, baseId + "_" + counter++);
        }
        directory.mkdirs();
        metadata.setReplayId(directory.getName());
        return directory;
    }

    public void saveReplay(File directory, ReplayData.Metadata metadata, ReplayRecordingSpool spool) throws IOException {
        spool.finish();
        metadata.setFormatVersion(FORMAT_VERSION_V2);
        metadata.setPacketCount(spool.getPacketCount());
        writeMetadata(new File(directory, META_FILE), metadata);
        writePackets(new File(directory, PACKETS_FILE), spool);
        writeEvents(new File(directory, EVENTS_FILE), spool);
        writeIndex(new File(directory, INDEX_FILE), spool.getIndexEntries());
    }

    public ReplayData.LoadedReplay loadReplay(File directory) throws IOException {
        ReplayData.Metadata metadata = readMetadata(new File(directory, META_FILE));
        if (metadata == null || metadata.getFormatVersion() != FORMAT_VERSION_V2) {
            int version = metadata == null ? 0 : metadata.getFormatVersion();
            throw new IOException("Replay format v" + version + " is no longer supported. Please record a new replay.");
        }
        List<ReplayData.PacketFrame> packets = readPackets(new File(directory, PACKETS_FILE));
        List<ReplayData.ChatEvent> chats = new ArrayList<>();
        List<ReplayData.ScoreboardFrame> scoreboards = new ArrayList<>();
        List<ReplayData.LocalPlayerSnapshot> localSnapshots = new ArrayList<>();
        readEvents(new File(directory, EVENTS_FILE), chats, scoreboards, localSnapshots);
        chats.sort(Comparator.comparingInt(ReplayData.ChatEvent::getTimestampMs));
        scoreboards.sort(Comparator.comparingInt(ReplayData.ScoreboardFrame::getTimestampMs));
        localSnapshots.sort(Comparator.comparingInt(ReplayData.LocalPlayerSnapshot::getTimestampMs));
        return new ReplayData.LoadedReplay(directory, metadata, packets, chats, scoreboards, localSnapshots);
    }

    public List<ReplayData.CatalogEntry> listReplays(File mcDataDir) {
        File root = getReplayRoot(mcDataDir);
        File[] directories = root.listFiles();
        if (directories == null || directories.length == 0) {
            return Collections.emptyList();
        }
        Arrays.sort(directories);
        List<ReplayData.CatalogEntry> entries = new ArrayList<>();
        for (File directory : directories) {
            if (!directory.isDirectory()) continue;
            File metaFile = new File(directory, META_FILE);
            if (!metaFile.isFile()) continue;
            try {
                ReplayData.Metadata meta = readMetadata(metaFile);
                if (meta != null) {
                    entries.add(new ReplayData.CatalogEntry(directory, meta));
                }
            } catch (Exception ignored) {}
        }
        entries.sort((a, b) -> Long.compare(b.getMetadata().getStartedAt(), a.getMetadata().getStartedAt()));
        return entries;
    }

    public boolean deleteReplay(File directory) {
        return directory != null && directory.exists() && deleteRecursively(directory);
    }

    public void pruneOldest(File mcDataDir, int maxStoredReplays) {
        if (maxStoredReplays <= 0) return;
        List<ReplayData.CatalogEntry> entries = listReplays(mcDataDir);
        for (int i = maxStoredReplays; i < entries.size(); i++) {
            deleteReplay(entries.get(i).getDirectory());
        }
    }

    static boolean deleteRecursively(File file) {
        if (file == null || !file.exists()) return true;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (!deleteRecursively(child)) return false;
                }
            }
        }
        return file.delete();
    }

    private static void writeMetadata(File file, ReplayData.Metadata metadata) throws IOException {
        try (BufferedWriter writer = new BufferedWriter(
            new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8)
        )) {
            GSON.toJson(metadata, writer);
        }
    }

    private static ReplayData.Metadata readMetadata(File file) throws IOException {
        try (BufferedReader reader = new BufferedReader(
            new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)
        )) {
            return GSON.fromJson(reader, ReplayData.Metadata.class);
        }
    }

    private static void writePackets(File file, ReplayRecordingSpool spool) throws IOException {
        List<String> packetTypes = spool.getPacketTypes();
        try (DataOutputStream out = openCompressedOutput(file); DataInputStream in = spool.openPacketsInput()) {
            out.writeInt(PACKETS_MAGIC);
            out.writeInt(FORMAT_VERSION_V2);
            writeVarInt(out, packetTypes.size());
            for (String className : packetTypes) {
                writeString(out, className);
            }
            int count = spool.getPacketCount();
            writeVarInt(out, count);
            int prevTs = 0;
            byte[] copyBuf = new byte[4096];
            for (int i = 0; i < count; i++) {
                int ts = in.readInt();
                int typeId = in.readInt();
                int len = in.readInt();
                writeVarInt(out, ts - prevTs);
                prevTs = ts;
                writeVarInt(out, typeId);
                writeVarInt(out, len);
                if (len > copyBuf.length) {
                    copyBuf = new byte[len];
                }
                in.readFully(copyBuf, 0, len);
                out.write(copyBuf, 0, len);
            }
        }
    }

    private static List<ReplayData.PacketFrame> readPackets(File file) throws IOException {
        if (!file.isFile()) return new ArrayList<>();
        try (DataInputStream in = openCompressedInput(file)) {
            if (in.readInt() != PACKETS_MAGIC || in.readInt() != FORMAT_VERSION_V2) {
                throw new IOException("Invalid replay packet stream.");
            }
            int typeCount = readVarInt(in);
            List<String> types = new ArrayList<>(typeCount);
            for (int i = 0; i < typeCount; i++) {
                types.add(readString(in));
            }
            int size = readVarInt(in);
            List<ReplayData.PacketFrame> packets = new ArrayList<>(size);
            int ts = 0;
            for (int i = 0; i < size; i++) {
                ts += readVarInt(in);
                int typeId = readVarInt(in);
                if (typeId < 0 || typeId >= types.size()) {
                    throw new IOException("Invalid replay packet type id: " + typeId);
                }
                int len = readVarInt(in);
                byte[] payload = new byte[len];
                in.readFully(payload);
                packets.add(new ReplayData.PacketFrame(ts, types.get(typeId), payload));
            }
            return packets;
        }
    }

    private static void writeEvents(File file, ReplayRecordingSpool spool) throws IOException {
        try (
            DataOutputStream out = openCompressedOutput(file);
            DataInputStream chatsIn = spool.openChatsInput();
            DataInputStream boardsIn = spool.openScoreboardsInput();
            DataInputStream localsIn = spool.openLocalSnapshotsInput()
        ) {
            out.writeInt(EVENTS_MAGIC);
            out.writeInt(FORMAT_VERSION_V2);

            writeVarInt(out, spool.getChatCount());
            int prevTs = 0;
            for (int i = 0; i < spool.getChatCount(); i++) {
                int ts = chatsIn.readInt();
                out.writeByte(EVENT_CHAT);
                writeVarInt(out, ts - prevTs);
                prevTs = ts;
                writeString(out, readSpoolString(chatsIn));
                out.writeByte(chatsIn.readUnsignedByte());
            }

            writeVarInt(out, spool.getScoreboardCount());
            prevTs = 0;
            for (int i = 0; i < spool.getScoreboardCount(); i++) {
                int ts = boardsIn.readInt();
                out.writeByte(EVENT_SCOREBOARD);
                writeVarInt(out, ts - prevTs);
                prevTs = ts;
                writeString(out, readSpoolString(boardsIn));
                int lineCount = boardsIn.readInt();
                writeVarInt(out, lineCount);
                for (int j = 0; j < lineCount; j++) {
                    writeString(out, readSpoolString(boardsIn));
                }
            }

            writeVarInt(out, spool.getLocalSnapshotCount());
            prevTs = 0;
            for (int i = 0; i < spool.getLocalSnapshotCount(); i++) {
                int ts = localsIn.readInt();
                out.writeByte(EVENT_LOCAL_PLAYER);
                writeVarInt(out, ts - prevTs);
                prevTs = ts;
                out.writeDouble(localsIn.readDouble());
                out.writeDouble(localsIn.readDouble());
                out.writeDouble(localsIn.readDouble());
                out.writeFloat(localsIn.readFloat());
                out.writeFloat(localsIn.readFloat());
                out.writeBoolean(localsIn.readBoolean());
                out.writeBoolean(localsIn.readBoolean());
            }
        }
    }

    private static void readEvents(
        File file,
        List<ReplayData.ChatEvent> chats,
        List<ReplayData.ScoreboardFrame> scoreboards,
        List<ReplayData.LocalPlayerSnapshot> localSnapshots
    ) throws IOException {
        if (!file.isFile()) return;
        try (DataInputStream in = openCompressedInput(file)) {
            if (in.readInt() != EVENTS_MAGIC || in.readInt() != FORMAT_VERSION_V2) {
                throw new IOException("Invalid replay event stream.");
            }
            int chatCount = readVarInt(in);
            int ts = 0;
            for (int i = 0; i < chatCount; i++) {
                expectEventType(in, EVENT_CHAT);
                ts += readVarInt(in);
                chats.add(new ReplayData.ChatEvent(ts, readString(in), (byte) in.readUnsignedByte()));
            }

            int boardCount = readVarInt(in);
            ts = 0;
            for (int i = 0; i < boardCount; i++) {
                expectEventType(in, EVENT_SCOREBOARD);
                ts += readVarInt(in);
                String title = readString(in);
                int lineCount = readVarInt(in);
                List<String> lines = new ArrayList<>(lineCount);
                for (int j = 0; j < lineCount; j++) {
                    lines.add(readString(in));
                }
                scoreboards.add(new ReplayData.ScoreboardFrame(ts, title, lines));
            }

            int localCount = readVarInt(in);
            ts = 0;
            for (int i = 0; i < localCount; i++) {
                expectEventType(in, EVENT_LOCAL_PLAYER);
                ts += readVarInt(in);
                localSnapshots.add(new ReplayData.LocalPlayerSnapshot(
                    ts, in.readDouble(), in.readDouble(), in.readDouble(),
                    in.readFloat(), in.readFloat(), in.readBoolean(), in.readBoolean()
                ));
            }
        }
    }

    private static void writeIndex(File file, List<ReplayRecordingSpool.IndexEntry> entries) throws IOException {
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(file)))) {
            out.writeInt(entries.size());
            for (ReplayRecordingSpool.IndexEntry entry : entries) {
                out.writeInt(entry.timestampMs);
                out.writeInt(entry.packetIndex);
            }
        }
    }

    private static void expectEventType(DataInputStream in, byte expected) throws IOException {
        byte actual = in.readByte();
        if (actual != expected) {
            throw new IOException("Invalid replay event type: " + actual);
        }
    }

    private static DataOutputStream openCompressedOutput(File file) throws IOException {
        return new DataOutputStream(
            new BufferedOutputStream(
                new XZOutputStream(new BufferedOutputStream(new FileOutputStream(file), 16_384), new LZMA2Options(XZ_COMPRESSION_PRESET)),
                16_384
            )
        );
    }

    private static DataInputStream openCompressedInput(File file) throws IOException {
        BufferedInputStream raw = new BufferedInputStream(new FileInputStream(file), 16_384);
        raw.mark(XZ_HEADER.length);
        byte[] header = new byte[XZ_HEADER.length];
        int read = raw.read(header);
        raw.reset();
        boolean isXz = read == XZ_HEADER.length && Arrays.equals(header, XZ_HEADER);
        InputStream decompressed = isXz ? new XZInputStream(raw) : new GZIPInputStream(raw, 16_384);
        return new DataInputStream(new BufferedInputStream(decompressed, 16_384));
    }

    private static void writeString(DataOutputStream out, String value) throws IOException {
        byte[] bytes = (value == null ? "" : value).getBytes(StandardCharsets.UTF_8);
        writeVarInt(out, bytes.length);
        out.write(bytes);
    }

    private static String readString(DataInputStream in) throws IOException {
        int len = readVarInt(in);
        byte[] bytes = new byte[len];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static String readSpoolString(DataInputStream in) throws IOException {
        int len = in.readInt();
        byte[] bytes = new byte[len];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static void writeVarInt(DataOutputStream out, int value) throws IOException {
        int current = value;
        while ((current & ~0x7F) != 0) {
            out.writeByte((current & 0x7F) | 0x80);
            current >>>= 7;
        }
        out.writeByte(current);
    }

    private static int readVarInt(DataInputStream in) throws IOException {
        int value = 0;
        int shift = 0;
        while (shift < 32) {
            int b = in.read();
            if (b == -1) throw new EOFException("Unexpected end of replay stream.");
            value |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return value;
            shift += 7;
        }
        throw new IOException("Replay varint is too large.");
    }

    private static String sanitize(String input) {
        if (input == null) return "";
        String slug = NON_ALNUM.matcher(input.toLowerCase(Locale.ROOT)).replaceAll("-");
        return EDGE_DASH.matcher(slug).replaceAll("");
    }
}
