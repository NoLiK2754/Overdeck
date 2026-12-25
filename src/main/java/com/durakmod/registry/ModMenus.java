package com.durakmod.registry;

import com.durakmod.DurakMod;
import com.durakmod.menu.DurakTableMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, DurakMod.MOD_ID);

    public static final DeferredHolder<MenuType<?>, MenuType<DurakTableMenu>> DURAK_TABLE = MENUS.register("durak_table",
            () -> IMenuTypeExtension.create(DurakTableMenu::new));

    private ModMenus() {
    }
}
