package app.buddy.assistant;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Independent visual understanding engine.
 * Converts screen captures into structured text descriptions for the main text model.
 */
final class VisionEngine {
    static final class Analysis {
        final String description;
        final String elements;
        final String app;
        final String change;
        final String source;
        final int width;
        final int height;
        final String fingerprint;

        Analysis(String description, String elements, String app, String change, String source, int width, int height, String fingerprint) {
            this.description = description == null ? "" : description.trim();
            this.elements = elements == null ? "" : elements.trim();
            this.app = app == null ? "" : app.trim();
            this.change = change == null ? "" : change.trim();
            this.source = source == null ? "" : source.trim();
            this.width = width;
            this.height = height;
            this.fingerprint = fingerprint == null ? "" : fingerprint;
        }
    }

    private static final class Pending {
        final Context app;
        final byte[] jpeg;
        final int width;
        final int height;
        final boolean force;
        final long requestedAt;
        Pending(Context app, byte[] jpeg, int width, int height, boolean force, long requestedAt) {
            this.app = app; this.jpeg = jpeg; this.width = width; this.height = height; this.force = force; this.requestedAt = requestedAt;
        }
    }

    private static final Object LOCK = new Object();
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static volatile boolean busy;
    private static Pending pending;
    private static long lastAiAt;
    private static long lastAnyAt;
    private static String lastOcr = "";
    private static String lastDesc = "";
    private static String lastApp = "";
    private static final AtomicLong REQ_SEQ = new AtomicLong();
    private static volatile long latestReqId;

    // Reused OCR engine (reflection-loaded ML Kit) to avoid per-frame construction cost.
    private static final Object OCR_LOCK = new Object();
    private static Object ocrRecognizer;
    private static java.lang.reflect.Method ocrProcess;
    private static java.lang.reflect.Method ocrGetText;
    private static java.lang.reflect.Method ocrClose;
    private static java.lang.reflect.Method tasksAwait;
    private static Class<?> inputImageCls;
    private static java.lang.reflect.Method fromBitmap;
    private static boolean ocrInitTried;
    private static boolean ocrAvailable;

    private VisionEngine() {}

    static void clear() {
        synchronized (LOCK) {
            lastAiAt = 0;
            lastAnyAt = 0;
            lastOcr = "";
            lastDesc = "";
            lastApp = "";
            busy = false;
            pending = null;
            latestReqId = REQ_SEQ.incrementAndGet();
        }
        closeOcr();
        VisionMemory.clear();
    }

    static void submit(final Context c, final byte[] jpeg, final int width, final int height, final boolean force) {
        if (c == null || jpeg == null || jpeg.length == 0) return;
        if (!Prefs.visionEnabled(c)) return;
        final long now = SystemClock.elapsedRealtime();
        final long reqId = REQ_SEQ.incrementAndGet();
        latestReqId = reqId;
        final Context app = c.getApplicationContext();
        synchronized (LOCK) {
            if (busy) {
                // Latest-frame-wins: keep only the newest pending frame.
                pending = new Pending(app, jpeg, width, height, force || (pending != null && pending.force), now);
                return;
            }
            if (!force && now - lastAnyAt < 450) {
                // Coalesce normal requests but remember latest frame.
                pending = new Pending(app, jpeg, width, height, false, now);
                scheduleDrain();
                return;
            }
            busy = true;
            lastAnyAt = now;
        }
        EXEC.execute(() -> runLoop(new Pending(app, jpeg, width, height, force, now), reqId));
    }

    private static void scheduleDrain() {
        EXEC.execute(() -> {
            Pending next;
            long delay = 0;
            synchronized (LOCK) {
                if (busy) return;
                next = pending;
                pending = null;
                if (next == null) return;
                long now = SystemClock.elapsedRealtime();
                long wait = 450 - (now - lastAnyAt);
                if (!next.force && wait > 0) {
                    pending = next;
                    delay = wait;
                } else {
                    busy = true;
                    lastAnyAt = now;
                }
            }
            if (delay > 0) {
                try { Thread.sleep(Math.min(delay, 450)); } catch (InterruptedException ignored) {}
                scheduleDrain();
                return;
            }
            runLoop(next, latestReqId);
        });
    }

