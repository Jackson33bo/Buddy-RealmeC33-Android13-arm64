package app.buddy.assistant;

import java.io.File;
import java.util.List;
import java.util.function.Function;

public final class MemoryTests {
    private static int fails;
    private static final long NOW = 1_000_000_000_000L, DAY = Memory.DAY;

    private static void check(boolean ok, String what) {
        if (!ok) {
            fails++;
            System.out.println("FAIL " + what);
        }
    }

    public static void main(String[] args) throws Exception {
        File f = File.createTempFile("memory", ".txt");
        f.delete();
        Function<String, String> same = p -> p.equals("com.godot.game") ? "1.2" : "";
        Function<String, String> updated = p -> "2.0";
        Memory.add(f, new Memory.Entry(NOW - 5, "a", "Hazme un juego en Godot", "open_app Godot > tap Import",
                "tap Play", "Listo", "", "com.godot.game", "com.godot.game@1.2"), NOW);
        Memory.add(f, new Memory.Entry(NOW - 4, "b", "manda un mensaje a Ana: código 493821", "type text", "",
                "Enviado", "", "", ""), NOW);
        List<Memory.Entry> all = Memory.all(f);
        check(all.size() == 2, "kept");
        check(!all.get(1).task.contains("493821"), "numbers blanked");
        check(Memory.similar(all, "crea otro juego con Godot", 3, false, NOW).size() == 1, "similar task");
        check(Memory.similar(all, "pon música", 3, false, NOW).isEmpty(), "unrelated");
        check(Memory.similar(all, "Ana", 3, true, NOW).size() == 1, "search");
        check(!Memory.similar(all, "juegos de Godot", 3, false, NOW).isEmpty(), "plural matches");
        check(Memory.similar(all, "juego Godot", 3, false, NOW + 200 * DAY).isEmpty(), "older than 180 days ignored");
        check(Memory.block(Memory.similar(all, "juego Godot", 3, false, NOW), NOW, same)
                .contains("FAILED, don't repeat: tap Play"), "failure told");
        check(!Memory.block(Memory.similar(all, "juego Godot", 3, false, NOW), NOW + 31 * DAY, same)
                .contains("FAILED"), "failure expires after 30 days");
        check(!Memory.block(Memory.similar(all, "juego Godot", 3, false, NOW), NOW, updated)
                .contains("FAILED"), "failure dropped after an app update");
        check(Memory.block(Memory.similar(all, "juego Godot", 3, false, NOW), NOW, updated)
                .contains("app was updated"), "update noted");
        check(!all.get(0).ok(), "a failed run isn't ok");
        check(all.get(1).ok(), "a clean run is ok");
        Memory.complaint(f, "a", "gracias");
        check(Memory.all(f).get(0).complaint.isEmpty(), "thanks isn't a complaint");
        Memory.complaint(f, "a", "No, así no se importa");
        check(Memory.all(f).get(0).complaint.startsWith("No, así"), "complaint noted");
        check(Memory.all(f).get(0).apps.equals("com.godot.game"), "apps kept");
        Memory.remove(f, NOW - 4);
        check(Memory.all(f).size() == 1, "one entry erased");
        Memory.forgetChat(f, "a");
        check(Memory.all(f).isEmpty(), "chat forgotten");
        Memory.add(f, new Memory.Entry(NOW, "c", "tab\there\nand line", "", "", "", "", "", ""), NOW);
        check(Memory.all(f).size() == 1 && Memory.all(f).get(0).task.equals("tab here and line"), "separators cleaned");
        Memory.add(f, new Memory.Entry(NOW - 200 * DAY, "d", "muy viejo", "", "", "", "", "", ""), NOW);
        check(Memory.all(f).size() == 1, "old entries dropped when adding");
        f.delete();

        File old = File.createTempFile("memory", ".txt");
        java.nio.file.Files.write(old.toPath(), "100\tc\told task\tdone\t\treply\t\n".getBytes("UTF-8"));
        List<Memory.Entry> legacy = Memory.all(old);
        check(legacy.size() == 1 && legacy.get(0).apps.isEmpty() && !legacy.get(0).app(), "old 7-field entries still read");
        old.delete();

        if (fails > 0) System.exit(1);
        System.out.println("MemoryTests ok");
    }
}
