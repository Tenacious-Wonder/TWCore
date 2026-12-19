package org.twcore.blockvolume;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.twcore.TWCore;
import org.twcore.api.blockvolume.BlockRange;
import org.twcore.api.blockvolume.BlockVolume;
import org.twcore.api.blockvolume.BlockVolumeRegistry;


/** Runtime checks for the Forge chunk attachment path. */
@GameTestHolder(TWCore.MOD_ID)
public final class BlockVolumeGameTests {

    private BlockVolumeGameTests() {
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void capabilityStoresAndSerializesBlockVolume(GameTestHelper helper) {
        BlockPos master = helper.absolutePos(new BlockPos(1, 1, 1));
        LevelChunk chunk = helper.getLevel().getChunkAt(master);
        BlockVolume volume = BlockVolume.of(Blocks.STONE, new BlockRange(master, 2, 1, 1));

        BlockVolumeManager.writeVolumeToChunk(chunk, volume);
        BlockVolume found = BlockVolumeManager.findInChunk(chunk, master);
        if (!volume.equals(found)) {
            throw new AssertionError("BlockVolume was not readable from the LevelChunk Capability");
        }

        CompoundTag serialized = chunk.getCapability(BlockVolumeAttachments.CAPABILITY)
                .resolve().orElseThrow(() -> new AssertionError("BlockVolume Capability is not attached"))
                .serializeNBT();
        if (serialized.isEmpty()) {
            throw new AssertionError("Non-empty BlockVolume data serialized to an empty tag");
        }

        BlockVolumeAttachments.Storage restored = new BlockVolumeAttachments.Storage();
        restored.deserializeNBT(serialized);
        if (!serialized.equals(restored.serializeNBT())) {
            throw new AssertionError("BlockVolume Capability NBT did not round-trip");
        }

        BlockVolumeManager.removeVolumeFromChunk(chunk, volume);
        if (BlockVolumeManager.findInChunk(chunk, master) != null) {
            throw new AssertionError("BlockVolume remained after removal");
        }

        CompoundTag emptyPayload = chunk.getCapability(BlockVolumeAttachments.CAPABILITY)
                .resolve().orElseThrow(() -> new AssertionError("BlockVolume Capability was invalidated too early"))
                .serializeNBT();
        if (!emptyPayload.isEmpty()) {
            throw new AssertionError("An unused BlockVolume Capability should serialize an empty payload");
        }

        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void capabilityCanBeResolvedAfterInvalidation(GameTestHelper helper) {
        BlockVolumeAttachments.Storage storage = new BlockVolumeAttachments.Storage();
        if (!storage.getCapability(BlockVolumeAttachments.CAPABILITY, null).isPresent()) {
            throw new AssertionError("Initial Capability was not present");
        }
        storage.invalidate();
        if (!storage.getCapability(BlockVolumeAttachments.CAPABILITY, null).isPresent()) {
            throw new AssertionError("Capability did not provide a fresh LazyOptional after invalidation");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void realBlockBreakRebuildsBlockVolume(GameTestHelper helper) {
        // GameTestHelper#setBlock expects template-relative coordinates and applies
        // absolutePos internally. Clear the test cells first so a reused test area
        // cannot inherit stale blocks or BlockVolume records.
        BlockPos firstRelative = new BlockPos(1, 1, 1);
        BlockPos secondRelative = new BlockPos(2, 1, 1);
        BlockPos first = helper.absolutePos(firstRelative);
        BlockPos second = helper.absolutePos(secondRelative);
        BlockVolume staleFirst = BlockVolumeManager.findBlockVolume(helper.getLevel(), first);
        if (staleFirst != null) {
            BlockVolumeManager.removeBlockVolume((ServerLevel) helper.getLevel(), staleFirst);
        }
        BlockVolume staleSecond = BlockVolumeManager.findBlockVolume(helper.getLevel(), second);
        if (staleSecond != null && !staleSecond.equals(staleFirst)) {
            BlockVolumeManager.removeBlockVolume((ServerLevel) helper.getLevel(), staleSecond);
        }
        helper.setBlock(firstRelative, Blocks.AIR);
        helper.setBlock(secondRelative, Blocks.AIR);

        BlockVolumeRegistry.register(Blocks.STONE);
        try {
            helper.setBlock(firstRelative, Blocks.STONE);
            helper.setBlock(secondRelative, Blocks.STONE);

            BlockVolume before = BlockVolumeManager.findBlockVolume(helper.getLevel(), first);
            if (before == null || !before.containsWorldPos(second)) {
                throw new AssertionError("Placing registered blocks did not create/merge a BlockVolume");
            }

            // Exercise the same Level#setBlockState mixin path used by ordinary block breaking.
            helper.setBlock(firstRelative, Blocks.AIR);
            BlockVolume remaining = BlockVolumeManager.findBlockVolume(helper.getLevel(), second);
            if (remaining == null || remaining.containsWorldPos(first)
                    || !remaining.containsWorldPos(second)) {
                throw new AssertionError("Breaking one block did not rebuild the remaining BlockVolume");
            }
            if (BlockVolumeManager.findBlockVolume(helper.getLevel(), first) != null) {
                throw new AssertionError("Broken position still belongs to a BlockVolume");
            }
        } finally {
            // Remove the surviving cell through the normal block-change path while STONE
            // is still registered. This also removes the 1x1x1 BlockVolume rebuilt above,
            // preventing this test from contaminating the next test's shared chunk capability.
            try {
                helper.setBlock(firstRelative, Blocks.AIR);
                helper.setBlock(secondRelative, Blocks.AIR);
            } finally {
                BlockVolumeRegistry.unregister(Blocks.STONE);
            }
        }
        helper.succeed();
    }

}
