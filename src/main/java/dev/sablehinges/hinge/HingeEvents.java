package dev.sablehinges.hinge;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelObserver;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.sablehinges.SableHinges;
import dev.sablehinges.SableHingesBlocks;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = SableHinges.MOD_ID)
public final class HingeEvents {
    private static final Set<Level> OBSERVER_REGISTERED = ConcurrentHashMap.newKeySet();
    private static final SubLevelObserver HINGE_REMOVAL = new SubLevelObserver() {
        @Override
        public void onSubLevelRemoved(SubLevel subLevel, SubLevelRemovalReason reason) {
            if (reason != SubLevelRemovalReason.REMOVED) {
                return;
            }
            if (subLevel.getLevel() instanceof ServerLevel serverLevel) {
                HingeHostIndex.get(serverLevel).unregisterHinge(subLevel.getUniqueId());
            }
        }
    };

    private HingeEvents() {
    }

    @SubscribeEvent
    public static void onLevelLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        if (!OBSERVER_REGISTERED.add(level)) {
            return;
        }
        container.addObserver(HINGE_REMOVAL);
        HingeLoadReconciler.schedule(level);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        OBSERVER_REGISTERED.remove(event.getLevel());
        if (event.getLevel() instanceof ServerLevel level) {
            HingeLoadReconciler.clear(level);
        }
    }

    @SubscribeEvent
    public static void onServerTickPost(ServerTickEvent.Post event) {
        HingeLoadReconciler.serverTick(event.getServer());
    }

    @SubscribeEvent
    public static void onHostBroken(BlockEvent.BreakEvent event) {
        if (HingeAssemblyMoveContext.isActive()) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        HingeHostIndex.get(level).breakHingesOnHostCell(level, event.getPos());
    }

    @SubscribeEvent
    public static void onBlockPlaced(BlockEvent.EntityPlaceEvent event) {
        if (HingeAssemblyMoveContext.isActive()) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        HingeHostIndex.get(level).breakHingesOnHostCell(level, event.getPos());
        refreshHingeWorldLock(level, event.getPos());
    }

    @SubscribeEvent
    public static void onHostCellEmptied(BlockEvent.NeighborNotifyEvent event) {
        if (HingeAssemblyMoveContext.isActive()) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (!level.getBlockState(event.getPos()).isAir()) {
            return;
        }
        HingeHostIndex.get(level).breakHingesOnHostCell(level, event.getPos());
    }

    @SubscribeEvent
    public static void onHingePlotBlockBroken(BlockEvent.BreakEvent event) {
        if (event.getState().is(SableHingesBlocks.HINGE.get())) {
            return;
        }
        refreshHingeWorldLock(event.getLevel(), event.getPos());
    }

    private static void refreshHingeWorldLock(LevelAccessor level, BlockPos changedPos) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        SubLevel sub = Sable.HELPER.getContaining(serverLevel, changedPos);
        if (!(sub instanceof ServerSubLevel ssl) || ssl.isRemoved()) {
            return;
        }
        BlockEntity blockEntity = ssl.getPlot().getEmbeddedLevelAccessor().getBlockEntity(BlockPos.ZERO);
        if (blockEntity instanceof HingeBlockEntity be) {
            be.applyHostLock(ssl);
        }
    }
}

