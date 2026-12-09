package dev.minetimer;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Уся логіка: читання таймера, прив'язка до зони, сповіщення, навчання КД. Все в потоці клієнта. */
public final class Tracker {
    public static Config cfg;
    public static int online;
    public static volatile List<Row> rows = new ArrayList<>();

    private static final Pattern TIME = Pattern.compile("(\\d{1,3}):(\\d{2})");
    private static int tickCounter;

    private Tracker() {
    }

    public static final class Row {
        public Zone zone;
        public String name;
        public String time;
        public String est;
        public int color;
    }

    public static void init() {
        cfg = Config.load();
    }

    public static void resetAll() {
        if (cfg == null) return;
        for (Zone z : cfg.zones) z.resetState();
        online = 0;
        rows = new ArrayList<>();
    }

    /** Викликається міксином при кожному тексті над хотбаром. */
    public static void onOverlay(Text message) {
        if (cfg == null) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || message == null) return;
        String s = message.getString();
        if (s.isEmpty()) return;
        if (!s.toLowerCase(Locale.ROOT).contains(cfg.timerKeyword.toLowerCase(Locale.ROOT))) return;
        Matcher m = TIME.matcher(s);
        if (!m.find()) return;
        int sec = Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2));

        Zone z = resolve(mc);
        if (z == null || !z.enabled) return;
        apply(z, sec);
    }

    /** До якої зони належить таймер: спершу блок під прицілом, потім найближча зона. */
    private static Zone resolve(MinecraftClient mc) {
        if (mc.crosshairTarget instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            Vec3d c = Vec3d.ofCenter(hit.getBlockPos());
            Zone found = null;
            int n = 0;
            for (Zone z : cfg.zones) {
                if (z.box().expand(1.5).contains(c)) {
                    found = z;
                    n++;
                }
            }
            if (n == 1) return found;
        }
        Vec3d p = mc.player.getEyePos();
        Zone best = null;
        double d1 = Double.MAX_VALUE, d2 = Double.MAX_VALUE;
        for (Zone z : cfg.zones) {
            double d = dist(z.box(), p);
            if (d < d1) {
                d2 = d1;
                d1 = d;
                best = z;
            } else if (d < d2) {
                d2 = d;
            }
        }
        if (best == null || d1 > cfg.radius) return null;
        if (d2 != Double.MAX_VALUE && d2 - d1 < cfg.ambiguityMargin) return null;
        return best;
    }

    private static double dist(Box b, Vec3d p) {
        double dx = Math.max(Math.max(b.minX - p.x, 0), p.x - b.maxX);
        double dy = Math.max(Math.max(b.minY - p.y, 0), p.y - b.maxY);
        double dz = Math.max(Math.max(b.minZ - p.z, 0), p.z - b.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static void apply(Zone z, int sec) {
        long now = System.currentTimeMillis();

        // Навчання: щойно шахта оновилась і одразу з'явився новий таймер = повний КД при поточному онлайні.
        if (z.lastReadyMs > 0) {
            long since = now - z.lastReadyMs;
            if (since <= cfg.learnWindowSeconds * 1000L) {
                Integer est = z.estimate(online, cfg.relPerPlayer);
                boolean plausible = est != null ? sec >= est * 0.5 : sec >= 20;
                int total = (int) Math.round(sec + since / 1000.0);
                if (online > 0 && plausible && total >= 20 && total <= 7200) {
                    z.addSample(online, total);
                    cfg.save();
                    z.lastReadyMs = 0;
                }
            } else {
                z.lastReadyMs = 0;
            }
        }

        // Одразу записуємо КД: на початку циклу найбільший побачений таймер = (мінімум) повний КД.
        long expectedMs = z.seen ? z.readyAtMs - now : -1;
        boolean newCycle = !z.seen || sec * 1000L > expectedMs + 3000;
        if (newCycle || sec > z.cycleMax) z.cycleMax = sec;
        if (online > 0 && z.cycleMax >= 15 && (z.samples == null || z.samples.isEmpty())) {
            if (z.provisional == null || z.provisional[0] != online || z.cycleMax > z.provisional[1]) {
                z.provisional = new int[]{online, z.cycleMax};
                cfg.save();
            }
        }

        // Таймер із сервера завжди головніший за власний відлік моду.
        z.seen = true;
        z.readyAtMs = now + sec * 1000L;
        z.readyNotified = false;
        z.preWarned = sec <= cfg.preWarnSeconds;
    }

    /** Викликається раз на 10 тіків (0,5 с). */
    public static void tick(MinecraftClient mc) {
        if (cfg == null || mc.player == null || mc.world == null) return;
        tickCounter++;
        if (tickCounter % 4 == 0) {
            ClientPlayNetworkHandler h = mc.getNetworkHandler();
            online = h == null ? 0 : h.getPlayerList().size();
        }
        long now = System.currentTimeMillis();
        for (Zone z : cfg.zones) {
            if (!z.seen || !z.enabled) continue;
            long rem = z.readyAtMs - now;
            if (rem <= 0) {
                if (!z.readyNotified) {
                    z.readyNotified = true;
                    z.lastReadyMs = z.readyAtMs;
                    notifyReady(mc, z);
                    Integer est = z.estimate(online, cfg.relPerPlayer);
                    if (cfg.autoRepeat && est != null) {
                        z.readyAtMs = now + est * 1000L;
                        z.readyNotified = false;
                        z.preWarned = false;
                    }
                }
            } else if (!z.preWarned && rem <= cfg.preWarnSeconds * 1000L) {
                z.preWarned = true;
                notifyPre(mc, z, (int) Math.ceil(rem / 1000.0));
            }
        }
        rebuildRows(now);
    }

    private static void rebuildRows(long now) {
        List<Row> list = new ArrayList<>();
        for (Zone z : cfg.zones) {
            boolean show = (z.seen && z.enabled) || !z.enabled;
            if (!show) continue;
            Row r = new Row();
            r.zone = z;
            r.name = z.name;
            Integer est = z.estimate(online, cfg.relPerPlayer);
            boolean exact = z.samples != null && !z.samples.isEmpty();
            r.est = est == null ? "" : (exact ? "~" : "≥") + fmt(est);
            if (!z.enabled) {
                r.time = "вимк.";
                r.color = 0xFF777777;
                r.est = "";
            } else {
                long rem = z.readyAtMs - now;
                if (rem <= 0) {
                    r.time = "ГОТОВА";
                    r.color = 0xFF55FF55;
                } else {
                    r.time = fmt((int) Math.ceil(rem / 1000.0));
                    r.color = rem <= cfg.preWarnSeconds * 1000L ? 0xFFFFD555 : 0xFFFFFFFF;
                }
            }
            list.add(r);
        }
        rows = list;
    }

    public static String fmt(int sec) {
        return (sec / 60) + ":" + (sec % 60 < 10 ? "0" : "") + (sec % 60);
    }

    private static void notifyReady(MinecraftClient mc, Zone z) {
        beep(mc, 1.4f);
        mc.inGameHud.getChatHud().addMessage(
                Text.literal("[BoxHelper] " + z.name + " оновилась!").formatted(Formatting.GREEN));
    }

    private static void notifyPre(MinecraftClient mc, Zone z, int secLeft) {
        beep(mc, 0.8f);
        mc.inGameHud.getChatHud().addMessage(
                Text.literal("[BoxHelper] " + z.name + ": ще ~" + secLeft + " с").formatted(Formatting.YELLOW));
    }

    private static void beep(MinecraftClient mc, float pitch) {
        mc.getSoundManager().play(PositionedSoundInstance.master(
                SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, pitch, (float) cfg.volume));
    }

    public static void toggle(Zone z) {
        z.enabled = !z.enabled;
        z.resetState();
        cfg.save();
        rebuildRows(System.currentTimeMillis());
    }
}
