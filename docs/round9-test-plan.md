# Round 9 independent verification plan

Run in a fresh independent copy with the same JDK 17 / Gradle 8.8 / Forge 47.4.20 setup:

```powershell
.\gradlew.bat test --no-daemon --console=plain
.\gradlew.bat build --no-daemon --console=plain
.\gradlew.bat runGameTestServer --no-daemon --console=plain
```

Then run the seven existing lifecycle GameTests twice against the same `run` world. Also verify the newly added GameTests:

- `capabilityCanBeResolvedAfterInvalidation`
- `realBlockBreakRebuildsBlockVolume`

Recommended additional focused probes before release:

1. Two pending legacy masters in one chunk; supersede only one and assert the other remains in the root legacy payload.
2. Capability and root legacy payload contain identical records; migrate; assert `LevelChunk.isUnsaved()` and after save the legacy root key is absent.
3. Enqueue deferred chunk work, stop server, start another server/world; assert no old-level task is processed.
4. Concurrent writers mutate distinct master positions in the same chunk; assert both survive.

## Round 10 clarification: capability invalidation test scope

`capabilityCanBeResolvedAfterInvalidation` currently exercises `BlockVolumeAttachments.Storage`
 directly: it verifies that the storage creates a fresh `LazyOptional` after its own
`invalidate()` method is called. It does **not** exercise Forge's outer
`CapabilityProvider` lifecycle on a real `LevelChunk` (`invalidateCaps()` followed by
`reviveCaps()`). That integration path requires a real Forge chunk/provider lifecycle
and should be covered by a dedicated GameTest before claiming full provider-level
invalidate/revive compatibility.

## Round 10: real block-break GameTest coordinates

`GameTestHelper#setBlock` accepts template-relative coordinates and converts them to
absolute world coordinates internally. The real block placement/break test now passes
relative coordinates to `helper.setBlock`, while using `absolutePos` only for manager
lookups. It also clears any pre-existing BlockVolume records at the two test positions
and resets both cells to air before registering/placing stone, making the test robust
against reused test areas.
