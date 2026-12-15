# BLOC 调试签名密钥

`bloc-debug.jks` 是 BLOC 的固定调试签名密钥，参数如下：

- Keystore：`keystore/bloc-debug.jks`
- Key alias：`bloc-debug`
- Store password：`blocdebug`
- Key password：`blocdebug`
- 证书 SHA-256：`a90595d41ab318200f46317bb725a1f5fe97d90326036e49900201915264439d`

该密钥会提交到公开仓库，仅用于给 `app-debug.apk` 提供固定签名，使 GitHub Actions 每次构建的调试包都能直接覆盖安装旧版本。**不要将它用于正式发布签名，也不要将正式发布密钥提交到仓库。**
