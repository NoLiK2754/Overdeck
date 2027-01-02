package com.overdeck.games.poker.client;

import com.overdeck.core.client.TableGameView;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.games.poker.engine.PokerClientSnapshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 2D HUD and interactive betting controls for Texas Hold'em Poker (expanded in Stage 4).
 */
public final class PokerTableView implements TableGameView<PokerClientSnapshot> {
    @Nullable
    private Context ctx;

    @Override
    public void init(Context context, Font font) {
        this.ctx = context;
        PokerTable3DInteraction.setActiveTable(context.tablePos());
    }

    @Override
    public void onClosed() {
        PokerTable3DInteraction.clearViewState();
    }

    @Override
    public void onSnapshotUpdated(@Nullable PokerClientSnapshot snapshot) {
        PokerTable3DInteraction.setLatestSnapshot(snapshot);
    }

    @Override
    public void onGameEvent(TableGameEvent event) {
        // Sound & FX handling wired in Stage 4
    }

    @Override
    public void updateButtonStates(@Nullable PokerClientSnapshot snapshot, boolean chromeModalOpen) {
        // Interactive lobby & betting buttons wired in Stage 4
    }

    @Override
    public void render(GuiGraphics graphics, Font font, @Nullable PokerClientSnapshot snapshot,
                       float partialTick, int mouseX, int mouseY) {
        PokerTable3DInteraction.updateHover(mouseX, mouseY, false);
    }

    @Override
    public void renderTopOverlays(GuiGraphics graphics, Font font, @Nullable PokerClientSnapshot snapshot,
                                  int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void renderTooltips(GuiGraphics graphics, Font font, @Nullable PokerClientSnapshot snapshot,
                               int mouseX, int mouseY) {
    }

    @Override
    public boolean mouseClickedModal(@Nullable PokerClientSnapshot snapshot, double mouseX, double mouseY,
                                     int button, Consumer<GuiEventListener> focusSetter) {
        return false;
    }

    @Override
    public boolean mouseClicked(@Nullable PokerClientSnapshot snapshot, double mouseX, double mouseY, int button) {
        return false;
    }

    @Override
    public boolean mouseReleased(@Nullable PokerClientSnapshot snapshot, double mouseX, double mouseY, int button) {
        return false;
    }

    @Override
    public Map<UUID, float[]> getSeatPositions() {
        return Collections.emptyMap();
    }
}
