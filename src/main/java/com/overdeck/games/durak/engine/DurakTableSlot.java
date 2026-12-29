package com.overdeck.games.durak.engine;

import com.overdeck.core.card.Card;
import java.util.UUID;

public final class DurakTableSlot {
    private final Card attackCard;
    private Card defenseCard;
    private final boolean attackBluffed;
    private final boolean attackBluffBotDetected;
    private boolean attackBluffExposed;
    private boolean defenseBluffed;
    private boolean defenseBluffBotDetected;
    private final UUID attackerUuid;

    public DurakTableSlot(Card attackCard, UUID attackerUuid) {
        this(attackCard, attackerUuid, false, false);
    }

    public DurakTableSlot(Card attackCard, UUID attackerUuid, boolean attackBluffed) {
        this(attackCard, attackerUuid, attackBluffed, false);
    }

    public DurakTableSlot(Card attackCard, UUID attackerUuid, boolean attackBluffed, boolean attackBluffBotDetected) {
        this.attackCard = attackCard;
        this.attackerUuid = attackerUuid;
        this.attackBluffed = attackBluffed;
        this.attackBluffBotDetected = attackBluffed && attackBluffBotDetected;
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

    public boolean isDefended() {
        return defenseCard != null;
    }
}
