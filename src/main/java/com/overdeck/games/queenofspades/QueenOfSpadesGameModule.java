package com.overdeck.games.queenofspades;

import com.overdeck.OverdeckMod;
import com.overdeck.core.catalog.CardGameDescriptor;
import com.overdeck.core.catalog.GameCatalogRegistry;
import com.overdeck.core.table.TableGameRegistry;
import com.overdeck.games.queenofspades.common.QosGameDefinition;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Common entrypoint for the Queen of Spades (Old Maid) card game module.
 */
public final class QueenOfSpadesGameModule {
    public static final ResourceLocation GAME_ID = GameCatalogRegistry.QUEEN_OF_SPADES_ID;

    private QueenOfSpadesGameModule() {
    }

    public static void register() {
        TableGameRegistry.register(new QosGameDefinition());
        GameCatalogRegistry.register(new CardGameDescriptor(
                GAME_ID,
                "gui.overdeck.game.queen_of_spades.title",
                "gui.overdeck.game.queen_of_spades.players",
                "gui.overdeck.game.queen_of_spades.short_desc",
                List.of(
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.goal",
                                "gui.overdeck.game.queen_of_spades.rules.goal"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.setup",
                                "gui.overdeck.game.queen_of_spades.rules.setup"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.turn_steps",
                                "gui.overdeck.game.queen_of_spades.rules.turn_steps"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.mechanics",
                                "gui.overdeck.game.queen_of_spades.rules.mechanics"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.settings",
                                "gui.overdeck.game.queen_of_spades.rules.settings"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.chips",
                                "gui.overdeck.game.queen_of_spades.rules.chips")
                ),
                ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "textures/gui/games/queen_of_spades.png"),
                true,
                2,
                6,
                List.of(
                        new CardGameDescriptor.GameSettingEntry("deck", "gui.overdeck.setting.deck_36", true),
                        new CardGameDescriptor.GameSettingEntry("pairs", "gui.overdeck.setting.pairs_color", true),
                        new CardGameDescriptor.GameSettingEntry("auto_discard", "gui.overdeck.setting.auto_discard_on", true),
                        new CardGameDescriptor.GameSettingEntry("mode", "gui.overdeck.setting.qos_classic", true)
                )
        ));
    }
}
