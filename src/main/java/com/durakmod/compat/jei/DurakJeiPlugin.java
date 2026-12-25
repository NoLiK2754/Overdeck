package com.durakmod.compat.jei;

import com.durakmod.DurakMod;
import com.durakmod.client.DurakTableScreen;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * Optional JEI integration that prevents JEI's item/bookmark overlay from covering DurakTableScreen.
 * JEI is compileOnly so this class is only loaded when JEI is actually installed.
 */
@JeiPlugin
public final class DurakJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath(DurakMod.MOD_ID, "jei_plugin");

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGuiScreenHandler(DurakTableScreen.class, screen -> null);
        registration.addGuiContainerHandler(DurakTableScreen.class, new IGuiContainerHandler<>() {
            @Override
            public List<Rect2i> getGuiExtraAreas(DurakTableScreen screen) {
                return List.of(new Rect2i(0, 0, screen.width, screen.height));
            }
        });
    }
}