    private static void runLoop(Pending first, long reqId) {
        Pending cur = first;
        long curReq = reqId;
        try {
            while (cur != null) {
                if (curReq != latestReqId && !cur.force) {
                    // Obsolete normal request; skip to latest pending.
                } else {
                    analyze(cur.app, cur.jpeg, cur.width, cur.height, cur.force);
                }
                synchronized (LOCK) {
                    cur = pending;
                    pending = null;
                    curReq = latestReqId;
                    if (cur == null) {
                        busy = false;
                        return;
                    }
                }
            }
        } catch (Throwable t) {
            try { CodexLive.log("vision: error: " + t); } catch (Exception ignored) {}
        } finally {
            synchronized (LOCK) {
                if (pending == null) busy = false;
                else {
                    Pending next = pending;
                    pending = null;
                    busy = true;
                    final Pending n = next;
                    final long r = latestReqId;
                    EXEC.execute(() -> runLoop(n, r));
                    return;
                }
            }
        }
    }

    private static void analyze(Context app, byte[] jpeg, int width, int height, boolean force) throws Exception {
        long t0 = VisionMetrics.now();
        String acc = accessibilitySummary();
        String appName = accessibilityApp();
        String ocr = "";
        if (Prefs.visionOcr(app) && shouldRunOcr(acc)) {
            long o0 = VisionMetrics.now();
            ocr = ocr(jpeg);
            VisionMetrics.recordOcr(VisionMetrics.now() - o0);
        }
        String objects = NanoDetVision.describe(app, jpeg);
        if (!objects.isEmpty()) acc = acc.isEmpty() ? objects : acc + " | " + objects;
        String fingerprint = fingerprint(appName, ocr, acc);

        long now = SystemClock.elapsedRealtime();
        boolean aiDue;
        synchronized (LOCK) {
            aiDue = force || (now - lastAiAt >= Prefs.visionIntervalMs(app)) || !sameApp(appName);
        }

        String localDesc = buildLocalDescription(appName, acc, ocr, width, height);
        if (!objects.isEmpty()) localDesc = localDesc + " " + objects + ".";
        String change = diffSummary(appName, ocr, localDesc);

        // If nothing meaningful changed and we already have a description, only refresh memory timestamp lightly.
        boolean meaningful = force || !change.isEmpty() || !localDesc.equals(lastDesc) || !fingerprint.equals(VisionMemory.lastFingerprint());
        if (!meaningful && VisionMemory.get().hasDescription()) {
            VisionMetrics.recordVision(VisionMetrics.now() - t0);
            return;
        }

        String finalDesc = localDesc;
        String source = "local+accessibility" + (ocr.isEmpty() ? "" : "+ocr");

        VisionClient.Target target = VisionClient.resolve(app);
        boolean canAi = aiDue && target != null && target.provider != null && !target.provider.off
                && target.imageCapable && target.model != null && !target.model.trim().isEmpty();

        if (canAi) {
            byte[] sendJpg = prepareForModel(jpeg, 896); // smaller for faster AI response
            String prompt = buildPrompt(appName, acc, ocr, width, height);
            long a0 = VisionMetrics.now();
            VisionClient.Result r = VisionClient.describe(app, sendJpg, prompt);
            VisionMetrics.recordAiVision(VisionMetrics.now() - a0, r.ok);
            if (r.ok && !r.text.isEmpty()) {
                finalDesc = r.text;
                source = "vision-model:" + safe(r.provider) + "/" + safe(r.model);
                synchronized (LOCK) { lastAiAt = SystemClock.elapsedRealtime(); }
            } else {
                // Keep local description but record failure in source for status/debug.
                source = source + " (AI visual no disponible: " + compact(r.error) + ")";
                synchronized (LOCK) { lastAiAt = SystemClock.elapsedRealtime(); } // avoid hammering failing endpoint
            }
        }

        synchronized (LOCK) {
            lastOcr = ocr;
            lastDesc = localDesc;
            lastApp = appName == null ? "" : appName;
        }

        if (!objects.isEmpty() && !finalDesc.contains(objects)) {
            finalDesc = finalDesc + "\n" + objects;
            source = source + "+nanodet-local";
        }
        VisionMemory.update(appName, finalDesc, acc, change, source, width, height, fingerprint);
        VisionMetrics.recordVision(VisionMetrics.now() - t0);
    }

    private static boolean shouldRunOcr(String accessibilitySummary) {
        // If accessibility already exposes enough textual/actionable info, skip OCR cost.
        if (accessibilitySummary == null) return true;
        String a = accessibilitySummary.trim();
        if (a.isEmpty()) return true;
        // Heuristic: several distinct UI labels means accessibility is useful; OCR is often redundant.
        int separators = 0;
        for (int i = 0; i < a.length(); i++) if (a.charAt(i) == '|') separators++;
        return separators < 4 && a.length() < 120;
    }

