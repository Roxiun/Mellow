package com.roxiun.mellow.feature.profileviewer;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.roxiun.mellow.api.hypixel.ProviderId;
import com.roxiun.mellow.api.hypixel.StatsProvider;
import com.roxiun.mellow.cache.PlayerCache;
import com.roxiun.mellow.cache.PlayerProfile;
import com.roxiun.mellow.net.AsyncExecutor;
import com.roxiun.mellow.net.MainThreadDispatcher;
import com.roxiun.mellow.stats.BedwarsMode;
import com.roxiun.mellow.stats.BedwarsPlayer;
import com.roxiun.mellow.stats.GameRegistry;
import com.roxiun.mellow.util.BedwarsStarFormatter;
import com.roxiun.mellow.util.ChatUtils;
import com.roxiun.mellow.util.UUIDUtils;
import java.awt.Desktop;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.IOException;
import java.net.URI;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EnumPlayerModelParts;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/** BedWars Profile Viewer screen with cached per-mode formatted strings and async player search. */
public final class PVGui extends GuiScreen {

    private static final int WIDTH = 430;
    private static final int HEIGHT = 224;
    private static final long SEARCH_COOLDOWN_MS = 5000L;
    private static final int SOCIAL_ICON_SIZE = 15;
    private static final int STATS_LINE_HEIGHT = 9;
    private static final int ALIGN_LEFT = -1;
    private static final int ALIGN_CENTER = 0;
    private static final int ALIGN_RIGHT = 1;
    private static final byte ALL_MODEL_PARTS_MASK = computeModelPartsMask();

    private static final ResourceLocation TEX_BG = new ResourceLocation("mellow:textures/gui/background.png");
    private static final ResourceLocation TEX_LEFT = new ResourceLocation("mellow:textures/gui/left_button.png");
    private static final ResourceLocation TEX_LEFT_DOWN = new ResourceLocation("mellow:textures/gui/left_button_pressed.png");
    private static final ResourceLocation TEX_RIGHT = new ResourceLocation("mellow:textures/gui/right_button.png");
    private static final ResourceLocation TEX_RIGHT_DOWN = new ResourceLocation("mellow:textures/gui/right_button_pressed.png");
    private static final ResourceLocation TEX_SEARCH = new ResourceLocation("mellow:textures/gui/search_bar.png");
    private static final ResourceLocation TEX_SEARCH_ACTIVE = new ResourceLocation("mellow:textures/gui/search_bar_active.png");

    private final PlayerCache playerCache;
    private final ProviderId providerId;
    private final PlayerProfile profile;
    private final PvSourceData sourceData;
    private final List<String> categories = BedwarsMode.categories();
    private final NumberFormat intFormat = NumberFormat.getNumberInstance(Locale.US);
    private final DecimalFormat dec2 = new DecimalFormat("#.##", DecimalFormatSymbols.getInstance(Locale.US));
    private final DecimalFormat dec1 = new DecimalFormat("#.#", DecimalFormatSymbols.getInstance(Locale.US));

    private BedwarsMode selectedMode;
    private int categoryIndex;
    private int panelX;
    private int panelY;
    private int leftBtnX;
    private int rightBtnX;
    private int btnY;
    private int searchX;
    private int searchY;

    // Pre-formatted strings rebuilt only when mode changes (zero per-frame format/BigDecimal churn).
    private String providerLabel;
    private String[] cornerLines;
    private String rankedName;
    private String levelLine;
    private String expLine;
    private String expBarLine;
    private String statsTitle;
    private String[] leftStatsLines;
    private String[] middleStatsLines;
    private String[] rightStatsLines;

    private String searchText;
    private boolean searchActive;
    private long lastCursorBlinkAt;
    private boolean cursorVisible = true;
    private long lastSearchAt;
    private String statusText = "";
    private int statusColor = 0xFFBBBBBB;
    private long statusUntil;

    private List<SocialButton> socialButtons = new ArrayList<>();
    private EntityOtherPlayerMP previewPlayer;
    private ResourceLocation loadedSkin;
    private String loadedSkinType;
    private boolean skinRequested;

