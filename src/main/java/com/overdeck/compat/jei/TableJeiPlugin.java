package com.overdeck.compat.jei;

import com.overdeck.OverdeckMod;
import com.overdeck.core.client.TableScreen;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * Optional JEI integration preventing JEI overlays from covering {@link TableScreen} for all table games.
 */
@JeiPlugin
public final class TableJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath(OverdeckMod.MOD_ID, "jei_plugin");

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGuiScreenHandler(TableScreen.class, screen -> null);
        registration.addGuiContainerHandler(TableScreen.class, new IGuiContainerHandler<>() {
            @Override
            public List<Rect2i> getGuiExtraAreas(TableScreen screen) {
                List<Rect2i> areas = new ArrayList<>();
                areas.add(new Rect2i(0, 0, screen.width, screen.height));
                areas.addAll(screen.getDeckStyleExtraAreas());
                return areas;
            }
        });
    }
}
