package dev.sablehinges.hinge;

import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

public final class HingeHostIndex extends SavedData {
    private static final String ID = "sablehinges_hinge_hosts";
    private final Map<HingeAnchorKey, UUID> anchorToSubLevel = new HashMap<>();

    private HingeHostIndex() {
    }

    public static HingeHostIndex get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(HingeHostIndex::new, HingeHostIndex::load, null),
                ID
        );
    }

    private static HingeHostIndex load(CompoundTag tag, HolderLookup.Provider registries) {
        HingeHostIndex index = new HingeHostIndex();
        if (tag.contains("Anchors", 9)) {
            ListTag list = tag.getList("Anchors", 10);
            for (Tag entry : list) {
                index.loadAnchorEntry((CompoundTag) entry);
            }
        }
        return index;
    }

    private void loadAnchorEntry(CompoundTag c) {
        UUID hostSubLevelId = c.hasUUID("HostSubLevel") ? c.getUUID("HostSubLevel") : null;
        HingeHostKey host = new HingeHostKey(hostSubLevelId, BlockPos.of(c.getLong("Host")));
        Direction face = Direction.byName(c.getString("Face"));
        if (face == null) {
            face = Direction.UP;
        }
        double lx = c.contains("AttachLx", 6) ? c.getDouble("AttachLx") : 0.5;
        double ly = c.contains("AttachLy", 6) ? c.getDouble("AttachLy") : 0.0;
        double lz = c.contains("AttachLz", 6) ? c.getDouble("AttachLz") : 0.5;
        this.anchorToSubLevel.put(new HingeAnchorKey(host, face, lx, ly, lz), c.getUUID("SubLevel"));
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Map.Entry<HingeAnchorKey, UUID> e : this.anchorToSubLevel.entrySet()) {
            CompoundTag c = new CompoundTag();
            HingeAnchorKey anchor = e.getKey();
            c.putLong("Host", anchor.host().cell().asLong());
            if (anchor.host().hostSubLevelId() != null) {
                c.putUUID("HostSubLevel", anchor.host().hostSubLevelId());
            }
            c.putString("Face", anchor.face().getSerializedName());
            c.putDouble("AttachLx", anchor.lx());
            c.putDouble("AttachLy", anchor.ly());
            c.putDouble("AttachLz", anchor.lz());
            c.putUUID("SubLevel", e.getValue());
            list.add(c);
        }
        tag.put("Anchors", list);
        return tag;
    }

    public boolean hasHingeAt(HingeAnchorKey anchor) {
        return this.anchorToSubLevel.containsKey(anchor);
    }

    public List<HingeAnchorKey> anchorsOnHost(HingeHostKey host) {
        List<HingeAnchorKey> result = new ArrayList<>();
        for (HingeAnchorKey anchor : this.anchorToSubLevel.keySet()) {
            if (anchor.host().equals(host)) {
                result.add(anchor);
            }
        }
        return result;
    }

    public List<HingeAnchorKey> anchorsOnHostCell(BlockPos cell) {
        List<HingeAnchorKey> result = new ArrayList<>();
        for (HingeAnchorKey anchor : this.anchorToSubLevel.keySet()) {
            if (anchor.host().cell().equals(cell)) {
                result.add(anchor);
            }
        }
        return result;
    }

    public void register(HingeAnchorKey anchor, UUID subLevelId) {
        this.anchorToSubLevel.put(anchor, subLevelId);
        this.setDirty();
    }

    public void registerLoadedHinge(HingeAnchorKey anchor, UUID subLevelId) {
        boolean changed = false;
        Iterator<Map.Entry<HingeAnchorKey, UUID>> it = this.anchorToSubLevel.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<HingeAnchorKey, UUID> entry = it.next();
            if (entry.getValue().equals(subLevelId) && !entry.getKey().equals(anchor)) {
                it.remove();
                changed = true;
            }
        }
        UUID previous = this.anchorToSubLevel.put(anchor, subLevelId);
        if (!subLevelId.equals(previous) || changed) {
            this.setDirty();
        }
    }

    @Nullable
    public UUID removeAnchor(HingeAnchorKey anchor) {
        UUID removed = this.anchorToSubLevel.remove(anchor);
        if (removed != null) {
            this.setDirty();
        }
        return removed;
    }

    public void unregisterHinge(UUID subLevelId) {
        Iterator<Map.Entry<HingeAnchorKey, UUID>> it = this.anchorToSubLevel.entrySet().iterator();
        boolean changed = false;
        while (it.hasNext()) {
            if (it.next().getValue().equals(subLevelId)) {
                it.remove();
                changed = true;
            }
        }
        if (changed) {
            this.setDirty();
        }
    }

    public void breakHingesOnHost(ServerLevel level, HingeHostKey host) {
        List<HingeAnchorKey> anchors = new ArrayList<>(this.anchorsOnHost(host));
        for (HingeAnchorKey anchor : anchors) {
            this.breakHingeAtAnchor(level, anchor);
        }
    }

    public void breakHingesOnHostCell(ServerLevel level, BlockPos cell) {
        List<HingeAnchorKey> anchors = new ArrayList<>(this.anchorsOnHostCell(cell));
        for (HingeAnchorKey anchor : anchors) {
            this.breakHingeAtAnchor(level, anchor);
        }
    }

    private void breakHingeAtAnchor(ServerLevel level, HingeAnchorKey anchor) {
        UUID id = this.removeAnchor(anchor);
        if (id == null) {
            return;
        }
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        SubLevel rawSub = container.getSubLevel(id);
        if (rawSub instanceof ServerSubLevel sub && !sub.isRemoved()) {
            HingeRemoval.onHostBroken(level, sub);
        }
    }

    @Nullable
    public static ServerSubLevel findByAnchor(ServerLevel level, HingeAnchorKey anchor) {
        HingeHostIndex index = HingeHostIndex.get(level);
        UUID id = index.anchorToSubLevel.get(anchor);
        if (id == null) {
            return null;
        }
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return null;
        }
        SubLevel rawSub = container.getSubLevel(id);
        if (rawSub instanceof ServerSubLevel sub && !sub.isRemoved()) {
            return sub;
        }
        return null;
    }
}

