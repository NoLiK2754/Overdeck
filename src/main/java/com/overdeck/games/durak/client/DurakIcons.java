package com.overdeck.games.durak.client;

import com.overdeck.OverdeckMod;
import com.overdeck.games.durak.engine.DurakEpoletRank;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/**
 * Durak-specific icons: military epaulet ranks and the defender shield badge.
 */
final class DurakIcons {
    private static final ResourceLocation[] EPOLET_TEXTURES = new ResourceLocation[DurakEpoletRank.MAX_LEVEL];

    static {
        for (int i = 0; i < DurakEpoletRank.MAX_LEVEL; i++) {
            EPOLET_TEXTURES[i] = ResourceLocation.fromNamespaceAndPath(
                    OverdeckMod.MOD_ID, "textures/gui/epolets/epolet_" + (i + 1) + ".png");
        }
    }

    private DurakIcons() {
    }

    static void drawEpoletIcon(GuiGraphics graphics, int level, int x, int y, int size) {
        if (level <= 0) {
            return;
        }
        int idx = Math.max(0, Math.min(DurakEpoletRank.MAX_LEVEL - 1, level - 1));
        RenderSystem.enableBlend();
        graphics.blit(EPOLET_TEXTURES[idx], x, y, size, size, 0.0F, 0.0F, 16, 16, 16, 16);
    }

    static void drawShieldIcon(GuiGraphics graphics, int x, int y) {
        int rim = 0xFFB8EEFF;
        int body = 0xFF2E78B8;
        int shine = 0xFFE6FAFF;
        graphics.fill(x, y, x + 7, y + 1, rim);
        graphics.fill(x, y + 1, x + 7, y + 4, rim);
        graphics.fill(x + 1, y + 4, x + 6, y + 6, rim);
        graphics.fill(x + 2, y + 6, x + 5, y + 7, rim);
        graphics.fill(x + 3, y + 7, x + 4, y + 8, rim);

        graphics.fill(x + 1, y + 1, x + 6, y + 4, body);
        graphics.fill(x + 2, y + 4, x + 5, y + 6, body);
        graphics.fill(x + 3, y + 6, x + 4, y + 7, body);

        graphics.fill(x + 1, y + 1, x + 3, y + 3, shine);
        graphics.fill(x + 1, y + 3, x + 2, y + 4, shine);
    }
}
