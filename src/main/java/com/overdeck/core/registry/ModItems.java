package com.overdeck.core.registry;

import com.overdeck.OverdeckMod;
import com.overdeck.core.table.block.ChairBlockItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(OverdeckMod.MOD_ID);

    public static final DeferredItem<BlockItem> CARD_TABLE = ITEMS.register("card_table",
            () -> new BlockItem(ModBlocks.CARD_TABLE.get(), new Item.Properties()));

    public static final DeferredItem<BlockItem> CARD_CHAIR = ITEMS.register("card_chair",
            () -> new ChairBlockItem(ModBlocks.CARD_CHAIR.get(), new Item.Properties()));

    public static final DeferredItem<BlockItem> RADIO = ITEMS.register("radio",
            () -> new BlockItem(ModBlocks.RADIO.get(), new Item.Properties()));

    private ModItems() {
    }
}
