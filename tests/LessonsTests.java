package app.buddy.assistant;

import java.io.File;

public final class LessonsTests {
    private static int failed;

    private static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failed++;
    }

    public static void main(String[] args) throws Exception {
        File f = File.createTempFile("lessons", ".txt");
        f.delete();
        check(Lessons.block(f).isEmpty(), "empty at first");
        check(Lessons.add(f, "Godot: go by screenshot,\nnot read_screen").startsWith("Remembered"), "kept");
        check(Lessons.add(f, "godot: go by screenshot, not read_screen").startsWith("Already"), "not twice");
        check(Lessons.add(f, "PIN is 1234").startsWith("Not kept"), "no codes");
        check(Lessons.add(f, "x".repeat(201)).startsWith("Too long"), "short only");
        check(Lessons.block(f).contains("- Godot: go by screenshot, not read_screen"), "shown on one line");
        for (int i = 0; i < 40; i++) Lessons.add(f, "lesson n" + (char) ('A' + i));
        check(Lessons.all(f).size() == Lessons.MAX, "oldest dropped");
        check(Lessons.forget(f, "lesson n").equals("Forgot 30."), "forgotten");
        check(Lessons.block(f).isEmpty(), "empty again");
        f.delete();
        if (failed > 0) System.exit(1);
    }
}
