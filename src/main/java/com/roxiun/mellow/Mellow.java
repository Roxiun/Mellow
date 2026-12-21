package com.roxiun.mellow;

import com.roxiun.mellow.api.hypixel.HttpStatsProvider;
import com.roxiun.mellow.api.hypixel.PlayerStatusService;
import com.roxiun.mellow.api.hypixel.ProviderManager;
import com.roxiun.mellow.api.hypixel.SmartKeylessProvider;
import com.roxiun.mellow.api.hypixel.StatsProvider;
import com.roxiun.mellow.api.mojang.MojangApi;
import com.roxiun.mellow.api.mojang.NameHistoryService;
import com.roxiun.mellow.api.supplemental.AuroraApi;
import com.roxiun.mellow.api.supplemental.AuroraWinstreakService;
import com.roxiun.mellow.api.supplemental.PingService;
import com.roxiun.mellow.api.tags.CoralApi;
import com.roxiun.mellow.api.tags.WatcherApi;
import com.roxiun.mellow.api.tags.XadiaApi;
import com.roxiun.mellow.cache.PlayerCache;
import com.roxiun.mellow.cache.TabStats;
import com.roxiun.mellow.commands.*;
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.core.event.ChatEventRouter;
import com.roxiun.mellow.core.event.ClientTickRouter;
//? if forge {
/*import com.roxiun.mellow.core.event.NametagColorRouter;
*///?}
import com.roxiun.mellow.core.event.TabOverlayRouter;
import com.roxiun.mellow.core.event.WorldLifecycleRouter;
import com.roxiun.mellow.feature.anticheat.AnticheatManager;
import com.roxiun.mellow.feature.nicks.NickUtils;
import com.roxiun.mellow.feature.nicks.NumberDenicker;
import com.roxiun.mellow.feature.party.PartyBlacklistWarningService;
import com.roxiun.mellow.feature.replay.ReplayEventRouter;
import com.roxiun.mellow.feature.replay.ReplayManager;
//? if ornithe {
import com.roxiun.mellow.feature.replay.ReplayPacketRouter;
import net.ornithemc.osl.keybinds.api.KeybindEvents;
import net.ornithemc.osl.keybinds.api.KeybindRegistry;
//?}
import com.roxiun.mellow.feature.requestpopup.RequestPopupManager;
import com.roxiun.mellow.feature.requestpopup.RequestPopupOverlay;
import com.roxiun.mellow.feature.stats.InGameTabStatsSyncService;
import com.roxiun.mellow.feature.stats.PregameStats;
import com.roxiun.mellow.feature.stats.ProviderHealthWarningService;
import com.roxiun.mellow.feature.stats.StatsChecker;
import com.roxiun.mellow.feature.tags.TagUtils;
import com.roxiun.mellow.gamestate.HypixelFeatures;
import com.roxiun.mellow.lists.PlayerListStore;
import com.roxiun.mellow.net.AsyncExecutor;
import com.roxiun.mellow.net.ModrinthUpdater;
import com.roxiun.mellow.platform.ClientCommands;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.settings.KeyBinding;
//? if ornithe {
import org.polyfrost.oneconfig.api.event.v1.EventManager;
//?} else {
/*import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
*///?}
import org.lwjgl.input.Keyboard;

//? if ornithe {
public class Mellow implements net.fabricmc.api.ClientModInitializer {
//?} else {
/*@Mod(modid = Mellow.MODID, name = Mellow.NAME, version = Mellow.VERSION)
public class Mellow {
*///?}

    public static final String MODID = "mellow";
    public static final String NAME = "Mellow";
    //? if ornithe {
    public static final String VERSION = net.fabricmc.loader.api.FabricLoader.getInstance()
        .getModContainer(MODID)
        .map(mod -> mod.getMetadata().getVersion().getFriendlyString())
        .orElse("development");
    //?} else {
    /*public static final String VERSION = BuildVersion.VERSION;
    *///?}

    public static MellowOneConfig config;
    public static TabOverlayRouter tabOverlayRouter;
    public static InGameTabStatsSyncService inGameTabStatsSyncService;
    public static PartyBlacklistWarningService partyBlacklistWarningService;
    public static final Map<String, TabStats> tabStats = new ConcurrentHashMap<>();
    public static NickUtils nickUtils;

