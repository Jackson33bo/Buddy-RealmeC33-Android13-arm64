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
        check(Insist.again("No puedo.", 0, 3, false), "tries again");
        check(!Insist.again("No puedo.", Insist.TRIES, 3, false), "five times at most");
        check(!Insist.again("No puedo.", 0, Insist.STEPS, false), "step limit");
        check(!Insist.again("No puedo.", 0, 3, true), "never past a no");
        check(Insist.refused("DENIED by the user") && Insist.refused("NOT ANSWERED") && !Insist.refused("Error"),
                "refusals");
        if (fails > 0) System.exit(1);
        System.out.println("InsistTests ok");
    }
}
