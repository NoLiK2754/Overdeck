package com.durakmod.games.durak;

import com.durakmod.DurakMod;
import com.durakmod.core.catalog.CardGameDescriptor;
import com.durakmod.core.catalog.GameCatalogRegistry;
import com.durakmod.core.table.TableGameRegistry;
import com.durakmod.games.durak.common.DurakGameDefinition;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Common entrypoint for the Durak card game module.
 */
public final class DurakGameModule {
    public static final ResourceLocation GAME_ID =
            ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "durak");

    private DurakGameModule() {
    }

    public static void register() {
        TableGameRegistry.register(new DurakGameDefinition());
        GameCatalogRegistry.register(new CardGameDescriptor(
                GAME_ID,
                "gui.durakmod.game.durak.title",
                "gui.durakmod.game.durak.players",
                "gui.durakmod.game.durak.short_desc",
                List.of(
                        new CardGameDescriptor.RuleSection(
                                "gui.durakmod.rules.section.about",
                                "gui.durakmod.game.durak.rules.about"),
                        new CardGameDescriptor.RuleSection(
                                "gui.durakmod.rules.section.gameplay",
                                "gui.durakmod.game.durak.rules.gameplay"),
                        new CardGameDescriptor.RuleSection(
                                "gui.durakmod.rules.section.win_loss",
                                "gui.durakmod.game.durak.rules.win_loss"),
                        new CardGameDescriptor.RuleSection(
                                "gui.durakmod.rules.section.settings",
                                "gui.durakmod.game.durak.rules.settings")
                ),
                ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "textures/gui/games/durak.png"),
                true,
                2,
                6,
                List.of(
                        new CardGameDescriptor.GameSettingEntry("mode", "gui.durakmod.mode.podkidnoy", true),
                        new CardGameDescriptor.GameSettingEntry("bluff", "gui.durakmod.setting.bluff_on", true),
                        new CardGameDescriptor.GameSettingEntry("epolets", "gui.durakmod.setting.epolets_on", true),
                        new CardGameDescriptor.GameSettingEntry("deck", "gui.durakmod.setting.deck_36", false)
                )
        ));
    }
}
