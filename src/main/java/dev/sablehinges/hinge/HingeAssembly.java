package dev.sablehinges.hinge;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.plot.EmbeddedPlotLevelAccessor;
import dev.sablehinges.SableHingesBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

public final class HingeAssembly {
    private HingeAssembly() {
    }

    public static void onHostBlocksMoved(ServerLevel level, SubLevelAssemblyHelper.AssemblyTransform transform,
                                         Iterable<BlockPos> movedSources, @Nullable UUID sourceSubLevelId) {
        HingeHostIndex index = HingeHostIndex.get(level);
        ServerLevel resultingLevel = transform.getLevel();
        for (BlockPos oldCell : movedSources) {
            if (oldCell == null) continue;
            BlockPos newCell = transform.apply(oldCell);
            HingeHostKey newHostKey = HingeHostKey.of(resultingLevel, newCell);
            rebindAnchorsOnHostCell(index, level, oldCell, newHostKey, transform);
        }
        refreshAllHingeHostLocks(level);
    }

    private static void rebindAnchorsOnHostCell(HingeHostIndex index, ServerLevel level, BlockPos oldCell,
                                                HingeHostKey newHostKey, SubLevelAssemblyHelper.AssemblyTransform transform) {
        List<HingeAnchorKey> anchors = new ArrayList<>(index.anchorsOnHostCell(oldCell));
        for (HingeAnchorKey anchor : anchors) {
            rebindAnchor(index, level, anchor, newHostKey, transform);
        }
    }

    private static void rebindAnchor(HingeHostIndex index, ServerLevel level, HingeAnchorKey anchor,
                                     HingeHostKey newHostKey, SubLevelAssemblyHelper.AssemblyTransform transform) {
        UUID hingeId = index.removeAnchor(anchor);
        if (hingeId == null) {
            return;
        }
        Direction newFace = transform.getRotation().rotate(anchor.face());
        HingePlacement.Attachment attachment = HingePlacement.rotateAttachment(
                anchor.face(),
                new HingePlacement.Attachment(anchor.lx(), anchor.ly(), anchor.lz()),
                transform
        );
        HingeAnchorKey newAnchor = anchor.withHost(newHostKey).withFaceAndAttachment(newFace, attachment);
        index.register(newAnchor, hingeId);
        ServerSubLevel hingeSub = findHingeSubLevel(level, hingeId);
        if (hingeSub == null) {
            return;
        }
        HingeBlockEntity be = hingeBlockEntity(hingeSub);
        if (be == null) {
            return;
        }
        int yRot = HingePlacement.cornerYRotationDegrees(newFace, attachment.lx(), attachment.ly(), attachment.lz());
        be.bindHost(newHostKey, newFace, attachment, yRot);
        be.applyHostLock(hingeSub);
    }

    @Nullable
    private static ServerSubLevel findHingeSubLevel(ServerLevel level, UUID hingeId) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return null;
        }
        SubLevel sub = container.getSubLevel(hingeId);
        if (sub instanceof ServerSubLevel ssl && !ssl.isRemoved()) {
            return ssl;
        }
        return null;
    }

    @Nullable
    private static HingeBlockEntity hingeBlockEntity(ServerSubLevel hingeSub) {
        EmbeddedPlotLevelAccessor embedded = hingeSub.getPlot().getEmbeddedLevelAccessor();
        BlockEntity blockEntity = embedded.getBlockEntity(BlockPos.ZERO);
        if (blockEntity instanceof HingeBlockEntity be) {
            return be;
        }
        return null;
    }

    public static void refreshAllHingeHostLocks(ServerLevel level) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        for (SubLevel sub : container.getAllSubLevels()) {
            if (!(sub instanceof ServerSubLevel hingeSub) || hingeSub.isRemoved()) continue;
            if (!hingeSub.getPlot().getEmbeddedLevelAccessor().getBlockState(BlockPos.ZERO).is(SableHingesBlocks.HINGE.get())) continue;
            HingeBlockEntity be = hingeBlockEntity(hingeSub);
            if (be != null) {
                be.applyHostLock(hingeSub);
            }
        }
    }
}