    public PVGui(PlayerProfile profile, PvSourceData sourceData, ProviderId providerId, PlayerCache playerCache) {
        this(profile, sourceData, providerId, playerCache, BedwarsMode.OVERALL);
    }

    public PVGui(
        PlayerProfile profile,
        PvSourceData sourceData,
        ProviderId providerId,
        PlayerCache playerCache,
        BedwarsMode preferredMode
    ) {
        this.profile = profile;
        this.sourceData = sourceData == null ? PvSourceData.empty() : sourceData;
        this.providerId = providerId;
        this.playerCache = playerCache;
        this.selectedMode = preferredMode == null ? BedwarsMode.OVERALL : preferredMode;
        this.categoryIndex = Math.max(0, categories.indexOf(this.selectedMode.getCategory()));
        this.searchText = profile == null ? "" : profile.getName();
        rebuildStaticLines();
        rebuildModeLines();
    }

    private void rebuildStaticLines() {
        providerLabel = "§7Provider: §f" + (providerId == null ? "Unknown" : providerId.getDisplayName());
        cornerLines = new String[] {
            "§6NW Level: §f" + intFormat.format(sourceData.getNetworkLevel()),
            "§dKarma: §f" + intFormat.format(sourceData.getKarma()),
            "§9Gifted: §f" + intFormat.format(sourceData.getGifted()),
            "§eAP: §f" + intFormat.format(sourceData.getAchievementPoints())
        };
    }

    private void rebuildModeLines() {
        BedwarsPlayer player = profile.getStats(GameRegistry.BEDWARS);
        PvComputedStats s = PvComputedStats.from(sourceData, player, selectedMode);

        rankedName = player == null ? profile.getName() : player.getFormattedNameWithRank();
        String currentStar = BedwarsStarFormatter.format(Math.max(0, s.level));
        String nextStar = BedwarsStarFormatter.format(Math.max(0, s.level + 1));
        int bwExp = sourceData.getBedwarsExperience();
        levelLine = "§7Level: " + currentStar;
        expLine = "§7EXP Progress: §b" + intFormat.format(PvComputedStats.currentExpInLevel(bwExp))
            + "§7/§a" + intFormat.format(PvComputedStats.requiredExpForLevel(bwExp));
        expBarLine = currentStar + PvComputedStats.progressBar(bwExp) + nextStar;
        statsTitle = "§cBedWars §fStats §7(" + selectedMode.getFullName() + ")";

        leftStatsLines = new String[] {
            "§9" + intFormat.format(s.tokens) + " §fTokens",
            "§9" + intFormat.format(s.slumberTickets) + " §fTickets",
            "",
            "§a" + intFormat.format(s.wins) + " §fWins",
            "§a" + intFormat.format(s.kills) + " §fKills",
            "§a" + intFormat.format(s.finalKills) + " §fFinal Kills",
            "§a" + intFormat.format(s.beds) + " §fBeds Broken",
            "",
            "§e" + dec2.format(s.killsPerGame) + " §fKills/Game",
            "§b" + dec2.format(s.killsPerStar) + " §fKills/Star"
        };
        middleStatsLines = new String[] {
            "§9" + dec1.format(s.clutchRatePercent) + "% §fClutch Rate",
            "§9" + intFormat.format(s.gamesPlayed) + " §fGames Played",
            "",
            "§c" + intFormat.format(s.losses) + " §fLosses",
            "§c" + intFormat.format(s.deaths) + " §fDeaths",
            "§c" + intFormat.format(s.finalDeaths) + " §fFinal Deaths",
            "§c" + intFormat.format(s.bedsLost) + " §fBeds Lost",
            "",
            "§e" + dec2.format(s.finalsPerGame) + " §fFinals/Game",
            "§b" + dec2.format(s.finalsPerStar) + " §fFinals/Star"
        };
        rightStatsLines = new String[] {
            "§9" + dec1.format(s.winRatePercent) + "% §fWin Rate",
            "§9" + intFormat.format(s.skillIndex) + " §fSkill Index",
            "",
            "§d" + dec2.format(s.wlr) + " §fWLR",
            "§d" + dec2.format(s.kdr) + " §fKDR",
            "§d" + dec2.format(s.fkdr) + " §fFKDR",
            "§d" + dec2.format(s.bblr) + " §fBBLR",
            "",
            "§e" + dec2.format(s.bedsPerGame) + " §fBeds/Game",
            "§b" + dec2.format(s.bedsPerStar) + " §fBeds/Star"
        };
    }

