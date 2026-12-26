package com.durakmod.core;

import com.durakmod.core.card.Card;
import com.durakmod.core.card.Deck;
import com.durakmod.core.lobby.BotIdentityRegistry;
import com.durakmod.core.lobby.SeatPlayerInfo;
import com.durakmod.core.media.YoutubeUrlValidator;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CoreModulesTest {

    @Test
    void deckStandard36_drawsAllUniqueCards() {
        Deck deck = Deck.standard36();
        assertEquals(Card.TOTAL_CARDS, deck.size());
        deck.shuffle(new Random(12345));
        Card bottom = deck.peekBottom();
        assertNotNull(bottom);
        Card first = deck.draw();
        assertNotNull(first);
        assertEquals(Card.TOTAL_CARDS - 1, deck.size());
        while (!deck.isEmpty()) {
            assertNotNull(deck.draw());
        }
        assertNull(deck.draw());
    }

    @Test
    void botIdentityRegistry_clampsAndIdentifiesBots() {
        UUID human = UUID.fromString("00000000-0000-0000-0000-000000000099");
        assertFalse(BotIdentityRegistry.isBotUuid(human));

        List<SeatPlayerInfo> seats = BotIdentityRegistry.buildEffectiveSeats(
                List.of(new SeatPlayerInfo(human, "Player")), 10, 6);
        assertEquals(6, seats.size());
        for (int i = 1; i < seats.size(); i++) {
            assertTrue(BotIdentityRegistry.isBotUuid(seats.get(i).uuid()));
        }
        assertTrue(BotIdentityRegistry.isBotUuid(BotIdentityRegistry.getSubBotUuid(0)));
    }

    @Test
    void youtubeUrlValidator_normalizesAndRejectsInvalid() {
        assertEquals("", YoutubeUrlValidator.normalizeOrNull("  "));
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                YoutubeUrlValidator.normalizeOrNull("https://youtu.be/dQw4w9WgXcQ"));
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                YoutubeUrlValidator.normalizeOrNull("dQw4w9WgXcQ"));
        assertNull(YoutubeUrlValidator.normalizeOrNull("https://example.com/watch?v=dQw4w9WgXcQ"));
    }
}
