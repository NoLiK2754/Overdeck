package com.overdeck.games.poker;

import com.overdeck.OverdeckMod;
import com.overdeck.core.catalog.CardGameDescriptor;
import com.overdeck.core.catalog.GameCatalogRegistry;
import com.overdeck.core.table.TableGameRegistry;
import com.overdeck.games.poker.common.PokerGameDefinition;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Common entrypoint for the Texas Hold'em Poker game module.
 */
public final class PokerGameModule {
    public static final ResourceLocation GAME_ID = GameCatalogRegistry.POKER_ID;

    private PokerGameModule() {
    }

    public static void register() {
        TableGameRegistry.register(new PokerGameDefinition());
        GameCatalogRegistry.register(new CardGameDescriptor(
                GAME_ID,
                "gui.overdeck.game.poker.title",
                "gui.overdeck.game.poker.players",
                "gui.overdeck.game.poker.short_desc",
                List.of(
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.goal",
                                "gui.overdeck.game.poker.rules.goal"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.setup",
                                "gui.overdeck.game.poker.rules.setup"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.turn_steps",
                                "gui.overdeck.game.poker.rules.turn_steps"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.mechanics",
                                "gui.overdeck.game.poker.rules.mechanics"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.settings",
                                "gui.overdeck.game.poker.rules.settings")
                ),
                ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "textures/gui/games/poker.png"),
                true,
                2,
                6,
                List.of(
                        new CardGameDescriptor.GameSettingEntry("mode", "gui.overdeck.poker.mode.cash", true),
                        new CardGameDescriptor.GameSettingEntry("stack", "gui.overdeck.poker.stack.1000", true),
                        new CardGameDescriptor.GameSettingEntry("blinds", "gui.overdeck.poker.blinds.10_20", true),
                        new CardGameDescriptor.GameSettingEntry("helper", "gui.overdeck.poker.helper.standard", true)
                )
        ));
    }
}