    @Override
    public void initGui() {
        panelX = (width - WIDTH) / 2;
        panelY = (height - HEIGHT) / 2;
        leftBtnX = panelX + 123;
        rightBtnX = panelX + 276;
        btnY = panelY + 197;
        searchX = panelX + 10;
        searchY = panelY + 197;

        socialButtons = buildSocialButtons();
        lastCursorBlinkAt = System.currentTimeMillis();
        initPreviewPlayer();
    }

    @Override
    public void updateScreen() {
        long now = System.currentTimeMillis();
        if (searchActive && now - lastCursorBlinkAt >= 500L) {
            cursorVisible = !cursorVisible;
            lastCursorBlinkAt = now;
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();

        drawPanelTexture(TEX_BG);
        drawPanelTexture(isInside(mouseX, mouseY, leftBtnX, btnY, 146, 20) ? TEX_LEFT_DOWN : TEX_LEFT);
        drawPanelTexture(isInside(mouseX, mouseY, rightBtnX, btnY, 146, 20) ? TEX_RIGHT_DOWN : TEX_RIGHT);
        drawPanelTexture(searchActive || isInside(mouseX, mouseY, searchX, searchY, 103, 20) ? TEX_SEARCH_ACTIVE : TEX_SEARCH);

        if (previewPlayer != null) {
            int ex = panelX + 62;
            int ey = panelY + 146;
            drawEntityOnScreen(ex, ey, 64, (float) (ex - mouseX), (float) (ey - 40 - mouseY), previewPlayer);
        }

        int topCenterX = panelX + 216;
        int topStartY = panelY + 15;
        drawBoundedString(rankedName, topCenterX, topStartY, 170, 0xFFFFFF, 1.0F, 0.65F, ALIGN_CENTER);
        drawBoundedString(levelLine, topCenterX, topStartY + 12, 170, 0xFFFFFF, 1.0F, 0.65F, ALIGN_CENTER);
        drawBoundedString(expLine, topCenterX, topStartY + 24, 170, 0xFFFFFF, 1.0F, 0.65F, ALIGN_CENTER);
        drawBoundedString(expBarLine, topCenterX, topStartY + 36, 170, 0xFFFFFF, 1.0F, 0.55F, ALIGN_CENTER);

        drawBoundedString(providerLabel, panelX + WIDTH - 8, panelY + 6, 120, 0xFFFFFF, 1.0F, 0.75F, ALIGN_RIGHT);

        for (int i = 0; i < cornerLines.length; i++) {
            drawBoundedString(cornerLines[i], panelX + 323, panelY + 20 + i * 12, 97, 0xFFFFFF, 1.0F, 0.72F, ALIGN_LEFT);
        }

        drawSocialButtons(mouseX, mouseY);

        drawBoundedString(statsTitle, panelX + 205, panelY + 70, 220, 0xFFFFFF, 1.0F, 0.65F, ALIGN_CENTER);
        int baseY = panelY + 84;
        drawColumn(panelX + 130, baseY, leftStatsLines, 92);
        drawColumn(panelX + 229, baseY, middleStatsLines, 92);
        drawColumn(panelX + 327, baseY, rightStatsLines, 88);

        drawBoundedString("§f" + currentCategory(), leftBtnX + 73, btnY + 6, 136, 0xFFFFFF, 1.0F, 0.65F, ALIGN_CENTER);
        drawBoundedString("§f" + selectedMode.getFullName(), rightBtnX + 73, btnY + 6, 136, 0xFFFFFF, 1.0F, 0.65F, ALIGN_CENTER);

        String visibleSearch = fontRendererObj.trimStringToWidth(searchText, 93, true);
        String display = visibleSearch.isEmpty() && !searchActive ? "§7Search..." : "§f" + visibleSearch;
        fontRendererObj.drawStringWithShadow(display, searchX + 4, searchY + 6, 0xFFFFFF);
        if (searchActive && cursorVisible) {
            int cursorX = searchX + 4 + fontRendererObj.getStringWidth(visibleSearch);
            drawRect(cursorX, searchY + 4, cursorX + 1, searchY + 16, 0xFFFFFFFF);
        }

        if (!statusText.isEmpty() && System.currentTimeMillis() < statusUntil) {
            drawBoundedString(statusText, panelX + WIDTH / 2, panelY + HEIGHT - 11, WIDTH - 20, statusColor, 1.0F, 0.65F, ALIGN_CENTER);
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void drawColumn(int x, int y, String[] lines, int maxWidth) {
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].isEmpty()) {
                drawBoundedString(lines[i], x, y + i * STATS_LINE_HEIGHT, maxWidth, 0xFFFFFF, 0.825F, 0.72F, ALIGN_LEFT);
            }
        }
    }

