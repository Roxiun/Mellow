package com.roxiun.mellow.gamestate;

//? if ornithe {
import org.polyfrost.oneconfig.api.hypixel.v1.HypixelUtils;
//?} else {
/*import cc.polyfrost.oneconfig.utils.hypixel.HypixelUtils;
*///?}
import com.roxiun.mellow.feature.bedwars.BedwarsChatSignalParser;
import com.roxiun.mellow.util.ScoreboardUtils;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.hypixel.data.type.GameType;
import net.hypixel.modapi.HypixelModAPI;
import net.hypixel.modapi.packet.impl.clientbound.ClientboundPartyInfoPacket;
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket;
import net.hypixel.modapi.packet.impl.serverbound.ServerboundPartyInfoPacket;
import net.minecraft.client.Minecraft;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public class GameStateManager {

    private static final Logger LOGGER = LogManager.getLogger("Mellow");

    private final AtomicReference<GameSnapshot> snapshot = new AtomicReference<>(GameSnapshot.empty());
    private final CopyOnWriteArrayList<Consumer<GameSnapshot>> listeners = new CopyOnWriteArrayList<>();

    private final Object stateLock = new Object();
    private volatile boolean initialized;
    private long sessionId;
    private boolean awaitingLocation;
    private boolean locationPendingWorld;
    private GameType locationGameType;
    private boolean locationLobby;
    private int tickCounter;
    private long lastPartyRequestMillis;

    public void initialize() {
        if (initialized) {
            return;
        }
        synchronized (stateLock) {
            if (initialized) {
                return;
            }
            //? if ornithe {
            HypixelUtils.getLocation();
            //?}
            HypixelModAPI api = HypixelModAPI.getInstance();
            //? if ornithe {
            api.registerHandler(ClientboundLocationPacket.class, this::handleLocationPacket);
            api.registerHandler(ClientboundPartyInfoPacket.class, this::handlePartyInfoPacket);
            //?} else {
            /*api.createHandler(ClientboundLocationPacket.class, this::handleLocationPacket);
            api.createHandler(ClientboundPartyInfoPacket.class, this::handlePartyInfoPacket);
            *///?}
            api.subscribeToEventPacket(ClientboundLocationPacket.class);
            initialized = true;
        }
    }

    public GameSnapshot getSnapshot() {
        return snapshot.get();
    }

    public void addListener(Consumer<GameSnapshot> listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    public void onClientTick() {
        initialize();
        if (++tickCounter % 20 != 0) {
            return;
        }

        //? if ornithe {
        boolean onHypixel = HypixelUtils.isHypixel();
        //?} else {
        /*boolean onHypixel = HypixelUtils.INSTANCE.isHypixel();
        *///?}
        if (!onHypixel) {
            Minecraft mc = Minecraft.getMinecraft();
            if (snapshot.get().isOnHypixel() && (mc == null || mc.getNetHandler() == null)) {
                onDisconnect();
            }
            return;
        }
        if (needsScoreboard(snapshot.get())) {
            ScoreboardUtils.SidebarSnapshot sidebar = ScoreboardUtils.readSidebar();
            updateFromScoreboard(sidebar.getTitle(), sidebar.getLines());
        }
        requestPartyInfo(false);
    }

    public void onWorldChange() {
        GameSnapshot updated;
        synchronized (stateLock) {
            boolean keepLocation = locationPendingWorld;
            locationPendingWorld = false;
            sessionId++;
            awaitingLocation = !keepLocation;
            GameSnapshot current = snapshot.get();
            if (!keepLocation) {
                locationGameType = null;
                locationLobby = false;
            }
            updated = commit(new GameSnapshot(
                current.isOnHypixel(),
                keepLocation ? current.getServerName() : "",
                locationGameType,
                keepLocation ? current.getMode() : "",
                keepLocation ? current.getMap() : "",
                locationLobby ? GamePhase.LOBBY : GamePhase.UNKNOWN,
                "",
                Collections.emptyList(),
                current.getPartyState(),
                current.getStateVersion() + 1,
                sessionId
            ));
        }
        notifyListeners(updated);
    }

    public void onDisconnect() {
        GameSnapshot updated;
        synchronized (stateLock) {
            locationPendingWorld = false;
            sessionId++;
            locationGameType = null;
            locationLobby = false;
            awaitingLocation = true;
            lastPartyRequestMillis = 0L;
            updated = commit(new GameSnapshot(
                false,
                "",
                null,
                "",
                "",
                GamePhase.UNKNOWN,
                "",
                Collections.emptyList(),
                PartyState.empty(),
                snapshot.get().getStateVersion() + 1,
                sessionId
            ));
        }
        notifyListeners(updated);
    }

    public void onChat(String message) {
        GameSnapshot updated = null;
        synchronized (stateLock) {
            GameSnapshot current = snapshot.get();
            if (current.isReplay() || !current.isOnHypixel()
                || current.getGameType() != GameType.BEDWARS
                || current.getPhase() == GamePhase.LOBBY) {
                return;
            }
            if (BedwarsChatSignalParser.isBedwarsStartMessage(message)
                || BedwarsChatSignalParser.isBedwarsRespawnMessage(message)) {
                updated = commit(current.withPhase(GamePhase.LIVE));
            } else if (BedwarsChatSignalParser.isPregameCountdownMessage(message)) {
                if (current.getPhase() == GamePhase.LIVE) {
                    sessionId++;
                }
                updated = commit(current.withPhase(GamePhase.PREGAME, sessionId));
            }
        }
        notifyListeners(updated);
    }

    /** Location packets settle ordinary games; only unresolved context and Bed Wars need polling. */
    static boolean needsScoreboard(GameSnapshot current) {
        if (current.isLobby()) {
            return false;
        }
        if (current.getGameType() == null || current.getGameType() == GameType.BEDWARS) {
            return true;
        }
        if (current.getMode() != null && !current.getMode().isEmpty()) {
            return false;
        }
        return (current.getGameType() == GameType.TNTGAMES && current.getStatsGame() == null)
            || (current.getGameType() == GameType.DUELS && "overall".equals(current.getStatsMode()));
    }

    void updateFromScoreboard(String title, List<String> lines) {
        String safeTitle = title == null ? "" : title;
        List<String> safeLines = lines == null ? Collections.emptyList() : lines;
        GameSnapshot updated;
        synchronized (stateLock) {
            GameSnapshot current = snapshot.get();
            // Short-circuit unchanged sidebars to avoid reparsing regexes and game modes every second.
            if (current.isOnHypixel()
                && safeTitle.equals(current.getScoreboardTitle())
                && safeLines.equals(current.getScoreboardLines())) {
                return;
            }
            ScoreboardObservation observation = ScoreboardObservation.parse(
                safeTitle,
                safeLines,
                current.getPhase() != GamePhase.LIVE
            );
            GameType type = locationGameType != null ? locationGameType : observation.gameType;
            GamePhase phase = current.getPhase();
            if (observation.replay && !locationLobby && locationGameType == null) {
                phase = GamePhase.REPLAY;
            } else {
                if (current.isReplay()) {
                    phase = GamePhase.UNKNOWN;
                } else if (type == null) {
                    type = current.getGameType();
                }
                if (type == GameType.BEDWARS) {
                    phase = ScoreboardObservation.resolve(phase, locationLobby, observation);
                }
            }
            updated = commit(new GameSnapshot(
                true,
                current.getServerName(),
                type,
                current.getMode(),
                current.getMap(),
                phase,
                safeTitle,
                safeLines,
                current.getPartyState(),
                current.getStateVersion() + 1,
                sessionId,
                observation,
                System.currentTimeMillis()
            ));
        }
        notifyListeners(updated);
    }

    private void handleLocationPacket(ClientboundLocationPacket packet) {
        acceptLocation(packet);
        requestPartyInfo(true);
    }

    void acceptLocation(ClientboundLocationPacket packet) {
        GameSnapshot updated;
        synchronized (stateLock) {
            GameSnapshot current = snapshot.get();
            boolean changed = !packet.getServerName().equals(current.getServerName());
            if (changed && !awaitingLocation) {
                locationPendingWorld = true;
                sessionId++;
            }
            awaitingLocation = false;
            locationGameType = packet.getServerType().isPresent() && packet.getServerType().get() instanceof GameType
                ? (GameType) packet.getServerType().get()
                : null;
            locationLobby = packet.getLobbyName().isPresent();
            String nextMode = packet.getMode().orElse("");
            String nextMap = packet.getMap().orElse("");
            boolean resetBoard = changed || locationGameType != current.getGameType()
                || !nextMode.equals(current.getMode()) || locationLobby;
            GamePhase phase = locationLobby ? GamePhase.LOBBY : (resetBoard ? GamePhase.UNKNOWN : current.getPhase());
            updated = commit(new GameSnapshot(
                true,
                packet.getServerName(),
                locationGameType,
                nextMode,
                nextMap,
                phase,
                resetBoard ? "" : current.getScoreboardTitle(),
                resetBoard ? Collections.emptyList() : current.getScoreboardLines(),
                current.getPartyState(),
                current.getStateVersion() + 1,
                sessionId,
                resetBoard ? ScoreboardObservation.EMPTY : current.getObservation(),
                resetBoard ? System.currentTimeMillis() : current.getScoreboardObservedAt()
            ));
        }
        notifyListeners(updated);
    }

    private void handlePartyInfoPacket(ClientboundPartyInfoPacket packet) {
        PartyState partyState;
        if (!packet.isInParty()) {
            partyState = PartyState.empty();
        } else {
            Map<UUID, PartyState.PartyRole> members = new HashMap<>();
            UUID leader = null;
            for (Map.Entry<UUID, ClientboundPartyInfoPacket.PartyMember> entry : packet.getMemberMap().entrySet()) {
                PartyState.PartyRole role = toRole(entry.getValue().getRole());
                if (role == PartyState.PartyRole.LEADER) {
                    leader = entry.getKey();
                }
                members.put(entry.getKey(), role);
            }
            partyState = new PartyState(true, leader, members);
        }

        GameSnapshot updated;
        synchronized (stateLock) {
            updated = commit(snapshot.get().withPartyState(partyState));
        }
        notifyListeners(updated);
    }

    private static PartyState.PartyRole toRole(ClientboundPartyInfoPacket.PartyRole role) {
        switch (role) {
            case LEADER: return PartyState.PartyRole.LEADER;
            case MOD: return PartyState.PartyRole.MOD;
            default: return PartyState.PartyRole.MEMBER;
        }
    }

    private void requestPartyInfo(boolean force) {
        long now = System.currentTimeMillis();
        synchronized (stateLock) {
            if (!force && now - lastPartyRequestMillis < 5_000L) {
                return;
            }
            lastPartyRequestMillis = now;
        }
        try {
            HypixelModAPI.getInstance().sendPacket(new ServerboundPartyInfoPacket());
        } catch (Exception ignored) {
        }
    }

    private GameSnapshot commit(GameSnapshot next) {
        GameSnapshot current = snapshot.get();
        if (current.hasSameState(next)) {
            return null;
        }
        snapshot.set(next);
        return next;
    }

    private void notifyListeners(GameSnapshot updated) {
        if (updated == null) {
            return;
        }
        for (Consumer<GameSnapshot> listener : listeners) {
            try {
                listener.accept(updated);
            } catch (Exception error) {
                LOGGER.warn("Game-state listener failed", error);
            }
        }
    }
}
