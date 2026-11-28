package dev.sablehinges.hinge;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

public final class HingeDrop {
    private static final double OUTWARD_MARGIN_BLOCKS = 0.125;

    private HingeDrop() {
    }

    public static void spawn(ServerLevel level, BlockPos hingeCell, BlockState state,
                             @Nullable BlockEntity blockEntity, @Nullable Player player, ItemStack tool) {
        List<ItemStack> drops = Block.getDrops(state, level, hingeCell, blockEntity, player, tool);
        if (drops.isEmpty()) {
            return;
        }
        Vec3 dropPos = dropPosition(level, hingeCell, blockEntity);
        RandomSource random = level.getRandom();
        for (ItemStack stack : drops) {
            if (stack.isEmpty()) continue;
            double vx = random.nextGaussian() * 0.05;
            double vy = random.nextGaussian() * 0.05 + 0.2;
            double vz = random.nextGaussian() * 0.05;
            ItemEntity entity = new ItemEntity(level, dropPos.x, dropPos.y, dropPos.z, stack);
            entity.setDeltaMovement(vx, vy, vz);
            level.addFreshEntity(entity);
        }
    }

    private static Vec3 dropPosition(ServerLevel level, BlockPos hingeCell, @Nullable BlockEntity blockEntity) {
        if (blockEntity instanceof HingeBlockEntity be) {
            HingePlacement.Resolved resolved = HingePoseAlignment.resolvedFrom(be);
            Vec3 outward = HingePlacement.hostFaceOutwardWorld(level, resolved);
            Vec3 faceAnchor = HingePlacement.faceAnchorWorld(level, resolved);
            double offset = HingeBlock.DEPTH_BLOCKS * 0.5 + OUTWARD_MARGIN_BLOCKS;
            return faceAnchor.add(outward.scale(offset));
        }
        SubLevel sub = Sable.HELPER.getContaining(level, hingeCell);
        if (sub instanceof ServerSubLevel ssl && !ssl.isRemoved()) {
            Vec3 cellCenter = Vec3.atCenterOf(ssl.getPlot().getCenterBlock());
            Vector3d outward = new Vector3d(0.0, 1.0, 0.0);
            ssl.logicalPose().orientation().transform(outward);
            double offset = 0.5 + OUTWARD_MARGIN_BLOCKS;
            return cellCenter.add(outward.x * offset, outward.y * offset, outward.z * offset);
        }
        return Vec3.atCenterOf(hingeCell);
    }
}

