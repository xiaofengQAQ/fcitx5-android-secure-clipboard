# fcitx5-android · 剪贴板加密扩展（Secure Clipboard Fork）

> 一个 [fcitx5-android](https://github.com/fcitx5-android/fcitx5-android)（小企鹅输入法）的个人 fork，
> 添加「安全复制 / 加密保险库」功能：**任何 App 中选中的文本都可以加密入库，粘贴时直接上屏，明文全程不经过系统剪贴板**。

⚠️ **个人项目声明**：本项目仅为个人使用开发与发布，不提供任何保证与技术支持，**与上游 fcitx5-android 项目无关**。
上游原始 README 见 [README-upstream.md](./README-upstream.md)。

💡 **开发说明**：本项目由 **DeepSeek V4 Pro（正式版）** 在 **ZCode** CLI 环境中开发，真机为小米 HyperOS（Android 15/16）。

---

## 功能

| 场景 | 入口 | 精确选区 |
|---|---|---|
| 长按消息/评论（微信、QQ、B站、DeepSeek、网易云音乐等） | 长按后屏幕右侧出现 🔒 悬浮按钮，点按即加密入库 | 取决于 App：广播选区事件的 App（如 DeepSeek）拖动选择把手=只存选中部分；自定义选区 UI 的 App（微信/QQ）=整条消息 |
| 网页/原生文本菜单（Edge、Chrome 等框选） | 系统选择菜单中的「安全复制」 | ✅ 系统原生选区 |
| 任意输入框（含微信输入框） | 键盘工具条上的 🔒 键 | ✅ 输入框原生选区 |
| App 分享菜单 | 「保存到安全剪贴板」（ACTION_SEND） | — |

**粘贴**：唤起小企鹅键盘 → 剪贴板面板 → 点 🔒 图标切换到「安全列表」→ 点条目即解密并 `commitText` 上屏。
条目显示明文、保存时间与来源 App，长按可删除。

**安全设计**：

- 加密：**AES-256-GCM**，密钥由 **Android Keystore** 生成且不可导出；每次随机 IV
- 存储：独立 Room 数据库 `vaultdb`，只存密文 blob，明文永不落盘；上限 200 条自动淘汰最旧
- **红线**：明文绝不写入系统剪贴板（哪怕毫秒级）；无选中时直接报错，绝不读取剪贴板
- 自动镜像开关（可选，默认关）：每次系统剪贴板变化时额外加密存一份到保险库（不影响原剪贴板）

## 使用方法

1. 安装本 APK（`app/build/outputs/apk/debug/`），将小企鹅设为当前输入法
2. 开启无障碍服务：设置 → 更多设置 → 无障碍 → 已安装的服务 → **小企鹅输入法·安全复制**
   （长按捕获依赖此服务；每次重装 APK 后需手动重开）
3. 长按消息 → 点 🔒；或在输入框选中文字后点键盘 🔒 键

## 技术原理与微信兼容性说明

无障碍服务声明为**读屏式**（`feedbackSpoken` + `flagIncludeNotImportantViews`），
因为 QQ / B站 等 App 只对读屏软件开放无障碍内容、对"工具型"服务隐藏。

**微信（8.0.52+）的特殊处理**：微信对非白名单的无障碍服务做"控件混淆"（空树），
且其白名单**只校验服务 ID 的类名、不校验包名**（社区公开结论，见
[AutoJs6#463](https://github.com/SuperMonster003/AutoJs6/issues/463)）。
因此本 fork 的无障碍服务以系统服务类名
`com.google.android.accessibility.selecttospeak.SelectToSpeakService` 注册
（见 `app/src/main/java/com/google/android/accessibility/selecttospeak/SelectToSpeakService.kt` 的类注释）。

- 这只是让微信把屏幕内容暴露给**用户自己设备上的本服务**，用于本工具的加密存储；不伪装、不读取任何用户数据之外的隐私
- 该方案依赖微信的白名单实现细节，**微信将来若加入包名校验，此兼容性会失效**（微信聊天记录退回不可捕获，其余功能不受影响）
- 不使用 TalkBackService 类名：部分 ROM（如小米）会因此常驻显示「当前处于 TalkBack 模式」

## 构建

参见 [README-upstream.md](./README-upstream.md) 的构建说明。Windows 本机构建备忘：

- 项目路径必须为 ASCII（AGP 限制），JDK 需信任 Windows 系统证书库：
  `set GRADLE_OPTS=-Djavax.net.ssl.trustStoreType=WINDOWS-ROOT`
- 需要 gettext（`msgfmt` 在 PATH 中）；ECM 路径需本地配置（`lib/fcitx5/src/main/cpp/cmake/FindECM.cmake`）
- `gradle.bat assembleDebug -PBUILD_ABI=arm64-v8a`

## 许可

本 fork 基于 fcitx5-android（LGPL-2.1-or-later），全部新增代码沿用 **LGPL-2.1-or-later**
（文件头 SPDX 标注），详见 [LICENSE](./LICENSE)。上游版权归 fcitx5-android 项目及其贡献者所有。

## 致谢

[fcitx5-android](https://github.com/fcitx5-android/fcitx5-android) 项目与小企鹅输入法社区。
