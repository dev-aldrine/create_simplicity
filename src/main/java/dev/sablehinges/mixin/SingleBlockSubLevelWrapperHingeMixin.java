package dev.sablehinges.mixin;

import dev.ryanhcode.sable.sublevel.render.vanilla.SingleBlockSubLevelWrapper;
import dev.sablehinges.client.hinge.HingeSubLevelRenderLight;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SingleBlockSubLevelWrapper.class)
public abstract class SingleBlockSubLevelWrapperHingeMixin {
    @Shadow
    private ClientLevel level;

    @Inject(method = "getBrightness", at = @At("HEAD"), cancellable = true)
    private void sablehinges$hingeBrightness(LightLayer lightLayer, BlockPos pos,
                                             CallbackInfoReturnable<Integer> cir) {
        BlockPos sample = HingeSubLevelRenderLight.probePos();
        if (sample != null && this.level != null) {
            cir.setReturnValue(this.level.getBrightness(lightLayer, sample));
        }
    }

    @Inject(method = "getRawBrightness", at = @At("HEAD"), cancellable = true)
    private void sablehinges$hingeRawBrightness(BlockPos pos, int ambientDarkness,
                                                CallbackInfoReturnable<Integer> cir) {
        BlockPos sample = HingeSubLevelRenderLight.probePos();
        if (sample != null && this.level != null) {
            cir.setReturnValue(this.level.getLightEngine().getRawBrightness(sample, ambientDarkness));
        }
    }
}

