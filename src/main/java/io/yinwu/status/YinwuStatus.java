package io.yinwu.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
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
 * TPS/MSPT 三个 API 在 1.20.1 / 1.21 / Canvas 26.3 上都存在（MSPT 为近 100 tick 平均）。
 */
public final class YinwuStatus extends JavaPlugin {

    private static final long PERIOD_TICKS = 100L; // 5 秒
    private static final int MOVE_ATTEMPTS = 5; // 改名被读者占用时最多等 4×10ms

    private Path file;
    private boolean warned;

    @Override
    public void onEnable() {
        file = getDataFolder().toPath().resolve("status.json");
        Bukkit.getGlobalRegionScheduler().runAtFixedRate(this, task -> write(), 20L, PERIOD_TICKS);
    }

    private void write() {
        try {
            double[] tps = Bukkit.getTPS();
            double mspt = Bukkit.getAverageTickTime();
            String json = String.format(Locale.ROOT,
                    "{\"port\":%d,\"tps1m\":%.2f,\"tps5m\":%.2f,\"tps15m\":%.2f,\"mspt\":%.2f,"
                            + "\"online\":%d,\"max\":%d,\"updated\":%d}%n",
                    Bukkit.getPort(), tps[0], tps[1], tps[2], mspt,
                    Bukkit.getOnlinePlayers().size(), Bukkit.getMaxPlayers(),
                    System.currentTimeMillis());
            // 先写临时文件再改名，避免挂件读到写了一半的 JSON。
            Path temp = file.resolveSibling("status.json.tmp");
            Files.createDirectories(file.getParent());
            Files.writeString(temp, json, StandardCharsets.UTF_8);
            // Windows 上挂件或杀毒正开着 status.json 时，改名会被拒（另一个程序正在使用此文件）。
            // 占用窗口只有几毫秒，退避重试即可；最坏在这个 tick 上多停 40ms，且只在撞车时发生。
            for (int attempt = 1; !replace(temp); attempt++) {
                if (attempt >= MOVE_ATTEMPTS) {
                    throw new IOException("status.json 被占用，" + attempt + " 次改名都失败");
                }
                Thread.sleep(10L);
            }
            warned = false;
        } catch (Throwable throwable) {
            if (!warned) {
                warned = true;
                getLogger().warning("写 status.json 失败: " + throwable);
            }
        }
    }

    /** 改名替换；被占用返回 false，由调用方隔一会儿再来。 */
    private boolean replace(Path temp) {
        try {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException locked) {
            return false;
        }
    }
}
