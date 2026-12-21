package com.roxiun.mellow.feature.requestpopup;

//? if ornithe {
import org.polyfrost.oneconfig.api.hypixel.v1.HypixelUtils;
//?} else {
/*import cc.polyfrost.oneconfig.utils.hypixel.HypixelUtils;
*///?}
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.util.ChatUtils;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.util.ResourceLocation;

/** Parses Hypixel friend/party invite chat lines and manages the timed accept/deny popup queue. */
public final class RequestPopupManager {

    public enum Type {
        FRIEND("Friend request from ", "/friend accept ", "/friend deny "),
        PARTY("Party request from ", "/party accept ", null);

        private final String displayPrefix;
        private final String acceptPrefix;
        private final String denyPrefix;

        Type(String displayPrefix, String acceptPrefix, String denyPrefix) {
            this.displayPrefix = displayPrefix;
            this.acceptPrefix = acceptPrefix;
            this.denyPrefix = denyPrefix;
        }

        public String displayText(String player) {
            return displayPrefix + player;
        }

        public String command(boolean accept, String player) {
            String prefix = accept ? acceptPrefix : denyPrefix;
            return prefix == null ? null : prefix + player;
        }
    }

    public static final class ActiveRequest {

        private final Type type;
        private final String fromPlayer;
        private final String displayText;
        private final long startedAtMillis;
        private final long expiresAtMillis;

        private ActiveRequest(Type type, String fromPlayer, long startedAtMillis, long expiresAtMillis) {
            this.type = type;
            this.fromPlayer = fromPlayer;
            this.displayText = type.displayText(fromPlayer);
            this.startedAtMillis = startedAtMillis;
            this.expiresAtMillis = expiresAtMillis;
        }

        public Type getType() {
            return type;
        }

        public String getFromPlayer() {
            return fromPlayer;
        }

        public String getDisplayText() {
            return displayText;
        }

        public float getRemainingProgress(long nowMillis) {
            long total = expiresAtMillis - startedAtMillis;
            if (total <= 0L) {
                return 0.0F;
            }
            long remaining = expiresAtMillis - nowMillis;
            if (remaining <= 0L) {
                return 0.0F;
            }
            return remaining >= total ? 1.0F : (float) remaining / (float) total;
        }
    }

    private static final class QueuedRequest {
        final Type type;
        final String fromPlayer;

        QueuedRequest(Type type, String fromPlayer) {
            this.type = type;
            this.fromPlayer = fromPlayer;
        }
    }

