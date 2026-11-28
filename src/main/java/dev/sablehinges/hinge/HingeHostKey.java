package dev.sablehinges.hinge;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablehinges.SableHingesBlocks;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public record HingeHostKey(@Nullable UUID hostSubLevelId, BlockPos cell) {
    public HingeHostKey {
        cell = cell.immutable();
    }

    public static HingeHostKey of(Level level, BlockPos cell) {
        SubLevel sub = Sable.HELPER.getContaining(level, cell);
        if (sub != null && !sub.isRemoved()) {
            return new HingeHostKey(sub.getUniqueId(), cell);
        }
        return new HingeHostKey(null, cell);
    }

    public static boolean isHingeSubLevel(SubLevel sub) {
        return sub.getPlot().getEmbeddedLevelAccessor().getBlockState(BlockPos.ZERO)
                .is(SableHingesBlocks.HINGE.get());
    }

    public static HingeHostKey world(BlockPos cell) {
        return new HingeHostKey(null, cell.immutable());
    }
}

