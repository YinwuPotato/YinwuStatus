# YinwuStatus · 状态上报

[下载最新版本](https://github.com/YinwuPotato/YinwuStatus/releases/latest) · **1.0.2** · Paper API 1.20.1 · Java 17 字节码

定期把本服 TPS、MSPT 和在线人数写入 `plugins/YinwuStatus/status.json`。桌面挂件可按 `port` 匹配服务器。插件只写本地文件，无需 HTTP 端口、口令或 RCON。

## 1.0.2 更新

- 全局调度线程只采集 TPS、MSPT 和人数，写盘与文件占用重试由后台线程完成。
- 磁盘忙时仅保留最新一份待写快照，避免恢复后连续写入过期数据。采样周期仍为 100 tick，JSON 路径和字段不变。

## 兼容与冲突

每个后端服只安装一份 YinwuStatus。多台服应使用各自的数据目录，避免多个进程覆盖同一份 `status.json`。桌面挂件只需读取该文件。

## 安装和验证

1. 将 `yinwu-status-1.0.2.jar` 放进每个需要监控的后端服的 `plugins/`，移走旧版并重启。Velocity 代理无需安装。
2. 启用约 20 tick 后检查 `plugins/YinwuStatus/status.json`。插件每 100 tick 刷新一次，满速时约 5 秒。
3. 检查两次读取的 `updated` 是否递增。原配套挂件在超过 30 秒没有新读数时会提示「TPS 数据已过期」。

编译基于 Paper 1.20.1 API，面向提供相同调度和统计接口的 Paper 1.20.1、1.21 及 Canvas 26.4.1 等服务端。插件声明 `folia-supported: true`，使用 `Bukkit.getGlobalRegionScheduler()` 调度。实际 Java 版本还须满足服务端要求。

## 数据格式

```json
{
  "port": 25565,
  "tps1m": 20.00,
  "tps5m": 20.00,
  "tps15m": 20.00,
  "mspt": 4.20,
  "online": 12,
  "max": 60,
  "updated": 1763872000000
}
```

| 字段 | 含义 |
| --- | --- |
| `port` | 本服监听端口 |
| `tps1m`、`tps5m`、`tps15m` | 近 1、5、15 分钟的 TPS |
| `mspt` | 近 100 tick 的平均耗时，单位为毫秒 |
| `online`、`max` | 当前在线人数、人数上限 |
| `updated` | 采样时的 Unix 毫秒时间戳 |

先写入同目录的 `status.json.tmp`，再替换正式文件，避免读到半份 JSON。若 Windows 上读者正在占用文件，插件最多重试 4 次，每次间隔 10 毫秒。重试只在后台线程等待。持续失败时检查日志和目录权限。

## 构建与批量部署

用 JDK 17 或更高版本运行 `mvn clean package`，产物为 `target/yinwu-status-1.0.2.jar`。

已有本地 Paper 依赖的 Windows 用户也可以使用原构建脚本。将环境变量 `YINWU_SERVER_ROOT` 设为各服务端的上级目录，默认值为用户文档目录下的 `Yinwu_release`。脚本从该目录下的 `Game/libraries/io/papermc/paper/paper-api/1.20.1-R0.1-SNAPSHOT/` 读取 API。

| 命令 | 结果 |
| --- | --- |
| `build.bat` | 使用 `javac --release 17` 构建，产物位于项目根目录 |
| `build.bat -Deploy` | 构建后复制到根目录下各个同时包含 `plugins/` 与 `server.properties` 的子目录 |

**批量部署前请确认目标目录并停服。** `-Deploy` 会尝试删除目标插件目录里的其他 `yinwu-status-*.jar` 并替换当前版本。完成后重启各服。
