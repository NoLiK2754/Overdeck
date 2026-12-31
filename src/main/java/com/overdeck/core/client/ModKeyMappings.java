package com.overdeck.core.client;

import com.overdeck.core.client.camera.TableCameraManager;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.common.util.Lazy;
import org.lwjgl.glfw.GLFW;

/**
 * Client key mappings for Overdeck table interactions and camera controls.
 */
public final class ModKeyMappings {
    public static final String CATEGORY = "key.categories.overdeck";

    public static final IKeyConflictContext TABLE_CONTEXT = new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            Minecraft mc = Minecraft.getInstance();
            return mc.screen instanceof TableScreen
                    || TableCameraManager.isFreeLookActive()
                    || TableCameraManager.canUseTopDown(mc.player);
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return this == other;
        }
    };

    public static final Lazy<KeyMapping> TABLE_INTERACT = Lazy.of(() -> new KeyMapping(
            "key.overdeck.table_interact",
            TABLE_CONTEXT,
            InputConstants.Type.MOUSE,
            GLFW.GLFW_MOUSE_BUTTON_RIGHT,
            CATEGORY
    ));

    public static final Lazy<KeyMapping> TOGGLE_POV = Lazy.of(() -> new KeyMapping(
            "key.overdeck.toggle_pov",
            TABLE_CONTEXT,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            CATEGORY
    ));

    public static final Lazy<KeyMapping> SORT_HAND = Lazy.of(() -> new KeyMapping(
            "key.overdeck.sort_hand",
            TABLE_CONTEXT,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_SPACE,
            CATEGORY
    ));

    public static final Lazy<KeyMapping> MANUAL_SORT_HAND = Lazy.of(() -> new KeyMapping(
            "key.overdeck.manual_sort_hand",
            TABLE_CONTEXT,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_F,
            CATEGORY
    ));

    public static final Lazy<KeyMapping> TOGGLE_FOCUS_HUD = Lazy.of(() -> new KeyMapping(
            "key.overdeck.toggle_focus_hud",
            TABLE_CONTEXT,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_H,
            CATEGORY
    ));

    public static final Lazy<KeyMapping> TOGGLE_HIDE_HAND = Lazy.of(() -> new KeyMapping(
            "key.overdeck.toggle_hide_hand",
            TABLE_CONTEXT,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_Q,
            CATEGORY
    ));

    private ModKeyMappings() {
    }

    public static boolean matchesMouse(KeyMapping mapping, int button) {
        if (mapping.isUnbound()) {
            return false;
        }
        InputConstants.Key key = mapping.getKey();
        return key.getType() == InputConstants.Type.MOUSE
                && key.getValue() == button
                && mapping.getKeyModifier().isActive(null);
    }

    public static boolean matchesKey(KeyMapping mapping, int keyCode, int scanCode) {
        if (mapping.isUnbound()) {
            return false;
        }
        InputConstants.Key key = mapping.getKey();
        boolean keyMatches = switch (key.getType()) {
            case KEYSYM -> key.getValue() == keyCode;
            case SCANCODE -> key.getValue() == scanCode;
            default -> false;
        };
        return keyMatches && mapping.getKeyModifier().isActive(null);
    }

    public static Component getTogglePovDisplayName() {
        return TOGGLE_POV.get().getTranslatedKeyMessage();
    }

    public static Component getSortHandDisplayName() {
        return SORT_HAND.get().getTranslatedKeyMessage();
    }

    public static Component getManualSortHandDisplayName() {
        return MANUAL_SORT_HAND.get().getTranslatedKeyMessage();
    }

    public static Component getToggleFocusHudDisplayName() {
        return TOGGLE_FOCUS_HUD.get().getTranslatedKeyMessage();
    }

    public static Component getToggleHideHandDisplayName() {
        return TOGGLE_HIDE_HAND.get().getTranslatedKeyMessage();
    }
}
