package org.twcore.blockvolume;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.capabilities.RegisterCapabilitiesEvent;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.level.ChunkDataEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.twcore.TWCore;
import org.twcore.api.blockvolume.BlockVolume;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.UnaryOperator;

/**
 * Forge implementation of the persistent chunk attachment used by BlockVolume.
 * LevelChunks store their live data in a Capability. ProtoChunks use weak-keyed
 * temporary storage until Forge upgrades them to LevelChunks.
 */
public final class BlockVolumeAttachments {

    public static final Capability<Storage> CAPABILITY = CapabilityManager.get(new CapabilityToken<>() {});

    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(
            TWCore.MOD_ID, "block_volume_chunk_data");
    private static final String LEGACY_NBT_KEY = "tw_core:block_volume_chunk_data";
    private static final String FORGE_CAPS_NBT_KEY = "ForgeCaps";
    private static final String CAPABILITY_NBT_KEY = ID.toString();

    /** Data waiting for a LevelChunk Capability or a ProtoChunk -> LevelChunk transfer. */
    private static final Map<ChunkAccess, BlockVolumeChunkData> LEGACY = new WeakHashMap<>();
    /** Decoded records that conflict with authoritative Capability records. */
    private static final Map<ChunkAccess, BlockVolumeChunkData> PENDING_LEGACY = new WeakHashMap<>();
    /** Original NBT payloads that the current codec cannot decode. */
    private static final Map<ChunkAccess, Tag> UNDECODED_LEGACY = new WeakHashMap<>();

    /** Compound updates span all three weak maps and must be atomic with respect to chunk workers. */
    private static final Object DATA_LOCK = new Object();
    private static final Logger LOGGER = TWCore.LOGGER;

    private BlockVolumeAttachments() {
    }

    /** Resolve Forge's generation-time wrapper to the LevelChunk that owns its Capability. */
    private static ChunkAccess capabilityChunk(ChunkAccess chunk) {
        return chunk instanceof ImposterProtoChunk imposter ? imposter.getWrapped() : chunk;
    }

    private static void clearPendingForSupersededMasters(@Nullable BlockVolumeChunkData previous,
                                                          @Nullable BlockVolumeChunkData replacement,
                                                          ChunkAccess chunk) {
        BlockVolumeChunkData pending = PENDING_LEGACY.get(chunk);
        if (pending == null || pending.isEmpty()) return;

        // Only master positions whose authoritative value actually changed are superseded.
        java.util.Map<net.minecraft.core.BlockPos, BlockVolume> before = new java.util.HashMap<>();
        java.util.Map<net.minecraft.core.BlockPos, BlockVolume> after = new java.util.HashMap<>();
        if (previous != null) for (BlockVolume volume : previous.volumes()) before.put(volume.masterPos(), volume);
        if (replacement != null) for (BlockVolume volume : replacement.volumes()) after.put(volume.masterPos(), volume);
        java.util.Set<net.minecraft.core.BlockPos> changed = new java.util.HashSet<>();
        changed.addAll(before.keySet());
        changed.addAll(after.keySet());
        changed.removeIf(pos -> java.util.Objects.equals(before.get(pos), after.get(pos)));
        if (changed.isEmpty()) return;

        List<BlockVolume> keep = new ArrayList<>(pending.volumes());
        keep.removeIf(candidate -> changed.contains(candidate.masterPos()));
        if (keep.isEmpty()) PENDING_LEGACY.remove(chunk);
        else PENDING_LEGACY.put(chunk, new BlockVolumeChunkData(keep));
    }

    @Nullable
    public static BlockVolumeChunkData get(ChunkAccess chunk) {
        ChunkAccess owner = capabilityChunk(chunk);
        synchronized (DATA_LOCK) {
            if (owner instanceof LevelChunk level) {
                BlockVolumeChunkData attached = level.getCapability(CAPABILITY)
                        .resolve().map(Storage::data).orElse(null);
                return attached != null ? attached : LEGACY.get(owner);
            }
            return LEGACY.get(owner);
        }
    }

    public static BlockVolumeChunkData getOrEmpty(ChunkAccess chunk) {
        BlockVolumeChunkData data = get(chunk);
        return data == null ? BlockVolumeChunkData.EMPTY : data;
    }

