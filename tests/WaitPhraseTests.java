package app.buddy.assistant;

/** The phrases Buddy says while it works (WaitPhrase). Run with tests/run.sh. */
public final class WaitPhraseTests {
    private static int count;

    private static void is(Object want, Object got, String what) {
        count++;
        if (want != got) throw new AssertionError(what + ": expected " + want + ", got " + got);
    }

    private static void order(String text, WaitPhrase.Topic want) {
        is(want, WaitPhrase.ofOrder(text), text);
    }

    public static void main(String[] args) {
        order("Escribe a Ana que llego tarde", WaitPhrase.Topic.MESSAGE);
        order("abre WhatsApp y manda un mensaje a Sam", WaitPhrase.Topic.MESSAGE);
        order("Abre YouTube", WaitPhrase.Topic.OPEN);
        order("llama a mamá", WaitPhrase.Topic.CALL);
        order("ponme una alarma a las 7", WaitPhrase.Topic.ALARM);
        order("Sube el volumen", WaitPhrase.Topic.SETTINGS);
        order("sube una foto a Instagram", WaitPhrase.Topic.PHOTO);
        order("haz una llamada a Ana", WaitPhrase.Topic.CALL);
        order("busca vuelos baratos", WaitPhrase.Topic.SEARCH);
        order("pon música", WaitPhrase.Topic.MUSIC);
        order("¿Qué tiempo hace?", WaitPhrase.Topic.QUESTION);
        order("User (live voice): compra pilas", WaitPhrase.Topic.SHOP);
        order("", WaitPhrase.Topic.GENERIC);
        order("mmm vale", WaitPhrase.Topic.GENERIC);
        is(WaitPhrase.Topic.APP, WaitPhrase.ofTool("mcp__phone__open_app"), "open_app");
        is(WaitPhrase.Topic.SEARCH, WaitPhrase.ofTool("WebSearch"), "WebSearch");
        is(null, WaitPhrase.ofTool("mcp__phone__tap"), "tap");
        System.out.println("WaitPhraseTests: " + count + " passed");
    }
}
