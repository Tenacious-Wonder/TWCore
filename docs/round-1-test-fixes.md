# 第 1 轮独立实测问题修复

## JUnit 注册表初始化

`BlockVolumeChunkData.CODEC` 引用了 `BlockVolume.CODEC`，而后者通过 `BuiltInRegistries.BLOCK.byNameCodec()` 访问内建注册表。纯 JUnit JVM 不会自动启动 Minecraft，因此测试必须在首次加载这些 CODEC 前调用 `SharedConstants.tryDetectVersion()` 和 `Bootstrap.bootStrap()`。

新增 `org.twcore.testutil.MinecraftTestBootstrap`，以同步、幂等方式初始化一次；在 `BlockVolumeDataMergerTest` 和 `BlockVolumeDecomposerTest` 的 `@BeforeAll` 中调用。生产代码未改变。

## Forge GameTest 模板

`@GameTestHolder("tw_core")` 会将类名作为默认模板前缀。`BlockVolumeGameTests` 中 `@GameTest(template = "empty")` 实际解析为 `tw_core:blockvolumegametests.empty`。

新增 `src/main/resources/data/tw_core/structures/blockvolumegametests.empty.snbt`，提供 3×3×3 的空气模板，供测试在空白结构中执行。

## 验证状态

此修复包尚未在本环境执行 Gradle 测试或 Forge GameTest。请在独立 Windows 副本中执行：

- `gradlew.bat test --no-daemon --console=plain`
- `gradlew.bat runGameTestServer --no-daemon --console=plain`
- `gradlew.bat build --no-daemon --console=plain`

逐项记录真实结果；若 GameTest 仍提示找不到模板，请提供完整异常和 `build/resources/main/data/tw_core/structures` 文件列表，以核对 Forge 资源解析路径。
