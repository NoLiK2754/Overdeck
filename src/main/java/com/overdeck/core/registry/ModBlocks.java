package com.overdeck.core.registry;

import com.overdeck.OverdeckMod;
import com.overdeck.core.radio.RadioBlock;
import com.overdeck.core.table.block.ChairBlock;
import com.overdeck.core.table.block.TableBlock;
import com.overdeck.core.table.block.TablePartBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(OverdeckMod.MOD_ID);

    public static final DeferredBlock<TableBlock> CARD_TABLE = BLOCKS.register("card_table",
            () -> new TableBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GREEN)
                    .instrument(NoteBlockInstrument.BASS)
                    .strength(2.5F, 3.0F)
                    .sound(SoundType.WOOD)
                    .lightLevel(state -> 6)
                    .noOcclusion()));

    public static final DeferredBlock<TablePartBlock> CARD_TABLE_PART = BLOCKS.register("card_table_part",
            () -> new TablePartBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GREEN)
                    .instrument(NoteBlockInstrument.BASS)
                    .strength(2.5F, 3.0F)
                    .sound(SoundType.WOOD)
                    .lightLevel(state -> 6)
                    .noOcclusion()));

    public static final DeferredBlock<ChairBlock> CARD_CHAIR = BLOCKS.register("card_chair",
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