    private static final int MAX_PENDING_QUEUE = 10;
    private static final int MIN_DURATION_SECONDS = 2;
    private static final int MAX_DURATION_SECONDS = 15;
    private static final int DEFAULT_DURATION_SECONDS = 5;
    private static final ResourceLocation PLING_SOUND = new ResourceLocation("note.pling");
    private static final Pattern LINE_SPLIT = Pattern.compile("\\r?\\n");
    private static final Pattern FRIEND_REQUEST_PATTERN = Pattern.compile(
        "Friend request from ((?:\\[.+] )?(?<player>\\S{1,16})).*",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern PARTY_INVITE_PATTERN = Pattern.compile(
        "(?:\\[.*] )?(?<player>\\S{1,16}) has invited you to join (?:their|(?:\\[.*] ?)?\\w{1,16}'s)? party!",
        Pattern.CASE_INSENSITIVE
    );

    interface ConfigView {
        boolean popupsEnabled();
        boolean friendEnabled();
        boolean partyEnabled();
        boolean soundEnabled();
        int durationSeconds();
    }

    private final ConfigView config;
    private final LongSupplier clock;
    private final BooleanSupplier onHypixel;
    private final Consumer<String> commandSender;
    private final Runnable soundPlayer;
    private final Deque<QueuedRequest> queue = new ArrayDeque<>();
    private ActiveRequest activeRequest;

    public RequestPopupManager(MellowOneConfig config) {
        this(
            new ConfigView() {
                @Override public boolean popupsEnabled() { return config != null && config.requestPopupsEnabled; }
                @Override public boolean friendEnabled() { return config != null && config.friendRequestPopupsEnabled; }
                @Override public boolean partyEnabled() { return config != null && config.partyInvitePopupsEnabled; }
                @Override public boolean soundEnabled() { return config != null && config.requestPopupSoundEnabled; }
                @Override public int durationSeconds() { return config == null ? DEFAULT_DURATION_SECONDS : config.requestPopupDurationSeconds; }
            },
            System::currentTimeMillis,
            RequestPopupManager::isOnHypixel,
            RequestPopupManager::sendClientChat,
            RequestPopupManager::playPlingSound
        );
    }

    RequestPopupManager(
        ConfigView config,
        LongSupplier clock,
        BooleanSupplier onHypixel,
        Consumer<String> commandSender,
        Runnable soundPlayer
    ) {
        this.config = config;
        this.clock = clock;
        this.onHypixel = onHypixel;
        this.commandSender = commandSender;
        this.soundPlayer = soundPlayer;
    }

    public void onChatMessage(String message) {
        if (!isFeatureAvailable() || message == null || message.isEmpty()) {
            return;
        }
        String stripped = ChatUtils.stripFormatting(message).trim();
        if (stripped.isEmpty()) {
            return;
        }
        String lower = stripped.toLowerCase(Locale.ROOT);
        boolean maybeFriend = config.friendEnabled()
            && lower.contains("friend request")
            && !lower.contains("has expired");
        boolean maybeParty = config.partyEnabled()
            && lower.contains("has invited you to join");
        if (!maybeFriend && !maybeParty) {
            return;
        }

        for (String rawLine : LINE_SPLIT.split(stripped)) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.indexOf(':') >= 0) {
                continue;
            }
            if (maybeFriend) {
                Matcher matcher = FRIEND_REQUEST_PATTERN.matcher(line);
                if (matcher.matches()) {
                    enqueue(Type.FRIEND, matcher.group("player"));
                    return;
                }
            }
            if (maybeParty) {
                Matcher matcher = PARTY_INVITE_PATTERN.matcher(line);
                if (matcher.matches()) {
                    enqueue(Type.PARTY, matcher.group("player"));
                    return;
                }
            }
        }
    }

    public void enqueue(Type type, String fromPlayer) {
        if (type == null || !isEligibleType(type)) {
            return;
        }
        String player = normalizePlayerName(fromPlayer);
        if (player == null) {
            return;
        }

        long now = clock.getAsLong();
        expireActiveIfNeeded(now);
        if (activeRequest == null) {
            activeRequest = activate(new QueuedRequest(type, player), now);
            if (config != null && config.soundEnabled()) {
                soundPlayer.run();
            }
        } else {
            if (queue.size() >= MAX_PENDING_QUEUE) {
                queue.pollFirst();
            }
            queue.addLast(new QueuedRequest(type, player));
        }
    }

    public ActiveRequest getActiveRequest() {
        if (!isFeatureAvailable()) {
            clear();
            return null;
        }
        long now = clock.getAsLong();
        expireActiveIfNeeded(now);
        activateNext(now);
        return activeRequest;
    }

    public void handleDecision(boolean accept) {
        if (!isFeatureAvailable()) {
            clear();
            return;
        }
        long now = clock.getAsLong();
        expireActiveIfNeeded(now);
        activateNext(now);
        if (activeRequest == null) {
            return;
        }

        String command = activeRequest.type.command(accept, activeRequest.fromPlayer);
        if (command != null && !command.isEmpty()) {
            commandSender.accept(command);
        }
        activeRequest = null;
        activateNext(now);
    }

    public void clear() {
        activeRequest = null;
        queue.clear();
    }

    private void expireActiveIfNeeded(long now) {
        if (activeRequest != null && now >= activeRequest.expiresAtMillis) {
            activeRequest = null;
        }
    }

    private void activateNext(long now) {
        if (activeRequest != null) {
            return;
        }
        while (!queue.isEmpty()) {
            QueuedRequest next = queue.pollFirst();
            if (next != null && isEligibleType(next.type)) {
                activeRequest = activate(next, now);
                if (config != null && config.soundEnabled()) {
                    soundPlayer.run();
                }
                return;
            }
        }
    }

    private ActiveRequest activate(QueuedRequest request, long now) {
        int seconds = config == null ? DEFAULT_DURATION_SECONDS : config.durationSeconds();
        seconds = Math.max(MIN_DURATION_SECONDS, Math.min(MAX_DURATION_SECONDS, seconds));
        return new ActiveRequest(request.type, request.fromPlayer, now, now + seconds * 1000L);
    }

    private boolean isEligibleType(Type type) {
        if (!isFeatureAvailable()) {
            return false;
        }
        return type == Type.FRIEND ? config.friendEnabled() : config.partyEnabled();
    }

    private boolean isFeatureAvailable() {
        return config != null && config.popupsEnabled() && onHypixel.getAsBoolean();
    }

    private static String normalizePlayerName(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() || trimmed.length() > 16 ? null : trimmed;
    }

    private static boolean isOnHypixel() {
        //? if ornithe {
        return HypixelUtils.isHypixel();
        //?} else {
        /*return HypixelUtils.INSTANCE.isHypixel();
        *///?}
    }

    private static void sendClientChat(String command) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.thePlayer != null) {
            mc.thePlayer.sendChatMessage(command);
        }
    }

    private static void playPlingSound() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null) {
            return;
        }
        SoundHandler soundHandler = mc.getSoundHandler();
        if (soundHandler != null) {
            soundHandler.playSound(new PositionedSoundRecord(
                PLING_SOUND,
                1.0F,
                1.8F,
                (float) mc.thePlayer.posX,
                (float) mc.thePlayer.posY,
                (float) mc.thePlayer.posZ
            ));
        }
    }
}
