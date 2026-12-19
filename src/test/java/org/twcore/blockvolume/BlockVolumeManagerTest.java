package org.twcore.blockvolume;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import org.junit.jupiter.api.Test;
import org.twcore.api.blockvolume.BlockRange;
import org.twcore.api.blockvolume.BlockVolume;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BlockVolumeManagerTest {

    @Test
    void coveredChunksIncludesEveryChunkTouchedByCrossBoundaryVolume() {
        BlockVolume volume = new TestVolume(new BlockPos(15, 64, 15), 2, 1, 2);

        assertEquals(Set.of(
                new ChunkPos(0, 0), new ChunkPos(0, 1),
                new ChunkPos(1, 0), new ChunkPos(1, 1)),
                BlockVolumeManager.coveredChunks(volume));
    }

    @Test
    void coveredChunksUsesFloorDivisionForNegativeCoordinates() {
        BlockVolume volume = new TestVolume(new BlockPos(-1, 64, -1), 2, 1, 2);

        assertEquals(Set.of(
                new ChunkPos(-1, -1), new ChunkPos(-1, 0),
                new ChunkPos(0, -1), new ChunkPos(0, 0)),
                BlockVolumeManager.coveredChunks(volume));
    }

    private record TestVolume(BlockPos masterPos, int width, int height, int depth) implements BlockVolume {
        @Override public Block baseBlock() { return null; }
        @Override public BlockRange range() { return new BlockRange(masterPos, width, height, depth); }
        @Override public BlockPos endPos() { return range().end(); }
        @Override public int getVolume() { return range().volume(); }
        @Override public boolean containsWorldPos(BlockPos worldPos) { return range().contains(worldPos); }
        @Override public BlockPos getWorldPos(int relativeX, int relativeY, int relativeZ) {
            return masterPos.offset(relativeX, relativeY, relativeZ);
        }
        @Override public BlockPos getWorldPos(BlockPos relativePos) {
            return getWorldPos(relativePos.getX(), relativePos.getY(), relativePos.getZ());
        }
        @Override public BlockPos getRelativePosFromWorld(BlockPos worldPos) {
            return containsWorldPos(worldPos) ? worldPos.subtract(masterPos) : null;
        }
        @Override public boolean checkIntegrity(LevelReader world) { return true; }
        @Override public CompoundTag toNbt() { return new CompoundTag(); }
    }
}
