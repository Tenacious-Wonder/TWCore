package org.twcore.blockvolume;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.twcore.testutil.MinecraftTestBootstrap;
import org.twcore.api.blockvolume.BlockRange;
import org.twcore.api.blockvolume.BlockVolume;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class BlockVolumeDataMergerTest {

    @BeforeAll
    static void bootstrapMinecraftRegistries() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void legacyMergePreservesDifferentShapesWithTheSameMasterWhenCapabilityIsEmpty() {
        BlockPos master = new BlockPos(4, 5, 6);
        TestVolume first = new TestVolume(master, "1x1x1");
        TestVolume conflicting = new TestVolume(master, "2x1x1");

        BlockVolumeDataMerger.Result result = BlockVolumeDataMerger.merge(
                null, new BlockVolumeChunkData(List.of(first, conflicting)));

        assertEquals(List.of(first), result.accepted().volumes());
        assertEquals(List.of(conflicting), result.conflicts().volumes());
    }

    @Test
    void existingCapabilityShapeWinsAndConflictingLegacyShapeIsRetained() {
        BlockPos master = new BlockPos(4, 5, 6);
        TestVolume current = new TestVolume(master, "2x1x1");
        TestVolume legacy = new TestVolume(master, "1x1x1");

        BlockVolumeDataMerger.Result result = BlockVolumeDataMerger.merge(
                new BlockVolumeChunkData(List.of(current)), new BlockVolumeChunkData(List.of(legacy)));

        assertEquals(List.of(current), result.accepted().volumes());
        assertEquals(List.of(legacy), result.conflicts().volumes());
    }

    @Test
    void exactLegacyDuplicatesAreNotCopiedIntoCapabilityTwice() {
        TestVolume volume = new TestVolume(new BlockPos(4, 5, 6), "2x1x1");

        BlockVolumeDataMerger.Result result = BlockVolumeDataMerger.merge(
                new BlockVolumeChunkData(List.of(volume)), new BlockVolumeChunkData(List.of(volume)));

        assertEquals(List.of(volume), result.accepted().volumes());
        assertNull(result.conflicts());
    }

    @Test
    void incomingShapeAlreadyPresentAmongExistingSameMasterRecordsIsNotMarkedConflicting() {
        BlockPos master = new BlockPos(4, 5, 6);
        TestVolume first = new TestVolume(master, "1x1x1");
        TestVolume second = new TestVolume(master, "2x1x1");

        BlockVolumeDataMerger.Result result = BlockVolumeDataMerger.merge(
                new BlockVolumeChunkData(List.of(first, second)), new BlockVolumeChunkData(List.of(second)));

        assertEquals(List.of(first, second), result.accepted().volumes());
        assertNull(result.conflicts());
    }

    @Test
    void legacyRecordsAtDifferentMasterPositionsAreMerged() {
        TestVolume first = new TestVolume(new BlockPos(1, 2, 3), "1x1x1");
        TestVolume second = new TestVolume(new BlockPos(17, 2, 3), "2x1x1");

        BlockVolumeDataMerger.Result result = BlockVolumeDataMerger.merge(
                new BlockVolumeChunkData(List.of(first)), new BlockVolumeChunkData(List.of(second)));

        assertEquals(List.of(first, second), result.accepted().volumes());
        assertNull(result.conflicts());
    }

    private record TestVolume(BlockPos masterPos, String shape) implements BlockVolume {
        @Override public Block baseBlock() { return null; }
        @Override public BlockRange range() { return null; }
        @Override public BlockPos endPos() { return masterPos; }
        @Override public int getVolume() { return 1; }
        @Override public boolean containsWorldPos(BlockPos worldPos) { return masterPos.equals(worldPos); }
        @Override public BlockPos getWorldPos(int relativeX, int relativeY, int relativeZ) { return masterPos; }
        @Override public BlockPos getWorldPos(BlockPos relativePos) { return masterPos; }
        @Override public BlockPos getRelativePosFromWorld(BlockPos worldPos) { return BlockPos.ZERO; }
        @Override public boolean checkIntegrity(LevelReader world) { return true; }
        @Override public CompoundTag toNbt() { return new CompoundTag(); }
    }
}
