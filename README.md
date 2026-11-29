# 骑行屏

骑行屏是一个实验性的 Android 应用，将手机 CarLife+ 的画面和声音转发到极核仪表，并在手机上提供连接状态和交互按键。项目基于 [CarPToCarL](https://github.com/jjuugk/CarPToCarL) 扩展；极核 PXC 相关实现改编自 [CarWithin](https://github.com/xmz28/CarWithin)。它与极核、百度、荣耀等厂商无隶属或认证关系。

目前的试用版本为 **1.5.54**，最低系统版本 Android 12。已开发 AE5i Pro 的 WLAN 直连、CarLife+ 取流、仪表画面输出、连接恢复、NFC 候选唤起、手机预览和遥控。不同手机的车联入口由系统应用决定；荣耀机型可在用户启用无障碍服务后辅助完成车联页面操作，其他适配入口以对应手机的实际表现为准。Wi-Fi Direct 首次配对、系统授权和车联应用限制可能仍需人工处理。请先驻车配置和测试。

## 使用

1. 在设置中选定仪表并配置 WLAN 直连；按手机系统提示完成必要授权。
2. 打开仪表投屏功能，在骑行屏点“开始骑行屏”。应用依次等待仪表连接、真实车联视频和仪表出画。
3. 连接页的语音、导航、媒体快捷键在 CarLife 控制通道建立后启用。手机交互页可预览和操作车联画面。
4. 连接失败时进入诊断页查看当前阶段并导出日志。请在分享日志前检查设备名、网络地址和个人信息。

更多功能、兼容边界和实测记录见 [骑行屏详细说明](README-ZEEHO.md)。原项目的历史资料可查阅 [CarPToCarL 上游仓库](https://github.com/jjuugk/CarPToCarL)；其中的旧 APK 下载链接不是骑行屏版本。

## 构建

需要 JDK 17、Android SDK 34 和 Build Tools 34.0.0。项目不包含签名私钥或本机 SDK 路径。

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

Windows 可使用 `gradlew.bat`。调试 APK 位于 `app/build/outputs/apk/debug/`。正式分发前应设置自己的发布密钥；`keystore.properties.example` 是配置模板，真实密钥和密码不得提交。调试版与其他签名的同包名应用不能直接互相覆盖安装。

## 许可和来源

原项目的 MIT 授权部分保留 [MIT License](LICENSE)。骑行屏包含按 [AGPL-3.0](LICENSES/AGPL-3.0-CarWithin.txt) 授权的 CarWithin 改编代码；分发组合应用时应遵守 AGPL-3.0 条件并提供对应源码。各部分的来源和第三方版权声明见 [NOTICE](NOTICE)，使用风险见 [DISCLAIMER.md](DISCLAIMER.md)。根目录的 MIT 许可证不代表整个 APK 仅受 MIT 约束。

欢迎提交可复现的问题和改进。请勿在 issue、日志或提交中包含设备密钥、密码、完整抓包和个人信息。
