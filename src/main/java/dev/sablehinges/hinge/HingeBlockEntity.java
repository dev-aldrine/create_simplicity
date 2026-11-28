package dev.sablehinges.hinge;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablehinges.SableHingesBlocks;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

public class HingeBlockEntity extends BlockEntity {
    public static final int UNLIMITED_ANGLE = 360;
    public static final int MAX_LIMITED_ANGLE = 180;
    public static final int MIN_ANGLE = 0;

    public enum SwingMode {
        BOTH("both"),
        DOOR_POSITIVE("door_pos"),
        DOOR_NEGATIVE("door_neg");

        private final String serializedName;

        SwingMode(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return this.serializedName;
        }

        public SwingMode next() {
            SwingMode[] values = values();
            return values[(this.ordinal() + 1) % values.length];
        }

        public static SwingMode fromOrdinal(int ordinal) {
            SwingMode[] values = values();
            if (ordinal < 0 || ordinal >= values.length) {
                return BOTH;
            }
            return values[ordinal];
        }

        public static SwingMode byName(String name) {
            for (SwingMode mode : values()) {
                if (mode.serializedName.equals(name)) {
                    return mode;
                }
            }
            return BOTH;
        }
    }

    // Maps joint-frame +X (Rapier primary twist axis ANGULAR_X) onto hinge local +Y (outward pin normal)
    private static final Quaterniond JOINT_X_TO_HINGE_Y = new Quaterniond().rotateZ(Math.PI / 2.0);
    private static final Set<ConstraintJointAxis> HINGE_LOCKED_AXES = EnumSet.of(
            ConstraintJointAxis.LINEAR_X,
            ConstraintJointAxis.LINEAR_Y,
            ConstraintJointAxis.LINEAR_Z,
            ConstraintJointAxis.ANGULAR_Y,
            ConstraintJointAxis.ANGULAR_Z
    );

    @Nullable
    private UUID hostSubLevelId;
    private BlockPos hostPos = BlockPos.ZERO;
    private Direction face = Direction.UP;
    private double attachLx = 0.5;
    private double attachLy = 0.0;
    private double attachLz = 0.5;
    private int yRotationDegrees;
    private int maxAngleDegrees = UNLIMITED_ANGLE;
    private SwingMode swingMode = SwingMode.BOTH;
    private double lastMidRad = 0.0;
    private int autoSwingTicksRemaining = 0;
    private double autoSwingTargetRad = 0.0;
    @Nullable
    private GenericConstraintHandle constraintHandle;

    public HingeBlockEntity(BlockPos pos, BlockState state) {
        super(SableHingesBlocks.HINGE_BE.get(), pos, state);
    }

    public static int sanitizeMaxAngle(int degrees) {
        if (degrees >= UNLIMITED_ANGLE || degrees > MAX_LIMITED_ANGLE) {
            return UNLIMITED_ANGLE;
        }
        return Math.max(MIN_ANGLE, Math.min(MAX_LIMITED_ANGLE, degrees));
    }

    public void bindHost(HingeHostKey host, Direction face, HingePlacement.Attachment attachment, int yRotationDegrees) {
        this.hostSubLevelId = host.hostSubLevelId();
        this.hostPos = host.cell().immutable();
        this.face = face;
        this.attachLx = attachment.lx();
        this.attachLy = attachment.ly();
        this.attachLz = attachment.lz();
        this.yRotationDegrees = HingePlacement.wrapYRotationDegrees(yRotationDegrees);
        this.setChanged();
    }

    public void bindHost(HingeHostKey host, Direction face, HingePlacement.Attachment attachment) {
        this.bindHost(host, face, attachment, 0);
    }

    public void rebindHost(HingeHostKey host, Direction face, HingePlacement.Attachment attachment) {
        this.bindHost(host, face, attachment, this.yRotationDegrees);
    }

    public HingeHostKey hostKey() {
        return new HingeHostKey(this.hostSubLevelId, this.hostPos);
    }

    public BlockPos hostPos() {
        return this.hostPos;
    }

    public Direction face() {
        return this.face;
    }

    public HingePlacement.Attachment attachment() {
        return new HingePlacement.Attachment(this.attachLx, this.attachLy, this.attachLz);
    }

    public int yRotationDegrees() {
        return this.yRotationDegrees;
    }

    public int maxAngleDegrees() {
        return this.maxAngleDegrees;
    }

    public SwingMode swingMode() {
        return this.swingMode;
    }

