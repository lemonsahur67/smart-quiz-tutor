package service;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * All text-file reading and writing. Records are one line each, fields separated by "|".
 * Text fields are escaped so "|" and new lines inside them cannot break the layout.
 */
public final class FileManager {
    private static Path dataDir = Paths.get("data");

    private FileManager() {}

    public static Path getDataDir() { return dataDir; }

    /** Lets SelfTest point the app at a temporary folder. */
    public static void setDataDir(Path dir) { dataDir = dir; }

    public static Path file(String name) { return dataDir.resolve(name); }

    // ---------- escaping ----------

    public static String escape(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') sb.append("\\\\");
            else if (c == '|') sb.append("\\p");
            else if (c == '\n') sb.append("\\n");
            else if (c != '\r') sb.append(c);
        }
        return sb.toString();
    }

    public static String unescape(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                if (n == 'p') sb.append('|');
                else if (n == 'n') sb.append('\n');
                else sb.append(n);
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    public static String join(String... fields) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) sb.append('|');
            sb.append(escape(fields[i]));
        }
        return sb.toString();
    }

    public static String[] split(String line) {
        String[] parts = line.split("\\|", -1);
        for (int i = 0; i < parts.length; i++) parts[i] = unescape(parts[i]);
        return parts;
    }

    // ---------- whole files ----------

    /** Reads every non-empty line into an exact-size array (no collections). */
    public static String[] readLines(Path path) throws IOException {
        if (!Files.exists(path)) return new String[0];
        String[] lines = new String[16];
        int count = 0;
        try (BufferedReader in = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            while ((line = in.readLine()) != null) {
                if (line.isBlank()) continue;
                if (count == lines.length) lines = grow(lines);
                lines[count++] = line;
            }
        }
        String[] exact = new String[count];
        for (int i = 0; i < count; i++) exact[i] = lines[i];
        return exact;
    }

    /** Writes to a temp file first, then replaces the real one, so a crash mid-write cannot wipe the data. */
    public static void writeLines(Path path, String[] lines, int count) throws IOException {
        Files.createDirectories(path.toAbsolutePath().getParent());
        Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
        try (BufferedWriter out = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
            for (int i = 0; i < count; i++) {
                out.write(lines[i]);
                out.newLine();
            }
        }
        Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
    }

    public static String readText(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    public static void writeText(Path path, String text) throws IOException {
        Files.createDirectories(path.toAbsolutePath().getParent());
        Files.writeString(path, text, StandardCharsets.UTF_8);
    }

    public static byte[] readBytes(Path path) throws IOException {
        return Files.readAllBytes(path);
    }

    /** Keeps a copy of the uploaded notes in data/sources so "New questions" can reuse them. */
    public static void saveSource(String fileName, byte[] content) throws IOException {
        Path target = sourcePath(fileName);
        Files.createDirectories(target.toAbsolutePath().getParent());
        Files.write(target, content);
    }

    public static Path sourcePath(String fileName) {
        return file("sources").resolve(fileName);
    }

    /** list + picked, skipping any file already in the list (same path; File.equals ignores case on Windows). */
    public static File[] addUnique(File[] list, File[] picked) {
        File[] out = new File[list.length + picked.length];
        int n = 0;
        for (File f : list) out[n++] = f;
        for (File f : picked) {
            boolean seen = false;
            for (int i = 0; i < n && !seen; i++) seen = out[i].getAbsoluteFile().equals(f.getAbsoluteFile());
            if (!seen) out[n++] = f;
        }
        File[] exact = new File[n];
        for (int i = 0; i < n; i++) exact[i] = out[i];
        return exact;
    }

    public static void exportNotes(String title, String notes, File target) throws IOException {
        writeText(target.toPath(), title + System.lineSeparator() + System.lineSeparator()
                + notes.replace("\n", System.lineSeparator()));
    }

    private static String[] grow(String[] old) {
        String[] bigger = new String[old.length * 2];
        for (int i = 0; i < old.length; i++) bigger[i] = old[i];
        return bigger;
    }
}
