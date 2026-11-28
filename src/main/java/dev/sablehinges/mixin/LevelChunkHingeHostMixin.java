package dev.sablehinges.mixin;

import dev.sablehinges.hinge.HingeAssemblyMoveContext;
import dev.sablehinges.hinge.HingeHostIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
public class LevelChunkHingeHostMixin {
    @Shadow
    @Final
    Level level;

    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void sablehinges$breakHingesWhenHostCleared(BlockPos pos, BlockState state, boolean isMoving,
                                                        CallbackInfoReturnable<BlockState> cir) {
        if (this.level.isClientSide() || !(this.level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (HingeAssemblyMoveContext.isActive()) {
            return;
        }
        BlockState previous = cir.getReturnValue();
        if (previous == null || previous.isAir() || !state.isAir()) {
            return;
        }
        HingeHostIndex.get(serverLevel).breakHingesOnHostCell(serverLevel, pos);
    }
}

