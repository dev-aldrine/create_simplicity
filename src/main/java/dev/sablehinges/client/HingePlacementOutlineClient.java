package dev.sablehinges.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.sablehinges.SableHinges;
import dev.sablehinges.hinge.HingePlacePayload;
import dev.sablehinges.hinge.HingePlacement;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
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

@OnlyIn(Dist.CLIENT)
public final class HingePlacementOutlineClient {
    private static final int OUTLINE_COLOR = 0x9EDDF3;
    private static final int UNSUPPORTED_OUTLINE_COLOR = 0xFF7171;
    private static final float HINGE_PLACE_SOUND_VOLUME = 0.5f;
    private static final float HINGE_SOUND_PITCH_SPREAD = 0.1f;

    private static final int[][] BOX_EDGES = new int[][]{
            {0, 1}, {0, 2}, {1, 3}, {2, 3},
            {4, 5}, {4, 6}, {5, 7}, {6, 7},
            {0, 4}, {1, 5}, {2, 6}, {3, 7}
    };

    private static long lastInsufficientSupportTick = -1L;

    @Nullable
    private static HingePlacement.PreviewOutline activeOutline;
    private static int activeOutlineColor = OUTLINE_COLOR;

    private HingePlacementOutlineClient() {
    }

    static int displayPreviewYRotationDegrees(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            return 0;
        }
        BlockHitResult bhr = HingePlacement.findPlacementHit(mc.level, mc.player);
        if (bhr == null) {
            return 0;
        }
        return HingePlacement.yRotationFromPlayer(mc.level, bhr, mc.player);
    }

    public static void clearOnLevelUnload() {
        activeOutline = null;
    }

    public static void clientTick(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.options.hideGui || !holdingHinge(mc)) {
            activeOutline = null;
            return;
        }
        BlockHitResult bhr = HingePlacement.findPlacementHit(mc.level, mc.player);
        if (bhr == null) {
            activeOutline = null;
            return;
        }
        if (HingePlacement.looksAtExistingHinge(mc.level, mc.player)) {
            activeOutline = null;
            return;
        }
        if (HingePlacement.crosshairTargetsExistingHinge(mc.level, bhr, mc.player)) {
            activeOutline = null;
            return;
        }
        int yRotation = HingePlacement.yRotationFromPlayer(mc.level, bhr, mc.player);
        HingePlacement.Resolved placement = HingePlacement.resolve(bhr).withYRotation(yRotation);
        boolean supported = HingePlacement.isValidPlacement(mc.level, placement);
        activeOutlineColor = supported ? OUTLINE_COLOR : UNSUPPORTED_OUTLINE_COLOR;
        activeOutline = HingePlacement.previewOutlineWorld(mc.level, placement);
    }

    public static void renderPreview(Minecraft mc, PoseStack poseStack, Camera camera) {
        HingePlacement.PreviewOutline outline = activeOutline;
        if (outline == null || mc.player == null || mc.level == null || mc.options.hideGui) {
            return;
        }
        Vec3[] corners = computeCorners(outline);
        if (corners == null) {
            return;
        }
        Vec3 camPos = camera.getPosition();
        float r = ((activeOutlineColor >> 16) & 0xFF) / 255.0f;
        float g = ((activeOutlineColor >> 8) & 0xFF) / 255.0f;
        float b = (activeOutlineColor & 0xFF) / 255.0f;
        float a = 0.9f;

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
                    .setColor(r, g, b, a)
                    .setNormal(pose, nx, ny, nz);
            consumer.addVertex(pose, (float) p1.x, (float) p1.y, (float) p1.z)
                    .setColor(r, g, b, a)
                    .setNormal(pose, nx, ny, nz);
        }

        buffers.endBatch(RenderType.lines());
        poseStack.popPose();
    }

    @Nullable
    private static Vec3[] computeCorners(HingePlacement.PreviewOutline outline) {
        Vec3 axisRight = outline.axisRight();
        Vec3 axisUp = outline.axisUp();
        Vec3 axisForward = outline.axisForward();
        if (axisRight.lengthSqr() < 1.0E-14 || axisUp.lengthSqr() < 1.0E-14 || axisForward.lengthSqr() < 1.0E-14) {
            return null;
        }
        Vec3 center = outline.center();
        Vec3[] corners = new Vec3[8];
        for (int sx = 0; sx < 2; ++sx) {
            for (int sy = 0; sy < 2; ++sy) {
                for (int sz = 0; sz < 2; ++sz) {
                    double fx = sx == 0 ? -1.0 : 1.0;
                    double fy = sy == 0 ? -1.0 : 1.0;
                    double fz = sz == 0 ? -1.0 : 1.0;
                    int idx = sx | (sy << 1) | (sz << 2);
                    corners[idx] = center
                            .add(axisRight.scale(fx * outline.halfRight()))
                            .add(axisUp.scale(fy * outline.halfUp()))
                            .add(axisForward.scale(fz * outline.halfForward()));
                }
            }
        }
        return corners;
    }

    public static void onUseItemKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        if (!mc.player.getItemInHand(event.getHand()).is(SableHinges.HINGE.get())) {
            return;
        }
        if (HingePlacement.looksAtExistingHinge(mc.level, mc.player)) {
            return;
        }
        HingePlacePayload payload = buildPayload(mc, event.getHand());
        if (payload == null) {
            return;
        }
        if (payload == HingePlacePayload.INVALID) {
            rejectInvalid(mc);
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }
        PacketDistributor.sendToServer(payload);
        playPlaceSound(mc, payload);
        event.setCanceled(true);
        event.setSwingHand(true);
    }

    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide()) {
            return;
        }
        if (!event.getItemStack().is(SableHinges.HINGE.get())) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }
        if (HingePlacement.looksAtExistingHinge(mc.level, mc.player)) {
            return;
        }
        HingePlacePayload payload = buildPayload(mc, event.getHand());
        if (payload == null) {
            return;
        }
        event.setCanceled(true);
        if (payload == HingePlacePayload.INVALID) {
            rejectInvalid(mc);
            event.setCancellationResult(InteractionResult.FAIL);
            return;
        }
        PacketDistributor.sendToServer(payload);
        playPlaceSound(mc, payload);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    @Nullable
    private static HingePlacePayload buildPayload(Minecraft mc, InteractionHand hand) {
        if (HingePlacement.looksAtExistingHinge(mc.level, mc.player)) {
            return null;
        }
        BlockHitResult bhr = HingePlacement.findPlacementHit(mc.level, mc.player);
        if (bhr == null) {
            return null;
        }
        int yRotation = HingePlacement.yRotationFromPlayer(mc.level, bhr, mc.player);
        HingePlacement.Resolved placement = HingePlacement.resolve(bhr).withYRotation(yRotation);
        if (!HingePlacement.isValidPlacement(mc.level, placement)) {
            return HingePlacePayload.INVALID;
        }
        return new HingePlacePayload(
                placement.host(),
                placement.face(),
                bhr.getLocation(),
                placement.yRotationDegrees(),
                hand
        );
    }

    private static void playPlaceSound(Minecraft mc, HingePlacePayload payload) {
        if (mc.level == null) {
            return;
        }
        BlockHitResult hit = new BlockHitResult(payload.hitLocation(), payload.face(), payload.host(), false);
        HingePlacement.Resolved placement = HingePlacement.resolve(hit).withYRotation(payload.yRotationDegrees());
        Vec3 pos = HingePlacement.faceAnchorWorld(mc.level, placement);
        RandomSource random = mc.level.getRandom();
        float pitch = 1.0f + (random.nextFloat() - random.nextFloat()) * HINGE_SOUND_PITCH_SPREAD;
        mc.getSoundManager().play(new SimpleSoundInstance(
                SoundEvents.NETHERITE_BLOCK_PLACE, SoundSource.BLOCKS,
                HINGE_PLACE_SOUND_VOLUME, pitch, random, pos.x, pos.y, pos.z));
    }

    private static void rejectInvalid(Minecraft mc) {
        long tick = mc.level.getGameTime();
        if (tick != lastInsufficientSupportTick) {
            lastInsufficientSupportTick = tick;
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS.value(), 0.7f, 0.5f));
            mc.player.displayClientMessage(
                    Component.translatable("sablehinges.hinge.insufficient_support").withStyle(ChatFormatting.RED),
                    true
            );
        }
    }

    private static boolean holdingHinge(Minecraft mc) {
        Item hinge = SableHinges.HINGE.get();
        return mc.player.getMainHandItem().is(hinge) || mc.player.getOffhandItem().is(hinge);
    }
}
