package com.overdeck.games.devyatka;

import com.overdeck.OverdeckMod;
import com.overdeck.core.catalog.CardGameDescriptor;
import com.overdeck.core.catalog.GameCatalogRegistry;
import com.overdeck.core.table.TableGameRegistry;
import com.overdeck.games.devyatka.common.DevyatkaGameDefinition;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Common entrypoint for the Devyatka (Nines / Fantan) card game module.
 */
public final class DevyatkaGameModule {
    public static final ResourceLocation GAME_ID = GameCatalogRegistry.DEVYATKA_ID;

    private DevyatkaGameModule() {
    }

    public static void register() {
        TableGameRegistry.register(new DevyatkaGameDefinition());
        GameCatalogRegistry.register(new CardGameDescriptor(
                GAME_ID,
                "gui.overdeck.game.devyatka.title",
                "gui.overdeck.game.devyatka.players",
                "gui.overdeck.game.devyatka.short_desc",
                List.of(
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.goal",
                                "gui.overdeck.game.devyatka.rules.goal"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.setup",
                                "gui.overdeck.game.devyatka.rules.setup"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.turn_steps",
                                "gui.overdeck.game.devyatka.rules.turn_steps"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.mechanics",
                                "gui.overdeck.game.devyatka.rules.mechanics"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.settings",
                                "gui.overdeck.game.devyatka.rules.settings"),
                        new CardGameDescriptor.RuleSection(
                                "gui.overdeck.rules.section.chips",
                                "gui.overdeck.game.devyatka.rules.chips")
                ),
                ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "textures/gui/games/devyatka.png"),
                true,
                2,
                6,
                List.of(
                        new CardGameDescriptor.GameSettingEntry("deck", "gui.overdeck.setting.deck_36", true),
                        new CardGameDescriptor.GameSettingEntry("end_mode", "gui.overdeck.setting.devyatka_first_winner", true),
                        new CardGameDescriptor.GameSettingEntry("free_pass", "gui.overdeck.setting.devyatka_free_pass_off", true)
                )
        ));
    }
}
