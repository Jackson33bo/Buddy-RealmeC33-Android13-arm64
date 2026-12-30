package app.buddy.assistant;

import java.util.Arrays;

public final class LocalOrderTests {
    private static int failed;

    private static void check(String said, String want) {
        String got = String.valueOf(LocalOrder.of(said));
        System.out.println((got.equals(want) ? "ok   " : "FAIL ") + "local " + said + " -> " + got);
        if (!got.equals(want)) failed++;
    }

    private static void only(String said, int want) {
        int got = QuickOpen.only(said, Arrays.asList("YouTube", "WhatsApp"));
        System.out.println((got == want ? "ok   " : "FAIL ") + "only " + said + " -> " + got);
        if (got != want) failed++;
    }

    public static void main(String[] args) {
        check("Sube el volumen", "VOLUME_STEP 15");
        check("Buddy, sube el volumen un poco, por favor.", "VOLUME_STEP 7");
        check("baja el volumen", "VOLUME_STEP -15");
        check("pon el volumen al 50%", "VOLUME_SET 50");
        check("sube el volumen al máximo", "VOLUME_SET 100");
        check("pon el volumen a la mitad", "VOLUME_SET 50");
        check("pon el volumen al 300", "null");
        check("silencia", "VOLUME_SET 0");
        check("quita el sonido", "VOLUME_SET 0");
        check("turn the volume down", "VOLUME_STEP -15");
        check("pausa la música", "PAUSE 0");
        check("pause", "PAUSE 0");
        check("siguiente canción", "NEXT 0");
        check("pasa de canción", "NEXT 0");
        check("canción anterior", "PREVIOUS 0");
        check("enciende la linterna", "TORCH 1");
        check("¿puedes apagar la linterna?", "TORCH 0");
        check("vuelve atrás", "BACK 0");
        check("ve al inicio", "HOME 0");
        check("haz una captura de pantalla", "SCREENSHOT 0");
        check("pon un temporizador de 5 minutos", "TIMER 300");
        check("pon un temporizador de una hora", "TIMER 3600");
        check("pon un temporizador de 0 minutos", "null");
        for (String s : new String[]{"sube el volumen y manda un mensaje a Ana", "sube", "sube el", "no subas el volumen",
                "sube el volumen, abre YouTube", "para", "pausa el despertador", "enciende la luz del salón", "borra las notificaciones",
                "haz una captura y envíala", "¿cómo subo el volumen?", "sube el volumen de la llamada", "", null}) check(s, "null");
        only("abre YouTube", 0);
        only("Buddy, abre WhatsApp, por favor", 1);
        only("abre YouTube y busca gatos", -1);
        only("abre WhatsApp, escribe a Ana", -1);
        if (failed > 0) System.exit(1);
    }
}
