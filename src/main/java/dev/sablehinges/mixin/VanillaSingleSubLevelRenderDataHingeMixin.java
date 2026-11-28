package dev.sablehinges.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.render.vanilla.VanillaSingleSubLevelRenderData;
import dev.sablehinges.SableHingesBlocks;
import dev.sablehinges.client.hinge.HingePlacementAnimationClient;
import dev.sablehinges.client.hinge.HingeSubLevelRenderLight;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(VanillaSingleSubLevelRenderData.class)
public abstract class VanillaSingleSubLevelRenderDataHingeMixin {
    @Shadow
    private ClientSubLevel subLevel;

    @Shadow
    private BlockState singleBlockState;

    @Inject(
            method = "renderSingleBlock(Lnet/minecraft/client/renderer/RenderType;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lorg/joml/Matrix4f;DDD)V",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/platform/SableSubLevelRenderPlatform;tesselateBlock(Ldev/ryanhcode/sable/sublevel/render/vanilla/SingleBlockSubLevelWrapper;Lnet/minecraft/client/resources/model/BakedModel;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/util/RandomSource;JILnet/minecraft/client/renderer/RenderType;)V",
                    shift = At.Shift.BEFORE
            )
    )
    private void sablehinges$beforeTesselate(RenderType layer, VertexConsumer consumer, Matrix4f modelView,
                                             double camX, double camY, double camZ, CallbackInfo ci,
                                             @Local(name = "stack") PoseStack stack) {
        HingeSubLevelRenderLight.begin(this.subLevel, this.singleBlockState);
        if (!HingePlacementAnimationClient.hasActive()) {
            return;
        }
        if (!this.singleBlockState.is(SableHingesBlocks.HINGE.get())) {
            return;
        }
        float progress = HingePlacementAnimationClient.progress(this.subLevel.getUniqueId());
        if (progress < 0.0f) {
            return;
        }
        float remaining = 1.0f - HingePlacementAnimationClient.easeIn(progress);
        float yOffset = 0.5f * remaining;
        stack.translate(0.0f, yOffset, 0.0f);
    }

    @Inject(
            method = "renderSingleBlock(Lnet/minecraft/client/renderer/RenderType;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lorg/joml/Matrix4f;DDD)V",
            at = @At(
                    value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/platform/SableSubLevelRenderPlatform;tesselateBlock(Ldev/ryanhcode/sable/sublevel/render/vanilla/SingleBlockSubLevelWrapper;Lnet/minecraft/client/resources/model/BakedModel;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/util/RandomSource;JILnet/minecraft/client/renderer/RenderType;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void sablehinges$afterTesselate(RenderType layer, VertexConsumer consumer, Matrix4f modelView,
                                            double camX, double camY, double camZ, CallbackInfo ci) {
        HingeSubLevelRenderLight.end();
    }
}

