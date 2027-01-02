package com.overdeck.games.chest;

import com.overdeck.OverdeckMod;
import com.overdeck.core.catalog.CardGameDescriptor;
import com.overdeck.core.catalog.GameCatalogRegistry;
import com.overdeck.core.table.TableGameRegistry;
import com.overdeck.games.chest.common.ChestGameDefinition;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Common entrypoint for the Sunduchok (Chest / Go Fish) card game module.
 */
public final class ChestGameModule {
    public static final ResourceLocation GAME_ID = GameCatalogRegistry.CHEST_ID;

    private ChestGameModule() {
    }

    public static void register() {
        TableGameRegistry.register(new ChestGameDefinition());
        GameCatalogRegistry.register(new CardGameDescriptor(
                GAME_ID,
                "gui.overdeck.game.chest.title",
                "gui.overdeck.game.chest.players",
                "gui.overdeck.game.chest.short_desc",
                List.of(
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.goal",
                                "gui.overdeck.game.chest.rules.goal"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.setup",
                                "gui.overdeck.game.chest.rules.setup"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.turn_steps",
                                "gui.overdeck.game.chest.rules.turn_steps"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.mechanics",
                                "gui.overdeck.game.chest.rules.mechanics"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.settings",
                                "gui.overdeck.game.chest.rules.settings"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.chips",
                                "gui.overdeck.game.chest.rules.chips")
                ),
                ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "textures/gui/games/chest.png"),
                true,
                2,
                6,
                List.of(
                        new CardGameDescriptor.GameSettingEntry("deck", "gui.overdeck.setting.deck_36", true),
                        new CardGameDescriptor.GameSettingEntry("mode", "gui.overdeck.setting.chest_mode_classic", true),
                        new CardGameDescriptor.GameSettingEntry("lucky_draw", "gui.overdeck.setting.chest_lucky_draw_off", true)
                )
        ));
    }
}
