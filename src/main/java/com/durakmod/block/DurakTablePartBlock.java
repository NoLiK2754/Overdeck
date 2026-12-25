package com.durakmod.block;

import com.durakmod.registry.ModBlocks;
import com.durakmod.registry.ModItems;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Outer rim part block of the 3x3 round Durak table.
 * Provides full 3x3 collision, selection box, right-click forwarding, and synchronized breaking,
 * while the single 3x3 round model renders cleanly from the center DurakTableBlock.
 */
public class DurakTablePartBlock extends Block {
    public static final MapCodec<DurakTablePartBlock> CODEC = simpleCodec(DurakTablePartBlock::new);

    // Offset from center block encoded as 0..2 (dx = ox - 1, dz = oz - 1)
    public static final IntegerProperty OFFSET_X = IntegerProperty.create("ox", 0, 2);
    public static final IntegerProperty OFFSET_Z = IntegerProperty.create("oz", 0, 2);

    private static final VoxelShape EDGE_SLAB = Block.box(0, 12, 0, 16, 16, 16);
    private static final VoxelShape CORNER_NW = Shapes.or(
            Block.box(6, 12, 6, 16, 16, 16),
            Block.box(2, 12, 11, 16, 16, 16),
            Block.box(11, 12, 2, 16, 16, 16)
    );
    private static final VoxelShape CORNER_NE = Shapes.or(
            Block.box(0, 12, 6, 10, 16, 16),
            Block.box(0, 12, 11, 14, 16, 16),
            Block.box(0, 12, 2, 5, 16, 16)
    );
    private static final VoxelShape CORNER_SW = Shapes.or(
            Block.box(6, 12, 0, 16, 16, 10),
            Block.box(2, 12, 0, 16, 16, 5),
            Block.box(11, 12, 0, 16, 16, 14)
    );
    private static final VoxelShape CORNER_SE = Shapes.or(
            Block.box(0, 12, 0, 10, 16, 10),
            Block.box(0, 12, 0, 14, 16, 5),
            Block.box(0, 12, 0, 5, 16, 14)
    );

    public DurakTablePartBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(OFFSET_X, 1)
                .setValue(OFFSET_Z, 0));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(OFFSET_X, OFFSET_Z);
    }

    public static BlockPos getCenterPos(BlockPos partPos, BlockState state) {
        int dx = state.getValue(OFFSET_X) - 1;
        int dz = state.getValue(OFFSET_Z) - 1;
        return partPos.offset(-dx, 0, -dz);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int ox = state.getValue(OFFSET_X);
        int oz = state.getValue(OFFSET_Z);
        if (ox == 0 && oz == 0) return CORNER_NW;
        if (ox == 2 && oz == 0) return CORNER_NE;
        if (ox == 0 && oz == 2) return CORNER_SW;
        if (ox == 2 && oz == 2) return CORNER_SE;
        return EDGE_SLAB;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        BlockPos center = getCenterPos(pos, state);
        if (level.getBlockState(center).is(ModBlocks.DURAK_TABLE.get())) {
            return DurakTableBlock.openTableForPlayer(level, center, player);
        }
        return InteractionResult.PASS;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            BlockPos center = getCenterPos(pos, state);
            if (level.getBlockState(center).is(ModBlocks.DURAK_TABLE.get())) {
                // Drop table item only in survival when player breaks any rim part
                level.destroyBlock(center, !player.isCreative(), player);
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!level.isClientSide && !state.is(newState.getBlock())) {
            BlockPos center = getCenterPos(pos, state);
            if (level.getBlockState(center).is(ModBlocks.DURAK_TABLE.get())) {
                level.setBlock(center, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        return new ItemStack(ModItems.DURAK_TABLE.get());
    }
}
