## 1.20.1-1.0.5-forge

- 新增玩家身体部位判定：划分玩家身体为七个判定部位，弹射物按命中点判定，近战按攻击者与受击者的站位推定
- 新增命中部位事件：命中发生时给出命中记录，订阅方可挡下这次命中（弹射物被崩回、近战伤害取消）
- 新增玩家伤害结算事件：在伤害结算处通知订阅方，订阅方可改写本次结算使用的伤害值（Fabric 触发于护甲结算之后，Forge 触发于护甲结算之前）
- 新增事件阶段标识：订阅方可指定执行阶段（HIGHEST / HIGH / NORMAL / LOW / LOWEST）控制先后
- 新增攻击伤害判据 CombatDamageFilter：判断一次伤害是否属于被攻击
- 对齐 1.20.1 Fabric 主分支的 1.0.5 内容，并完成 Forge 端适配
- 加固 Forge 方块体区块附加数据生命周期：ProtoChunk 升级迁移、Capability 持久化、旧版根 NBT 兼容与不可解码数据保留
- 对同一 masterPos 的冲突旧记录采取保留策略，避免迁移时静默覆盖或丢弃结构数据
- 新增方块体数据合并、跨区块覆盖、事件阶段与 Forge GameTest 测试用例

---

## 1.20.1-1.0.4

- 新增方块体系统：以真实世界为准自动维护由同种方块构成的长方体结构，注册方块后即可查询归属，并自动处理合并与拆分
- 方块堆系统标记为废弃，请迁移到方块体系统
- 新增环境查询：动态温度与湿度查询，以及游戏日历、季节、昼夜的时刻查询
- 配置读取权威化：按配置类型读取时会校验注册状态，未注册或尚未加载直接报错，不再静默返回空值
- 流程系统增强：执行步骤前校验方块实体与步骤注册状态，无玩家推进时保证空安全
- 流程状态展示重构：新增详细状态输出，标准对象表示更清晰
- 新增内置默认模型规则类型
- 修复内容物玩家操作缺失的物品与数量访问器
- 修复解析物品为容器时的强引用问题
- 统一对外 API 文档格式与完整度；方块体 API 收敛为对外契约，容器内容物栈新增语义明确的比较方法

---

<!-- 维护说明（不会被发布出去）：
- 顶部标题必须与 gradle.properties 的 mod_version 一致；新增版本时把新段落插到文件顶部。
- 提取逻辑遇到本注释上方的 --- 即停止，因此每个版本段落后面都要保留这一行。
-->

## Round 6 – deferred Forge chunk-load reconciliation
- `ChunkEvent.Load` now only queues the dimension/chunk position.
- Migration and integrity reconciliation run during `ServerTickEvent` END phase, not on the proto-to-full future callback stack.
- Deferred tasks use `getChunkNow`; chunks unloaded before execution are skipped.
- Added `tools/verify-persistent-gametest.ps1` to run GameTest twice without cleaning the run directory.
- Requires independent Forge runtime validation; no claim of build or GameTest success is made here.
\n## Round 8 - TwEvent Fabric semantic alignment\n- Fixed stale unknown-phase assertion in TwEventTest.\n- Changed cyclic phase ordering from exception/rejection to warning plus deterministic best-effort ordering.\n- Added the missing round7 API alignment and audit document.\n