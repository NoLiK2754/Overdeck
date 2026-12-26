package com.durakmod.core.registry;

import com.durakmod.DurakMod;
import com.durakmod.core.radio.RadioBlock;
import com.durakmod.core.table.block.ChairBlock;
import com.durakmod.core.table.block.TableBlock;
import com.durakmod.core.table.block.TablePartBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(DurakMod.MOD_ID);

    public static final DeferredBlock<TableBlock> DURAK_TABLE = BLOCKS.register("durak_table",
            () -> new TableBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GREEN)
                    .instrument(NoteBlockInstrument.BASS)
                    .strength(2.5F, 3.0F)
                    .sound(SoundType.WOOD)
                    .lightLevel(state -> 6)
                    .noOcclusion()));

    public static final DeferredBlock<TablePartBlock> DURAK_TABLE_PART = BLOCKS.register("durak_table_part",
            () -> new TablePartBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GREEN)
                    .instrument(NoteBlockInstrument.BASS)
                    .strength(2.5F, 3.0F)
                    .sound(SoundType.WOOD)
                    .noOcclusion()));

    public static final DeferredBlock<ChairBlock> DURAK_CHAIR = BLOCKS.register("durak_chair",
            () -> new ChairBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .instrument(NoteBlockInstrument.BASS)
                    .strength(2.0F, 3.0F)
                    .sound(SoundType.WOOD)
                    .noOcclusion()));

    public static final DeferredBlock<RadioBlock> RADIO = BLOCKS.register("radio",
            () -> new RadioBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(1.8F, 3.0F)
                    .sound(SoundType.METAL)
                    .noOcclusion()));

    private ModBlocks() {
    }
}
