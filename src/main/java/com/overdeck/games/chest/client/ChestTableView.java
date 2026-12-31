package com.overdeck.games.chest.client;

import com.overdeck.core.client.TableGameView;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.games.chest.engine.ChestClientSnapshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 2D HUD and lobby showcase controller for Sunduchok (Chest).
 * Minimal Stage-3 scaffold — full UI implemented in Stage 4.
 */
public final class ChestTableView implements TableGameView<ChestClientSnapshot> {
    @Override
    public void init(Context context, Font font) {
        ChestTable3DInteraction.setActiveTable(context.tablePos());
    }

    @Override
    public void onClosed() {
        ChestTable3DInteraction.clearViewState();
    }

    @Override
    public void onSnapshotUpdated(@Nullable ChestClientSnapshot snapshot) {
        ChestTable3DInteraction.setLatestSnapshot(snapshot);
    }

    @Override
    public void onGameEvent(TableGameEvent event) {
    }

    @Override
    public void updateButtonStates(@Nullable ChestClientSnapshot snapshot, boolean chromeModalOpen) {
    }

    @Override
    public void render(GuiGraphics graphics, Font font, @Nullable ChestClientSnapshot snapshot,
                       float partialTick, int mouseX, int mouseY) {
        ChestTable3DInteraction.updateHover(mouseX, mouseY, false);
    }

    @Override
    public void renderTopOverlays(GuiGraphics graphics, Font font, @Nullable ChestClientSnapshot snapshot,
                                  int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void renderTooltips(GuiGraphics graphics, Font font, @Nullable ChestClientSnapshot snapshot,
                               int mouseX, int mouseY) {
    }

    @Override
    public boolean mouseClickedModal(@Nullable ChestClientSnapshot snapshot, double mouseX, double mouseY,
                                     int button, Consumer<GuiEventListener> focusSetter) {
        return false;
    }

    @Override
    public boolean mouseClicked(@Nullable ChestClientSnapshot snapshot, double mouseX, double mouseY, int button) {
        return false;
    }

    @Override
    public boolean mouseReleased(@Nullable ChestClientSnapshot snapshot, double mouseX, double mouseY, int button) {
        return false;
    }

    @Override
    public Map<UUID, float[]> getSeatPositions() {
        return Map.of();
    }
}