    public static PingService auroraPingService;
    public static AuroraWinstreakService auroraWinstreakService;
    public static AuroraApi auroraApi;
    public static PingService lunaPingService;
    public static MojangApi mojangApi;
    public static XadiaApi xadiaApi;
    public static CoralApi coralApi;
    public static WatcherApi watcherApi;
    public static PlayerCache playerCache;
    public static PlayerListStore blacklistManager;
    public static PlayerListStore annoylistManager;
    public static PlayerListStore tagIgnoreManager;
    private static AnticheatManager anticheatManager;

    private ProviderManager providerManager;
    //? if ornithe {
    private KeyBinding requestAcceptKeybind;
    private KeyBinding requestDenyKeybind;
    //?}

    //? if ornithe {
    @Override
    public void onInitializeClient() {
        KeybindEvents.REGISTER_KEYBINDS.register(() -> {
            requestAcceptKeybind = KeybindRegistry.register("Accept Request", Keyboard.KEY_Y, "Mellow Requests");
            requestDenyKeybind = KeybindRegistry.register("Deny Request", Keyboard.KEY_N, "Mellow Requests");
        });
        EventManager.register(
            org.polyfrost.oneconfig.api.event.v1.events.InitializationEvent.class,
            this::initializeFeatures
        );
    }

    private void initializeFeatures() {
    //?} else {
    /*@Mod.EventHandler
    public void init(FMLInitializationEvent event) {
    *///?}
        config = new MellowOneConfig();
        //? if ornithe {
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("polyhitbox")) {
            com.roxiun.mellow.platform.PolyHitboxIntegration.register();
        }
        //?}
        ModrinthUpdater.init(config);
        ProviderHealthWarningService.init(config);
        HypixelFeatures.getInstance().initialize();

        anticheatManager = new AnticheatManager();
        blacklistManager = PlayerListStore.blacklist();
        annoylistManager = PlayerListStore.annoylist();
        tagIgnoreManager = PlayerListStore.tagIgnore();

        auroraPingService = PingService.aurora();
        auroraWinstreakService = new AuroraWinstreakService();
        lunaPingService = PingService.luna();
        mojangApi = new MojangApi();
        providerManager = new ProviderManager();
        providerManager.register(HttpStatsProvider.hypixelPublic(config));
        providerManager.register(HttpStatsProvider.nadeshiko());
        StatsProvider abyss = HttpStatsProvider.abyss();
        StatsProvider bordic = HttpStatsProvider.bordic();
        providerManager.register(abyss);
        providerManager.register(bordic);
        providerManager.register(new SmartKeylessProvider(abyss, bordic));
        providerManager.register(HttpStatsProvider.bedlify());

        coralApi = new CoralApi();
        xadiaApi = new XadiaApi();
        watcherApi = new WatcherApi();
        auroraApi = new AuroraApi();

        playerCache = new PlayerCache(mojangApi, providerManager, coralApi, xadiaApi, watcherApi, config);
        partyBlacklistWarningService = new PartyBlacklistWarningService(
            blacklistManager,
            config,
            playerCache,
            tagIgnoreManager
        );
        nickUtils = new NickUtils(playerCache, config);

        TagUtils tagUtils = new TagUtils(blacklistManager);
        PlayerStatusService statusService = new PlayerStatusService();
        NameHistoryService nameHistoryService = new NameHistoryService();
        playerCache.addCacheClearHook(tagUtils::clearCache);
        playerCache.addCacheClearHook(statusService::clearCache);
        playerCache.addCacheClearHook(nameHistoryService::clearCache);
        playerCache.addCacheClearHook(auroraPingService::clearCache);
        playerCache.addCacheClearHook(lunaPingService::clearCache);
        playerCache.addCacheClearHook(auroraWinstreakService::clearCache);
        playerCache.addCacheClearHook(auroraApi::clearCache);

