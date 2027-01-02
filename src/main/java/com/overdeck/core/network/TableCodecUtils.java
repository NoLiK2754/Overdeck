package com.overdeck.core.network;

import com.overdeck.core.card.Card;
import com.overdeck.core.card.Rank;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Shared binary codec helpers used across all game module {@code *Codecs} classes.
 */
public final class TableCodecUtils {
    private TableCodecUtils() {
    }

    public static void writeOptionalUuid(RegistryFriendlyByteBuf buf, @Nullable UUID uuid) {
        buf.writeBoolean(uuid != null);
        if (uuid != null) {
            buf.writeUUID(uuid);
        }
    }

    @Nullable
    public static UUID readOptionalUuid(RegistryFriendlyByteBuf buf) {
        return buf.readBoolean() ? buf.readUUID() : null;
    }

    public static void writeOptionalCard(RegistryFriendlyByteBuf buf, @Nullable Card card) {
        buf.writeByte(card != null ? card.getId() : -1);
    }

    @Nullable
    public static Card readOptionalCard(RegistryFriendlyByteBuf buf) {
        int id = buf.readByte();
        return (id >= 0 && id < Card.TOTAL_CARDS) ? Card.fromId(id) : null;
    }

    public static void writeOptionalRank(RegistryFriendlyByteBuf buf, @Nullable Rank rank) {
        buf.writeByte(rank != null ? rank.ordinal() : -1);
    }

    @Nullable
    public static Rank readOptionalRank(RegistryFriendlyByteBuf buf) {
        int ord = buf.readByte();
        return (ord >= 0 && ord < Rank.values().length) ? Rank.fromOrdinal(ord) : null;
    }
}
