package dev.microshow;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import dev.microshow.mixin.MiningAccess;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/** Only loaded by the isolated Fabric clientGameTest task. */
public final class InGameTest implements FabricClientGameTest {
    private static final Settings DEFAULTS = new Settings();
    private static final BlockPos ORE = new BlockPos(0, 101, 3);

    @Override
    public void runTest(ClientGameTestContext ctx) {
        ctx.getInput().resizeWindow(1280, 720);
        try (var game = ctx.worldBuilder().setUseConsistentSettings(true).create()) {
            game.getConnection().waitForChunksDownload();
            if (Boolean.getBoolean("microshow.testMigration")) checkMigration(ctx);
            ctx.runOnClient(mc -> {
                check(Microshow.apply(DEFAULTS), "writable test config");
                mc.getLanguageManager().setSelected("zh_cn");
                mc.getLanguageManager().onResourceManagerReload(mc.getResourceManager());
                check(Microshow.tr("title").getString().equals("microshow  ·  准星提示"), "Chinese title");
            });
            prepare(ctx, game);
            EdgeCases.registry(ctx);
            health(ctx, game);
            EdgeCases.blockCases(ctx, game);
            mining(ctx, game);
            crops(ctx, game);
            settings(ctx);
            System.out.println("PASS microshow client game tests");
        }
    }

    private static KeyMapping key(Minecraft mc, String name) {
        return Arrays.stream(mc.options.keyMappings)
                .filter(binding -> binding.getName().equals("key.microshow." + name)).findFirst().orElseThrow();
    }

    private static void checkMigration(ClientGameTestContext ctx) {
        Settings first = config();
        check(!first.enabled && !first.portraits && first.position == Settings.Position.LEFT
                && first.range == Settings.Range.FAR, "migrated config on startup");
        ctx.runOnClient(mc -> {
            check(key(mc, "toggle").saveString().equals("key.keyboard.j"), "old toggle binding");
            check(key(mc, "options").saveString().equals("key.keyboard.k"), "old settings binding");
        });
        ctx.getInput().pressKey(InputConstants.KEY_J);
        ctx.waitTicks(5);
        check(config().enabled, "imported toggle pressed");
        ctx.getInput().pressKey(InputConstants.KEY_K);
        ctx.waitForScreen(SettingsScreen.class);
        shot(ctx, "migration");
        ctx.clickScreenButton("gui.cancel");
        ctx.waitFor(mc -> mc.gui.screen() == null, 40);
        ctx.runOnClient(mc -> {
            KeyMapping toggle = key(mc, "toggle"), options = key(mc, "options");
            Microshow.importBinding(toggle, List.of("key_key.guanwei.toggle:key.keyboard.g",
                    "key_key.microshow.toggle:key.keyboard.j"));
            check(toggle.saveString().equals("key.keyboard.j"), "keep newer binding");
            Microshow.importBinding(options, List.of("key_key.guanwei.options:key.mouse.middle"));
            check(options.saveString().equals("key.mouse.middle"), "import mouse binding");
            Microshow.importBinding(options, List.of("key_key.guanwei.options:key.keyboard.unknown"));
            check(options.isUnbound(), "keep unbound key");
            toggle.setKey(toggle.getDefaultKey());
            options.setKey(options.getDefaultKey());
            KeyMapping.resetMapping();
        });
        System.out.println("PASS migrated config, J/K key presses, mouse, unbound and existing key preference");
    }

