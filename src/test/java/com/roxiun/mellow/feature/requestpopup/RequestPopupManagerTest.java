package com.roxiun.mellow.feature.requestpopup;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;

public class RequestPopupManagerTest {

    private static RequestPopupManager.ConfigView allEnabled() {
        return new RequestPopupManager.ConfigView() {
            @Override public boolean popupsEnabled() { return true; }
            @Override public boolean friendEnabled() { return true; }
            @Override public boolean partyEnabled() { return true; }
            @Override public boolean soundEnabled() { return true; }
            @Override public int durationSeconds() { return 5; }
        };
    }

    @Test
    public void parsesFriendAndPartyInvitesIgnoringPlayerChatAndExpiredNotices() {
        AtomicLong now = new AtomicLong(1_000L);
        List<String> commands = new ArrayList<>();
        AtomicInteger sounds = new AtomicInteger();
        RequestPopupManager manager = new RequestPopupManager(
            allEnabled(), now::get, () -> true, commands::add, sounds::incrementAndGet
        );

        manager.onChatMessage("[MVP+] Troll: Friend request from Alice");
        manager.onChatMessage("Friend request from Alice has expired.");
        assertNull(manager.getActiveRequest());
        assertEquals(0, sounds.get());

        manager.onChatMessage("-----------------------------------------------------\n"
            + "Friend request from [MVP+] Alice\n"
            + "[ACCEPT] - [DENY] - [IGNORE]");
        assertNotNull(manager.getActiveRequest());
        assertEquals("Alice", manager.getActiveRequest().getFromPlayer());
        assertEquals(1, sounds.get());

        manager.onChatMessage("[VIP] Bob has invited you to join their party!");
        assertEquals(1, sounds.get());

        manager.handleDecision(true);
        assertEquals(1, commands.size());
        assertEquals("/friend accept Alice", commands.get(0));
        assertNotNull(manager.getActiveRequest());
        assertEquals("Bob", manager.getActiveRequest().getFromPlayer());
        assertEquals(2, sounds.get());

        manager.handleDecision(false);
        assertEquals(1, commands.size());
        assertNull(manager.getActiveRequest());
    }

    @Test
    public void expiresActiveRequestBeforeEnqueueingNewOne() {
        AtomicLong now = new AtomicLong(1_000L);
        RequestPopupManager manager = new RequestPopupManager(
            allEnabled(), now::get, () -> true, cmd -> {}, () -> {}
        );
        manager.enqueue(RequestPopupManager.Type.FRIEND, "First");
        now.set(10_000L);
        manager.enqueue(RequestPopupManager.Type.FRIEND, "Second");

        RequestPopupManager.ActiveRequest active = manager.getActiveRequest();
        assertNotNull(active);
        assertEquals("Second", active.getFromPlayer());
    }
}
