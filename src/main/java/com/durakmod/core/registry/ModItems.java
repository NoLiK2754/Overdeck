package com.durakmod.core.registry;

import com.durakmod.DurakMod;
import com.durakmod.core.table.block.ChairBlockItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(DurakMod.MOD_ID);

    public static final DeferredItem<BlockItem> DURAK_TABLE = ITEMS.register("durak_table",
            () -> new BlockItem(ModBlocks.DURAK_TABLE.get(), new Item.Properties()));

    public static final DeferredItem<BlockItem> DURAK_CHAIR = ITEMS.register("durak_chair",
            () -> new ChairBlockItem(ModBlocks.DURAK_CHAIR.get(), new Item.Properties()));

    public static final DeferredItem<BlockItem> RADIO = ITEMS.register("radio",
            () -> new BlockItem(ModBlocks.RADIO.get(), new Item.Properties()));

    private ModItems() {
    }
}
