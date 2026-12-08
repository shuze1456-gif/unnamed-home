# Unnamed Home 固定签名

## GitHub Actions Secrets

在 `unnamed-home-signing` GitHub Environment 内配置以下同名 Secrets。不要把它们放在普通 Variables 或仓库文件中。

- `UNNAMED_HOME_KEYSTORE_BASE64`
- `UNNAMED_HOME_KEYSTORE_PASSWORD`
- `UNNAMED_HOME_KEY_ALIAS`
- `UNNAMED_HOME_KEY_PASSWORD`

## 安全注意事项

- Base64 只是编码，不是加密。请勿在聊天、日志、Issue、PR 或制品中分享 keystore、密码或 Base64 内容。
- 限制环境的部署来源和审批人，并保护 `master` 和发布 tag；只对已经审查并进入 `master` 的代码签名。
- 将原始签名密钥库与恢复所需的信息分别保存在受控的加密备份中。不要把 Actions Secrets 当作唯一备份。

## 密钥丢失或泄露

对这个通过 APK 分发的应用，如果签名私钥丢失且没有可用备份，使用另一把密钥签名的 APK 通常无法覆盖安装已发布版本。卸载旧版可能丢失本地数据。若怀疑私钥泄露，应停止使用受影响的签名材料并评估迁移方案。

## 验证 APK 签名

用 Android SDK Build Tools 的 [apksigner](https://developer.android.com/tools/apksigner) 检查：

```bash
apksigner verify --verbose --print-certs unnamed-home-github-release.apk
```

命令须成功退出；再将输出中的签名证书 SHA-256 指纹与通过可信渠道保存的指纹比较。签名有效不代表使用了预期密钥。