    private static void prepare(ClientGameTestContext ctx, TestSingleplayerContext game) {
        var server = game.getServer();
        server.runOnServer(s -> s.getGameRules().set(GameRules.RANDOM_TICK_SPEED, 0, s));
        server.runCommand("fill -9 99 -6 9 99 13 minecraft:grass_block");
        server.runCommand("fill -2 99 -2 2 99 12 minecraft:stone_bricks");
        server.runCommand("fill -9 100 12 9 103 12 minecraft:spruce_planks");
        server.runCommand("fill -9 104 12 9 104 12 minecraft:dark_oak_log");
        for (int x : new int[]{-6, -2, 2, 6}) {
            server.runCommand("fill " + x + " 100 11 " + x + " 104 11 minecraft:dark_oak_log");
            server.runCommand("setblock " + x + " 100 10 minecraft:chiseled_stone_bricks");
            server.runCommand("setblock " + x + " 101 10 minecraft:lantern");
        }
        for (int x : new int[]{-3, 3}) {
            server.runCommand("fill " + x + " 100 1 " + x + " 100 10 minecraft:azalea_leaves[persistent=true]");
            server.runCommand("fill " + x + " 101 4 " + x + " 101 8 minecraft:flowering_azalea_leaves[persistent=true]");
        }
        server.runCommand("tp @a 0.5 100 0.5 0 9");
        server.runOnServer(s -> game.getConnection().getServerPlayer().setGameMode(GameType.SURVIVAL));
        ctx.waitFor(mc -> mc.player != null && Math.abs(mc.player.getY() - 100) < 0.01 && !mc.player.isCreative(), 120);
        ctx.waitTicks(20);
        ctx.runOnClient(mc -> mc.gui.hud.getChat().clearMessages(true));
    }

