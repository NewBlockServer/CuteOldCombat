# CuteOldCombat

> A drop-in Paper plugin that restores 1.8-style combat behavior by patching the server via dynamic Java agent attach.
>
> **This fork targets Paper and Paper forks (Leaf etc.), not Folia**: it uses the standard
> Bukkit scheduler instead of the Folia region-scheduler API, which is absent from some
> Paper forks and made `player.getScheduler()` throw `NoClassDefFoundError` there.

## ModerArena fork — per-player 1.8.8 mode

This local fork is maintained for **Paper 26.3 / ModerArena**. It keeps the 26.3 adapter
only (`settings.gradle`) and adds a per-player switch so a single kit can use 1.8.8 combat
without turning the whole server into 1.8:

- `me.liuyingowo.oldcombat.api.CuteOldCombatAPI` — stable reflective API for other plugins:
  `isAvailable()`, `setPerPlayerMode(boolean)`, `setLegacy(Player, boolean)`,
  `setLegacy(UUID, boolean)`, `clearAll()`.
- `LegacyPlayerBridge` (injected into the server class loader) stores the per-player UUID
  set; every v26_3 advice checks the attacker / victim UUID before applying the legacy
  formula. Environmental (non-player) knockback stays vanilla in per-player mode.
- In per-player mode a targeted player always receives the complete suite (legacy
  knockback, no attack cooldown, no sweep, sprint criticals, 3.0 reach, sword blocking,
  modern attack sounds suppressed), independently of the global config toggles.
- Attack speed (`ATTACK_SPEED`, the 1.9 attack interval) is re-asserted once per second
  for every target, so respawns / dimension changes / other attribute plugins cannot
  leave a 1.8.8 fighter with the modern attack interval. `debug: true` logs the effective
  value (`[Legacy] <player> 1.8.8 attack-speed=...`) when a target starts.
- Patch-level server updates (e.g. 26.3.1) automatically reuse the 26.3 adapter.

Build: `./gradlew.bat :core:plugin:shadowJar` → `build/libs/CuteOldCombat.jar`.
**A full server restart is required after updating this jar** (the bridge classes are
injected into the server class loader and are not replaced by a hot reload).

## Features
- 取消攻击冷却
- 战斗相关 Attribute 调整
- 禁用横扫攻击判定
- 禁用攻击/横扫音效
- 替换击退参数, 默认提供1.8原生击退参数
- 大部分选项可调整
- 支持 Patch / Knockback 设置热重载
- 插件支持热重载/热卸载
- 支持 Folia

## Warnings
这是一个侵入式插件.
由于直接作用于服务端底层, 请注意:

- 其他修改攻击、击退、伤害流程的插件可能与本插件冲突.
- 在不用-javaagent参数时, 工作方式依赖于动态Attach, 可能会出现意料之外的问题.

## Requirements
- Java 21+
- Paper / Paper-fork server
- JVM flags (Optional, choose one of the two):
```bash
-Djdk.attach.allowAttachSelf=true
-XX:+EnableDynamicAgentLoading
```
```bash
-javaagent:plugins/CuteOldCombat.jar
``` 

## Supported Versions
*注意: 此插件仅支持Paper/Folia, 目前无法在Bukkit/Spigot上运行.

当前代码中已经声明的版本：

| Minecraft | Adapter |
| --- | --- |
| 1.20.5 / 1.20.6 | `v1_20_R4` |
| 1.21.11 | `v1_21_R7` |
| 26.1.1 / 26.1.2 | `v26_1` |
| 26.2 | `v26_2` |

## Configuration

默认击退参数配置：

```yml
knockback:
  enabled: false
  horizontal: 1.0
  vertical: 0.4000000059604645
  vertical-limit: 0.4000000059604645
  friction: 0.5
  min-direction-length: 0.00001
  apply-resistance: true
```

`knockback.enabled` 默认为 `false`, 默认只处理攻击冷却、横扫攻击和攻击速度, 而不处理击退.

开启后，插件会更改 `LivingEntity#knockback`，按配置重新计算击退，并继续调用 Paper 的 `EntityKnockbackEvent`。
如果事件被其他插件取消，则击退也会被取消。

参数含义：

| Key | Meaning |
| --- | --- |
| `enabled` | 是否启用 NMS 击退替换 hook |
| `horizontal` | 传入击退强度的水平倍率 |
| `vertical` | 额外加入的垂直速度 |
| `vertical-limit` | 垂直速度上限 |
| `friction` | 添加击退前，对当前速度应用的摩擦系数 |
| `min-direction-length` | 忽略极小水平方向，避免异常方向向量 |
| `apply-resistance` | 是否应用实体的 knockback resistance 属性 |

### 许可证

本项目采用 GNU General Public License v3.0 许可证。
