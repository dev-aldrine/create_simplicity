package dev.sablehinges.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.sablehinges.hinge.HingePlacement;
import dev.sablehinges.hinge.HingePlacementCollision;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(BlockItem.class)
public abstract class BlockItemHingeCollisionMixin {
    @Shadow
    protected abstract boolean mustSurvive();

    @WrapMethod(method = "canPlace(Lnet/minecraft/world/item/context/BlockPlaceContext;Lnet/minecraft/world/level/block/state/BlockState;)Z")
    private boolean sablehinges$hingeShapeAwareCanPlace(BlockPlaceContext context, BlockState state,
                                                        Operation<Boolean> original) {
        if (!HingePlacement.shouldBypassSablePlacementCollision(context)) {
            return original.call(context, state);
        }
        if (this.mustSurvive() && !state.canSurvive(context.getLevel(), context.getClickedPos())) {
            return false;
        }
        return !HingePlacementCollision.hasShapeObstruction(context, state);
    }
}

