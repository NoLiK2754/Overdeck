package com.overdeck.games.kozel;

import com.overdeck.OverdeckMod;
import com.overdeck.core.catalog.CardGameDescriptor;
import com.overdeck.core.catalog.GameCatalogRegistry;
import com.overdeck.core.table.TableGameRegistry;
import com.overdeck.games.kozel.common.KozelGameDefinition;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Common entrypoint for the 24-card Russian "Kozel" (without 7, 8, 9) card game module.
 */
public final class KozelGameModule {
    public static final ResourceLocation GAME_ID = GameCatalogRegistry.KOZEL_ID;

    private KozelGameModule() {
    }

    public static void register() {
        TableGameRegistry.register(new KozelGameDefinition());
        GameCatalogRegistry.register(new CardGameDescriptor(
                GAME_ID,
                "gui.overdeck.game.kozel.title",
                "gui.overdeck.game.kozel.players",
                "gui.overdeck.game.kozel.short_desc",
                List.of(
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.goal",
                                "gui.overdeck.game.kozel.rules.goal"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.setup",
                                "gui.overdeck.game.kozel.rules.setup"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.turn_steps",
                                "gui.overdeck.game.kozel.rules.turn_steps"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.mechanics",
                                "gui.overdeck.game.kozel.rules.mechanics"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.settings",
                                "gui.overdeck.game.kozel.rules.settings"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.chips",
                                "gui.overdeck.game.kozel.rules.chips")
                ),
                ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "textures/gui/games/kozel.png"),
                true,
                1,
                4,
                List.of(
                        new CardGameDescriptor.GameSettingEntry("score_limit", "gui.overdeck.setting.kozel_limit_12", true),
                        new CardGameDescriptor.GameSettingEntry("teams", "gui.overdeck.setting.kozel_teams_swap", true)
                )
        ));
    }
}
