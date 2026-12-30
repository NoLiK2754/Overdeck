package com.overdeck.core.catalog;

import com.overdeck.OverdeckMod;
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
            ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "queen_of_spades");
    public static final ResourceLocation DEVYATKA_ID =
            ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "devyatka");
    public static final ResourceLocation CHEST_ID =
            ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "chest");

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
                CHEST_ID,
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
                                "gui.overdeck.game.chest.rules.settings")
                ),
                ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "textures/gui/games/chest.png"),
                false,
                2,
                6,
                List.of(
                        new CardGameDescriptor.GameSettingEntry("deck_36", "gui.overdeck.setting.deck_36", false),
                        new CardGameDescriptor.GameSettingEntry("sets_4", "gui.overdeck.setting.chest_sets", false),
                        new CardGameDescriptor.GameSettingEntry("coming_soon", "gui.overdeck.setting.in_dev", false)
                )
        ));
    }
}
