# 铁血军棋 (JunqiOffline)

[![Platform](https://img.shields.io/badge/Android-7.0%2B%20(API%2024--35)-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![UI](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Offline](https://img.shields.io/badge/Offline-Local%20%26%20LAN%20Only-0F766E)](#离线隐私与权限说明)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

一款界面沉稳硬朗、支持**离线单机、同机双人**以及**同一局域网 / 手机热点双机直连对战**的 Android 原生军棋游戏（Kotlin + Jetpack Compose）。内置经典暗棋、经典明棋与趣味翻棋三大模式，搭配三档非作弊 AI 与完整的**卸载重装留存及换机迁移**对战数据保存方案。

**[下载 Android 安装包（APK，约 10.4 MB）](https://github.com/myh1203142548-alt/Android-JunqiOffline/releases/download/v1.0.0/JunqiOffline-1.0.0.apk)**

支持 Android 7.0 及以上设备，无需登录 GitHub 即可下载。

---

## 界面预览

| 首页与模式选择 | 布阵与预设阵型 | 趣味翻棋对局 |
| :---: | :---: | :---: |
| ![首页](docs/screenshots/home.png) | ![布阵界面](docs/screenshots/setup.png) | ![趣味翻棋](docs/screenshots/game_flip.png) |

| 局域网 / 热点联机大厅 | 数据备份与迁移 | 恢复预览与合并 |
| :---: | :---: | :---: |
| ![联机大厅](docs/screenshots/lan_lobby.png) | ![数据备份](docs/screenshots/backup.png) | ![恢复预览](docs/screenshots/restore_preview.png) |

---

## 核心特性

### 1. 经典陆战棋与翻翻棋完整引擎
- **三大模式**：支持 **经典暗棋**（布阵 + 隐蔽军衔）、**经典明棋**（布阵 + 双方明牌推演）与 **趣味翻棋**（随机暗翻 + 排雷扛旗）。
- **精确 12×5 棋盘拓扑**：完整还原 60 个节点（4 个大本营、10 个行营、46 个兵站）、两条山界阻隔、行营保护、公路直斜连接以及直轨 / 工兵多拐弯 BFS 铁路寻路。
- **规范裁决规则**：严格遵循军衔大小、炸弹同归于尽、工兵排雷、司令阵亡亮旗、夺旗获胜、无合法步判负及连续 50 回合无战损判和；支持 **地雷保留（标准）** 与 **同归于尽（经典）** 双规则切换。
- **自由布阵系统**：内置 4 套经典预设阵型（均衡防御阵、闪电突击阵、铁桶固守阵、迷惑诱敌阵）、一键随机合法布阵与 3 个自定义阵型存档槽位。

### 2. 三档非作弊 AI 与本地双人防偷看模式
- **非作弊推理 AI**：暗棋模式下通过 `BeliefTracker` 根据历史交战与阵亡信息推理敌方未明牌军衔，绝不偷看隐藏子力，提供 **新兵 / 校官 / 统帅** 三档难度。
- **本地双人同机对弈**：暗棋布阵与回合切换时自动弹出防偷看隐私遮罩，方便两人在同一台设备上轮流执棋。
- **离线视听体验**：Jetpack Compose Canvas 绘制军事沙盘棋盘与军衔棋子，实时合成 PCM 音效并支持音效 / 震动开关、规则图鉴以及战绩总览 / 对战记录双标签页。

### 3. 同局域网 / 手机热点双机实时联机
- **零服务器直连**：两台手机连接同一 Wi-Fi 或任意一台开启手机热点即可开房对弈，无需互联网、账号或第三方中转服务器。
- **自动发现与手动直连双通道**：房主开启房间后通过 UDP 广播（端口 `28766`）被附近客机自动发现，同时支持手动输入房主 IP（TCP 端口 `28765`）直连。
- **公平视角与协议防透视**：客机执蓝棋时自动 180° 翻转棋盘使己方居于底端；传输层通过 `sanitizeStateForGuest` 严格脱敏暗棋与未翻棋身份，杜绝抓包透视；内置 Ping/Pong 心跳保活与断线提醒。

### 4. 四重离线对战数据保存与换机迁移
确保玩家在**卸载重装**或**更换新手机**时保留完整对战数据（包含总战绩与各模式人机统计、最近 100 局对战记录、3 个自定义阵型、规则偏好与未完成残局）：
1. **下载目录自动镜像备份（Android 10+ 免权限）**：通过 `MediaStore.Downloads` 自动更新 `Download/JunqiOffline/junqi_auto_backup.jqbak`，应用卸载后副本依然保留。
2. **文件导出 / 导入（SAF）**：使用系统文件选择器导出或导入 `.jqbak` 备份文件，随时从任意目录恢复。
3. **一键分享给新手机（FileProvider）**：直接通过微信、蓝牙或系统快传发送备份文件。
4. **离线迁移口令（`JUNQI1:`）**：使用纯 Kotlin 实现的 RFC-4648 Base64 + GZIP + CRC32 压缩编码为纯文本迁移口令，复制到备忘录或聊天记录即可跨机粘贴恢复。
5. **系统级自动备份与直连换机规则**：已配置 `backup_rules.xml` 与 `data_extraction_rules.xml`，支持 Android 云备份与换机工具（`<device-transfer>`）。
6. **CRC32 校验与幂等智能合并**：恢复前校验数据完整性并弹出预览窗口，支持 **合并恢复（推荐，自动去重合并战绩记录与空槽阵型）** 与 **完全覆盖**。

---

## 离线隐私与权限说明

本应用无任何远程服务器、统计 SDK、广告或账号系统；单机人机与本地双人对战在**飞行模式**下均可完整运行。为支持局域网 / 手机热点双机直连对战，仅在 `AndroidManifest.xml` 中声明以下本地权限：

| 权限 | 用途说明 |
| :--- | :--- |
| `INTERNET` | 仅用于同一局域网 / 手机热点内的 TCP/UDP 点对点本地 Socket 通信（TCP `28765` / UDP `28766`），不连接任何远程服务器 |
| `ACCESS_NETWORK_STATE` | 检测当前 Wi-Fi / 以太网 / 热点连接状态 |
| `ACCESS_WIFI_STATE` | 读取局域网本机 IP 与广播地址用于联机发现 |
| `CHANGE_WIFI_MULTICAST_STATE` | 在局域网内接收和发送 UDP 房间发现广播包 |
| `VIBRATE` | 提供可选的落子、吃子与战斗触感震动反馈 |

本应用**不申请**任何运行时存储读写权限，自动备份与手动导出分别通过 `MediaStore.Downloads` 与系统文件选择器（SAF）完成。

---

## 下载与安装

点击 [下载 JunqiOffline-1.0.0.apk](https://github.com/myh1203142548-alt/Android-JunqiOffline/releases/download/v1.0.0/JunqiOffline-1.0.0.apk)，支持 Android 7.0 / API 24 及以上设备，直接安装即可，下载过程无需登录 GitHub。也可以前往 [v1.0.0 Release 发布页](https://github.com/myh1203142548-alt/Android-JunqiOffline/releases/tag/v1.0.0) 下载。  
如需验证文件完整性，可比对 Release 附带的 [SHA256SUMS.txt](https://github.com/myh1203142548-alt/Android-JunqiOffline/releases/download/v1.0.0/SHA256SUMS.txt)：

```bash
shasum -a 256 JunqiOffline-1.0.0.apk
```

---

## 项目结构

```text
.
├── app/
│   ├── build.gradle.kts              # 模块构建与可选 Release 签名配置
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml   # 本地局域网权限 + 震动 + 系统备份规则 + FileProvider
│       │   ├── java/com/junqi/game/
│       │   │   ├── MainActivity.kt
│       │   │   ├── engine/           # BoardTopology, CombatResolver, MoveGenerator, SetupFormations,
│       │   │   │                     # JunqiModels, JunqiEngine, BeliefTracker, JunqiAi,
│       │   │   │                     # GameSerializer, BackupCodec, BackupMerger, LanProtocol
│       │   │   ├── data/             # LocalStorage, BackupRepository, SoundManager
│       │   │   ├── network/          # NetworkAddressHelper, LanDiscovery, LanTransport
│       │   │   ├── viewmodel/        # JunqiViewModel
│       │   │   └── ui/               # theme/, HomeScreen, GameScreen, JunqiBoardCanvas,
│       │   │                         # SetupBar, Dialogs, BackupDialog, LanLobbyDialog
│       │   └── res/                  # 图标、主题、backup_rules.xml、data_extraction_rules.xml、file_paths.xml
│       └── test/java/com/junqi/game/engine/
│           ├── BackupCodecTest.kt
│           ├── BoardTopologyTest.kt
│           ├── CombatResolverTest.kt
│           ├── JunqiAiTest.kt
│           ├── JunqiEngineTest.kt
│           ├── LanProtocolAndTransportTest.kt
│           ├── MoveGeneratorTest.kt
│           └── SetupFormationsTest.kt
├── docs/screenshots/                 # 应用运行截图
├── gradle/wrapper/
├── keystore.properties.example       # 正式签名配置模板
├── CHANGELOG.md
├── LICENSE
├── build.gradle.kts
└── settings.gradle.kts
```

---

## 本地构建与测试

### 环境要求
- JDK 17
- Android SDK（`compileSdk 35`、`minSdk 24`、`targetSdk 35`）
- Gradle 8.11.1（仓库已内置 `gradlew` Wrapper）

### 常用命令

```bash
# 运行全部 JVM 单元测试（共 31 项）
./gradlew testDebugUnitTest

# 构建 Debug 安装包
./gradlew assembleDebug

# 构建 Release 安装包（未配置 keystore.properties 时自动使用默认签名）
./gradlew assembleRelease
```

### 使用自定义正式密钥签名

1. 将 `keystore.properties.example` 复制为 `keystore.properties`（已被 `.gitignore` 忽略）。
2. 填入你的密钥文件路径、别名与密码：
   ```properties
   storeFile=release.jks
   storePassword=YOUR_STORE_PASSWORD
   keyAlias=YOUR_KEY_ALIAS
   keyPassword=YOUR_KEY_PASSWORD
   ```
3. 执行 `./gradlew assembleRelease`，输出产物位于 `app/build/outputs/apk/release/app-release.apk`。

---

## 开源协议

本项目基于 [MIT License](LICENSE) 开源。
