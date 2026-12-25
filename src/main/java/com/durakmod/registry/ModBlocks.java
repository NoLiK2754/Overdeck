package com.durakmod.registry;

import com.durakmod.DurakMod;
import com.durakmod.block.DurakChairBlock;
import com.durakmod.block.DurakTableBlock;
import com.durakmod.block.DurakTablePartBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(DurakMod.MOD_ID);

    public static final DeferredBlock<DurakTableBlock> DURAK_TABLE = BLOCKS.register("durak_table",
            () -> new DurakTableBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GREEN)
                    .instrument(NoteBlockInstrument.BASS)
                    .strength(2.5F, 3.0F)
                    .sound(SoundType.WOOD)
                    .noOcclusion()));

    public static final DeferredBlock<DurakTablePartBlock> DURAK_TABLE_PART = BLOCKS.register("durak_table_part",
            () -> new DurakTablePartBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GREEN)
                    .instrument(NoteBlockInstrument.BASS)
                    .strength(2.5F, 3.0F)
                    .sound(SoundType.WOOD)
                    .noOcclusion()));

    public static final DeferredBlock<DurakChairBlock> DURAK_CHAIR = BLOCKS.register("durak_chair",
            () -> new DurakChairBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .instrument(NoteBlockInstrument.BASS)
                    .strength(2.0F, 3.0F)
                    .sound(SoundType.WOOD)
                    .noOcclusion()));

    private ModBlocks() {
    }
}
