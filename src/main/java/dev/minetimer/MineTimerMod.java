package dev.minetimer;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public class MineTimerMod implements ClientModInitializer {
    private static KeyBinding toggleHud;
    private static int tick;

    @Override
    public void onInitializeClient() {
        Tracker.init();

        toggleHud = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.minetimer.toggle_hud", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, "category.minetimer"));

        // При вході на сервер і при виході все скидається.
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> Tracker.resetAll());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> Tracker.resetAll());

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleHud.wasPressed()) {
                Tracker.cfg.hudVisible = !Tracker.cfg.hudVisible;
                Tracker.cfg.save();
            }
            if (++tick % 10 == 0) Tracker.tick(client);
        });

        HudRenderCallback.EVENT.register(Hud::render);
    }
}
