package app.buddy.assistant;

import java.util.Arrays;

/** Settings pages and app searches in one go (Places). Plain JVM. */
public final class PlacesTests {
    private static int failures;

    private static void is(String said, String... want) {
        String[] got = Places.order(said);
        boolean ok = want.length == 0 ? got == null : Arrays.equals(got, want);
        if (!ok) failures++;
        System.out.println((ok ? "ok   " : "FAIL ") + said + (ok ? "" : " -> " + Arrays.toString(got)));
    }

    private static void check(boolean ok, String what) {
        if (!ok) failures++;
        System.out.println((ok ? "ok   " : "FAIL ") + what);
    }

    /** What is said while it works, and what comes of it. */
    private static void fix(String said, String want) {
        LiveOrder o = Correction.order(said, "Vexa", Arrays.asList("WhatsApp", "Ajustes"));
        String got = !Correction.begins(said, "Vexa") ? "nothing" : Correction.stops(said, "Vexa") ? "stop" : Correction.waits(said, "Vexa") ? "wait"
                : o == null ? "agent" : o.toString();
        check(got.equals(want), "\"" + said + "\": " + want + (got.equals(want) ? "" : " -> " + got));
    }

    public static void main(String[] a) {
        String bt = "android.settings.BLUETOOTH_SETTINGS", wifi = "android.settings.WIFI_SETTINGS";
        is("Abre los ajustes de Bluetooth", "page", bt, "bluetooth");
        is("abre el bluetooth", "page", bt, "bluetooth");
        is("Oye, abre la configuración del wifi, por favor", "page", wifi, "wifi");
        is("abre los ajustes de Wi-Fi", "page", wifi, "wi fi");
        is("open the bluetooth settings", "page", bt, "bluetooth");
        is("Becsa, quiero que me abras los ajustes de Bluetooth, gracias", "page", bt, "bluetooth");
        is("Vexa busca gatos en YouTube", "search", "gatos", "YouTube");
        is("ve a ajustes de batería", "page", "android.intent.action.POWER_USAGE_SUMMARY", "bateria");
        is("abre ajustes de pantalla y brillo", "page", "android.settings.DISPLAY_SETTINGS", "pantalla y brillo");
        for (String no : new String[]{"abre ajustes", "activa el bluetooth", "abre los ajustes de bluetooth y actívalo", "abre la cámara", "abre el sonido",
                "abre los ajustes de WhatsApp", "abre mis cuentas", "entra en Conexiones", "", "busca", "abre los ajustes de instagram"}) is(no);
        is("Busca gatos en YouTube", "search", "gatos", "YouTube");
        is("búscame una canción de Estopa en Spotify.", "search", "una canción de Estopa", "Spotify");
        is("busca vuelos en oferta en Google Maps por favor", "search", "vuelos en oferta", "Google Maps");
        is("search for lofi and jazz on YouTube", "search", "lofi and jazz", "YouTube");
        for (String no : new String[]{"busca gatos en YouTube y pon el primero", "busca gatos y pon el primero en YouTube", "busca algo bonito en YouTube",
                "busca esto en Google", "busca gatos, luego perros en YouTube", "busca gatos", "¿buscas gatos en YouTube?", "busca a Ana en WhatsApp y dile hola"}) is(no);
        check("https://www.youtube.com/results?search_query=gatos%20y%20perros%20%26%20m%C3%A1s".equals(Places.search("com.google.android.youtube", " gatos y perros & más ")), "the words are safe in the link");
        check(Places.search("com.android.settings", "wifi") == null && Places.search("com.spotify.music", " ") == null, "no link for an app without one, or for no words");
        check(wifi.equals(Places.action("Wi-Fi")) && "android.settings.ZEN_MODE_SETTINGS".equals(Places.action("do_not_disturb"))
                && "android.settings.DARK_THEME_SETTINGS".equals(Places.action("modo oscuro")) && Places.action("la luna") == null, "pages by their name");
        for (String p : Places.pages()) if (Places.action(p) == null) check(false, "page " + p);
        Plan p = new Plan();
        check(p.known("") && p.go(false), "a step for every case is done");
        check(!p.known("Skip"), "a condition has to be looked at");
        p.saw("Skip", true);
        check(p.go(false) && p.known("Skip") && p.go(false) && p.known("Skip") && !p.go(true), "one look for a branch and its else");
        check(p.known("") && p.go(false) && !p.known("Skip"), "looked at anew further on");
        p.saw("Skip", false);
        check(!p.go(false) && p.go(true) && !p.known("Login"), "the other way, and other words");
        check(Plan.says("While using the app, Allow", "allow") && !Plan.says("Allowed apps", "Allow") && Plan.says("Allowed: Allow", "Allow")
                && Plan.says("¿Quieres esto?", "¿quieres esto?") && !Plan.says("x", " "), "whole words");
        fix("no, no te metas ahí, métete en Ana", "TAP ana");
        fix("No no, ahí no, abre WhatsApp", "OPEN WhatsApp");
        fix("espera, baja", "SCROLL down");
        fix("no abras eso, vuelve", "LOCAL atras");
        fix("no, entra aquí", "TAP aqui");
        fix("Vexa, escribe hola mamá", "TYPE hola mamá");
        fix("no, el otro", "agent");
        fix("no, busca vuelos baratos a Roma", "agent");
        fix("no entres ahí", "agent");
        fix("no te metas en Luis", "agent");
        fix("no, si no hay sitio abre WhatsApp", "agent");
        fix("mejor el de abajo", "agent");
        fix("don't open WhatsApp", "agent");
        for (String s : new String[]{"para", "no, para ya", "Vexa, para", "no no stop", "déjalo", "cancela eso"}) fix(s, "stop");
        for (String s : new String[]{"espera", "no", "no, no", "espera un momento"}) fix(s, "wait");
        for (String s : new String[]{"y entonces me dijo que no", "la noche es joven", "vale", "gracias", "", "hoy no entra nadie", "noviembre"}) fix(s, "nothing");
        // a page on its way
        String home = "window 7\n0,0,720,1600 null|null|null\n", row = "";
        for (int i = 0; i < 12; i++) row += "0," + i + ",9,9 Row " + i + "|null|null\n";
        String title = "window 8\n0,0,720,1600 null|null|null\n0,0,9,9 null|Navigate up|null\n0,0,9,9 Connected devices|null|null\n";
        check(ScreenPrint.texts(home + row) == 12 && ScreenPrint.texts(title) == 2, "what a page says is counted");
        check(ScreenPrint.same(home + row, home + row.replace("0,3,9,9 ", "0,3,9,9 f ")), "a touch that only moved the focus: not there yet");
        check(!ScreenPrint.same(home + row, home + row.replace("0,3,9,9 ", "0,3,9,9 c ")), "a switch that turned is a change");
        check(ScreenPrint.bare(home + row, title) && !ScreenPrint.bare(home + row, title + row), "only its title so far");
        check(!ScreenPrint.bare(title, title) && !ScreenPrint.bare(home + row, home + row + "window 9\n0,0,9,9 OK|null|null\n"), "a page that has little, or a card over one, isn't waited for");
        System.out.println("place failures: " + failures);
        if (failures > 0) System.exit(1);
    }
}
