package com.durakmod.core.catalog;

import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Common (server-safe, zero client/rendering imports) descriptor of a card game
 * displayed in the table lobby showcase and full-rules modal.
 */
public record CardGameDescriptor(
        ResourceLocation id,
        String titleKey,
        String playersRangeKey,
        String shortDescriptionKey,
        List<RuleSection> fullRulesSections,
        ResourceLocation iconTexture,
        boolean playable,
        int minPlayers,
        int maxPlayers,
        List<GameSettingEntry> settings
) {
    public record RuleSection(String headingKey, String bodyKey) {
    }

    public record GameSettingEntry(String id, String defaultLabelKey, boolean interactive) {
    }
}
