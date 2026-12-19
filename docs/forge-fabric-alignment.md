# Forge / Fabric 1.20.1 alignment notes

## Shared behavior target

The Fabric 1.0.5 source on `master` is the behavioral reference. The Forge implementation should expose the same TW Core concepts and preserve the same observable behavior unless the loader APIs force a documented timing or lifecycle difference.

## BlockVolume chunk-data lifecycle

### Fabric

Fabric stores `BlockVolumeChunkData` through a persistent chunk attachment using `BlockVolumeChunkData.CODEC`.

### Forge

Forge uses a `LevelChunk` Capability for live data. Generation-stage `ChunkAccess` / `ProtoChunk` objects cannot rely on that LevelChunk Capability, so the Forge side keeps a weak-keyed temporary snapshot until the chunk is upgraded. `LevelChunkTransferMixin` transfers that snapshot during ProtoChunk-to-LevelChunk construction.

The legacy root-NBT key remains `tw_core:block_volume_chunk_data` so older Forge working snapshots can be read. The save listener writes fallback / unresolved data back to that key. It deliberately does not move data into the Capability from `ChunkDataEvent.Save`, because Forge may already have serialized `ForgeCaps` before that event; removing the root key at that point could lose data for the current save.

Migration policy:

- Existing Capability data is authoritative.
- Exact duplicate legacy records are deduplicated.
- Legacy records at unused master positions are migrated.
- Different shapes sharing one `masterPos` are retained in a separate pending legacy payload rather than silently overwriting either shape.
- Payloads the current codec cannot decode are copied verbatim and written back, allowing a later version to recover them.
- Compound updates across the weak maps are synchronized; the Capability snapshot is immutable and safely published.

## Public API parity adjustments

- `TwEvent` mirrors Fabric's `Event` surface (`register`, phased `register`, `invoker`) and stable phase ordering. Its default phase identifier matches Fabric's `Event.DEFAULT_PHASE` (`fabric:default`). The invoker is cached and invalidated when listeners are registered.
- Forge `ContainerSettings` retains Supplier overloads for `DeferredRegister` while also exposing direct `Item` / `SoundEvent` overloads matching the Fabric-facing construction pattern.
- Forge `ContainerTypes.registerContainerType` supports both a direct instance and a Supplier, matching the Fabric helper's intent while respecting deferred registration.
- The CubeBlockPile usage example uses the actual `.world(...)` builder method.

## Necessary loader-specific differences

- Yarn names (`World`, `Identifier`, `ItemStack`, etc.) map to Mojang/Forge names (`Level`, `ResourceLocation`, `ItemStack`, etc.).
- Fabric's persistent Attachment API maps to Forge Capability plus ProtoChunk fallback and transfer logic.
- Fabric's registry APIs map to Forge `DeferredRegister`, `RegistryObject`, and custom `IForgeRegistry` suppliers (`Contents`, `ContainerTypes`, and `TWRegistries`).
- Fabric client initializer / client and dedicated-server constructor mixins map to Forge `FMLClientSetupEvent` / `FMLCommonSetupEvent` lifecycle callbacks.
- Fabric model-loading callbacks map to Forge model events (`ModelEvent.RegisterAdditional` and related baking hooks).
- Fabric's player-damage mixin maps to Forge `PlayerDamageHandler`; the timing difference is documented below.
- Fabric's player-damage injection runs after armor/effect reduction and before absorption; Forge's `LivingHurtEvent` runs before armor reduction. Consequently, every modifier observes a different stage: a Forge `set` value is still subject to armor/effect reduction, while the Fabric hook's value is not. Consumers requiring identical final health loss must account for this loader-specific timing difference.
- Fabric lifecycle callbacks and Forge mod lifecycle events are dispatched through their respective loader mechanisms.

## Automated coverage added in this alignment pass

JUnit tests cover:

- immutable `BlockVolumeChunkData` snapshots;
- legacy merge behavior, exact duplicate handling, and conflicting-shape retention;
- cross-chunk coverage calculation, including negative coordinates;
- `TwEvent` phase order, undeclared phase rejection, and invoker-cache invalidation.

Forge GameTests cover:

- LevelChunk Capability attachment;
- writing and reading BlockVolume records;
- Capability NBT round-trip;
- empty Capability serialization;
- removal of a stored record.

## Verification still required on the Forge development environment

The source snapshot was reviewed and the pure merge/event algorithms were exercised with isolated Java checks. This environment does not contain the project's Gradle distribution or Forge dependency cache, and outbound DNS is unavailable, so it cannot execute ForgeGradle here. Before treating this alignment pass as release-verified, run from the project root with Java 17:

```powershell
.\gradlew.bat test --no-daemon
.\gradlew.bat build --no-daemon
.\gradlew.bat runGameTestServer --no-daemon
```

The CI workflow now runs `runGameTestServer` after `build`, so future CI runs exercise the runtime tests as well as compilation and JUnit tests.
