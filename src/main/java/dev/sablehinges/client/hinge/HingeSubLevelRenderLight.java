package dev.sablehinges.client.hinge;

import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.sablehinges.SableHingesBlocks;
import dev.sablehinges.hinge.HingeBlockEntity;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

@OnlyIn(Dist.CLIENT)
public final class HingeSubLevelRenderLight {
    private static final ThreadLocal<BlockPos> PROBE = new ThreadLocal<>();

    private HingeSubLevelRenderLight() {
    }

    public static void begin(ClientSubLevel sub, BlockState state) {
        if (!state.is(SableHingesBlocks.HINGE.get())) {
            return;
        }
        ClientLevel level = sub.getLevel();
        if (level == null) {
            return;
        }
        BlockEntity blockEntity = sub.getPlot().getEmbeddedLevelAccessor().getBlockEntity(BlockPos.ZERO);
        HingeBlockEntity be = blockEntity instanceof HingeBlockEntity hingeBe ? hingeBe : null;
        PROBE.set(HingeSubLevelLightSample.probeCell(level, sub, state, be));
    }

    public static void end() {
        PROBE.remove();
    }

    @Nullable
    public static BlockPos probePos() {
        return PROBE.get();
    }
}

