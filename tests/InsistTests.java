package app.buddy.assistant;

public final class InsistTests {
    private static int fails;

    private static void check(boolean ok, String what) {
        if (!ok) {
            fails++;
            System.out.println("FAIL " + what);
        }
    }

    public static void main(String[] args) {
        check(Insist.excuse("Lo siento, no puedo abrir Godot."), "Spanish excuse");
        check(Insist.excuse("No he podido importar el proyecto"), "couldn't");
        check(Insist.excuse("I’m unable to do that."), "curly apostrophe");
        check(!Insist.excuse("Listo, ya está abierto Godot."), "done");
        check(!Insist.excuse(null) && !Insist.excuse(""), "empty");
        check(Insist.again("No puedo.", "", false, false), "gave up: goes on");
        check(Insist.again("Voy por la mitad, ¿sigo?", "", false, true), "stopped halfway: goes on");
        check(!Insist.again("Listo.", Insist.DONE, false, false), "done: ends");
        check(Insist.again("No he podido hacerlo.", Insist.DONE, false, false), "done, but couldn't: sent back");
        check(!Insist.again("No he podido hacerlo.", Insist.DONE, false, true), "only once");
        check(!Insist.again("Necesito tu contraseña.", Insist.USER, false, false), "needs the user: ends");
        check(!Insist.again("No puedo.", "", true, false), "never past a no");
        check(Insist.mark("Listo. " + Insist.DONE).equals(Insist.DONE) && Insist.mark("Listo.").isEmpty(), "mark");
        check(Insist.strip("Listo.\n" + Insist.DONE).equals("Listo."), "mark not shown");
        check(Insist.wait(0) < 2_000 && Insist.wait(3) > Insist.wait(2) && Insist.wait(1_000) == 30 * 60_000, "waits longer, never ends");
        check(Insist.refused("DENIED by the user") && Insist.refused("NOT ANSWERED") && !Insist.refused("Error"),
                "refusals");
        if (fails > 0) System.exit(1);
        System.out.println("InsistTests ok");
    }
}
