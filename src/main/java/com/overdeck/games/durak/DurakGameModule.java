package com.overdeck.games.durak;

import com.overdeck.OverdeckMod;
import com.overdeck.core.catalog.CardGameDescriptor;
import com.overdeck.core.catalog.GameCatalogRegistry;
import com.overdeck.core.table.TableGameRegistry;
import com.overdeck.games.durak.common.DurakGameDefinition;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Common entrypoint for the Durak card game module.
 */
public final class DurakGameModule {
    public static final ResourceLocation GAME_ID =
            ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "durak");

    private DurakGameModule() {
    }

    public static void register() {
        TableGameRegistry.register(new DurakGameDefinition());
        GameCatalogRegistry.register(new CardGameDescriptor(
                GAME_ID,
                "gui.overdeck.game.durak.title",
                "gui.overdeck.game.durak.players",
                "gui.overdeck.game.durak.short_desc",
                List.of(
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.goal",
                                "gui.overdeck.game.durak.rules.goal"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.setup",
                                "gui.overdeck.game.durak.rules.setup"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.turn_steps",
                                "gui.overdeck.game.durak.rules.turn_steps"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.mechanics",
                                "gui.overdeck.game.durak.rules.mechanics"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.settings",
                                "gui.overdeck.game.durak.rules.settings"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.chips",
                                "gui.overdeck.game.durak.rules.chips")
                ),
                ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "textures/gui/games/durak.png"),
                true,
                2,
                6,
                List.of(
                        new CardGameDescriptor.GameSettingEntry("mode", "gui.overdeck.mode.podkidnoy", true),
                        new CardGameDescriptor.GameSettingEntry("teams", "gui.overdeck.setting.teams_ffa", true),
                        new CardGameDescriptor.GameSettingEntry("bluff", "gui.overdeck.setting.bluff_on", true),
                        new CardGameDescriptor.GameSettingEntry("epolets", "gui.overdeck.setting.epolets_on", true),
                        new CardGameDescriptor.GameSettingEntry("deck", "gui.overdeck.setting.deck_36", false)
                )
        ));
    }
}
