package dev.sablehinges.handle;

import dev.sablehinges.SableHinges;
import dev.sablehinges.SableHingesBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record DoorHandlePlacePayload(
        BlockPos supportPos,
        Direction face,
        int pixelU,
        int pixelV,
        int depthPixels,
        InteractionHand hand
) implements CustomPacketPayload {
    private static final StreamCodec<RegistryFriendlyByteBuf, InteractionHand> HAND_CODEC = StreamCodec.of(
            (buf, hand) -> buf.writeVarInt(hand == InteractionHand.OFF_HAND ? 1 : 0),
            buf -> buf.readVarInt() == 1 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND
    );

    public static final CustomPacketPayload.Type<DoorHandlePlacePayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(SableHinges.MOD_ID, "door_handle_place"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DoorHandlePlacePayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, DoorHandlePlacePayload::supportPos,
            Direction.STREAM_CODEC, DoorHandlePlacePayload::face,
            ByteBufCodecs.VAR_INT, DoorHandlePlacePayload::pixelU,
            ByteBufCodecs.VAR_INT, DoorHandlePlacePayload::pixelV,
            ByteBufCodecs.VAR_INT, DoorHandlePlacePayload::depthPixels,
            HAND_CODEC, DoorHandlePlacePayload::hand,
            DoorHandlePlacePayload::new
    );

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(DoorHandlePlacePayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!player.mayBuild()) {
                return;
            }
            ItemStack stack = player.getItemInHand(payload.hand());
            if (!stack.is(SableHinges.DOOR_HANDLE.get())) {
                return;
            }
            ServerLevel level = player.serverLevel();
            DoorHandlePlacement.Resolved resolved = new DoorHandlePlacement.Resolved(
                    payload.supportPos(),
                    payload.supportPos().relative(payload.face()),
                    payload.face(),
                    DoorHandlePlacement.clampSlot(payload.pixelU()),
                    DoorHandlePlacement.clampSlot(payload.pixelV()),
                    DoorHandlePlacement.clampDepthPixels(payload.depthPixels())
            );
            if (DoorHandlePlacement.checkPlacement(level, resolved) != DoorHandlePlacement.PlacementCheck.VALID) {
                return;
            }
            BlockState state = SableHingesBlocks.DOOR_HANDLE.get().defaultBlockState()
                    .setValue(DoorHandleBlock.FACING, resolved.face());
            if (!level.setBlock(resolved.placePos(), state, 3)) {
                return;
            }
            BlockEntity be = level.getBlockEntity(resolved.placePos());
            if (be instanceof DoorHandleBlockEntity handleBe) {
                handleBe.setPlacementOffsets(resolved.slotU(), resolved.slotV(), resolved.depthPixels());
            }
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            player.swing(payload.hand(), true);
        });
    }
}
