package dev.microshow;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Microshow implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("microshow");
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("microshow.json");
    private static Settings settings = new Settings();
    private KeyMapping toggle;
    private KeyMapping options;
    private Target target;

    @Override
    public void onInitializeClient() {
        try {
            settings = Settings.loadClient(FILE);
        } catch (IOException ex) {
            LOG.warn("Using default settings for microshow", ex);
        }
        var category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("microshow", "main"));
        toggle = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.microshow.toggle", InputConstants.KEY_Y, category));
        options = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.microshow.options", InputConstants.KEY_U, category));
        Path keyFile = FabricLoader.getInstance().getGameDir().resolve("options.txt");
        try {
            if (Files.isRegularFile(keyFile)) {
                List<String> lines = Files.readAllLines(keyFile);
                importBinding(toggle, lines);
                importBinding(options, lines);
            }
        } catch (IOException ex) {
            LOG.warn("Could not import previous key bindings", ex);
        }
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        HudElementRegistry.attachElementAfter(VanillaHudElements.BOSS_BAR,
                Identifier.fromNamespaceAndPath("microshow", "target"), this::draw);
    }

    // Vanilla loads and saves bindings by name. Never edit the player's options.txt ourselves.
    static void importBinding(KeyMapping binding, List<String> lines) {
        String name = "key_" + binding.getName() + ":";
        if (lines.stream().anyMatch(line -> line.startsWith(name))) return;
        String previous = name.replace("key.microshow.", "key.guanwei.");
        for (String line : lines) {
            if (!line.startsWith(previous)) continue;
            try {
                binding.setKey(InputConstants.getKey(line.substring(previous.length())));
            } catch (IllegalArgumentException | IndexOutOfBoundsException ex) {
                LOG.warn("Ignoring invalid previous binding for {}", binding.getName());
            }
            return;
        }
    }

    private void tick(Minecraft mc) {
        while (toggle.consumeClick()) {
            if (mc.player == null || mc.gui.screen() != null) continue;
            Settings next = settings.copy();
            next.enabled = !next.enabled;
            boolean saved = apply(next);
            mc.player.sendOverlayMessage(tr(saved ? (next.enabled ? "enabled" : "disabled") : "save_failed"));
        }
        while (options.consumeClick()) {
            if (mc.player != null && mc.gui.screen() == null) mc.gui.setScreen(new SettingsScreen(settings.copy()));
        }
        // Sample at most once per client tick, even on a high refresh-rate monitor.
        target = visible(mc) ? Target.read(mc, settings) : null;
    }

    private static boolean visible(Minecraft mc) {
        return settings.enabled && mc.level != null && mc.player != null && mc.player.isAlive()
                && mc.gameMode != null && mc.gui.screen() == null && mc.gui.overlay() == null
                && !mc.gui.hud.isHidden() && !mc.getDebugOverlay().showDebugScreen()
                && !mc.options.keyPlayerList.isDown();
    }

    private void draw(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (target != null && visible(mc) && target.stillValid(mc)) {
            TargetHud.draw(graphics, mc, target, settings);
        }
    }

    static Component tr(String key, Object... args) {
        return Component.translatable("microshow." + key, args);
    }

    static boolean apply(Settings next) {
        settings = next.copy();
        try {
            settings.save(FILE);
            return true;
        } catch (IOException ex) {
            LOG.warn("Cannot write {}", FILE, ex);
            return false;
        }
    }
}
