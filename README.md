# bilitv-native

> 源码托管：本仓库 `source` 分支（v1.3.33 起，对应标签 `v1.3.33`）；`main` 分支只保留更新源说明。

BiliTV Native（`com.kirin.bilitv`）的内建更新源。只托管发布产物，不放源码。

## 更新协议

App 读取：`https://github.com/mmyy1793890844/bilitv-native/releases/latest/download/update.json`

```json
{ "schema": 1, "packageName": "com.kirin.bilitv", "versionCode": 156, "versionName": "1.0.56",
  "minSdk": 23, "tag": "v1.0.56", "notes": "...",
  "apk": { "name": "bilitv-native-1.0.56.apk", "size": 6228700, "sha256": "<64 位小写十六进制>" } }
```

- `update.json` 必须 UTF-8 无 BOM；
- APK 与 update.json 作为同一个 release 的资产上传，App 按 `releases/download/<tag>/<apk.name>` 取包；
- App 会先用 sha256 校验，再比对包名/版本/签名，最后交给系统安装器覆盖安装。