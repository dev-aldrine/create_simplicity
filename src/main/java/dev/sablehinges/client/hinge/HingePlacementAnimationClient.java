package dev.sablehinges.client.hinge;

import dev.sablehinges.hinge.HingePlaceAnimPayload;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

@OnlyIn(Dist.CLIENT)
public final class HingePlacementAnimationClient {
    public static final long DURATION_NANOS = 250_000_000L;
    public static final float PIVOT_X = 0.5f;
    public static final float PIVOT_Y = 0.9375f;
    public static final float PIVOT_Z = 0.5f;

    private static final Map<UUID, PendingAnim> PENDING_BY_HINGE_SUB = new HashMap<>();
    private static volatile boolean active;

    private HingePlacementAnimationClient() {
    }

    public static boolean hasActive() {
        return active;
    }

    public static void begin(HingePlaceAnimPayload payload) {
        PENDING_BY_HINGE_SUB.put(payload.hingeSubLevelId(), new PendingAnim(System.nanoTime(), SeatFxSnapshot.from(payload)));
        active = true;
    }

    public static float progress(UUID subLevelId) {
        PendingAnim pending = PENDING_BY_HINGE_SUB.get(subLevelId);
        if (pending == null) {
            return -1.0f;
        }
        float t = (float) (System.nanoTime() - pending.startNanos()) / (float) DURATION_NANOS;
        return t >= 1.0f ? -1.0f : t;
    }

    public static float easeIn(float t) {
        return t * t;
    }

    public static void clientTick(@Nullable ClientLevel level) {
        if (!active) {
            return;
        }
        long now = System.nanoTime();
        Iterator<Map.Entry<UUID, PendingAnim>> it = PENDING_BY_HINGE_SUB.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, PendingAnim> entry = it.next();
            if (now - entry.getValue().startNanos() < DURATION_NANOS) continue;
            PendingAnim pending = entry.getValue();
            it.remove();
            ClientLevel fxLevel = level != null ? level : Minecraft.getInstance().level;
            if (fxLevel == null) continue;
            HingePlacementParticlesClient.onAnimationComplete(fxLevel, pending.seatFx());
        }
        active = !PENDING_BY_HINGE_SUB.isEmpty();
    }

    public static void clearAll() {
        PENDING_BY_HINGE_SUB.clear();
        active = false;
    }

    private record PendingAnim(long startNanos, SeatFxSnapshot seatFx) {
    }

    record SeatFxSnapshot(Vec3 seatWorld, Vec3 faceOutwardWorld, BlockState hostBlockState) {
        static SeatFxSnapshot from(HingePlaceAnimPayload payload) {
            return new SeatFxSnapshot(payload.seatWorld(), payload.faceOutwardWorld(), payload.hostBlockState());
        }
    }
}

