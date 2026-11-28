package dev.sablehinges.hinge;

import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

public final class HingePlotMembership {
    private static final Map<ResourceKey<Level>, DimensionState> BY_DIM = new HashMap<>();

    private HingePlotMembership() {
    }

    public static void noteHinge(ServerSubLevel sub) {
        ServerLevel level = sub.getLevel();
        if (level == null) {
            return;
        }
        synchronized (BY_DIM) {
            DimensionState state = BY_DIM.computeIfAbsent(level.dimension(), d -> DimensionState.empty());
            state.hingeIds.add(sub.getUniqueId());
            state.knownNonHinge.remove(sub.getUniqueId());
            state.dirty.add(sub.getUniqueId());
        }
    }

    public static void markDirty(ServerLevel level, UUID subId) {
        synchronized (BY_DIM) {
            DimensionState state = BY_DIM.computeIfAbsent(level.dimension(), d -> DimensionState.empty());
            state.dirty.add(subId);
            state.knownNonHinge.remove(subId);
        }
    }

    public static void markDirty(ServerSubLevel sub) {
        ServerLevel level = sub.getLevel();
        if (level != null) {
            markDirty(level, sub.getUniqueId());
        }
    }

    public static void invalidate(ServerSubLevel sub) {
        ServerLevel level = sub.getLevel();
        if (level == null) {
            return;
        }
        UUID id = sub.getUniqueId();
        synchronized (BY_DIM) {
            DimensionState state = BY_DIM.computeIfAbsent(level.dimension(), d -> DimensionState.empty());
            state.hingeIds.remove(id);
            state.dirty.remove(id);
            state.knownNonHinge.remove(id);
        }
    }

    public static void clearDimension(ResourceKey<Level> dimension) {
        synchronized (BY_DIM) {
            BY_DIM.remove(dimension);
        }
    }

    public static boolean beginEnforcePass(ServerLevel level) {
        long gameTime = level.getGameTime();
        synchronized (BY_DIM) {
            DimensionState state = BY_DIM.computeIfAbsent(level.dimension(), d -> DimensionState.empty());
            if (state.enforcedGameTime == gameTime) {
                return false;
            }
            BY_DIM.put(level.dimension(), new DimensionState(gameTime, state.hingeIds, state.dirty, state.knownNonHinge));
        }
        reconcileLive(level);
        return true;
    }

    public static List<ServerSubLevel> hingesAndDirty(ServerLevel level) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return List.of();
        }
        Set<UUID> ids;
        synchronized (BY_DIM) {
            DimensionState state = BY_DIM.computeIfAbsent(level.dimension(), d -> DimensionState.empty());
            ids = new HashSet<>(state.hingeIds);
            ids.addAll(state.dirty);
        }
        List<ServerSubLevel> out = new ArrayList<>(ids.size());
        for (UUID id : ids) {
            SubLevel sub = container.getSubLevel(id);
            if (sub instanceof ServerSubLevel server && !server.isRemoved()) {
                out.add(server);
            }
        }
        return out;
    }

    public static boolean isDirty(ServerLevel level, UUID subId) {
        synchronized (BY_DIM) {
            DimensionState state = BY_DIM.get(level.dimension());
            return state != null && state.dirty.contains(subId);
        }
    }

    public static void noteAfterEnforce(ServerSubLevel sub, boolean hasHingeBlocks) {
        ServerLevel level = sub.getLevel();
        if (level == null) {
            return;
        }
        UUID id = sub.getUniqueId();
        synchronized (BY_DIM) {
            DimensionState state = BY_DIM.computeIfAbsent(level.dimension(), d -> DimensionState.empty());
            state.dirty.remove(id);
            if (hasHingeBlocks) {
                state.hingeIds.add(id);
                state.knownNonHinge.remove(id);
            } else {
                state.hingeIds.remove(id);
                state.knownNonHinge.add(id);
            }
        }
    }

    private static void reconcileLive(ServerLevel level) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            clearDimension(level.dimension());
            return;
        }
        Set<UUID> live = new HashSet<>();
        for (ServerSubLevel sub : container.getAllSubLevels()) {
            if (sub.isRemoved()) continue;
            UUID id = sub.getUniqueId();
            live.add(id);
            boolean known;
            synchronized (BY_DIM) {
                DimensionState state = BY_DIM.computeIfAbsent(level.dimension(), d -> DimensionState.empty());
                known = state.hingeIds.contains(id) || state.knownNonHinge.contains(id) || state.dirty.contains(id);
            }
            if (known) continue;
            boolean isHinge = HingeHostKey.isHingeSubLevel(sub);
            synchronized (BY_DIM) {
                DimensionState state = BY_DIM.computeIfAbsent(level.dimension(), d -> DimensionState.empty());
                if (isHinge) {
                    state.hingeIds.add(id);
                } else {
                    state.knownNonHinge.add(id);
                }
            }
        }
        synchronized (BY_DIM) {
            DimensionState state = BY_DIM.computeIfAbsent(level.dimension(), d -> DimensionState.empty());
            state.hingeIds.retainAll(live);
            state.dirty.retainAll(live);
            state.knownNonHinge.retainAll(live);
        }
    }

    private record DimensionState(long enforcedGameTime, Set<UUID> hingeIds, Set<UUID> dirty, Set<UUID> knownNonHinge) {
        static DimensionState empty() {
            return new DimensionState(Long.MIN_VALUE, new HashSet<>(), new HashSet<>(), new HashSet<>());
        }
    }
}

