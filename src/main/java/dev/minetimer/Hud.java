package dev.minetimer;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.render.RenderTickCounter;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Маленьке HUD. Рядки малюються з готового списку (оновлюється раз на 0,5 с), тож це дешево.
 * Коли відкритий чат: перетягуй за заголовок, клік по рядку вмикає/вимикає зону,
 * кнопка внизу скидає всі таймери.
 */
public final class Hud {
    private static final int LINE = 10;
    private static boolean wasDown;
    private static boolean dragging;
    private static double dragDx, dragDy;

    private Hud() {
    }

    public static void render(DrawContext ctx, RenderTickCounter tickCounter) {
        MinecraftClient mc = MinecraftClient.getInstance();
        Config cfg = Tracker.cfg;
        if (cfg == null || mc.player == null || mc.options.hudHidden || !cfg.hudVisible) {
            wasDown = false;
            dragging = false;
            return;
        }
        TextRenderer tr = mc.textRenderer;
        boolean chat = mc.currentScreen instanceof ChatScreen;
        List<Tracker.Row> rows = Tracker.rows;
        String header = "BoxHelper · онлайн: " + Tracker.online;
        String button = "[Скинути все]";

        int nameW = 0, timeW = 0, estW = 0;
        for (Tracker.Row r : rows) {
            nameW = Math.max(nameW, tr.getWidth(r.name));
            timeW = Math.max(timeW, tr.getWidth(r.time));
            estW = Math.max(estW, tr.getWidth(r.est));
        }
        int cols = nameW + 8 + timeW + (estW > 0 ? 8 + estW : 0);
        int w = Math.max(Math.max(tr.getWidth(header), chat ? tr.getWidth(button) : 0), cols) + 8;
        int rowsTop = 3 + LINE + 2;
        int h = rowsTop + rows.size() * LINE + (chat ? LINE + 2 : 0) + 3;

        int sw = mc.getWindow().getScaledWidth();
        int sh = mc.getWindow().getScaledHeight();
        cfg.hudX = clamp(cfg.hudX, 0, Math.max(0, sw - w));
        cfg.hudY = clamp(cfg.hudY, 0, Math.max(0, sh - h));

        handleMouse(mc, cfg, chat, w, h, rowsTop, rows, sw, sh);

        int x = cfg.hudX, y = cfg.hudY;
        ctx.fill(x, y, x + w, y + h, 0x99000000);
        ctx.drawText(tr, header, x + 4, y + 3, 0xFFFFFFFF, true);
        for (int i = 0; i < rows.size(); i++) {
            Tracker.Row r = rows.get(i);
            int ry = y + rowsTop + i * LINE;
            ctx.drawText(tr, r.name, x + 4, ry, r.color, true);
            ctx.drawText(tr, r.time, x + 4 + nameW + 8, ry, r.color, true);
            if (!r.est.isEmpty()) {
                ctx.drawText(tr, r.est, x + 4 + nameW + 8 + timeW + 8, ry, 0xFF888888, true);
            }
        }
        if (chat) {
            ctx.drawText(tr, button, x + 4, y + rowsTop + rows.size() * LINE + 2, 0xFFFF7777, true);
        }
    }

    private static void handleMouse(MinecraftClient mc, Config cfg, boolean chat, int w, int h,
                                    int rowsTop, List<Tracker.Row> rows, int sw, int sh) {
        boolean down = chat && GLFW.glfwGetMouseButton(mc.getWindow().getHandle(),
                GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        double mx = mc.mouse.getX() * sw / (double) mc.getWindow().getWidth();
        double my = mc.mouse.getY() * sh / (double) mc.getWindow().getHeight();
        int x = cfg.hudX, y = cfg.hudY;

        if (down && !wasDown && mx >= x && mx < x + w && my >= y && my < y + h) {
            if (my < y + rowsTop) {
                dragging = true;
                dragDx = mx - x;
                dragDy = my - y;
            } else {
                int idx = (int) Math.floor((my - (y + rowsTop)) / LINE);
                if (idx >= 0 && idx < rows.size()) {
                    Tracker.toggle(rows.get(idx).zone);
                } else {
                    Tracker.resetAll();
                }
            }
        }
        if (dragging) {
            if (down) {
                cfg.hudX = (int) (mx - dragDx);
                cfg.hudY = (int) (my - dragDy);
            } else {
                dragging = false;
                cfg.save();
            }
        }
        wasDown = down;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
