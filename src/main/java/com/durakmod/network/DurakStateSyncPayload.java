package com.durakmod.network;

import com.durakmod.DurakMod;
import com.durakmod.game.Card;
import com.durakmod.game.ClientGameSnapshot;
import com.durakmod.game.GameMode;
import com.durakmod.game.GamePhase;
import com.durakmod.game.Suit;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public record DurakStateSyncPayload(
        BlockPos tablePos,
        ClientGameSnapshot snapshot
) implements CustomPacketPayload {

    public static final Type<DurakStateSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "durak_state_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DurakStateSyncPayload> STREAM_CODEC =
            StreamCodec.of(DurakStateSyncPayload::encode, DurakStateSyncPayload::decode);

    private static void writeOptionalUuid(RegistryFriendlyByteBuf buf, @Nullable UUID uuid) {
        buf.writeBoolean(uuid != null);
        if (uuid != null) {
            buf.writeUUID(uuid);
        }
    }

    @Nullable
    private static UUID readOptionalUuid(RegistryFriendlyByteBuf buf) {
        return buf.readBoolean() ? buf.readUUID() : null;
    }

    private static void encode(RegistryFriendlyByteBuf buf, DurakStateSyncPayload payload) {
        buf.writeBlockPos(payload.tablePos);
        ClientGameSnapshot s = payload.snapshot;

        buf.writeByte(s.phase().getId());
        buf.writeByte(s.mode().getId());
        writeOptionalUuid(buf, s.hostUuid());
        buf.writeUUID(s.viewerUuid());
        buf.writeBoolean(s.spectator());

        buf.writeByte(s.trumpSuit() != null ? s.trumpSuit().getId() : -1);
        buf.writeByte(s.bottomTrumpCard() != null ? s.bottomTrumpCard().getId() : -1);
        buf.writeVarInt(s.deckCount());
        buf.writeVarInt(s.discardCount());
        buf.writeBoolean(s.firstBitoHappened());
        buf.writeByte(s.maxBoutCards());

        buf.writeVarInt(s.myHand().size());
        for (Card card : s.myHand()) {
            buf.writeByte(card.getId());
        }

        buf.writeVarInt(s.tableSlots().size());
        for (ClientGameSnapshot.TableSlotView slot : s.tableSlots()) {
            buf.writeByte(slot.attackCard().getId());
            buf.writeByte(slot.defenseCard() != null ? slot.defenseCard().getId() : -1);
        }

        buf.writeVarInt(s.players().size());
        for (ClientGameSnapshot.PlayerPublicInfo p : s.players()) {
            buf.writeUUID(p.uuid());
            buf.writeUtf(p.name(), 64);
            buf.writeVarInt(p.cardCount());
            int pFlags = (p.host() ? 1 : 0)
                    | (p.bot() ? 2 : 0)
                    | (p.mainAttacker() ? 4 : 0)
                    | (p.defender() ? 8 : 0)
                    | (p.passed() ? 16 : 0)
                    | (p.finished() ? 32 : 0)
                    | (p.leftTable() ? 64 : 0);
            buf.writeByte(pFlags);
            buf.writeVarInt(p.wins());
            buf.writeVarInt(p.losses());
            buf.writeByte(p.epoletLevel());
        }

        buf.writeVarInt(s.currentlySeatedCount());
        buf.writeByte(s.botCount());
        writeOptionalUuid(buf, s.mainAttackerUuid());
        writeOptionalUuid(buf, s.defenderUuid());
        writeOptionalUuid(buf, s.currentDrawerUuid());
        writeOptionalUuid(buf, s.loserUuid());
        buf.writeBoolean(s.draw());

        int actionFlags = (s.canStartGame() ? 1 : 0)
                | (s.canToggleMode() ? 2 : 0)
                | (s.canAddBot() ? 4 : 0)
                | (s.canRemoveBot() ? 8 : 0)
                | (s.canBitoOrPass() ? 16 : 0)
                | (s.canTake() ? 32 : 0)
                | (s.canDrawFromDeck() ? 64 : 0)
                | (s.canContinueSession() ? 128 : 0)
                | (s.canNewGame() ? 256 : 0)
                | (s.canReturnToLobby() ? 512 : 0)
                | (s.canVoteReplaceBot() ? 1024 : 0)
                | (s.canAbortPausedMatch() ? 2048 : 0)
                | (s.lastMatchEpoletsAwarded() ? 4096 : 0)
                | (s.viewerCanBluff() ? 8192 : 0);
        buf.writeVarInt(actionFlags);

        buf.writeVarInt(s.roundsPlayed());
        buf.writeUtf(s.pausedLeaverName(), 128);
        buf.writeByte(s.replaceVotesHave());
        buf.writeByte(s.replaceVotesNeeded());
        buf.writeByte(s.lastMatchEpoletsLevel());

        buf.writeUtf(s.statusKey(), 128);
        buf.writeUtf(s.statusArg1(), 64);
        buf.writeUtf(s.statusArg2(), 64);
    }

    private static DurakStateSyncPayload decode(RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();

        GamePhase phase = GamePhase.fromId(buf.readByte());
        GameMode mode = GameMode.fromId(buf.readByte());
        UUID hostUuid = readOptionalUuid(buf);
        UUID viewerUuid = buf.readUUID();
        boolean spectator = buf.readBoolean();

        int trumpId = buf.readByte();
        Suit trumpSuit = trumpId >= 0 ? Suit.fromId(trumpId) : null;
        int bottomId = buf.readByte();
        Card bottomCard = bottomId >= 0 ? Card.fromId(bottomId) : null;
        int deckCount = buf.readVarInt();
        int discardCount = buf.readVarInt();
        boolean firstBito = buf.readBoolean();
        int maxBoutCards = buf.readByte();

        int handSize = buf.readVarInt();
        List<Card> myHand = new ArrayList<>(handSize);
        for (int i = 0; i < handSize; i++) {
            myHand.add(Card.fromId(buf.readByte()));
        }

        int slotCount = buf.readVarInt();
        List<ClientGameSnapshot.TableSlotView> slots = new ArrayList<>(slotCount);
        for (int i = 0; i < slotCount; i++) {
            Card atk = Card.fromId(buf.readByte());
            int defId = buf.readByte();
            Card def = defId >= 0 ? Card.fromId(defId) : null;
            slots.add(new ClientGameSnapshot.TableSlotView(atk, def));
        }

        int playerCount = buf.readVarInt();
        List<ClientGameSnapshot.PlayerPublicInfo> players = new ArrayList<>(playerCount);
        for (int i = 0; i < playerCount; i++) {
            UUID uuid = buf.readUUID();
            String name = buf.readUtf(64);
            int cardCount = buf.readVarInt();
            int pFlags = buf.readUnsignedByte();
            int wins = buf.readVarInt();
            int losses = buf.readVarInt();
            int epoletLevel = buf.readUnsignedByte();
            players.add(new ClientGameSnapshot.PlayerPublicInfo(
                    uuid,
                    name,
                    cardCount,
                    (pFlags & 1) != 0,
                    (pFlags & 2) != 0,
                    (pFlags & 4) != 0,
                    (pFlags & 8) != 0,
                    (pFlags & 16) != 0,
                    (pFlags & 32) != 0,
                    (pFlags & 64) != 0,
                    wins,
                    losses,
                    epoletLevel
            ));
        }

        int currentlySeatedCount = buf.readVarInt();
        int botCount = buf.readUnsignedByte();
        UUID mainAttackerUuid = readOptionalUuid(buf);
        UUID defenderUuid = readOptionalUuid(buf);
        UUID currentDrawerUuid = readOptionalUuid(buf);
        UUID loserUuid = readOptionalUuid(buf);
        boolean draw = buf.readBoolean();

        int actionFlags = buf.readVarInt();
        boolean canStartGame = (actionFlags & 1) != 0;
        boolean canToggleMode = (actionFlags & 2) != 0;
        boolean canAddBot = (actionFlags & 4) != 0;
        boolean canRemoveBot = (actionFlags & 8) != 0;
        boolean canBitoOrPass = (actionFlags & 16) != 0;
        boolean canTake = (actionFlags & 32) != 0;
        boolean canDrawFromDeck = (actionFlags & 64) != 0;
        boolean canContinueSession = (actionFlags & 128) != 0;
        boolean canNewGame = (actionFlags & 256) != 0;
        boolean canReturnToLobby = (actionFlags & 512) != 0;
        boolean canVoteReplaceBot = (actionFlags & 1024) != 0;
        boolean canAbortPausedMatch = (actionFlags & 2048) != 0;
        boolean lastMatchEpoletsAwarded = (actionFlags & 4096) != 0;
        boolean viewerCanBluff = (actionFlags & 8192) != 0;

        int roundsPlayed = buf.readVarInt();
        String pausedLeaverName = buf.readUtf(128);
        int replaceVotesHave = buf.readUnsignedByte();
        int replaceVotesNeeded = buf.readUnsignedByte();
        int lastMatchEpoletsLevel = buf.readUnsignedByte();

        String statusKey = buf.readUtf(128);
        String statusArg1 = buf.readUtf(64);
        String statusArg2 = buf.readUtf(64);

        ClientGameSnapshot snapshot = new ClientGameSnapshot(
                phase, mode, hostUuid, viewerUuid, spectator,
                trumpSuit, bottomCard, deckCount, discardCount, firstBito, maxBoutCards,
                myHand, slots, players, currentlySeatedCount, botCount,
                mainAttackerUuid, defenderUuid, currentDrawerUuid, loserUuid, draw,
                canStartGame, canToggleMode, canAddBot, canRemoveBot,
                canBitoOrPass, canTake, canDrawFromDeck, canContinueSession, canNewGame, canReturnToLobby,
                roundsPlayed, canVoteReplaceBot, canAbortPausedMatch, pausedLeaverName,
                replaceVotesHave, replaceVotesNeeded, lastMatchEpoletsAwarded, lastMatchEpoletsLevel,
                viewerCanBluff,
                statusKey, statusArg1, statusArg2
        );
        return new DurakStateSyncPayload(pos, snapshot);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
