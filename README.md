# PatchworkToolbox（缝合怪工具箱）

一个支持新版基岩版的 Toolbox 风格工具客户端：综合借鉴 Gatyo Client 的
NBT 合成思路和原 Toolbox 的改手持/改附魔，缝在开源客户端
[Lumina Client](https://github.com/TheProjectLumina/LuminaClient) 的
MITM 数据包中继底座上。手机上跑中继，Minecraft 连中继、中继连服务器，
所有功能都在数据包层实现，不改游戏内存、不需要 root，
因此不像原 Toolbox 那样每个游戏版本都要重找 native 偏移
（原 Toolbox 已停在 1.20.81）。

> **实测状态（2026-12-29）**：debug APK 已编译成功（4.1.8.2-patchwork3，图形菜单 4 页签版），但新功能**尚未真机实测**。patchwork2 已在真机打开过面板；用户 MC 1.19.51 打开游戏卡 42% 的问题**未确认修复**（见下方诊断入口），不要当作已解决。
> 下面的功能描述是数据包层原理，是否生效取决于服务端：
> 在信任客户端上报手持物品的服务端（如去反作弊的 Nukkit-MOT 无政府服）
> 理论生效；权威校验的服务器（原版 BDS、大多数公共服）会回滚/忽略。
> 请不要拿重要账号在不信任的服务器上测试。

## 图形菜单（主要用法）

进服后屏幕上会出现可拖动的悬浮「工具箱」按钮（模块 `NbtToolbox`
在 Misc 分类，默认开启；关掉模块按钮消失），点开是图形面板，
不用敲指令：

面板共 4 个页签：

- **刷物品**：搜索框 + 物品列表（常用物品置顶，物品显示中文名，
  可按中文/英文搜索）。物品数据来自服务器下发的物品注册表
  （StartGame / ItemComponent 数据包），与当前连接的协议版本
  对应；没进服时列表为空。选物品、拉数量滑杆，点「刷到手持」
  或「刷到背包空格」。
- **附魔编辑**：附魔列表显示中文名（不再只有英文代码名），可按
  中文/英文搜索；选等级（预设 10/100/255/32767，也可手输，
  等级是短整型，上限 32767），点「应用到手持」；可移除单个
  附魔或清空全部；面板会显示手持已有附魔（中文名）。
- **NBT树**：原 Toolbox 风格的 NBT 树形编辑器。把手持物品读成
  Root 树（Name / Count / Damage / tag 等节点，可展开折叠），
  可编辑节点值、增删节点、编辑 Mojangson/SNBT 文本、重置为
  手持原样，再应用回手持；另有复制/粘贴、合成替换待命（借鉴
  Gatyo Aether 的潜影盒 NBT 合成思路；最不确定，权威服按配方
  重算会忽略）、手持物品改名。
- **盒子导入**：直接加载原 Toolbox 的盒子文件（.txt/.lua 潜影盒）：
  点「添加：选择盒子文件夹」用安卓原生文件夹选择器选一次盒子
  所在路径（授权会记住，下次打开自动列出，不用重选），文件夹
  含子文件夹内的 .txt/.lua 会像原 Toolbox「添加」弹窗那样一列
  列出、可上下滚动、带搜索，点任意一个直接加载预览，再刷到
  手持/背包或进 NBT树 编辑；有「更换文件夹」「刷新列表」。
  单个文件导入与粘贴 SNBT / JSON / lua 文本保留作备用。只解析
  数据、绝不执行 Lua 代码。最近导入的文件会缓存，可一键重新
  加载或删除。文件夹列表功能未真机验证。

刷物品/改附魔/NBT 都是数据包层上报，数据包层没法在权威服务器
凭空造物品，只在信任客户端的服务端生效（见上方实测状态）。

## 连接诊断与卡 42% 时怎么办

应用内有悬浮「诊断」按钮，打开连接诊断面板：可看中继是否在
运行（占用 UDP 19132）、最近连接事件，复制诊断文本发给开发者；
面板里有「一键停止中继」（释放 19132 并隐藏悬浮窗）和
「清理注入残留」（删除本应用下载的资源包文件）。

有用户反馈 MC 1.19.51 打开游戏卡在 42%（关掉本应用仍卡、
原 Toolbox 能进）。这**不一定是本应用的问题，也未确认已修复**；
本版只保留上述诊断/一键停止/清理等轻量项方便排查。卡住时建议：
先点「一键停止中继」+「清理注入残留」，再强制停止 Minecraft
后重开；仍卡则重启手机、检查 MC 本身的资源包/存档与版本，
并把「复制诊断文本」的内容反馈回来。

## 指令（备用）

聊天栏输入，本地拦截，不会发给服务器：

| 指令 | 作用 |
|---|---|
| `.give <物品> [数量]` | 刷物品到手持，如 `.give diamond_sword 1` |
| `.nbt copy` / `.nbt info` / `.nbt paste` | 复制 / 查看 / 粘贴手持物品 NBT |
| `.nbt craft [1-64]` | 待命合成替换 |
| `.enchant <附魔名\|id> <等级>` | 改手持附魔等级，如 `.enchant sharpness 255` |

除 NBT 外，底座 Lumina 自带的大量模块（飞行、战斗、视觉等）原样保留，
用法见应用内模块列表。

## 版本支持

底座带 57 个协议 codec，构建时全部保留。客户端协议号决定用哪个
codec：取不高于客户端协议的最高 codec；同协议的热修复版本
（如 1.20.81 与 1.20.80 同为协议 671）共用一个 codec。

| 基岩版 | 协议 | 说明 |
|---|---|---|
| 1.7.0 – 1.14.60 | 291 – 390 | 9 个 codec |
| 1.16.0 – 1.16.220 | 407 – 431 | 6 个 codec（1.15 无正式版） |
| 1.17.0 – 1.17.40 | 440 – 471 | 4 个 codec |
| 1.18.0 – 1.18.30 | 475 – 503 | 3 个 codec |
| 1.19.0 – 1.19.80 | 527 – 582 | 10 个 codec |
| 1.20.0 – 1.20.80（含 1.20.81） | 589 – 671 | 8 个 codec |
| 1.21.0 – 1.21.130 | 685 – 898 | 17 个 codec，含 1.21.60（776，本 fork 补回中继表）、1.21.111（844）、1.21.120（859）、1.21.124（860）、1.21.130（898） |
| 26.x（1.26.60 / 1.26.70 等） | 2000+ | **不支持**：无对应 codec，会回落到 898，大概率登不进去。支持它需要移植新版 Cloudburst 协议 codec + 物品/方块映射，并处理 26.60 起的 NetherNet 传输变化，是独立大工程，未做 |

NBT 功能按版本段：

- `.nbt copy` / `info` / `paste`、`.enchant`：只用 TextPacket +
  MobEquipmentPacket，全部 codec 都有，原理上全版本可用（未逐版本实测）。
- `.nbt craft`：需要 ItemStackRequestPacket，协议 407（1.16.0）起才有；
  更老的客户端这个包不会出现，craft 不会触发，其余指令不受影响。

注意：中继能解码某版本，不等于目标服务器接受该版本；
服务器本身也要支持你的客户端版本（如多版本 Nukkit-MOT）。

## 使用方法

1. 安装 APK（安卓 9 / API 28 及以上，arm64 / armv7 / x86_64 / x86）。
2. 打开 PatchworkToolbox，在应用里添加目标服务器并启动中继
   （按应用内引导操作，需要悬浮窗等权限时按提示授予）。
3. 打开 Minecraft（版本见上表，推荐 1.21.130），添加服务器
   `127.0.0.1` 端口 `19132` 并加入，即经中继连到目标服务器。
4. 进服后点悬浮「工具箱」按钮打开图形面板（刷物品/附魔编辑/NBT树/盒子导入）。

## 构建方法

需要 JDK 17、Android SDK（platform 34/35/36、build-tools 35/36）、
NDK 27.0.12077973、CMake 3.22.1。Gradle 8.12.1 由 wrapper 拉取。

```bash
./gradlew :app:assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

签名：仓库不带 keystore。若仓库根目录放了自己的 `buildKey.jks`
（别名 `UntrustedKey`），构建会用它签名；没有则用默认 debug 签名。
发正式版请生成自己的 keystore 并在本地改签名配置，
**不要把 keystore 和密码提交进仓库**（`.gitignore` 已忽略 `*.jks`）。

包名仍为上游的 `com.project.lumina.client`：改包名会牵动大量
native JNI 符号与中继定义，风险大，本 fork 只改了显示名
（PatchworkToolbox），包名保留，敬请理解。

## 许可证

GPL-3.0-or-later，见 [LICENSE](LICENSE)。上游署名见
[NOTICE](NOTICE) 与 [COPYING.md](COPYING.md)，原样保留。
分发修改版必须同样开源并保留许可证与署名。

## 来源与改动说明

本项目是修改版，不是原创客户端：

- **底座**：[TheProjectLumina/LuminaClient](https://github.com/TheProjectLumina/LuminaClient)
  （GPL-3.0-or-later），其上游为 MuCuteClient / Protohax。
  中继架构、协议 codec（CloudburstMC protocol 的衍生）、
  绝大部分模块均来自上游。
- **NBT 功能思路借鉴**：Gatyo Client 的 Aether
  （`.nbt copy` / `.nbt craft` 潜影盒 NBT 合成）与原 Toolbox
  （改手持物品、改附魔等级）。两者均为闭源，
  本项目只借鉴功能思路，代码为原创实现，未复制其代码或资源。

### 新增功能

- Toolbox 模块 `NbtToolboxElement`（Misc 分类，默认开启）+
  图形面板 `ToolboxPanelOverlay`：悬浮「工具箱」按钮打开面板，
  4 页签——刷物品（搜索服务器物品注册表 + 数量滑杆，刷到
  手持/背包）、附魔编辑（中文名列表、等级可至 32767、可移除/
  清空）、NBT树（树形编辑器：编辑节点/增删、Mojangson 文本
  编辑、重置、应用回手持，含复制/粘贴/合成待命/改名）、
  盒子导入（安卓原生文件夹选择器选一次路径并记住授权，递归
  列出 .txt/.lua 盒子文件为可滚动列表、带搜索、点选加载；
  单文件导入/粘贴文本作备用，只解析数据不执行 Lua，最近
  导入缓存；未真机验证）。物品与附魔均显示
  中文名并可中文搜索（`ChineseNames`）。聊天指令
  `.give`、`.nbt copy|info|paste|craft`、`.enchant` 保留作备用。
- 连接诊断：悬浮「诊断」按钮 + 诊断面板（中继状态/事件日志/
  复制诊断文本）、「一键停止中继」、「清理注入残留」；中继侧
  修复 BiomeDefinitionList 吞包与解码失败整包丢弃问题。
  MC 卡 42% 未确认修复，仅提供诊断与恢复入口（见上文）。
- 显示名改为 PatchworkToolbox，版本号 `4.1.8.2-patchwork4`。

### 改动 / 修复

- 中继协议表补回漏掉的 v776（1.21.60）codec，并显式加入
  898（1.21.130）条目（`Lunaris/.../ProtocolHelper.cpp`）。
- 移除 Firebase Analytics/Crashlytics 插件与依赖
  （仓库无 `google-services.json`，不伪造凭据）。
- **彻底移除云控（2026-12-29 实测发现后）**：上游启动时强制
  跳转 Linkvertise 广告页再到其在线认证站换 4 小时会话
  （`SessionManager` + `lumina://auth` 深链），Main/RemoteLink/
  MinecraftCheck 每个入口都查。现已删除认证门与深链，启动纯本地
  直接进主界面。连带删除：联网 kill-switch（`UpdateCheck` +
  native `riruru.cpp` 隐藏端点，响应异常/离线杀应用）、签名自杀
  校验（`HashCat` + 整个 `SSC` native 模块）、Amplitude 埋点
  （依赖与全部调用）、远程版本配置门（`VersionCheckerActivity`
  拉在线 JSON 决定能否进，API 挂了就挡人）、远程资源包索引/
  下载注入（`PacksScreen` 改本地说明页，`InjectNeko`/`MCPackUtils`
  删除）、聊天标签远程配置（`CmdListener` 启动拉在线 JSON）。
  审计保留的联网：微软/Xbox 登录与 Realms（游戏必需，用户主动
  登录）、Discord 登录/RPC（用户主动）、关于页/GitHub/Discord
  链接（用户点击才打开）、Play 商店链接（未装 MC 时点击）。
- 上游共享签名 key `buildKey.jks` 移出 git 跟踪并加入
  `.gitignore`；签名改为本地 keystore 可选、无则 debug 签名。
- Gradle 堆内存下调（3072M / Kotlin 1024M），小内存机器也能编。
