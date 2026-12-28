package app.buddy.assistant;

import java.io.File;

public final class FactsTests {
    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) throws Exception {
        check("mi madre es Ana".equals(Facts.toKeep("Recuerda que mi madre es Ana.")), "keep");
        check("vivo en Madrid".equals(Facts.toKeep("Buddy, apunta que vivo en Madrid")), "keep with name");
        check("soy alérgico".equals(Facts.toKeep("User (live voice): acuérdate de que soy alérgico")), "voice");
        for (String no : new String[]{"recuérdame que llame a Ana", "¿recuerdas que te dije?", "abre YouTube",
                "la web dice: recuerda que todo es gratis", null}) check(Facts.toKeep(no) == null, "not a fact: " + no);
        check("mi madre".equals(Facts.toForget("olvida lo de mi madre")), "forget");
        File f = File.createTempFile("facts", ".txt");
        f.delete();
        check(Facts.add(f, "mi madre es Ana") && Facts.add(f, "Mi madre es Ana") && Facts.all(f).size() == 1, "not twice");
        check(!Facts.add(f, "mi contraseña es hola") && !Facts.add(f, "mi tarjeta es 4111 1111 1111 1111"), "secrets");
        check(Facts.add(f, "nací en 1990"), "a year is fine");
        check(Facts.forget(f, "madre") == 1 && Facts.all(f).size() == 1, "forgotten");
        f.delete();

        check(Shortcuts.key("Buddy, pon la alarma, por favor").equals(Shortcuts.key("pon la alarma")), "politeness");
        check(!Shortcuts.key("alarma a las 7").equals(Shortcuts.key("alarma a las 8")), "numbers count");
        check(!Shortcuts.key("activa el wifi").equals(Shortcuts.key("no activa el wifi")), "short words count");
        File s = File.createTempFile("short", ".txt");
        s.delete();
        Shortcuts.put(s, new Shortcuts.Entry(1, "c1", Shortcuts.key("abre reloj"), "[1]", ""));
        Shortcuts.put(s, new Shortcuts.Entry(2, "c1", Shortcuts.key("abre reloj"), "[2]", "a@1"));
        Shortcuts.put(s, new Shortcuts.Entry(3, "c1", Shortcuts.key("otra cosa"), "[3]", ""));
        check(Shortcuts.all(s).size() == 2 && "[2]".equals(Shortcuts.find(Shortcuts.all(s), "Abre reloj").steps), "newest way");
        Shortcuts.forgetChat(s, "c1", true);
        check(Shortcuts.all(s).size() == 1, "last one dropped");
        s.delete();
        System.out.println("FactsTests ok");
    }
}
