package app.buddy.assistant;

public final class AutoRulesTests {
    private static int fails;

    private static void check(boolean ok, String what) {
        if (!ok) {
            fails++;
            System.out.println("FAIL " + what);
        }
    }

    public static void main(String[] args) {
        check(AutoRules.wentDownTo(21, 20, 20), "down to the level");
        check(AutoRules.wentDownTo(25, 18, 20), "down past the level");
        check(!AutoRules.wentDownTo(20, 19, 20), "already below: not again");
        check(!AutoRules.wentDownTo(-1, 10, 20), "first reading doesn't fire");
        check(AutoRules.wentUpTo(79, 80, 80), "up to the level");
        check(!AutoRules.wentUpTo(80, 81, 80), "already above: not again");
        check(!AutoRules.wentUpTo(-1, 90, 80), "first reading doesn't fire upwards");

        long now = 100_000_000L;
        check(AutoRules.allowed(false, 0, now, 0), "never ran");
        check(!AutoRules.allowed(false, now - 30_000, now, 1), "within a minute");
        check(AutoRules.allowed(false, now - 61_000, now, 500), "no daily cap without the model");
        check(!AutoRules.allowed(true, now - 61_000, now, 1), "asking: ten minutes apart");
        check(AutoRules.allowed(true, now - 11 * 60_000, now, 9), "asking: tenth run");
        check(!AutoRules.allowed(true, now - 11 * 60_000, now, 10), "asking: daily cap");
        check(AutoRules.allowed(false, now + 3_600_000, now, 1), "clock set back");

        AutoRules.Front f = new AutoRules.Front();
        check(!f.opened("launcher", false), "what's there at the start");
        check(f.opened("chat", false), "an app opened");
        check(!f.opened("chat", false), "still there");
        check(!f.opened("com.android.systemui", true), "the shade");
        check(!f.opened("chat", false), "back from the shade");
        check(f.opened("launcher", false), "home");
        check(f.opened("chat", false), "opened again");

        check(AutoRules.minute("08:05") == 485, "time");
        check(AutoRules.minute("24:00") == -1 && AutoRules.minute("soon") == -1, "bad time");
        check(AutoRules.days("") == 0x7F, "every day");
        check(AutoRules.days("sun, mon") == 3, "days");
        check(AutoRules.days("lunes") == 0, "bad day");

        if (fails > 0) System.exit(1);
        System.out.println("AutoRulesTests ok");
    }
}
