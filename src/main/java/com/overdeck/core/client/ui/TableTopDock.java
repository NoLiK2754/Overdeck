package com.overdeck.core.client.ui;

import com.overdeck.core.client.OverdeckClientConfig;
import com.overdeck.core.client.camera.TableCameraManager;
import com.overdeck.core.client.render.DeckStyleRegistry;
import com.overdeck.core.client.render.TableGeometry;
import com.overdeck.core.game.TableGameSnapshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Compact top-right horizontal icon dock ([Camera] [Music] [Deck Style] [Menu]) and its
 * framed dropdown menu (volume slider, client HUD toggles, and match actions).
 */
public final class TableTopDock {
    public interface Callbacks {
        void onToggleCamera();

        Component getCameraTooltip();

        void onToggleMusic();

        void onToggleDeckStyle();

        void onOpeningMenu();

        void onReturnToLobby();

        void onNewGame();

        void onUiScaleChanged();

        void onStateChanged();
    }

    private final Callbacks callbacks;

    private TableIconButton cameraButton;
    private TableIconButton musicDockButton;
    private TableIconButton deckDockButton;
    private TableIconButton menuButton;
    private TableVolumeSlider volumeSlider;
    private TableButton menuUiScaleButton;
    private TableButton menuNametagsButton;
    private TableButton menuMusicBarButton;
    private TableButton menuToLobbyButton;
    private TableButton menuNewGameButton;

    private TableGeometry.RectHitBox menuBounds = new TableGeometry.RectHitBox(0, 0, 0, 0);
    private boolean menuOpen = false;

    public TableTopDock(Callbacks callbacks) {
        this.callbacks = callbacks;
    }

    public boolean isMenuOpen() {
        return menuOpen;
    }

    public void closeMenu() {
        menuOpen = false;
    }

    public void syncVolume() {
        if (volumeSlider != null) {
            volumeSlider.syncFromManager();
        }
    }

    public void init(BlockPos tablePos,
                     TableGeometry geo,
                     Consumer<AbstractWidget> baseWidgetAdder,
                     Consumer<AbstractWidget> overlayWidgetAdder) {
        int dockSize = geo.dockBtnSize;
        int dockY = geo.dockY;

        this.cameraButton = new TableIconButton(
                0, dockY, dockSize,
                TableCameraManager.isTopDownActive() ? TableIconButton.Icon.CAMERA_SEAT : TableIconButton.Icon.CAMERA_TOP,
                b -> callbacks.onToggleCamera(),
                callbacks::getCameraTooltip);
        baseWidgetAdder.accept(this.cameraButton);

        this.musicDockButton = new TableIconButton(
                0, dockY, dockSize,
                TableIconButton.Icon.MUSIC,
                b -> {
                    menuOpen = false;
                    callbacks.onToggleMusic();
                },
                () -> Component.translatable("gui.overdeck.dock.music_tooltip"));
        baseWidgetAdder.accept(this.musicDockButton);

        this.deckDockButton = new TableIconButton(
                0, dockY, dockSize,
                TableIconButton.Icon.DECK_STYLE,
                b -> {
                    menuOpen = false;
                    callbacks.onToggleDeckStyle();
                },
                () -> Component.translatable("gui.overdeck.deck.button_tooltip",
                        Component.translatable(DeckStyleRegistry.getActive().translationKey())));
        baseWidgetAdder.accept(this.deckDockButton);

        this.menuButton = new TableIconButton(
                geo.dockRightX - dockSize, dockY, dockSize,
                TableIconButton.Icon.MENU,
                b -> {
                    callbacks.onOpeningMenu();
                    menuOpen = !menuOpen;
                    callbacks.onStateChanged();
                },
                () -> Component.translatable("gui.overdeck.dock.menu_tooltip"));
        overlayWidgetAdder.accept(this.menuButton);

        int smX = geo.sliderX;
        int smY = geo.sliderY;
        int smW = geo.sliderW;
        int smH = 16;

        this.volumeSlider = new TableVolumeSlider(tablePos, smX, smY, smW, geo.sliderH);
        overlayWidgetAdder.accept(this.volumeSlider);

        this.menuUiScaleButton = new TableButton(
                smX, smY, smW, smH,
                getUiScaleLabel(),
                b -> {
                    OverdeckClientConfig.cycleTableUiScale();
                    callbacks.onUiScaleChanged();
                },
                TableButton.Style.WOOD_GOLD);
        overlayWidgetAdder.accept(this.menuUiScaleButton);

        this.menuNametagsButton = new TableButton(
                smX, smY, smW, smH,
                getOverheadTagsLabel(),
                b -> {
                    OverdeckClientConfig.setShowOverheadNametags(!OverdeckClientConfig.isShowOverheadNametags());
                    callbacks.onStateChanged();
                },
                TableButton.Style.WOOD_GOLD);
        overlayWidgetAdder.accept(this.menuNametagsButton);

        this.menuMusicBarButton = new TableButton(
                smX, smY, smW, smH,
                getMatchMusicBarLabel(),
                b -> {
                    OverdeckClientConfig.setShowMatchMusicBar(!OverdeckClientConfig.isShowMatchMusicBar());
                    callbacks.onStateChanged();
                },
                TableButton.Style.WOOD_GOLD);
        overlayWidgetAdder.accept(this.menuMusicBarButton);

        this.menuToLobbyButton = new TableButton(
                smX, smY, smW, smH,
                Component.translatable("gui.overdeck.button.to_lobby"),
                b -> {
                    menuOpen = false;
                    callbacks.onReturnToLobby();
                },
                TableButton.Style.WOOD_GOLD);
        overlayWidgetAdder.accept(this.menuToLobbyButton);

        this.menuNewGameButton = new TableButton(
                smX, smY, smW, smH,
                Component.translatable("gui.overdeck.button.new_game"),
                b -> {
                    menuOpen = false;
                    callbacks.onNewGame();
                },
                TableButton.Style.WOOD_GOLD);
        overlayWidgetAdder.accept(this.menuNewGameButton);
    }

