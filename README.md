# 轻跃 · SkipLight

在 Android 应用启动时，识别开屏广告上的「跳过」按钮并尝试点击。支持 Android 11 及以上，无需 Root，可离线识别。

**[下载轻跃 v1.5.2 安装包](https://github.com/ruiqiu0111-dot/SkipLight/releases/download/v1.5.2/SkipLight-1.5.2.apk)**　·　[版本说明与校验文件](https://github.com/ruiqiu0111-dot/SkipLight/releases/tag/v1.5.2)　·　[使用指南](docs/guide.md)

## 第一次使用

1. **开启无障碍服务。** 安装 APK，打开轻跃，点「开启无障碍服务」，在系统设置中找到「轻跃」并开启。回到首页，确认显示 **服务已连接**。若显示「已暂停」，点「恢复自动跳过」。
2. **确认自动点击生效。** 向下滑到「试一试」，点「普通控件」。先别手动点右上角，观察模拟广告是否自动关闭。测试时建议暂停其他同类工具，方便判断是哪一个服务完成了点击。
3. **选择应用范围。** 打开「应用管理与示范」，建议先选择「仅选中应用」，勾选需要处理的应用。首页的「更新规则」可按需下载兼容的社区开屏规则。

<p align="center">
  <img src="docs/images/home.png" width="30%" alt="首页显示服务已连接，可以暂停自动跳过">
  <img src="docs/images/rules.png" width="30%" alt="开屏规则列表及内置和社区来源">
  <img src="docs/images/timing.png" width="30%" alt="最近一次点击的分段耗时">
</p>

图中为测试设备上的界面。规则数量随订阅内容变化，点击次数仅记录执行过的操作。

## 遇到漏跳时

| 现象 | 可以尝试 |
| --- | --- |
| 明明有「跳过」文字，却没有反应 | 先检查「服务已连接」，再尝试开启「扩展控件识别」 |
| 按钮文字嵌在图片里 | 开启「离线图像识别」，用「试一试」里的「图片文字」验证 |
| 广告位置或样式常变 | 在「应用管理与示范」里为该应用做一次示范，启用「示范跟随」 |
| 应用加载很久才出现广告 | 试用「慢启动补查」，将检查时间从默认 5.5 秒延长到最多 15 秒 |
| 希望了解点击耗时 | 点首页最近一次的识别方式或用时，查看系统事件、查找和点击三个阶段 |

## 权限与使用范围

无障碍服务可以读取当前窗口的控件和文字，并代你点击。开启可选的图像识别或使用示范时，轻跃会短暂截取屏幕画面，在设备上处理。请先排除涉及支付、身份验证和其他敏感内容的应用。遇到误点，可在首页暂停，或在系统设置中关闭轻跃无障碍服务。

轻跃面向竖屏全屏应用。页面布局、控件可见性和系统事件时机会影响识别结果，无法保证每次都能跳过。详见[规则、隐私和排查说明](docs/guide.md)。

## 从源码构建

使用 JDK 17、Android SDK 34 和项目自带的 Gradle 8.4 Wrapper。首次构建需联网获取依赖。

| 平台 | 构建、测试与静态检查 |
| --- | --- |
| Windows | `gradlew.bat :app:assembleRelease :app:testReleaseUnitTest :app:lintRelease` |
| macOS / Linux | `./gradlew :app:assembleRelease :app:testReleaseUnitTest :app:lintRelease` |

构建输出为 `app/build/outputs/apk/release/app-release-unsigned.apk`，自行构建需要自行签名。仓库不包含发布私钥。安装正式版请使用上方的 APK 下载链接。

- [主应用](app/src/main/java/cn/skiplight/app) 包含识别服务、应用管理和规则解析。
- [单元测试](app/src/test/java/cn/skiplight/app) 覆盖识别条件、排除逻辑和订阅解析。
- [独立测试应用](fixture) 提供可复现的模拟开屏页面，正常使用无需安装。
- [训练脚本](training/train.py) 用合成图案训练关闭图标分类器，应用已带模型，无需重新训练。
