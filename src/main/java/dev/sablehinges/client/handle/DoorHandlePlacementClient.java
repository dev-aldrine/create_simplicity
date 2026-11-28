package dev.sablehinges.client.handle;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablehinges.SableHinges;
import dev.sablehinges.handle.DoorHandlePlacePayload;
import dev.sablehinges.handle.DoorHandlePlacement;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.BlockHitResult;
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

@OnlyIn(Dist.CLIENT)
public final class DoorHandlePlacementClient {
    private static final int VALID_COLOR = 0x9EDDF3;
    private static final int INVALID_COLOR = 0xFF7171;
    private static final int[][] BOX_EDGES = new int[][]{
            {0, 1}, {0, 2}, {1, 3}, {2, 3},
            {4, 5}, {4, 6}, {5, 7}, {6, 7},
            {0, 4}, {1, 5}, {2, 6}, {3, 7}
    };

    private static long lastRejectTick = -1L;
    @Nullable
    private static PreviewBox activePreview;

    private DoorHandlePlacementClient() {
    }

    public static void clearOnLevelUnload() {
        activePreview = null;
    }

    public static void clientTick(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.options.hideGui || mc.screen != null || !holdingHandle(mc)) {
            activePreview = null;
            return;
        }
        BlockHitResult hit = DoorHandlePlacement.findPlacementHit(mc.level, mc.player);
        if (hit == null) {
            activePreview = null;
            return;
        }
        DoorHandlePlacement.Resolved resolved = DoorHandlePlacement.resolve(hit);
        DoorHandlePlacement.PlacementCheck check = DoorHandlePlacement.checkPlacement(mc.level, resolved);
        int color = check == DoorHandlePlacement.PlacementCheck.VALID ? VALID_COLOR : INVALID_COLOR;

        Vec3 centerPlot = DoorHandlePlacement.grabCenterPlot(
                resolved.placePos(), resolved.face(), resolved.slotU(), resolved.slotV(), resolved.depthPixels());
        Vec3 centerWorld = centerPlot;
        Quaterniond orient = new Quaterniond();

        SubLevel sub = Sable.HELPER.getContaining(mc.level, resolved.supportPos());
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

        double hw = DoorHandlePlacement.HALF_WIDTH_BLOCKS;
        double hh = DoorHandlePlacement.HALF_HEIGHT_BLOCKS;
        double hd = DoorHandlePlacement.DEPTH_BLOCKS * 0.5;

        Direction.Axis axis = resolved.face().getAxis();
        double hx = axis == Direction.Axis.X ? hd : hw;
        double hy = axis == Direction.Axis.Y ? hd : hh;
        double hz = axis == Direction.Axis.Z ? hd : (axis == Direction.Axis.X ? hw : hh);

