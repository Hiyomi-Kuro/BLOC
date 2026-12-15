# BLOC

BLOC 是基于 [bilimiao2](https://github.com/10miaomiao/bilimiao2) 源码二次改造的 Android 第三方哔哩哔哩客户端。

## BLOC 改造内容

- 应用名称：`BLOC`
- 应用包名（applicationId）：`com.android.bloc`
- 调试包与发布包使用同一个包名，不再追加 `.dev` 后缀
- 移除上游的签名发布工作流，改为自动构建 `app-debug.apk` 并创建 GitHub Release

上游项目地址：<https://github.com/10miaomiao/bilimiao2>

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
- 将构建产物命名为 `app-debug.apk` 并上传为 Actions artifact
- 在 `main` 分支构建成功时自动创建 GitHub Release，附带 `app-debug.apk`

Release 标签格式：`v<versionName>-debug.<run_number>`。

## 上游源码更新

上游源码克隆保存在 `.tmp/bilimiao2`（不纳入 Git 版本管理）。上游更新后，用新的上游源码覆盖对应文件，再重新应用本项目的 BLOC 改造（应用名称、`applicationId`、界面品牌文案及 `.github/workflows/android-debug.yml`），最后提交并推送到 `main` 分支触发新的调试包发布。
