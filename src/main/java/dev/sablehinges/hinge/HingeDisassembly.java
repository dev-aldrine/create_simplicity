package dev.sablehinges.hinge;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.physics.config.block_properties.PhysicsBlockPropertyHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import dev.sablehinges.SableHinges;
import dev.sablehinges.SableHingesBlocks;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public final class HingeDisassembly {
    private HingeDisassembly() {
    }

    @Nullable
    public static ServerSubLevel splitAttachedBlocks(ServerLevel level, ServerSubLevel hingeSub) {
        if (hingeSub.isRemoved()) {
            return null;
        }
        ObjectArrayList<BlockPos> blocks = collectAttachedBlocks(level, hingeSub.getPlot());
        if (blocks.isEmpty()) {
            return null;
        }
        if (totalMass(level, blocks) <= 0.0) {
            SableHinges.LOGGER.debug("Hinge {} attachments are weightless — popping {} block(s) instead of assembling",
                    hingeSub.getUniqueId(), blocks.size());
            popAttachedBlocks(level, blocks);
            return null;
        }
        BoundingBox3i bounds = BoundingBox3i.from(blocks);
        if (bounds == null) {
            return null;
        }
        return SubLevelAssemblyHelper.assembleBlocks(level, blocks.getFirst(), blocks, bounds);
    }

    private static double totalMass(ServerLevel level, ObjectArrayList<BlockPos> blocks) {
        double mass = 0.0;
        for (BlockPos pos : blocks) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) continue;
            mass += PhysicsBlockPropertyHelper.getMass(level, pos, state);
        }
        return mass;
    }

    private static void popAttachedBlocks(ServerLevel level, ObjectArrayList<BlockPos> blocks) {
        for (BlockPos pos : blocks) {
            if (!level.getBlockState(pos).isAir()) {
                level.destroyBlock(pos, true);
            }
        }
    }

    private static ObjectArrayList<BlockPos> collectAttachedBlocks(ServerLevel level, LevelPlot plot) {
        ObjectArrayList<BlockPos> blocks = new ObjectArrayList<>();
        Block hinge = SableHingesBlocks.HINGE.get();
        BlockPos hingeCell = plot.getCenterBlock();
        for (PlotChunkHolder chunk : plot.getLoadedChunks()) {
            BoundingBox3ic localChunkBounds = chunk.getBoundingBox();
            if (localChunkBounds == null || localChunkBounds == BoundingBox3i.EMPTY) continue;
            for (int x = localChunkBounds.minX(); x <= localChunkBounds.maxX(); ++x) {
                for (int y = localChunkBounds.minY(); y <= localChunkBounds.maxY(); ++y) {
                    for (int z = localChunkBounds.minZ(); z <= localChunkBounds.maxZ(); ++z) {
                        BlockPos pos = new BlockPos(x + chunk.getPos().getMinBlockX(), y, z + chunk.getPos().getMinBlockZ());
                        if (pos.equals(hingeCell)) continue;
                        BlockState state = level.getBlockState(pos);
                        if (state.isAir() || state.is(hinge)) continue;
                        blocks.add(pos.immutable());
                    }
                }
            }
        }
        return blocks;
    }
}

