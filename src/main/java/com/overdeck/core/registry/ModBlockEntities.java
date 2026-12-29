package com.overdeck.core.registry;

import com.overdeck.OverdeckMod;
import com.overdeck.core.radio.RadioBlockEntity;
import com.overdeck.core.table.blockentity.TableBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, OverdeckMod.MOD_ID);

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TableBlockEntity>> CARD_TABLE =
            BLOCK_ENTITIES.register("card_table",
                    () -> BlockEntityType.Builder.of(TableBlockEntity::new, ModBlocks.CARD_TABLE.get()).build(null));

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RadioBlockEntity>> RADIO =
            BLOCK_ENTITIES.register("radio",
                    () -> BlockEntityType.Builder.of(RadioBlockEntity::new, ModBlocks.RADIO.get()).build(null));

    private ModBlockEntities() {
    }
}
