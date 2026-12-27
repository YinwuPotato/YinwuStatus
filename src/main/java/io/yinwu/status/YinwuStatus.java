package io.yinwu.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * YinwuStatus —— 不开口子，只写文件。
 *
 * <p>每 5 秒把本服 TPS/MSPT/在线人数写进 {@code plugins/YinwuStatus/status.json}，
 * 桌面挂件按 {@code port} 字段把读数贴到对应卡片上。这样不需要 RCON、不需要开 HTTP、
 * 不需要口令和端口，挂件只是读一个本地小文件。
 *
 * <p>调度统一走 {@link Bukkit#getGlobalRegionScheduler()}：Paper 1.20.1+ 与 Folia/Canvas
 * 都实现了它，而 Folia 系上 {@code BukkitScheduler} 会抛异常。
 * TPS/MSPT 三个 API 在 1.20.1 / 1.21 / Canvas 26.4.1 上都存在（MSPT 为近 100 tick 平均）。
 */
public final class YinwuStatus extends JavaPlugin {

    private static final long PERIOD_TICKS = 100L; // 5 秒
    private static final int MOVE_ATTEMPTS = 5; // 改名被读者占用时最多等 4×10ms

    private ThreadPoolExecutor writer;
    private boolean warned; // 只由写入线程访问

    private record Snapshot(int port, double tps1m, double tps5m, double tps15m, double mspt,
                            int online, int max, long updated) {
        String json() {
            return String.format(Locale.ROOT,
                    "{\"port\":%d,\"tps1m\":%.2f,\"tps5m\":%.2f,\"tps15m\":%.2f,\"mspt\":%.2f,"
                            + "\"online\":%d,\"max\":%d,\"updated\":%d}%n",
                    port, tps1m, tps5m, tps15m, mspt, online, max, updated);
        }
    }

    @Override
    public void onEnable() {
        Path file = getDataFolder().toPath().resolve("status.json");
        Logger logger = getLogger();
        // 磁盘长期繁忙时，只保留最新一份待写快照。绝不在调度线程回退执行写盘。
        writer = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(1),
                runnable -> {
                    Thread thread = new Thread(runnable, "yinwu-status-writer");
                    thread.setDaemon(true);
                    return thread;
                }, new ThreadPoolExecutor.DiscardOldestPolicy());
        Bukkit.getGlobalRegionScheduler().runAtFixedRate(this, task -> {
            double[] tps = Bukkit.getTPS();
            Snapshot snapshot = new Snapshot(Bukkit.getPort(), tps[0], tps[1], tps[2],
                    Bukkit.getAverageTickTime(), Bukkit.getOnlinePlayers().size(), Bukkit.getMaxPlayers(),
                    System.currentTimeMillis());
            writer.execute(() -> write(snapshot, file, logger));
        }, 20L, PERIOD_TICKS);
    }

    @Override
    public void onDisable() {
        if (writer == null) {
            return;
        }
        writer.shutdown();
        try {
            if (!writer.awaitTermination(500L, TimeUnit.MILLISECONDS)) {
                writer.shutdownNow();
            }
        } catch (InterruptedException ex) {
            writer.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private void write(Snapshot snapshot, Path file, Logger logger) {
        try {
            Path temp = file.resolveSibling("status.json.tmp");
            Files.createDirectories(file.getParent());
            Files.writeString(temp, snapshot.json(), StandardCharsets.UTF_8);
            // Windows 上占用文件时最多退避四次。只在专用写入线程内等待。
            for (int attempt = 1; ; attempt++) {
                try {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                    break;
                } catch (IOException ex) {
                    if (attempt >= MOVE_ATTEMPTS) {
                        throw ex;
                    }
                    Thread.sleep(10L);
                }
            }
            warned = false;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException ex) {
            if (!warned) {
                warned = true;
                logger.warning("写 status.json 失败: " + ex);
            }
        }
    }
}