    public void setSwingSettings(int degrees, SwingMode mode) {
        int sanitized = sanitizeMaxAngle(degrees);
        SwingMode nextMode = mode != null ? mode : SwingMode.BOTH;
        if (this.maxAngleDegrees == sanitized && this.swingMode == nextMode) {
            return;
        }
        this.maxAngleDegrees = sanitized;
        this.swingMode = nextMode;
        this.setChanged();
        if (this.level instanceof ServerLevel serverLevel) {
            BlockState state = this.getBlockState();
            serverLevel.sendBlockUpdated(this.getBlockPos(), state, state, Block.UPDATE_CLIENTS);
            SubLevel sub = Sable.HELPER.getContaining(serverLevel, this.getBlockPos());
            if (sub instanceof ServerSubLevel ssl && !ssl.isRemoved()) {
                this.applyHostLock(ssl);
            }
        }
    }

    public HingeBlock.MountType mountType() {
        return HingePlacement.mountType(this.face, this.attachLx, this.attachLy, this.attachLz);
    }

    public HingeAnchorKey anchorKey() {
        return new HingeAnchorKey(this.hostKey(), this.face, this.attachLx, this.attachLy, this.attachLz);
    }

    public void applyHostLock(ServerSubLevel hingeSub) {
        this.removeWorldLock();
        if (!(this.level instanceof ServerLevel serverLevel) || hingeSub.isRemoved()) {
            return;
        }
        ServerSubLevelContainer container = SubLevelContainer.getContainer(serverLevel);
        if (container == null) {
            return;
        }
        if (serverLevel.getBlockState(this.hostPos).isAir()) {
            scheduleTeardownIfInvalidHost(serverLevel, hingeSub.getUniqueId());
            return;
        }
        ServerSubLevel hostSub = this.resolveHostSubLevel(serverLevel);
        BlockPos hingeCell = hingeSub.getPlot().getCenterBlock();
        if (hostSub != null && hostSub.getUniqueId().equals(hingeSub.getUniqueId())) {
            scheduleTeardownIfInvalidHost(serverLevel, hingeSub.getUniqueId());
            return;
        }

        Vec3 hingeAnchorPlot = HingePlacement.hingeOutwardAnchorPlot(hingeCell, this.mountType());
        Vector3d hingePoint = new Vector3d(hingeAnchorPlot.x, hingeAnchorPlot.y, hingeAnchorPlot.z);
        Quaterniond hingeFrameOrient = new Quaterniond(JOINT_X_TO_HINGE_Y);

        // Center the host joint frame at the midpoint of [minRad, maxRad] so Rapier's symmetric
        // limit [-halfSpan, +halfSpan] stays far away from the ±180° atan2 branch cut (fixing
        // the 180° door snap-back bug).
        boolean hasLimit = this.maxAngleDegrees < UNLIMITED_ANGLE;
        double midRad = 0.0;
        double halfSpan = 0.0;
        if (hasLimit) {
            double rad = Math.toRadians(this.maxAngleDegrees);
            double minRad = switch (this.swingMode) {
                case BOTH -> -rad;
                case DOOR_POSITIVE -> 0.0;
                case DOOR_NEGATIVE -> -rad;
            };
            double maxRad = switch (this.swingMode) {
                case BOTH -> rad;
                case DOOR_POSITIVE -> rad;
                case DOOR_NEGATIVE -> 0.0;
            };
            midRad = (minRad + maxRad) * 0.5;
            halfSpan = Math.min((maxRad - minRad) * 0.5, Math.toRadians(175.0));
        }

        Quaterniond frameShift = midRad != 0.0
                ? new Quaterniond(JOINT_X_TO_HINGE_Y).mul(new Quaterniond().rotateX(midRad))
                : JOINT_X_TO_HINGE_Y;

        if (hostSub == null) {
            HingePlacement.Resolved resolved = HingePoseAlignment.resolvedFrom(this);
            Vec3 worldAnchor = HingePlacement.faceAnchorWorld(serverLevel, resolved);
            Quaterniond worldFrameOrient = HingePoseAlignment.nominalWorldOrientation(serverLevel, this)
                    .mul(frameShift, new Quaterniond());
            this.constraintHandle = container.physicsSystem().getPipeline().addConstraint(
                    null,
                    hingeSub,
                    new GenericConstraintConfiguration(
                            new Vector3d(worldAnchor.x, worldAnchor.y, worldAnchor.z),
                            hingePoint,
                            worldFrameOrient,
                            hingeFrameOrient,
                            HINGE_LOCKED_AXES
                    )
            );
        } else {
            Vec3 hostAnchorPlot = HingePlacement.faceAnchorPlot(
                    this.hostPos, this.face, this.attachLx, this.attachLy, this.attachLz);
            Quaterniond hostFrameOrient = HingePlacement.plotOrientationForFace(this.face, this.yRotationDegrees)
                    .mul(frameShift, new Quaterniond());
            this.constraintHandle = container.physicsSystem().getPipeline().addConstraint(
                    hostSub,
                    hingeSub,
                    new GenericConstraintConfiguration(
                            new Vector3d(hostAnchorPlot.x, hostAnchorPlot.y, hostAnchorPlot.z),
                            hingePoint,
                            hostFrameOrient,
                            hingeFrameOrient,
                            HINGE_LOCKED_AXES
                    )
            );
        }

        this.lastMidRad = midRad;
        this.autoSwingTicksRemaining = 0;

        if (this.constraintHandle != null) {
            this.constraintHandle.setContactsEnabled(false);
            if (hasLimit) {
                this.constraintHandle.setLimit(ConstraintJointAxis.ANGULAR_X, -halfSpan, halfSpan);
            }
        }
    }

