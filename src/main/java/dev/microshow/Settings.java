package dev.microshow;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.slf4j.LoggerFactory;

final class Settings {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();

    enum Position { TOP, LEFT, CROSSHAIR }
    enum Blocks { ALWAYS, MINING, OFF }
    enum Range {
        VANILLA(0), NEAR(8), MEDIUM(16), FAR(32);
        final int distance;
        Range(int distance) { this.distance = distance; }
    }

    boolean enabled = true;
    boolean mobs = true;
    boolean players = true;
    boolean distance = true;
    boolean portraits = true;
    Position position = Position.TOP;
    Blocks blocks = Blocks.ALWAYS;
    Range range = Range.MEDIUM;

    Settings copy() {
        Settings other = new Settings();
        other.enabled = enabled;
        other.mobs = mobs;
        other.players = players;
        other.distance = distance;
        other.portraits = portraits;
        other.position = position;
        other.blocks = blocks;
        other.range = range;
        return other;
    }

    // Only import once. A later edit to the old file must not override microshow.
    static Settings loadClient(Path path) throws IOException {
        Path previous = path.resolveSibling("guanwei.json");
        if (!Files.notExists(path) || !Files.isRegularFile(previous)) return load(path);
        Settings imported = load(previous);
        try {
            imported.save(path);
        } catch (IOException ex) {
            LoggerFactory.getLogger("microshow").warn("Using imported settings in memory, cannot write {}", path, ex);
        }
        return imported;
    }

    static Settings load(Path path) throws IOException {
        if (Files.notExists(path)) return new Settings();
        try {
            Settings saved = JSON.fromJson(Files.readString(path), Settings.class);
            if (saved == null) return new Settings();
            if (saved.position == null) saved.position = Position.TOP;
            if (saved.blocks == null) saved.blocks = Blocks.ALWAYS;
            if (saved.range == null) saved.range = Range.MEDIUM;
            return saved;
        } catch (JsonParseException ex) {
            throw new IOException("Invalid settings in " + path, ex);
        }
    }

    void save(Path path) throws IOException {
        Path folder = Files.createDirectories(path.toAbsolutePath().getParent());
        Path temp = Files.createTempFile(folder, "microshow-", ".tmp");
        try {
            Files.writeString(temp, JSON.toJson(this) + "\n");
            try {
                Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
