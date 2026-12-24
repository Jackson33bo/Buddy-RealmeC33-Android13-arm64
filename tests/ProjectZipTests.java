package app.buddy.assistant;

import java.io.ByteArrayInputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipInputStream;

public final class ProjectZipTests {
    private static int failed;

    private static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failed++;
    }

    private static boolean refused(String path) {
        try {
            ProjectZip.path(path);
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("project.godot", "config_version=5\n");
        files.put("res://scripts/main.gd", "extends Node2D # ñ\n");
        ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(ProjectZip.of(files)));
        check("project.godot".equals(z.getNextEntry().getName()), "project.godot at the top");
        check("scripts/main.gd".equals(z.getNextEntry().getName()), "res:// taken off");
        check(new String(z.readAllBytes(), "UTF-8").equals("extends Node2D # ñ\n"), "content kept");
        for (String p : new String[]{"../x", "/etc/x", "a/../../x", "a//b", "", "C:x", "dir/"}) check(refused(p), "refused " + p);
        if (failed > 0) System.exit(1);
    }
}