        activePreview = new PreviewBox(centerWorld, vx, vy, vz, hx, hy, hz, color);
    }

    public static void renderPreview(Minecraft mc, PoseStack poseStack, Camera camera) {
        PreviewBox preview = activePreview;
        if (preview == null || mc.player == null || mc.level == null || mc.options.hideGui) {
            return;
        }
        Vec3[] corners = new Vec3[8];
        for (int sx = 0; sx < 2; ++sx) {
            for (int sy = 0; sy < 2; ++sy) {
                for (int sz = 0; sz < 2; ++sz) {
                    double fx = sx == 0 ? -1.0 : 1.0;
                    double fy = sy == 0 ? -1.0 : 1.0;
                    double fz = sz == 0 ? -1.0 : 1.0;
                    int idx = sx | (sy << 1) | (sz << 2);
                    corners[idx] = preview.center()
                            .add(preview.axX().scale(fx * preview.hx()))
                            .add(preview.axY().scale(fy * preview.hy()))
                            .add(preview.axZ().scale(fz * preview.hz()));
                }
            }
        }
        Vec3 camPos = camera.getPosition();
        float r = ((preview.color() >> 16) & 0xFF) / 255.0f;
        float g = ((preview.color() >> 8) & 0xFF) / 255.0f;
        float b = (preview.color() & 0xFF) / 255.0f;

        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer consumer = buffers.getBuffer(RenderType.lines());
        PoseStack.Pose pose = poseStack.last();

        for (int[] edge : BOX_EDGES) {
            Vec3 p0 = corners[edge[0]];
            Vec3 p1 = corners[edge[1]];
            Vec3 dir = p1.subtract(p0);
            double len = dir.length();
            float nx = len > 1.0E-6 ? (float) (dir.x / len) : 0.0f;
            float ny = len > 1.0E-6 ? (float) (dir.y / len) : 1.0f;
            float nz = len > 1.0E-6 ? (float) (dir.z / len) : 0.0f;
            consumer.addVertex(pose, (float) p0.x, (float) p0.y, (float) p0.z)
                    .setColor(r, g, b, 0.9f)
                    .setNormal(pose, nx, ny, nz);
            consumer.addVertex(pose, (float) p1.x, (float) p1.y, (float) p1.z)
                    .setColor(r, g, b, 0.9f)
                    .setNormal(pose, nx, ny, nz);
        }

        buffers.endBatch(RenderType.lines());
        poseStack.popPose();
    }

    public static void onUseItemKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        if (!mc.player.getItemInHand(event.getHand()).is(SableHinges.DOOR_HANDLE.get())) {
            return;
        }
        BlockHitResult hit = DoorHandlePlacement.findPlacementHit(mc.level, mc.player);
        if (hit == null) {
            return;
        }
        DoorHandlePlacement.Resolved resolved = DoorHandlePlacement.resolve(hit);
        DoorHandlePlacement.PlacementCheck check = DoorHandlePlacement.checkPlacement(mc.level, resolved);
        if (check != DoorHandlePlacement.PlacementCheck.VALID) {
            reject(mc, check);
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }
        sendPlace(mc, resolved, event.getHand());
        event.setCanceled(true);
        event.setSwingHand(true);
    }

    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide()) {
            return;
        }
        if (!event.getItemStack().is(SableHinges.DOOR_HANDLE.get())) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        BlockHitResult hit = DoorHandlePlacement.findPlacementHit(mc.level, mc.player);
        if (hit == null) {
            return;
        }
        DoorHandlePlacement.Resolved resolved = DoorHandlePlacement.resolve(hit);
        DoorHandlePlacement.PlacementCheck check = DoorHandlePlacement.checkPlacement(mc.level, resolved);
        event.setCanceled(true);
        if (check != DoorHandlePlacement.PlacementCheck.VALID) {
            reject(mc, check);
            event.setCancellationResult(InteractionResult.FAIL);
            return;
        }
        sendPlace(mc, resolved, event.getHand());
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    private static void sendPlace(Minecraft mc, DoorHandlePlacement.Resolved resolved, InteractionHand hand) {
        PacketDistributor.sendToServer(new DoorHandlePlacePayload(
                resolved.supportPos(), resolved.face(), resolved.slotU(), resolved.slotV(), resolved.depthPixels(), hand));
        RandomSource rand = mc.level.getRandom();
        Vec3 pos = mc.player.getEyePosition();
        mc.getSoundManager().play(new SimpleSoundInstance(
                SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 0.6f, 1.1f + (rand.nextFloat() - 0.5f) * 0.1f,
                rand, pos.x, pos.y, pos.z));
    }

    private static void reject(Minecraft mc, DoorHandlePlacement.PlacementCheck check) {
        long tick = mc.level.getGameTime();
        if (tick != lastRejectTick) {
            lastRejectTick = tick;
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS.value(), 0.7f, 0.5f));
            String key = check == DoorHandlePlacement.PlacementCheck.NOT_ON_HINGE_SUBLEVEL
                    ? "sablehinges.door_handle.hinge_only"
                    : "sablehinges.door_handle.no_room";
            mc.player.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.RED), true);
        }
    }

    private static boolean holdingHandle(Minecraft mc) {
        Item item = SableHinges.DOOR_HANDLE.get();
        return mc.player.getMainHandItem().is(item) || mc.player.getOffhandItem().is(item);
    }

    private record PreviewBox(Vec3 center, Vec3 axX, Vec3 axY, Vec3 axZ, double hx, double hy, double hz, int color) {
    }
}

