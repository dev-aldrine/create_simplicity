package dev.sablehinges.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.sablehinges.hinge.HingePlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(BlockPlaceContext.class)
public abstract class BlockPlaceContextHingeCollisionMixin {
    @WrapMethod(method = "canPlace")
    private boolean sablehinges$bypassSableUnitCollisionOnHinge(Operation<Boolean> original) {
        BlockPlaceContext self = (BlockPlaceContext) (Object) this;
        if (!HingePlacement.shouldBypassSablePlacementCollision(self)) {
            return original.call();
        }
        BlockPos clicked = self.getClickedPos();
        return self.replacingClickedOnBlock() || self.getLevel().getBlockState(clicked).canBeReplaced(self);
    }
}

