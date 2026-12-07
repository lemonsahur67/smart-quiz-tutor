package service;

import java.io.IOException;
import java.nio.file.Path;

/** Reads KEY=VALUE lines from config.txt into two parallel arrays. Lines starting with # are comments. */
public class Config {
    private String[] keys = new String[8];
    private String[] values = new String[8];
    private int count = 0;

    /** Missing file = empty config; the AI then reports "no API key". */
    public static Config load(Path path) throws IOException {
        Config c = new Config();
        for (String line : FileManager.readLines(path)) {
            String t = line.trim();
            int eq = t.indexOf('=');
            if (t.startsWith("#") || eq <= 0) continue;
            c.set(t.substring(0, eq).trim(), t.substring(eq + 1).trim());
        }
        return c;
    }

    public void set(String key, String value) {
        for (int i = 0; i < count; i++) {
            if (keys[i].equals(key)) { values[i] = value; return; }
        }
        if (count == keys.length) {
            String[] k = new String[count * 2], v = new String[count * 2];
            for (int i = 0; i < count; i++) { k[i] = keys[i]; v[i] = values[i]; }
            keys = k;
            values = v;
        }
        keys[count] = key;
        values[count++] = value;
    }

    public String get(String key, String defaultValue) {
        for (int i = 0; i < count; i++) {
            if (keys[i].equals(key) && !values[i].isEmpty()) return values[i];
        }
        return defaultValue;
    }
}
