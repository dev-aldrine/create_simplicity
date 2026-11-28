package dev.sablehinges.handle;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablehinges.SableHingesBlocks;
import dev.sablehinges.hinge.HingeHostKey;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public final class DoorHandlePlacement {
    public static final int DEFAULT_SLOT = 1; // Center of 3x3 grid (0, 1, 2)
    public static final int MAX_DEPTH_PIXELS = 15;

    // 3x1x1 pixel handle model dimensions
    public static final double HALF_WIDTH_BLOCKS = 1.5 / 16.0;
    public static final double HALF_HEIGHT_BLOCKS = 0.5 / 16.0;
    public static final double DEPTH_BLOCKS = 1.0 / 16.0;

    // 3x3 grid centers with exact 2-pixel margin from block edges:
    // U (width 3px): [2..5] -> 3.5, [6.5..9.5] -> 8.0, [11..14] -> 12.5
    // V (height 1px): [2..3] -> 2.5, [7.5..8.5] -> 8.0, [13..14] -> 13.5
    private static final double[] SLOT_U_CENTERS = new double[]{3.5 / 16.0, 8.0 / 16.0, 12.5 / 16.0};
    private static final double[] SLOT_V_CENTERS = new double[]{2.5 / 16.0, 8.0 / 16.0, 13.5 / 16.0};

    private DoorHandlePlacement() {
    }

    public static int clampSlot(int slot) {
        return Mth.clamp(slot, 0, 2);
    }

    public static int clampDepthPixels(int depth) {
        return Mth.clamp(depth, 0, MAX_DEPTH_PIXELS);
    }

    public static int snapToSlot(double local) {
        if (local < 1.0 / 3.0) {
            return 0;
        }
        if (local < 2.0 / 3.0) {
            return 1;
        }
        return 2;
    }

    public static double centerU(int slotU) {
        return SLOT_U_CENTERS[clampSlot(slotU)];
    }

    public static double centerV(int slotV) {
        return SLOT_V_CENTERS[clampSlot(slotV)];
    }

    @Nullable
    public static BlockHitResult findPlacementHit(Level level, Entity entity) {
        double reach = entity instanceof Player player ? player.blockInteractionRange() : 5.0;
        Vec3 from = entity.getEyePosition(1.0f);
        Vec3 to = from.add(entity.getViewVector(1.0f).scale(reach));
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, entity));
        return hit.getType() == HitResult.Type.BLOCK ? hit : null;
    }

    @Nullable
    public static BlockPos findTargetedHandle(Level level, Entity entity) {
        double reach = entity instanceof Player player ? player.blockInteractionRange() : 5.0;
        Vec3 fromWorld = entity.getEyePosition(1.0f);
        Vec3 toWorld = fromWorld.add(entity.getViewVector(1.0f).scale(reach));
        BlockHitResult hit = level.clip(new ClipContext(fromWorld, toWorld, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, entity));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        BlockPos hitPos = hit.getBlockPos();
        if (level.getBlockState(hitPos).is(SableHingesBlocks.DOOR_HANDLE.get())) {
            return hitPos.immutable();
        }
        SubLevel sub = Sable.HELPER.getContaining(level, hitPos);
        if (sub == null || sub.isRemoved()) {
            return null;
        }
        Pose3dc pose = sub instanceof ClientSubLevel clientSub ? clientSub.renderPose() : sub.logicalPose();
        Vec3 fromPlot = pose.transformPositionInverse(fromWorld);
        Vec3 toPlot = pose.transformPositionInverse(toWorld);

        BlockPos best = null;
        double bestDistSq = Double.POSITIVE_INFINITY;
        for (Direction dir : Direction.values()) {
            BlockPos neighbor = hitPos.relative(dir);
            BlockState neighborState = level.getBlockState(neighbor);
            if (!neighborState.is(SableHingesBlocks.DOOR_HANDLE.get())) {
                continue;
            }
            if (neighborState.getValue(DoorHandleBlock.FACING) != dir) {
                continue;
            }
            int su = DEFAULT_SLOT;
            int sv = DEFAULT_SLOT;
            int depth = 0;
            BlockEntity be = level.getBlockEntity(neighbor);
            if (be instanceof DoorHandleBlockEntity handleBe) {
                su = handleBe.slotU();
                sv = handleBe.slotV();
                depth = handleBe.depthPixels();
            }
            AABB box = shapeFor(dir, su, sv, depth).bounds().move(neighbor).inflate(0.03);
            Optional<Vec3> clipped = box.clip(fromPlot, toPlot);
            if (clipped.isPresent()) {
                double dSq = clipped.get().distanceToSqr(fromPlot);
                if (dSq < bestDistSq) {
                    bestDistSq = dSq;
                    best = neighbor.immutable();
                }
            }
        }
        return best;
    }

    public static Resolved resolve(BlockHitResult hit) {
        BlockPos supportPos = hit.getBlockPos();
        Direction face = hit.getDirection();
        Vec3 local = hit.getLocation().subtract(Vec3.atLowerCornerOf(supportPos));
        double lx = Mth.clamp(local.x, 0.0, 1.0);
        double ly = Mth.clamp(local.y, 0.0, 1.0);
        double lz = Mth.clamp(local.z, 0.0, 1.0);

        int slotU;
        int slotV;
        double insetBlocks;
        switch (face) {
            case SOUTH -> {
                slotU = snapToSlot(lx);
                slotV = snapToSlot(ly);
                insetBlocks = 1.0 - lz;
            }
            case NORTH -> {
                slotU = snapToSlot(lx);
                slotV = snapToSlot(ly);
                insetBlocks = lz;
            }
            case EAST -> {
                slotU = snapToSlot(lz);
                slotV = snapToSlot(ly);
                insetBlocks = 1.0 - lx;
            }
            case WEST -> {
                slotU = snapToSlot(lz);
                slotV = snapToSlot(ly);
                insetBlocks = lx;
            }
            case UP -> {
                slotU = snapToSlot(lx);
                slotV = snapToSlot(lz);
                insetBlocks = 1.0 - ly;
            }
            case DOWN -> {
                slotU = snapToSlot(lx);
                slotV = snapToSlot(lz);
                insetBlocks = ly;
            }
            default -> {
                slotU = DEFAULT_SLOT;
                slotV = DEFAULT_SLOT;
                insetBlocks = 0.0;
            }
        }
        int depthPixels = clampDepthPixels((int) Math.round(insetBlocks * 16.0));
        return new Resolved(supportPos, supportPos.relative(face), face, slotU, slotV, depthPixels);
    }

    public static PlacementCheck checkPlacement(Level level, Resolved resolved) {
        BlockState supportState = level.getBlockState(resolved.supportPos());
        if (supportState.isAir()
                || supportState.is(SableHingesBlocks.HINGE.get())
                || supportState.is(SableHingesBlocks.DOOR_HANDLE.get())) {
            return PlacementCheck.NO_ROOM;
        }
        SubLevel sub = Sable.HELPER.getContaining(level, resolved.supportPos());
        if (sub == null || sub.isRemoved() || !HingeHostKey.isHingeSubLevel(sub)) {
            return PlacementCheck.NOT_ON_HINGE_SUBLEVEL;
        }
        BlockState placeState = level.getBlockState(resolved.placePos());
        if (!placeState.isAir() && !placeState.canBeReplaced()) {
            return PlacementCheck.NO_ROOM;
        }
        return PlacementCheck.VALID;
    }

    public static VoxelShape shapeFor(Direction facing, int slotU, int slotV, int depthPixels) {
        double cu = centerU(slotU);
        double cv = centerV(slotV);
        double uMin = cu - HALF_WIDTH_BLOCKS;
        double uMax = cu + HALF_WIDTH_BLOCKS;
        double vMin = cv - HALF_HEIGHT_BLOCKS;
        double vMax = cv + HALF_HEIGHT_BLOCKS;
        double d = DEPTH_BLOCKS;
        double depth = clampDepthPixels(depthPixels) / 16.0;
        return switch (facing) {
            case SOUTH -> Shapes.box(uMin, vMin, -depth, uMax, vMax, d - depth);
            case NORTH -> Shapes.box(uMin, vMin, 1.0 - d + depth, uMax, vMax, 1.0 + depth);
            case EAST -> Shapes.box(-depth, vMin, uMin, d - depth, vMax, uMax);
            case WEST -> Shapes.box(1.0 - d + depth, vMin, uMin, 1.0 + depth, vMax, uMax);
            case UP -> Shapes.box(uMin, -depth, vMin, uMax, d - depth, vMax);
            case DOWN -> Shapes.box(uMin, 1.0 - d + depth, vMin, uMax, 1.0 + depth, vMax);
        };
    }

    public static Vec3 renderTranslation(Direction facing, int slotU, int slotV, int depthPixels) {
        double du = centerU(slotU) - 0.5;
        double dv = centerV(slotV) - 0.5;
        double depth = clampDepthPixels(depthPixels) / 16.0;
        double ix = -facing.getStepX() * depth;
        double iy = -facing.getStepY() * depth;
        double iz = -facing.getStepZ() * depth;
        return switch (facing.getAxis()) {
            case Z -> new Vec3(du + ix, dv + iy, iz);
            case X -> new Vec3(ix, dv + iy, du + iz);
            case Y -> new Vec3(du + ix, iy, dv + iz);
        };
    }

    public static Vec3 grabCenterPlot(BlockPos pos, Direction facing, int slotU, int slotV, int depthPixels) {
        double u = centerU(slotU);
        double v = centerV(slotV);
        double hd = DEPTH_BLOCKS * 0.5;
        double depth = clampDepthPixels(depthPixels) / 16.0;
        return switch (facing) {
            case SOUTH -> new Vec3(pos.getX() + u, pos.getY() + v, pos.getZ() + hd - depth);
            case NORTH -> new Vec3(pos.getX() + u, pos.getY() + v, pos.getZ() + 1.0 - hd + depth);
            case EAST -> new Vec3(pos.getX() + hd - depth, pos.getY() + v, pos.getZ() + u);
            case WEST -> new Vec3(pos.getX() + 1.0 - hd + depth, pos.getY() + v, pos.getZ() + u);
            case UP -> new Vec3(pos.getX() + u, pos.getY() + hd - depth, pos.getZ() + v);
            case DOWN -> new Vec3(pos.getX() + u, pos.getY() + 1.0 - hd + depth, pos.getZ() + v);
        };
    }

    public enum PlacementCheck {
        VALID,
        NOT_ON_HINGE_SUBLEVEL,
        NO_ROOM
    }

    public record Resolved(BlockPos supportPos, BlockPos placePos, Direction face,
                           int slotU, int slotV, int depthPixels) {
    }
}