    /**
     * Toggles the hinge smoothly between 0° (closed) and its configured max angle.
     * Disabled when maxAngleDegrees is Unlimited (360°) or Locked (0°).
     */
    public boolean toggleAutoSwing(ServerLevel serverLevel, ServerSubLevel hingeSub) {
        if (this.maxAngleDegrees >= UNLIMITED_ANGLE || this.maxAngleDegrees <= MIN_ANGLE) {
            return false;
        }
        if (this.constraintHandle == null || !this.constraintHandle.isValid()) {
            this.applyHostLock(hingeSub);
        }
        if (this.constraintHandle == null || !this.constraintHandle.isValid()) {
            return false;
        }
        double currentRad = this.currentSwingAngleRadians(serverLevel, hingeSub);
        double maxRad = Math.toRadians(this.maxAngleDegrees);
        double openRad = switch (this.swingMode) {
            case BOTH, DOOR_POSITIVE -> maxRad;
            case DOOR_NEGATIVE -> -maxRad;
        };
        double targetRad = Math.abs(currentRad) < maxRad * 0.5 ? openRad : 0.0;
        double targetJointRad = targetRad - this.lastMidRad;
        this.constraintHandle.setMotor(ConstraintJointAxis.ANGULAR_X, targetJointRad, 140.0, 24.0, true, 6000.0);
        ServerSubLevelContainer container = SubLevelContainer.getContainer(serverLevel);
        if (container != null) {
            container.physicsSystem().getPipeline().wakeUp(hingeSub);
        }
        this.autoSwingTargetRad = targetRad;
        this.autoSwingTicksRemaining = 35;
        return true;
    }

    public void cancelAutoSwing(ServerSubLevel hingeSub) {
        if (this.autoSwingTicksRemaining > 0) {
            this.autoSwingTicksRemaining = 0;
            this.applyHostLock(hingeSub);
        }
    }

    public boolean tickAutoSwing(ServerLevel serverLevel, ServerSubLevel hingeSub) {
        if (this.autoSwingTicksRemaining <= 0) {
            return false;
        }
        this.autoSwingTicksRemaining--;
        if (this.constraintHandle == null || !this.constraintHandle.isValid()) {
            this.autoSwingTicksRemaining = 0;
            return false;
        }
        double currentRad = this.currentSwingAngleRadians(serverLevel, hingeSub);
        double err = Math.abs(wrapRadians(currentRad - this.autoSwingTargetRad));
        if (this.autoSwingTicksRemaining <= 0 || (this.autoSwingTicksRemaining <= 25 && err < Math.toRadians(2.0))) {
            this.autoSwingTicksRemaining = 0;
            this.applyHostLock(hingeSub);
            return false;
        }
        ServerSubLevelContainer container = SubLevelContainer.getContainer(serverLevel);
        if (container != null) {
            container.physicsSystem().getPipeline().wakeUp(hingeSub);
        }
        return true;
    }

    private double currentSwingAngleRadians(ServerLevel serverLevel, ServerSubLevel hingeSub) {
        Quaterniond nominal = HingePoseAlignment.nominalWorldOrientation(serverLevel, this);
        Quaterniond current = new Quaterniond(hingeSub.logicalPose().orientation());
        Quaterniond rel = new Quaterniond(nominal).conjugate().mul(current);
        return wrapRadians(2.0 * Math.atan2(rel.y, rel.w));
    }

