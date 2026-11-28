package dev.sablehinges.hinge;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablehinges.SableHingesBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

public final class HingePlacement {
    // 4x4 pixel hinge snaps to the full 3x3 grid (4 corners + 4 center-edges + 1 center)
    private static final double CORNER_LOW = 2.0 / 16.0;
    private static final double CORNER_MID = 8.0 / 16.0;
    private static final double CORNER_HIGH = 14.0 / 16.0;
    private static final double[][] PERIMETER_SLOTS = new double[][]{
            {CORNER_LOW, CORNER_LOW},
            {CORNER_HIGH, CORNER_LOW},
            {CORNER_LOW, CORNER_HIGH},
            {CORNER_HIGH, CORNER_HIGH},
            {CORNER_MID, CORNER_LOW},
            {CORNER_MID, CORNER_HIGH},
            {CORNER_LOW, CORNER_MID},
            {CORNER_HIGH, CORNER_MID},
            {CORNER_MID, CORNER_MID}
    };
    public static final double HOST_LOCK_DISTAL_BLOCKS = 3.0;

    private HingePlacement() {
    }

    public static int wrapYRotationDegrees(int degrees) {
        return Math.floorMod(degrees, 360);
    }

    public static HingeBlock.MountType mountType(Direction face, double lx, double ly, double lz) {
        double a;
        double b;
        switch (face.getAxis()) {
            case X -> {
                a = ly;
                b = lz;
            }
            case Y -> {
                a = lx;
                b = lz;
            }
            case Z -> {
                a = lx;
                b = ly;
            }
            default -> {
                return HingeBlock.MountType.CORNER;
            }
        }
        boolean midA = Math.abs(a - 0.5) < 0.1;
        boolean midB = Math.abs(b - 0.5) < 0.1;
        if (midA && midB) {
            return HingeBlock.MountType.CENTER;
        }
        if (midA || midB) {
            return HingeBlock.MountType.EDGE;
        }
        return HingeBlock.MountType.CORNER;
    }

    /**
     * Computes the Y-rotation (0, 90, 180, or 270) that aligns the HingeBlock (CORNER, EDGE, or CENTER)
     * onto the clicked 3x3 slot of the host block while keeping the sublevel's 1x1 block grid flush.
     */
    public static int cornerYRotationDegrees(Direction face, double lx, double ly, double lz) {
        HingeBlock.MountType mount = mountType(face, lx, ly, lz);
        if (mount == HingeBlock.MountType.CENTER) {
            return 0;
        }

        Quaterniond zeroOrient = plotOrientationForFace(face, 0);
        Matrix3d basis = new Matrix3d().set(zeroOrient);
        Vector3d xAxis = basis.getColumn(0, new Vector3d());
        Vector3d zAxis = basis.getColumn(2, new Vector3d());

        double dx = lx - 0.5;
        double dy = ly - 0.5;
        double dz = lz - 0.5;
        double cx = dx * xAxis.x + dy * xAxis.y + dz * xAxis.z;
        double cz = dx * zAxis.x + dy * zAxis.y + dz * zAxis.z;

        if (mount == HingeBlock.MountType.EDGE) {
            if (Math.abs(cz) >= Math.abs(cx)) {
                return cz < 0.0 ? 0 : 180;
            }
            return cx < 0.0 ? 90 : 270;
        }

        if (cx < 0.0) {
            return cz < 0.0 ? 0 : 90;
        }
        return cz >= 0.0 ? 180 : 270;
    }

    public static int yRotationFromPlayer(Level level, BlockHitResult hit, Entity entity) {
        Resolved placement = resolve(hit);
        return cornerYRotationDegrees(placement.face(), placement.lx(), placement.ly(), placement.lz());
    }

    public static Vec3 referenceForwardWorld(Level level, Resolved placement) {
        Resolved zeroTwist = new Resolved(placement.host(), placement.face(), placement.lx(), placement.ly(), placement.lz(), 0);
        Quaterniond world = worldOrientation(level, zeroTwist);
        Vector3d forward = new Vector3d(0.0, 0.0, 1.0);
        world.transform(forward);
        return new Vec3(forward.x, forward.y, forward.z).normalize();
    }

