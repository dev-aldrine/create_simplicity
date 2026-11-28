package dev.sablehinges.hinge;

import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablehinges.SableHinges;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record HingeMaxAnglePayload(
        UUID hingeSubLevelId,
        int maxAngleDegrees,
        int swingModeOrdinal
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<HingeMaxAnglePayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(SableHinges.MOD_ID, "hinge_max_angle"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HingeMaxAnglePayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, HingeMaxAnglePayload::hingeSubLevelId,
            ByteBufCodecs.VAR_INT, HingeMaxAnglePayload::maxAngleDegrees,
            ByteBufCodecs.VAR_INT, HingeMaxAnglePayload::swingModeOrdinal,
            HingeMaxAnglePayload::new
    );

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(HingeMaxAnglePayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!player.mayBuild()) {
                return;
            }
            ServerLevel level = player.serverLevel();
            ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
            if (container == null) {
                return;
            }
            SubLevel rawSub = container.getSubLevel(payload.hingeSubLevelId());
            if (!(rawSub instanceof ServerSubLevel hingeSub) || hingeSub.isRemoved()) {
                return;
            }
            BlockEntity rawBe = hingeSub.getPlot().getEmbeddedLevelAccessor().getBlockEntity(BlockPos.ZERO);
            if (!(rawBe instanceof HingeBlockEntity be)) {
                return;
            }
            Vec3 anchorWorld = HingePlacement.faceAnchorWorld(level, HingePoseAlignment.resolvedFrom(be));
            double maxReach = player.blockInteractionRange() + 2.0;
            if (player.getEyePosition().distanceToSqr(anchorWorld) > maxReach * maxReach) {
                return;
            }
            be.setSwingSettings(payload.maxAngleDegrees(), HingeBlockEntity.SwingMode.fromOrdinal(payload.swingModeOrdinal()));
        });
    }
}
