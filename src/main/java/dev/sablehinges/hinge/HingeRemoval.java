package dev.sablehinges.hinge;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.EmbeddedPlotLevelAccessor;
import dev.sablehinges.SableHingesBlocks;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public final class HingeRemoval {
    private static final Set<UUID> REMOVING = ConcurrentHashMap.newKeySet();

    private HingeRemoval() {
    }

    public static boolean isRemoving(UUID hingeSubLevelId) {
        return REMOVING.contains(hingeSubLevelId);
    }

    public static void onHostBroken(ServerLevel level, ServerSubLevel hingeSub) {
        if (hingeSub.isRemoved()) {
            return;
        }
        if (!REMOVING.add(hingeSub.getUniqueId())) {
            return;
        }
        try {
            detachAndRemove(level, hingeSub, true);
        } finally {
            REMOVING.remove(hingeSub.getUniqueId());
        }
    }

    public static void onHingeBlockRemovedDuringMove(ServerLevel level, ServerSubLevel hingeSub) {
        if (hingeSub.isRemoved() || isRemoving(hingeSub.getUniqueId())) {
            return;
        }
        HingePlotMembership.invalidate(hingeSub);
        HingeBlockEntity be = hingeBlockEntity(hingeSub);
        if (be != null) {
            be.removeWorldLock();
            HingeHostIndex.get(level).unregisterHinge(hingeSub.getUniqueId());
        }
        if (!hingeSub.isRemoved()) {
            hingeSub.markRemoved();
        }
    }

    public static void onHingeBlockRemoved(ServerLevel level, ServerSubLevel hingeSub) {
        if (HingeAssemblyMoveContext.isActive()) {
            onHingeBlockRemovedDuringMove(level, hingeSub);
            return;
        }
        if (hingeSub.isRemoved() || isRemoving(hingeSub.getUniqueId())) {
            return;
        }
        detachAndRemove(level, hingeSub, false);
    }

    private static void detachAndRemove(ServerLevel level, ServerSubLevel hingeSub, boolean breakHingeBlock) {
        if (hingeSub.isRemoved()) {
            return;
        }
        HingePlotMembership.invalidate(hingeSub);
        HingeBlockEntity be = hingeBlockEntity(hingeSub);
        if (be != null) {
            be.removeWorldLock();
            HingeHostIndex.get(level).unregisterHinge(hingeSub.getUniqueId());
        }
        HingeDisassembly.splitAttachedBlocks(level, hingeSub);
        HingeAssembly.refreshAllHingeHostLocks(level);
        if (breakHingeBlock) {
            BlockPos hingeCell = hingeSub.getPlot().getCenterBlock();
            BlockState hingeState = level.getBlockState(hingeCell);
            if (hingeState.is(SableHingesBlocks.HINGE.get())) {
                BlockEntity blockEntity = level.getBlockEntity(hingeCell);
                HingeDrop.spawn(level, hingeCell, hingeState, blockEntity, null, ItemStack.EMPTY);
                level.setBlock(hingeCell, Blocks.AIR.defaultBlockState(), 3);
            }
        }
        if (!hingeSub.isRemoved()) {
            hingeSub.markRemoved();
        }
    }

    @Nullable
    private static HingeBlockEntity hingeBlockEntity(ServerSubLevel hingeSub) {
        EmbeddedPlotLevelAccessor embedded = hingeSub.getPlot().getEmbeddedLevelAccessor();
        BlockEntity blockEntity = embedded.getBlockEntity(BlockPos.ZERO);
        if (blockEntity instanceof HingeBlockEntity hingeBe) {
            return hingeBe;
        }
        return null;
    }
}

