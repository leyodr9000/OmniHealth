# 青禾健康 · OmniHealth

基于 Android 的个人健康管理 App，使用 Kotlin、Jetpack Compose 和 Room 开发。可在 Material 3 和 MIUIX 两套界面间切换。日常记录保存在本机，基础功能无需配置 AI。

## 使用方式

- **首页**　查看每日记录、天气和步数，开始、暂停或结束训练。首次开启持续计步需要设备支持计步传感器，并按系统提示授权。可从通知栏或应用内停止。
- **时间线**　按日期浏览饮食、饮水、活动、睡眠和身体指标，左右滑动切换分类。
- **趋势**　查看最近七天的变化，按需请求 AI 建议。缺失日期不当作零值。
- **速记**　拍照、输入文字或使用本地语音转写，核对识别结果后保存。餐食热量可先用离线数据估算。
- **设置**　切换主题、配置模型与接口、管理本机数据及备份。

## 在本地构建

使用 JDK 17、Android SDK 36 和仓库内的 Gradle Wrapper。最低系统版本为 Android 8.0（API 26）。在 Android Studio 中打开项目根目录，或先设置 ANDROID_HOME 再运行以下命令。首次构建需要联网下载 Gradle 及依赖。

~~~powershell
.\gradlew.bat :app:testReleaseUnitTest :app:assembleRelease
~~~

macOS 和 Linux 使用 ./gradlew。未签名产物位于 app/build/outputs/apk/release/app-release-unsigned.apk。安装前请使用自己的签名证书。仓库提供的 sign-release.ps1 适用于安装了 Android Studio 和 Build Tools 36.0.0 的 Windows 环境，首次使用会在当前用户的本地应用数据目录生成签名材料。请妥善备份，勿提交到仓库。

连接独立测试设备或模拟器后，可以单独运行数据库和备份相关测试。

~~~powershell
.\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.package=com.omnihealth.app.data"
~~~

## 版本与数据

当前版本为 0.1.0，Release 包名为 com.omnihealth.app.studio.release。此前仓库中的旧应用使用不同包名，安装新版不会自动迁移旧应用数据。卸载旧应用前请先保存所需记录。不同包名或签名的应用无法直接覆盖安装。

## 隐私与网络

- 仓库不提供 API 密钥。可在应用中填写兼容 Chat Completions 的 HTTPS 基础地址、模型名称和自己的密钥。图片识别需要支持图片输入的模型。
- 语音在本机转写。使用 AI 功能时，相关文本、图片或趋势数据会发送到用户配置的服务。请在使用前确认服务的数据处理方式。
- 天气通过 UAPIS 获取，支持粗略定位和手动刷新。后台计步受设备硬件、省电策略和权限状态影响。
- 营养数值和 AI 建议仅供日常记录参考。

## 资源与来源

- [离线语音模型来源](app/src/main/assets/paraformer/README.md) 和 [sherpa-onnx 许可](app/src/main/assets/paraformer/sherpa-license.txt)
- [离线食物热量数据说明](app/src/main/assets/food-energy-source.md)
- [时间线示例照片来源](docs/meal-preview-sources.txt)
- [天气城市索引生成脚本](tools/weather_cities.py)

仓库包含本地转写模型和 Android 推理库，克隆时需要下载这些二进制文件。
