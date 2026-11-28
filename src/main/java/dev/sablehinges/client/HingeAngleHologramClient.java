package dev.sablehinges.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablehinges.SableHingesBlocks;
import dev.sablehinges.hinge.HingeBlock;
import dev.sablehinges.hinge.HingeBlockEntity;
import dev.sablehinges.hinge.HingeMaxAnglePayload;
import dev.sablehinges.hinge.HingePlacement;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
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
 * Create-style hologram UI when looking at a Hinge with an empty hand.
 * - Scroll wheel adjusts max rotation angle (0°..180° or 360° Unlimited).
 * - Right-click cycles swing mode: Both Sides (±) -> Door (+) -> Door (-).
 */
@OnlyIn(Dist.CLIENT)
public final class HingeAngleHologramClient {
    private static final int STEP_DEFAULT = 15;
    private static final int STEP_SHIFT = 45;
    private static final int STEP_CTRL = 5;

    private static final int[][] BOX_EDGES = new int[][]{
            {0, 1}, {0, 2}, {1, 3}, {2, 3},
            {4, 5}, {4, 6}, {5, 7}, {6, 7},
            {0, 4}, {1, 5}, {2, 6}, {3, 7}
    };

    @Nullable
    private static TargetHinge currentTarget;

    private HingeAngleHologramClient() {
    }

    public static void clearOnLevelUnload() {
        currentTarget = null;
    }

    public static void clientTick(Minecraft mc) {
        currentTarget = findHoveredHinge(mc);
    }

    @Nullable
    private static TargetHinge findHoveredHinge(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.options.hideGui || mc.screen != null || mc.gameMode == null) {
            return null;
        }
        if (mc.gameMode.getPlayerMode() == GameType.SPECTATOR) {
            return null;
        }
        if (!mc.player.getMainHandItem().isEmpty()) {
            return null;
        }

