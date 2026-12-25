package com.durakmod.registry;

import com.durakmod.DurakMod;
import com.durakmod.block.entity.DurakTableBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, DurakMod.MOD_ID);

    @SuppressWarnings("DataFlowIssue")
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DurakTableBlockEntity>> DURAK_TABLE =
            BLOCK_ENTITIES.register("durak_table",
                    () -> BlockEntityType.Builder.of(DurakTableBlockEntity::new, ModBlocks.DURAK_TABLE.get()).build(null));

    private ModBlockEntities() {
    }
}
