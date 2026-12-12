# 漫卷 (ManJuan)

基于古文岛（原古诗文网 `guwendao.net`）内容打造的个人专属纯原生古诗文阅读应用，支持 **Android（Jetpack Compose）** 与 **iOS（SwiftUI + WidgetKit，兼容 iOS 15.0+）** 双端。

## 核心特性
- **离线库优先 + 在线直连兜底**：内置 SQLite 核心种子库（经典选集诗文含逐字拼音/译注/赏析/音频、648 条名句、5 部完整古籍、1,816 位作者与 333 部古籍目录），未收录内容直连古文岛实时解析并落库缓存，古籍支持一键整书离线下载。
- **全站六大板块 1:1 覆盖**：底部 4 栏（`文库` / `听诗` / `书架` / `我的`），`文库` 顶部横向切换 `推荐 | 诗文 | 名句 | 古籍 | 作者 | 字词`。
- **浓郁古风质感**：内置 3 套书刻字体（汇文明朝体、汇文正楷、清松手书）与 9 套昼夜山水信纸（翠微、润黄、江翁、碧落、霞光、蕉雨、丁香、鱼肚、金箔），纯净无广告、无 VIP 锁。
- **沉浸品读工具**：正文「译 / 注 / 赏 / 逐字拼音」组合开关、划词查古汉语字典、名家朗读 MP3（无录音回退系统 TTS）、无水印高清诗词分享签存相册、双端桌面「每日名句」小组件。
- **多端数据同步**：支持 WebDAV（威联通 QNAP NAS / 坚果云）同步 + 本地剪贴板 JSON 导入导出（`manjuan-sync-v1` 双端互通）。

## 常用开发命令

### 1. 扩充离线 SQLite 种子库
```bash
python3 tools/build_seed_db.py --expand
cp shared/db/manjuan_seed.db android/app/src/main/assets/db/
cp shared/db/manjuan_seed.db ios/ManJuan/Resources/DB/
```

### 2. 本地编译 Android APK（需 JDK 17）
```bash
cd android
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew assembleRelease
# 产物：android/app/build/outputs/apk/release/app-release.apk
```

### 3. 推送私有 GitHub 仓库触发 iOS IPA + Android APK 云端构建
```bash
git init && git add . && git commit -m "init: 漫卷 v1.0.0"
# 推送至你的私有 GitHub 仓库后，打 tag v1.0.0 或在 Actions 手动触发 Release 工作流
```
