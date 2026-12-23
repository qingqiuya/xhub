# 汐枢 · XHub

> 家庭服务器统一管理中心 — 桌面客户端（Kotlin + Compose Desktop，Linux / Windows 同一套代码）

一个开源的、可自己定制的「家里的机器」汇总面板：所有设备列在一张表里，点开看信息，点一下直接在窗口里开 SSH 终端。设备清单在界面里手动增删改，存在本地 JSON 里。

## 功能（v0.9.0）

- **批量执行**：多选设备，手动提交普通运维命令（可多行），最多 8 台并行，单台 30 秒超时。逐台显示状态、退出码、耗时及末尾 12 KiB 的合并输出。超时会终止本地 SSH 客户端，不保证远端任务停止。
- **监控**：面板打开时每 30 秒更新，也可手动刷新。展示直连 SSH banner 延迟及在线统计，并通过非交互 SSH 读取 Linux 主机名、运行时长、负载、内存、根分区和可用温度；无免密访问或不支持的指标显示不可用。
- **审计日志**：设备、项目、终端、批量执行和文件操作写入 `~/.config/xhub/audit.log`；页面查看最近 500 条，支持关键字和类型筛选，无清空按钮。不写命令原文、输出、文件内容或认证配置，仅保存操作元数据与批量结果摘要。
- **多终端标签**：底部终端 dock，可同时开多个标签（本地 shell 或各设备 SSH），标签间随时切换、单独关闭，可展开 / 收起 / 隐藏
- **本地项目**：像 VSCode 的最近项目列表，存 `~/.config/xhub/projects.json`；每张卡片一键「打开文件 / 终端 / VSCode」，可填备注、用目录选择器添加
- **文件管理 + 编辑器**：目录浏览（上级 / 刷新 / 新建文件 / 新建目录 / 重命名 / 删除 / 显示隐藏文件 / 在终端打开），点文件在右侧多标签编辑器打开，带行号、Ctrl+S 保存、重新加载、只读保护（大文件 / 二进制）、用系统应用打开
- **真实探活**：启动/手动刷新/每 30 秒 并发对全部设备做 TCP 连接 + 读 SSH banner（首行 `SSH-` 才算已连接）；TCP 通但非 SSH 标「SSH 异常」，连不上标「离线」
- **设备列表**：顶部统计（已登记 / 在线 / 异常），卡片显示名称、型号、分组、状态
- **分组可自定义、可多个**：设备的 `groups` 是字符串数组，名字随便起、数量随意（如 `["内网","存储"]`、`["VPS","公网"]`）；侧栏自动列出出现过的分组，点一下就筛选；表单里可输入新分组名点「＋ 添加」，也可点已有分组，已选的点 ✕ 移除；一个都没有 = 未分组
- **设备增删改**：界面里「＋ 添加设备」「编辑设备」「删除设备」（两步确认），自动保存到 `~/.config/xhub/devices.json`
- **内嵌 SSH 终端**：点「打开 SSH 终端」打开真 PTY 终端（JediTerm + pty4j），深色主题
  - 填了 SSH 别名 → 执行 `ssh <别名>`，走你 `~/.ssh/config` 里的 IdentityFile / ProxyJump / KexAlgorithms 等
  - 没填别名 → 执行 `ssh <用户>@<主机> [-p 端口]`
- **跨平台**：Linux（deb）/ Windows（MSI）同一套代码，pty4j 自带 Linux 原生 PTY 与 Windows ConPTY

## 截图

![XHub 界面](docs/screenshot.png)

## 运行

需要 JDK 25（`jvmToolchain(25)`，Gradle wrapper 会自己下）。

```bash
./gradlew run
```

首次启动没有配置文件，会带 3 台占位示例设备（`192.168.1.x` / `203.0.113.10`），在界面里改掉或删掉就行。

## 打包安装包

```bash
./gradlew packageDeb   # Linux: build/compose/binaries/main/deb/
./gradlew packageMsi   # Windows: build/compose/binaries/main/msi/
```

## 设备 / 项目清单存储

`~/.config/xhub/devices.json`（Windows 下是 `%USERPROFILE%\.config\xhub\devices.json`），也可以直接用文本编辑器改：

```json
[
  {
    "id": "nas",
    "name": "我的 NAS",
    "subtitle": "N100 · 4 盘位",
    "host": "192.168.1.10",
    "user": "demo",
    "port": 22,
    "sshAlias": "nas",
    "groups": ["内网", "存储"],
    "status": "CONNECTED",
    "jump": null,
    "role": "文件存储"
  }
]
```

| 字段 | 说明 |
|---|---|
| `id` | 唯一标识（自动生成，一般不用改） |
| `name` | 显示名称 |
| `subtitle` | 型号 / 配置副标题 |
| `host` | 主机 IP 或域名 |
| `user` | SSH 用户（默认 `root`） |
| `port` | SSH 端口（默认 22） |
| `sshAlias` | `~/.ssh/config` 里的 Host 别名，填了优先用它 |
| `jump` | 跳板机别名（只用于展示；实际跳板由 ssh config 的 ProxyJump 生效） |
| `groups` | 自定义分组标签（字符串数组，任意多个，空数组 = 未分组） |
| `status` | `CONNECTED` / `OFFLINE` / `ERROR`（启动后会被真实探活结果覆盖显示，字段本身只作初值） |
| `role` | 用途一句话 |

## 技术栈

- Kotlin 2.4 + Compose Desktop 1.12（Material 3）
- [JediTerm](https://github.com/JetBrains/jediterm) 3.76（终端模拟 UI，Swing 组件通过 `SwingPanel` 嵌入 Compose）
- [pty4j](https://github.com/JetBrains/pty4j) 0.13.10（真 PTY / ConPTY）
- Gson 2.11（设备 JSON 存取）

JediTerm 的 Maven 仓库是 JetBrains 的 `intellij-dependencies`，`settings.gradle.kts` 里已配好。

## 计划

- [x] 真实探活（并发 TCP + SSH banner）
- [x] 多终端标签页
- [x] 状态监控（负载 / 内存 / 磁盘）
- [x] 批量执行命令
- [x] 审计日志
- [ ] 远程唤醒（仅手动确认，不自动触发）

## License

[MIT](LICENSE)