    public static Vec3 referenceRightWorld(Level level, Resolved placement) {
        Quaterniond world = worldOrientation(level, placement);
        Vector3d right = new Vector3d(1.0, 0.0, 0.0);
        world.transform(right);
        return new Vec3(right.x, right.y, right.z).normalize();
    }

    public static boolean crosshairTargetsExistingHinge(Level level, BlockHitResult hit, Entity entity) {
        if (isHingeAt(level, hit.getBlockPos())) {
            return true;
        }
        int yRotation = yRotationFromPlayer(level, hit, entity);
        return placementOverlapsExistingHinge(level, resolve(hit).withYRotation(yRotation));
    }

    public static boolean looksAtExistingHinge(Level level, Entity entity) {
        BlockHitResult hit = findHit(level, entity, ClipContext.Block.OUTLINE);
        return hit != null && isHingeAt(level, hit.getBlockPos());
    }

    @Nullable
    public static BlockHitResult findPlacementHit(Level level, Entity entity) {
        return findHit(level, entity, ClipContext.Block.COLLIDER);
    }

    @Nullable
    private static BlockHitResult findHit(Level level, Entity entity, ClipContext.Block blockMode) {
        double reach = entity instanceof Player player ? player.blockInteractionRange() : 5.0;
        Vec3 from = entity.getEyePosition(1.0f);
        Vec3 to = from.add(entity.getViewVector(1.0f).scale(reach));
        BlockHitResult hit = level.clip(new ClipContext(from, to, blockMode, ClipContext.Fluid.NONE, entity));
        return hit.getType() == HitResult.Type.BLOCK ? hit : null;
    }

    public static Resolved resolve(BlockHitResult hit) {
        BlockPos host = hit.getBlockPos();
        Direction face = hit.getDirection();
        Vec3 local = hit.getLocation().subtract(Vec3.atLowerCornerOf(host));
        double lx = Mth.clamp(local.x, 0.0, 1.0);
        double ly = Mth.clamp(local.y, 0.0, 1.0);
        double lz = Mth.clamp(local.z, 0.0, 1.0);
        switch (face.getAxis()) {
            case X -> {
                double[] snapped = snapPerimeter(ly, lz);
                ly = snapped[0];
                lz = snapped[1];
            }
            case Y -> {
                double[] snapped = snapPerimeter(lx, lz);
                lx = snapped[0];
                lz = snapped[1];
            }
            case Z -> {
                double[] snapped = snapPerimeter(lx, ly);
                lx = snapped[0];
                ly = snapped[1];
            }
        }
        return new Resolved(host, face, lx, ly, lz);
    }

    public static boolean isValidPlacement(Level level, Resolved placement) {
        if (isHingeAt(level, placement.host())) {
            return false;
        }
        return !placementOverlapsExistingHinge(level, placement);
    }

    public static boolean isHingeAt(Level level, BlockPos pos) {
        if (level.getBlockState(pos).is(SableHingesBlocks.HINGE.get())) {
            return true;
        }
        SubLevel sub = Sable.HELPER.getContaining(level, pos);
        if (sub == null || sub.isRemoved()) {
            return false;
        }
        BlockPos hingeCell = sub.getPlot().getCenterBlock();
        if (!pos.equals(hingeCell)) {
            return false;
        }
        return sub.getPlot().getEmbeddedLevelAccessor().getBlockState(BlockPos.ZERO).is(SableHingesBlocks.HINGE.get());
    }

    public static boolean isHingeHostedSubLevel(Level level, @Nullable SubLevel sub) {
        if (sub == null || sub.isRemoved()) {
            return false;
        }
        if (HingeHostKey.isHingeSubLevel(sub)) {
            return true;
        }
        return level.getBlockState(sub.getPlot().getCenterBlock()).is(SableHingesBlocks.HINGE.get());
    }

