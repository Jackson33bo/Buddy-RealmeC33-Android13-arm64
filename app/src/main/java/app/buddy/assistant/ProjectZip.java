package app.buddy.assistant;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** save_project's zip: text files the model wrote, for phones without Buddy's Linux. No Android classes (tests/). */
final class ProjectZip {
    static final int MAX_FILES = 100, MAX_BYTES = 2 * 1024 * 1024;

    private ProjectZip() {}

    /** The path as it goes in the zip, or an IllegalArgumentException for one that would leave the project. */
    static String path(String raw) {
        String p = raw == null ? "" : raw.trim().replace('\\', '/');
        if (p.startsWith("res://")) p = p.substring(6);
        boolean bad = p.isEmpty() || p.startsWith("/") || p.endsWith("/") || p.indexOf(':') >= 0;
        for (String part : p.split("/")) bad |= part.isEmpty() || part.equals(".") || part.equals("..");
        if (bad) throw new IllegalArgumentException("Bad file path: " + raw + " (use paths like scripts/main.gd)");
        return p;
    }

    static byte[] of(Map<String, String> files) throws IOException {
        if (files.isEmpty() || files.size() > MAX_FILES) {
            throw new IllegalArgumentException("Give from 1 to " + MAX_FILES + " files.");
        }
        Map<String, byte[]> all = new LinkedHashMap<>();
        long bytes = 0;
        for (Map.Entry<String, String> f : files.entrySet()) {
            byte[] b = f.getValue().getBytes(StandardCharsets.UTF_8);
            bytes += b.length;
            if (bytes > MAX_BYTES) throw new IllegalArgumentException("The files are over 2 MB together.");
            if (all.put(path(f.getKey()), b) != null) throw new IllegalArgumentException("Twice: " + f.getKey());
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            for (Map.Entry<String, byte[]> f : all.entrySet()) {
                z.putNextEntry(new ZipEntry(f.getKey()));
                z.write(f.getValue());
                z.closeEntry();
            }
        }
        return out.toByteArray();
    }
}
