package com.durakmod.core.catalog;

import com.durakmod.DurakMod;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Ordered catalog of card games shown in the table lobby showcase.
 * New games automatically appear in the showcase and rules modal when registered here.
 */
public final class GameCatalogRegistry {
    public static final ResourceLocation QUEEN_OF_SPADES_ID =
            ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "queen_of_spades");
    public static final ResourceLocation CHEST_ID =
            ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "chest");

    private static final Map<ResourceLocation, CardGameDescriptor> CATALOG = new LinkedHashMap<>();

    private GameCatalogRegistry() {
    }

    public static synchronized void register(CardGameDescriptor descriptor) {
        Objects.requireNonNull(descriptor, "descriptor");
        CATALOG.put(Objects.requireNonNull(descriptor.id(), "descriptor.id()"), descriptor);
    }

    @Nullable
    public static synchronized CardGameDescriptor get(ResourceLocation id) {
        return CATALOG.get(id);
    }

    public static synchronized List<CardGameDescriptor> all() {
        return Collections.unmodifiableList(new ArrayList<>(CATALOG.values()));
    }

    @Nullable
    public static synchronized CardGameDescriptor getByIndex(int index) {
        if (CATALOG.isEmpty()) {
            return null;
        }
        int clamped = Math.max(0, Math.min(CATALOG.size() - 1, index));
        int i = 0;
        for (CardGameDescriptor d : CATALOG.values()) {
            if (i == clamped) {
                return d;
            }
            i++;
        }
        return null;
    }

    public static synchronized int indexOf(ResourceLocation id) {
        int i = 0;
        for (ResourceLocation key : CATALOG.keySet()) {
            if (key.equals(id)) {
                return i;
            }
            i++;
        }
        return -1;
    }

    public static void registerUpcomingShowcaseGames() {
        register(new CardGameDescriptor(
                QUEEN_OF_SPADES_ID,
                "gui.durakmod.game.queen_of_spades.title",
                "gui.durakmod.game.queen_of_spades.players",
                "gui.durakmod.game.queen_of_spades.short_desc",
                List.of(
                        new CardGameDescriptor.RuleSection(
                                "gui.durakmod.rules.section.about",
                                "gui.durakmod.game.queen_of_spades.rules.about"),
                        new CardGameDescriptor.RuleSection(
                                "gui.durakmod.rules.section.gameplay",
                                "gui.durakmod.game.queen_of_spades.rules.gameplay"),
                        new CardGameDescriptor.RuleSection(
                                "gui.durakmod.rules.section.win_loss",
                                "gui.durakmod.game.queen_of_spades.rules.win_loss"),
                        new CardGameDescriptor.RuleSection(
                                "gui.durakmod.rules.section.settings",
                                "gui.durakmod.game.queen_of_spades.rules.settings")
                ),
                ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "textures/gui/games/queen_of_spades.png"),
                false,
                2,
                6,
                List.of(
                        new CardGameDescriptor.GameSettingEntry("deck_36", "gui.durakmod.setting.deck_36", false),
                        new CardGameDescriptor.GameSettingEntry("passing", "gui.durakmod.setting.queen_passing", false),
                        new CardGameDescriptor.GameSettingEntry("coming_soon", "gui.durakmod.setting.in_dev", false)
                )
        ));

        register(new CardGameDescriptor(
                CHEST_ID,
                "gui.durakmod.game.chest.title",
                "gui.durakmod.game.chest.players",
                "gui.durakmod.game.chest.short_desc",
                List.of(
                        new CardGameDescriptor.RuleSection(
                                "gui.durakmod.rules.section.about",
                                "gui.durakmod.game.chest.rules.about"),
                        new CardGameDescriptor.RuleSection(
                                "gui.durakmod.rules.section.gameplay",
                                "gui.durakmod.game.chest.rules.gameplay"),
                        new CardGameDescriptor.RuleSection(
                                "gui.durakmod.rules.section.win_loss",
                                "gui.durakmod.game.chest.rules.win_loss"),
                        new CardGameDescriptor.RuleSection(
                                "gui.durakmod.rules.section.settings",
                                "gui.durakmod.game.chest.rules.settings")
                ),
                ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "textures/gui/games/chest.png"),
                false,
                2,
                6,
                List.of(
                        new CardGameDescriptor.GameSettingEntry("deck_36", "gui.durakmod.setting.deck_36", false),
                        new CardGameDescriptor.GameSettingEntry("sets_4", "gui.durakmod.setting.chest_sets", false),
                        new CardGameDescriptor.GameSettingEntry("coming_soon", "gui.durakmod.setting.in_dev", false)
                )
        ));
    }
}
