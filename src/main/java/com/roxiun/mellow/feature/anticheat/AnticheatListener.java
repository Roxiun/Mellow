package com.roxiun.mellow.feature.anticheat;

import com.roxiun.mellow.Mellow;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
//? if ornithe {
import com.roxiun.mellow.platform.event.EntityJoinWorldEvent;
import com.roxiun.mellow.platform.event.TickEvent;
import com.roxiun.mellow.platform.event.WorldEvent;
import org.polyfrost.oneconfig.api.event.v1.invoke.impl.Subscribe;
//?} else {
/*import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
*///?}

/** Feeds per-player tick updates into AnticheatManager while skipping local self and non-remote worlds. */
public final class AnticheatListener {

    private final AnticheatManager manager;
    private long currentTick;

    public AnticheatListener(AnticheatManager manager) {
        this.manager = manager;
    }

    //? if ornithe {
    @Subscribe
    public void onClientTick(org.polyfrost.oneconfig.api.event.v1.events.TickEvent.Start event) {
        advanceTick();
    //?} else {
    /*@SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            advanceTick();
        }
    *///?}
    }

    private void advanceTick() {
        currentTick++;
        if (currentTick % 20 == 0) {
            manager.prunePlayers(Minecraft.getMinecraft().theWorld);
        }
    }

    //? if ornithe {
    @Subscribe
    //?} else {
    /*@SubscribeEvent
    *///?}
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.START
            || Mellow.config == null
            || !Mellow.config.anticheatEnabled
            || event.player == null
            || event.player.worldObj == null
            || !event.player.worldObj.isRemote
            || event.player == Minecraft.getMinecraft().thePlayer) {
            return;
        }

        EntityPlayer player = event.player;
        ACPlayerData data = manager.getOrRegisterPlayer(player);
        data.currentTick = currentTick;
        data.prevPosX = player.prevPosX;
        data.prevPosZ = player.prevPosZ;
        data.hasPrevPosition = true;
        data.recordPosition(player.posX, player.posY, player.posZ);

        data.swingProgress = player.swingProgress;
        data.wasCrouching = data.isCrouching;
        data.isCrouching = player.isSneaking();
        data.isBlocking = player.isBlocking();

        if (data.isBlocking && !data.wasBlocking) {
            data.lastBlockStartTime = System.currentTimeMillis();
        }
        data.wasBlocking = data.isBlocking;

        if (player.isSwingInProgress && !data.wasSwinging) {
            data.lastSwingTick = currentTick;
        }
        data.wasSwinging = player.isSwingInProgress;

        if (data.isCrouching && !data.wasCrouching) {
            data.lastCrouchStartTick = currentTick;
        } else if (!data.isCrouching && data.wasCrouching) {
            data.lastCrouchEndTick = currentTick;
            if (data.lastCrouchStartTick > 0) {
                data.pushCrouchDuration((int) (currentTick - data.lastCrouchStartTick));
            }
        }

        manager.runChecks(data);
    }

    //? if ornithe {
    @Subscribe
    //?} else {
    /*@SubscribeEvent
    *///?}
    public void onEntityJoinWorld(EntityJoinWorldEvent event) {
        if (Mellow.config == null || !Mellow.config.anticheatEnabled || event.world == null || !event.world.isRemote) {
            return;
        }
        if (event.entity instanceof EntityPlayer && event.entity != Minecraft.getMinecraft().thePlayer) {
            manager.registerPlayer((EntityPlayer) event.entity);
        }
    }

    //? if ornithe {
    @Subscribe
    //?} else {
    /*@SubscribeEvent
    *///?}
    public void onWorldUnload(WorldEvent.Unload event) {
        if (event.world != null && event.world.isRemote) {
            manager.clearPlayers();
        }
    }
}
