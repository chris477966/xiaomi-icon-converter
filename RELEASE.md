# Android 发布检查

本轮以全新安装为准。历史版本的配置迁移不在范围内。正式发布仍需单独批准。

|已发布附件|versionCode|签名证书 SHA-256|文件 SHA-256|
|---|---|---|---|
|v1.0|21|e31fa4a6f441c7c8f4441b4b8bd2db1f6c42e91f5bdb404462d38bb3df2fc230|3cb43c2254b3637a681c1c104b7cd11c4e67184f97956a787b930b72d6884d3b|
|v1.0.1|22|52c9e9c1ec572f9cc98872b35bb5a6301a150386ae1baddc5cb2af9d9ab42dc5|8c3b52cea0d3f2f1eb1f8aeda3df5d447603d0ed6df74d0bc519539567a2329f|

两个附件的包名均为 com.wikiglobal.iconconverter，证书不同。历史 Debug 签名不作为新正式版的默认身份。

1. 使用 JDK 17 和 SDK 35，运行 `./gradlew clean test assembleDebug`、`scripts/verify-apk.sh app/build/outputs/apk/debug/app-debug.apk` 和 `sh scripts/verify-lawnicons-provider.sh`。
2. 发布管理员在独立受控的环境中保管固定签名密钥及离线备份。将受信证书的 64 位小写十六进制 SHA-256 固定在受保护的 XIAOMI_ICON_RELEASE_CERT_SHA256，禁止从候选 APK 自动选取。由密钥管理系统注入 app/build.gradle.kts 所列四项签名变量。未配置即阻塞发布。
3. 运行 `./gradlew assembleRelease`，对正式 APK 执行 `scripts/verify-apk.sh APK`。首个全新安装基线运行 `scripts/check-upgrade.sh --fresh APK --release`。后续使用 `scripts/check-upgrade.sh 上一正式版.apk APK --release`。须通过证书、包名、版本递增和非调试检查。另在测试设备验证安装、应用与恢复。
4. 获批后只上传已验证的正式 APK。将附件重新下载到空目录，再次执行两项检查并核对文件 SHA-256 完全一致后，方可宣布发布。
