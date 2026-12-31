package app.buddy.assistant;

/**
 * Starts {@link Shell} under a name of Vexa's own. Buddy ends its old helper by its class's name before it starts a new
 * one, and with the same name each app would end the other's.
 */
public final class VexaShell {
    private VexaShell() {
    }

    public static void main(String[] a) throws Exception {
        Shell.main(a);
    }
}
