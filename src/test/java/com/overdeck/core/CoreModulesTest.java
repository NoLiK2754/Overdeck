package com.overdeck.core;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Deck;
import com.overdeck.core.card.HandOrderState;
import com.overdeck.core.card.HandShuffler;
import com.overdeck.core.lobby.BotIdentityRegistry;
import com.overdeck.core.lobby.SeatPlayerInfo;
import com.overdeck.core.lobby.SeatRing;
import com.overdeck.core.lobby.SmartSeatPlanner;
import com.overdeck.core.lobby.TableHandHoverTracker;
import com.overdeck.core.lobby.TableSeatRegistry;
import com.overdeck.core.media.AudioErrorClassifier;
import com.overdeck.core.media.DirectStreamResolver;
import com.overdeck.core.media.RadioAudioBackend;
import com.overdeck.core.media.RadioSlotTracker;
import com.overdeck.core.media.YoutubeUrlValidator;
import com.overdeck.core.team.TeamRuleProfile;
import com.overdeck.core.util.ApproximateCardCount;
import com.overdeck.core.util.RimNameplateFormat;
import com.overdeck.core.util.TableSeatLayout;
import com.overdeck.core.util.TableTransformMath;
import org.junit.jupiter.api.Test;

import java.net.SocketTimeoutException;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CoreModulesTest {

    @Test
    void deckStandard36_drawsAllUniqueCards() {
        Deck deck = Deck.standard36();
        assertEquals(36, deck.size());
        deck.shuffle(new Random(12345));
        Card bottom = deck.peekBottom();
        assertNotNull(bottom);
        Card first = deck.draw();
        assertNotNull(first);
        assertEquals(35, deck.size());
        while (!deck.isEmpty()) {
            assertNotNull(deck.draw());
        }
        assertNull(deck.draw());
    }

    @Test
    void deckStandard52And24_andCardIdRoundTrip() {
        assertEquals(52, Card.TOTAL_CARDS);
        Deck deck52 = Deck.standard52();
        assertEquals(52, deck52.size());
        for (Card c : deck52.asList()) {
            assertEquals(c, Card.fromId(c.getId()));
        }
        Deck deck24 = Deck.standard24();
        assertEquals(24, deck24.size());
        assertTrue(deck24.asList().stream().allMatch(c -> c.rank().getValue() >= 9));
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
    void botIdentityRegistry_localizesCanonicalAndLegacyBotNames() {
        java.util.Map<String, String> en = java.util.Map.of(
                "gui.overdeck.bot.name.steve", "Bot Steve",
                "gui.overdeck.bot.name.alex", "Bot Alex",
                "gui.overdeck.bot.name.villager", "Bot Villager",
                "gui.overdeck.bot.name.golem", "Bot Golem",
                "gui.overdeck.bot.name.piglin", "Bot Piglin"
        );
        java.util.Map<String, String> ru = java.util.Map.of(
                "gui.overdeck.bot.name.steve", "Бот Стив",
                "gui.overdeck.bot.name.alex", "Бот Алекс",
                "gui.overdeck.bot.name.villager", "Бот Житель",
                "gui.overdeck.bot.name.golem", "Бот Голем",
                "gui.overdeck.bot.name.piglin", "Бот Пиглин"
        );

        SeatPlayerInfo bot0 = BotIdentityRegistry.getBotInfo(0);
        assertEquals("Bot Steve", bot0.name());
        assertEquals("Bot Steve", BotIdentityRegistry.localizeBotName(
                bot0.uuid(), "Бот Стив", en::get, (k, o) -> "Bot (" + o + ")"));
        assertEquals("Бот Стив", BotIdentityRegistry.localizeBotName(
                bot0.uuid(), "Bot Steve", ru::get, (k, o) -> "Бот (" + o + ")"));

        // Legacy Russian and canonical English raw names without UUID (e.g., status args / history)
        assertEquals("Bot Villager", BotIdentityRegistry.localizeBotName(
                null, "Бот Житель", en::get, (k, o) -> "Bot (" + o + ")"));
        assertEquals("Бот Пиглин", BotIdentityRegistry.localizeBotName(
                null, "Bot Piglin", ru::get, (k, o) -> "Бот (" + o + ")"));

        // Substitute bots & comma-separated tie lists
        assertEquals("Bot (NoLiK)", BotIdentityRegistry.localizeBotName(
                null, "Бот (NoLiK)", en::get, (k, o) -> "Bot (" + o + ")"));
        assertEquals("Бот (NoLiK)", BotIdentityRegistry.localizeBotName(
                null, BotIdentityRegistry.formatSubBotName("NoLiK"), ru::get, (k, o) -> "Бот (" + o + ")"));
        assertEquals("Bot Steve, Bot Alex", BotIdentityRegistry.localizeBotName(
                null, "Бот Стив, Бот Алекс", en::get, (k, o) -> "Bot (" + o + ")"));

        // Human names pass through untouched
        assertEquals("NoLiK2754", BotIdentityRegistry.localizeBotName(
                null, "NoLiK2754", en::get, (k, o) -> "Bot (" + o + ")"));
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
    void directStreamResolver_resolvesHttpAudioRedirectAndRejectsHtml() throws Exception {
        com.sun.net.httpserver.HttpServer server =
                com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        int port = server.getAddress().getPort();
        String base = "http://127.0.0.1:" + port;

        server.createContext("/audio.mp3", exchange -> {
            byte[] body = new byte[]{0x49, 0x44, 0x33};
            exchange.getResponseHeaders().set("Content-Type", "audio/mpeg");
            exchange.sendResponseHeaders(200, body.length);
            try (java.io.OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().set("Location", base + "/playlist.m3u");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/playlist.m3u", exchange -> {
            byte[] body = ("#EXTM3U\n" + base + "/audio.mp3\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "audio/x-mpegurl");
            exchange.sendResponseHeaders(200, body.length);
            try (java.io.OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        server.createContext("/page.html", exchange -> {
            byte[] body = "<html><body>Watch</body></html>".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            try (java.io.OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        server.start();
        try {
            DirectStreamResolver.ResolutionResult direct = DirectStreamResolver.resolve(base + "/audio.mp3");
            assertTrue(direct.success(), direct.errorDetail());
            assertEquals(URI.create(base + "/audio.mp3"), direct.finalUri());

            DirectStreamResolver.ResolutionResult redirected = DirectStreamResolver.resolve(base + "/redirect");
            assertTrue(redirected.success(), redirected.errorDetail());
            assertEquals(URI.create(base + "/audio.mp3"), redirected.finalUri());

            DirectStreamResolver.ResolutionResult html = DirectStreamResolver.resolve(base + "/page.html");
            assertFalse(html.success());
            assertEquals(AudioErrorClassifier.ErrorKind.UNSUPPORTED_CODEC, html.errorKind());
        } finally {
            server.stop(0);
        }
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

    @Test
    void tableTransformMath_snapsAllChairSlotsAndDiagonalTieBreakers() {
        // Verify all 6 fixed 5x3 TableChairSlots offsets (canonical NORTH)
        assertEquals(180.0F, TableTransformMath.snapAngleDegrees(-1, -2, TableTransformMath.CardinalFacing.SOUTH));
        assertEquals(180.0F, TableTransformMath.snapAngleDegrees(1, -2, TableTransformMath.CardinalFacing.SOUTH));
        assertEquals(90.0F, TableTransformMath.snapAngleDegrees(3, 0, TableTransformMath.CardinalFacing.WEST));
        assertEquals(0.0F, TableTransformMath.snapAngleDegrees(1, 2, TableTransformMath.CardinalFacing.NORTH));
        assertEquals(0.0F, TableTransformMath.snapAngleDegrees(-1, 2, TableTransformMath.CardinalFacing.NORTH));
        assertEquals(270.0F, TableTransformMath.snapAngleDegrees(-3, 0, TableTransformMath.CardinalFacing.EAST));

        // Diagonal tie-breaker (|abs(dx) - abs(dz)| < 0.05) uses chairFacing
        assertEquals(0.0F, TableTransformMath.snapAngleDegrees(1.5, 1.5, TableTransformMath.CardinalFacing.NORTH));
        assertEquals(90.0F, TableTransformMath.snapAngleDegrees(1.5, 1.5, TableTransformMath.CardinalFacing.WEST));
        assertEquals(180.0F, TableTransformMath.snapAngleDegrees(-1.5, -1.5, TableTransformMath.CardinalFacing.SOUTH));
        assertEquals(270.0F, TableTransformMath.snapAngleDegrees(-1.5, 1.5, TableTransformMath.CardinalFacing.EAST));

        // Diagonal with chairFacing == null falls back to dz >= 0 ? 0 : 180
        assertEquals(0.0F, TableTransformMath.snapAngleDegrees(1.5, 1.5, null));
        assertEquals(180.0F, TableTransformMath.snapAngleDegrees(1.5, -1.5, null));
    }

    @Test
    void tableTransformMath_rotateYExactCardinalsAndInverseRoundTrip() {
        double vx = 0.72;
        double vy = 0.13;
        double vz = -0.58;

        TableTransformMath.Vec3d r0 = TableTransformMath.rotateY(vx, vy, vz, 0.0F);
        assertEquals(vx, r0.x(), 1e-9);
        assertEquals(vy, r0.y(), 1e-9);
        assertEquals(vz, r0.z(), 1e-9);

        TableTransformMath.Vec3d r90 = TableTransformMath.rotateY(vx, vy, vz, 90.0F);
        assertEquals(vz, r90.x(), 1e-9);
        assertEquals(vy, r90.y(), 1e-9);
        assertEquals(-vx, r90.z(), 1e-9);

        TableTransformMath.Vec3d r180 = TableTransformMath.rotateY(vx, vy, vz, 180.0F);
        assertEquals(-vx, r180.x(), 1e-9);
        assertEquals(vy, r180.y(), 1e-9);
        assertEquals(-vz, r180.z(), 1e-9);

        TableTransformMath.Vec3d r270 = TableTransformMath.rotateY(vx, vy, vz, 270.0F);
        assertEquals(-vz, r270.x(), 1e-9);
        assertEquals(vy, r270.y(), 1e-9);
        assertEquals(vx, r270.z(), 1e-9);

        // Negative cardinal angles map identically to their positive equivalents
        TableTransformMath.Vec3d rm90 = TableTransformMath.rotateY(vx, vy, vz, -90.0F);
        assertEquals(r270.x(), rm90.x(), 1e-9);
        assertEquals(r270.y(), rm90.y(), 1e-9);
        assertEquals(r270.z(), rm90.z(), 1e-9);

        TableTransformMath.Vec3d rm180 = TableTransformMath.rotateY(vx, vy, vz, -180.0F);
        assertEquals(r180.x(), rm180.x(), 1e-9);
        assertEquals(r180.y(), rm180.y(), 1e-9);
        assertEquals(r180.z(), rm180.z(), 1e-9);

        TableTransformMath.Vec3d rm270 = TableTransformMath.rotateY(vx, vy, vz, -270.0F);
        assertEquals(r90.x(), rm270.x(), 1e-9);
        assertEquals(r90.y(), rm270.y(), 1e-9);
        assertEquals(r90.z(), rm270.z(), 1e-9);

        // Forward + inverse round-trip for all cardinals and a non-cardinal angle
        for (float angle : new float[]{0.0F, 90.0F, 180.0F, 270.0F, 37.5F}) {
            TableTransformMath.Vec3d forward = TableTransformMath.rotateY(vx, vy, vz, angle);
            TableTransformMath.Vec3d back = TableTransformMath.rotateY(forward.x(), forward.y(), forward.z(), -angle);
            assertEquals(vx, back.x(), 1e-6, "X round-trip failed for " + angle);
            assertEquals(vy, back.y(), 1e-6, "Y round-trip failed for " + angle);
            assertEquals(vz, back.z(), 1e-6, "Z round-trip failed for " + angle);
        }
    }

    @Test
    void tableTransformMath_topDownCameraYawMatchesCardinals() {
        assertEquals(-180.0F, TableTransformMath.topDownCameraYaw(0.0F));
        assertEquals(90.0F, TableTransformMath.topDownCameraYaw(90.0F));
        assertEquals(0.0F, TableTransformMath.topDownCameraYaw(180.0F));
        assertEquals(-90.0F, TableTransformMath.topDownCameraYaw(270.0F));

        // wrapDegrees boundary values
        assertEquals(-180.0F, TableTransformMath.wrapDegrees(180.0F));
        assertEquals(-180.0F, TableTransformMath.wrapDegrees(-180.0F));
        assertEquals(-180.0F, TableTransformMath.wrapDegrees(540.0F));
        assertEquals(90.0F, TableTransformMath.wrapDegrees(-270.0F));
    }

    @Test
    void compassAzimuth_sixChairsOrderedStrictlyClockwiseFromNorth() {
        // Canonical 5x3 clockwise ring starting at NNW (-1, -2) -> NNE -> East -> SSE -> SSW -> West
        int[][] coords = {
                {-1, -2}, // Seat 1: NNW (11h)
                {1, -2},  // Seat 2: NNE (1h)
                {3, 0},   // Seat 3: East end-cap (3h)
                {1, 2},   // Seat 4: SSE (5h)
                {-1, 2},  // Seat 5: SSW (7h)
                {-3, 0}   // Seat 6: West end-cap (9h)
        };
        double firstAz = SeatRing.compassAzimuth(coords[0][0], coords[0][1]);
        double prevRel = -1.0;
        for (int[] c : coords) {
            double az = SeatRing.compassAzimuth(c[0], c[1]);
            double rel = (az - firstAz + 2.0 * Math.PI) % (2.0 * Math.PI);
            assertTrue(rel > prevRel, "Slots must be strictly increasing clockwise azimuth");
            prevRel = rel;
        }
        assertEquals(0.0, SeatRing.compassAzimuth(0, -1), 1e-9);
        assertEquals(Math.PI * 0.5, SeatRing.compassAzimuth(1, 0), 1e-9);
        assertEquals(Math.PI, SeatRing.compassAzimuth(0, 1), 1e-9);
        assertEquals(Math.PI * 1.5, SeatRing.compassAzimuth(-1, 0), 1e-9);
    }

    @Test
    void botIdentityRegistry_interleavesBotsClockwiseByChairSlot() {
        UUID h1 = UUID.fromString("00000000-0000-0000-0000-000000000011");
        UUID h2 = UUID.fromString("00000000-0000-0000-0000-000000000012");
        List<SeatPlayerInfo> seats = BotIdentityRegistry.buildEffectiveSeats(
                List.of(new SeatPlayerInfo(h1, "H1", 1), new SeatPlayerInfo(h2, "H2", 4)),
                2, 6);
        assertEquals(4, seats.size());
        for (int i = 1; i < seats.size(); i++) {
            assertTrue(seats.get(i).chairSlotIndex() > seats.get(i - 1).chairSlotIndex(),
                    "Effective seats must be strictly ascending by chairSlotIndex");
        }
        assertTrue(seats.stream().anyMatch(s -> s.uuid().equals(h1) && s.chairSlotIndex() == 1));
        assertTrue(seats.stream().anyMatch(s -> s.uuid().equals(h2) && s.chairSlotIndex() == 4));
    }

    @Test
    void approximateCardCount_formatsBucketsAndRoundsToFive() {
        assertEquals(ApproximateCardCount.Bucket.EMPTY, ApproximateCardCount.estimate(-2).bucket());
        assertEquals(ApproximateCardCount.Bucket.EMPTY, ApproximateCardCount.estimate(0).bucket());

        assertEquals(ApproximateCardCount.Bucket.ONE_TO_TWO, ApproximateCardCount.estimate(1).bucket());
        assertEquals(ApproximateCardCount.Bucket.ONE_TO_TWO, ApproximateCardCount.estimate(2).bucket());

        assertEquals(ApproximateCardCount.Bucket.THREE_TO_FIVE, ApproximateCardCount.estimate(3).bucket());
        assertEquals(ApproximateCardCount.Bucket.THREE_TO_FIVE, ApproximateCardCount.estimate(5).bucket());

        int[][] expected = {
                {6, 10}, {7, 10}, {8, 10}, {10, 10}, {12, 10},
                {13, 15}, {15, 15}, {17, 15}, {18, 20}, {20, 20},
                {24, 25}, {36, 35}
        };
        for (int[] pair : expected) {
            ApproximateCardCount.Estimate est = ApproximateCardCount.estimate(pair[0]);
            assertEquals(ApproximateCardCount.Bucket.APPROX_STEP_FIVE, est.bucket(), "count=" + pair[0]);
            assertEquals(pair[1], est.approxValue(), "count=" + pair[0]);
        }
    }

    @Test
    void seatRing_allFourTableFacings_strictClockwiseOrderAndRoundTrip() {
        for (SeatRing.TableFacing facing : SeatRing.TableFacing.values()) {
            List<SeatRing.LocalSeat> seats = SeatRing.orderedSeats(facing);
            assertEquals(6, seats.size(), "facing=" + facing);
            double firstAz = seats.get(0).angleRad();
            double prevRel = -1.0;
            for (int i = 0; i < seats.size(); i++) {
                SeatRing.LocalSeat s = seats.get(i);
                assertEquals(i, s.index());
                assertEquals(i, SeatRing.seatIndexForWorldOffset(s.worldDx(), s.worldDz(), facing),
                        "round-trip mismatch for facing=" + facing + " seat=" + i);
                double rel = (s.angleRad() - firstAz + 2.0 * Math.PI) % (2.0 * Math.PI);
                assertTrue(rel > prevRel, "Seats must be strictly clockwise for facing=" + facing);
                prevRel = rel;
            }
            assertEquals(-1, SeatRing.seatIndexForWorldOffset(0, 0, facing));
        }
    }

    @Test
    void botIdentityRegistry_placesBotsSymmetricallyAroundOvalTable() {
        UUID h1 = UUID.fromString("00000000-0000-0000-0000-000000000021");
        List<SeatPlayerInfo> humans = List.of(new SeatPlayerInfo(h1, "Host", 2)); // occupies East end-cap (slot 2)

        // 1v1 duel: bot sits directly across at West end-cap (slot 5)
        List<SeatPlayerInfo> duel = BotIdentityRegistry.buildEffectiveSeats(humans, 1, 6);
        assertEquals(2, duel.size());
        assertEquals(2, duel.get(0).chairSlotIndex());
        assertEquals(h1, duel.get(0).uuid());
        assertEquals(5, duel.get(1).chairSlotIndex());

        // 3 players: equilateral triangle {0, 2, 4}
        List<SeatPlayerInfo> triangle = BotIdentityRegistry.buildEffectiveSeats(humans, 2, 6);
        assertEquals(3, triangle.size());
        assertEquals(List.of(0, 2, 4), triangle.stream().map(SeatPlayerInfo::chairSlotIndex).toList());
        assertEquals(h1, triangle.get(1).uuid());

        // 4 players: symmetric end-cap quad {0, 2, 3, 5}
        List<SeatPlayerInfo> quad = BotIdentityRegistry.buildEffectiveSeats(humans, 3, 6);
        assertEquals(4, quad.size());
        assertEquals(List.of(0, 2, 3, 5), quad.stream().map(SeatPlayerInfo::chairSlotIndex).toList());

        // Removing a bot returns cleanly to the 3-player triangle
        List<SeatPlayerInfo> backToThree = BotIdentityRegistry.buildEffectiveSeats(humans, 2, 6);
        assertEquals(List.of(0, 2, 4), backToThree.stream().map(SeatPlayerInfo::chairSlotIndex).toList());
    }

    @Test
    void handShuffler_preservesExactCardsAndChangesOrderForTwoOrMore() {
        List<Card> single = new java.util.ArrayList<>(List.of(new Card(com.overdeck.core.card.Suit.SPADES, com.overdeck.core.card.Rank.ACE)));
        assertFalse(HandShuffler.shuffleGuaranteedChange(single, new Random(1)));

        List<Card> hand = new java.util.ArrayList<>(List.of(
                new Card(com.overdeck.core.card.Suit.SPADES, com.overdeck.core.card.Rank.SIX),
                new Card(com.overdeck.core.card.Suit.HEARTS, com.overdeck.core.card.Rank.SEVEN),
                new Card(com.overdeck.core.card.Suit.DIAMONDS, com.overdeck.core.card.Rank.EIGHT),
                new Card(com.overdeck.core.card.Suit.CLUBS, com.overdeck.core.card.Rank.NINE)
        ));
        List<Card> before = new java.util.ArrayList<>(hand);
        assertTrue(HandShuffler.shuffleGuaranteedChange(hand, new Random(42)));
        assertNotEquals(before, hand);
        assertEquals(new java.util.HashSet<>(before), new java.util.HashSet<>(hand));
        assertEquals(before.size(), hand.size());
    }

    @Test
    void tableHandHoverTracker_validatesBoundsAndResetsOnClear() {
        TableHandHoverTracker tracker = new TableHandHoverTracker();
        assertEquals(-1, tracker.getHoveredIndex(0));

        assertTrue(tracker.setHoveredIndex(2, 3, 5));
        assertEquals(3, tracker.getHoveredIndex(2));
        assertFalse(tracker.setHoveredIndex(2, 3, 5)); // unchanged

        // Out-of-bounds card index resets to -1
        assertTrue(tracker.setHoveredIndex(2, 99, 5));
        assertEquals(-1, tracker.getHoveredIndex(2));

        // Out-of-bounds seat ignored
        assertFalse(tracker.setHoveredIndex(-1, 0, 5));
        assertFalse(tracker.setHoveredIndex(6, 0, 5));

        tracker.setHoveredIndex(0, 1, 4);
        assertTrue(tracker.clearSeat(0));
        assertEquals(-1, tracker.getHoveredIndex(0));
        assertFalse(tracker.clearSeat(0));

        tracker.setHoveredIndex(1, 0, 4);
        tracker.setHoveredIndex(4, 2, 4);
        tracker.clearAll();
        for (int s = 0; s < SeatRing.SEAT_COUNT; s++) {
            assertEquals(-1, tracker.getHoveredIndex(s));
        }
    }

    @Test
    void rimNameplateOrientation_allFourRimsAndAllFourViewerAnglesNeverUpsideDown() {
        double[][] rims = {
                {0.0, 2.0},   // South rim
                {2.0, 0.0},   // East rim
                {0.0, -2.0},  // North rim
                {-2.0, 0.0}   // West rim
        };
        float[] viewerAngles = {0.0F, 90.0F, 180.0F, 270.0F};

        for (float viewerAngle : viewerAngles) {
            TableTransformMath.Vec3d vf = TableTransformMath.textUpDirection(viewerAngle);
            TableTransformMath.Vec3d vr = TableTransformMath.textRightDirection(viewerAngle);

            for (double[] rim : rims) {
                double dx = rim[0];
                double dz = rim[1];
                float yaw = TableTransformMath.computeRimNameplateYawDegrees(dx, dz, viewerAngle);
                TableTransformMath.Vec3d u = TableTransformMath.textUpDirection(yaw);
                TableTransformMath.Vec3d r = TableTransformMath.textRightDirection(yaw);

                double dotUpForward = u.x() * vf.x() + u.z() * vf.z();
                double dotRightRight = r.x() * vr.x() + r.z() * vr.z();

                assertTrue(dotUpForward >= -1e-6,
                        "Text must never be upside down: viewer=" + viewerAngle + " rim=(" + dx + "," + dz + ") yaw=" + yaw);

                double dist = Math.hypot(dx, dz);
                double rimAlignForward = Math.abs((dx / dist) * vf.x() + (dz / dist) * vf.z());
                if (rimAlignForward > 0.5) {
                    // Near or Far rim: must be horizontal facing viewer left-to-right
                    assertEquals(1.0, dotUpForward, 1e-6,
                            "Near/far rim up must match viewer forward: viewer=" + viewerAngle + " rim=(" + dx + "," + dz + ")");
                    assertEquals(1.0, dotRightRight, 1e-6,
                            "Near/far rim right must match viewer right: viewer=" + viewerAngle + " rim=(" + dx + "," + dz + ")");
                } else {
                    // Left or Right rim: text runs along edge (perpendicular to viewer forward)
                    assertEquals(0.0, dotUpForward, 1e-6,
                            "Side rim must be perpendicular to viewer forward: viewer=" + viewerAngle + " rim=(" + dx + "," + dz + ")");
                }
            }
        }
    }

    @Test
    void rimNameplateFormat_cleanNameAndStatusWithoutCardCount() {
        assertEquals("Alex", RimNameplateFormat.stripBotPrefixOrSuffix("Alex [Бот]"));
        assertEquals("Bob", RimNameplateFormat.stripBotPrefixOrSuffix("[Bot] Bob"));
        assertEquals("Alex • Атака", RimNameplateFormat.formatCompactLine("Alex [Бот]", "Атака"));
        assertEquals("Carol • Подкидывает", RimNameplateFormat.formatCompactLine("Carol", "  Подкидывает "));
        assertEquals("Dan", RimNameplateFormat.formatCompactLine("Dan", ""));
        assertFalse(RimNameplateFormat.formatCompactLine("Alex", "Защита").matches(".*\\d+.*"),
                "Rim nameplate must not include numeric card counts");
    }

    @Test
    void seatRegistry_repeatedRightClickWhileSeatedNeverMovesOrDuplicatesPlayer() {
        TableSeatRegistry registry = new TableSeatRegistry();
        UUID player = UUID.randomUUID();
        int seatK = 3;

        assertTrue(registry.seatPlayer(seatK, player, "PlayerOne", false));
        assertEquals(seatK, registry.findPlayerSeatIndex(player));

        // Repeated table right-clicks in lobby and active match while physically seated
        for (int i = 0; i < 5; i++) {
            assertEquals(TableSeatRegistry.RightClickDecision.ALREADY_SEATED_DO_NOTHING,
                    registry.decideTableRightClick(player, true, false));
            assertEquals(TableSeatRegistry.RightClickDecision.ALREADY_SEATED_DO_NOTHING,
                    registry.decideTableRightClick(player, true, true));
            assertTrue(registry.seatPlayer(seatK, player, "PlayerOne", false));
            assertEquals(seatK, registry.findPlayerSeatIndex(player));
        }

        // Player must appear in exactly one slot (seatK), with zero duplicates
        int occurrences = 0;
        for (TableSeatRegistry.SeatSlot slot : registry.getSlotsView()) {
            if (player.equals(slot.getPlayerUuid())) {
                occurrences++;
                assertEquals(seatK, slot.getSeatIndex());
            }
            assertFalse(slot.hasPlayer() && slot.hasBot());
        }
        assertEquals(1, occurrences);

        // Standing up during active match keeps reservation and right-click returns strictly to seatK
        assertFalse(registry.onPlayerStandUp(player, true));
        assertEquals(seatK, registry.findPlayerSeatIndex(player));
        assertEquals(TableSeatRegistry.RightClickDecision.SIT_ON_RESERVED_SLOT,
                registry.decideTableRightClick(player, false, true));

        // Standing up in lobby frees the slot
        assertTrue(registry.onPlayerStandUp(player, false));
        assertEquals(-1, registry.findPlayerSeatIndex(player));
        assertTrue(registry.isSlotFree(seatK));
    }

    @Test
    void seatRegistry_relocatePlayerMidMatchMovesToFreeSlotOnly() {
        TableSeatRegistry registry = new TableSeatRegistry();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();

        assertTrue(registry.seatPlayer(0, p1, "Alice", false));
        assertTrue(registry.seatPlayer(2, p2, "Bob", false));
        int botSlot = registry.addBot(idx -> true);
        assertEquals(1, botSlot);

        // Cannot relocate onto another human's slot or a bot's slot
        assertFalse(registry.relocatePlayer(p1, 2));
        assertFalse(registry.relocatePlayer(p1, 1));
        assertEquals(0, registry.findPlayerSeatIndex(p1));

        // Relocating to a free slot frees the old slot and preserves player name & invariants
        assertTrue(registry.relocatePlayer(p1, 4));
        assertEquals(4, registry.findPlayerSeatIndex(p1));
        assertTrue(registry.isSlotFree(0));
        assertEquals("Alice", registry.getSlot(4).getPlayerName());
        assertTrue(registry.isValidSeatedPlayer(p1, true, true, 4));
        assertFalse(registry.isValidSeatedPlayer(p1, true, true, 0));
    }

    @Test
    void seatRegistry_addBotFillsOnlyFreeSlotsAndNeverOverwritesPlayer() {
        int[] playerSeats = {0, 2, 4};
        for (int playerSeat : playerSeats) {
            TableSeatRegistry registry = new TableSeatRegistry();
            UUID player = UUID.randomUUID();
            assertTrue(registry.seatPlayer(playerSeat, player, "Human", false));

            Set<Integer> botSlots = new HashSet<>();
            for (int call = 0; call < 5; call++) {
                int assigned = registry.addBot(idx -> idx != playerSeat);
                assertTrue(assigned >= 0 && assigned < TableSeatRegistry.SEAT_COUNT,
                        "Expected valid free slot for bot #" + (call + 1) + " with player at " + playerSeat);
                assertNotEquals(playerSeat, assigned, "Bot must never overwrite player slot " + playerSeat);
                assertTrue(botSlots.add(assigned), "Bot must not reuse an already occupied slot");
            }

            // 6th call must be safely rejected (table full: 1 human + 5 bots = 6)
            assertEquals(-1, registry.addBot(idx -> idx != playerSeat));
            assertEquals(5, registry.getBotCount());
            assertEquals(playerSeat, registry.findPlayerSeatIndex(player));
            assertEquals(player, registry.getSlot(playerSeat).getPlayerUuid());
            assertNull(registry.getSlot(playerSeat).getBot());

            // Invariant !(hasPlayer && hasBot) holds on all 6 slots
            for (TableSeatRegistry.SeatSlot slot : registry.getSlotsView()) {
                assertFalse(slot.hasPlayer() && slot.hasBot(),
                        "Slot " + slot.getSeatIndex() + " must never hold both player and bot");
                if (slot.getSeatIndex() == playerSeat) {
                    assertTrue(slot.hasPlayer());
                    assertFalse(slot.hasBot());
                } else {
                    assertFalse(slot.hasPlayer());
                    assertTrue(slot.hasBot());
                    assertEquals(slot.getSeatIndex(), slot.getBot().chairSlotIndex());
                }
            }
            registry.assertInvariants();
        }
    }

    @Test
    void seatRegistry_removeBotRemovesOnlyBotsAndPreservesPlayerSlot() {
        TableSeatRegistry registry = new TableSeatRegistry();
        UUID player = UUID.randomUUID();
        int playerSeat = 2;
        assertTrue(registry.seatPlayer(playerSeat, player, "Human", false));

        for (int i = 0; i < 5; i++) {
            assertTrue(registry.addBot(idx -> idx != playerSeat) >= 0);
        }

        // removeBot removes bots from highest seatIndex down, skipping playerSeat (2)
        int[] expectedRemovalOrder = {5, 4, 3, 1, 0};
        for (int expectedSlot : expectedRemovalOrder) {
            int removed = registry.removeBot();
            assertEquals(expectedSlot, removed);
            assertTrue(registry.isSlotFree(expectedSlot));
            assertEquals(playerSeat, registry.findPlayerSeatIndex(player));
            assertTrue(registry.hasPlayer(playerSeat));
            assertFalse(registry.hasBot(playerSeat));
        }

        // No bots left: further removeBot returns -1 and player slot remains intact
        assertEquals(-1, registry.removeBot());
        assertEquals(0, registry.getBotCount());
        assertEquals(playerSeat, registry.findPlayerSeatIndex(player));
        assertEquals(player, registry.getSlot(playerSeat).getPlayerUuid());
        registry.assertInvariants();
    }

    @Test
    void seatRegistry_chairOffsetToSeatIndexMatchesAddBotAndRenderAcrossAllFourFacings() {
        for (SeatRing.TableFacing facing : SeatRing.TableFacing.values()) {
            List<SeatRing.LocalSeat> ordered = SeatRing.orderedSeats(facing);
            assertEquals(TableSeatRegistry.SEAT_COUNT, ordered.size());

            for (SeatRing.LocalSeat physicalChair : ordered) {
                int resolvedIndex = TableSeatRegistry.resolveSeatIndexForOffset(
                        physicalChair.worldDx(), physicalChair.worldDz(), facing);
                assertEquals(physicalChair.index(), resolvedIndex,
                        "Mismatch for facing=" + facing + " chair=(" + physicalChair.worldDx() + "," + physicalChair.worldDz() + ")");

                TableSeatRegistry registry = new TableSeatRegistry();
                UUID player = UUID.randomUUID();
                registry.reconcileSeatedPlayers(
                        Map.of(resolvedIndex, new SeatPlayerInfo(player, "Player", resolvedIndex)),
                        false);

                assertEquals(physicalChair.index(), registry.findPlayerSeatIndex(player));
                assertTrue(registry.isSlotOccupiedByOther(resolvedIndex, UUID.randomUUID()));

                // Fill remaining 5 slots with bots and verify none lands on physicalChair.index()
                for (int b = 0; b < 5; b++) {
                    int botSlot = registry.addBot(idx -> idx != resolvedIndex);
                    assertTrue(botSlot >= 0);
                    assertNotEquals(resolvedIndex, botSlot,
                            "Bot collided with seated player on facing=" + facing + " slot=" + resolvedIndex);
                }
                assertEquals(-1, registry.addBot(idx -> idx != resolvedIndex));
                registry.assertInvariants();
            }
        }
    }

    @Test
    void accessControl_1_standingOrMisboundPlayerIsNeverValidSeatedPlayer() {
        TableSeatRegistry registry = new TableSeatRegistry();
        UUID seated = UUID.randomUUID();
        UUID standing = UUID.randomUUID();
        registry.seatPlayer(0, seated, "Alice", false);

        assertTrue(registry.isValidSeatedPlayer(seated, true, true, 0));
        assertFalse(registry.isValidSeatedPlayer(standing, true, false, 0));
        assertFalse(registry.isValidSeatedPlayer(standing, false, false, -1));
        assertFalse(registry.isValidSeatedPlayer(seated, false, true, 0));
        assertFalse(registry.isValidSeatedPlayer(seated, true, false, 0));
        assertFalse(registry.isValidSeatedPlayer(seated, true, true, 1));

        registry.addBot(idx -> true);
        assertFalse(registry.canStartGame(standing, false, 2, 6, true));
    }

    @Test
    void accessControl_2_cannotStartGameWithoutAtLeastOneRealSeatedHuman() {
        TableSeatRegistry registry = new TableSeatRegistry();
        UUID spectator = UUID.randomUUID();

        assertFalse(registry.canStartGame(spectator, false, 2, 6, true));
        assertTrue(registry.addBot(idx -> true) >= 0);
        assertTrue(registry.addBot(idx -> true) >= 0);
        assertEquals(0, registry.getHumanCount());
        assertEquals(2, registry.getBotCount());
        assertFalse(registry.canStartGame(spectator, false, 2, 6, true));
        assertFalse(registry.canStartGame(spectator, true, 2, 6, true));
    }

    @Test
    void accessControl_3_chairConstrainedBotLimitRespectedWhenOnlySpecificChairsExist() {
        TableSeatRegistry registry = new TableSeatRegistry();
        UUID human = UUID.randomUUID();
        registry.seatPlayer(0, human, "Alice", false);

        int firstBotSlot = registry.addBot(idx -> idx == 0 || idx == 2);
        assertEquals(2, firstBotSlot);
        assertEquals(1, registry.getBotCount());

        assertEquals(-1, registry.addBot(idx -> idx == 0 || idx == 2));
        assertEquals(1, registry.getBotCount());
        registry.assertInvariants();
    }

    @Test
    void accessControl_4_validSeatedHumanWithBotCanStartPlayableGameOnly() {
        TableSeatRegistry registry = new TableSeatRegistry();
        UUID human = UUID.randomUUID();
        registry.seatPlayer(0, human, "Alice", false);

        assertFalse(registry.canStartGame(human, true, 2, 6, true));
        assertTrue(registry.addBot(idx -> true) >= 0);
        assertTrue(registry.canStartGame(human, true, 2, 6, true));
        assertFalse(registry.canStartGame(human, true, 2, 6, false));
    }

    @Test
    void handOrderState_preservesManualOrder_appendsDrawnCards_andSupportsOneShotAutoSort() {
        com.overdeck.core.card.HandOrderState state = new com.overdeck.core.card.HandOrderState();
        Card c1 = new Card(com.overdeck.core.card.Suit.HEARTS, com.overdeck.core.card.Rank.ACE);
        Card c2 = new Card(com.overdeck.core.card.Suit.SPADES, com.overdeck.core.card.Rank.SIX);
        Card c3 = new Card(com.overdeck.core.card.Suit.CLUBS, com.overdeck.core.card.Rank.KING);
        Card c4 = new Card(com.overdeck.core.card.Suit.DIAMONDS, com.overdeck.core.card.Rank.SEVEN);

        assertEquals(List.of(c1, c2, c3), state.syncAndOrder(List.of(c1, c2, c3)));

        assertFalse(state.beginDrag(c1.getId()));
        assertTrue(state.toggleSortMode());
        assertTrue(state.beginDrag(c1.getId()));
        assertTrue(state.dragOver(c3.getId()));
        state.endDrag();
        assertEquals(List.of(c2, c3, c1), state.syncAndOrder(List.of(c1, c2, c3)));

        assertEquals(List.of(c2, c3, c1, c4), state.syncAndOrder(List.of(c4, c1, c2, c3)));

        state.autoSort(List.of(c2, c3, c1, c4), com.overdeck.core.card.Suit.SPADES);
        // Rank-only ascending (7♦, K♣, A♥), with Durak trumps (6♠) on the right
        assertEquals(List.of(c4, c3, c1, c2), state.syncAndOrder(List.of(c4, c1, c2, c3)));

        // Without trump suit (QoS): strictly rank-only ascending across all suits (6♠, 7♦, K♣, A♥)
        state.autoSort(List.of(c2, c3, c1, c4), null);
        assertEquals(List.of(c2, c4, c3, c1), state.syncAndOrder(List.of(c4, c1, c2, c3)));
    }

    @Test
    void seatRegistry_replaceBotWithPlayer_andReplacePlayerWithBot_maintainInvariants() {
        TableSeatRegistry registry = new TableSeatRegistry();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        registry.seatPlayer(0, p1, "Alice", false);
        int botSlot = registry.addBot(idx -> true);
        assertEquals(1, botSlot);

        assertFalse(registry.replaceBotWithPlayer(botSlot, p1, "Alice"));
        assertTrue(registry.replaceBotWithPlayer(botSlot, p2, "Bob"));
        assertEquals(p2, registry.getSlot(botSlot).getPlayerUuid());
        assertFalse(registry.hasBot(botSlot));

        UUID subBot = BotIdentityRegistry.getSubBotUuid(0);
        assertTrue(registry.replacePlayerWithBot(botSlot, subBot, "Bot (Bob)"));
        assertTrue(registry.hasBot(botSlot));
        assertFalse(registry.hasPlayer(botSlot));
        registry.assertInvariants();
    }

    @Test
    void accessControl_5_removingChairInLobbyFreesSlotAndInvalidatesOccupant() {
        TableSeatRegistry registry = new TableSeatRegistry();
        UUID human = UUID.randomUUID();
        registry.seatPlayer(1, human, "Bob", false);
        int botSlot = registry.addBot(idx -> true);
        assertTrue(botSlot >= 0);
        assertTrue(registry.canStartGame(human, true, 2, 6, true));

        assertTrue(registry.onChairRemoved(botSlot, false));
        assertFalse(registry.hasBot(botSlot));
        assertEquals(0, registry.getBotCount());
        assertFalse(registry.canStartGame(human, true, 2, 6, true));

        assertTrue(registry.onChairRemoved(1, false));
        assertEquals(-1, registry.findPlayerSeatIndex(human));
        assertFalse(registry.isValidSeatedPlayer(human, false, false, 1));
        assertEquals(0, registry.getHumanCount());
        registry.assertInvariants();
    }

    @Test
    void radioAudioBackend_defaultsToLavaplayerAndRoundTrips() {
        assertEquals(RadioAudioBackend.LAVAPLAYER, RadioAudioBackend.DEFAULT);
        for (RadioAudioBackend backend : RadioAudioBackend.values()) {
            assertEquals(backend, RadioAudioBackend.fromId(backend.id()));
            assertEquals(backend, RadioAudioBackend.fromId(backend.id().toUpperCase()));
            assertEquals(backend, RadioAudioBackend.fromOrdinal(backend.ordinal()));
            assertFalse(backend.translationKey().isBlank());
        }
        assertEquals(RadioAudioBackend.DEFAULT, RadioAudioBackend.fromId(null));
        assertEquals(RadioAudioBackend.DEFAULT, RadioAudioBackend.fromId("unknown"));
        assertEquals(RadioAudioBackend.DEFAULT, RadioAudioBackend.fromOrdinal(-1));
        assertEquals(RadioAudioBackend.DEFAULT, RadioAudioBackend.fromOrdinal(99));

        assertEquals(RadioAudioBackend.AUTO, RadioAudioBackend.LAVAPLAYER.next());
        assertEquals(RadioAudioBackend.WATERMEDIA, RadioAudioBackend.AUTO.next());
        assertEquals(RadioAudioBackend.LAVAPLAYER, RadioAudioBackend.WATERMEDIA.next());
    }

    @Test
    void youtubeUrlValidator_rejectsDangerousSchemesAndOversizedUrls() {
        assertNull(YoutubeUrlValidator.normalizeOrNull("javascript:alert(1)"));
        assertNull(YoutubeUrlValidator.normalizeOrNull("ftp://example.com/audio.mp3"));
        assertNull(YoutubeUrlValidator.normalizeOrNull("file:///etc/passwd"));
        assertEquals("", YoutubeUrlValidator.normalizeOrNull(""));
        assertEquals("", YoutubeUrlValidator.normalizeOrNull("   "));
        String oversized = "https://example.com/" + "a".repeat(3000) + ".mp3";
        assertNull(YoutubeUrlValidator.normalizeOrNull(oversized));
    }

    @Test
    void handOrderState_handlesEmptyAndRepeatedSyncGracefully() {
        com.overdeck.core.card.HandOrderState state = new com.overdeck.core.card.HandOrderState();
        assertTrue(state.syncAndOrder(List.of()).isEmpty());
        assertFalse(state.toggleSortMode());
        assertFalse(state.isSortModeActive());
        assertFalse(state.beginDrag(999));
        assertFalse(state.isDragging());
        state.autoSort(List.of(), null);
        assertTrue(state.syncAndOrder(List.of()).isEmpty());
    }

    @Test
    void handOrderState_autoDisablesSortModeAtOneCardAndAutoSortsPairs() {
        com.overdeck.core.card.HandOrderState state = new com.overdeck.core.card.HandOrderState();
        Card c1 = new Card(com.overdeck.core.card.Suit.HEARTS, com.overdeck.core.card.Rank.KING);
        Card c2 = new Card(com.overdeck.core.card.Suit.SPADES, com.overdeck.core.card.Rank.SEVEN);
        Card c3 = new Card(com.overdeck.core.card.Suit.DIAMONDS, com.overdeck.core.card.Rank.KING);
        Card c4 = new Card(com.overdeck.core.card.Suit.CLUBS, com.overdeck.core.card.Rank.SEVEN);

        // Initial order preserved across syncs
        List<Card> ordered = state.syncAndOrder(List.of(c1, c2, c3, c4));
        assertEquals(List.of(c1, c2, c3, c4), ordered);

        // Manual sort mode allowed with >1 card
        assertTrue(state.toggleSortMode());
        assertTrue(state.isSortModeActive());
        assertTrue(state.beginDrag(c1.getId()));
        assertTrue(state.dragOver(c4.getId()));
        state.endDrag();
        assertEquals(List.of(c2, c3, c4, c1), state.syncAndOrder(List.of(c1, c2, c3, c4)));

        // Auto-sort (Queen of Spades, trumpSuit=null) sorts by rank and groups same-color pairs adjacent
        state.autoSort(List.of(c1, c2, c3, c4), null);
        assertEquals(List.of(c4, c2, c1, c3), state.syncAndOrder(List.of(c1, c2, c3, c4)));

        // Shrinking to 1 card MUST automatically exit manual sort mode and clear dragging
        assertTrue(state.beginDrag(c2.getId()));
        assertTrue(state.isDragging());
        List<Card> single = state.syncAndOrder(List.of(c2));
        assertEquals(List.of(c2), single);
        assertFalse(state.isSortModeActive());
        assertFalse(state.isDragging());

        // Cannot re-enter manual sort mode with 1 card
        assertFalse(state.toggleSortMode());
        state.setSortModeActive(true);
        assertFalse(state.isSortModeActive());
    }

    @Test
    void seatRegistry_lobbySittingAllowsDisplacingLobbyBot_andBlocksOtherHuman() {
        TableSeatRegistry registry = new TableSeatRegistry();
        UUID alice = UUID.randomUUID();
        UUID bob = UUID.randomUUID();
        assertTrue(registry.seatPlayer(0, alice, "Alice", false));
        int botSlot = registry.addBot(idx -> idx != 0);
        assertEquals(1, botSlot);

        // Another human is blocked from Alice's chair, but NOT blocked from a lobby bot's chair
        assertTrue(registry.isSlotBlockedForLobbySitting(0, bob));
        assertFalse(registry.isSlotBlockedForLobbySitting(0, alice));
        assertFalse(registry.isSlotBlockedForLobbySitting(botSlot, bob));
        assertFalse(registry.isSlotBlockedForLobbySitting(2, bob));
    }

    @Test
    void seatRegistry_pruneInvalidMatchOccupants_clearsStaleBotsAndPlayers() {
        TableSeatRegistry registry = new TableSeatRegistry();
        UUID alice = UUID.randomUUID();
        UUID stalePlayer = UUID.randomUUID();
        assertTrue(registry.seatPlayer(0, alice, "Alice", false));
        assertTrue(registry.seatPlayer(2, stalePlayer, "Ghost", false));
        int botSlot = registry.addBot(idx -> idx != 0 && idx != 2);
        assertEquals(1, botSlot);

        // Only Alice is actually in the active match; stalePlayer and the bot must be pruned
        assertTrue(registry.pruneInvalidMatchOccupants(Set.of(alice)));
        assertTrue(registry.hasPlayer(0));
        assertEquals(alice, registry.getSlot(0).getPlayerUuid());
        assertTrue(registry.isSlotFree(1));
        assertTrue(registry.isSlotFree(2));
        assertFalse(registry.isSlotOccupiedByOther(1, stalePlayer));
        assertFalse(registry.isSlotOccupiedByOther(2, stalePlayer));

        // Second call is a no-op
        assertFalse(registry.pruneInvalidMatchOccupants(Set.of(alice)));
        registry.assertInvariants();
    }

    @Test
    void handOrderState_randomShuffle_changesOrderPreservesAllCardsAndClearsSortMode() {
        List<Card> hand = List.of(
                Card.fromId(0), Card.fromId(5), Card.fromId(12), Card.fromId(20), Card.fromId(31)
        );
        HandOrderState state = new HandOrderState();
        List<Card> initial = state.syncAndOrder(hand);
        assertEquals(hand, initial);

        state.setSortModeActive(true);
        assertTrue(state.isSortModeActive());

        state.randomShuffle(hand, new Random(42L));
        List<Card> shuffled = state.syncAndOrder(hand);
        assertFalse(state.isSortModeActive());
        assertEquals(hand.size(), shuffled.size());
        assertEquals(new HashSet<>(hand), new HashSet<>(shuffled));
        assertNotEquals(initial, shuffled);
    }

    @Test
    void seatAzimuthToLocalDir_matchesExactWorldSeatSideAcrossAllFacingsAndViewers() {
        float[] viewerAngles = {0.0F, 90.0F, 180.0F, 270.0F};
        for (SeatRing.TableFacing facing : SeatRing.TableFacing.values()) {
            List<SeatRing.LocalSeat> seats = SeatRing.orderedSeats(facing);
            for (SeatRing.LocalSeat seat : seats) {
                double len = Math.hypot(seat.worldDx(), seat.worldDz());
                double expectedWx = seat.worldDx() / len;
                double expectedWz = seat.worldDz() / len;

                // For every viewer orientation, rotating the local direction back by +clientAngle must
                // reproduce the exact physical world direction toward that seat.
                for (float clientAngle : viewerAngles) {
                    TableTransformMath.Vec3d local =
                            TableTransformMath.seatAzimuthToLocalDir(seat.angleRad(), clientAngle);
                    TableTransformMath.Vec3d world =
                            TableTransformMath.rotateY(local.x(), 0.0, local.z(), clientAngle);
                    assertEquals(expectedWx, world.x(), 1e-6,
                            "World X mismatch for facing=" + facing + " seat=" + seat.index() + " viewer=" + clientAngle);
                    assertEquals(expectedWz, world.z(), 1e-6,
                            "World Z mismatch for facing=" + facing + " seat=" + seat.index() + " viewer=" + clientAngle);
                }

                // For the viewer sitting on this exact seat, their own card direction must always sit on +Z (near side).
                float ownClientAngle = TableTransformMath.snapAngleDegrees(seat.worldDx(), seat.worldDz(), null);
                TableTransformMath.Vec3d ownLocal =
                        TableTransformMath.seatAzimuthToLocalDir(seat.angleRad(), ownClientAngle);
                assertTrue(ownLocal.z() > 0.75,
                        "Own seat must project to +Z (near side), got z=" + ownLocal.z()
                                + " for facing=" + facing + " seat=" + seat.index());
            }
        }
    }

    @Test
    void facingToAngleDegrees_matchesSeatFourCanonicalOrientation() {
        assertEquals(0.0F, TableTransformMath.facingToAngleDegrees(TableTransformMath.CardinalFacing.NORTH));
        assertEquals(90.0F, TableTransformMath.facingToAngleDegrees(TableTransformMath.CardinalFacing.WEST));
        assertEquals(180.0F, TableTransformMath.facingToAngleDegrees(TableTransformMath.CardinalFacing.SOUTH));
        assertEquals(270.0F, TableTransformMath.facingToAngleDegrees(TableTransformMath.CardinalFacing.EAST));
        assertEquals(0.0F, TableTransformMath.facingToAngleDegrees(null));
    }

    @Test
    void cardFromIdAndOf_returnCachedFlyweightInstances() {
        for (int id = 0; id < Card.TOTAL_CARDS; id++) {
            Card a = Card.fromId(id);
            Card b = Card.fromId(id);
            assertSame(a, b);
            assertSame(a, Card.of(a.suit(), a.rank()));
            assertEquals(id, a.getId());
        }
    }

    @Test
    void handOrderState_cachesSyncResultAndInvalidatesOnReorder() {
        HandOrderState state = new HandOrderState();
        List<Card> hand = List.of(Card.fromId(1), Card.fromId(10), Card.fromId(25));
        List<Card> first = state.syncAndOrder(hand);
        List<Card> second = state.syncAndOrder(hand);
        assertSame(first, second, "Repeated sync with identical hand should reuse cached list");

        assertTrue(state.toggleSortMode());
        assertTrue(state.beginDrag(1));
        assertTrue(state.dragOver(25));
        state.endDrag();
        List<Card> afterDrag = state.syncAndOrder(hand);
        assertNotSame(first, afterDrag);
        assertEquals(List.of(Card.fromId(10), Card.fromId(25), Card.fromId(1)), afterDrag);
    }

    @Test
    void bettingSession_prunesDepartedDefaultBalancesAndCapsAt32() {
        com.overdeck.core.betting.TableBettingSession session = new com.overdeck.core.betting.TableBettingSession();
        for (int i = 0; i < 45; i++) {
            session.syncParticipants(List.of(UUID.randomUUID()));
        }
        UUID current = UUID.randomUUID();
        session.syncParticipants(List.of(current));
        com.overdeck.core.betting.TableBettingSnapshot snap =
                session.buildSnapshot(List.of(current), com.overdeck.core.betting.BettingRuleProfile.DEFAULT);
        assertTrue(snap.balancesByPlayer().size() <= 32);
        assertTrue(snap.balancesByPlayer().containsKey(current));
    }

    @Test
    void youtubeUrlValidator_detectsLocalAndPrivateAddressesAndAppliesPolicy() {
        assertTrue(YoutubeUrlValidator.isLocalOrPrivateUrl("http://127.0.0.1:8080/stream.mp3"));
        assertTrue(YoutubeUrlValidator.isLocalOrPrivateUrl("http://localhost:8000/radio"));
        assertTrue(YoutubeUrlValidator.isLocalOrPrivateUrl("http://192.168.1.50/live.ogg"));
        assertTrue(YoutubeUrlValidator.isLocalOrPrivateUrl("http://10.0.0.5/stream"));
        assertTrue(YoutubeUrlValidator.isLocalOrPrivateUrl("http://172.16.5.2/stream"));
        assertTrue(YoutubeUrlValidator.isLocalOrPrivateUrl("http://169.254.169.254/latest/meta-data"));
        assertTrue(YoutubeUrlValidator.isLocalOrPrivateUrl("http://[::1]:8080/stream"));
        assertTrue(YoutubeUrlValidator.isLocalOrPrivateUrl("http://nas.local/music.mp3"));

        assertFalse(YoutubeUrlValidator.isLocalOrPrivateUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"));
        assertFalse(YoutubeUrlValidator.isLocalOrPrivateUrl("https://stream.example.com/radio.mp3"));
        assertFalse(YoutubeUrlValidator.isLocalOrPrivateUrl("http://172.32.0.1/stream"));

        assertTrue(YoutubeUrlValidator.isBlockedByLocalNetworkPolicy("http://192.168.1.10/live.mp3", false));
        assertFalse(YoutubeUrlValidator.isBlockedByLocalNetworkPolicy("http://192.168.1.10/live.mp3", true));
        assertFalse(YoutubeUrlValidator.isBlockedByLocalNetworkPolicy("https://stream.example.com/radio.mp3", false));
    }

    @Test
    void tablePauseVotes_computesStrictMajority() {
        assertEquals(1, com.overdeck.core.game.TablePauseVotes.requiredMajorityVotes(0));
        assertEquals(1, com.overdeck.core.game.TablePauseVotes.requiredMajorityVotes(1));
        assertEquals(2, com.overdeck.core.game.TablePauseVotes.requiredMajorityVotes(2));
        assertEquals(2, com.overdeck.core.game.TablePauseVotes.requiredMajorityVotes(3));
        assertEquals(3, com.overdeck.core.game.TablePauseVotes.requiredMajorityVotes(4));
        assertEquals(3, com.overdeck.core.game.TablePauseVotes.requiredMajorityVotes(5));
    }

    @Test
    void tableSeatLayout_5x3AnchorsAlignWithChairsAndStayClearOfWorldProps() {
        for (SeatRing.TableFacing facing : SeatRing.TableFacing.values()) {
            List<SeatRing.LocalSeat> seats = SeatRing.orderedSeats(facing);
            TableSeatLayout.PropPose radio = TableSeatLayout.radioWorldPose(facing);
            TableSeatLayout.PropPose globe = TableSeatLayout.snowGlobeWorldPose(facing);
            TableSeatLayout.PropPose pot = TableSeatLayout.potWorldPose(facing);

            for (SeatRing.LocalSeat seat : seats) {
                TableSeatLayout.SeatVisualAnchors a =
                        TableSeatLayout.computeSeatAnchors(seat.worldDx(), seat.worldDz());

                // Chair, hand fan, rim nameplate, and personal chips must share one axis perpendicular to the rim
                if (Math.abs(seat.worldDz()) >= Math.abs(seat.worldDx())) {
                    assertEquals(seat.worldDx(), a.rimX(), 1e-4F);
                    assertEquals(seat.worldDx(), a.chipsX(), 1e-4F);
                    assertEquals(seat.worldDx(), a.handFanX(), 1e-4F);
                    // Hand fan sits strictly outside the rim behind the nameplate (never covering it)
                    assertTrue(Math.abs(a.handFanZ()) > Math.abs(a.rimZ()) + 0.20F,
                            "Hand fan must stay behind nameplate for facing=" + facing + " seat=" + seat.index());
                    assertTrue(Math.abs(a.chipsZ()) < Math.abs(a.rimZ()) - 0.20F,
                            "Chips must sit inward of nameplate for facing=" + facing + " seat=" + seat.index());
                } else {
                    assertEquals(seat.worldDz(), a.rimZ(), 1e-4F);
                    assertEquals(seat.worldDz(), a.chipsZ(), 1e-4F);
                    assertEquals(seat.worldDz(), a.handFanZ(), 1e-4F);
                    assertTrue(Math.abs(a.handFanX()) > Math.abs(a.rimX()) + 0.20F);
                    assertTrue(Math.abs(a.chipsX()) < Math.abs(a.rimX()) - 0.20F);
                }

                // World-fixed radio, snow globe, and pot must stay well clear of every seat's chips and nameplate
                assertTrue(Math.hypot(radio.x() - a.chipsX(), radio.z() - a.chipsZ()) > 0.80,
                        "Radio too close to chips for facing=" + facing + " seat=" + seat.index());
                assertTrue(Math.hypot(radio.x() - a.rimX(), radio.z() - a.rimZ()) > 0.80,
                        "Radio too close to nameplate for facing=" + facing + " seat=" + seat.index());
                assertTrue(Math.hypot(globe.x() - a.chipsX(), globe.z() - a.chipsZ()) > 0.80,
                        "Snow globe too close to chips for facing=" + facing + " seat=" + seat.index());
                assertTrue(Math.hypot(pot.x() - a.chipsX(), pot.z() - a.chipsZ()) > 0.90,
                        "Pot too close to chips for facing=" + facing + " seat=" + seat.index());
                assertTrue(Math.hypot(pot.x() - a.rimX(), pot.z() - a.rimZ()) > 0.90,
                        "Pot too close to nameplate for facing=" + facing + " seat=" + seat.index());
            }

            // Verify end-cap view detection and swapped local half-dimensions
            float canonicalAngle = TableSeatLayout.tableFacingAngleDegrees(facing);
            assertFalse(TableSeatLayout.isEndCapView(facing, canonicalAngle));
            assertEquals(TableSeatLayout.HALF_LEN_LONG, TableSeatLayout.localOuterHalfWidth(facing, canonicalAngle), 1e-4F);
            assertEquals(TableSeatLayout.HALF_LEN_SHORT, TableSeatLayout.localOuterHalfDepth(facing, canonicalAngle), 1e-4F);

            float sideAngle = (canonicalAngle + 90.0F) % 360.0F;
            assertTrue(TableSeatLayout.isEndCapView(facing, sideAngle));
            assertEquals(TableSeatLayout.HALF_LEN_SHORT, TableSeatLayout.localOuterHalfWidth(facing, sideAngle), 1e-4F);
            assertEquals(TableSeatLayout.HALF_LEN_LONG, TableSeatLayout.localOuterHalfDepth(facing, sideAngle), 1e-4F);
        }
    }

    @Test
    void smartSeatPlanner_chooseBotSlotsSymmetricForAllPlayerCountsAndStartingSeats() {
        for (int h = 0; h < SeatRing.SEAT_COUNT; h++) {
            Set<Integer> human = Set.of(h);

            // N=2: 1 bot sits strictly across the table (0<->4, 1<->3, 2<->5)
            List<Integer> duel = SmartSeatPlanner.chooseBotSlots(human, 1, s -> true);
            assertEquals(List.of(SmartSeatPlanner.acrossSlot(h)), duel, "Duel across mismatch for h=" + h);

            // N=3: equilateral triangle matching human parity ({0,2,4} or {1,3,5})
            List<Integer> tri = SmartSeatPlanner.chooseBotSlots(human, 2, s -> true);
            assertEquals(2, tri.size());
            for (int b : tri) {
                assertEquals(h % 2, b % 2, "Triangle bot must share parity with human h=" + h);
            }

            // N=4: symmetric opposite-pair quad (long-side {0,1,3,4} for long-side human; end-cap quad for 2/5)
            List<Integer> quad = SmartSeatPlanner.chooseBotSlots(human, 3, s -> true);
            assertEquals(3, quad.size());
            Set<Integer> all4 = new HashSet<>(quad);
            all4.add(h);
            assertTrue(all4.contains(SmartSeatPlanner.oppositeSlot(h)),
                    "4-player quad must contain exact opposite slot of h=" + h);
            if (!SmartSeatPlanner.isEndCapSlot(h)) {
                assertEquals(Set.of(0, 1, 3, 4), all4, "Long-side human must get {0,1,3,4} quad");
            }

            // N=5: 4 bots leave 1 slot empty (preferring an unoccupied end-cap)
            List<Integer> five = SmartSeatPlanner.chooseBotSlots(human, 4, s -> true);
            assertEquals(4, five.size());
            assertFalse(five.contains(h));

            // N=6: all remaining 5 slots filled
            List<Integer> six = SmartSeatPlanner.chooseBotSlots(human, 5, s -> true);
            assertEquals(5, six.size());
            assertFalse(six.contains(h));
        }
    }

    @Test
    void smartSeatPlanner_team2v2_soloAndMultiplayerMinimalSwapsAndPhysicalChairGuard() {
        UUID h1 = UUID.fromString("00000000-0000-0000-0000-000000000101");
        UUID h2 = UUID.fromString("00000000-0000-0000-0000-000000000102");
        UUID h3 = UUID.fromString("00000000-0000-0000-0000-000000000103");
        UUID h4 = UUID.fromString("00000000-0000-0000-0000-000000000104");
        SeatPlayerInfo b0 = BotIdentityRegistry.getBotInfo(0, 0);
        SeatPlayerInfo b1 = BotIdentityRegistry.getBotInfo(1, 1);
        SeatPlayerInfo b2 = BotIdentityRegistry.getBotInfo(2, 3);

        // 1) Solo (1 human at every chair 0..5 + 3 bots): 0 human moves, bot partner sits at (h+3)%6
        for (int hSlot = 0; hSlot < SeatRing.SEAT_COUNT; hSlot++) {
            List<SeatPlayerInfo> roster = List.of(
                    new SeatPlayerInfo(h1, "Host", hSlot), b0, b1, b2);
            Map<UUID, Integer> teams = Map.of(
                    h1, 0, b1.uuid(), 0,
                    b0.uuid(), 1, b2.uuid(), 1);
            SmartSeatPlanner.TeamSeatingPlan plan = SmartSeatPlanner.planTeamSeating(
                    roster, teams, TeamRuleProfile.TWO_VS_TWO, s -> true, false);
            assertTrue(plan.strictAlternating());
            assertEquals(0, plan.humansMoved());
            assertEquals(hSlot, plan.seatByParticipant().get(h1));
            assertEquals(SmartSeatPlanner.oppositeSlot(hSlot), plan.seatByParticipant().get(b1.uuid()));
        }

        // 2) Multiplayer 2 adjacent humans on SAME team:
        //    - In lobby (allowMoveHumans=false): humans stay put
        //    - On start (allowMoveHumans=true): ONLY 1 human moves (host stays!), teammates sit strictly opposite
        List<SeatPlayerInfo> twoHumansSame = List.of(
                new SeatPlayerInfo(h1, "Alice", 0),
                new SeatPlayerInfo(h2, "Bob", 1),
                b0, b1);
        Map<UUID, Integer> sameTeam = Map.of(h1, 0, h2, 0, b0.uuid(), 1, b1.uuid(), 1);

        SmartSeatPlanner.TeamSeatingPlan lobbyPlan = SmartSeatPlanner.planTeamSeating(
                twoHumansSame, sameTeam, TeamRuleProfile.TWO_VS_TWO, s -> true, false);
        assertEquals(0, lobbyPlan.humansMoved());
        assertEquals(0, lobbyPlan.seatByParticipant().get(h1));
        assertEquals(1, lobbyPlan.seatByParticipant().get(h2));

        SmartSeatPlanner.TeamSeatingPlan startPlan = SmartSeatPlanner.planTeamSeating(
                twoHumansSame, sameTeam, TeamRuleProfile.TWO_VS_TWO, s -> true, true);
        assertTrue(startPlan.strictAlternating());
        assertEquals(1, startPlan.humansMoved());
        assertEquals(0, startPlan.seatByParticipant().get(h1), "Host should remain stationary");
        assertEquals(3, startPlan.seatByParticipant().get(h2), "Teammate must move strictly opposite host");

        // 3) Missing physical chair guard: if only slots 0 and 1 have physical chairs, never move humans to missing chair
        SmartSeatPlanner.TeamSeatingPlan guarded = SmartSeatPlanner.planTeamSeating(
                twoHumansSame, sameTeam, TeamRuleProfile.TWO_VS_TWO, s -> s == 0 || s == 1, true);
        assertFalse(guarded.strictAlternating());
        assertEquals(0, guarded.humansMoved());
        assertEquals(0, guarded.seatByParticipant().get(h1));
        assertEquals(1, guarded.seatByParticipant().get(h2));

        // 4) 4 humans scrambled (0,1 = T0; 3,4 = T1): minimum 2 swaps to make opposite teams
        List<SeatPlayerInfo> fourHumans = List.of(
                new SeatPlayerInfo(h1, "P1", 0),
                new SeatPlayerInfo(h2, "P2", 1),
                new SeatPlayerInfo(h3, "P3", 3),
                new SeatPlayerInfo(h4, "P4", 4));
        Map<UUID, Integer> scrambled = Map.of(h1, 0, h2, 0, h3, 1, h4, 1);
        SmartSeatPlanner.TeamSeatingPlan fourPlan = SmartSeatPlanner.planTeamSeating(
                fourHumans, scrambled, TeamRuleProfile.TWO_VS_TWO, s -> true, true);
        assertTrue(fourPlan.strictAlternating());
        assertEquals(2, fourPlan.humansMoved());
        assertEquals(SmartSeatPlanner.oppositeSlot(fourPlan.seatByParticipant().get(h1)),
                fourPlan.seatByParticipant().get(h2));
        assertEquals(SmartSeatPlanner.oppositeSlot(fourPlan.seatByParticipant().get(h3)),
                fourPlan.seatByParticipant().get(h4));
    }

    @Test
    void smartSeatPlanner_supports3v3And2v2v2StrictAlternatingTeams() {
        List<SeatPlayerInfo> six = new ArrayList<>();
        UUID[] ids = new UUID[6];
        for (int i = 0; i < 6; i++) {
            ids[i] = new UUID(0L, 200L + i);
            six.add(new SeatPlayerInfo(ids[i], "P" + i, i));
        }

        // 3v3: scrambled {0,1,2}=T0, {3,4,5}=T1 -> alternates {0,2,4} vs {1,3,5} with minimal moves (2 moves)
        Map<UUID, Integer> teams3v3 = Map.of(
                ids[0], 0, ids[1], 0, ids[2], 0,
                ids[3], 1, ids[4], 1, ids[5], 1);
        SmartSeatPlanner.TeamSeatingPlan plan3v3 = SmartSeatPlanner.planTeamSeating(
                six, teams3v3, TeamRuleProfile.THREE_VS_THREE, s -> true, true);
        assertTrue(plan3v3.strictAlternating());
        assertEquals(2, plan3v3.humansMoved());
        for (int i = 0; i < 6; i++) {
            int curTeam = teams3v3.get(plan3v3.orderedParticipants().get(i).uuid());
            int nextTeam = teams3v3.get(plan3v3.orderedParticipants().get((i + 1) % 6).uuid());
            assertNotEquals(curTeam, nextTeam, "3v3 must strictly alternate clockwise");
        }

        // 2v2v2: teammates strictly opposite (slot+3)%6
        Map<UUID, Integer> teams2v2v2 = Map.of(
                ids[0], 0, ids[1], 0,
                ids[2], 1, ids[3], 1,
                ids[4], 2, ids[5], 2);
        SmartSeatPlanner.TeamSeatingPlan plan2v2v2 = SmartSeatPlanner.planTeamSeating(
                six, teams2v2v2, TeamRuleProfile.TWO_VS_TWO_VS_TWO, s -> true, true);
        assertTrue(plan2v2v2.strictAlternating());
        assertEquals(SmartSeatPlanner.oppositeSlot(plan2v2v2.seatByParticipant().get(ids[0])),
                plan2v2v2.seatByParticipant().get(ids[1]));
        assertEquals(SmartSeatPlanner.oppositeSlot(plan2v2v2.seatByParticipant().get(ids[2])),
                plan2v2v2.seatByParticipant().get(ids[3]));
        assertEquals(SmartSeatPlanner.oppositeSlot(plan2v2v2.seatByParticipant().get(ids[4])),
                plan2v2v2.seatByParticipant().get(ids[5]));
    }
}
