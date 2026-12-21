package com.roxiun.mellow.feature.replay;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.List;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.Test;

public class ReplayPlaybackSessionTest {

    @Test
    public void sortTeleportTargetsOrdersByTeamThenPlayerName() {
        List<ReplayPlaybackSession.TeleportTarget> sorted = ReplayPlaybackSession.sortTeleportTargets(
            Arrays.asList(
                new ReplayPlaybackSession.TeleportTarget("zoe", "§czoe", "red", "§cRed"),
                new ReplayPlaybackSession.TeleportTarget("bob", "§9bob", "blue", "§9Blue"),
                new ReplayPlaybackSession.TeleportTarget("amy", "§9amy", "blue", "§9Blue"),
                new ReplayPlaybackSession.TeleportTarget("solo", "solo", "\uFFFF", "§7Unassigned")
            )
        );
        assertEquals("amy", sorted.get(0).getName());
        assertEquals("bob", sorted.get(1).getName());
        assertEquals("zoe", sorted.get(2).getName());
        assertEquals("solo", sorted.get(3).getName());
    }

    @Test
    public void normalizeHypixelTeamNameCollapsesSplitBuckets() {
        assertEquals("Blue", ReplayPlaybackSession.normalizeHypixelTeamName("Blue0", "§9"));
        assertEquals("Green", ReplayPlaybackSession.normalizeHypixelTeamName("Green10", "§a"));
        assertEquals("Pink", ReplayPlaybackSession.normalizeHypixelTeamName("", "§d"));
    }

    @Test
    public void resolveSeekModeDistinguishesForwardRewindAndNoOp() {
        assertEquals(ReplayPlaybackSession.SeekMode.FORWARD, ReplayPlaybackSession.resolveSeekMode(15_000, 20_000));
        assertEquals(ReplayPlaybackSession.SeekMode.REBUILD, ReplayPlaybackSession.resolveSeekMode(20_000, 15_000));
        assertEquals(ReplayPlaybackSession.SeekMode.NONE, ReplayPlaybackSession.resolveSeekMode(20_000, 20_000));
    }

    @Test
    public void withSkullOwnerTagPreservesExistingDisplayData() {
        NBTTagCompound existing = new NBTTagCompound();
        NBTTagCompound display = new NBTTagCompound();
        display.setString("Name", "Replay Control");
        existing.setTag("display", display);

        NBTTagCompound merged = ReplayPlaybackSession.withSkullOwnerTag(
            existing, "http://textures.minecraft.net/texture/example"
        );
        assertEquals("Replay Control", merged.getCompoundTag("display").getString("Name"));
        assertTrue(merged.hasKey("SkullOwner"));
    }
}