    private void drawPanelTexture(ResourceLocation texture) {
        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GlStateManager.color(1F, 1F, 1F, 1F);
        mc.getTextureManager().bindTexture(texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);

        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(7, DefaultVertexFormats.POSITION_TEX);
        wr.pos(panelX, panelY + HEIGHT, 0.0D).tex(0.0D, 1.0D).endVertex();
        wr.pos(panelX + WIDTH, panelY + HEIGHT, 0.0D).tex(1.0D, 1.0D).endVertex();
        wr.pos(panelX + WIDTH, panelY, 0.0D).tex(1.0D, 0.0D).endVertex();
        wr.pos(panelX, panelY, 0.0D).tex(0.0D, 0.0D).endVertex();
        tess.draw();
        GlStateManager.disableBlend();
    }

    private void drawSocialButtons(int mouseX, int mouseY) {
        if (socialButtons.isEmpty()) {
            drawCenteredString(fontRendererObj, "§cNo Socials", panelX + 62, panelY + 183, 0xFFFFFF);
            return;
        }
        int totalWidth = SOCIAL_ICON_SIZE * socialButtons.size();
        int x = panelX + 62 - totalWidth / 2;
        int y = panelY + 182;

        SocialButton hoveredButton = null;
        for (SocialButton button : socialButtons) {
            button.x = x;
            button.y = y;
            boolean hovered = isInside(mouseX, mouseY, x, y, SOCIAL_ICON_SIZE, SOCIAL_ICON_SIZE);
            GlStateManager.color(1F, 1F, 1F, 1F);
            mc.getTextureManager().bindTexture(hovered && Mouse.isButtonDown(0) ? button.type.pressedTex : button.type.normalTex);
            drawModalRectWithCustomSizedTexture(x, y, 0F, 0F, SOCIAL_ICON_SIZE, SOCIAL_ICON_SIZE, SOCIAL_ICON_SIZE, SOCIAL_ICON_SIZE);
            if (hovered) {
                hoveredButton = button;
            }
            x += SOCIAL_ICON_SIZE;
        }
        if (hoveredButton != null) {
            String action = hoveredButton.type.copyOnly ? "copy" : "visit";
            List<String> lines = new ArrayList<>();
            lines.addAll(fontRendererObj.listFormattedStringToWidth(
                "§7Click to " + action + " §a" + profile.getName() + "§7's " + hoveredButton.type.prettyName + ".", 180
            ));
            lines.addAll(fontRendererObj.listFormattedStringToWidth(
                "§b" + (hoveredButton.type.copyOnly ? hoveredButton.value : ensureUrl(hoveredButton.value)), 180
            ));
            drawHoveringText(lines, mouseX, mouseY);
        }
    }

    @Override
    //? if ornithe {
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
    //?} else {
    /*protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
    *///?}
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (mouseButton != 0) return;

