package com.roxiun.mellow.test;

import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.feature.replay.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.*;
import net.minecraft.util.ChatComponentText;
import org.polyfrost.oneconfig.api.event.v1.EventManager;


/** Runs inside the real Fabric/Mixin classloader; never included in the release artifact. */
public final class ClientSmokeTest implements ClientModInitializer {
    public void onInitializeClient() {
        // Run after the game's initialization event and all mod initialization listeners finish.
        final int[] ticks = {0};
        EventManager.register(org.polyfrost.oneconfig.api.event.v1.events.TickEvent.End.class, () -> {
            if (++ticks[0] == 5) verify();
        });
    }
    private void verify() {
        try {
            if (Mellow.config == null) throw new AssertionError("Mellow not initialized");
            if (FabricLoader.getInstance().isModLoaded("polynametag"))
                verifyNametags();
            var orderProperty = Mellow.config.getProperty("bedwarsStatOrder");
            String[] savedOrder = Mellow.config.bedwarsStatOrder;
            try {
                orderProperty.setAs(new String[]{"Ping", "Name"});
                int[] columns = com.roxiun.mellow.feature.stats.tab.ExtendedTabStatsColumns.getConfiguredStatsForScope(
                    com.roxiun.mellow.stats.StatScope.BEDWARS, Mellow.config);
                if (!java.util.Arrays.equals(columns, new int[]{13, 2})) throw new AssertionError("UI reorder did not update renderer");
                orderProperty.setAs(new String[0]);
                if (Mellow.config.bedwarsStatOrder.length != 0) throw new AssertionError("Cannot disable all stats");
            } finally { orderProperty.setAs(savedOrder); }
            ConfigSmokeTest.verify();
            TabIntegrationSmokeTest.verify();
            verifyPlatformIntegration();
            String[] classes = {
                "net.minecraft.client.network.NetHandlerPlayClient",
                "net.minecraft.network.NetworkManager",
                "net.minecraft.network.play.server.S02PacketChat",
                "net.minecraft.client.gui.GuiChat"
            };
            for (String name : classes) Class.forName(name);
            Packet<?> source = new S02PacketChat(new ChatComponentText("Mellow replay smoke test"));
            ReplayData.PacketFrame frame = ReplayPacketCodec.encode(42, source);
            if (!frame.getClassName().equals("net.minecraft.network.play.server.S02PacketChat"))
                throw new AssertionError("Runtime names leaked into replay format");
            S02PacketChat decoded = (S02PacketChat) ReplayPacketCodec.decode(frame);
            if (!decoded.getChatComponent().getUnformattedText().equals("Mellow replay smoke test"))
                throw new AssertionError("Replay roundtrip changed message");
            net.minecraft.network.PacketBuffer payload = new net.minecraft.network.PacketBuffer(io.netty.buffer.Unpooled.buffer());
            try {
                payload.writeByte(0);
                payload.writeString("Replay brand");
                payload.readByte();
                int readerIndex = payload.readerIndex();
                var custom = new net.minecraft.network.play.server.S3FPacketCustomPayload("MC|Brand", payload);
                ReplayData.PacketFrame first = ReplayPacketCodec.encode(44, custom);
                ReplayData.PacketFrame second = ReplayPacketCodec.encode(44, custom);
                if (payload.readerIndex() != readerIndex || payload.refCnt() != 1)
                    throw new AssertionError("Replay capture modified live custom payload");
                if (!java.util.Arrays.equals(first.getPayload(), second.getPayload()))
                    throw new AssertionError("Repeated capture lost custom payload bytes");
                var restored = (net.minecraft.network.play.server.S3FPacketCustomPayload) ReplayPacketCodec.decode(first);
                try {
                    if (!restored.getChannelName().equals("MC|Brand")
                        || !restored.getBufferData().readStringFromBuffer(100).equals("Replay brand")
                        || !payload.readStringFromBuffer(100).equals("Replay brand"))
                        throw new AssertionError("Replay capture corrupted custom payload");
                } finally { restored.getBufferData().release(); }
            } finally { payload.release(); }
            // Relative moves are nested packet classes and must also roundtrip across mappings.
            for (Class<?> type : S14PacketEntity.class.getDeclaredClasses()) {
                if (Packet.class.isAssignableFrom(type)) {
                    var ctor = type.getDeclaredConstructor();
                    ctor.setAccessible(true);
                    ReplayData.PacketFrame move = ReplayPacketCodec.encode(43, (Packet<?>) ctor.newInstance());
                    if (ReplayPacketCodec.decode(move).getClass() != type) throw new AssertionError("Nested packet mismatch");
                }
            }
            try {
                ReplayPacketCodec.decode(new ReplayData.PacketFrame(0, "java.lang.String", new byte[0]));
                throw new AssertionError("Unknown packet accepted");
            } catch (IllegalArgumentException expected) { }
            java.nio.file.Files.writeString(java.nio.file.Path.of(System.getProperty("mellow.smokeResult")), "PASS");
            org.apache.logging.log4j.LogManager.getLogger("MellowTests").info("MELLOW CLIENT SMOKE PASS");
        } catch (Throwable failure) {
            org.apache.logging.log4j.LogManager.getLogger("MellowTests").error("MELLOW CLIENT SMOKE FAIL", failure);
        } finally {
            Minecraft.getMinecraft().shutdown();
        }
    }

