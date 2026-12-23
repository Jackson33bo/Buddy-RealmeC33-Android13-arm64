package app.buddy.assistant;

/** Selects the Linux userspace and npm architecture matching the Android runtime (BlissOS/PrimeOS included). */
final class Arch {
    static final boolean X86_64 = isX86(System.getProperty("os.arch"));
    static final String NPM = X86_64 ? "x64" : "arm64";
    private Arch() {}
    private static boolean isX86(String arch) {
        return "x86_64".equals(arch) || "amd64".equals(arch);
    }
}