    public void updateState(TableGeometry geo,
                            @Nullable TableGameSnapshot snap,
                            boolean canToggleCamera,
                            boolean showMusic,
                            boolean showDeckDock,
                            boolean modalOpen,
                            boolean musicModalOpen,
                            boolean deckModalOpen,
                            boolean seatedParticipant) {
        if (cameraButton != null) {
            boolean showCam = canToggleCamera && !modalOpen;
            cameraButton.visible = showCam;
            cameraButton.active = showCam;
            if (showCam) {
                cameraButton.setIcon(TableCameraManager.isTopDownActive()
                        ? TableIconButton.Icon.CAMERA_SEAT : TableIconButton.Icon.CAMERA_TOP);
            }
        }
        if (musicDockButton != null) {
            musicDockButton.visible = showMusic;
            musicDockButton.active = showMusic;
            musicDockButton.setHighlighted(musicModalOpen);
        }
        if (deckDockButton != null) {
            deckDockButton.visible = showDeckDock;
            deckDockButton.active = showDeckDock;
            deckDockButton.setHighlighted(deckModalOpen);
        }
        boolean showMenu = snap != null && !modalOpen;
        if (menuButton != null) {
            menuButton.visible = showMenu;
            menuButton.active = showMenu;
            menuButton.setHighlighted(menuOpen);
        }
        if (!showMenu) {
            menuOpen = false;
        }
        layoutDockButtons(geo);
        layoutDropdown(geo, snap, showMenu, seatedParticipant);
    }

    private void layoutDockButtons(TableGeometry geo) {
        int size = geo.dockBtnSize;
        int gap = geo.dockGap;
        int x = geo.dockRightX;
        int y = geo.dockY;

        TableIconButton[] rightToLeft = {menuButton, deckDockButton, musicDockButton, cameraButton};
        for (TableIconButton btn : rightToLeft) {
            if (btn != null && btn.visible) {
                x -= size;
                btn.setPosition(x, y);
                x -= gap;
            }
        }
    }

    private void layoutDropdown(TableGeometry geo, @Nullable TableGameSnapshot snap,
                                boolean showMenu, boolean seatedParticipant) {
        boolean open = showMenu && menuOpen;
        boolean showMatchActions = open && snap != null && !snap.isLobby() && seatedParticipant;

        int pad = 5;
        int gap = 3;
        int itemW = geo.sliderW;
        int itemX = geo.dockRightX - itemW - pad;
        int curY = geo.dockY + geo.dockBtnSize + 4 + pad;

        if (volumeSlider != null) {
            volumeSlider.visible = open;
            volumeSlider.active = open;
            if (open) {
                volumeSlider.setPosition(itemX, curY);
                curY += volumeSlider.getHeight() + gap;
            }
        }
        if (menuUiScaleButton != null) {
            menuUiScaleButton.visible = open;
            menuUiScaleButton.active = open;
            if (open) {
                menuUiScaleButton.setMessage(getUiScaleLabel());
                menuUiScaleButton.setPosition(itemX, curY);
                curY += menuUiScaleButton.getHeight() + gap;
            }
        }
        if (menuNametagsButton != null) {
            menuNametagsButton.visible = open;
            menuNametagsButton.active = open;
            if (open) {
                menuNametagsButton.setMessage(getOverheadTagsLabel());
                menuNametagsButton.setPosition(itemX, curY);
                curY += menuNametagsButton.getHeight() + gap;
            }
        }
        if (menuMusicBarButton != null) {
            menuMusicBarButton.visible = open;
            menuMusicBarButton.active = open;
            if (open) {
                menuMusicBarButton.setMessage(getMatchMusicBarLabel());
                menuMusicBarButton.setPosition(itemX, curY);
                curY += menuMusicBarButton.getHeight() + gap;
            }
        }
        if (menuToLobbyButton != null) {
            menuToLobbyButton.visible = showMatchActions;
            menuToLobbyButton.active = showMatchActions;
            if (showMatchActions) {
                curY += 2;
                menuToLobbyButton.setPosition(itemX, curY);
                curY += menuToLobbyButton.getHeight() + gap;
            }
        }
        if (menuNewGameButton != null) {
            menuNewGameButton.visible = showMatchActions;
            menuNewGameButton.active = showMatchActions;
            if (showMatchActions) {
                menuNewGameButton.setPosition(itemX, curY);
                curY += menuNewGameButton.getHeight() + gap;
            }
        }

        if (open) {
            int panelX = itemX - pad;
            int panelY = geo.dockY + geo.dockBtnSize + 4;
            int panelW = itemW + pad * 2;
            int panelH = (curY - gap + pad) - panelY;
            this.menuBounds = new TableGeometry.RectHitBox(panelX, panelY, panelW, panelH);
        } else {
            this.menuBounds = new TableGeometry.RectHitBox(0, 0, 0, 0);
        }
    }

