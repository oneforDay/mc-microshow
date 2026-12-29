package dev.microshow;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class Regression {
    private static int assertions;

    public static void main(String[] args) throws Exception {
        check(Readout.fraction(8, 20) == 0.4f, "health ratio");
        check(Readout.fraction(24, 20) == 1, "overheal");
        check(Readout.fraction(1, 0) == 0 && Readout.fraction(-1, 10) == 0, "invalid bounds");
        check(Readout.fraction(Float.NaN, 1) == 0, "invalid float");
        check(Readout.percent(0.99999f).equals("99%"), "no premature completion");
        check(Readout.percent(.29999995f).equals("30%"), "rounding error");
        check(Readout.percent(-1).equals("0%") && Readout.percent(1f).equals("100%"), "percent limits");
        check(Readout.percent(4f / 7).equals("57%"), "growth");
        check(Readout.number(20).equals("20") && Readout.number(13.5).equals("13.5"), "HP format");
        check(Readout.number(0.02).equals("<0.1"), "positive fractional HP");
        check(Readout.filledPixels(112, 0) == 0 && Readout.filledPixels(112, 1) == 112, "bar bounds");
        check(Readout.filledPixels(112, 0.5f) == 56 && Readout.filledPixels(112, 0.001f) == 1, "bar scale");
        check(Readout.ticksRemaining(.4f, .1f) == 6, "remaining time");
        check(Readout.ticksRemaining(0, .33f) == 4, "partial tick");
        check(Readout.ticksRemaining(0, Float.POSITIVE_INFINITY) == 0, "instant mining");
        check(Readout.ticksRemaining(0, 0) == -1, "no progress");
        checkPlacement();
        checkLegacySettings();

        Path path = Path.of("settings.json");
        Files.writeString(path, "{\"players\":false,\"position\":\"INVALID\",\"range\":null}");
        Settings loaded = Settings.load(path);
        check(loaded.enabled && loaded.mobs && !loaded.players, "missing fields");
        check(loaded.position == Settings.Position.TOP && loaded.range == Settings.Range.MEDIUM, "unknown settings");
        Settings draft = loaded.copy();
        draft.position = Settings.Position.LEFT;
        draft.blocks = Settings.Blocks.MINING;
        draft.range = Settings.Range.VANILLA;
        draft.portraits = false;
        check(loaded.portraits && loaded.position == Settings.Position.TOP, "cancel isolation");
        draft.save(path);
        Settings restored = Settings.load(path);
        check(restored.position == Settings.Position.LEFT && restored.blocks == Settings.Blocks.MINING
                && restored.range == Settings.Range.VANILLA && !restored.portraits && !restored.players, "save and reload");
        Files.writeString(path, "{");
        try {
            Settings.load(path);
            throw new AssertionError("malformed JSON accepted");
        } catch (IOException expected) {
            check(Files.readString(path).equals("{"), "no implicit overwrite");
        }

        JsonObject en = language("en_us"), zh = language("zh_cn");
        for (JsonObject dictionary : new JsonObject[]{en, zh}) {
            check(dictionary.get("key.category.microshow.main").getAsString().equals("microshow"), "key category");
            check(dictionary.get("microshow.title").getAsString().startsWith("microshow "), "settings title");
        }
        check(en.keySet().equals(zh.keySet()), "translation keys");
        for (String key : en.keySet()) {
            var a = en.get(key).getAsString();
            var b = zh.get(key).getAsString();
            check(!a.isBlank() && !b.isBlank() && a.split("%s", -1).length == b.split("%s", -1).length, key);
        }
        System.out.printf("PASS %d checks including %d language pairs%n", assertions, en.size());
    }

    private static void checkLegacySettings() throws IOException {
        Path folder = Files.createTempDirectory(Path.of("."), "config-");
        Path legacy = folder.resolve("guanwei.json");
        Path current = folder.resolve("microshow.json");
        try {
            check(Settings.loadClient(current).enabled, "defaults for a fresh install");
            check(Files.notExists(current), "no unnecessary config file on a fresh install");
            Files.writeString(legacy, "{");
            try {
                Settings.loadClient(current);
                throw new AssertionError("invalid previous preferences imported");
            } catch (IOException expected) {
                check(Files.notExists(current) && Files.readString(legacy).equals("{"), "preserve invalid file");
            }
            String original = "{\"enabled\":false,\"range\":\"FAR\",\"blocks\":\"MINING\"}";
            Files.writeString(legacy, original);
            Settings imported = Settings.loadClient(current);
            check(!imported.enabled && imported.range == Settings.Range.FAR
                    && imported.blocks == Settings.Blocks.MINING, "import previous preferences");
            check(Files.isRegularFile(current) && !Settings.load(current).enabled, "migrate without needing a save");
            imported.enabled = true;
            imported.save(current);
            Settings saved = Settings.loadClient(current);
            check(saved.enabled && saved.range == Settings.Range.FAR, "prefer microshow.json");
            check(Files.readString(legacy).equals(original), "preserve old preferences");
        } finally {
            Files.deleteIfExists(current);
            Files.deleteIfExists(legacy);
            Files.deleteIfExists(folder);
        }
    }

    private static void checkPlacement() {
        int count = 0;
        int[] iconCounts = {0, 1, 3, 4, 6, 7, 10, 16};
        for (var anchor : Settings.Position.values())
        for (int width : new int[]{320, 360, 427, 512, 960})
        for (int height : new int[]{240, 270, 360, 540})
        for (boolean demo : new boolean[]{false, true})
        for (int good : iconCounts)
        for (int other : iconCounts)
        for (int bosses : new int[]{0, 1, 2, 4, 16}) {
            var pos = TargetHud.place(anchor, width, height, bosses, good, other, demo);
            int x = pos.x(), y = pos.y(), r = x + 156, b = y + 36;
            if (x < 0 || y < 0 || r > width || b > height - 50) throw new AssertionError("out of bounds " + pos);
            if (x <= width/2 && r >= width/2 && y <= height/2 + 10 && b >= height/2 - 10)
                throw new AssertionError("crosshair covered " + pos);
            int first = demo ? 16 : 1;
            if (r > width - 25*good && b > first && y < first + 24) throw new AssertionError("buffs " + pos);
            if (r > width - 25*other && b > first + 26 && y < first + 50) throw new AssertionError("debuffs " + pos);
            for (int i = 0, base = 12; i < bosses && base < height / 3; i++, base += 19) {
                if (r > width/2 - 91 && x < width/2 + 91 && b > base - 9 && y < base + 5)
                    throw new AssertionError("boss bars " + pos);
            }
            count++;
        }
        System.out.printf("PASS %d layout combinations%n", count);
    }

    private static JsonObject language(String id) throws Exception {
        try (var in = Regression.class.getResourceAsStream("/assets/microshow/lang/" + id + ".json")) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        assertions++;
    }
}
