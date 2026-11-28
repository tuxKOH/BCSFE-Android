# BCSFE Android

简体中文 | [English](README.md)

这是一个面向《猫咪大战争》的 Android 存档编辑器。应用使用 Java 编写，界面采用 Android XML 布局与资源。英文文案位于 `app/src/main/res/values/strings.xml`，简体中文文案位于 `app/src/main/res/values-zh-rCN/strings.xml`，后续可以继续通过 Android 资源限定符增加其他语言，无需修改应用逻辑。

## 当前状态

Android 版已经覆盖 BCSFE 的主要编辑功能，包括基础货币与券、猫咪／形态／本能／储藏库、主线与活动关卡、发掘关卡与强袭、加码多多／城堡开发队／猫咪神社、账号凭据、抽卡种子、修复项目、编队、抽奖活动、图鉴、任务、勋章、黄金会员及相关道具。

目前支持导入与导出存档、接收转移码、上传存档并生成新转移码、创建替代账号，以及独立上传受管理道具。导入时会验证文件格式；其他 Android 应用分享过来的文件也可以直接作为一个新会话打开。应用内种子计算通过 HTTPS Seed API 读取当前卡池，只有在计算匹配稀有种子时才需要输入一次性卡密。

上传和 root 加载确认界面均提供“是否创建替代账号”选项，每次打开时默认开启；取消后使用原账号，上传失败也不会擅自改为创建替代账号。

格式核心会验证并重写不同地区使用的 MD5 校验值，同时保留未知数据。当前深度编辑支持 15.5.0 至日版 16.0.3、台版 15.7.1、英版／韩版 15.7.0，包含日版 15.7.1 至 15.7.4 和 16.0.0 等中间补丁版本。中间补丁版本使用兼容的同地区 BCData，并保留存档原版本号。创建存档会使用对应地区最新受支持的原生存档格式并初始化最新猫咪列表（台版 15.7.1 沿用 15.7.0 格式）；导入已有存档不会自动升级。15.5 地区转换经过逐字节测试；版本转换支持 14.0、14.3 至对应地区最新版本，并处理不同版本的道场、发掘关卡及尾部记录布局。离线 BCData 快照和同步、验证步骤见 [docs/game-data-sync.md](docs/game-data-sync.md)。

编辑器采用分层导航：先选择“基础信息”等分类，再选择猫罐头、XP 等具体功能。可以在“关于”页面明确切换英文或简体中文。

导入、接收转移存档以及每次编辑后，当前工作存档都会原子写入应用私有存储。即使上传、结束进程、退出应用或重启设备，会话也会保留，直到用户确认删除。左侧会话栏可以同时保存多个独立工作存档，并支持切换、重命名和删除。

当前版本的 offsets 未必适合每个人的使用场景，因此本仓库不提供 offsets。构建前请根据空白的 `.env.example` 在本地创建并填写私有 `.env`，避免公开快速过时并可能误导用户的数值。

## 构建

可以在 Android Studio 中打开仓库并运行 `app` 配置，也可以使用 Gradle 8.x：

```sh
gradle assembleDebug
```

需要优化版 APK 时运行 `gradle assembleRelease`。Release 构建启用 R8 和资源缩减，沿用现有 debug 证书，可直接覆盖旧 APK 并保留应用数据；重新构建时继续使用同一份本地密钥库。按名称加载的游戏文案数组已显式保留。

项目要求 Android SDK 34 或更高版本，以及 Java 17。

## 本机自动化 API（仅开发测试）

用于差分对拍的回环 API 已保留在源码中，但分发构建默认关闭。需要本地测试时，暂时将 `MainActivity` 中的 `LOCAL_API_ENABLED` 改为 `true`；API 仅监听 `127.0.0.1:8765`。使用模拟器时先转发端口：

```sh
adb forward tcp:18765 tcp:8765
curl http://127.0.0.1:18765/status
curl -X POST -H 'Content-Type: application/json' \\
  -d '{"op":"setXp","value":5678}' \\
  http://127.0.0.1:18765/edit
curl http://127.0.0.1:18765/export -o edited.save
```

可以用 `POST /import` 搭配 `--data-binary @存档` 导入，用 `POST /reset` 恢复导入时的副本。需要多个参数的编辑通过 `edit` 的 `args` 数组传入，例如 `{"op":"setLineupCat","args":[0,0,12]}`。

要对拍上游并自动构建/安装 APK，可直接运行：

```sh
./tools/run_api_diff.sh issues/issue /path/to/another.save
```

结果（仅长度、SHA256 和状态）写入 `artifacts/api-diff/`，不会保存导出的存档副本。

## 验证状态

- JVM 测试覆盖地区校验值、持久化会话、道具／猫咪／账号编辑器、可变长度数据表、游戏版本与地区转换，以及固定协议签名向量。
- 主要关卡类型都与 BCSFE-Python 生成的存档进行逐字节对比，包括活动、挑战、强袭、发掘关卡、传奇任务、异界塔、零传奇和猫爪道场。
- TW 15.5.0 转移存档已从正式转移接口接收，经过有效校验并通过 Android 模拟器的系统文件选择器导入。
- Debug APK 已在 Android 模拟器中使用两种语言进行验证，包括强制停止后恢复会话、退出确认、分类导航、猫咪数据重置确认及相关关卡编辑流程。

转移凭据和下载的测试存档不会保存在本仓库中，也不会写入应用日志。

## 参考与致谢

本项目参考了 [fieryhenry/BCSFE-Python](https://github.com/fieryhenry/BCSFE-Python) 的架构、存档格式研究、功能设计与本地化成果。感谢 fieryhenry 及该项目的所有贡献者。

BCSFE-Python 使用 GNU General Public License version 3 or later，本仓库同样以 GPL-3.0-or-later 发布。开发本 Android 移植版时，上游源码仅作为参考。

- Android 仓库：<https://github.com/tuxKOH/BCSFE-Android>
- 参考项目：<https://github.com/fieryhenry/BCSFE-Python>

开发期间使用的临时上游检出位于本仓库之外，不受 Git 跟踪。
