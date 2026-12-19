# Round 11 — GameTest isolation fix

`realBlockBreakRebuildsBlockVolume` now cleans both test cells in its `finally` block.

The cleanup uses `GameTestHelper#setBlock` with template-relative positions and runs while
`Blocks.STONE` is still registered. This deliberately exercises the normal block-change
and BlockVolume rebuild/removal path, so the surviving 1x1x1 volume created after the
simulated break is removed before another GameTest can share the chunk capability.

The registry entry is unregistered in a nested `finally`, ensuring cleanup is attempted
whether assertions pass or fail. No production code was changed in this round.

Validation requested: rerun `test`, `build`, and `runGameTestServer`; the expected GameTest
result is 3/3 passing, including `realBlockBreakRebuildsBlockVolume` and the previously
contaminated `capabilityStoresAndSerializesBlockVolume` test.
