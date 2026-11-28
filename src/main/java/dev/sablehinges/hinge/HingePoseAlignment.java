package dev.sablehinges.hinge;

import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class HingePoseAlignment {
    private HingePoseAlignment() {
    }

    public static HingePlacement.Resolved resolvedFrom(HingeBlockEntity be) {
        return new HingePlacement.Resolved(
                be.hostPos(),
                be.face(),
                be.attachment().lx(),
                be.attachment().ly(),
                be.attachment().lz(),
                be.yRotationDegrees()
        );
    }

    public static Quaterniond nominalWorldOrientation(ServerLevel level, HingeBlockEntity be) {
        return HingePlacement.worldOrientation(level, resolvedFrom(be));
    }

    public static Quaterniond nominalRelativeOrientation(ServerLevel level, ServerSubLevel hostSub, HingeBlockEntity be) {
        Quaterniond nominalWorld = nominalWorldOrientation(level, be);
        return new Quaterniond(hostSub.logicalPose().orientation())
                .conjugate(new Quaterniond())
                .mul(nominalWorld, new Quaterniond());
    }

    public static void alignToNominal(ServerLevel level, ServerSubLevelContainer container,
                                      ServerSubLevel hingeSub, HingeBlockEntity be) {
        hingeSub.updateMergedMassData(1.0f);
        HingePlacement.Resolved resolved = resolvedFrom(be);
        Vec3 faceAnchor = HingePlacement.faceAnchorWorld(level, resolved);
        Quaterniond orientation = HingePlacement.worldOrientation(level, resolved);
        BlockPos plotCell = hingeSub.getPlot().getCenterBlock();
        Vector3dc rotationPoint = hingeSub.getMassTracker().getCenterOfMass();
        if (rotationPoint == null) {
            rotationPoint = new Vector3d(plotCell.getX() + 0.5, plotCell.getY() + 0.5, plotCell.getZ() + 0.5);
        }
        Vec3 anchorPlot = HingePlacement.hingeOutwardAnchorPlot(plotCell, be.isEdgeCenter());
        Vector3d delta = new Vector3d(
                anchorPlot.x - rotationPoint.x(),
                anchorPlot.y - rotationPoint.y(),
                anchorPlot.z - rotationPoint.z()
        );
        orientation.transform(delta);
        Vec3 logicalPosition = faceAnchor.subtract(delta.x, delta.y, delta.z);
        hingeSub.logicalPose().rotationPoint().set(rotationPoint);
        hingeSub.logicalPose().orientation().set(orientation);
        hingeSub.logicalPose().position().set(logicalPosition.x, logicalPosition.y, logicalPosition.z);
        hingeSub.updateLastPose();
        container.physicsSystem().getPipeline().teleport(
                hingeSub,
                new Vector3d(logicalPosition.x, logicalPosition.y, logicalPosition.z),
                orientation
        );
        container.physicsSystem().getPipeline().onStatsChanged(hingeSub);
    }
}

