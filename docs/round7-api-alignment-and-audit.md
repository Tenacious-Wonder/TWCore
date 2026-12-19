# Round 7 API alignment and audit notes

## TwEvent alignment

- Registering a listener in an undeclared, non-null phase creates that phase, matching Fabric Event.register semantics.
- `addPhaseOrdering(earlier, later)` creates unknown phases and applies ordering constraints.
- Cyclic constraints are not rejected. A warning is logged and a deterministic best-effort order is returned; unresolved phases retain insertion order. This follows Fabric's documented permissive behavior rather than imposing a stricter Forge-only exception.
- Listener registration and invoker cache invalidation are synchronized on the same monitor used by invoker reconstruction, preventing an old invoker from being published after a concurrent registration.

## Loader-specific API differences

Forge registry helpers expose `RegistryObject<T>` for deferred registration and registry-backed fields. Fabric's corresponding helpers and fields expose their registered values directly (`ContainerType`, `Content`, `SoundEvent`, etc.). These return types cannot be made source-identical without changing the loader registration model. Treat this as an intentional loader-specific difference; shared call sites should use loader-neutral abstractions or resolve Forge registry objects with `.get()` at the platform boundary.

## Serialization formats

`BlockVolume.toNbt()/fromNbt()` and `BlockVolume.CODEC` are distinct formats with different key names and purposes. They are not interchangeable. Do not pass the output of one format to the other decoder. Any cross-format migration must explicitly translate fields and validate the complete payload.

## Documentation corrections

- Forge registrar documentation should not reference `TwCoreRegisterEvent.TW_CORE_REGISTRAR` as an available Forge field.
- Forge examples use `ItemStack#is`, not Yarn's `ItemStack#isOf`.
- `IntPropertyManager` links should refer to `IntegerProperty`.

## Remaining audit items (not claimed fixed)

1. `LazyOptional` invalidation/revival lifecycle: verify whether the provider must recreate its optional after revival.
2. Chunk data get-modify-set operations: assess atomicity under concurrent writers and introduce a single locked mutation API if needed.
3. Identical legacy migration dirty marking: verify whether clearing legacy NBT must mark the chunk unsaved.
4. `PENDING_LEGACY` supersession cleanup: narrow cleanup to records actually superseded rather than clearing every pending entry sharing a master position without checking payload identity.
5. Static deferred queue lifecycle: clear per-level queued work on server stop/unload to avoid retaining old `ServerLevel` references.

These remaining items require targeted lifecycle/concurrency tests and are not represented as completed by this document.
