package com.overdeck.core.client;

import com.overdeck.core.betting.TableBettingSnapshot;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.game.TableGameAction;
import com.overdeck.core.game.TableGameEvent;
import com.overdeck.core.game.TableGameSnapshot;
import com.overdeck.core.team.TableTeamSnapshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Client-side 2D GUI contract hosted inside {@link TableScreen}.
 * Shared chrome (table backdrop, snowfall, volume slider, emotes, music modal & mini-player)
 * is managed by {@link TableScreen}.
 */
public interface TableGameView<S extends TableGameSnapshot> {

    interface Context {
        BlockPos tablePos();

        void sendAction(TableGameAction action);

        default void selectGame(ResourceLocation gameId) {
        }

        TableGeometry geometry();

        void addBaseWidget(AbstractWidget widget);

        void addOverlayWidget(AbstractWidget widget);

        default boolean isFocusMode() {
            return false;
        }

        default TableBettingSnapshot bettingSnapshot() {
            return TableBettingSnapshot.EMPTY;
        }

        default TableTeamSnapshot teamSnapshot() {
            return TableTeamSnapshot.EMPTY;
        }
    }

    void init(Context context, Font font);

    default void onClosed() {
    }

    void onSnapshotUpdated(@Nullable S snapshot);

    void onGameEvent(TableGameEvent event);

    void updateButtonStates(@Nullable S snapshot, boolean chromeModalOpen);

    void render(GuiGraphics graphics, Font font, @Nullable S snapshot, float partialTick, int mouseX, int mouseY);

    void renderTopOverlays(GuiGraphics graphics, Font font, @Nullable S snapshot, int mouseX, int mouseY, float partialTick);

    void renderTooltips(GuiGraphics graphics, Font font, @Nullable S snapshot, int mouseX, int mouseY);

    boolean mouseClickedModal(@Nullable S snapshot,
                              double mouseX,
                              double mouseY,
                              int button,
                              Consumer<GuiEventListener> focusSetter);

    boolean mouseClicked(@Nullable S snapshot, double mouseX, double mouseY, int button);

    default boolean mouseDragged(@Nullable S snapshot, double mouseX, double mouseY, int button,
                                 double dragX, double dragY) {
        return false;
    }

    boolean mouseReleased(@Nullable S snapshot, double mouseX, double mouseY, int button);

    default boolean toggleHandSortMode(@Nullable S snapshot) {
        return false;
    }

    default boolean autoSortHand(@Nullable S snapshot) {
        return false;
    }

    default boolean mouseScrolled(@Nullable S snapshot, double mouseX, double mouseY, double scrollX, double scrollY) {
        return false;
    }

    default boolean keyPressed(@Nullable S snapshot, int keyCode, int scanCode, int modifiers) {
        return false;
    }

    default void onMenuReturnToLobby() {
    }

    default void onMenuNewGame() {
    }

    Map<UUID, float[]> getSeatPositions();

    default float[] getViewerEmoteAnchor(TableGeometry geo) {
        int cardH = geo.compactLayout ? 58 : 64;
        return new float[]{geo.centerX, geo.centerY + geo.radiusY - cardH - 46};
    }

    default boolean shouldShowBottomMusicBar(@Nullable S snapshot) {
        return snapshot != null && !snapshot.isFinished();
    }

    default boolean blocksChromeTooltips(@Nullable S snapshot) {
        return snapshot != null && snapshot.isPaused();
    }
}
