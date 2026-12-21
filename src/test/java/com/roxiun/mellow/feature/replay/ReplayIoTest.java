package com.roxiun.mellow.feature.replay;

import static org.junit.Assert.*;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class ReplayIoTest {

    private static final byte[] XZ_HEADER = { (byte) 0xFD, '7', 'z', 'X', 'Z', 0x00 };

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void spooledSaveAndLoadRoundTripsV2ReplayWithMultiSecondGaps() throws Exception {
        File root = tempFolder.newFolder("replays");
        ReplayIo io = new ReplayIo();
        ReplayData.Metadata metadata = buildMetadata("Picnic", 1_772_818_863_383L);
        File directory = io.createReplayDirectory(root, metadata);

        List<ReplayData.PacketFrame> packets = Arrays.asList(
            new ReplayData.PacketFrame(0, "net.minecraft.network.play.server.S21PacketChunkData", repeated(1024, 0x11)),
            new ReplayData.PacketFrame(50, "net.minecraft.network.play.server.S21PacketChunkData", repeated(1024, 0x11)),
            new ReplayData.PacketFrame(3_250, "net.minecraft.network.play.server.S14PacketEntity$S17PacketEntityLookMove", repeated(128, 0x22))
        );
        try (ReplayRecordingSpool spool = io.createRecordingSpool(root)) {
            for (ReplayData.PacketFrame frame : packets) spool.appendPacket(frame);
            spool.appendChat(new ReplayData.ChatEvent(75, "{\"text\":\"hi\"}", (byte) 0));
            spool.appendScoreboard(new ReplayData.ScoreboardFrame(100, "Bed Wars", Arrays.asList("R Red", "B Blue")));
            spool.appendLocalSnapshot(new ReplayData.LocalPlayerSnapshot(0, 1.5D, 64.0D, 1.5D, 90.0F, 10.0F, false, true));
            spool.appendLocalSnapshot(new ReplayData.LocalPlayerSnapshot(150, 2.5D, 64.0D, 1.5D, 95.0F, 12.0F, true, true));

            io.saveReplay(directory, metadata, spool);
            assertEquals(4, spool.getIndexEntries().size()); // 0ms, 1000ms, 2000ms, 3000ms marks
            spool.discard();
        }

        assertStartsWithXzHeader(new File(directory, "packets.bin"));
        assertStartsWithXzHeader(new File(directory, "events.bin"));
        assertTrue(new File(directory, "index.bin").isFile());

        ReplayData.LoadedReplay loaded = io.loadReplay(directory);
        assertEquals(2, loaded.getMetadata().getFormatVersion());
        assertEquals("Picnic", loaded.getMetadata().getMap());
        assertEquals(Integer.valueOf(77), loaded.getMetadata().getRecordedPlayerEntityId());
        assertEquals(3, loaded.getPackets().size());
        assertEquals(3_250, loaded.getPackets().get(2).getTimestampMs());
        assertArrayEquals(packets.get(2).getPayload(), loaded.getPackets().get(2).getPayload());
        assertEquals("{\"text\":\"hi\"}", loaded.getChats().get(0).getComponentJson());
        assertEquals(Arrays.asList("R Red", "B Blue"), loaded.getScoreboards().get(0).getLines());
        assertEquals(2, loaded.getLocalSnapshots().size());
        assertTrue(loaded.getLocalSnapshots().get(1).isSneaking());
    }

    @Test
    public void pruneOldestRetainsNewestReplays() throws Exception {
        File root = tempFolder.newFolder("prune");
        ReplayIo io = new ReplayIo();
        for (int i = 1; i <= 3; i++) {
            ReplayData.Metadata meta = buildMetadata("Map" + i, i * 10_000L);
            File dir = io.createReplayDirectory(root, meta);
            try (ReplayRecordingSpool spool = io.createRecordingSpool(root)) {
                spool.appendPacket(new ReplayData.PacketFrame(0, "p", new byte[] { 1 }));
                io.saveReplay(dir, meta, spool);
                spool.discard();
            }
        }
        io.pruneOldest(root, 2);
        List<ReplayData.CatalogEntry> remaining = io.listReplays(root);
        assertEquals(2, remaining.size());
        assertEquals("Map3", remaining.get(0).getMetadata().getMap());
        assertEquals("Map2", remaining.get(1).getMetadata().getMap());
    }

    @Test
    public void loadReplayRejectsLegacyAndCorruptStreams() throws Exception {
        ReplayIo io = new ReplayIo();
        File legacyDir = tempFolder.newFolder("legacy");
        Files.write(
            new File(legacyDir, "meta.json").toPath(),
            "{\"replayId\":\"legacy\",\"formatVersion\":1}".getBytes(StandardCharsets.UTF_8)
        );
        try {
            io.loadReplay(legacyDir);
            fail("Expected legacy replay load to fail");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("no longer supported"));
        }

        File corruptDir = tempFolder.newFolder("corrupt");
        Files.write(
            new File(corruptDir, "meta.json").toPath(),
            "{\"replayId\":\"corrupt\",\"formatVersion\":2}".getBytes(StandardCharsets.UTF_8)
        );
        Files.write(new File(corruptDir, "packets.bin").toPath(), "not-compressed".getBytes(StandardCharsets.UTF_8));
        assertThrows(IOException.class, () -> io.loadReplay(corruptDir));
    }

    @Test
    public void loadReplaySupportsGzipV2Streams() throws Exception {
        File directory = tempFolder.newFolder("gzip-v2");
        for (String name : Arrays.asList("meta.json", "packets.bin", "events.bin")) {
            try (InputStream fixture = ReplayIoTest.class.getResourceAsStream("/replay/gzip-v2/" + name)) {
                assertNotNull("Missing replay fixture: " + name, fixture);
                Files.copy(fixture, new File(directory, name).toPath());
            }
        }
        ReplayData.LoadedReplay loaded = new ReplayIo().loadReplay(directory);
        assertEquals(1, loaded.getPackets().size());
        assertEquals("net.minecraft.network.play.server.S14PacketEntity$S17PacketEntityLookMove", loaded.getPackets().get(0).getClassName());
        assertEquals(50, loaded.getPackets().get(0).getTimestampMs());
        assertArrayEquals(repeated(16, 0x33), loaded.getPackets().get(0).getPayload());
        assertEquals("{\"text\":\"gzip\"}", loaded.getChats().get(0).getComponentJson());
        assertEquals(Collections.singletonList("Line"), loaded.getScoreboards().get(0).getLines());
        assertEquals(64.0D, loaded.getLocalSnapshots().get(0).getY(), 0.0D);
    }

    private static byte[] repeated(int length, int value) {
        byte[] bytes = new byte[length];
        Arrays.fill(bytes, (byte) value);
        return bytes;
    }

    private static ReplayData.Metadata buildMetadata(String map, long startedAt) {
        ReplayData.Metadata meta = new ReplayData.Metadata();
        meta.setMap(map);
        meta.setMode("BEDWARS_TWO_FOUR");
        meta.setServerName("mini74CS");
        meta.setGameType("bedwars");
        meta.setStartedAt(startedAt);
        meta.setEndedAt(startedAt + 98_776L);
        meta.setDurationMs(98_776);
        meta.setViewerName("Roxiun");
        meta.setRecordedPlayerEntityId(77);
        meta.setRecordedPlayerUuid(UUID.fromString("11111111-2222-3333-4444-555555555555"));
        meta.setRecordedPlayerName("Recorder");
        return meta;
    }

    private static void assertStartsWithXzHeader(File file) throws IOException {
        byte[] bytes = Files.readAllBytes(file.toPath());
        assertTrue(bytes.length >= XZ_HEADER.length);
        for (int i = 0; i < XZ_HEADER.length; i++) {
            assertEquals(XZ_HEADER[i], bytes[i]);
        }
    }
}
