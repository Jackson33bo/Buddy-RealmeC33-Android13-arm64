package app.buddy.assistant;

import java.io.File;
import java.util.List;

public final class MemoryTests {
    private static int fails;

    private static void check(boolean ok, String what) {
        if (!ok) {
            fails++;
            System.out.println("FAIL " + what);
        }
    }

    public static void main(String[] args) throws Exception {
        File f = File.createTempFile("memory", ".txt");
        f.delete();
        Memory.add(f, new Memory.Entry(1, "a", "Hazme un juego en Godot", "open_app Godot > tap Import",
                "tap Play", "Listo", ""));
        Memory.add(f, new Memory.Entry(2, "b", "manda un mensaje a Ana: código 493821", "type_text", "", "Enviado", ""));
        List<Memory.Entry> all = Memory.all(f);
        check(all.size() == 2, "kept");
        check(!all.get(1).task.contains("493821"), "numbers blanked");
        check(Memory.similar(all, "crea otro juego con Godot", 3, false).size() == 1, "similar task");
        check(Memory.similar(all, "pon música", 3, false).isEmpty(), "unrelated");
        check(Memory.similar(all, "Ana", 3, true).size() == 1, "search");
        check(Memory.block(Memory.similar(all, "juego Godot", 3, false)).contains("FAILED, don't repeat: tap Play"),
                "failure told");
        Memory.complaint(f, "a", "gracias");
        check(Memory.all(f).get(0).complaint.isEmpty(), "thanks isn't a complaint");
        Memory.complaint(f, "a", "No, así no se importa");
        check(Memory.all(f).get(0).complaint.startsWith("No, así"), "complaint noted");
        Memory.add(f, new Memory.Entry(3, "c", "tab\there\nand line", "", "", "", ""));
        check(Memory.all(f).size() == 3, "separators cleaned");
        Memory.forgetChat(f, "a");
        check(Memory.all(f).size() == 2, "chat forgotten");
        check(Memory.block(Memory.similar(Memory.all(f), "", 3, false)).isEmpty(), "nothing to tell");
        f.delete();
        if (fails > 0) System.exit(1);
        System.out.println("MemoryTests ok");
    }
}
