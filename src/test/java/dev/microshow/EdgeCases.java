package dev.microshow;

import static dev.microshow.InGameTest.check;
import static dev.microshow.InGameTest.shot;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;

final class EdgeCases {
    private static final BlockPos SAMPLE = new BlockPos(0, 101, 3);
    private static final Settings DEFAULTS = new Settings();

    static void registry(ClientGameTestContext ctx) {
        ctx.runOnClient(mc -> {
            int blocks = 0, states = 0, crops = 0, entities = 0;
            for (var block : BuiltInRegistries.BLOCK) {
                blocks++;
                for (var state : block.getStateDefinition().getPossibleStates()) {
                    float growth = BlockHint.growth(state);
                    if (growth >= 0) crops++;
                    if (!(growth == -1 || growth >= 0 && growth <= 1)) throw new AssertionError(state.toString());
                    states++;
                }
                var state = block.defaultBlockState();
                if (state.isAir()) continue;
                var h = BlockHint.describe(mc, SAMPLE, state, false, 0);
                if (h.label().getString().isBlank()) throw new AssertionError("missing tooltip " + state);
            }
            System.out.printf("PASS blocks=%d states=%d growthStates=%d%n", blocks, states, crops);
            for (var type : BuiltInRegistries.ENTITY_TYPE) {
                if (!DefaultAttributes.hasSupplier(type) || type == EntityTypes.PLAYER) continue;
                if (type.create(mc.level, EntitySpawnReason.COMMAND) instanceof LivingEntity creature) {
                    creature.setId(-2000 - entities);
                    creature.setPos(0.5, 100, 3.0);
                    creature.setOldPosAndRot();
                    mc.getEntityRenderDispatcher().getRenderer(creature).createRenderState(creature, 1f);
                    entities++;
                }
            }
            System.out.println("PASS living entity render states=" + entities);
            for (String language : List.of("en_us", "zh_cn")) {
                mc.getLanguageManager().setSelected(language);
                mc.getLanguageManager().onResourceManagerReload(mc.getResourceManager());
                int count = 0;
                for (var block : BuiltInRegistries.BLOCK) {
                    var h = BlockHint.describe(mc, SAMPLE, block.defaultBlockState(), false, 0);
                    var visible = h.forWidth(mc.font, 112);
                    int gap = visible.value().getString().isEmpty() ? 0 : 4;
                    int width = mc.font.width(visible.label()) + mc.font.width(visible.value()) + gap;
                    check(width <= 112, language + " width " + width + " " + visible.label().getString());
                    count++;
                }
                System.out.printf("PASS %s %d default block status lines fit%n", language, count);
            }
            var web = Blocks.COBWEB.defaultBlockState();
            var sword = Items.IRON_SWORD.getDefaultInstance();
            check(sword.isCorrectToolForDrops(web) && Items.SHEARS.getDefaultInstance().isCorrectToolForDrops(web)
                    && BlockHint.describe(mc, SAMPLE, web, false, 0).label().getString().equals("剑或剪刀"), "cobweb");
            for (var block : List.of(Blocks.BAMBOO, Blocks.BAMBOO_SAPLING)) {
                var state = block.defaultBlockState();
                check(sword.getDestroySpeed(state) == Float.MAX_VALUE &&
                        BlockHint.describe(mc, SAMPLE, state, false, 0).label().getString().equals("建议用剑"), "bamboo");
            }
            System.out.println("PASS special tools for cobweb, bamboo and bamboo shoot");
        });
    }

    static void layout(ClientGameTestContext ctx, TestSingleplayerContext game) {
        var input = ctx.getInput();
        var server = game.getServer();
        input.resizeWindow(960, 720);
        ctx.waitTicks(5);
        ctx.runOnClient(mc -> System.out.printf("SCAN small UI %dx%d scale=%d%n", mc.getWindow().getGuiScaledWidth(),
                mc.getWindow().getGuiScaledHeight(), mc.getWindow().getGuiScale()));
        input.pressKey(InputConstants.KEY_U);
        ctx.waitForScreen(SettingsScreen.class);
        input.setCursorPos(2, 3);
        ctx.waitTicks(4);
        shot(ctx, "narrow-settings");
        ctx.clickScreenButton("gui.cancel");
        ctx.waitFor(mc -> mc.gui.screen() == null, 40);
        server.runOnServer(s -> {
            for (var effect : List.of(MobEffects.SPEED, MobEffects.LUCK, MobEffects.RESISTANCE, MobEffects.WATER_BREATHING))
                game.getConnection().getServerPlayer().addEffect(new MobEffectInstance(effect, 2400, 0, false, false, true));
        });
        ctx.waitFor(mc -> mc.player.getActiveEffects().size() >= 4, 60);
        ctx.waitTicks(5);
        shot(ctx, "positive");
        server.runOnServer(s -> {
            for (var effect : List.of(MobEffects.WEAKNESS, MobEffects.HUNGER, MobEffects.UNLUCK, MobEffects.MINING_FATIGUE))
                game.getConnection().getServerPlayer().addEffect(new MobEffectInstance(effect, 2400, 0, false, false, true));
        });
        ctx.waitFor(mc -> mc.player.getActiveEffects().size() >= 8, 60);
        ctx.waitTicks(5);
        shot(ctx, "effects");
        checkEffectLayout(ctx, "effects", true);
        input.holdKey(o -> o.keyPlayerList);
        ctx.waitTicks(3);
        shot(ctx, "tab");
        checkEffectLayout(ctx, "tab", false);
        input.releaseKey(o -> o.keyPlayerList);
        server.runOnServer(s -> game.getConnection().getServerPlayer().removeAllEffects());
        ctx.waitFor(mc -> mc.player.getActiveEffects().isEmpty(), 60);
        input.resizeWindow(1280, 720);
        ctx.waitTicks(5);
    }