    public static void set(ChunkAccess chunk, @Nullable BlockVolumeChunkData data) {
        ChunkAccess owner = capabilityChunk(chunk);
        synchronized (DATA_LOCK) {
            BlockVolumeChunkData previous = get(owner);
            clearPendingForSupersededMasters(previous, data, owner);
            if (owner instanceof LevelChunk level) {
                boolean stored = level.getCapability(CAPABILITY).resolve().map(storage -> {
                    storage.set(data);
                    return true;
                }).orElse(false);
                if (stored) {
                    LEGACY.remove(owner);
                    level.setUnsaved(true);
                } else if (data == null || data.isEmpty()) {
                    LEGACY.remove(owner);
                } else {
                    LEGACY.put(owner, data);
                }
            } else if (data == null || data.isEmpty()) {
                LEGACY.remove(owner);
            } else {
                LEGACY.put(owner, data);
            }
        }
    }

    /** Atomically read-modify-write one chunk snapshot under DATA_LOCK. */
    public static void mutate(ChunkAccess chunk, UnaryOperator<BlockVolumeChunkData> mutation) {
        ChunkAccess owner = capabilityChunk(chunk);
        synchronized (DATA_LOCK) {
            BlockVolumeChunkData previous = get(owner);
            BlockVolumeChunkData base = previous == null ? BlockVolumeChunkData.EMPTY : previous;
            BlockVolumeChunkData replacement = mutation.apply(base);
            if (replacement == null || replacement.isEmpty()) replacement = null;
            if (java.util.Objects.equals(previous, replacement)) return;
            final BlockVolumeChunkData next = replacement;
            clearPendingForSupersededMasters(previous, next, owner);
            if (owner instanceof LevelChunk level) {
                boolean stored = level.getCapability(CAPABILITY).resolve().map(storage -> {
                    storage.set(next);
                    return true;
                }).orElse(false);
                if (stored) {
                    LEGACY.remove(owner);
                    level.setUnsaved(true);
                } else if (next == null) LEGACY.remove(owner);
                else LEGACY.put(owner, next);
            } else if (next == null) LEGACY.remove(owner);
            else LEGACY.put(owner, next);
        }
    }

    /** Transfer generation-stage data when Forge upgrades a ProtoChunk to a LevelChunk. */
    public static void transfer(ChunkAccess from, ChunkAccess to) {
        final ChunkAccess target = capabilityChunk(to);
        synchronized (DATA_LOCK) {
            BlockVolumeChunkData incoming = appendDistinct(LEGACY.get(target), LEGACY.get(from));
            if (incoming != null && !incoming.isEmpty()) {
                if (target instanceof LevelChunk level) {
                    boolean transferred = level.getCapability(CAPABILITY).resolve().map(storage -> {
                        BlockVolumeDataMerger.Result result = BlockVolumeDataMerger.merge(storage.data(), incoming);
                        if (result.accepted() != null && !result.accepted().equals(storage.data())) {
                            storage.set(result.accepted());
                        }
                        if (result.hasConflicts()) {
                            PENDING_LEGACY.put(target, appendDistinct(PENDING_LEGACY.get(target), result.conflicts()));
                        }
                        level.setUnsaved(true);
                        return true;
                    }).orElse(false);

                    if (transferred) {
                        LEGACY.remove(from);
                        LEGACY.remove(target);
                    } else {
                        LEGACY.put(target, incoming);
                        LEGACY.remove(from);
                    }
                } else {
                    LEGACY.put(target, incoming);
                    LEGACY.remove(from);
                }
            }

            BlockVolumeChunkData pending = appendDistinct(PENDING_LEGACY.get(target), PENDING_LEGACY.remove(from));
            if (pending == null || pending.isEmpty()) {
                PENDING_LEGACY.remove(target);
            } else {
                PENDING_LEGACY.put(target, pending);
            }

            Tag sourceUndecoded = UNDECODED_LEGACY.remove(from);
            if (sourceUndecoded != null) {
                Tag targetUndecoded = UNDECODED_LEGACY.get(target);
                if (targetUndecoded == null) {
                    UNDECODED_LEGACY.put(target, sourceUndecoded.copy());
                } else if (!targetUndecoded.equals(sourceUndecoded)) {
                    LOGGER.error("Two different undecodable BlockVolume payloads met while upgrading chunk {}; " +
                            "retaining the target payload rather than silently overwriting it", target.getPos());
                }
            }
        }
    }