        double reach = mc.player.blockInteractionRange();
        Vec3 from = mc.player.getEyePosition(1.0f);
        Vec3 to = from.add(mc.player.getViewVector(1.0f).scale(reach));
        BlockHitResult hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        BlockPos hitPos = hit.getBlockPos();
        if (!mc.level.getBlockState(hitPos).is(SableHingesBlocks.HINGE.get())) {
            return null;
        }
        SubLevel sub = Sable.HELPER.getContaining(mc.level, hitPos);
        if (!(sub instanceof ClientSubLevel clientSub) || clientSub.isRemoved()) {
            return null;
        }
        BlockEntity rawBe = clientSub.getPlot().getEmbeddedLevelAccessor().getBlockEntity(BlockPos.ZERO);
        if (!(rawBe instanceof HingeBlockEntity be)) {
            return null;
        }
        return new TargetHinge(clientSub, be);
    }

    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        TargetHinge target = currentTarget;
        if (target == null) {
            return;
        }
        double delta = event.getScrollDeltaY();
        if (Math.abs(delta) < 1.0E-4) {
            return;
        }
        int dir = delta > 0 ? 1 : -1;
        int step = Screen.hasShiftDown() ? STEP_SHIFT : (Screen.hasControlDown() ? STEP_CTRL : STEP_DEFAULT);
        int current = target.be().maxAngleDegrees();
        HingeBlockEntity.SwingMode mode = target.be().swingMode();
        int next = stepAngle(current, dir, step);
        if (next != current) {
            target.be().setSwingSettings(next, mode);
            PacketDistributor.sendToServer(new HingeMaxAnglePayload(target.sub().getUniqueId(), next, mode.ordinal()));
            float pitch = next == HingeBlockEntity.UNLIMITED_ANGLE
                    ? 1.45f
                    : 0.75f + (next / (float) HingeBlockEntity.MAX_LIMITED_ANGLE) * 0.55f;
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.35f));
        }
        event.setCanceled(true);
    }

    public static void onUseItemKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        TargetHinge target = currentTarget;
        if (target == null) {
            return;
        }
        cycleSwingMode(target);
        event.setCanceled(true);
        event.setSwingHand(true);
    }

    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        TargetHinge target = currentTarget;
        if (target == null) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    private static void cycleSwingMode(TargetHinge target) {
        HingeBlockEntity be = target.be();
        HingeBlockEntity.SwingMode nextMode = be.swingMode().next();
        int angle = be.maxAngleDegrees();
        // When switching into a Door mode from Unlimited (360°), default to a practical 90° door swing
        if (angle == HingeBlockEntity.UNLIMITED_ANGLE && nextMode != HingeBlockEntity.SwingMode.BOTH) {
            angle = 90;
        }
        be.setSwingSettings(angle, nextMode);
        PacketDistributor.sendToServer(new HingeMaxAnglePayload(target.sub().getUniqueId(), angle, nextMode.ordinal()));
        float pitch = switch (nextMode) {
            case BOTH -> 1.0f;
            case DOOR_POSITIVE -> 1.2f;
            case DOOR_NEGATIVE -> 0.85f;
        };
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.LEVER_CLICK, pitch, 0.5f));
    }

    private static int stepAngle(int current, int dir, int step) {
        if (current == HingeBlockEntity.UNLIMITED_ANGLE) {
            if (dir < 0) {
                return HingeBlockEntity.MAX_LIMITED_ANGLE;
            }
            return HingeBlockEntity.UNLIMITED_ANGLE;
        }
        int candidate = current + dir * step;
        if (candidate > HingeBlockEntity.MAX_LIMITED_ANGLE) {
            return HingeBlockEntity.UNLIMITED_ANGLE;
        }
        if (candidate < HingeBlockEntity.MIN_ANGLE) {
            return HingeBlockEntity.MIN_ANGLE;
        }
        if (step > 1 && candidate % step != 0) {
            candidate = Math.round((float) candidate / step) * step;
            candidate = Math.max(HingeBlockEntity.MIN_ANGLE, Math.min(HingeBlockEntity.MAX_LIMITED_ANGLE, candidate));
        }
        return candidate;
    }

    public static void renderWorldHologram(Minecraft mc, PoseStack poseStack, Camera camera) {
        TargetHinge target = currentTarget;
        if (target == null || mc.level == null || mc.player == null || mc.options.hideGui) {
            return;
        }
        ClientSubLevel sub = target.sub();
        if (sub.isRemoved()) {
            return;
        }
        HingeBlockEntity be = target.be();
        HingePlacement.Resolved resolved = new HingePlacement.Resolved(
                be.hostPos(), be.face(), be.attachment().lx(), be.attachment().ly(), be.attachment().lz(), be.yRotationDegrees()
        );

        Vec3 center = HingePlacement.faceAnchorWorld(mc.level, resolved);
        Quaterniond nominalOrient = HingePlacement.worldOrientation(mc.level, resolved);
        Matrix3d basis = new Matrix3d().set(nominalOrient);
        Vector3d axR = basis.getColumn(0, new Vector3d());
        Vector3d axU = basis.getColumn(1, new Vector3d());
        Vector3d axF = basis.getColumn(2, new Vector3d());

        Vec3 right = new Vec3(axR.x, axR.y, axR.z).normalize();
        Vec3 up = new Vec3(axU.x, axU.y, axU.z).normalize();
        Vec3 forward = new Vec3(axF.x, axF.y, axF.z).normalize();

        // 0° centerline runs straight along the attached block's +X edge (right).
        // Rapier ANGULAR_X positive limit sweeps from +X (right) toward right × up = +Z (forward),
        // filling the interior 90° corner of the block on all 4 corners.
        Vec3 baseDir = right;
        Vec3 perpDir = baseDir.cross(up).normalize();

        Vec3 camPos = camera.getPosition();
        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);

        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        PoseStack.Pose pose = poseStack.last();

        // 1. Hologram selection box hovering around the hinge
        double pad = 0.015;
        double h = HingeBlock.HALF_PLANE_BLOCKS + pad;
        double hd = HingeBlock.DEPTH_BLOCKS * 0.5 + pad;
        drawOrientedBox(lines, pose, center, right, up, forward, h, hd, h, 0.99f, 0.85f, 0.45f, 0.95f);

        // 2. Swing-range hologram arc floating slightly above the hinge pin
        int maxAngle = be.maxAngleDegrees();
        HingeBlockEntity.SwingMode mode = be.swingMode();
        Vec3 arcCenter = center.add(up.scale(0.11));
        double radius = 0.36;

        if (maxAngle == HingeBlockEntity.MIN_ANGLE) {
            drawLine(lines, pose, arcCenter.add(right.scale(-0.14)), arcCenter.add(right.scale(0.14)), 1.0f, 0.42f, 0.42f, 0.95f);
            drawLine(lines, pose, arcCenter.add(forward.scale(-0.14)), arcCenter.add(forward.scale(0.14)), 1.0f, 0.42f, 0.42f, 0.95f);
        } else {
            boolean unlimited = maxAngle >= HingeBlockEntity.UNLIMITED_ANGLE;
            double startDeg;
            double endDeg;
            if (unlimited) {
                startDeg = -180.0;
                endDeg = 180.0;
            } else {
                startDeg = switch (mode) {
                    case BOTH -> -maxAngle;
                    case DOOR_POSITIVE -> -maxAngle;
                    case DOOR_NEGATIVE -> 0.0;
                };
                endDeg = switch (mode) {
                    case BOTH -> maxAngle;
                    case DOOR_POSITIVE -> 0.0;
                    case DOOR_NEGATIVE -> maxAngle;
                };
            }

            double spanDeg = Math.abs(endDeg - startDeg);
            int segments = Math.max(8, (int) Math.ceil(spanDeg / 8.0));
            double startRad = Math.toRadians(startDeg);
            double endRad = Math.toRadians(endDeg);

            float ar = unlimited ? 0.50f : 0.62f;
            float ag = unlimited ? 0.92f : 0.87f;
            float ab = unlimited ? 1.00f : 0.95f;

            Vec3 prev = null;
            for (int i = 0; i <= segments; ++i) {
                double t = (double) i / segments;
                double ang = startRad + (endRad - startRad) * t;
                Vec3 dir = baseDir.scale(Math.cos(ang)).add(perpDir.scale(Math.sin(ang)));
                Vec3 pt = arcCenter.add(dir.scale(radius));
                if (prev != null) {
                    drawLine(lines, pose, prev, pt, ar, ag, ab, 0.92f);
                }
                prev = pt;
            }

            // 0° closed-position reference tick pointing into the attached block
            drawLine(lines, pose, arcCenter, arcCenter.add(baseDir.scale(radius * 0.85)), 1.0f, 1.0f, 1.0f, 0.75f);

            if (!unlimited) {
                Vec3 dirMin = baseDir.scale(Math.cos(startRad)).add(perpDir.scale(Math.sin(startRad)));
                Vec3 dirMax = baseDir.scale(Math.cos(endRad)).add(perpDir.scale(Math.sin(endRad)));
                drawLine(lines, pose, arcCenter, arcCenter.add(dirMin.scale(radius)), 0.99f, 0.85f, 0.45f, 0.95f);
                drawLine(lines, pose, arcCenter, arcCenter.add(dirMax.scale(radius)), 0.99f, 0.85f, 0.45f, 0.95f);
            }
        }

        // 3. Live needle showing current rotated direction of the attached block's +X edge
        Vector3d liveLocalEdge = new Vector3d(1.0, 0.0, 0.0);
        sub.renderPose().orientation().transform(liveLocalEdge);
        Vec3 liveDir = new Vec3(liveLocalEdge.x, liveLocalEdge.y, liveLocalEdge.z);
        liveDir = liveDir.subtract(up.scale(liveDir.dot(up)));
        if (liveDir.lengthSqr() > 1.0E-6) {
            liveDir = liveDir.normalize();
            drawLine(lines, pose, arcCenter, arcCenter.add(liveDir.scale(radius * 1.08)), 0.45f, 1.0f, 0.55f, 0.95f);
        }

        buffers.endBatch(RenderType.lines());
        poseStack.popPose();
    }

    public static void renderHud(Minecraft mc, GuiGraphics guiGraphics) {
        TargetHinge target = currentTarget;
        if (target == null || mc.player == null || mc.options.hideGui || mc.screen != null) {
            return;
        }
        int maxAngle = target.be().maxAngleDegrees();
        HingeBlockEntity.SwingMode mode = target.be().swingMode();

        Component title = Component.translatable("sablehinges.hinge.hologram.title");
        Component modeLine = Component.translatable("sablehinges.hinge.hologram.mode_prefix", formatModeName(mode));
        Component value = formatAngleValue(maxAngle, mode);
        Component hint = Component.translatable("sablehinges.hinge.hologram.controls_hint");

        Font font = mc.font;
        int innerW = Math.max(Math.max(font.width(title), font.width(modeLine)),
                Math.max(font.width(value), font.width(hint)));
        int padX = 7;
        int padY = 5;
        int boxW = innerW + padX * 2;
        int boxH = padY * 2 + 11 * 3 + 10;

        int cx = guiGraphics.guiWidth() / 2;
        int cy = guiGraphics.guiHeight() / 2;
        int x = cx + 14;
        int y = cy - boxH / 2;

        int bgColor = 0xCC10141C;
        int borderOuter = 0xDD4E5D73;
        int borderInner = 0x99F3D27A;
        guiGraphics.fill(x - 1, y - 1, x + boxW + 1, y + boxH + 1, borderOuter);
        guiGraphics.fill(x, y, x + boxW, y + boxH, bgColor);
        guiGraphics.fill(x, y, x + boxW, y + 1, borderInner);

        int valueColor = maxAngle == 0 ? 0xFF7171 : (maxAngle >= HingeBlockEntity.UNLIMITED_ANGLE ? 0x7EE8FA : 0xFCD975);
        guiGraphics.drawString(font, title, x + padX, y + padY, 0xC8D4E6, true);
        guiGraphics.drawString(font, modeLine, x + padX, y + padY + 11, 0xA8C5E8, true);
        guiGraphics.drawString(font, value, x + padX, y + padY + 22, valueColor, true);
        guiGraphics.drawString(font, hint, x + padX, y + padY + 33, 0x8A99B0, false);
    }

    private static Component formatModeName(HingeBlockEntity.SwingMode mode) {
        return switch (mode) {
            case BOTH -> Component.translatable("sablehinges.hinge.hologram.mode.both");
            case DOOR_POSITIVE -> Component.translatable("sablehinges.hinge.hologram.mode.door_pos");
            case DOOR_NEGATIVE -> Component.translatable("sablehinges.hinge.hologram.mode.door_neg");
        };
    }

    private static Component formatAngleValue(int maxAngle, HingeBlockEntity.SwingMode mode) {
        if (maxAngle <= HingeBlockEntity.MIN_ANGLE) {
            return Component.translatable("sablehinges.hinge.hologram.locked");
        }
        if (maxAngle >= HingeBlockEntity.UNLIMITED_ANGLE) {
            return Component.translatable("sablehinges.hinge.hologram.unlimited");
        }
        return switch (mode) {
            case BOTH -> Component.translatable("sablehinges.hinge.hologram.limit_both", maxAngle);
            case DOOR_POSITIVE -> Component.translatable("sablehinges.hinge.hologram.limit_door_pos", maxAngle);
            case DOOR_NEGATIVE -> Component.translatable("sablehinges.hinge.hologram.limit_door_neg", maxAngle);
        };
    }

    private static void drawOrientedBox(VertexConsumer consumer, PoseStack.Pose pose,
                                        Vec3 center, Vec3 right, Vec3 up, Vec3 forward,
                                        double hr, double hu, double hf,
                                        float r, float g, float b, float a) {
        Vec3[] corners = new Vec3[8];
        for (int sx = 0; sx < 2; ++sx) {
            for (int sy = 0; sy < 2; ++sy) {
                for (int sz = 0; sz < 2; ++sz) {
                    double fx = sx == 0 ? -1.0 : 1.0;
                    double fy = sy == 0 ? -1.0 : 1.0;
                    double fz = sz == 0 ? -1.0 : 1.0;
                    int idx = sx | (sy << 1) | (sz << 2);
                    corners[idx] = center
                            .add(right.scale(fx * hr))
                            .add(up.scale(fy * hu))
                            .add(forward.scale(fz * hf));
                }
            }
        }
        for (int[] edge : BOX_EDGES) {
            drawLine(consumer, pose, corners[edge[0]], corners[edge[1]], r, g, b, a);
        }
    }

    private static void drawLine(VertexConsumer consumer, PoseStack.Pose pose, Vec3 p0, Vec3 p1,
                                 float r, float g, float b, float a) {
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

    private record TargetHinge(ClientSubLevel sub, HingeBlockEntity be) {
    }
}
