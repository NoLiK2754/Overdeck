package com.overdeck.games.durak.engine;

import com.overdeck.core.card.Card;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

public final class DurakTableSlot {
    private static final AtomicLong NEXT_SLOT_UID = new AtomicLong(1L);

    private final long slotUid;
    private final Card attackCard;
    private Card defenseCard;
    private final boolean attackBluffed;
    private final boolean attackBluffBotDetected;
    private boolean attackBluffExposed;
    private boolean defenseBluffed;
    private boolean defenseBluffBotDetected;
    private UUID attackerUuid;
    private int attackerSeatIndex;

    public DurakTableSlot(Card attackCard, UUID attackerUuid) {
        this(attackCard, attackerUuid, -1, false, false);
    }

    public DurakTableSlot(Card attackCard, UUID attackerUuid, boolean attackBluffed) {
        this(attackCard, attackerUuid, -1, attackBluffed, false);
    }

    public DurakTableSlot(Card attackCard, UUID attackerUuid, boolean attackBluffed, boolean attackBluffBotDetected) {
        this(attackCard, attackerUuid, -1, attackBluffed, attackBluffBotDetected);
    }

    public DurakTableSlot(Card attackCard, UUID attackerUuid, int attackerSeatIndex, boolean attackBluffed, boolean attackBluffBotDetected) {
        this.slotUid = NEXT_SLOT_UID.getAndIncrement();
        this.attackCard = attackCard;
        this.attackerUuid = attackerUuid;
        this.attackerSeatIndex = attackerSeatIndex;
        this.attackBluffed = attackBluffed;
        this.attackBluffBotDetected = attackBluffed && attackBluffBotDetected;
    }

    public long getSlotUid() {
        return slotUid;
    }

    public Card getAttackCard() {
        return attackCard;
    }

    public Card getDefenseCard() {
        return defenseCard;
    }

    public void setDefenseCard(Card defenseCard) {
        setDefenseCard(defenseCard, false, false);
    }

    public void setDefenseCard(Card defenseCard, boolean bluffed) {
        setDefenseCard(defenseCard, bluffed, false);
    }

    public void setDefenseCard(Card defenseCard, boolean bluffed, boolean botDetected) {
        this.defenseCard = defenseCard;
        this.defenseBluffed = defenseCard != null && bluffed;
        this.defenseBluffBotDetected = this.defenseBluffed && botDetected;
    }

    public boolean isAttackBluffed() {
        return attackBluffed;
    }

    public boolean isAttackBluffBotDetected() {
        return attackBluffBotDetected;
    }

    public boolean isAttackBluffExposed() {
        return attackBluffExposed;
    }

    public void markAttackBluffExposed() {
        this.attackBluffExposed = true;
    }

    public boolean isDefenseBluffed() {
        return defenseBluffed;
    }

    public boolean isDefenseBluffBotDetected() {
        return defenseBluffBotDetected;
    }

    public boolean isBluffed() {
        return attackBluffed || isDefenseBluffed();
    }

    public Card removeDefenseCard() {
        Card removed = this.defenseCard;
        this.defenseCard = null;
        this.defenseBluffed = false;
        this.defenseBluffBotDetected = false;
        return removed;
    }

    public UUID getAttackerUuid() {
        return attackerUuid;
    }

    public int getAttackerSeatIndex() {
        return attackerSeatIndex;
    }

    void setAttackerSeatIndex(int attackerSeatIndex) {
        this.attackerSeatIndex = attackerSeatIndex;
    }

    void remapAttackerUuid(UUID oldUuid, UUID newUuid) {
        if (Objects.equals(this.attackerUuid, oldUuid) && newUuid != null) {
            this.attackerUuid = newUuid;
        }
    }

    public boolean isDefended() {
        return defenseCard != null;
    }
}