    public static boolean isHingeHostedPlacement(Level level, BlockPos clickedPos) {
        return isHingeHostedSubLevel(level, Sable.HELPER.getContaining(level, clickedPos));
    }

    public static boolean shouldBypassSablePlacementCollision(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos clicked = context.getClickedPos();
        SubLevel containing = Sable.HELPER.getContaining(level, clicked);
        if (isHingeHostedSubLevel(level, containing)) {
            return true;
        }
        BoundingBox3d placed = new BoundingBox3d(clicked);
        if (containing != null) {
            placed.transform(containing.logicalPose(), placed);
        }
        for (SubLevel sub : Sable.HELPER.getAllIntersecting(level, placed)) {
            if (isHingeHostedSubLevel(level, sub)) {
                return true;
            }
        }
        return false;
    }

    public static boolean placementOverlapsExistingHinge(Level level, Resolved placement) {
        AABB box = previewAabb(placement);
        BlockPos min = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (isHingeAt(level, pos)) {
                return true;
            }
        }
        return false;
    }

    public static AABB previewAabb(Resolved placement) {
        PreviewOutline outline = previewOutline(placement);
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        for (Vec3 corner : previewCorners(outline)) {
            minX = Math.min(minX, corner.x);
            minY = Math.min(minY, corner.y);
            minZ = Math.min(minZ, corner.z);
            maxX = Math.max(maxX, corner.x);
            maxY = Math.max(maxY, corner.y);
            maxZ = Math.max(maxZ, corner.z);
        }
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    public static PreviewOutline previewOutline(Resolved placement) {
        double h = HingeBlock.HALF_PLANE_BLOCKS;
        double hd = HingeBlock.DEPTH_BLOCKS * 0.5;
        Quaterniond orient = plotOrientationForFace(placement.face(), placement.yRotationDegrees());
        Matrix3d basis = new Matrix3d().set(orient);
        Vector3d axisRight = basis.getColumn(0, new Vector3d());
        Vector3d axisUp = basis.getColumn(1, new Vector3d());
        Vector3d axisForward = basis.getColumn(2, new Vector3d());
        return new PreviewOutline(
                faceAnchorPlot(placement),
                vec3(axisRight),
                vec3(axisUp),
                vec3(axisForward),
                h, hd, h
        );
    }

    public static PreviewOutline previewOutlineWorld(Level level, Resolved placement) {
        double h = HingeBlock.HALF_PLANE_BLOCKS;
        double hd = HingeBlock.DEPTH_BLOCKS * 0.5;
        Quaterniond orient = worldOrientation(level, placement);
        Matrix3d basis = new Matrix3d().set(orient);
        Vector3d axisRight = basis.getColumn(0, new Vector3d());
        Vector3d axisUp = basis.getColumn(1, new Vector3d());
        Vector3d axisForward = basis.getColumn(2, new Vector3d());
        return new PreviewOutline(
                faceAnchorWorld(level, placement),
                vec3(axisRight),
                vec3(axisUp),
                vec3(axisForward),
                h, hd, h
        );
    }

    private static Vec3[] previewCorners(PreviewOutline outline) {
        Vec3 center = outline.center();
        Vec3 axisRight = outline.axisRight();
        Vec3 axisUp = outline.axisUp();
        Vec3 axisForward = outline.axisForward();
        Vec3[] corners = new Vec3[8];
        int idx = 0;
        for (int sx = 0; sx < 2; ++sx) {
            for (int sy = 0; sy < 2; ++sy) {
                for (int sz = 0; sz < 2; ++sz) {
                    double fx = sx == 0 ? -1.0 : 1.0;
                    double fy = sy == 0 ? -1.0 : 1.0;
                    double fz = sz == 0 ? -1.0 : 1.0;
                    corners[idx++] = center
                            .add(axisRight.scale(fx * outline.halfRight()))
                            .add(axisUp.scale(fy * outline.halfUp()))
                            .add(axisForward.scale(fz * outline.halfForward()));
                }
            }
        }
        return corners;
    }

    private static Vec3 vec3(Vector3d v) {
        return new Vec3(v.x, v.y, v.z);
    }

    public static Vec3 faceAnchorPlot(Resolved placement) {
        return faceAnchorPlot(placement.host(), placement.face(), placement.lx(), placement.ly(), placement.lz());
    }

    public static Vec3 faceAnchorPlot(BlockPos host, Direction face, double lx, double ly, double lz) {
        return new Vec3(host.getX() + lx, host.getY() + ly, host.getZ() + lz);
    }

    public static Vec3 faceAnchorWorld(Level level, Resolved placement) {
        Vec3 plotAnchor = faceAnchorPlot(placement);
        SubLevel hostSub = Sable.HELPER.getContaining(level, placement.host());
        if (hostSub == null) {
            return plotAnchor;
        }
        return hostSub.logicalPose().transformPosition(plotAnchor);
    }

    public static Vec3 hostFaceOutwardWorld(Level level, Resolved placement) {
        Vec3 local = Vec3.atLowerCornerOf(placement.face().getNormal());
        SubLevel hostSub = Sable.HELPER.getContaining(level, placement.host());
        if (hostSub == null) {
            return local;
        }
        Vector3d n = new Vector3d(local.x, local.y, local.z);
        hostSub.logicalPose().orientation().transform(n);
        return new Vec3(n.x, n.y, n.z);
    }

    public static BlockState hostBlockState(Level level, HingeHostKey host) {
        return level.getBlockState(host.cell());
    }

    public static Quaterniond worldOrientation(Level level, Resolved placement) {
        Quaterniond local = plotOrientationForFace(placement.face(), placement.yRotationDegrees());
        SubLevel hostSub = Sable.HELPER.getContaining(level, placement.host());
        if (hostSub == null) {
            return local;
        }
        return hostSub.logicalPose().orientation().mul(local, new Quaterniond());
    }

    public static Attachment attachment(Resolved placement) {
        return new Attachment(placement.lx(), placement.ly(), placement.lz());
    }

    public static Attachment rotateAttachment(Direction face, Attachment attachment,
                                              SubLevelAssemblyHelper.AssemblyTransform transform) {
        Rotation rotation = transform.getRotation();
        if (rotation == Rotation.NONE) {
            return attachment;
        }
        Direction newFace = rotation.rotate(face);
        Vec3 blockLocal = new Vec3(attachment.lx(), attachment.ly(), attachment.lz());
        Vec3 centered = blockLocal.subtract(0.5, 0.5, 0.5);
        Vec3 rotated = centered.yRot(yRotRadians(rotation)).add(0.5, 0.5, 0.5);
        return attachmentOnFace(newFace, rotated);
    }

    private static float yRotRadians(Rotation rotation) {
        return switch (rotation) {
            case NONE -> 0.0f;
            case CLOCKWISE_90 -> (float) (-Math.PI / 2.0);
            case CLOCKWISE_180 -> (float) (-Math.PI);
            case COUNTERCLOCKWISE_90 -> (float) (Math.PI / 2.0);
        };
    }

    private static Attachment attachmentOnFace(Direction face, Vec3 blockLocal) {
        double lx = Mth.clamp(blockLocal.x - Math.floor(blockLocal.x), 0.0, 1.0);
        double ly = Mth.clamp(blockLocal.y - Math.floor(blockLocal.y), 0.0, 1.0);
        double lz = Mth.clamp(blockLocal.z - Math.floor(blockLocal.z), 0.0, 1.0);
        return new Attachment(lx, ly, lz);
    }

    private static double[] snapPerimeter(double a, double b) {
        double[] best = PERIMETER_SLOTS[0];
        double bestDistSq = Double.POSITIVE_INFINITY;
        for (double[] slot : PERIMETER_SLOTS) {
            double da = a - slot[0];
            double db = b - slot[1];
            double distSq = da * da + db * db;
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                best = slot;
            }
        }
        return best;
    }

    public static Quaterniond plotOrientationForFace(Direction face) {
        return plotOrientationForFace(face, 0);
    }

    public static Quaterniond plotOrientationForFace(Direction face, int yRotationDegrees) {
        Vector3d outward = new Vector3d(face.getStepX(), face.getStepY(), face.getStepZ());
        Vector3d xAxis = new Vector3d();
        Vector3d zAxis = new Vector3d();
        Vector3d worldUp = new Vector3d(0.0, 1.0, 0.0);
        Vector3d worldSouth = new Vector3d(0.0, 0.0, 1.0);
        if (face.getAxis() == Direction.Axis.Y) {
            worldSouth.cross(outward, xAxis).normalize();
            if (face == Direction.DOWN) {
                xAxis.negate();
            }
        } else {
            outward.cross(worldUp, xAxis).normalize();
        }
        xAxis.cross(outward, zAxis).normalize();
        Matrix3d basis = new Matrix3d();
        basis.setColumn(0, xAxis);
        basis.setColumn(1, outward);
        basis.setColumn(2, zAxis);
        Quaterniond orientation = new Quaterniond().setFromNormalized(basis);
        if (yRotationDegrees != 0) {
            orientation.mul(new Quaterniond().rotateY(Math.toRadians(yRotationDegrees)));
        }
        return orientation;
    }

    public static Vec3 hingeOutwardAnchorPlot(BlockPos plotCell) {
        return hingeOutwardAnchorPlot(plotCell, HingeBlock.MountType.CORNER);
    }

    public static Vec3 hingeOutwardAnchorPlot(BlockPos plotCell, HingeBlock.MountType mount) {
        double anchorX = mount == HingeBlock.MountType.CORNER
                ? HingeBlock.CORNER_ANCHOR_OFFSET
                : HingeBlock.CENTER_ANCHOR_OFFSET;
        double anchorZ = mount == HingeBlock.MountType.CENTER
                ? HingeBlock.CENTER_ANCHOR_OFFSET
                : HingeBlock.CORNER_ANCHOR_OFFSET;
        return new Vec3(
                plotCell.getX() + anchorX,
                plotCell.getY() + 1.0,
                plotCell.getZ() + anchorZ
        );
    }

    public static Vec3 hostDistalAnchorPlot(BlockPos host, Direction face, double lx, double ly, double lz) {
        return faceAnchorPlot(host, face, lx, ly, lz)
                .add(Vec3.atLowerCornerOf(face.getNormal()).scale(HOST_LOCK_DISTAL_BLOCKS));
    }

    public static Vec3 hingeDistalAnchorPlot(BlockPos plotCell) {
        return hingeOutwardAnchorPlot(plotCell).add(0.0, HOST_LOCK_DISTAL_BLOCKS, 0.0);
    }

    public static Vec3 hostLateralAnchorPlot(BlockPos host, Direction face, double lx, double ly, double lz,
                                             int yRotationDegrees) {
        Quaterniond orientation = plotOrientationForFace(face, yRotationDegrees);
        Vector3d lateral = new Vector3d(1.0, 0.0, 0.0);
        orientation.transform(lateral);
        return faceAnchorPlot(host, face, lx, ly, lz)
                .add(new Vec3(lateral.x, lateral.y, lateral.z).scale(HOST_LOCK_DISTAL_BLOCKS));
    }

    public static Vec3 hingeLateralAnchorPlot(BlockPos plotCell) {
        return hingeOutwardAnchorPlot(plotCell).add(HOST_LOCK_DISTAL_BLOCKS, 0.0, 0.0);
    }

    public record Resolved(BlockPos host, Direction face, double lx, double ly, double lz, int yRotationDegrees) {
        public Resolved(BlockPos host, Direction face, double lx, double ly, double lz) {
            this(host, face, lx, ly, lz, 0);
        }

        public Resolved withYRotation(int degrees) {
            return new Resolved(this.host, this.face, this.lx, this.ly, this.lz, wrapYRotationDegrees(degrees));
        }
    }

    public record PreviewOutline(Vec3 center, Vec3 axisRight, Vec3 axisUp, Vec3 axisForward,
                                 double halfRight, double halfUp, double halfForward) {
    }

    public record Attachment(double lx, double ly, double lz) {
    }
}