    private static double wrapRadians(double rad) {
        while (rad > Math.PI) rad -= Math.PI * 2.0;
        while (rad <= -Math.PI) rad += Math.PI * 2.0;
        return rad;
    }

    static void scheduleTeardownIfInvalidHost(ServerLevel level, UUID hingeSubLevelId) {
        level.getServer().execute(() -> {
            if (HingeRemoval.isRemoving(hingeSubLevelId)) {
                return;
            }
            ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
            if (container == null) {
                return;
            }
            SubLevel rawSub = container.getSubLevel(hingeSubLevelId);
            if (!(rawSub instanceof ServerSubLevel hingeSub) || hingeSub.isRemoved()) {
                return;
            }
            BlockEntity rawBe = hingeSub.getPlot().getEmbeddedLevelAccessor().getBlockEntity(BlockPos.ZERO);
            if (!(rawBe instanceof HingeBlockEntity be)) {
                return;
            }
            if (!be.hasInvalidHost(level, hingeSub)) {
                return;
            }
            HingeRemoval.onHostBroken(level, hingeSub);
        });
    }

    boolean hasInvalidHost(ServerLevel level, ServerSubLevel hingeSub) {
        if (level.getBlockState(this.hostPos).isAir()) {
            return true;
        }
        SubLevel containing = Sable.HELPER.getContaining(level, this.hostPos);
        return containing != null && containing.getUniqueId().equals(hingeSub.getUniqueId());
    }

    public void removeWorldLock() {
        if (this.constraintHandle != null) {
            this.constraintHandle.remove();
            this.constraintHandle = null;
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putLong("HostPos", this.hostPos.asLong());
        tag.putString("Face", this.face.getSerializedName());
        tag.putDouble("AttachLx", this.attachLx);
        tag.putDouble("AttachLy", this.attachLy);
        tag.putDouble("AttachLz", this.attachLz);
        tag.putInt("YRotation", this.yRotationDegrees);
        tag.putInt("MaxAngleDegrees", this.maxAngleDegrees);
        tag.putString("SwingMode", this.swingMode.serializedName());
        if (this.hostSubLevelId != null) {
            tag.putUUID("HostSubLevel", this.hostSubLevelId);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.hostPos = BlockPos.of(tag.getLong("HostPos"));
        Direction loadedFace = Direction.byName(tag.getString("Face"));
        this.face = loadedFace != null ? loadedFace : Direction.UP;
        this.attachLx = tag.contains("AttachLx", 6) ? tag.getDouble("AttachLx") : 0.5;
        this.attachLy = tag.contains("AttachLy", 6) ? tag.getDouble("AttachLy") : 0.0;
        this.attachLz = tag.contains("AttachLz", 6) ? tag.getDouble("AttachLz") : 0.5;
        this.yRotationDegrees = tag.contains("YRotation", 3)
                ? HingePlacement.wrapYRotationDegrees(tag.getInt("YRotation")) : 0;
        this.maxAngleDegrees = tag.contains("MaxAngleDegrees", 3)
                ? sanitizeMaxAngle(tag.getInt("MaxAngleDegrees")) : UNLIMITED_ANGLE;
        this.swingMode = tag.contains("SwingMode", 8)
                ? SwingMode.byName(tag.getString("SwingMode")) : SwingMode.BOTH;
        this.hostSubLevelId = tag.hasUUID("HostSubLevel") ? tag.getUUID("HostSubLevel") : null;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return this.saveWithoutMetadata(registries);
    }

    @Override
    public void setRemoved() {
        this.removeWorldLock();
        super.setRemoved();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level == null || this.level.isClientSide() || !(this.level instanceof ServerLevel serverLevel)) {
            return;
        }
        SubLevel sub = Sable.HELPER.getContaining(serverLevel, this.getBlockPos());
        if (sub instanceof ServerSubLevel ssl && !ssl.isRemoved()) {
            this.applyHostLock(ssl);
        }
    }

    @Nullable
    private ServerSubLevel resolveHostSubLevel(ServerLevel serverLevel) {
        if (serverLevel.getBlockState(this.hostPos).isAir()) {
            return null;
        }
        SubLevel containing = Sable.HELPER.getContaining(serverLevel, this.hostPos);
        if (!(containing instanceof ServerSubLevel ssl) || ssl.isRemoved()) {
            return null;
        }
        UUID id = ssl.getUniqueId();
        if (!id.equals(this.hostSubLevelId)) {
            this.hostSubLevelId = id;
            this.setChanged();
        }
        return ssl;
    }
}
