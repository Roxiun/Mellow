package com.roxiun.mellow.feature.anticheat;

//? if ornithe {
import org.polyfrost.oneconfig.api.event.v1.EventManager;
import org.polyfrost.oneconfig.api.hypixel.v1.HypixelUtils;
//?} else {
/*import cc.polyfrost.oneconfig.utils.hypixel.HypixelUtils;
import net.minecraftforge.common.MinecraftForge;
*///?}
import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.util.ChatUtils;
import com.roxiun.mellow.util.FormattingUtils;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.event.ClickEvent;
import net.minecraft.event.HoverEvent;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;

/** Coordinates client-side anticheat checks, per-player violation levels, and chat alert buttons. */
public final class AnticheatManager {

    private final Map<UUID, ACPlayerData> playerDataMap = new ConcurrentHashMap<>();
    private final Check[] checks = {
        new NoSlowCheck(),
        new AutoBlockCheck(),
        new EagleCheck(),
        new ScaffoldCheck()
    };

    public AnticheatManager() {
        //? if ornithe {
        EventManager.INSTANCE.register(new AnticheatListener(this));
        //?} else {
        /*MinecraftForge.EVENT_BUS.register(new AnticheatListener(this));
        *///?}
    }

    public void registerPlayer(EntityPlayer player) {
        if (player != null) {
            playerDataMap.put(player.getUniqueID(), new ACPlayerData(player));
        }
    }

    public ACPlayerData getOrRegisterPlayer(EntityPlayer player) {
        UUID id = player.getUniqueID();
        ACPlayerData data = playerDataMap.get(id);
        if (data == null || data.getPlayer() != player) {
            data = new ACPlayerData(player);
            playerDataMap.put(id, data);
        }
        return data;
    }

    public void prunePlayers(World world) {
        if (world == null || Mellow.config == null || !Mellow.config.anticheatEnabled) {
            clearPlayers();
            return;
        }
        playerDataMap.values().removeIf(data -> {
            EntityPlayer player = data.getPlayer();
            return player.worldObj != world || world.getEntityByID(player.getEntityId()) != player;
        });
    }

    public void clearPlayers() {
        playerDataMap.clear();
    }

    public void runChecks(ACPlayerData data) {
        for (Check check : checks) {
            check.onPlayerTick(this, data);
        }
    }

    public void flag(ACPlayerData data, Check check, String info, double vl) {
        EntityPlayer player = data.getPlayer();
        if (player == null || Mellow.config == null) {
            return;
        }
        ACPlayerData.CheckData checkData = data.checkDataMap.computeIfAbsent(
            check.getName(), k -> new ACPlayerData.CheckData()
        );
        checkData.violations += vl;

        long now = System.currentTimeMillis();
        if (checkData.violations < Mellow.config.anticheatVl
            || now - checkData.lastAlertTime < Mellow.config.anticheatCooldown * 1000L) {
            return;
        }
        checkData.lastAlertTime = now;

        String formattedName = FormattingUtils.formatNickedPlayerName(player.getName());
        String text = Mellow.config.anticheatVerbose
            ? String.format("§8[§cAC§8] §7%s §ffailed §c%s §7(%s) §c[VL: %.1f]",
                formattedName, check.getName(), info, checkData.violations)
            : String.format("§8[§cAC§8] §7%s §ffailed §c%s", formattedName, check.getName());
        IChatComponent message = new ChatComponentText(text);

        String plainName = ChatUtils.stripFormatting(player.getName()).trim();
        boolean nicked = Mellow.nickUtils != null && Mellow.nickUtils.isNicked(plainName);

        //? if ornithe {
        if (HypixelUtils.isHypixel()) {
        //?} else {
        /*if (HypixelUtils.INSTANCE.isHypixel()) {
        *///?}
            message.appendSibling(actionButton(
                " §8[§cWDR§8]",
                nicked ? "/block add " + plainName : "/wdr " + plainName,
                nicked ? "Click to block " + plainName + " (nicked)" : "Click to report " + player.getName()
            ));
        }

        if (Mellow.blacklistManager != null) {
            if (Mellow.blacklistManager.contains(player.getUniqueID())) {
                message.appendSibling(new ChatComponentText(" §8[§4LIST§8]"));
            } else {
                message.appendSibling(actionButton(
                    " §8[§cBL§8]",
                    nicked
                        ? "/block add " + plainName
                        : "/blacklist add " + plainName + " Anticheat flag: " + check.getName(),
                    nicked
                        ? "Click to block " + plainName + " (nicked)"
                        : "Click to add " + plainName + " to your local blacklist"
                ));
            }
        }

        ChatUtils.sendMessage(message);
    }

    private static IChatComponent actionButton(String label, String command, String hover) {
        IChatComponent button = new ChatComponentText(label);
        button.setChatStyle(new ChatStyle()
            .setChatClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
            .setChatHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ChatComponentText(hover))));
        return button;
    }
}