    /** Append exact-distinct records without dropping different shapes at one master position. */
    @Nullable
    private static BlockVolumeChunkData appendDistinct(@Nullable BlockVolumeChunkData first,
                                                       @Nullable BlockVolumeChunkData second) {
        if (first == null || first.isEmpty()) return second;
        if (second == null || second.isEmpty()) return first;

        List<BlockVolume> combined = new ArrayList<>(first.volumes());
        for (BlockVolume candidate : second.volumes()) {
            if (!combined.contains(candidate)) combined.add(candidate);
        }
        return new BlockVolumeChunkData(combined);
    }

    /** Read the pre-Capability root-NBT format; migration waits until the LevelChunk exists. */
    public static void onLegacyChunkDataLoad(ChunkDataEvent.Load event) {
        ChunkAccess chunk = capabilityChunk(event.getChunk());
        Tag rootTag = event.getData().get(LEGACY_NBT_KEY);
        CompoundTag forgeCaps = event.getData().getCompound(FORGE_CAPS_NBT_KEY);
        Tag capabilityTag = forgeCaps.get(CAPABILITY_NBT_KEY);

        synchronized (DATA_LOCK) {
            // Decode both sources independently. A valid root payload must not hide a corrupt
            // Forge Capability payload (or vice versa).
            if (rootTag != null) {
                if (rootTag instanceof CompoundTag compound && compound.isEmpty()) {
                    LEGACY.remove(chunk);
                    PENDING_LEGACY.remove(chunk);
                    UNDECODED_LEGACY.remove(chunk);
                } else {
                    BlockVolumeChunkData rootData = decode(rootTag);
                    if (rootData == null) UNDECODED_LEGACY.put(chunk, rootTag.copy());
                    else if (!rootData.isEmpty()) LEGACY.put(chunk, rootData);
                }
            }
            if (capabilityTag != null && !(capabilityTag instanceof CompoundTag compound && compound.isEmpty())) {
                if (decode(capabilityTag) == null) {
                    Tag existing = UNDECODED_LEGACY.get(chunk);
                    if (existing == null) UNDECODED_LEGACY.put(chunk, capabilityTag.copy());
                    else if (!existing.equals(capabilityTag)) {
                        LOGGER.error("Both root and ForgeCaps BlockVolume payloads are undecodable for chunk {}; " +
                                "retaining the root payload and logging the ForgeCaps payload: {}", chunk.getPos(), capabilityTag);
                    }
                }
            }
        }
    }

    /**
     * Preserve ProtoChunk fallback and unresolved legacy data in the root NBT.
     * Do not migrate a LevelChunk from this callback: Forge may already have serialized ForgeCaps
     * before posting ChunkDataEvent.Save. Migration here followed by removal of the legacy key
     * could lose the data for that save. Migration instead occurs on ChunkEvent.Load or transfer.
     */
    public static void onLegacyChunkDataSave(ChunkDataEvent.Save event) {
        synchronized (DATA_LOCK) {
            event.getData().remove(LEGACY_NBT_KEY);
            writeLegacyPayload(event.getChunk(), event.getData());
        }
    }