    private void verifyPlatformIntegration() {
        String[] completions = org.polyfrost.oneconfig.internal.legacy.command.ClientCommandInternals
            .getCompletions("/mel").join();
        if (!java.util.Arrays.asList(completions).contains("/mellow"))
            throw new AssertionError("Mellow commands missing from OneConfig dispatcher");
        for (String name : new String[]{"Accept Request", "Deny Request"}) {
            long count = java.util.Arrays.stream(Minecraft.getMinecraft().gameSettings.keyBindings)
                .filter(binding -> name.equals(binding.getKeyDescription())).count();
            if (count != 1) throw new AssertionError("Expected one registered binding for " + name + ", got " + count);
        }
    }

    static void verifyLabel(Minecraft mc) throws ReflectiveOperationException {
        var render = net.minecraft.client.renderer.entity.Render.class;
        java.lang.reflect.Field vertices;
        try {
            vertices = render.getDeclaredField("polynametag$vertexData");
        } catch (NoSuchFieldException olderRenderer) {
            return; // Only the newer renderer buffers packed vertices.
        }
        vertices.setAccessible(true);
        var draw = render.getDeclaredMethod("renderLivingLabel", net.minecraft.entity.Entity.class,
            String.class, double.class, double.class, double.class, int.class);
        draw.setAccessible(true);
        var rm = mc.getRenderManager();
        var viewer = rm.livingPlayer;
        var board = mc.theWorld.getScoreboard();
        var team = board.createTeam("label-test");
        team.setNamePrefix("§c");
        board.addPlayerToTeam(mc.thePlayer.getName(), team.getRegisteredName());
        var config = Mellow.config;
        boolean enabled = config.coloredNametagBackgrounds;
        boolean compat = config.coloredNametagAffectPolyNametag;
        try {
            rm.cacheActiveRenderInfo(mc.theWorld, mc.fontRendererObj, mc.thePlayer, null, mc.gameSettings, 0f);
            var renderer = rm.getEntityRenderObject(mc.thePlayer);
            config.coloredNametagBackgrounds = true;
            config.coloredNametagAffectPolyNametag = false;
            draw.invoke(renderer, mc.thePlayer, "Test", 0d, 0d, 0d, 64);
            int original = ((int[]) vertices.get(null))[3];
            config.coloredNametagAffectPolyNametag = true;
            draw.invoke(renderer, mc.thePlayer, "Test", 0d, 0d, 0d, 64);
            int actual = ((int[]) vertices.get(null))[3];
            var color = com.roxiun.mellow.util.hitbox.TeamHitboxColorResolver.resolveTeamHitboxColor(mc.thePlayer, config, 255);
            int abgr = (original & 0xff000000) | (color.getBlue() << 16) | (color.getGreen() << 8) | color.getRed();
            if (actual != abgr || actual == original)
                throw new AssertionError("Direct player label lost team colour or opacity");
            team.setNamePrefix("");
            draw.invoke(renderer, mc.thePlayer, "Test", 0d, 0d, 0d, 64);
            if (((int[]) vertices.get(null))[3] != original)
                throw new AssertionError("Team colour leaked to an uncoloured label");
        } finally {
            board.removeTeam(team);
            rm.livingPlayer = viewer;
            config.coloredNametagBackgrounds = enabled;
            config.coloredNametagAffectPolyNametag = compat;
        }
    }

    private int polyBackground() throws ReflectiveOperationException {
        var renderer = org.polyfrost.polynametag.client.NametagRenderer.class;
        try {
            return (int) renderer.getMethod("backgroundColor", int.class).invoke(null, 0x40000000);
        } catch (NoSuchMethodException legacyMethodAbsent) {
            var resolve = renderer.getMethod("resolve", int.class, boolean.class, int.class,
                boolean.class, float.class, float.class, float.class);
            var style = resolve.invoke(null, -1, false, 0x40000000, false, 0f, 0f, 40f);
            return (int) style.getClass().getMethod("getBackgroundColor").invoke(style);
        }
    }

    private void verifyNametags() throws ReflectiveOperationException {
        var config = Mellow.config;
        boolean backgrounds = config.coloredNametagBackgrounds;
        boolean compatibility = config.coloredNametagAffectPolyNametag;
        try {
            config.coloredNametagBackgrounds = true;
            config.coloredNametagAffectPolyNametag = false;
            int original = polyBackground();
            com.roxiun.mellow.util.nametag.NametagRenderContext.setColor(
                new com.roxiun.mellow.util.RgbaColor(18, 52, 86, 255));
            if (polyBackground() != original)
                throw new AssertionError("Disabled PolyNametag integration changed the background");
            config.coloredNametagAffectPolyNametag = true;
            int changed = polyBackground();
            if (changed != ((original & 0xff000000) | 0x123456))
                throw new AssertionError("PolyNametag lost team color or original opacity");
            com.roxiun.mellow.util.nametag.NametagRenderContext.clear();
            if (polyBackground() != original)
                throw new AssertionError("Nametag state leaked to unrelated labels");
        } finally {
            com.roxiun.mellow.util.nametag.NametagRenderContext.clear();
            config.coloredNametagBackgrounds = backgrounds;
            config.coloredNametagAffectPolyNametag = compatibility;
        }
    }
}
