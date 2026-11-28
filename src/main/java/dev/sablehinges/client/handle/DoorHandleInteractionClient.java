package dev.sablehinges.client.handle;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablehinges.SableHinges;
import dev.sablehinges.SableHingesBlocks;
import dev.sablehinges.handle.DoorHandleBlock;
import dev.sablehinges.handle.DoorHandleBlockEntity;
import dev.sablehinges.handle.DoorHandleInteractPayload;
import dev.sablehinges.handle.DoorHandlePlacement;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/**
 * Handles Door Handle right-click interactions (no Shift required) and cursor highlight:
 * - Tap Right-Click (< 200ms): Auto-toggle hinge between 0° and maxAngle (disabled when Unlimited).
 * - Hold Right-Click (>= 200ms): Grab and pull/push the hinged door toward crosshair.
 */
@OnlyIn(Dist.CLIENT)
public final class DoorHandleInteractionClient {
    private static final long HOLD_THRESHOLD_MS = 200L;
    private static final int[][] BOX_EDGES = new int[][]{
            {0, 1}, {0, 2}, {1, 3}, {2, 3},
            {4, 5}, {4, 6}, {5, 7}, {6, 7},
            {0, 4}, {1, 5}, {2, 6}, {3, 7}
    };

    @Nullable
    private static BlockPos hoveredHandlePos;
    @Nullable
    private static BlockPos activeHandlePos;
    private static long pressStartedMs = -1L;
    private static boolean dragging;
    private static float desiredRange = 2.5f;

    private DoorHandleInteractionClient() {
    }

    public static void clearOnLevelUnload() {
        hoveredHandlePos = null;
        activeHandlePos = null;
        pressStartedMs = -1L;
        dragging = false;
    }

