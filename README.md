# BLOC

BLOC 是基于 [bilimiao2](https://github.com/10miaomiao/bilimiao2) 源码二次改造的 Android 第三方哔哩哔哩客户端。

## BLOC 改造内容

- 应用名称：`BLOC`
- 应用包名（applicationId）：`com.android.bloc`
- app 模块 namespace 与源码包：`com.android.bloc`（入口 Activity/Application 均为 `com.android.bloc.*`）
- 调试包与发布包使用同一个包名，不再追加 `.dev` 后缀
- 修复上游 Ktor 网络层重构后 `bilimiao-cover` 未同步适配导致的编译失败
- 修复 `BiliGRPCHttp` 显式设置 `Transfer-Encoding` 导致 Ktor 抛出 `UnsafeHeaderException`、无法加载视频的问题
- 使用固定调试签名密钥 `keystore/bloc-debug.jks`，GitHub Actions 每次构建的 `app-debug.apk` 签名一致，可直接覆盖安装
- 移除上游的签名发布工作流，改为自动构建 `app-debug.apk` 并创建/更新 GitHub Release

上游项目地址：<https://github.com/10miaomiao/bilimiao2>

## AI 内容与知识管理

本版本新增：

- 视频弹幕/评论 AI 分析（可自定义操作按钮、流式 Markdown、真实时间戳跳转）
- 个人 AI 知识库（视频入库、笔记、知识点、分析结果、复习卡片、备份/导出）
- AI 智能搜索与推荐（自然语言搜索真实 B 站视频 + 本地知识库，规则召回 + AI 重排）

AI 功能默认不启用，需要在「设置 → AI 设置」配置 Provider、API Key 和模型，并确认数据发送授权。支持 OpenCode Go 与任意 OpenAI Chat Completions 兼容服务；Provider 可替换。

详细说明、隐私边界和已知限制见 [docs/AI_FEATURES.md](docs/AI_FEATURES.md)。

## 本地构建

需要 JDK 21 和 Android SDK（compileSdk 37）。

```bash
# 完整版调试包（含百度统计、极验验证、AV1 解码器）
./gradlew :app:assembleFullDebug

# 开源版调试包
./gradlew :app:assembleFossDebug
```

完整版调试包输出路径：`app/build/outputs/apk/full/debug/app-full-debug.apk`。

## GitHub Actions

工作流位于 `.github/workflows/android-debug.yml`：

- 推送到 `main` 分支或手动触发 `workflow_dispatch` 时运行
- 执行 `./gradlew :app:assembleFullDebug -Pchannel=Github --no-daemon`
- 使用固定调试密钥 `keystore/bloc-debug.jks` 签名，并校验 APK 证书 SHA-256 与预期一致
- 将构建产物命名为 `app-debug.apk` 并上传为 Actions artifact
- 在 `main` 分支构建成功时自动创建或更新 GitHub Release，附带 `app-debug.apk`

同一版本已有 Release 时会原地更新并覆盖 `app-debug.apk`，不会重复创建新的 Release；首次发布使用的标签格式为 `v<versionName>-debug.<run_number>`。

> 注意：早期调试包使用 GitHub Actions 每次临时生成的 debug keystore 签名，彼此签名不一致，无法直接互相覆盖。切换到固定签名后的首个版本需要先卸载一次旧包；之后所有调试包都使用同一签名，可以直接覆盖安装。

## 上游源码更新

上游源码克隆保存在 `.tmp/bilimiao2`（不纳入 Git 版本管理），BLOC 相对上游的全部改造保存在 `patches/bloc.patch`。

上游更新后执行：

```bash
./scripts/sync-upstream.sh
git status
git diff
```

脚本会：

1. 检查 BLOC 工作区是否干净，并预检补丁必须包含完整 BLOC 定制（AI 功能、固定签名等）
2. 拉取 `10miaomiao/bilimiao2` 的 `master` 最新提交到 `.tmp/bilimiao2` 并记录 commit SHA
3. 在 `.tmp/upstream-sync` 中展开上游源码并预检、应用完整的 `patches/bloc.patch`
4. 将跟踪文件备份到 `.tmp/sync-backups/` 后更新当前项目（保留 `.git`、`.tmp`、`.gradle`、`build` 以及未跟踪的独立模块）
5. 输出上游 SHA、修改文件数（新增/修改/删除）和冲突处理结果

如果上游改动了 BLOC 定制涉及的文件导致补丁冲突，脚本会直接退出且不修改项目文件；如果写入阶段失败会自动回滚备份。此时需要根据冲突更新 `patches/bloc.patch` 后重试。同步完成后，检查差异、本地构建验证，再提交并推送到 `main` 分支触发新的调试包发布。
