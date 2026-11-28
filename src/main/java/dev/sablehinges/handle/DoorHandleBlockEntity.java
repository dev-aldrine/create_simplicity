package dev.sablehinges.handle;

import dev.sablehinges.SableHingesBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class DoorHandleBlockEntity extends BlockEntity {
    private int slotU = DoorHandlePlacement.DEFAULT_SLOT;
    private int slotV = DoorHandlePlacement.DEFAULT_SLOT;
    private int depthPixels = 0;

    public DoorHandleBlockEntity(BlockPos pos, BlockState state) {
        super(SableHingesBlocks.DOOR_HANDLE_BE.get(), pos, state);
    }

    public int slotU() {
        return this.slotU;
    }

    public int slotV() {
        return this.slotV;
    }

    public int depthPixels() {
        return this.depthPixels;
    }

    public void setPlacementOffsets(int slotU, int slotV, int depthPixels) {
        this.slotU = DoorHandlePlacement.clampSlot(slotU);
        this.slotV = DoorHandlePlacement.clampSlot(slotV);
        this.depthPixels = DoorHandlePlacement.clampDepthPixels(depthPixels);
        this.setChanged();
        if (this.level != null && !this.level.isClientSide()) {
            BlockState state = this.getBlockState();
            this.level.sendBlockUpdated(this.getBlockPos(), state, state, Block.UPDATE_CLIENTS);
        }
    }

    public Vec3 getRenderTranslation() {
        Direction facing = this.getBlockState().getValue(DoorHandleBlock.FACING);
        return DoorHandlePlacement.renderTranslation(facing, this.slotU, this.slotV, this.depthPixels);
    }

    public Vec3 getGrabCenterPlot() {
        Direction facing = this.getBlockState().getValue(DoorHandleBlock.FACING);
        return DoorHandlePlacement.grabCenterPlot(this.getBlockPos(), facing, this.slotU, this.slotV, this.depthPixels);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("SlotU", this.slotU);
        tag.putInt("SlotV", this.slotV);
        tag.putInt("DepthPixels", this.depthPixels);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("SlotU", 3)) {
            this.slotU = DoorHandlePlacement.clampSlot(tag.getInt("SlotU"));
        } else if (tag.contains("PixelU", 3)) {
            this.slotU = DoorHandlePlacement.snapToSlot(tag.getInt("PixelU") / 16.0);
        } else {
            this.slotU = DoorHandlePlacement.DEFAULT_SLOT;
        }
        if (tag.contains("SlotV", 3)) {
            this.slotV = DoorHandlePlacement.clampSlot(tag.getInt("SlotV"));
        } else if (tag.contains("PixelV", 3)) {
            this.slotV = DoorHandlePlacement.snapToSlot(tag.getInt("PixelV") / 16.0);
        } else {
            this.slotV = DoorHandlePlacement.DEFAULT_SLOT;
        }
        this.depthPixels = tag.contains("DepthPixels", 3)
                ? DoorHandlePlacement.clampDepthPixels(tag.getInt("DepthPixels"))
                : 0;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return this.saveWithoutMetadata(registries);
    }
}