    private static boolean sameApp(String appName) {
        String a = appName == null ? "" : appName;
        return a.equals(lastApp);
    }

    private static String buildPrompt(String appName, String accessibility, String ocr, int w, int h) {
        StringBuilder b = new StringBuilder();
        b.append("Eres el motor de visión de un asistente Android. Describe lo que hay en la captura de pantalla de forma útil y fiel. ");
        b.append("No inventes detalles. Si algo no se ve con claridad, dilo. ");
        b.append("Responde en español, texto plano, máximo 10 líneas.\n");
        b.append("Incluye: 1) app/pantalla visible, 2) elementos UI importantes (botones, campos, menús, iconos) y posición aproximada (arriba/abajo/izquierda/derecha/centro), ");
        b.append("3) texto relevante visible, 4) si parece imagen, vídeo, juego, animación o chat, descríbelo, 5) cambios o estado actual útil para actuar.\n");
        if (w > 0 && h > 0) b.append("Tamaño pantalla: ").append(w).append("x").append(h).append(" px.\n");
        if (appName != null && !appName.isEmpty()) b.append("Contexto accesibilidad/app: ").append(appName).append("\n");
        if (accessibility != null && !accessibility.isEmpty()) b.append("Árbol/elementos accesibilidad (puede estar incompleto): ").append(compact(accessibility)).append("\n");
        if (ocr != null && !ocr.isEmpty()) b.append("OCR local (puede contener errores): ").append(compact(ocr)).append("\n");
        b.append("Devuelve solo la descripción estructurada.");
        return b.toString();
    }

    private static String buildLocalDescription(String appName, String accessibility, String ocr, int w, int h) {
        StringBuilder b = new StringBuilder();
        if (appName != null && !appName.isEmpty()) b.append("Pantalla actual: ").append(appName).append(". ");
        else b.append("Pantalla actual sin app identificada. ");
        if (w > 0 && h > 0) b.append("Tamaño ").append(w).append("x").append(h).append(". ");
        if (accessibility != null && !accessibility.isEmpty()) {
            b.append("UI accesible: ").append(compact(accessibility)).append(". ");
        } else {
            b.append("No hay árbol de accesibilidad detallado disponible. ");
        }
        if (ocr != null && !ocr.isEmpty()) {
            b.append("Texto detectado por OCR: ").append(compact(ocr)).append(". ");
        } else {
            b.append("OCR no ejecutado o sin texto claro. ");
        }
        b.append("Para detalles visuales finos (imágenes, vídeo, juegos, canvas) se usa análisis visual IA cuando hay proveedor compatible.");
        return b.toString().trim();
    }

