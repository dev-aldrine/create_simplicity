package dev.sablehinges.hinge;

import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.sablehinges.SableHingesBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;

public final class HingeSpawner {
    private HingeSpawner() {
    }

    @Nullable
    public static ServerSubLevel tryPlace(ServerLevel level, HingePlacement.Resolved placement) {
        if (!HingePlacement.isValidPlacement(level, placement)) {
            return null;
        }
        HingeAnchorKey anchor = HingeAnchorKey.from(level, placement);
        if (HingeHostIndex.get(level).hasHingeAt(anchor)) {
            return null;
        }
        HingeHostKey hostKey = anchor.host();
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return null;
        }
        Vec3 faceAnchor = HingePlacement.faceAnchorWorld(level, placement);
        Quaterniond orientation = HingePlacement.worldOrientation(level, placement);
        Pose3d pose = new Pose3d();
        pose.position().set(faceAnchor.x, faceAnchor.y, faceAnchor.z);
        pose.orientation().set(orientation);
        try {
            SubLevel sub = container.allocateNewSubLevel(pose);
            LevelPlot plot = sub.getPlot();
            plot.newEmptyChunk(plot.getCenterChunk());
            HingeBlock.MountType mount = HingePlacement.mountType(placement.face(), placement.lx(), placement.ly(), placement.lz());
            BlockState hingeState = SableHingesBlocks.HINGE.get().defaultBlockState()
                    .setValue(HingeBlock.FACING, Direction.UP)
                    .setValue(HingeBlock.MOUNT, mount);
            if (!plot.getEmbeddedLevelAccessor().setBlock(BlockPos.ZERO, hingeState, 3)) {
                ((ServerSubLevel) sub).markRemoved();
                return null;
            }
            ServerSubLevel serverSub = (ServerSubLevel) sub;
            serverSub.updateMergedMassData(1.0f);
            BlockEntity blockEntity = plot.getEmbeddedLevelAccessor().getBlockEntity(BlockPos.ZERO);
            if (!(blockEntity instanceof HingeBlockEntity be)) {
                serverSub.markRemoved();
                return null;
            }
            be.bindHost(hostKey, placement.face(), HingePlacement.attachment(placement), placement.yRotationDegrees());
            HingePoseAlignment.alignToNominal(level, container, serverSub, be);
            be.applyHostLock(serverSub);
            HingeHostIndex.get(level).register(anchor, serverSub.getUniqueId());
            HingePlotMembership.noteHinge(serverSub);
            return serverSub;
        } catch (IllegalStateException ex) {
            return null;
        }
    }
}