    /** Move decoded legacy data into the LevelChunk Capability once the attachment is available. */
    public static boolean migrateLegacyData(ChunkAccess chunk) {
        final ChunkAccess owner = capabilityChunk(chunk);
        if (!(owner instanceof LevelChunk level)) return false;

        synchronized (DATA_LOCK) {
            BlockVolumeChunkData incoming = appendDistinct(LEGACY.get(owner), PENDING_LEGACY.get(owner));
            if (incoming == null) {
                // An undecodable payload must remain in root NBT; absence of decoded records is
                // not evidence that migration succeeded.
                return UNDECODED_LEGACY.get(owner) == null;
            }

            boolean migrated = level.getCapability(CAPABILITY).resolve().map(storage -> {
                BlockVolumeChunkData current = storage.data();
                BlockVolumeDataMerger.Result result = BlockVolumeDataMerger.merge(current, incoming);
                if (result.accepted() != null && !result.accepted().equals(current)) {
                    storage.set(result.accepted());
                    level.setUnsaved(true);
                }

                LEGACY.remove(owner);
                if (!result.hasConflicts()) {
                    PENDING_LEGACY.remove(owner);
                    // Even identical data must dirty the chunk: the old root-NBT key is
                    // removed by the next save and must not remain on disk indefinitely.
                    level.setUnsaved(true);
                    return true;
                }

                // Revisit unresolved shapes on later chunk saves/loads. Never overwrite either
                // version merely because both claim the same master position.
                PENDING_LEGACY.put(owner, result.conflicts());
                LOGGER.warn("Kept {} conflicting legacy BlockVolume record(s) in chunk {} during migration",
                        result.conflicts().volumes().size(), owner.getPos());
                return false;
            }).orElse(false);
            return migrated;
        }
    }

    private static void writeLegacyPayload(ChunkAccess chunk, CompoundTag target) {
        synchronized (DATA_LOCK) {
            BlockVolumeChunkData data = appendDistinct(PENDING_LEGACY.get(chunk), LEGACY.get(chunk));
            if (data != null) {
                Tag encoded = encode(data);
                if (encoded != null) {
                    target.put(LEGACY_NBT_KEY, encoded);
                    return;
                }
            }

            Tag undecoded = UNDECODED_LEGACY.get(chunk);
            if (undecoded != null) target.put(LEGACY_NBT_KEY, undecoded.copy());
        }
    }

    public static void registerCapability(RegisterCapabilitiesEvent event) {
        event.register(Storage.class);
    }

    public static void attach(AttachCapabilitiesEvent<LevelChunk> event) {
        Storage storage = new Storage();
        event.addCapability(ID, storage);
        event.addListener(storage::invalidate);
    }

    /** Kept as an explicit initialization hook to mirror the Fabric attachment registration API. */
    public static void registerAll() {
    }

    public static final class Storage implements net.minecraftforge.common.capabilities.ICapabilitySerializable<CompoundTag> {
        private volatile BlockVolumeChunkData data;
        private volatile LazyOptional<Storage> optional = LazyOptional.of(() -> this);

        @Nullable
        BlockVolumeChunkData data() {
            return data;
        }

        void set(@Nullable BlockVolumeChunkData data) {
            this.data = data == null || data.isEmpty() ? null : data;
        }

        void invalidate() {
            LazyOptional<Storage> old = optional;
            old.invalidate();
            // Capability providers may be revived by Forge; a fresh LazyOptional is required
            // because an invalidated LazyOptional cannot become valid again.
            optional = LazyOptional.of(() -> this);
        }

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> capability, net.minecraft.core.Direction side) {
            return capability == CAPABILITY ? optional.cast() : LazyOptional.empty();
        }

        @Override
        public CompoundTag serializeNBT() {
            BlockVolumeChunkData snapshot = data;
            if (snapshot == null || snapshot.isEmpty()) return new CompoundTag();
            Tag encoded = encode(snapshot);
            return encoded instanceof CompoundTag compound ? compound : new CompoundTag();
        }

        @Override
        public void deserializeNBT(CompoundTag tag) {
            data = decode(tag);
        }
    }

    @Nullable
    private static Tag encode(BlockVolumeChunkData data) {
        return BlockVolumeChunkData.CODEC.encodeStart(NbtOps.INSTANCE, data)
                .resultOrPartial(error -> LOGGER.warn("Failed to encode block volume data: {}", error))
                .orElse(null);
    }

    @Nullable
    private static BlockVolumeChunkData decode(@Nullable Tag tag) {
        if (tag == null || (tag instanceof CompoundTag compound && compound.isEmpty())) return null;
        com.mojang.serialization.DataResult<BlockVolumeChunkData> result =
                BlockVolumeChunkData.CODEC.parse(NbtOps.INSTANCE, tag);
        if (result.error().isPresent()) {
            LOGGER.error("Rejected incomplete BlockVolume payload (no partial decode will be accepted). Error: {}; original NBT: {}",
                    result.error().get().message(), tag);
            return null;
        }
        return result.result().orElse(null);
    }
}
