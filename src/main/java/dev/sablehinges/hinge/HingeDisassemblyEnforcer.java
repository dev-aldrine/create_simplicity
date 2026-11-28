package dev.sablehinges.hinge;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePrePhysicsTickEvent;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.EmbeddedPlotLevelAccessor;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.ServerLevelPlot;
import dev.sablehinges.SableHingesBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public final class HingeDisassemblyEnforcer {
    private HingeDisassemblyEnforcer() {
    }

    public static void onPrePhysicsTick(ForgeSablePrePhysicsTickEvent event) {
        ServerLevel level = event.getPhysicsSystem().getLevel();
        if (SubLevelContainer.getContainer(level) == null) {
            return;
        }
        if (!HingePlotMembership.beginEnforcePass(level)) {
            return;
        }
        for (ServerSubLevel sub : HingePlotMembership.hingesAndDirty(level)) {
            if (sub.isRemoved()) {
                HingePlotMembership.invalidate(sub);
                continue;
            }
            enforceSingleHinge(sub);
            popIfSelfHosted(sub);
        }
    }

    private static void popIfSelfHosted(ServerSubLevel sub) {
        if (!HingeHostKey.isHingeSubLevel(sub)) {
            return;
        }
        ServerLevel level = sub.getLevel();
        if (level == null) {
            return;
        }
        BlockEntity blockEntity = sub.getPlot().getEmbeddedLevelAccessor().getBlockEntity(BlockPos.ZERO);
        if (!(blockEntity instanceof HingeBlockEntity be)) {
            return;
        }
        if (level.getBlockState(be.hostPos()).isAir() || !be.hasInvalidHost(level, sub)) {
            return;
        }
        HingeBlockEntity.scheduleTeardownIfInvalidHost(level, sub.getUniqueId());
    }

    public static boolean enforceSingleHinge(ServerSubLevel sub) {
        Block hinge = SableHingesBlocks.HINGE.get();
        ServerLevelPlot plot = sub.getPlot();
        ServerLevel level = sub.getLevel();
        boolean originIsHinge = plot.getEmbeddedLevelAccessor().getBlockState(BlockPos.ZERO).is(hinge);
        if (originIsHinge && level != null && !HingePlotMembership.isDirty(level, sub.getUniqueId())) {
            HingePlotMembership.noteAfterEnforce(sub, true);
            return false;
        }
        HingePlotScan.ScanResult scan = HingePlotScan.scanHingeCells(plot, hinge);
        HingePlotMembership.noteAfterEnforce(sub, scan.count() > 0);
        if (scan.count() <= 1) {
            return false;
        }
        BlockPos kept = keptHingeWorldCell(plot, hinge, scan.representative());
        if (kept == null) {
            return false;
        }
        BlockPos plotOrigin = plot.getCenterBlock();
        EmbeddedPlotLevelAccessor embedded = plot.getEmbeddedLevelAccessor();
        boolean removed = false;
        for (BlockPos cell : scan.cells()) {
            if (kept.equals(cell)) continue;
            BlockState state = sub.getLevel().getBlockState(cell);
            if (!state.is(hinge)) continue;
            BlockPos local = cell.subtract(plotOrigin);
            if (embedded.destroyBlock(local, true, null, 3)) {
                removed = true;
            }
        }
        return removed;
    }

    public static void cleanupHingeBlocksAfterMove(ServerLevel level, SubLevelAssemblyHelper.AssemblyTransform transform,
                                                   Iterable<BlockPos> movedSources) {
        Block hinge = SableHingesBlocks.HINGE.get();
        for (BlockPos src : movedSources) {
            if (src == null) continue;
            BlockPos dst = transform.apply(src);
            if (!level.getBlockState(dst).is(hinge)) continue;
            SubLevel containing = Sable.HELPER.getContaining(level, dst);
            if (containing instanceof ServerSubLevel ssl) {
                HingePlotMembership.markDirty(ssl);
            }
            if (!shouldRetainHingeBlockAt(level, dst, hinge)) {
                level.destroyBlock(dst, true, null, 3);
            }
        }
        for (BlockPos src : movedSources) {
            if (src == null) continue;
            SubLevel containing = Sable.HELPER.getContaining(level, src);
            if (containing instanceof ServerSubLevel ssl) {
                HingePlotMembership.markDirty(ssl);
            }
        }
    }

    private static boolean shouldRetainHingeBlockAt(ServerLevel level, BlockPos levelPos, Block hinge) {
        SubLevel sub = Sable.HELPER.getContaining(level, levelPos);
        if (!(sub instanceof ServerSubLevel ssl) || ssl.isRemoved()) {
            return false;
        }
        HingePlotScan.ScanResult scan = HingePlotScan.scanHingeCells(ssl.getPlot(), hinge);
        BlockPos kept = keptHingeWorldCell(ssl.getPlot(), hinge, scan.representative());
        return kept != null && kept.equals(levelPos);
    }

    @Nullable
    private static BlockPos keptHingeWorldCell(LevelPlot plot, Block hinge, @Nullable BlockPos scanRepresentative) {
        if (plot.getEmbeddedLevelAccessor().getBlockState(BlockPos.ZERO).is(hinge)) {
            return plot.getCenterBlock();
        }
        return scanRepresentative;
    }
}

