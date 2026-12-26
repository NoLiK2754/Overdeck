package com.durakmod.games.durak.engine;

import com.durakmod.core.card.Card;
import java.util.UUID;

public final class DurakTableSlot {
    private final Card attackCard;
    private Card defenseCard;
    private final boolean attackBluffed;
    private boolean defenseBluffed;
    private final UUID attackerUuid;

    public DurakTableSlot(Card attackCard, UUID attackerUuid) {
        this(attackCard, attackerUuid, false);
    }

    public DurakTableSlot(Card attackCard, UUID attackerUuid, boolean attackBluffed) {
        this.attackCard = attackCard;
        this.attackerUuid = attackerUuid;
        this.attackBluffed = attackBluffed;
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
        this.defenseBluffed = defenseCard != null && bluffed;
    }

    public boolean isAttackBluffed() {
        return attackBluffed;
    }

    public boolean isDefenseBluffed() {
        return defenseBluffed;
    }

    public boolean isBluffed() {
        return attackBluffed || isDefenseBluffed();
    }

    public Card removeDefenseCard() {
        Card removed = this.defenseCard;
        this.defenseCard = null;
        this.defenseBluffed = false;
        return removed;
    }

    public UUID getAttackerUuid() {
        return attackerUuid;
    }

    public boolean isDefended() {
        return defenseCard != null;
    }
}
