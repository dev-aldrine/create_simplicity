package dev.sablehinges.hinge;

import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablehinges.SableHingesBlocks;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class HingeLoadReconciler {
    private static final int INITIAL_DELAY_TICKS = 2;
    private static final int RETRY_TICKS = 40;
    private static final Map<ResourceKey<Level>, Integer> PENDING = new HashMap<>();

    private HingeLoadReconciler() {
    }

    public static void schedule(ServerLevel level) {
        PENDING.put(level.dimension(), INITIAL_DELAY_TICKS + RETRY_TICKS);
    }

    public static void clear(ServerLevel level) {
        PENDING.remove(level.dimension());
    }

    public static void serverTick(MinecraftServer server) {
        if (PENDING.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<ResourceKey<Level>, Integer>> it = PENDING.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<ResourceKey<Level>, Integer> entry = it.next();
            ServerLevel level = server.getLevel(entry.getKey());
            if (level == null) {
                it.remove();
                continue;
            }
            int ticksLeft = entry.getValue() - 1;
            if (ticksLeft > RETRY_TICKS) {
                entry.setValue(ticksLeft);
                continue;
            }
            reconcile(level);
            if (ticksLeft <= 0) {
                it.remove();
            } else {
                entry.setValue(ticksLeft);
            }
        }
    }

    public static void reconcile(ServerLevel level) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        HingeHostIndex index = HingeHostIndex.get(level);
        for (SubLevel rawSub : container.getAllSubLevels()) {
            if (!(rawSub instanceof ServerSubLevel hingeSub) || hingeSub.isRemoved()) continue;
            BlockEntity blockEntity = hingeSub.getPlot().getEmbeddedLevelAccessor().getBlockEntity(BlockPos.ZERO);
            if (!(blockEntity instanceof HingeBlockEntity be)) continue;
            if (!hingeSub.getPlot().getEmbeddedLevelAccessor().getBlockState(BlockPos.ZERO).is(SableHingesBlocks.HINGE.get())) continue;

            HingeHostKey actualHost = HingeHostKey.of(level, be.hostPos());
            if (!actualHost.equals(be.hostKey())) {
                be.rebindHost(actualHost, be.face(), be.attachment());
            }
            index.registerLoadedHinge(be.anchorKey(), hingeSub.getUniqueId());
            HingePlotMembership.noteHinge(hingeSub);
            if (be.hasInvalidHost(level, hingeSub)) {
                HingeRemoval.onHostBroken(level, hingeSub);
                continue;
            }
            be.applyHostLock(hingeSub);
        }
    }
}

