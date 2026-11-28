package dev.sablehinges.mixin;

import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.physics.impl.rapier.RapierPhysicsPipeline;
import dev.ryanhcode.sable.sublevel.plot.LevelPlot;
import dev.sablehinges.hinge.HingeHostKey;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips uploading Rapier terrain/sublevel voxel colliders for Hinge-hosted sublevels
 * so flush-mounted hinged doors never scrape or jam against adjacent doorframe blocks.
 * Players and entities still collide solidly via Sable's SubLevelEntityCollision, and
 * mass/inertia + hinge angle limits continue to simulate normally.
 */
@Mixin(RapierPhysicsPipeline.class)
public abstract class RapierPhysicsPipelineHingeCollisionMixin {
    @Shadow
    @Final
    private ServerLevel level;

    @Inject(method = "handleChunkSectionAddition", at = @At("HEAD"), cancellable = true)
    private void sablehinges$skipHingeSubLevelChunkColliders(LevelChunkSection section, int x, int y, int z,
                                                             boolean uploadDataIfGlobal, CallbackInfo ci) {
        if (this.isHingePlotChunk(x, z)) {
            ci.cancel();
        }
    }

    @Inject(method = "handleBlockChange", at = @At("HEAD"), cancellable = true)
    private void sablehinges$skipHingeSubLevelBlockColliders(SectionPos sectionPos, LevelChunkSection chunk,
                                                             int x, int y, int z,
                                                             BlockState oldState, BlockState newState,
                                                             CallbackInfo ci) {
        if (this.isHingePlotChunk(sectionPos.x(), sectionPos.z())) {
            ci.cancel();
        }
    }

    private boolean isHingePlotChunk(int chunkX, int chunkZ) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(this.level);
        if (container == null) {
            return false;
        }
        LevelPlot plot = container.getPlot(chunkX, chunkZ);
        return plot != null && plot.getSubLevel() != null && HingeHostKey.isHingeSubLevel(plot.getSubLevel());
    }
}

