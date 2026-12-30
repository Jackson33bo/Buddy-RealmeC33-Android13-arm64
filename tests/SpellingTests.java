package app.buddy.assistant;

import java.util.Arrays;
import java.util.List;

public final class SpellingTests {
    private static int failed;
    private static final List<String> APPS = Arrays.asList("WhatsApp", "Mercado Libre", "Teléfono", "Cámara", "Mensajes");

    private static void is(String said, String want) {
        after("", said, want, "es-ES", true);
    }

    private static void after(String before, String said, String want, String lang, boolean close) {
        String got = Spelling.fix(said, before, lang, APPS, close);
        report("spelling " + said + " -> " + got, got.equals(want));
        if (!before.isEmpty()) return;
        String again = Spelling.fix(got, before, lang, APPS, close);
        if (!again.equals(got)) report("twice " + got + " -> " + again, false);
    }

    private static void report(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failed++;
    }

    public static void main(String[] args) {
        is("nos vemos manana por la tarde", "Nos vemos mañana por la tarde.");
        is("manda un guasap a Ana", "Manda un WhatsApp a Ana.");
        is("abre guasap", "Abre WhatsApp");
        is("abre mercado libre", "Abre Mercado Libre.");
        is("abre telefono", "Abre Teléfono");
        is("manda mensajes a todos", "Manda mensajes a todos.");
        is("busca la direccion de la estacion", "Busca la dirección de la estación.");
        is("mira las direcciones", "Mira las direcciones.");
        is("qué hora es", "¿Qué hora es?");
        is("que hora es", "¿Qué hora es?");
        is("donde esta mi coche", "¿Dónde está mi coche?");
        is("hola qué tal", "Hola, ¿qué tal?");
        is("cuánto cuesta un taxi al centro", "¿Cuánto cuesta un taxi al centro?");
        is("puedes abrir la cámara", "¿Puedes abrir la cámara?");
        is("quiero ir pero no puedo salir", "Quiero ir, pero no puedo salir.");
        is("Buddy sube el volumen por favor", "Buddy, sube el volumen, por favor.");
        is("haber si llega ana", "A ver si llega ana.");
        is("ya lo he echo todo", "Ya lo he hecho todo.");
        is("te he echo de menos", "Te he echo de menos.");
        is("si", "Sí");
        is("llegué ayer. Mañana salgo", "Llegué ayer. Mañana salgo.");
        // in doubt: as it was heard
        is("vienes manana", "Vienes mañana");
        is("como quieras tú", "Como quieras tú.");
        is("esta casa es grande", "Esta casa es grande.");
        is("a las 7:30 o a las 8", "A las 7:30 o a las 8.");
        is("son 3,5 kilos de pan", "Son 3,5 kilos de pan.");
        is("ponme pan pan y vino", "Ponme pan pan y vino.");
        is("escribe a ana@correo.es", "Escribe a ana@correo.es");
        is("entra en guasap.com", "Entra en guasap.com");
        is("el premio real me gusta", "El premio real me gusta.");
        is("dile a Ana que voy a las siete no a las ocho", "Dile a Ana que voy a las siete no a las ocho.");
        is("qué hora es y dime el tiempo", "Qué hora es y dime el tiempo");
        is("turn on the wifi to my phone", "Turn on the wifi to my phone.");
        is("Ya está, gracias.", "Ya está, gracias.");
        is("", "");
        // after what's already in the box, and before what's still coming
        after("Voy a", "casa de mi madre", "casa de mi madre.", "es-ES", true);
        after("Voy a casa.", "luego te llamo yo", "Luego te llamo yo.", "es-ES", true);
        after("", "voy a la casa", "Voy a la casa", "es-ES", false);
        after("", "what time is it", "What time is it?", "en-US", true);
        after("", "i think i'm late", "I think I'm late.", "en-US", true);
        after("", "das ist gut so", "das ist gut so", "de-DE", true);
        // orders Buddy does itself are still understood once corrected
        for (String o : new String[]{"sube el volumen", "Buddy sube el volumen un poco por favor", "pon el volumen al 50%",
                "enciende la linterna", "pasa a la siguiente cancion", "pon un temporizador de 5 minutos", "vuelve atras"}) {
            LocalOrder was = LocalOrder.of(o), now = LocalOrder.of(Spelling.fix(o, "", "es-ES", APPS, true));
            report("still an order: " + o, was != null && String.valueOf(was).equals(String.valueOf(now)));
        }
        report("still opens", QuickOpen.only(Spelling.fix("abre guasap por favor", "", "es", APPS, true), APPS) == 0);
        long t = System.nanoTime();
        for (int i = 0; i < 1000; i++) Spelling.fix("Buddy dile a Ana que manana voy a la estacion pero no se a que hora", "", "es", APPS, true);
        System.out.println("info  one text: " + (System.nanoTime() - t) / 1_000_000 + " µs");
        System.out.println("spelling failures: " + failed);
        if (failed > 0) System.exit(1);
    }
}
