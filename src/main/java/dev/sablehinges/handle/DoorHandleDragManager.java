package dev.sablehinges.handle;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.FreeConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.FreeConstraintHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePrePhysicsTickEvent;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablehinges.hinge.HingeBlockEntity;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

public final class DoorHandleDragManager {
    private static final double CONSTRAINT_STIFFNESS = 240.0;
    private static final double CONSTRAINT_DAMPING = 30.0;
    private static final double ANGULAR_DAMPING = 4.5;
    private static final double MAX_DRAG_FORCE = 8000.0;
    private static final int DRAG_TIMEOUT_TICKS = 6;

    private static final Map<UUID, DragSession> ACTIVE_DRAGS = new ConcurrentHashMap<>();
    private static final Set<UUID> ACTIVE_AUTO_SWINGS = ConcurrentHashMap.newKeySet();

    private DoorHandleDragManager() {
    }

    public static void handleToggle(ServerPlayer player, BlockPos handlePos) {
        ServerLevel level = player.serverLevel();
        if (!(level.getBlockEntity(handlePos) instanceof DoorHandleBlockEntity handleBe)) {
            return;
        }
        SubLevel rawSub = Sable.HELPER.getContaining(level, handlePos);
        if (!(rawSub instanceof ServerSubLevel hingeSub) || hingeSub.isRemoved()) {
            return;
        }
        BlockEntity rawHingeBe = hingeSub.getPlot().getEmbeddedLevelAccessor().getBlockEntity(BlockPos.ZERO);
        if (!(rawHingeBe instanceof HingeBlockEntity hingeBe)) {
            return;
        }
        Vec3 grabWorld = hingeSub.logicalPose().transformPosition(handleBe.getGrabCenterPlot());
        double maxReach = player.blockInteractionRange() + 2.0;
        if (player.getEyePosition().distanceToSqr(grabWorld) > maxReach * maxReach) {
            return;
        }
        stopDrag(player);
        if (hingeBe.toggleAutoSwing(level, hingeSub)) {
            ACTIVE_AUTO_SWINGS.add(hingeSub.getUniqueId());
            level.playSound(null, grabWorld.x, grabWorld.y, grabWorld.z,
                    SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 0.45f, 1.15f);
        }
    }

    public static void updateDrag(ServerPlayer player, BlockPos handlePos, float desiredRange) {
        ServerLevel level = player.serverLevel();
        if (!(level.getBlockEntity(handlePos) instanceof DoorHandleBlockEntity)) {
            stopDrag(player);
            return;
        }
        SubLevel rawSub = Sable.HELPER.getContaining(level, handlePos);
        if (!(rawSub instanceof ServerSubLevel hingeSub) || hingeSub.isRemoved()) {
            stopDrag(player);
            return;
        }
        BlockEntity rawHingeBe = hingeSub.getPlot().getEmbeddedLevelAccessor().getBlockEntity(BlockPos.ZERO);
        if (rawHingeBe instanceof HingeBlockEntity hingeBe) {
            hingeBe.cancelAutoSwing(hingeSub);
            ACTIVE_AUTO_SWINGS.remove(hingeSub.getUniqueId());
        }

        float clampedRange = Math.max(1.5f, Math.min(desiredRange, 3.5f));
        DragSession existing = ACTIVE_DRAGS.get(player.getUUID());
        if (existing != null && existing.handlePos.equals(handlePos) && existing.subLevelId.equals(hingeSub.getUniqueId())) {
            existing.desiredRange = clampedRange;
            existing.ttlTicks = DRAG_TIMEOUT_TICKS;
            return;
        }
        stopDrag(player);
        ACTIVE_DRAGS.put(player.getUUID(), new DragSession(player.getUUID(), level, hingeSub.getUniqueId(), handlePos.immutable(), clampedRange));
    }

    public static void stopDrag(ServerPlayer player) {
        DragSession removed = ACTIVE_DRAGS.remove(player.getUUID());
        if (removed != null) {
            removed.removeConstraint();
        }
    }

    public static void onPrePhysicsTick(ForgeSablePrePhysicsTickEvent event) {
        ServerLevel level = event.getPhysicsSystem().getLevel();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }

        // 1. Tick active auto-swing motors on hinges in this level
        if (!ACTIVE_AUTO_SWINGS.isEmpty()) {
            Iterator<UUID> it = ACTIVE_AUTO_SWINGS.iterator();
            while (it.hasNext()) {
                UUID subId = it.next();
                SubLevel rawSub = container.getSubLevel(subId);
                if (!(rawSub instanceof ServerSubLevel hingeSub) || hingeSub.isRemoved()) {
                    it.remove();
                    continue;
                }
                if (hingeSub.getLevel() != level) {
                    continue;
                }
                BlockEntity rawBe = hingeSub.getPlot().getEmbeddedLevelAccessor().getBlockEntity(BlockPos.ZERO);
                if (!(rawBe instanceof HingeBlockEntity hingeBe) || !hingeBe.tickAutoSwing(level, hingeSub)) {
                    it.remove();
                }
            }
        }

        // 2. Tick active manual handle drags in this level
        if (!ACTIVE_DRAGS.isEmpty()) {
            Iterator<Map.Entry<UUID, DragSession>> it = ACTIVE_DRAGS.entrySet().iterator();
            while (it.hasNext()) {
                DragSession session = it.next().getValue();
                if (session.level != level) {
                    continue;
                }
                if (!session.tick(level, container)) {
                    session.removeConstraint();
                    it.remove();
                }
            }
        }
    }

    private static final class DragSession {
        final UUID playerId;
        final ServerLevel level;
        final UUID subLevelId;
        final BlockPos handlePos;
        float desiredRange;
        int ttlTicks = DRAG_TIMEOUT_TICKS;
        @Nullable
        FreeConstraintHandle constraintHandle;

        DragSession(UUID playerId, ServerLevel level, UUID subLevelId, BlockPos handlePos, float desiredRange) {
            this.playerId = playerId;
            this.level = level;
            this.subLevelId = subLevelId;
            this.handlePos = handlePos;
            this.desiredRange = desiredRange;
        }

        boolean tick(ServerLevel level, ServerSubLevelContainer container) {
            this.removeConstraint();
            if (--this.ttlTicks <= 0) {
                return false;
            }
            Player player = level.getPlayerByUUID(this.playerId);
            if (player == null || player.isDeadOrDying() || player.isSpectator()) {
                return false;
            }
            SubLevel rawSub = container.getSubLevel(this.subLevelId);
            if (!(rawSub instanceof ServerSubLevel hingeSub) || hingeSub.isRemoved()) {
                return false;
            }
            if (!(level.getBlockEntity(this.handlePos) instanceof DoorHandleBlockEntity handleBe)) {
                return false;
            }
            // Don't pull a sublevel you're standing on
            SubLevel standingSub = Sable.HELPER.getTrackingSubLevel(player);
            if (standingSub == hingeSub) {
                return true;
            }

            Vec3 grabPlot = handleBe.getGrabCenterPlot();
            Vec3 goalWorld = player.getEyePosition().add(player.getLookAngle().scale(this.desiredRange));
            Vec3 grabWorld = hingeSub.logicalPose().transformPosition(grabPlot);
            double maxRange = player.blockInteractionRange() + 2.5;
            if (goalWorld.distanceToSqr(grabWorld) > maxRange * maxRange) {
                return false;
            }

            this.constraintHandle = container.physicsSystem().getPipeline().addConstraint(
                    null,
                    hingeSub,
                    new FreeConstraintConfiguration(
                            new Vector3d(goalWorld.x, goalWorld.y, goalWorld.z),
                            new Vector3d(grabPlot.x, grabPlot.y, grabPlot.z),
                            new Quaterniond()
                    )
            );
            if (this.constraintHandle != null) {
                for (ConstraintJointAxis axis : ConstraintJointAxis.LINEAR) {
                    this.constraintHandle.setMotor(axis, 0.0, CONSTRAINT_STIFFNESS, CONSTRAINT_DAMPING, true, MAX_DRAG_FORCE);
                }
            }
            return true;
        }

        void removeConstraint() {
            if (this.constraintHandle != null) {
                this.constraintHandle.remove();
                this.constraintHandle = null;
            }
        }
    }
}

