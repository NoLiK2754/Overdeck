package com.overdeck.core.table.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

/**
 * Chair BlockItem that snaps placement into the nearest free fixed slot around a nearby 3x3 table.
 */
public class ChairBlockItem extends BlockItem {
    public ChairBlockItem(Block block, Properties properties) {
        super(block, properties);
    }

    @Nullable
    @Override
    public BlockPlaceContext updatePlacementContext(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos clickedPos = context.getClickedPos();
        BlockPos tablePos = TableChairSlots.findNearestTableForChairPlacement(level, clickedPos);
        if (tablePos == null) {
            BlockPos behind = clickedPos.relative(context.getClickedFace().getOpposite());
            tablePos = TableChairSlots.findNearestTableForChairPlacement(level, behind);
        }
        if (tablePos != null) {
            TableChairSlots.Slot slot = TableChairSlots.findNearestFreeSlot(level, tablePos, context.getClickLocation());
            if (slot != null) {
                BlockPos targetPos = TableChairSlots.slotPos(tablePos, slot);
                return BlockPlaceContext.at(context, targetPos, Direction.UP);
            }
        }
        return super.updatePlacementContext(context);
    }
}
