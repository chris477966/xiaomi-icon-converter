# Android 发布检查

本轮以全新安装为准。历史版本的配置迁移不在范围内。正式发布仍需单独批准。

|已发布附件|versionCode|签名证书 SHA-256|文件 SHA-256|
|---|---|---|---|
|v1.0|21|e31fa4a6f441c7c8f4441b4b8bd2db1f6c42e91f5bdb404462d38bb3df2fc230|3cb43c2254b3637a681c1c104b7cd11c4e67184f97956a787b930b72d6884d3b|
|v1.0.1|22|52c9e9c1ec572f9cc98872b35bb5a6301a150386ae1baddc5cb2af9d9ab42dc5|8c3b52cea0d3f2f1eb1f8aeda3df5d447603d0ed6df74d0bc519539567a2329f|
|v1.0.2|23|0c7f7f5ee2dcd239047eb2716f77cbf272fc4cabc22509bfcdbed456b9e3120d|6671bba93f4189679b3b8649b1ee09260fb74590dc9694131503aab2f22c57af|
|v1.0.3|24|0c7f7f5ee2dcd239047eb2716f77cbf272fc4cabc22509bfcdbed456b9e3120d|4b4c2a556f64a55cf33554e6439c1902fca8a57adbedb65431470d82de98707c|
|v1.0.4|25|0c7f7f5ee2dcd239047eb2716f77cbf272fc4cabc22509bfcdbed456b9e3120d|796eccf09cb992195bbbc538b19f31db8745bf40b5280a12ded8492652e24532|
|v2.0.0|26|0c7f7f5ee2dcd239047eb2716f77cbf272fc4cabc22509bfcdbed456b9e3120d|d285239de812dd1b17ace7f6df8f09d80571955f2023d4a29d1858fb959ad7db|
|v2.0.1|27|0c7f7f5ee2dcd239047eb2716f77cbf272fc4cabc22509bfcdbed456b9e3120d|f6928c08417ac2e57588aab2faa2839b1513842ea7333a3a396cb23f85c2cd3c|
|v2.0.2|28|0c7f7f5ee2dcd239047eb2716f77cbf272fc4cabc22509bfcdbed456b9e3120d|a8bb2b22668c6bf462ad4932fad4036d0b1542036d4a0bddf624acbdce9c2d28|
|v2.0.3|29|0c7f7f5ee2dcd239047eb2716f77cbf272fc4cabc22509bfcdbed456b9e3120d|d6ccea59521a2ad157e88d3806c83d1038fb089c0f0a02d6b946c3d817dd5da8|
|v2.0.4|30|0c7f7f5ee2dcd239047eb2716f77cbf272fc4cabc22509bfcdbed456b9e3120d|cd7d16d29d217619c295a71125c167bf5bd3052477faf36402471dbe6ebf0767|
|v2.0.5|31|0c7f7f5ee2dcd239047eb2716f77cbf272fc4cabc22509bfcdbed456b9e3120d|9ff30a01ed5f3de9e4d9e6da491cb2156d5384f8d369db4191e82aad0d1f9031|
|v2.0.6|32|0c7f7f5ee2dcd239047eb2716f77cbf272fc4cabc22509bfcdbed456b9e3120d|c5d0b1005a5d921ae2306b3b2a28efeffca962a3449e34a4b547777b6e0ad23a|

所有附件的包名均为 com.wikiglobal.iconconverter。v1.0.2 是新的专用正式签名基线，与 v1.0/v1.0.1 不兼容覆盖。后续发行必须使用与 v1.0.2 相同的正式证书，证书公开指纹在上表，不从候选自行选取。私钥及密码不得提交仓库。

1. 使用 JDK 17 和 SDK 35，运行 `./gradlew clean test assembleDebug`、`scripts/verify-apk.sh app/build/outputs/apk/debug/app-debug.apk` 和 `sh scripts/verify-lawnicons-provider.sh`。
2. 发布管理员在独立受控的环境中保管固定签名密钥及离线备份。将受信证书的 64 位小写十六进制 SHA-256 固定在受保护的 XIAOMI_ICON_RELEASE_CERT_SHA256，禁止从候选 APK 自动选取。由密钥管理系统注入 app/build.gradle.kts 所列四项签名变量。未配置即阻塞发布。
3. 运行 `./gradlew assembleRelease`，对正式 APK 执行 `scripts/verify-apk.sh APK`。首个全新安装基线运行 `scripts/check-upgrade.sh --fresh APK --release`。后续使用 `scripts/check-upgrade.sh 上一正式版.apk APK --release`。须通过证书、包名、版本递增和非调试检查。另在测试设备验证安装、应用与恢复。
4. 获批后只上传已验证的正式 APK。将附件重新下载到空目录，再次执行两项检查并核对文件 SHA-256 完全一致后，方可宣布发布。
