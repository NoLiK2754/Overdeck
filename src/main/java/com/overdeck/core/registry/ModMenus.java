package com.overdeck.core.registry;

import com.overdeck.OverdeckMod;
import com.overdeck.core.table.menu.TableMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, OverdeckMod.MOD_ID);

    public static final DeferredHolder<MenuType<?>, MenuType<TableMenu>> CARD_TABLE = MENUS.register("card_table",
            () -> IMenuTypeExtension.create(TableMenu::new));

    private ModMenus() {
    }
}
