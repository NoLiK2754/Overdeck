package com.overdeck.core.table.block;

import com.overdeck.core.registry.ModBlocks;
import com.overdeck.core.registry.ModItems;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;

/**
 * Outer part block of the 5x3 oval game table multiblock.
 * Stores local offsets {@code ox in [0..4]} ({@code lx = ox - 2}), {@code oz in [0..2]} ({@code lz = oz - 1}),
 * and the parent table's horizontal {@link #FACING} so hitbox shapes and sub-models align cleanly.
 */
public class TablePartBlock extends Block {
    public static final MapCodec<TablePartBlock> CODEC = simpleCodec(TablePartBlock::new);

    public static final IntegerProperty OFFSET_X = IntegerProperty.create("ox", 0, 4);
    public static final IntegerProperty OFFSET_Z = IntegerProperty.create("oz", 0, 2);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static final VoxelShape EDGE_SLAB = Block.box(0, 11, 0, 16, 15, 16);
    private static final VoxelShape PEDESTAL_SLAB = Shapes.or(
            Block.box(0, 11, 0, 16, 15, 16),
            Block.box(4, 2, 4, 12, 11, 12),
            Block.box(1, 0, 1, 15, 2, 15)
    );

    // Canonical NORTH rounded corner shapes (ox=0/4, oz=0/2)
    private static final VoxelShape CANONICAL_CORNER_NW = Shapes.or(
            Block.box(8, 11, 0, 16, 15, 16),
            Block.box(5, 11, 2, 16, 15, 16),
            Block.box(2, 11, 5, 16, 15, 16),
            Block.box(0, 11, 8, 16, 15, 16)
    );
    private static final VoxelShape CANONICAL_CORNER_NE = Shapes.or(
            Block.box(0, 11, 0, 8, 15, 16),
            Block.box(0, 11, 2, 11, 15, 16),
            Block.box(0, 11, 5, 14, 15, 16),
            Block.box(0, 11, 8, 16, 15, 16)
    );
    private static final VoxelShape CANONICAL_CORNER_SW = Shapes.or(
            Block.box(8, 11, 0, 16, 15, 16),
            Block.box(5, 11, 0, 16, 15, 14),
            Block.box(2, 11, 0, 16, 15, 11),
            Block.box(0, 11, 0, 16, 15, 8)
    );
    private static final VoxelShape CANONICAL_CORNER_SE = Shapes.or(
            Block.box(0, 11, 0, 8, 15, 16),
            Block.box(0, 11, 0, 11, 15, 14),
            Block.box(0, 11, 0, 14, 15, 11),
            Block.box(0, 11, 0, 16, 15, 8)
    );

    private static final Map<Direction, VoxelShape[]> SHAPES_BY_FACING = new EnumMap<>(Direction.class);
    static {
        for (Direction dir : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
            VoxelShape[] arr = new VoxelShape[15]; // ox * 3 + oz
            for (int ox = 0; ox <= 4; ox++) {
                for (int oz = 0; oz <= 2; oz++) {
                    VoxelShape base;
                    if (ox == 0 && oz == 0) {
                        base = CANONICAL_CORNER_NW;
                    } else if (ox == 4 && oz == 0) {
                        base = CANONICAL_CORNER_NE;
                    } else if (ox == 0 && oz == 2) {
                        base = CANONICAL_CORNER_SW;
                    } else if (ox == 4 && oz == 2) {
                        base = CANONICAL_CORNER_SE;
                    } else if ((ox == 1 || ox == 3) && oz == 1) {
                        base = PEDESTAL_SLAB;
                    } else {
                        base = EDGE_SLAB;
                    }
                    arr[ox * 3 + oz] = rotateShapeCW(base, dir);
                }
            }
            SHAPES_BY_FACING.put(dir, arr);
        }
    }

    public TablePartBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(OFFSET_X, 2)
                .setValue(OFFSET_Z, 0)
                .setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(OFFSET_X, OFFSET_Z, FACING);
    }

    public static BlockPos getCenterPos(BlockPos partPos, BlockState state) {
        int lx = state.getValue(OFFSET_X) - 2;
        int lz = state.getValue(OFFSET_Z) - 1;
        Direction facing = state.hasProperty(FACING) ? state.getValue(FACING) : Direction.NORTH;
        int[] worldOffset = TableChairSlots.localToWorld(lx, lz, facing);
        return partPos.offset(-worldOffset[0], 0, -worldOffset[1]);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        // Switched to RenderShape.MODEL in Stage 2 once modular 5x3 sub-models are generated.
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int ox = state.getValue(OFFSET_X);
        int oz = state.getValue(OFFSET_Z);
        Direction facing = state.hasProperty(FACING) ? state.getValue(FACING) : Direction.NORTH;
        VoxelShape[] table = SHAPES_BY_FACING.getOrDefault(facing, SHAPES_BY_FACING.get(Direction.NORTH));
        return table[ox * 3 + oz];
    }

    private static VoxelShape rotateShapeCW(VoxelShape shape, Direction facing) {
        int steps = switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
        if (steps == 0) {
            return shape;
        }
        VoxelShape current = shape;
        for (int s = 0; s < steps; s++) {
            VoxelShape[] acc = {Shapes.empty()};
            current.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) ->
                    acc[0] = Shapes.or(acc[0], Shapes.box(1.0 - maxZ, minY, minX, 1.0 - minZ, maxY, maxX)));
            current = acc[0];
        }
        return current;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        BlockPos center = getCenterPos(pos, state);
        if (level.isLoaded(center) && level.getBlockState(center).is(ModBlocks.CARD_TABLE.get())) {
            return TableBlock.openTableForPlayer(level, center, player);
        }
        return InteractionResult.PASS;
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            BlockPos center = getCenterPos(pos, state);
            if (level.isLoaded(center) && level.getBlockState(center).is(ModBlocks.CARD_TABLE.get())) {
                level.destroyBlock(center, !player.isCreative(), player);
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!level.isClientSide && !state.is(newState.getBlock())) {
            BlockPos center = getCenterPos(pos, state);
            if (level.isLoaded(center) && level.getBlockState(center).is(ModBlocks.CARD_TABLE.get())) {
                level.setBlock(center, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        return new ItemStack(ModItems.CARD_TABLE.get());
    }
}