    private static void checkEffectLayout(ClientGameTestContext ctx, String name, boolean visible) {
        int scale = ctx.computeOnClient(mc -> mc.getWindow().getGuiScale());
        int width = ctx.computeOnClient(mc -> mc.getWindow().getGuiScaledWidth());
        try {
            var image = ImageIO.read(Path.of("checks", name + ".png").toFile());
            int firstPixel = -1;
            for (int x = 0; x < width - 100; x++) {
                int rgb = image.getRGB(x * scale + scale / 2, 38 * scale);
                if ((rgb >> 16 & 255) > 245 && (rgb >> 8 & 255) < 115 && (rgb & 255) > 115) {
                    firstPixel = x;
                    break;
                }
            }
            check(visible ? firstPixel >= 37 && firstPixel - 37 + 156 <= width - 100 : firstPixel == -1,
                    "visible effects or hidden panel " + name + " at " + firstPixel);
            System.out.println("PASS " + name + " first health pixel=" + firstPixel);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    static void turn(ClientGameTestContext ctx) {
        ctx.runOnClient(mc -> {
            var old = Target.read(mc, DEFAULTS);
            check(old instanceof Target.Creature c && c.distant() && old.stillValid(mc), "distant target");
            float yaw = mc.player.getYRot();
            HitResult hit = mc.hitResult;
            try {
                mc.player.setYRot(yaw + 180);
                mc.hitResult = mc.player.raycastHitResult(1f, mc.player);
                check(!old.stillValid(mc) && Target.read(mc, DEFAULTS) == null, "stale target after turning");
                System.out.println("PASS old target invalidated in the same tick after a 180 degree turn");
            } finally {
                mc.player.setYRot(yaw);
                mc.hitResult = hit;
            }
        });
    }

    static void blockCases(ClientGameTestContext ctx, TestSingleplayerContext game) {
        var server = game.getServer();
        ctx.getInput().lookAt(SAMPLE);
        for (String block : List.of("cobweb", "obsidian")) {
            server.runCommand("setblock 0 101 3 minecraft:" + block);
            ctx.waitFor(mc -> Target.read(mc, DEFAULTS) instanceof Target.BlockInfo b && b.pos().equals(SAMPLE), 60);
            ctx.waitTicks(4);
            shot(ctx, block);
        }
        ctx.runOnClient(mc -> {
            mc.getLanguageManager().setSelected("en_us");
            mc.getLanguageManager().onResourceManagerReload(mc.getResourceManager());
        });
        ctx.waitTicks(4);
        shot(ctx, "obsidian-en");
        ctx.runOnClient(mc -> {
            mc.getLanguageManager().setSelected("zh_cn");
            mc.getLanguageManager().onResourceManagerReload(mc.getResourceManager());
        });
        for (var mode : List.of(GameType.ADVENTURE, GameType.CREATIVE, GameType.SPECTATOR, GameType.SURVIVAL)) {
            server.runOnServer(s -> game.getConnection().getServerPlayer().setGameMode(mode));
            ctx.waitFor(mc -> mc.gameMode.getPlayerMode() == mode, 80);
            ctx.waitTicks(4);
            ctx.runOnClient(mc -> {
                String expected = switch (mode) {
                    case ADVENTURE -> "restricted";
                    case CREATIVE -> "creative";
                    case SPECTATOR -> "spectator";
                    case SURVIVAL -> "tool.diamond";
                };
                var label = BlockHint.describe(mc, SAMPLE, mc.level.getBlockState(SAMPLE), false, 0).label().getString();
                check(label.equals(Microshow.tr(expected).getString()), mode + " " + label);
                System.out.println("PASS mode " + mode + " " + label);
            });
            shot(ctx, "mode-" + mode.getName());
        }
        server.runCommand("setblock 0 101 3 minecraft:air");
        ctx.waitTicks(4);
        System.out.println("PASS edge cases finished");
    }
}
