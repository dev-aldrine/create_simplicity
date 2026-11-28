package dev.sablehinges.handle;

import dev.sablehinges.SableHinges;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record DoorHandleInteractPayload(
        int actionOrdinal,
        BlockPos handlePos,
        float desiredRange
) implements CustomPacketPayload {
    public enum Action {
        TOGGLE,
        DRAG,
        STOP_DRAG;

        public static Action fromOrdinal(int ordinal) {
            Action[] values = values();
            if (ordinal < 0 || ordinal >= values.length) {
                return STOP_DRAG;
            }
            return values[ordinal];
        }
    }

    public static final CustomPacketPayload.Type<DoorHandleInteractPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(SableHinges.MOD_ID, "door_handle_interact"));

    public static final StreamCodec<RegistryFriendlyByteBuf, DoorHandleInteractPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DoorHandleInteractPayload::actionOrdinal,
            BlockPos.STREAM_CODEC, DoorHandleInteractPayload::handlePos,
            ByteBufCodecs.FLOAT, DoorHandleInteractPayload::desiredRange,
            DoorHandleInteractPayload::new
    );

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(DoorHandleInteractPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) {
                return;
            }
            Action action = Action.fromOrdinal(payload.actionOrdinal());
            switch (action) {
                case TOGGLE -> DoorHandleDragManager.handleToggle(player, payload.handlePos());
                case DRAG -> DoorHandleDragManager.updateDrag(player, payload.handlePos(), payload.desiredRange());
                case STOP_DRAG -> DoorHandleDragManager.stopDrag(player);
            }
        });
    }
}