    private static void health(ClientGameTestContext ctx, TestSingleplayerContext game) {
        var server = game.getServer();
        var connection = game.getConnection();
        int zombieId = server.computeOnServer(s -> {
            var level = connection.getServerLevel();
            var zombie = new Zombie(level);
            zombie.setPos(.5, 100, 3.3);
            zombie.setYRot(180);
            zombie.setYHeadRot(180);
            zombie.setYBodyRot(180);
            zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
            zombie.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.CHAINMAIL_CHESTPLATE));
            zombie.setNoAi(true);
            zombie.setPersistenceRequired();
            zombie.setHealth(13.5f);
            level.addFreshEntity(zombie);
            return zombie.getId();
        });
        ctx.waitFor(mc -> Target.read(mc, DEFAULTS) instanceof Target.Creature c && c.entity().getId() == zombieId
                && c.entity().getHealth() == 13.5f && c.entity().getArmorValue() > 0 && !c.distant(), 100);
        ctx.waitTicks(10);
        shot(ctx, "health");
        checkBar(ctx, "health", 0xFF697F, 75, 8);
        EdgeCases.layout(ctx, game);
        ctx.runOnClient(mc -> {
            var noMobs = new Settings();
            noMobs.mobs = false;
            check(Target.read(mc, noMobs) == null, "mob switch");
            checkPlayer(mc);
        });

        server.runOnServer(s -> ((Zombie) connection.getServerLevel().getEntity(zombieId)).setHealth(5));
        ctx.waitFor(mc -> Target.read(mc, DEFAULTS) instanceof Target.Creature c && c.entity().getHealth() == 5, 60);
        ctx.waitTicks(4);
        shot(ctx, "hurt");
        checkBar(ctx, "hurt", 0xFF697F, 28, 8);
        ctx.getInput().pressKey(InputConstants.KEY_F1);
        ctx.waitFor(mc -> mc.gui.hud.isHidden(), 40);
        ctx.waitTicks(3);
        shot(ctx, "hidden");
        checkBar(ctx, "hidden", 0xFF697F, 0, 8);
        ctx.getInput().pressKey(InputConstants.KEY_F1);
        ctx.waitFor(mc -> !mc.gui.hud.isHidden(), 40);
        server.runOnServer(s -> connection.getServerLevel().getEntity(zombieId).discard());

        server.runCommand("tp @a 0.5 100 0.5 0 5");
        int cowId = server.computeOnServer(s -> {
            var level = connection.getServerLevel();
            var cow = new Cow(EntityTypes.COW, level);
            cow.setPos(.5, 100, 8.5);
            cow.setNoAi(true);
            cow.setYRot(180);
            cow.setYHeadRot(180);
            cow.setYBodyRot(180);
            level.addFreshEntity(cow);
            return cow.getId();
        });
        ctx.waitFor(mc -> Target.read(mc, DEFAULTS) instanceof Target.Creature c && c.entity().getId() == cowId
                && c.distant() && c.distance() > 7, 100);
        ctx.waitTicks(6);
        shot(ctx, "range");
        EdgeCases.turn(ctx);
        server.runCommand("bossbar add microshow:test \"测试首领\"");
        server.runCommand("bossbar set microshow:test value 65");
        server.runCommand("bossbar set microshow:test players @a");
        ctx.waitTicks(6);
        shot(ctx, "boss");
        checkBar(ctx, "boss", 0xFF697F, 112, 24);
        server.runCommand("bossbar remove microshow:test");
        ctx.runOnClient(mc -> {
            Settings vanilla = new Settings();
            vanilla.range = Settings.Range.VANILLA;
            check(mc.hitResult.getType() == HitResult.Type.MISS && Target.read(mc, vanilla) == null, "unchanged reach");
        });
        server.runCommand("fill -1 100 6 1 102 6 minecraft:stone");
        ctx.waitFor(mc -> mc.level.getBlockState(new BlockPos(0, 101, 6)).is(Blocks.STONE)
                && Target.read(mc, DEFAULTS) == null, 80);
        ctx.waitTicks(4);
        shot(ctx, "occluded");
        server.runOnServer(s -> connection.getServerLevel().getEntity(cowId).discard());
        server.runCommand("fill -1 100 6 1 102 6 minecraft:air");
        System.out.println("PASS live health changes, armor, F1, distance, occlusion, simulated player and filters");
    }

    private static void checkPlayer(Minecraft mc) {
        var original = mc.hitResult;
        var remote = new RemotePlayer(mc.level, new GameProfile(UUID.randomUUID(), "TestPlayer"));
        remote.setPos(1, 100, 2);
        remote.setHealth(12.5f);
        remote.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(4);
        remote.setAbsorptionAmount(4);
        try {
            mc.hitResult = new EntityHitResult(remote);
            check(Target.read(mc, DEFAULTS) instanceof Target.Creature c && c.entity().getHealth() == 12.5f
                    && c.entity().getAbsorptionAmount() == 4, "player health and absorption");
            var filtered = new Settings();
            filtered.players = false;
            check(Target.read(mc, filtered) == null, "players disabled");
            remote.setInvisible(true);
            check(Target.read(mc, DEFAULTS) == null, "invisible target");
        } finally {
            mc.hitResult = original;
        }
    }

    private static void mining(ClientGameTestContext ctx, TestSingleplayerContext game) {
        var server = game.getServer();
        server.runCommand("fill -5 100 4 5 105 4 minecraft:deepslate");
        server.runCommand("fill -2 100 3 2 102 3 minecraft:tuff");
        server.runCommand("setblock 0 101 3 minecraft:deepslate_diamond_ore");
        server.runCommand("setblock -2 101 3 minecraft:copper_ore");
        server.runCommand("setblock 2 100 3 minecraft:iron_ore");
        ctx.getInput().lookAt(ORE);
        ctx.waitFor(mc -> Target.read(mc, DEFAULTS) instanceof Target.BlockInfo b && b.pos().equals(ORE)
                && b.state().is(Blocks.DEEPSLATE_DIAMOND_ORE) && b.hint().warning(), 80);
        ctx.waitTicks(6);
        shot(ctx, "tool");
        var onlyMining = new Settings();
        onlyMining.blocks = Settings.Blocks.MINING;
        var noBlocks = new Settings();
        noBlocks.blocks = Settings.Blocks.OFF;
        ctx.runOnClient(mc -> check(Target.read(mc, onlyMining) == null && Target.read(mc, noBlocks) == null,
                "block settings while idle"));
        ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        try {
            ctx.waitFor(mc -> Target.read(mc, onlyMining) instanceof Target.BlockInfo b &&
                    b.hint().warning() && b.hint().progress() > .04f, 60);
            ctx.runOnClient(mc -> check(Target.read(mc, noBlocks) == null, "blocks off during mining"));
            shot(ctx, "wrong-mining");
        } finally {
            ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        }
        ctx.waitFor(mc -> !mc.gameMode.isDestroying(), 40);
        server.runOnServer(s -> game.getConnection().getServerPlayer()
                .setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_PICKAXE)));
        ctx.waitFor(mc -> Target.read(mc, DEFAULTS) instanceof Target.BlockInfo b && !b.hint().warning()
                && mc.player.getMainHandItem().is(Items.IRON_PICKAXE), 80);
        ctx.runOnClient(InGameTest::clearNotifications);
        ctx.waitTicks(45);
        shot(ctx, "ready");
        ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        try {
            ctx.waitFor(mc -> Target.read(mc, onlyMining) instanceof Target.BlockInfo b && b.hint().progress() > .46f, 60);
            ctx.runOnClient(mc -> {
                var block = (Target.BlockInfo) Target.read(mc, onlyMining);
                float raw = ((MiningAccess) mc.gameMode).microshow$progress();
                check(raw > 0 && raw < 1 && block.hint().progress() == raw
                        && block.hint().value().getString().equals(Readout.percent(raw)), "native progress");
                check(!Target.miningHere(mc.gameMode, ORE.east()), "neighbor guard");
                System.out.println("PASS mining field " + raw + " displayed " + block.hint().value().getString());
            });
            shot(ctx, "mining");
            checkBar(ctx, "mining", 0x68E3CC, 54, 8);
            ctx.getInput().lookAt(ORE.east());
            ctx.waitFor(mc -> Target.read(mc, onlyMining) instanceof Target.BlockInfo b && b.pos().equals(ORE.east())
                    && b.hint().progress() < .35f, 20);
        } finally {
            ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        }
        ctx.waitFor(mc -> !mc.gameMode.isDestroying() && Target.read(mc, onlyMining) == null, 40);
        ctx.getInput().lookAt(ORE);
        ctx.waitTicks(4);
        ctx.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        try {
            ctx.waitFor(mc -> mc.level.getBlockState(ORE).isAir(), 60);
        } finally {
            ctx.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        }
        ctx.waitFor(mc -> Target.read(mc, onlyMining) == null, 40);
        server.waitFor(s -> game.getConnection().getServerLevel().getBlockState(ORE).isAir(), 60);
        server.runCommand("setblock 0 101 3 minecraft:bedrock");
        ctx.waitFor(mc -> Target.read(mc, DEFAULTS) instanceof Target.BlockInfo b && b.state().is(Blocks.BEDROCK)
                && b.hint().warning() && b.hint().kind() == BlockHint.Kind.IDLE, 60);
        ctx.waitTicks(32);
        ctx.runOnClient(InGameTest::clearNotifications);
        ctx.waitTicks(4);
        shot(ctx, "bedrock");
        System.out.println("PASS tools, switching blocks, release, completion and bedrock");
    }

    private static void crops(ClientGameTestContext ctx, TestSingleplayerContext game) {
        var server = game.getServer();
        server.runCommand("fill -5 100 3 5 105 4 minecraft:air");
        server.runCommand("fill -2 99 2 2 99 8 minecraft:farmland[moisture=7]");
        server.runCommand("fill -2 100 3 2 100 8 minecraft:wheat[age=7]");
        for (int x : new int[]{-2, -1, 1, 2}) server.runCommand("setblock " + x + " 100 2 minecraft:wheat[age=7]");
        server.runCommand("kill @e[type=minecraft:item]");
        ctx.runOnClient(InGameTest::clearNotifications);
        server.runCommand("setblock 0 100 3 minecraft:wheat[age=4]");
        server.runCommand("tp @a 0.5 100 0.5 0 22");
        ctx.waitFor(mc -> Target.read(mc, DEFAULTS) instanceof Target.BlockInfo b && b.hint().kind() == BlockHint.Kind.CROP
                && b.hint().value().getString().equals("57%"), 60);
        ctx.waitTicks(5);
        shot(ctx, "growth");
        checkBar(ctx, "growth", 0xAADB69, 64, 8);
        server.runCommand("setblock 0 100 3 minecraft:wheat[age=7]");
        ctx.waitFor(mc -> Target.read(mc, DEFAULTS) instanceof Target.BlockInfo b && b.hint().progress() == 1, 60);
        ctx.waitTicks(4);
        shot(ctx, "ripe");
        checkBar(ctx, "ripe", 0xAADB69, 112, 8);
        ctx.runOnClient(mc -> check(BlockHint.growth(Blocks.CACTUS.defaultBlockState()) < 0, "unrelated age property"));
        System.out.println("PASS crop growth and maturity");
    }

    private static void settings(ClientGameTestContext ctx) {
        var input = ctx.getInput();
        input.pressKey(InputConstants.KEY_U);
        ctx.waitForScreen(SettingsScreen.class);
        input.setCursorPos(4, 4);
        ctx.waitTicks(4);
        shot(ctx, "settings");
        ctx.clickScreenButton(Microshow.tr("position", Microshow.tr("top")).getString());
        ctx.clickScreenButton("microshow.save");
        ctx.waitFor(mc -> mc.gui.screen() == null, 40);
        ctx.waitTicks(5);
        check(config().position == Settings.Position.LEFT, "saved position");
        shot(ctx, "left");
        input.pressKey(InputConstants.KEY_Y);
        ctx.waitTicks(6);
        check(!config().enabled, "HUD disabled");
        shot(ctx, "off");
        input.pressKey(InputConstants.KEY_Y);
        ctx.waitTicks(5);
        check(config().enabled, "HUD restored");
        input.pressKey(InputConstants.KEY_U);
        ctx.waitForScreen(SettingsScreen.class);
        ctx.clickScreenButton("microshow.reset");
        ctx.clickScreenButton("gui.cancel");
        ctx.waitFor(mc -> mc.gui.screen() == null, 40);
        check(config().position == Settings.Position.LEFT, "cancel");
        ctx.runOnClient(mc -> {
            Microshow.apply(DEFAULTS);
            mc.getLanguageManager().setSelected("en_us");
            mc.getLanguageManager().onResourceManagerReload(mc.getResourceManager());
        });
        input.pressKey(InputConstants.KEY_U);
        ctx.waitForScreen(SettingsScreen.class);
        ctx.clickScreenButton(Microshow.tr("portraits", Microshow.tr("on")).getString());
        ctx.clickScreenButton(Microshow.tr("distance", Microshow.tr("on")).getString());
        input.setCursorPos(4, 4);
        ctx.waitTicks(4);
        shot(ctx, "english");
        ctx.clickScreenButton("gui.cancel");
        ctx.waitFor(mc -> mc.gui.screen() == null, 40);
        check(config().portraits && config().distance, "cancel preview edits");
        System.out.println("PASS settings screen, save, cancel and toggle keys");
    }

    private static void clearNotifications(Minecraft mc) {
        mc.gui.toastManager().clear();
        mc.gui.hud.getChat().clearMessages(true);
    }

    private static void checkBar(ClientGameTestContext ctx, String name, int color, int expected, int y) {
        try {
            var image = ImageIO.read(Path.of("checks", name + ".png").toFile());
            int scale = ctx.computeOnClient(mc -> mc.getWindow().getGuiScale());
            int left = ctx.computeOnClient(mc -> (mc.getWindow().getGuiScaledWidth() - 156) / 2) + 37;
            int length = 0;
            for (int i = 0; i < 112; i++) {
                int rgb = image.getRGB((left + i) * scale + scale / 2, (y + 30) * scale);
                boolean match = true;
                for (int shift = 0; shift <= 16; shift += 8) {
                    if (Math.abs((rgb >> shift & 255) - (color >> shift & 255)) > 10) match = false;
                }
                if (match) length = i + 1;
            }
            check(Math.abs(expected - length) <= 1, name + " expected " + expected + " got " + length);
            System.out.println("PASS rendered " + name + " bar " + length + "/112");
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static Settings config() {
        try {
            return Settings.load(Path.of("config", "microshow.json"));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    static void shot(ClientGameTestContext ctx, String name) {
        try {
            Path out = Files.createDirectories(Path.of("checks")).resolve(name + ".png");
            Files.copy(ctx.takeScreenshot(name), out, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
