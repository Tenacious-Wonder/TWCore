package org.twcore.blockvolume;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import org.twcore.api.blockvolume.BlockVolume;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Merges chunk snapshots while preserving ambiguous records instead of silently dropping them.
 * Existing capability data is authoritative; incoming legacy records are accepted only when
 * their master position is unused or they are exact duplicates.
 */
final class BlockVolumeDataMerger {
    private BlockVolumeDataMerger() {
    }

    static Result merge(@Nullable BlockVolumeChunkData current, BlockVolumeChunkData incoming) {
        List<BlockVolume> accepted = new ArrayList<>();
        List<BlockVolume> conflicts = new ArrayList<>();
        Map<BlockPos, List<BlockVolume>> byMaster = new HashMap<>();

        if (current != null) {
            for (BlockVolume volume : current.volumes()) {
                accepted.add(volume);
                byMaster.computeIfAbsent(volume.masterPos(), ignored -> new ArrayList<>()).add(volume);
            }
        }

        for (BlockVolume candidate : incoming.volumes()) {
            List<BlockVolume> existing = byMaster.get(candidate.masterPos());
            if (existing == null) {
                accepted.add(candidate);
                byMaster.computeIfAbsent(candidate.masterPos(), ignored -> new ArrayList<>()).add(candidate);
            } else if (!existing.contains(candidate) && !conflicts.contains(candidate)) {
                // Keep every distinct shape for this master position in the legacy payload.
                // In particular, do not drop a second conflicting record merely because the
                // capability was empty when the first legacy record was considered.
                conflicts.add(candidate);
            }
            // Exact duplicates are already represented by the authoritative record.
        }

        return new Result(toDataOrNull(accepted), toDataOrNull(conflicts));
    }

    @Nullable
    private static BlockVolumeChunkData toDataOrNull(List<BlockVolume> volumes) {
        return volumes.isEmpty() ? null : new BlockVolumeChunkData(volumes);
    }

    record Result(@Nullable BlockVolumeChunkData accepted, @Nullable BlockVolumeChunkData conflicts) {
        boolean hasConflicts() {
            return conflicts != null && !conflicts.isEmpty();
        }
    }
}