    private static String diffSummary(String appName, String ocr, String localDesc) {
        String a = appName == null ? "" : appName.trim();
        String o = ocr == null ? "" : ocr.trim();
        synchronized (LOCK) {
            List<String> changes = new ArrayList<>();
            if (!a.equals(lastApp)) {
                if (lastApp.isEmpty() && !a.isEmpty()) changes.add("app actual: " + compact(a));
                else if (!a.isEmpty()) changes.add("cambió app/pantalla a " + compact(a));
            }
            if (!o.isEmpty() && !o.equals(lastOcr)) {
                if (lastOcr.isEmpty()) changes.add("apareció texto nuevo");
                else changes.add("cambió el texto visible");
            } else if (o.isEmpty() && !lastOcr.isEmpty()) {
                changes.add("desapareció texto visible");
            }
            if (!localDesc.equals(lastDesc) && changes.isEmpty()) {
                changes.add("cambió el contenido de la pantalla");
            }
            if (changes.isEmpty()) return "";
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < changes.size(); i++) {
                if (i > 0) b.append("; ");
                b.append(changes.get(i));
            }
            return b.toString();
        }
    }

    private static String fingerprint(String appName, String ocr, String acc) {
        String a = appName == null ? "" : appName;
        String o = ocr == null ? "" : ocr;
        String c = acc == null ? "" : acc;
        String base = a + "\n" + (o.length() > 250 ? o.substring(0, 250) : o) + "\n" + (c.length() > 250 ? c.substring(0, 250) : c);
        return Integer.toHexString(base.hashCode()) + ":" + base.length();
    }

    private static String accessibilityApp() {
        try {
            BuddyService svc = BuddyService.get();
            if (svc == null) return "";
            android.view.accessibility.AccessibilityNodeInfo root = svc.getRootInActiveWindow();
            if (root == null) return "";
            try {
                CharSequence pkg = root.getPackageName();
                CharSequence cls = root.getClassName();
                String p = pkg == null ? "" : pkg.toString().trim();
                String c = cls == null ? "" : cls.toString().trim();
                if (p.isEmpty()) return c;
                if (c.isEmpty() || c.equals(p)) return p;
                return p + " / " + c;
            } finally {
                try { root.recycle(); } catch (Exception ignored) {}
            }
        } catch (Throwable ignored) {
            return "";
        }
    }

    static String accessibilitySummary() {
        try {
            BuddyService svc = BuddyService.get();
            if (svc == null) return "";
            android.view.accessibility.AccessibilityNodeInfo root = svc.getRootInActiveWindow();
            if (root == null) return "";
            List<String> parts = new ArrayList<>();
            try {
                collectTexts(root, parts, 0);
            } finally {
                try { root.recycle(); } catch (Exception ignored) {}
            }
            // Deduplicate preserving order and keep it compact.
            List<String> uniq = new ArrayList<>();
            for (String p : parts) {
                String t = compact(p);
                if (t.isEmpty()) continue;
                if (!uniq.contains(t)) uniq.add(t);
                if (uniq.size() >= 24) break;
            }
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < uniq.size(); i++) {
                if (i > 0) b.append(" | ");
                b.append(uniq.get(i));
            }
            return b.toString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static void collectTexts(android.view.accessibility.AccessibilityNodeInfo node, List<String> out, int depth) {
        if (node == null || out.size() >= 40 || depth > 18) return;
        try {
            if (!node.isVisibleToUser()) return;
        } catch (Throwable ignored) {}
        try {
            CharSequence txt = node.getText();
            CharSequence desc = node.getContentDescription();
            CharSequence cls = node.getClassName();
            String role = cls == null ? "" : shortClass(cls.toString());
            String label = txt != null && txt.toString().trim().length() > 0 ? txt.toString().trim()
                    : (desc != null ? desc.toString().trim() : "");
            if (!label.isEmpty()) {
                label = label.replace('\n', ' ').replace('\r', ' ');
                if (label.length() > 80) label = label.substring(0, 79) + "…";
                String item = label;
                if (node.isClickable()) item += " [botón]";
                else if (node.isEditable()) item += " [campo]";
                else if (node.isCheckable()) item += node.isChecked() ? " [marcado]" : " [no marcado]";
                else if ("ImageView".equals(role) || "ImageButton".equals(role)) item += " [imagen]";
                out.add(item);
            } else if (node.isClickable() || node.isEditable()) {
                android.graphics.Rect r = new android.graphics.Rect();
                node.getBoundsInScreen(r);
                if (!r.isEmpty()) {
                    String kind = node.isEditable() ? "campo" : "botón";
                    out.add(kind + " en (" + r.centerX() + "," + r.centerY() + ")");
                }
            }
        } catch (Throwable ignored) {}

        int count = 0;
        try { count = node.getChildCount(); } catch (Throwable ignored) { count = 0; }
        for (int i = 0; i < count && out.size() < 40; i++) {
            android.view.accessibility.AccessibilityNodeInfo child = null;
            try { child = node.getChild(i); } catch (Throwable ignored) {}
            if (child == null) continue;
            try {
                collectTexts(child, out, depth + 1);
            } finally {
                try { child.recycle(); } catch (Exception ignored) {}
            }
        }
    }

    private static String shortClass(String cls) {
        if (cls == null) return "";
        int i = cls.lastIndexOf('.');
        return i >= 0 ? cls.substring(i + 1) : cls;
    }

    private static String ocr(byte[] jpeg) {
        Bitmap bmp = null;
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            bmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length, opts);
            if (bmp == null) return "";
            Bitmap work = bmp;
            int max = 1024; // smaller for speed; OCR doesn't need full-res
            int shortSide = Math.min(work.getWidth(), work.getHeight());
            if (shortSide > max) {
                float scale = (float) max / shortSide;
                work = Bitmap.createScaledBitmap(work, Math.max(1, Math.round(work.getWidth() * scale)), Math.max(1, Math.round(work.getHeight() * scale)), true);
            }
            try {
                Object recognizer = ensureOcr();
                if (recognizer == null) return "";
                Object inputImage = fromBitmap.invoke(null, work, 0);
                Object task = ocrProcess.invoke(recognizer, inputImage);
                Object result = tasksAwait.invoke(null, task, 5L, TimeUnit.SECONDS);
                String text = "";
                if (result != null) {
                    Object t = ocrGetText.invoke(result);
                    text = t == null ? "" : String.valueOf(t);
                }
                return normalizeOcr(text);
            } catch (ClassNotFoundException e) {
                // ML Kit not bundled in this build; accessibility/AI vision still work.
                return "";
            } finally {
                if (work != bmp) try { work.recycle(); } catch (Exception ignored) {}
            }
        } catch (Throwable ignored) {
            return "";
        } finally {
            if (bmp != null) try { bmp.recycle(); } catch (Exception ignored) {}
        }
    }

    private static Object ensureOcr() throws Exception {
        synchronized (OCR_LOCK) {
            if (ocrRecognizer != null) return ocrRecognizer;
            if (ocrInitTried && !ocrAvailable) return null;
            ocrInitTried = true;
            try {
                inputImageCls = Class.forName("com.google.mlkit.vision.common.InputImage");
                fromBitmap = inputImageCls.getMethod("fromBitmap", Bitmap.class, int.class);
                Class<?> optsCls = Class.forName("com.google.mlkit.vision.text.latin.TextRecognizerOptions");
                java.lang.reflect.Field def = optsCls.getField("DEFAULT_OPTIONS");
                Object options = def.get(null);
                Class<?> trCls = Class.forName("com.google.mlkit.vision.text.TextRecognition");
                java.lang.reflect.Method getClient = trCls.getMethod("getClient", Class.forName("com.google.mlkit.vision.text.TextRecognizerOptionsInterface"));
                ocrRecognizer = getClient.invoke(null, options);
                ocrProcess = ocrRecognizer.getClass().getMethod("process", inputImageCls);
                ocrGetText = Class.forName("com.google.mlkit.vision.text.Text").getMethod("getText");
                try { ocrClose = ocrRecognizer.getClass().getMethod("close"); } catch (Exception ignored) {}
                Class<?> tasksCls = Class.forName("com.google.android.gms.tasks.Tasks");
                tasksAwait = tasksCls.getMethod("await", Class.forName("com.google.android.gms.tasks.Task"), long.class, TimeUnit.class);
                ocrAvailable = true;
            } catch (Throwable t) {
                ocrAvailable = false;
                ocrRecognizer = null;
                if (!(t instanceof ClassNotFoundException)) {
                    try { CodexLive.log("vision: OCR init failed: " + t); } catch (Exception ignored) {}
                }
            }
            return ocrRecognizer;
        }
    }

    private static void closeOcr() {
        synchronized (OCR_LOCK) {
            if (ocrRecognizer != null && ocrClose != null) {
                try { ocrClose.invoke(ocrRecognizer); } catch (Exception ignored) {}
            }
            ocrRecognizer = null;
            ocrProcess = null;
            ocrGetText = null;
            ocrClose = null;
            tasksAwait = null;
            inputImageCls = null;
            fromBitmap = null;
            ocrInitTried = false;
            ocrAvailable = false;
        }
    }

    private static String normalizeOcr(String text) {
        if (text == null) return "";
        String t = text.replace('\r', ' ').replace('\n', ' ').replaceAll("\\s+", " ").trim();
        if (t.length() > 1200) t = t.substring(0, 1199) + "…";
        return t;
    }

    private static byte[] prepareForModel(byte[] jpeg, int maxShort) {
        if (jpeg == null || jpeg.length == 0) return jpeg;
        Bitmap bmp = null;
        try {
            bmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
            if (bmp == null) return jpeg;
            int shortSide = Math.min(bmp.getWidth(), bmp.getHeight());
            Bitmap out = bmp;
            if (shortSide > maxShort) {
                float scale = (float) maxShort / shortSide;
                out = Bitmap.createScaledBitmap(bmp, Math.max(1, Math.round(bmp.getWidth() * scale)), Math.max(1, Math.round(bmp.getHeight() * scale)), true);
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            out.compress(Bitmap.CompressFormat.JPEG, 68, baos);
            if (out != bmp) try { out.recycle(); } catch (Exception ignored) {}
            byte[] res = baos.toByteArray();
            return (res != null && res.length > 0) ? res : jpeg;
        } catch (Throwable ignored) {
            return jpeg;
        } finally {
            if (bmp != null) try { bmp.recycle(); } catch (Exception ignored) {}
        }
    }

    private static String compact(String s) {
        if (s == null) return "";
        String t = s.replace('\n', ' ').replace('\r', ' ').replaceAll("\\s+", " ").trim();
        if (t.length() > 500) t = t.substring(0, 499) + "…";
        return t;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
