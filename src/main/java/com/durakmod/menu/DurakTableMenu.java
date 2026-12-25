package com.durakmod.menu;

import com.durakmod.block.entity.DurakTableBlockEntity;
import com.durakmod.game.ClientGameSnapshot;
import com.durakmod.registry.ModBlocks;
import com.durakmod.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public class DurakTableMenu extends AbstractContainerMenu {
    private final BlockPos tablePos;
    private final Level level;
    @Nullable
    private ClientGameSnapshot latestSnapshot;

    // Client constructor (called by IMenuTypeExtension)
    public DurakTableMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory, extraData.readBlockPos());
    }

    // Server & common constructor
    public DurakTableMenu(int containerId, Inventory playerInventory, BlockPos tablePos) {
        super(ModMenus.DURAK_TABLE.get(), containerId);
        this.tablePos = tablePos.immutable();
        this.level = playerInventory.player.level();
    }

    public BlockPos getTablePos() {
        return tablePos;
    }

    @Nullable
    public ClientGameSnapshot getLatestSnapshot() {
        return latestSnapshot;
    }

    public void setLatestSnapshot(ClientGameSnapshot snapshot) {
        this.latestSnapshot = snapshot;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            if (level.getBlockEntity(tablePos) instanceof DurakTableBlockEntity tableBe) {
                tableBe.onViewerClosed(sp);
            }
        }
    }

    @Override
    public boolean stillValid(Player player) {
        if (!level.getBlockState(tablePos).is(ModBlocks.DURAK_TABLE.get())) {
            return false;
        }
        return player.distanceToSqr(tablePos.getX() + 0.5, tablePos.getY() + 0.5, tablePos.getZ() + 0.5) <= 64.0;
    }
}
