package dev.sablehinges.client.hinge;

import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablehinges.hinge.HingeBlockEntity;
import dev.sablehinges.hinge.HingePlacement;
import java.util.UUID;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

@OnlyIn(Dist.CLIENT)
public final class HingeSubLevelLightSample {
    private HingeSubLevelLightSample() {
    }

    public static BlockPos probeCell(ClientLevel level, ClientSubLevel hingeSub, BlockState hingeState,
                                     @Nullable HingeBlockEntity be) {
        if (be != null) {
            Pose3dc hostPose = hostRenderPose(level, be);
            Vec3 airPlot = Vec3.atCenterOf(be.hostPos().relative(be.face()));
            Vec3 world = hostPose == null ? airPlot : hostPose.transformPosition(airPlot);
            return BlockPos.containing(world);
        }
        Pose3dc hingePose = hingeSub.renderPose();
        dev.sablehinges.hinge.HingeBlock.MountType mount = hingeState.hasProperty(dev.sablehinges.hinge.HingeBlock.MOUNT)
                ? hingeState.getValue(dev.sablehinges.hinge.HingeBlock.MOUNT)
                : dev.sablehinges.hinge.HingeBlock.MountType.CORNER;
        Vec3 anchorPlot = HingePlacement.hingeOutwardAnchorPlot(BlockPos.ZERO, mount);
        double plateOut = 0.1425;
        Vec3 world = hingePose.transformPosition(new Vec3(anchorPlot.x, anchorPlot.y + plateOut, anchorPlot.z));
        return BlockPos.containing(world);
    }

    @Nullable
    private static Pose3dc hostRenderPose(ClientLevel level, HingeBlockEntity be) {
        UUID hostSubLevelId = be.hostKey().hostSubLevelId();
        if (hostSubLevelId == null) {
            return null;
        }
        ClientSubLevelContainer raw = SubLevelContainer.getContainer(level);
        if (raw == null) {
            return null;
        }
        SubLevel hostSub = raw.getSubLevel(hostSubLevelId);
        if (hostSub instanceof ClientSubLevel clientHost) {
            return clientHost.renderPose();
        }
        if (hostSub != null) {
            return hostSub.logicalPose();
        }
        return null;
    }
}

