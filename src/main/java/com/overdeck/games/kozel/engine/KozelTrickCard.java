package com.overdeck.games.kozel.engine;

import com.overdeck.core.card.Card;

import java.util.UUID;

/**
 * A single card played into the current trick on the table.
 */
public record KozelTrickCard(int seatIndex, UUID playerUuid, Card card) {
}