        NumberDenicker numberDenicker = new NumberDenicker(config, nickUtils, auroraApi);
        PregameStats pregameStats = new PregameStats(
            playerCache,
            config,
            blacklistManager,
            annoylistManager,
            tagIgnoreManager
        );
        RequestPopupManager requestPopupManager = new RequestPopupManager(config);
        ReplayManager replayManager = ReplayManager.getInstance();
        //? if ornithe {
        registerEvent(new ReplayPacketRouter(replayManager));
        //?} else {
        /*KeyBinding requestAcceptKeybind = new KeyBinding("Accept Request", Keyboard.KEY_Y, "Mellow Requests");
        KeyBinding requestDenyKeybind = new KeyBinding("Deny Request", Keyboard.KEY_N, "Mellow Requests");
        ClientRegistry.registerKeyBinding(requestAcceptKeybind);
        ClientRegistry.registerKeyBinding(requestDenyKeybind);
        *///?}

        Runtime.getRuntime().addShutdownHook(
            new Thread(() -> {
                replayManager.onShutdown();
                AsyncExecutor.getInstance().shutdownReplayIoAndAwait();
            }, "Mellow-Shutdown")
        );

        StatsChecker statsChecker = new StatsChecker(
            playerCache,
            nickUtils,
            config,
            tabStats,
            tagUtils,
            blacklistManager,
            annoylistManager,
            tagIgnoreManager
        );
        inGameTabStatsSyncService = new InGameTabStatsSyncService(statsChecker, nickUtils, config, tabStats);
        HypixelFeatures.getInstance().addGameStateListener(replayManager::onGameSnapshot);

        registerEvent(new RequestPopupOverlay(config, requestPopupManager, requestAcceptKeybind, requestDenyKeybind));
        registerEvent(new ChatEventRouter(config, numberDenicker, pregameStats, requestPopupManager));
        WorldLifecycleRouter lifecycle = new WorldLifecycleRouter(
            numberDenicker,
            pregameStats,
            nickUtils,
            requestPopupManager
        );
        registerEvent(lifecycle);
        //? if forge {
        /*if (FMLCommonHandler.instance().bus() != MinecraftForge.EVENT_BUS) {
            FMLCommonHandler.instance().bus().register(lifecycle);
        }
        registerEvent(new NametagColorRouter(config));
        *///?}
        registerEvent(new ClientTickRouter(HypixelFeatures.getInstance()));
        registerEvent(new ReplayEventRouter(replayManager));
        tabOverlayRouter = new TabOverlayRouter(config);
        registerEvent(tabOverlayRouter);

        ClientCommands.register(new BedwarsCommand(playerCache, blacklistManager));
        ClientCommands.register(new SkywarsCommand(playerCache));
        ClientCommands.register(new PVCommand(playerCache));
        ClientCommands.register(new StatsCommand(playerCache));
        ClientCommands.register(new MellowCommand());
        ClientCommands.register(new DebugStateCommand());
        ClientCommands.register(new ClearCacheCommand(playerCache, tabStats));
        ClientCommands.register(new RefreshCommand(inGameTabStatsSyncService));
        ClientCommands.register(new DenickCommand(config, auroraApi));
        ClientCommands.register(new SkinDenickCommand(nickUtils));
        ClientCommands.register(PlayerListCommand.blacklist(blacklistManager, mojangApi));
        ClientCommands.register(PlayerListCommand.annoylist(annoylistManager, mojangApi));
        ClientCommands.register(PlayerListCommand.tagIgnore(tagIgnoreManager, mojangApi));
        ClientCommands.register(TagLookupCommand.xadia(xadiaApi, config));
        ClientCommands.register(TagLookupCommand.coral(coralApi, config));
        ClientCommands.register(new StatusCommand(mojangApi, config, statusService));
        ClientCommands.register(new NameHistoryCommand(mojangApi, nameHistoryService));
        ClientCommands.register(new WinstreakCommand(playerCache));
        ClientCommands.register(new ReplayCommand(replayManager));
    }

    private static void registerEvent(Object listener) {
        //? if ornithe {
        EventManager.INSTANCE.register(listener);
        //?} else {
        /*MinecraftForge.EVENT_BUS.register(listener);
        *///?}
    }

    public StatsProvider getStatsProvider() {
        return providerManager == null ? null : providerManager.getSelectedProvider(config);
    }

    public static AnticheatManager getAnticheatManager() {
        return anticheatManager;
    }
}
