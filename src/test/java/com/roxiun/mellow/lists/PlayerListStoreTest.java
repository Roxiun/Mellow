package com.roxiun.mellow.lists;

import static org.junit.Assert.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class PlayerListStoreTest {

    @Rule
    public TemporaryFolder directory = new TemporaryFolder();

    @Test
    public void savedEntriesAndRemovalSurviveReload() {
        PlayerListStore store = new PlayerListStore(directory.getRoot(), "blacklist", "blacklist");
        UUID uuid = UUID.randomUUID();
        assertTrue(store.add(uuid, "OldName", "sniper"));
        assertFalse(store.add(uuid, "OldName", "duplicate"));

        PlayerListStore reloaded = new PlayerListStore(directory.getRoot(), "blacklist", "blacklist");
        assertTrue(reloaded.contains(uuid));
        assertEquals("sniper", reloaded.get(uuid).getReason());
        assertEquals(uuid, reloaded.findByName("oldNAME"));

        assertTrue(reloaded.remove(reloaded.findByName("OldName")));
        assertFalse(reloaded.remove(uuid));
        assertFalse(new PlayerListStore(directory.getRoot(), "blacklist", "blacklist").contains(uuid));
    }

    @Test
    public void duplicateNamesRequireUuidAndLeaveEntriesIntact() {
        PlayerListStore store = new PlayerListStore(directory.getRoot(), "blacklist", "blacklist");
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        store.add(first, "OldName", "first");
        store.add(second, "oldname", "second");
        try {
            store.findByName("OLDNAME");
            fail("Expected ambiguous name to throw");
        } catch (IllegalArgumentException expected) {
            assertEquals(2, store.entries().size());
        }
        assertTrue(store.remove(first));
        assertTrue(store.contains(second));
    }

    @Test
    public void importsExternalUuidFileWithoutOverwritingExistingReasons() throws Exception {
        PlayerListStore store = new PlayerListStore(directory.getRoot(), "blacklist", "blacklist");
        UUID existing = UUID.randomUUID();
        UUID imported = UUID.randomUUID();
        store.add(existing, "KnownPlayer", "real reason");

        File external = directory.newFile("external.txt");
        Files.write(
            external.toPath(),
            ("# comment\n" + existing + "\nnot-a-uuid\n" + imported.toString().replace("-", "") + "\n")
                .getBytes(StandardCharsets.UTF_8)
        );

        assertEquals(1, store.importExternalFile(external));
        assertEquals("real reason", store.get(existing).getReason());
        assertEquals(PlayerListEntry.EXTERNAL_IMPORT_REASON, store.get(imported).getReason());
        assertEquals("", PlayerListEntry.cleanDisplayReason(store.get(imported).getReason()));
    }

    @Test
    public void recoversGracefullyFromCorruptJsonAndImportsTxtFallback() throws Exception {
        UUID txtUuid = UUID.randomUUID();
        Files.write(
            new File(directory.getRoot(), "annoylist.json").toPath(),
            "{not valid json".getBytes(StandardCharsets.UTF_8)
        );
        Files.write(
            new File(directory.getRoot(), "annoylist.txt").toPath(),
            (txtUuid + "\n").getBytes(StandardCharsets.UTF_8)
        );

        PlayerListStore store = new PlayerListStore(directory.getRoot(), "annoylist", "annoy list");
        assertTrue(store.contains(txtUuid));
        assertEquals(PlayerListEntry.TXT_IMPORT_REASON, store.get(txtUuid).getReason());
    }
}
