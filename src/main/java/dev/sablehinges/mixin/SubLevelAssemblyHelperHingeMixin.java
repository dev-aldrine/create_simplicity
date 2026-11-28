package dev.sablehinges.mixin;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablehinges.hinge.HingeAssembly;
import dev.sablehinges.hinge.HingeAssemblyMoveContext;
import dev.sablehinges.hinge.HingeDisassemblyEnforcer;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SubLevelAssemblyHelper.class)
public class SubLevelAssemblyHelperHingeMixin {
    private static final ThreadLocal<UUID> HINGE_MOVE_SOURCE_SUBLEVEL = new ThreadLocal<>();

    @Inject(method = "moveBlocks", at = @At("HEAD"))
    private static void sablehinges$beginHingeAssemblyMove(ServerLevel level,
                                                           SubLevelAssemblyHelper.AssemblyTransform transform,
                                                           Iterable<BlockPos> blocks, CallbackInfo ci) {
        HingeAssemblyMoveContext.begin();
        UUID sourceSubLevelId = null;
        for (BlockPos src : blocks) {
            if (src == null) continue;
            SubLevel sub = Sable.HELPER.getContaining(level, src);
            if (sub != null) {
                sourceSubLevelId = sub.getUniqueId();
                break;
            }
        }
        HINGE_MOVE_SOURCE_SUBLEVEL.set(sourceSubLevelId);
    }

    @Inject(method = "moveBlocks", at = @At("TAIL"))
    private static void sablehinges$rebindHingesAfterMove(ServerLevel level,
                                                          SubLevelAssemblyHelper.AssemblyTransform transform,
                                                          Iterable<BlockPos> blocks, CallbackInfo ci) {
        try {
            HingeAssembly.onHostBlocksMoved(level, transform, blocks, HINGE_MOVE_SOURCE_SUBLEVEL.get());
            HingeDisassemblyEnforcer.cleanupHingeBlocksAfterMove(level, transform, blocks);
        } finally {
            HINGE_MOVE_SOURCE_SUBLEVEL.remove();
            HingeAssemblyMoveContext.end();
        }
    }
}

