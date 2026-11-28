package dev.sablehinges.hinge;

import dev.sablehinges.SableHinges;
import dev.sablehinges.client.hinge.HingePlacementAnimationClient;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record HingePlaceAnimPayload(
        UUID hingeSubLevelId,
        Vec3 seatWorld,
        Vec3 faceOutwardWorld,
        BlockState hostBlockState
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HingePlaceAnimPayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(SableHinges.MOD_ID, "hinge_place_anim"));

    private static final StreamCodec<RegistryFriendlyByteBuf, Vec3> VEC3_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, Vec3::x,
            ByteBufCodecs.DOUBLE, Vec3::y,
            ByteBufCodecs.DOUBLE, Vec3::z,
            Vec3::new
    );

    private static final StreamCodec<RegistryFriendlyByteBuf, BlockState> BLOCK_STATE_CODEC = StreamCodec.of(
            (buf, state) -> buf.writeVarInt(Block.getId(state)),
            buf -> Block.stateById(buf.readVarInt())
    );

    public static final StreamCodec<RegistryFriendlyByteBuf, HingePlaceAnimPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, HingePlaceAnimPayload::hingeSubLevelId,
            VEC3_CODEC, HingePlaceAnimPayload::seatWorld,
            VEC3_CODEC, HingePlaceAnimPayload::faceOutwardWorld,
            BLOCK_STATE_CODEC, HingePlaceAnimPayload::hostBlockState,
            HingePlaceAnimPayload::new
    );

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnClient(HingePlaceAnimPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> HingePlacementAnimationClient.begin(payload));
    }

    public static void notifyPlacement(ServerLevel level, UUID hingeSubLevelId, HingePlacement.Resolved placement) {
        BlockState hostState = level.getBlockState(placement.host());
        PacketDistributor.sendToPlayersInDimension(
                level,
                new HingePlaceAnimPayload(
                        hingeSubLevelId,
                        HingePlacement.faceAnchorWorld(level, placement),
                        HingePlacement.hostFaceOutwardWorld(level, placement),
                        hostState
                )
        );
    }
}

