package com.durakmod.game;

import java.util.UUID;

public final class TableSlot {
    private final Card attackCard;
    private Card defenseCard;
    private boolean bluffed;
    private final UUID attackerUuid;

    public TableSlot(Card attackCard, UUID attackerUuid) {
        this.attackCard = attackCard;
        this.attackerUuid = attackerUuid;
    }

    public Card getAttackCard() {
        return attackCard;
    }

    public Card getDefenseCard() {
        return defenseCard;
    }

    public void setDefenseCard(Card defenseCard) {
        setDefenseCard(defenseCard, false);
    }

    public void setDefenseCard(Card defenseCard, boolean bluffed) {
        this.defenseCard = defenseCard;
        this.bluffed = defenseCard != null && bluffed;
    }

    public boolean isBluffed() {
        return bluffed;
    }

    public Card removeDefenseCard() {
        Card removed = this.defenseCard;
        this.defenseCard = null;
        this.bluffed = false;
        return removed;
    }

    public UUID getAttackerUuid() {
        return attackerUuid;
    }

    public boolean isDefended() {
        return defenseCard != null;
    }
}