        if (isInside(mouseX, mouseY, leftBtnX, btnY, 146, 20)) {
            categoryIndex = (categoryIndex + 1) % categories.size();
            List<BedwarsMode> modes = BedwarsMode.modesForCategory(currentCategory());
            if (!modes.isEmpty()) {
                selectedMode = modes.get(0);
                rebuildModeLines();
            }
            playClick();
            return;
        }
        if (isInside(mouseX, mouseY, rightBtnX, btnY, 146, 20)) {
            List<BedwarsMode> modes = BedwarsMode.modesForCategory(currentCategory());
            if (!modes.isEmpty()) {
                selectedMode = modes.get((modes.indexOf(selectedMode) + 1) % modes.size());
                rebuildModeLines();
            }
            playClick();
            return;
        }
        if (isInside(mouseX, mouseY, searchX, searchY, 103, 20)) {
            searchActive = true;
            return;
        }
        searchActive = false;

        for (SocialButton button : socialButtons) {
            if (isInside(mouseX, mouseY, button.x, button.y, SOCIAL_ICON_SIZE, SOCIAL_ICON_SIZE)) {
                onSocialClick(button);
                break;
            }
        }
    }

    @Override
    //? if ornithe {
    protected void keyTyped(char typedChar, int keyCode) {
    //?} else {
    /*protected void keyTyped(char typedChar, int keyCode) throws IOException {
    *///?}
        if (!searchActive) {
            super.keyTyped(typedChar, keyCode);
            return;
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            searchActive = false;
        } else if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
            performSearch();
        } else if (keyCode == Keyboard.KEY_BACK) {
            if (!searchText.isEmpty()) {
                searchText = searchText.substring(0, searchText.length() - 1);
            }
        } else if ((Character.isLetterOrDigit(typedChar) || typedChar == '_') && searchText.length() < 16) {
            searchText += typedChar;
        }
    }

    private void performSearch() {
        String query = searchText == null ? "" : searchText.trim();
        if (query.isEmpty()) {
            setStatus("§cEnter a username.", 0xFFFF6666, 2000L);
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastSearchAt < SEARCH_COOLDOWN_MS) {
            setStatus("§cPlease wait before searching again.", 0xFFFF6666, 2000L);
            return;
        }
        lastSearchAt = now;
        setStatus("§aFetching profile for " + query + "...", 0xFFA8FFB0, 3000L);

        BedwarsMode modeToKeep = selectedMode;
        AsyncExecutor.getInstance().command(() -> {
            PlayerProfile newProfile = playerCache.getProfile(query);
            if (newProfile == null || newProfile.getStats(GameRegistry.BEDWARS) == null) {
                MainThreadDispatcher.run(() -> setStatus("§cFailed to fetch profile for " + query, 0xFFFF6666, 3000L));
                return;
            }
            JsonObject rawJson = playerCache.fetchRawJson(query);
            StatsProvider provider = playerCache.getSelectedProvider();
            ProviderId nextProvider = provider == null ? providerId : provider.getProviderId();
            PvSourceData parsed = PvDataParser.parse(rawJson, nextProvider);
            MainThreadDispatcher.run(() -> mc.displayGuiScreen(new PVGui(newProfile, parsed, nextProvider, playerCache, modeToKeep)));
        });
    }

    private void onSocialClick(SocialButton button) {
        if (button.type.copyOnly) {
            try {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(button.value), null);
                ChatUtils.sendMessage("§aCopied " + button.type.prettyName + " to clipboard.");
            } catch (Exception e) {
                ChatUtils.sendMessage("§cFailed to copy " + button.type.prettyName + ".");
            }
            return;
        }
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().browse(new URI(ensureUrl(button.value)));
            } else {
                ChatUtils.sendMessage("§eDesktop browsing is not supported on this system.");
            }
        } catch (Exception e) {
            ChatUtils.sendMessage("§cFailed to open " + button.type.prettyName + ".");
        }
    }

    private void initPreviewPlayer() {
        UUID profileUuid = UUIDUtils.tryFromString(profile.getUuid());
        if (previewPlayer == null && mc.theWorld != null) {
            UUID previewUuid = profileUuid == null ? new UUID(0L, 0L) : profileUuid;
            GameProfile previewProfile = new GameProfile(previewUuid, profile.getName());
            EntityPlayer live = profileUuid == null ? null : mc.theWorld.getPlayerEntityByUUID(profileUuid);
            byte partsMask = live != null ? live.getDataWatcher().getWatchableObjectByte(10) : ALL_MODEL_PARTS_MASK;
            previewPlayer = new EntityOtherPlayerMP(mc.theWorld, previewProfile) {
                @Override public ResourceLocation getLocationSkin() { return loadedSkin == null ? super.getLocationSkin() : loadedSkin; }
                @Override public String getSkinType() { return loadedSkinType == null ? super.getSkinType() : loadedSkinType; }
            };
            previewPlayer.getDataWatcher().updateObject(10, partsMask);
        }
        if (!skinRequested && profileUuid != null && mc != null) {
            skinRequested = true;
            GameProfile base = new GameProfile(profileUuid, profile.getName());
            AsyncExecutor.getInstance().command(() -> {
                GameProfile hydrated = base;
                try {
                    if (mc.getSessionService() != null && (!base.isComplete() || !base.getProperties().containsKey("textures"))) {
                        GameProfile filled = mc.getSessionService().fillProfileProperties(base, false);
                        if (filled != null) hydrated = filled;
                    }
                } catch (Exception ignored) {}
                GameProfile resolved = hydrated;
                MainThreadDispatcher.run(() -> {
                    if (mc == null || mc.getSkinManager() == null) return;
                    try {
                        mc.getSkinManager().loadProfileTextures(resolved, (type, location, tex) -> {
                            if (type == MinecraftProfileTexture.Type.SKIN) {
                                loadedSkin = location;
                                loadedSkinType = tex != null && "slim".equalsIgnoreCase(tex.getMetadata("model")) ? "slim" : "default";
                            }
                        }, false);
                    } catch (Exception ignored) {}
                });
            });
        }
    }

    private void drawEntityOnScreen(int posX, int posY, int scale, float mouseX, float mouseY, EntityLivingBase entity) {
        GlStateManager.enableColorMaterial();
        GlStateManager.pushMatrix();
        GlStateManager.translate((float) posX, (float) posY, 60.0F);
        GlStateManager.scale((float) (-scale), (float) scale, (float) scale);
        GlStateManager.rotate(180.0F, 0.0F, 0.0F, 1.0F);
        float yawOff = entity.renderYawOffset;
        float yaw = entity.rotationYaw;
        float pitch = entity.rotationPitch;
        float prevHead = entity.prevRotationYawHead;
        float head = entity.rotationYawHead;
        GlStateManager.rotate(135.0F, 0.0F, 1.0F, 0.0F);
        RenderHelper.enableStandardItemLighting();
        GlStateManager.rotate(-135.0F, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotate(25.0F, 1.0F, 0.0F, 0.0F);
        entity.renderYawOffset = (float) Math.atan(mouseX / 40.0F) * 20.0F;
        entity.rotationYaw = (float) Math.atan(mouseX / 40.0F) * 40.0F;
        entity.rotationPitch = -((float) Math.atan(mouseY / 40.0F)) * 20.0F;
        entity.rotationYawHead = entity.rotationYaw;
        entity.prevRotationYawHead = entity.rotationYaw;
        RenderManager rm = mc.getRenderManager();
        rm.setPlayerViewY(180.0F);
        rm.setRenderShadow(false);
        rm.renderEntityWithPosYaw(entity, 0.0D, 0.0D, 0.0D, 0.0F, 1.0F);
        rm.setRenderShadow(true);
        entity.renderYawOffset = yawOff;
        entity.rotationYaw = yaw;
        entity.rotationPitch = pitch;
        entity.prevRotationYawHead = prevHead;
        entity.rotationYawHead = head;
        GlStateManager.popMatrix();
        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableRescaleNormal();
        GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GlStateManager.disableTexture2D();
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
    }

    private void drawBoundedString(
        String text,
        int anchorX,
        int y,
        int maxWidth,
        int color,
        float preferredScale,
        float minScale,
        int align
    ) {
        if (text == null || text.isEmpty()) return;
        float scale = preferredScale <= 0.0F ? 1.0F : preferredScale;
        int textWidth = fontRendererObj.getStringWidth(text);
        String drawn = text;
        if (maxWidth > 0 && textWidth > 0 && textWidth * scale > maxWidth) {
            float fit = (float) maxWidth / (float) textWidth;
            if (fit >= minScale) {
                scale = fit;
            } else {
                scale = Math.max(0.1F, minScale);
                drawn = clampWithEllipsis(text, Math.max(0, Math.round(maxWidth / scale)));
                textWidth = fontRendererObj.getStringWidth(drawn);
            }
        }
        int drawX = align == ALIGN_CENTER
            ? anchorX - Math.round((textWidth * scale) / 2.0F)
            : (align == ALIGN_RIGHT ? anchorX - Math.round(textWidth * scale) : anchorX);
        if (scale >= 0.999F) {
            fontRendererObj.drawStringWithShadow(drawn, drawX, y, color);
        } else {
            GlStateManager.pushMatrix();
            GlStateManager.scale(scale, scale, 1.0F);
            fontRendererObj.drawStringWithShadow(drawn, Math.round(drawX / scale), Math.round(y / scale), color);
            GlStateManager.popMatrix();
        }
    }

    private String clampWithEllipsis(String text, int maxWidth) {
        if (maxWidth <= 0) return "";
        if (fontRendererObj.getStringWidth(text) <= maxWidth) return text;
        String ellipsis = "§7...";
        int ew = fontRendererObj.getStringWidth(ellipsis);
        if (ew >= maxWidth) return ew == maxWidth ? ellipsis : "";
        String trimmed = fontRendererObj.trimStringToWidth(text, maxWidth - ew);
        while (trimmed.endsWith("§")) trimmed = trimmed.substring(0, trimmed.length() - 1);
        return trimmed.isEmpty() ? ellipsis : trimmed + ellipsis;
    }

    private List<SocialButton> buildSocialButtons() {
        List<SocialButton> buttons = new ArrayList<>();
        for (SocialType type : SocialType.values()) {
            String value = sourceData.social(type.key).trim();
            if (!value.isEmpty()) {
                buttons.add(new SocialButton(type, value));
            }
        }
        return buttons;
    }

    private void playClick() {
        if (mc.thePlayer != null) {
            mc.thePlayer.playSound("random.click", 0.5F, 2F);
        }
    }

    private void setStatus(String text, int color, long durationMs) {
        statusText = text == null ? "" : text;
        statusColor = color;
        statusUntil = System.currentTimeMillis() + Math.max(500L, durationMs);
    }

    private String currentCategory() {
        return categoryIndex >= 0 && categoryIndex < categories.size() ? categories.get(categoryIndex) : "Core Modes";
    }

    private static boolean isInside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static String ensureUrl(String value) {
        return value.startsWith("http://") || value.startsWith("https://") ? value : "https://" + value;
    }

    private static byte computeModelPartsMask() {
        int mask = 0;
        for (EnumPlayerModelParts part : EnumPlayerModelParts.values()) {
            if (part != EnumPlayerModelParts.CAPE) mask |= part.getPartMask();
        }
        return (byte) mask;
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private enum SocialType {
        TIKTOK("TIKTOK", "TikTok", false, "tiktok_logo"),
        TWITCH("TWITCH", "Twitch", false, "twitch_logo"),
        DISCORD("DISCORD", "Discord", true, "discord_logo"),
        HYPIXEL("HYPIXEL", "Hypixel", false, "hypixel_logo"),
        TWITTER("TWITTER", "Twitter", false, "twitter_logo"),
        YOUTUBE("YOUTUBE", "YouTube", false, "youtube_logo"),
        INSTAGRAM("INSTAGRAM", "Instagram", false, "instagram_logo");

        final String key;
        final String prettyName;
        final boolean copyOnly;
        final ResourceLocation normalTex;
        final ResourceLocation pressedTex;

        SocialType(String key, String prettyName, boolean copyOnly, String textureName) {
            this.key = key;
            this.prettyName = prettyName;
            this.copyOnly = copyOnly;
            this.normalTex = new ResourceLocation("mellow:textures/socials/" + textureName + ".png");
            this.pressedTex = new ResourceLocation("mellow:textures/socials/" + textureName + "_pressed.png");
        }
    }

    private static final class SocialButton {
        final SocialType type;
        final String value;
        int x;
        int y;

        SocialButton(SocialType type, String value) {
            this.type = type;
            this.value = value;
        }
    }
}
