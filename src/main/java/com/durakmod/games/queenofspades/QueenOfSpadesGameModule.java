package com.durakmod.games.queenofspades;

import com.durakmod.DurakMod;
import com.durakmod.core.catalog.CardGameDescriptor;
import com.durakmod.core.catalog.GameCatalogRegistry;
import com.durakmod.core.table.TableGameRegistry;
import com.durakmod.games.queenofspades.common.QosGameDefinition;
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
                "gui.durakmod.game.queen_of_spades.title",
                "gui.durakmod.game.queen_of_spades.players",
                "gui.durakmod.game.queen_of_spades.short_desc",
                List.of(
                        new CardGameDescriptor.RuleSection(
                                "gui.durakmod.rules.section.goal",
                                "gui.durakmod.game.queen_of_spades.rules.goal"),
                        new CardGameDescriptor.RuleSection(
                                "gui.durakmod.rules.section.setup",
                                "gui.durakmod.game.queen_of_spades.rules.setup"),
                        new CardGameDescriptor.RuleSection(
                                "gui.durakmod.rules.section.turn_steps",
                                "gui.durakmod.game.queen_of_spades.rules.turn_steps"),
                        new CardGameDescriptor.RuleSection(
                                "gui.durakmod.rules.section.mechanics",
                                "gui.durakmod.game.queen_of_spades.rules.mechanics"),
                        new CardGameDescriptor.RuleSection(
                                "gui.durakmod.rules.section.settings",
                                "gui.durakmod.game.queen_of_spades.rules.settings")
                ),
                ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "textures/gui/games/queen_of_spades.png"),
                true,
                2,
                6,
                List.of(
                        new CardGameDescriptor.GameSettingEntry("deck", "gui.durakmod.setting.deck_36", true),
                        new CardGameDescriptor.GameSettingEntry("pairs", "gui.durakmod.setting.pairs_color", true),
                        new CardGameDescriptor.GameSettingEntry("auto_discard", "gui.durakmod.setting.auto_discard_on", true),
                        new CardGameDescriptor.GameSettingEntry("mode", "gui.durakmod.setting.qos_classic", true)
                )
        ));
    }
}
