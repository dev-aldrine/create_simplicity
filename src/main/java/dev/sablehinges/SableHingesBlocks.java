package dev.sablehinges;

import dev.sablehinges.handle.DoorHandleBlock;
import dev.sablehinges.handle.DoorHandleBlockEntity;
import dev.sablehinges.hinge.HingeBlock;
import dev.sablehinges.hinge.HingeBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class SableHingesBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(SableHinges.MOD_ID);

    public static final DeferredBlock<HingeBlock> HINGE =
            BLOCKS.register("hinge", () -> new HingeBlock(HingeBlock.defaultProperties()));

    public static final DeferredBlock<DoorHandleBlock> DOOR_HANDLE =
            BLOCKS.register("door_handle", () -> new DoorHandleBlock(DoorHandleBlock.defaultProperties()));

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, SableHinges.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<HingeBlockEntity>> HINGE_BE =
            BLOCK_ENTITY_TYPES.register("hinge",
                    () -> BlockEntityType.Builder.of(HingeBlockEntity::new, HINGE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DoorHandleBlockEntity>> DOOR_HANDLE_BE =
            BLOCK_ENTITY_TYPES.register("door_handle",
                    () -> BlockEntityType.Builder.of(DoorHandleBlockEntity::new, DOOR_HANDLE.get()).build(null));

    private SableHingesBlocks() {
    }
}