    public boolean isMouseOverMenuOrTrigger(double mouseX, double mouseY) {
        if (menuOpen && menuBounds.contains(mouseX, mouseY)) {
            return true;
        }
        return menuButton != null && menuButton.visible && menuButton.isMouseOver(mouseX, mouseY);
    }

    public void renderOverlay(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (menuButton == null || !menuButton.visible) {
            return;
        }
        menuButton.render(graphics, mouseX, mouseY, partialTick);
        if (menuOpen && menuBounds.w() > 0 && menuBounds.h() > 0) {
            int px = menuBounds.x();
            int py = menuBounds.y();
            int pw = menuBounds.w();
            int ph = menuBounds.h();
            graphics.fill(px + 2, py + 3, px + pw + 2, py + ph + 3, 0x66000000);
            graphics.fillGradient(px, py, px + pw, py + ph, 0xF2103420, 0xF6081D11);
            graphics.renderOutline(px, py, pw, ph, TableGeometry.GOLD_TRIM);
            graphics.renderOutline(px + 1, py + 1, pw - 2, ph - 2, 0xFF6B5322);

            AbstractWidget[] widgets = {
                    volumeSlider, menuUiScaleButton, menuNametagsButton, menuMusicBarButton,
                    menuToLobbyButton, menuNewGameButton
            };
            for (AbstractWidget w : widgets) {
                if (w != null && w.visible) {
                    w.render(graphics, mouseX, mouseY, partialTick);
                }
            }
        }
    }

    public boolean renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        TableIconButton[] iconButtons = {cameraButton, musicDockButton, deckDockButton, menuButton};
        for (TableIconButton btn : iconButtons) {
            if (btn != null && btn.visible && btn.isMouseOver(mouseX, mouseY)) {
                Component tip = btn.getTooltipText();
                if (tip != null) {
                    graphics.renderTooltip(font, tip, mouseX, mouseY);
                }
                return true;
            }
        }
        return menuOpen && menuBounds.contains(mouseX, mouseY);
    }

    public boolean handleMenuClick(double mouseX, double mouseY, int button,
                                   Consumer<GuiEventListener> focusSetter,
                                   Consumer<Boolean> dragSetter) {
        if (menuButton != null && menuButton.visible && menuButton.mouseClicked(mouseX, mouseY, button)) {
            focusSetter.accept(menuButton);
            return true;
        }
        if (menuOpen) {
            AbstractWidget[] widgets = {
                    volumeSlider, menuUiScaleButton, menuNametagsButton, menuMusicBarButton,
                    menuToLobbyButton, menuNewGameButton
            };
            for (AbstractWidget w : widgets) {
                if (w != null && w.visible && w.mouseClicked(mouseX, mouseY, button)) {
                    focusSetter.accept(w);
                    if (button == 0) {
                        dragSetter.accept(true);
                    }
                    return true;
                }
            }
            if (menuBounds.contains(mouseX, mouseY)) {
                return true;
            }
            menuOpen = false;
            callbacks.onStateChanged();
        }
        return false;
    }

    private static Component getUiScaleLabel() {
        int scale = OverdeckClientConfig.getTableUiScale();
        Component val = scale <= OverdeckClientConfig.UI_SCALE_AUTO
                ? Component.translatable("gui.overdeck.ui_scale.auto")
                : Component.literal(scale + "x");
        return Component.translatable("gui.overdeck.menu.ui_scale", val);
    }

    private static Component getOverheadTagsLabel() {
        return Component.translatable("gui.overdeck.menu.overhead_tags",
                Component.translatable(OverdeckClientConfig.isShowOverheadNametags()
                        ? "gui.overdeck.toggle.on" : "gui.overdeck.toggle.off"));
    }

    private static Component getMatchMusicBarLabel() {
        return Component.translatable("gui.overdeck.menu.match_music_bar",
                Component.translatable(OverdeckClientConfig.isShowMatchMusicBar()
                        ? "gui.overdeck.toggle.on" : "gui.overdeck.toggle.off"));
    }
}
