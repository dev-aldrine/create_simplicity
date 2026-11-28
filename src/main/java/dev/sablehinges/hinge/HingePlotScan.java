package dev.sablehinges.hinge;

import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jetbrains.annotations.Nullable;

public final class HingePlotScan {
    private HingePlotScan() {
    }

    public static ScanResult scanHingeCells(LevelPlot plot, Block hingeBlock) {
        BlockPos.MutableBlockPos mut = new BlockPos.MutableBlockPos();
        BlockPos best = null;
        int count = 0;
        List<BlockPos> cells = null;
        Predicate<BlockState> matches = state -> state.is(hingeBlock);
        for (PlotChunkHolder holder : plot.getLoadedChunks()) {
            LevelChunk chunk = holder.getChunk();
            if (chunk == null) continue;
            int chunkBaseX = chunk.getPos().getMinBlockX();
            int chunkBaseZ = chunk.getPos().getMinBlockZ();
            for (int sectionIndex = 0; sectionIndex < chunk.getSectionsCount(); ++sectionIndex) {
                LevelChunkSection section = chunk.getSection(sectionIndex);
                if (skipSection(section, matches)) continue;
                int minBlockY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(sectionIndex));
                for (int lx = 0; lx < 16; ++lx) {
                    for (int ly = 0; ly < 16; ++ly) {
                        for (int lz = 0; lz < 16; ++lz) {
                            if (!section.getBlockState(lx, ly, lz).is(hingeBlock)) continue;
                            ++count;
                            mut.set(chunkBaseX + lx, minBlockY + ly, chunkBaseZ + lz);
                            BlockPos cur = mut.immutable();
                            if (cells == null) {
                                cells = new ArrayList<>(4);
                            }
                            cells.add(cur);
                            if (best == null || compareYXZ(cur, best) < 0) {
                                best = cur;
                            }
                        }
                    }
                }
            }
        }
        if (best == null) {
            return ScanResult.empty();
        }
        return new ScanResult(best, count, List.copyOf(cells));
    }

    private static boolean skipSection(@Nullable LevelChunkSection section, Predicate<BlockState> matches) {
        return section == null || section.hasOnlyAir() || !section.maybeHas(matches);
    }

    private static int compareYXZ(BlockPos a, BlockPos b) {
        if (a.getY() != b.getY()) {
            return Integer.compare(a.getY(), b.getY());
        }
        if (a.getX() != b.getX()) {
            return Integer.compare(a.getX(), b.getX());
        }
        return Integer.compare(a.getZ(), b.getZ());
    }

    public record ScanResult(@Nullable BlockPos representative, int count, List<BlockPos> cells) {
        public static ScanResult empty() {
            return new ScanResult(null, 0, List.of());
        }
    }
}

