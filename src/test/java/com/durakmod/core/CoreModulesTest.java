package com.durakmod.core;

import com.durakmod.core.card.Card;
import com.durakmod.core.card.Deck;
import com.durakmod.core.card.HandShuffler;
import com.durakmod.core.lobby.BotIdentityRegistry;
import com.durakmod.core.lobby.SeatPlayerInfo;
import com.durakmod.core.lobby.SeatRing;
import com.durakmod.core.lobby.TableHandHoverTracker;
import com.durakmod.core.media.AudioErrorClassifier;
import com.durakmod.core.media.DirectStreamResolver;
import com.durakmod.core.media.RadioSlotTracker;
import com.durakmod.core.media.YoutubeUrlValidator;
import com.durakmod.core.util.ApproximateCardCount;
import com.durakmod.core.util.TableTransformMath;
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

    @Test
    void tableTransformMath_snapsAllChairSlotsAndDiagonalTieBreakers() {
        // Verify all 6 fixed TableChairSlots offsets
        assertEquals(0.0F, TableTransformMath.snapAngleDegrees(0, 2, TableTransformMath.CardinalFacing.NORTH));
        assertEquals(270.0F, TableTransformMath.snapAngleDegrees(-2, 1, TableTransformMath.CardinalFacing.EAST));
        assertEquals(270.0F, TableTransformMath.snapAngleDegrees(-2, -1, TableTransformMath.CardinalFacing.EAST));
        assertEquals(180.0F, TableTransformMath.snapAngleDegrees(0, -2, TableTransformMath.CardinalFacing.SOUTH));
        assertEquals(90.0F, TableTransformMath.snapAngleDegrees(2, -1, TableTransformMath.CardinalFacing.WEST));
        assertEquals(90.0F, TableTransformMath.snapAngleDegrees(2, 1, TableTransformMath.CardinalFacing.WEST));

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
        int[][] coords = {
                {0, -2},  // Seat 1: North (12h)
                {2, -1},  // Seat 2: ENE (2h)
                {2, 1},   // Seat 3: ESE (4h)
                {0, 2},   // Seat 4: South (6h)
                {-2, 1},  // Seat 5: WSW (8h)
                {-2, -1}  // Seat 6: WNW (10h)
        };
        double prevAz = -1.0;
        for (int[] c : coords) {
            double az = (Math.atan2(c[0], -c[1]) + 2.0 * Math.PI) % (2.0 * Math.PI);
            assertTrue(az > prevAz, "Slots must be strictly increasing clockwise azimuth from North");
            prevAz = az;
        }
        assertEquals(0.0, (Math.atan2(0, 1) + 2.0 * Math.PI) % (2.0 * Math.PI), 1e-9);
        assertEquals(Math.PI * 0.5, (Math.atan2(1, 0) + 2.0 * Math.PI) % (2.0 * Math.PI), 1e-9);
        assertEquals(Math.PI, (Math.atan2(0, -1) + 2.0 * Math.PI) % (2.0 * Math.PI), 1e-9);
        assertEquals(Math.PI * 1.5, (Math.atan2(-1, 0) + 2.0 * Math.PI) % (2.0 * Math.PI), 1e-9);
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
    void botIdentityRegistry_fillsSeatsSequentially1To6_andRemovesHighest() {
        UUID h1 = UUID.fromString("00000000-0000-0000-0000-000000000021");
        List<SeatPlayerInfo> humans = List.of(new SeatPlayerInfo(h1, "Host", 2)); // occupies Seat 3 (index 2)

        List<SeatPlayerInfo> withTwoBots = BotIdentityRegistry.buildEffectiveSeats(humans, 2, 6);
        assertEquals(3, withTwoBots.size());
        assertEquals(0, withTwoBots.get(0).chairSlotIndex()); // Bot 1 -> Seat 1
        assertEquals(1, withTwoBots.get(1).chairSlotIndex()); // Bot 2 -> Seat 2
        assertEquals(2, withTwoBots.get(2).chairSlotIndex()); // Human -> Seat 3
        assertEquals(h1, withTwoBots.get(2).uuid());

        List<SeatPlayerInfo> withThreeBots = BotIdentityRegistry.buildEffectiveSeats(humans, 3, 6);
        assertEquals(4, withThreeBots.size());
        assertEquals(3, withThreeBots.get(3).chairSlotIndex()); // Bot 3 -> Seat 4 (skips occupied Seat 3)

        List<SeatPlayerInfo> removedOne = BotIdentityRegistry.buildEffectiveSeats(humans, 2, 6);
        assertEquals(3, removedOne.size());
        assertTrue(removedOne.stream().noneMatch(s -> s.chairSlotIndex() == 3));
    }

    @Test
    void handShuffler_preservesExactCardsAndChangesOrderForTwoOrMore() {
        List<Card> single = new java.util.ArrayList<>(List.of(new Card(com.durakmod.core.card.Suit.SPADES, com.durakmod.core.card.Rank.ACE)));
        assertFalse(HandShuffler.shuffleGuaranteedChange(single, new Random(1)));

        List<Card> hand = new java.util.ArrayList<>(List.of(
                new Card(com.durakmod.core.card.Suit.SPADES, com.durakmod.core.card.Rank.SIX),
                new Card(com.durakmod.core.card.Suit.HEARTS, com.durakmod.core.card.Rank.SEVEN),
                new Card(com.durakmod.core.card.Suit.DIAMONDS, com.durakmod.core.card.Rank.EIGHT),
                new Card(com.durakmod.core.card.Suit.CLUBS, com.durakmod.core.card.Rank.NINE)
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
}
