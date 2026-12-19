# Round 9 — Capability lifecycle and BlockVolume mutation audit

## Changes in this candidate

1. `Storage` now replaces its invalidated `LazyOptional` with a fresh instance. An invalidated LazyOptional itself cannot be revived; future `getCapability` calls receive the new instance.
2. `BlockVolumeAttachments.mutate` performs read/modify/write while holding the same `DATA_LOCK` used by `get`/`set`, and updates the Capability/legacy snapshot before releasing it. `BlockVolumeManager.writeVolumeToChunk` and `removeVolumeFromChunk` use this API.
3. A fully consumed legacy payload marks its LevelChunk unsaved even when the decoded records were identical to the existing Capability data. This ensures the old root-NBT key is removed by a subsequent save.
4. Pending conflict cleanup now computes the exact set of master positions whose authoritative value changed (including insertion when there was no previous Capability snapshot). It removes pending entries only for those master positions; unrelated pending conflicts remain.
5. `ServerStoppedEvent` clears both deferred BlockVolume queues/sets so queued records cannot retain ServerLevel references across server sessions.
6. Added GameTests for Capability re-resolution after invalidation and for the real `Level#setBlockState` path: place two registered blocks, verify their merged volume, replace one with air, and verify the remaining block's volume is rebuilt.

## Notes on the block-break test

The test uses `GameTestHelper.setBlock(..., Blocks.AIR)`, which calls the world block-state mutation path used by ordinary breaking. The project's Level#setBlockState mixin is expected to route this through `BlockVolumeEvents.onBlockChanged`; this is more representative than directly calling `rebuildBlockVolume`. It is still a simulated block-state replacement, not a player attack/tool/loot test. A player-driven test would require a GameTest player and interaction setup, and is not necessary to verify the event-to-rebuild path itself.

## Tests not safely represented as simple unit tests

- Exact pending-conflict retention requires constructing Forge chunk Capability state plus multiple colliding legacy payloads. The implementation is centralized under `DATA_LOCK`, but a dedicated GameTest should inject two pending masters, supersede one, and verify the other remains serialized. This candidate does not claim that scenario is independently runtime-verified.
- Identical legacy migration dirty-state behavior requires exercising `ChunkDataEvent.Load`/save with both root NBT and ForgeCaps, then inspecting the chunk dirty flag and saved root tag. This is best tested in a Forge GameTest or integration harness, not a plain JUnit test.
- ServerStopped queue cleanup is event lifecycle behavior; direct unit access to private static queues would couple tests to implementation. Validate by queuing a chunk, stopping the server, and checking via a test hook or weak-reference/heap test that no old ServerLevel is retained. The production event handler clears both collections.

## Remaining verification

This source candidate has not been built in the current environment: Gradle wrapper bootstrap attempted to resolve `services.gradle.org`, but DNS/network access was unavailable. Run `test`, `build`, `runGameTestServer`, and the persistent-world probe suite in the independent Windows copy before treating round9 as accepted.
