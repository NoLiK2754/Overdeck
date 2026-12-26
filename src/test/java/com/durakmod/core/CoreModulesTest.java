package com.durakmod.core;

import com.durakmod.core.card.Card;
import com.durakmod.core.card.Deck;
import com.durakmod.core.lobby.BotIdentityRegistry;
import com.durakmod.core.lobby.SeatPlayerInfo;
import com.durakmod.core.media.AudioErrorClassifier;
import com.durakmod.core.media.DirectStreamResolver;
import com.durakmod.core.media.RadioSlotTracker;
import com.durakmod.core.media.YoutubeUrlValidator;
import org.junit.jupiter.api.Test;

import java.net.SocketTimeoutException;
import java.net.URI;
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
    void youtubeUrlValidator_normalizesYouTubeAndAcceptsDirectHttpStreams() {
        assertEquals("", YoutubeUrlValidator.normalizeOrNull(null));
        assertEquals("", YoutubeUrlValidator.normalizeOrNull("  "));
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                YoutubeUrlValidator.normalizeOrNull("https://youtu.be/dQw4w9WgXcQ"));
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                YoutubeUrlValidator.normalizeOrNull("dQw4w9WgXcQ"));
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                YoutubeUrlValidator.normalizeOrNull("music.youtube.com/watch?v=dQw4w9WgXcQ&list=RD123"));
        assertTrue(YoutubeUrlValidator.isYouTubeUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"));
        assertTrue(YoutubeUrlValidator.isYouTubeUrl("https://youtu.be/dQw4w9WgXcQ"));

        assertEquals("https://cdn.example.com/audio/track.mp3",
                YoutubeUrlValidator.normalizeOrNull("https://cdn.example.com/audio/track.mp3"));
        assertEquals("http://radio.example.org:8000/stream.ogg",
                YoutubeUrlValidator.normalizeOrNull("http://radio.example.org:8000/stream.ogg"));
        assertEquals("https://radio.example.org/live.m3u",
                YoutubeUrlValidator.normalizeOrNull("https://radio.example.org/live.m3u"));
        assertEquals("https://radio.example.org/station.pls",
                YoutubeUrlValidator.normalizeOrNull("https://radio.example.org/station.pls"));
        assertFalse(YoutubeUrlValidator.isYouTubeUrl("https://cdn.example.com/audio/track.mp3"));

        // Malformed YouTube URLs and unsafe/invalid inputs must be rejected
        assertNull(YoutubeUrlValidator.normalizeOrNull("https://www.youtube.com/watch?v=short"));
        assertNull(YoutubeUrlValidator.normalizeOrNull("file:///C:/music/song.mp3"));
        assertNull(YoutubeUrlValidator.normalizeOrNull("ftp://files.example.com/song.mp3"));
        assertNull(YoutubeUrlValidator.normalizeOrNull("javascript:alert(1)"));
        assertNull(YoutubeUrlValidator.normalizeOrNull("not a valid url"));
        assertNull(YoutubeUrlValidator.normalizeOrNull("https://example.com/has space.mp3"));
        assertNull(YoutubeUrlValidator.normalizeOrNull("http://localhost:8080/stream.mp3"));
        assertNull(YoutubeUrlValidator.normalizeOrNull("https://example.com/" + "a".repeat(260)));
    }

    @Test
    void audioErrorClassifier_classifiesCommonFailureModes() {
        assertEquals(AudioErrorClassifier.ErrorKind.HTTP_403,
                AudioErrorClassifier.classify(null, "Server returned HTTP 403 Forbidden", 403));
        assertEquals(AudioErrorClassifier.ErrorKind.HTTP_403,
                AudioErrorClassifier.classify(new RuntimeException("wm_err:4560 HTTP error 403 Forbidden"), null, 0));
        assertEquals(AudioErrorClassifier.ErrorKind.HTTP_404,
                AudioErrorClassifier.classify(null, "Not Found", 404));
        assertEquals(AudioErrorClassifier.ErrorKind.HTTP_404,
                AudioErrorClassifier.classify(null, "HTTP 410 Gone", 410));
        assertEquals(AudioErrorClassifier.ErrorKind.UNSUPPORTED_CODEC,
                AudioErrorClassifier.classify(new RuntimeException("wm_err:4577 Failed to decode audio"), null, 0));
        assertEquals(AudioErrorClassifier.ErrorKind.UNSUPPORTED_CODEC,
                AudioErrorClassifier.classify(null, "Non multimedia content", 0));
        assertEquals(AudioErrorClassifier.ErrorKind.TIMEOUT_NETWORK,
                AudioErrorClassifier.classify(new SocketTimeoutException("Read timed out"), null, 0));
        assertEquals(AudioErrorClassifier.ErrorKind.TIMEOUT_NETWORK,
                AudioErrorClassifier.classify(null, "wm_err:4560 avformat_open_input failed", 0));
        assertEquals(AudioErrorClassifier.ErrorKind.UNKNOWN,
                AudioErrorClassifier.classify(new IllegalStateException("Something unexpected"), null, 0));

        assertEquals("HTTP 403", AudioErrorClassifier.extractShortCode(null, "Forbidden", 403));
        assertEquals("wm_err:4577",
                AudioErrorClassifier.extractShortCode(new RuntimeException("wm_err:4577 codec error"), null, 0));
    }

    @Test
    void directStreamResolver_parsesM3uHlsAndPlsPlaylists() {
        URI m3uBase = URI.create("https://radio.example.com/playlists/chill.m3u");
        String m3uBody = """
                #EXTM3U
                #EXTINF:-1,Chill Radio
                /streams/chill-128.mp3
                https://backup.example.com/chill.mp3
                """;
        assertEquals(URI.create("https://radio.example.com/streams/chill-128.mp3"),
                DirectStreamResolver.parseM3uFirstStream(m3uBody, m3uBase));

        URI hlsBase = URI.create("https://live.example.com/master.m3u8");
        String hlsBody = """
                #EXTM3U
                #EXT-X-VERSION:3
                #EXT-X-STREAM-INF:BANDWIDTH=128000
                audio_128.m3u8
                """;
        assertEquals(hlsBase, DirectStreamResolver.parseM3uFirstStream(hlsBody, hlsBase));

        URI plsBase = URI.create("https://radio.example.com/station.pls");
        String plsBody = """
                [playlist]
                NumberOfEntries=2
                File2=http://stream2.example.com:8000/live
                File1=https://stream1.example.com:8443/live.ogg
                Title1=Example Radio
                """;
        assertEquals(URI.create("https://stream1.example.com:8443/live.ogg"),
                DirectStreamResolver.parsePlsFirstStream(plsBody, plsBase));
    }

    @Test
    void radioSlotTracker_enforcesMaxSlotsAndLifecycle() {
        RadioSlotTracker<String> tracker = new RadioSlotTracker<>();
        assertEquals(0, tracker.size());

        // Acquiring 2 slots succeeds
        assertTrue(tracker.tryAcquire("radio-1"));
        assertTrue(tracker.tryAcquire("radio-2"));
        assertEquals(2, tracker.size());
        assertTrue(tracker.contains("radio-1"));
        assertTrue(tracker.contains("radio-2"));

        // 3rd distinct slot is rejected
        assertFalse(tracker.tryAcquire("radio-3"));
        assertFalse(tracker.contains("radio-3"));
        assertEquals(2, tracker.size());

        // Re-acquiring an existing slot succeeds (track switch)
        assertTrue(tracker.tryAcquire("radio-1"));
        assertEquals(2, tracker.size());

        // Releasing frees a slot
        tracker.release("radio-1");
        assertEquals(1, tracker.size());
        assertFalse(tracker.contains("radio-1"));
        assertTrue(tracker.tryAcquire("radio-3"));
        assertEquals(2, tracker.size());

        // retainIf removes invalid entries
        tracker.retainIf(key -> key.equals("radio-3"));
        assertEquals(1, tracker.size());
        assertFalse(tracker.contains("radio-2"));
        assertTrue(tracker.contains("radio-3"));

        // clear empties all
        tracker.clear();
        assertEquals(0, tracker.size());
        assertFalse(tracker.contains("radio-3"));
    }
}
