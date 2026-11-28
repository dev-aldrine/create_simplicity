package dev.sablehinges.hinge;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.sablehinges.SableHinges;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record HingePlacePayload(
        BlockPos host,
        Direction face,
        Vec3 hitLocation,
        int yRotationDegrees,
        InteractionHand hand
) implements CustomPacketPayload {
    public static final HingePlacePayload INVALID =
            new HingePlacePayload(BlockPos.ZERO, Direction.UP, Vec3.ZERO, 0, InteractionHand.MAIN_HAND);

    private static final StreamCodec<RegistryFriendlyByteBuf, Vec3> VEC3_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, Vec3::x,
            ByteBufCodecs.DOUBLE, Vec3::y,
            ByteBufCodecs.DOUBLE, Vec3::z,
            Vec3::new
    );

    private static final StreamCodec<RegistryFriendlyByteBuf, InteractionHand> HAND_CODEC = StreamCodec.of(
            (buf, hand) -> buf.writeVarInt(hand == InteractionHand.OFF_HAND ? 1 : 0),
            buf -> buf.readVarInt() == 1 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND
    );

    public static final CustomPacketPayload.Type<HingePlacePayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(SableHinges.MOD_ID, "hinge_place"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HingePlacePayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, HingePlacePayload::host,
            Direction.STREAM_CODEC, HingePlacePayload::face,
            VEC3_CODEC, HingePlacePayload::hitLocation,
            ByteBufCodecs.VAR_INT, HingePlacePayload::yRotationDegrees,
            HAND_CODEC, HingePlacePayload::hand,
            HingePlacePayload::new
    );

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(HingePlacePayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) {
                return;
            }
            ServerLevel level = player.serverLevel();
            ItemStack stack = player.getItemInHand(payload.hand());
            if (!stack.is(SableHinges.HINGE.get())) {
                return;
            }
            if (!player.mayBuild()) {
                return;
            }
            BlockHitResult hit = HingePlacement.findPlacementHit(level, player);
            if (hit == null) {
                return;
            }
            if (HingePlacement.looksAtExistingHinge(level, player)) {
                return;
            }
            int yRotation = HingePlacement.yRotationFromPlayer(level, hit, player);
            HingePlacement.Resolved placement = HingePlacement.resolve(hit).withYRotation(yRotation);
            if (!HingePlacement.isValidPlacement(level, placement)) {
                return;
            }
            ServerSubLevel placed = HingeSpawner.tryPlace(level, placement);
            if (placed == null) {
                return;
            }
            HingePlaceAnimPayload.notifyPlacement(level, placed.getUniqueId(), placement);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            player.swing(payload.hand(), true);
        });
    }
}
