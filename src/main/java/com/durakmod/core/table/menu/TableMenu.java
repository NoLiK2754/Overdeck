package com.durakmod.core.table.menu;

import com.durakmod.core.game.TableGameSnapshot;
import com.durakmod.core.registry.ModBlocks;
import com.durakmod.core.registry.ModMenus;
import com.durakmod.core.table.TableGameRegistry;
import com.durakmod.core.table.blockentity.TableBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public class TableMenu extends AbstractContainerMenu {
    private final BlockPos tablePos;
    private ResourceLocation gameId;
    private final Level level;
    @Nullable
    private ResourceLocation snapshotGameId;
    @Nullable
    private TableGameSnapshot latestSnapshot;

    // Client constructor (called by IMenuTypeExtension)
    public TableMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory, extraData.readBlockPos(), extraData.readResourceLocation());
    }

    // Server & common constructor
    public TableMenu(int containerId, Inventory playerInventory, BlockPos tablePos, ResourceLocation gameId) {
        super(ModMenus.DURAK_TABLE.get(), containerId);
        this.tablePos = tablePos.immutable();
        this.gameId = gameId != null ? gameId : TableGameRegistry.DEFAULT_GAME_ID;
        this.level = playerInventory.player.level();
    }

    public BlockPos getTablePos() {
        return tablePos;
    }

    public ResourceLocation getGameId() {
        return gameId;
    }

    public void setGameId(ResourceLocation gameId) {
        if (gameId != null) {
            this.gameId = gameId;
        }
    }

    @Nullable
    public TableGameSnapshot getLatestSnapshot() {
        return latestSnapshot;
    }

    @Nullable
    public TableGameSnapshot getLatestSnapshotFor(ResourceLocation expectedGameId) {
        if (expectedGameId == null || !expectedGameId.equals(snapshotGameId)) {
            return null;
        }
        return latestSnapshot;
    }

    public void setLatestSnapshot(TableGameSnapshot snapshot) {
        this.latestSnapshot = snapshot;
    }

    public void setLatestSnapshot(ResourceLocation gameId, TableGameSnapshot snapshot) {
        if (gameId != null) {
            this.gameId = gameId;
            this.snapshotGameId = gameId;
        }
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
            if (level.getBlockEntity(tablePos) instanceof TableBlockEntity tableBe) {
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
