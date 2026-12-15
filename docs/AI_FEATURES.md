# BLOC AI 功能使用与实现说明

本文件随 BLOC `2.5.4` 调试构建提供，说明本次新增的 AI 内容分析、个人知识库、智能搜索与推荐能力。

## 1. 快速开始

1. 打开「设置 → AI 设置」。
2. 选择 Provider：
   - **OpenCode Go**：Base URL 默认 `https://opencode.ai/inference/go`，填写 OpenCode Console API Key。
   - **OpenAI 兼容服务**：填写兼容 Chat Completions 的 Base URL 与 API Key；本地 localhost 服务允许空 Key。
3. 点击「获取模型列表」，然后为「弹幕/评论分析」「知识库整理」「智能搜索」「智能推荐」分别选择模型。
4. 点击「测试连接与模型调用」，确认真实服务返回。
5. 阅读并开启「允许发送必要数据给 AI 服务」。
6. 打开任意视频详情页，使用「AI 弹幕/评论分析」「保存到知识库」「添加时间戳笔记」。

## 2. 功能入口

| 位置 | 功能 |
| --- | --- |
| 视频详情页 | AI 分析、保存到知识库、添加时间戳笔记 |
| 抽屉「AI 学习与发现」 | AI 知识库、AI 搜索、AI 推荐 |
| 搜索浮层 / 搜索结果页 | AI 智能搜索 |
| 设置页 | AI 设置、知识库、搜索/推荐入口 |

## 3. OpenCode Go 说明

- 官方端点（2026-12 核实）：`https://opencode.ai/inference/go`
- 模型列表：`GET {base}/v1/models`
- OpenAI 兼容调用：`POST {base}/openai/v1/chat/completions`
- 用量：`GET {base}/v1/usage`
- 认证：`Authorization: Bearer <key>`
- 会话：`x-opencode-session: ses_...`
- Go 主要面向 OpenCode 等 coding agent 流量，有 5 小时/周/月额度，**不是为普通消费类生产服务设计的通用 API**。
- BLOC 把 Go 作为可替换 Provider 之一；如用于面向普通用户的生产环境，请改用符合服务条款的兼容服务，并自行评估数据合规性。

## 4. 数据与隐私

- AI 请求使用独立 Ktor `HttpClient`，不携带 B 站 Cookie、buvid、登录凭据、Referer 或评论用户名/UID。
- 分析仅发送：视频标题/简介/UP 主、评论/弹幕正文、真实时间戳、点赞数（若存在）及采集说明。
- 首次发送前显示授权确认；可在设置中随时撤回。
- API Key 使用 Android Keystore（AES-GCM）加密保存；桌面端保存在受限权限文件。不会进入设置 JSON、日志、知识库备份或 Git 仓库。
- 知识库默认仅保存在本地 Room 数据库。备份 JSON 与 Markdown 导出保存在应用私有目录，不自动上传。

## 5. 知识库

- 类型：视频记录、AI 视频总结、知识点、个人笔记、评论分析、弹幕分析、AI 对话记录、复习卡片。
- 视频入库按 `sourceVideoId` 去重，重复保存会补充备注/进度。
- 笔记支持 Markdown、标签、关联视频和时间戳；当前版本图片仅支持 Markdown 外链。
- 本地检索支持标题、正文、标签、来源视频、类型、时间范围（最近 7/30 天）和标签筛选。
- 支持 JSON 备份/恢复、Markdown 导出、复习卡片（简化 SM-2）、知识关联建议（规则召回 + AI 分类，用户确认后保存）。

## 6. 智能搜索与推荐

- B 站视频结果全部来自真实 `SearchGRPC.searchAll`；AI 只做意图解析、查询扩展、重排与理由说明，候选 ID 会校验，不能生成不存在的视频。
- 个人知识库结果全部来自本地真实记录；AI 只基于检索结果回答，没有命中时明确拒绝生成。
- 混合搜索分开展示 B 站视频与本地知识库来源。
- 推荐候选来自真实 B 站搜索；规则召回 + AI 重排。无 AI 配置/授权时仍可给出规则推荐，但会明确标注。
- 反馈（喜欢、收藏、不感兴趣、已看过、加入知识库）仅本地保存，用于后续推荐；不执行任何 B 站账号操作。

## 7. 已知限制

- 需要用户自己的 AI API Key；离线环境或未授权时 AI 功能不可用。
- 当前没有向量数据库/embedding 语义检索；知识库检索是本地词法匹配 + AI 查询扩展。
- 跨平台版本未接入本地图片选择器，笔记图片仅支持 Markdown 外链。
- 评论/弹幕数据来自 B 站公开接口；接口变化、登录限制或风控可能导致数据为空，界面会显示具体失败原因。
- AI 输出可能存在错误或无法核实的时间点；时间戳跳转只对真实弹幕时间点开放，并会提示未核实时间点。
- 数据库当前为版本 1；后续字段变更必须新增显式 Room Migration，不能用破坏性迁移清空知识库。

## 8. 构建与测试

```bash
# 单元测试（含 AI 逻辑与本地 Provider 集成测试）
./gradlew :bilimiao-compose:desktopTest

# Android 完整版调试包
./gradlew :app:assembleFullDebug -Pchannel=Github
```

APK 输出：`app/build/outputs/apk/full/debug/app-full-debug.apk`

Provider 集成测试使用本地 HTTP/SSE 假服务，不访问外部 API、不包含真实密钥。