    public static void onUseItemKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) {
            return;
        }
        ItemStack held = mc.player.getMainHandItem();
        if (held.is(SableHinges.DOOR_HANDLE.get()) || held.is(SableHinges.HINGE.get())) {
            return;
        }
        if (activeHandlePos != null) {
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }
        BlockPos targeted = DoorHandlePlacement.findTargetedHandle(mc.level, mc.player);
        if (targeted == null) {
            return;
        }
        beginPress(mc, targeted);
        event.setCanceled(true);
        event.setSwingHand(true);
    }

    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        ItemStack held = event.getItemStack();
        if (held.is(SableHinges.DOOR_HANDLE.get()) || held.is(SableHinges.HINGE.get())) {
            return;
        }
        if (activeHandlePos != null || hoveredHandlePos != null
                || event.getLevel().getBlockState(event.getPos()).is(SableHingesBlocks.DOOR_HANDLE.get())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (!dragging || activeHandlePos == null) {
            return;
        }
        double delta = event.getScrollDeltaY();
        if (Math.abs(delta) > 1.0E-4) {
            desiredRange = Mth.clamp(desiredRange + (float) delta * 0.25f, 1.5f, 3.5f);
            event.setCanceled(true);
        }
    }

    public static void clientTick(Minecraft mc) {
        if (mc.player != null && mc.level != null && !mc.options.hideGui && mc.screen == null) {
            ItemStack held = mc.player.getMainHandItem();
            if (!held.is(SableHinges.DOOR_HANDLE.get()) && !held.is(SableHinges.HINGE.get())) {
                hoveredHandlePos = DoorHandlePlacement.findTargetedHandle(mc.level, mc.player);
            } else {
                hoveredHandlePos = null;
            }
        } else {
            hoveredHandlePos = null;
        }

        if (activeHandlePos == null) {
            return;
        }
        if (mc.player == null || mc.level == null || mc.screen != null || mc.player.isDeadOrDying() || mc.player.isSpectator()) {
            cancelActive();
            return;
        }
        boolean useDown = mc.options.keyUse.isDown();
        if (!useDown) {
            if (!dragging) {
                PacketDistributor.sendToServer(new DoorHandleInteractPayload(
                        DoorHandleInteractPayload.Action.TOGGLE.ordinal(),
                        activeHandlePos,
                        0.0f
                ));
            } else {
                PacketDistributor.sendToServer(new DoorHandleInteractPayload(
                        DoorHandleInteractPayload.Action.STOP_DRAG.ordinal(),
                        activeHandlePos,
                        0.0f
                ));
            }
            activeHandlePos = null;
            pressStartedMs = -1L;
            dragging = false;
            return;
        }

        if (!dragging && System.currentTimeMillis() - pressStartedMs >= HOLD_THRESHOLD_MS) {
            dragging = true;
        }
        if (dragging) {
            if (!mc.gameRenderer.getMainCamera().isDetached()) {
                mc.player.swingTime = 0;
                mc.player.swinging = true;
                mc.player.swingingArm = InteractionHand.MAIN_HAND;
            }
            PacketDistributor.sendToServer(new DoorHandleInteractPayload(
                    DoorHandleInteractPayload.Action.DRAG.ordinal(),
                    activeHandlePos,
                    desiredRange
            ));
        }
    }

    public static void renderHighlight(Minecraft mc, PoseStack poseStack, Camera camera) {
        BlockPos pos = activeHandlePos != null ? activeHandlePos : hoveredHandlePos;
        if (pos == null || mc.level == null || mc.player == null || mc.options.hideGui) {
            return;
        }
        BlockState state = mc.level.getBlockState(pos);
        if (!state.is(SableHingesBlocks.DOOR_HANDLE.get())) {
            return;
        }
        Direction facing = state.getValue(DoorHandleBlock.FACING);
        int su = DoorHandlePlacement.DEFAULT_SLOT;
        int sv = DoorHandlePlacement.DEFAULT_SLOT;
        int depth = 0;
        if (mc.level.getBlockEntity(pos) instanceof DoorHandleBlockEntity handleBe) {
            su = handleBe.slotU();
            sv = handleBe.slotV();
            depth = handleBe.depthPixels();
        }
        Vec3 centerPlot = DoorHandlePlacement.grabCenterPlot(pos, facing, su, sv, depth);
        Vec3 centerWorld = centerPlot;
        Quaterniond orient = new Quaterniond();
        SubLevel sub = Sable.HELPER.getContaining(mc.level, pos);
        if (sub instanceof ClientSubLevel clientSub && !clientSub.isRemoved()) {
            centerWorld = clientSub.renderPose().transformPosition(centerPlot);
            orient.set(clientSub.renderPose().orientation());
        } else if (sub != null && !sub.isRemoved()) {
            centerWorld = sub.logicalPose().transformPosition(centerPlot);
            orient.set(sub.logicalPose().orientation());
        }

        Matrix3d basis = new Matrix3d().set(orient);
        Vector3d axX = basis.getColumn(0, new Vector3d());
        Vector3d axY = basis.getColumn(1, new Vector3d());
        Vector3d axZ = basis.getColumn(2, new Vector3d());
        Vec3 vx = new Vec3(axX.x, axX.y, axX.z);
        Vec3 vy = new Vec3(axY.x, axY.y, axY.z);
        Vec3 vz = new Vec3(axZ.x, axZ.y, axZ.z);

        double pad = 0.008;
        double hw = DoorHandlePlacement.HALF_WIDTH_BLOCKS + pad;
        double hh = DoorHandlePlacement.HALF_HEIGHT_BLOCKS + pad;
        double hd = DoorHandlePlacement.DEPTH_BLOCKS * 0.5 + pad;
        Direction.Axis axis = facing.getAxis();
        double hx = axis == Direction.Axis.X ? hd : hw;
        double hy = axis == Direction.Axis.Y ? hd : hh;
        double hz = axis == Direction.Axis.Z ? hd : (axis == Direction.Axis.X ? hw : hh);

        Vec3[] corners = new Vec3[8];
        for (int sx = 0; sx < 2; ++sx) {
            for (int sy = 0; sy < 2; ++sy) {
                for (int sz = 0; sz < 2; ++sz) {
                    double fx = sx == 0 ? -1.0 : 1.0;
                    double fy = sy == 0 ? -1.0 : 1.0;
                    double fz = sz == 0 ? -1.0 : 1.0;
                    int idx = sx | (sy << 1) | (sz << 2);
                    corners[idx] = centerWorld
                            .add(vx.scale(fx * hx))
                            .add(vy.scale(fy * hy))
                            .add(vz.scale(fz * hz));
                }
            }
        }

        Vec3 camPos = camera.getPosition();
        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(RenderType.lines());
        PoseStack.Pose pose = poseStack.last();

        float r = dragging ? 0.45f : 0.99f;
        float g = dragging ? 1.00f : 0.85f;
        float b = dragging ? 0.55f : 0.45f;
        for (int[] edge : BOX_EDGES) {
            Vec3 p0 = corners[edge[0]];
            Vec3 p1 = corners[edge[1]];
            Vec3 dir = p1.subtract(p0);
            double len = dir.length();
            float nx = len > 1.0E-6 ? (float) (dir.x / len) : 0.0f;
            float ny = len > 1.0E-6 ? (float) (dir.y / len) : 0.0f;
            float nz = len > 1.0E-6 ? (float) (dir.z / len) : 0.0f;
            consumer.addVertex(pose, (float) p0.x, (float) p0.y, (float) p0.z)
                    .setColor(r, g, b, 0.95f)
                    .setNormal(pose, nx, ny, nz);
            consumer.addVertex(pose, (float) p1.x, (float) p1.y, (float) p1.z)
                    .setColor(r, g, b, 0.95f)
                    .setNormal(pose, nx, ny, nz);
        }
        buffers.endBatch(RenderType.lines());
        poseStack.popPose();
    }

    private static void beginPress(Minecraft mc, BlockPos handlePos) {
        activeHandlePos = handlePos;
        pressStartedMs = System.currentTimeMillis();
        dragging = false;

        Vec3 grabWorld = Vec3.atCenterOf(handlePos);
        if (mc.level.getBlockEntity(handlePos) instanceof DoorHandleBlockEntity handleBe) {
            Vec3 grabPlot = handleBe.getGrabCenterPlot();
            SubLevel sub = Sable.HELPER.getContaining(mc.level, handlePos);
            if (sub instanceof ClientSubLevel clientSub && !clientSub.isRemoved()) {
                grabWorld = clientSub.renderPose().transformPosition(grabPlot);
            } else if (sub != null && !sub.isRemoved()) {
                grabWorld = sub.logicalPose().transformPosition(grabPlot);
            } else {
                grabWorld = grabPlot;
            }
        }
        float dist = (float) mc.player.getEyePosition().distanceTo(grabWorld);
        desiredRange = Mth.clamp(dist, 1.5f, 3.5f);
    }

    private static void cancelActive() {
        if (dragging && activeHandlePos != null) {
            PacketDistributor.sendToServer(new DoorHandleInteractPayload(
                    DoorHandleInteractPayload.Action.STOP_DRAG.ordinal(),
                    activeHandlePos,
                    0.0f
            ));
        }
        activeHandlePos = null;
        pressStartedMs = -1L;
        dragging = false;
    }
}
