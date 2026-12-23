package app.buddy.assistant;

/**
 * The processor this APK runs as. The x86_64 build (BlissOS, PrimeOS) needs an x86_64 Linux and x86_64 programs in
 * it; the arm64 build keeps arm64, also where Android translates it on an x86 computer.
 */
final class Arch {
    static final boolean X86_64 = isX86(System.getProperty("os.arch"));
    /** Node's and npm's name for it. */
    static final String NPM = X86_64 ? "x64" : "arm64";

    private Arch() {
    }

    private static boolean isX86(String arch) {
        return "x86_64".equals(arch) || "amd64".equals(arch);
    }
}
