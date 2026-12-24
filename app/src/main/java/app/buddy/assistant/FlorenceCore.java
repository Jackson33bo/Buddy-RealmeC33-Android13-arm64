package app.buddy.assistant;

import ai.onnxruntime.NodeInfo;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.TensorInfo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Florence-2 (base, ft) on ONNX Runtime: vision encoder, text embedding, BART encoder and a merged decoder with its
 * cache, decoded greedily. No Android in it, so CI runs this very class against the real model (tests/FlorenceTest).
 */
final class FlorenceCore implements AutoCloseable {
    /** Square the picture is scaled to; the model was trained at 768, smaller ones take much less memory. */
    static int side = 768;
    /** lean: no memory arena or pre-packed weights. staged: the picture half and the text half are never both loaded. */
    static boolean lean, staged;
    static final String VISION = "vision_encoder_q4.onnx", EMBED = "embed_tokens_int8.onnx",
            ENCODER = "encoder_model_int8.onnx", DECODER = "decoder_model_merged_int8.onnx",
            TOKENIZER = "tokenizer.json";

    /** Florence-2's task prompts: what the task tags stand for. */
    static final String DETAILED = "Describe with a paragraph what is shown in the image.";
    static final String SHORT = "Describe in detail what is shown in the image.";

    static String locatePrompt(String what) {
        return "Locate " + what + " in the image.";
    }

    private static final int BOS = 0, EOS = 2;
    private static final Pattern LOC = Pattern.compile("<loc_(\\d+)>");

    private final OrtEnvironment env = OrtEnvironment.getEnvironment();
    private OrtSession vision, embed, encoder, decoder;
    private final Map<String, Integer> vocab = new HashMap<>();
    private final Map<Integer, String> words = new HashMap<>();
    private final Map<String, Integer> ranks = new HashMap<>();
    private final Map<Integer, String> added = new HashMap<>();
    private final char[] byteToChar = new char[256];
    private final Map<Character, Integer> charToByte = new HashMap<>();

    private final File dir;
    private final int threads;

    FlorenceCore(File dir, int threads) throws OrtException, IOException, JSONException {
        this.dir = dir;
        this.threads = threads;
        tokenizer(new File(dir, TOKENIZER));
        if (!staged) {
            boolean ok = false;
            try {
                vision = open(VISION);
                openText();
                ok = true;
            } finally {
                if (!ok) close();
            }
        }
    }

    private OrtSession open(String file) throws OrtException {
        try (OrtSession.SessionOptions o = new OrtSession.SessionOptions()) {
            o.setIntraOpNumThreads(threads);
            o.setMemoryPatternOptimization(false); // sizes change at every step: it only holds memory
            if (lean) {
                o.setCPUArenaAllocator(false);
                o.addConfigEntry("session.disable_prepacking", "1");
            }
            return env.createSession(new File(dir, file).getAbsolutePath(), o);
        }
    }

    private void openText() throws OrtException {
        if (embed == null) embed = open(EMBED);
        if (encoder == null) encoder = open(ENCODER);
        if (decoder == null) decoder = open(DECODER);
    }

    private static void shut(OrtSession s) {
        if (s != null) try { s.close(); } catch (Exception ignored) {}
    }

    private void shutText() {
        shut(embed);
        shut(encoder);
        shut(decoder);
        embed = encoder = decoder = null;
    }

    @Override
    public void close() {
        shut(vision);
        vision = null;
        shutText();
    }

    // ------------------------------------------------------------ tokenizer (byte-level BPE, as BART's)

    private void tokenizer(File file) throws IOException, JSONException {
        JSONObject t = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        JSONObject model = t.getJSONObject("model");
        JSONObject v = model.getJSONObject("vocab");
        for (java.util.Iterator<String> it = v.keys(); it.hasNext(); ) {
            String k = it.next();
            vocab.put(k, v.getInt(k));
            words.put(v.getInt(k), k);
        }
        JSONArray merges = model.getJSONArray("merges");
        for (int i = 0; i < merges.length(); i++) {
            Object m = merges.get(i);
            ranks.put(m instanceof JSONArray ? ((JSONArray) m).getString(0) + " " + ((JSONArray) m).getString(1)
                    : (String) m, i);
        }
        JSONArray extra = t.getJSONArray("added_tokens");
        for (int i = 0; i < extra.length(); i++) {
            JSONObject a = extra.getJSONObject(i);
            added.put(a.getInt("id"), a.getString("content"));
        }
        int next = 256;
        for (int b = 0; b < 256; b++) {
            boolean printable = (b >= 33 && b <= 126) || (b >= 161 && b <= 172) || (b >= 174);
            byteToChar[b] = (char) (printable ? b : next++);
            charToByte.put(byteToChar[b], b);
        }
    }

    private static final Pattern PIECES =
            Pattern.compile("'s|'t|'re|'ve|'m|'ll|'d| ?\\p{L}+| ?\\p{N}+| ?[^\\s\\p{L}\\p{N}]+|\\s+");

    long[] encode(String text) {
        List<Long> ids = new ArrayList<>();
        ids.add((long) BOS);
        Matcher m = PIECES.matcher(text);
        while (m.find()) {
            List<String> parts = new ArrayList<>();
            for (byte b : m.group().getBytes(StandardCharsets.UTF_8)) parts.add(String.valueOf(byteToChar[b & 0xff]));
            while (parts.size() > 1) {
                int best = -1, rank = Integer.MAX_VALUE;
                for (int i = 0; i + 1 < parts.size(); i++) {
                    Integer r = ranks.get(parts.get(i) + " " + parts.get(i + 1));
                    if (r != null && r < rank) {
                        rank = r;
                        best = i;
                    }
                }
                if (best < 0) break;
                parts.set(best, parts.get(best) + parts.remove(best + 1));
            }
            for (String p : parts) {
                Integer id = vocab.get(p);
                if (id != null) ids.add((long) id);
            }
        }
        ids.add((long) EOS);
        long[] out = new long[ids.size()];
        for (int i = 0; i < out.length; i++) out[i] = ids.get(i);
        return out;
    }

    String decode(List<Integer> ids) {
        StringBuilder out = new StringBuilder();
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        for (int id : ids) {
            String special = added.get(id);
            String word = words.get(id);
            if (special != null) {
                out.append(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
                bytes.reset();
                if (!special.equals("<s>") && !special.equals("</s>") && !special.equals("<pad>")) out.append(special);
            } else if (word != null) {
                for (char ch : word.toCharArray()) {
                    Integer b = charToByte.get(ch);
                    if (b != null) bytes.write(b);
                }
            }
        }
        out.append(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
        return out.toString().trim();
    }

    // ------------------------------------------------------------ the picture

    /** ARGB pixels of a side x side picture to the normalised planes the vision encoder takes. */
    static FloatBuffer pixels(int[] argb) {
        FloatBuffer out = floats(3 * side * side);
        float[] mean = {0.485f, 0.456f, 0.406f}, std = {0.229f, 0.224f, 0.225f};
        for (int c = 0; c < 3; c++) {
            int shift = 16 - 8 * c;
            for (int i = 0; i < side * side; i++) out.put(c * side * side + i, (((argb[i] >> shift) & 0xff) / 255f - mean[c]) / std[c]);
        }
        return out;
    }

    /** The picture's features: the slow half, done once and used for every question about the same picture. */
    float[] see(int[] argb) throws OrtException {
        if (staged) shutText();
        if (vision == null) vision = open(VISION);
        try (OnnxTensor in = OnnxTensor.createTensor(env, pixels(argb), new long[]{1, 3, side, side});
             OrtSession.Result r = vision.run(one(vision, in))) {
            FloatBuffer f = ((OnnxTensor) r.get(0)).getFloatBuffer();
            float[] out = new float[f.remaining()];
            f.get(out);
            return out;
        } finally {
            if (staged) {
                shut(vision);
                vision = null;
            }
        }
    }

    private static Map<String, OnnxTensor> one(OrtSession s, OnnxTensor t) {
        Map<String, OnnxTensor> m = new HashMap<>();
        m.put(s.getInputNames().iterator().next(), t);
        return m;
    }

    private static FloatBuffer floats(int n) {
        return ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    private float[] embed(long[] ids) throws OrtException {
        try (OnnxTensor in = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), new long[]{1, ids.length});
             OrtSession.Result r = embed.run(one(embed, in))) {
            FloatBuffer f = ((OnnxTensor) r.get(0)).getFloatBuffer();
            float[] out = new float[f.remaining()];
            f.get(out);
            return out;
        }
    }

    /** Asks about a picture seen with {@link #see}. Stops at maxTokens or deadline (System.nanoTime). */
    String ask(float[] features, String prompt, int maxTokens, long deadline) throws OrtException {
        openText();
        long[] ids = encode(prompt);
        float[] text = embed(ids);
        int width = text.length / ids.length;
        int length = features.length / width + ids.length;
        FloatBuffer joined = floats(features.length + text.length);
        joined.put(features).put(text).flip();
        LongBuffer mask = ByteBuffer.allocateDirect(length * 8).order(ByteOrder.nativeOrder()).asLongBuffer();
        for (int i = 0; i < length; i++) mask.put(i, 1);

        try (OnnxTensor embeds = OnnxTensor.createTensor(env, joined, new long[]{1, length, width});
             OnnxTensor attention = OnnxTensor.createTensor(env, mask, new long[]{1, length})) {
            Map<String, OnnxTensor> in = new HashMap<>();
            in.put("inputs_embeds", embeds);
            in.put("attention_mask", attention);
            try (OrtSession.Result encoded = encoder.run(in)) {
                return decodeFrom((OnnxTensor) encoded.get(0), attention, maxTokens, deadline);
            }
        }
    }

    private String decodeFrom(OnnxTensor hidden, OnnxTensor attention, int maxTokens, long deadline) throws OrtException {
        List<Integer> out = new ArrayList<>();
        List<OnnxTensor> empties = new ArrayList<>();
        OrtSession.Result first = null, last = null;
        try {
            Map<String, OnnxTensor> past = new HashMap<>();
            for (Map.Entry<String, NodeInfo> e : decoder.getInputInfo().entrySet()) {
                if (!e.getKey().startsWith("past_key_values")) continue;
                long[] shape = ((TensorInfo) e.getValue().getInfo()).getShape();
                long heads = shape[1] > 0 ? shape[1] : 12, dim = shape[3] > 0 ? shape[3] : 64;
                OnnxTensor none = OnnxTensor.createTensor(env, floats(0), new long[]{1, heads, 0, dim});
                empties.add(none);
                past.put(e.getKey(), none);
            }
            long[] feed = {EOS}; // the decoder starts with </s>
            boolean cached = false;
            while (out.size() < maxTokens && System.nanoTime() < deadline) {
                float[] step = embed(feed);
                FloatBuffer b = floats(step.length);
                b.put(step).flip();
                int next;
                try (OnnxTensor tokens = OnnxTensor.createTensor(env, b, new long[]{1, feed.length, step.length / feed.length});
                     OnnxTensor use = OnnxTensor.createTensor(env, new boolean[]{cached})) {
                    Map<String, OnnxTensor> in = new HashMap<>(past);
                    in.put("inputs_embeds", tokens);
                    in.put("encoder_hidden_states", hidden);
                    in.put("encoder_attention_mask", attention);
                    if (decoder.getInputNames().contains("use_cache_branch")) in.put("use_cache_branch", use);
                    OrtSession.Result r = decoder.run(in);
                    for (Map.Entry<String, OnnxValue> v : r) {
                        String name = v.getKey();
                        if (!name.startsWith("present")) continue;
                        // the encoder's half is made once; later steps give empty stand-ins for it
                        if (cached && name.contains(".encoder.")) continue;
                        past.put("past_key_values" + name.substring("present".length()), (OnnxTensor) v.getValue());
                    }
                    FloatBuffer logits = ((OnnxTensor) r.get("logits").get()).getFloatBuffer();
                    long[] shape = ((OnnxTensor) r.get("logits").get()).getInfo().getShape();
                    int size = (int) shape[2], from = (int) (shape[1] - 1) * size;
                    next = out.isEmpty() ? BOS : best(logits, from, size, out); // BART forces <s> first
                    if (first == null) first = r;
                    else {
                        if (last != null) last.close();
                        last = r;
                    }
                }
                cached = true;
                if (next == EOS) break;
                out.add(next);
                feed = new long[]{next};
            }
            return decode(out);
        } finally {
            if (last != null) last.close();
            if (first != null) first.close();
            for (OnnxTensor t : empties) t.close();
        }
    }

    /** The likeliest token that doesn't repeat three in a row already said. */
    private static int best(FloatBuffer logits, int from, int size, List<Integer> said) {
        java.util.Set<Integer> banned = new java.util.HashSet<>();
        int n = said.size();
        if (n >= 3) {
            for (int i = 0; i + 2 < n; i++) {
                if (said.get(i).equals(said.get(n - 2)) && said.get(i + 1).equals(said.get(n - 1))) banned.add(said.get(i + 2));
            }
        }
        int best = EOS;
        float top = -Float.MAX_VALUE;
        for (int i = 0; i < size; i++) {
            float v = logits.get(from + i);
            if (v > top && !banned.contains(i)) {
                top = v;
                best = i;
            }
        }
        return best;
    }

    /** "label<loc><loc><loc><loc>..." to boxes {x1, y1, x2, y2} in a width x height picture. */
    static List<int[]> boxes(String answer, int width, int height) {
        List<Integer> n = new ArrayList<>();
        Matcher m = LOC.matcher(answer);
        while (m.find()) n.add(Integer.parseInt(m.group(1)));
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i + 3 < n.size(); i += 4) {
            out.add(new int[]{(int) ((n.get(i) + 0.5f) * width / 1000), (int) ((n.get(i + 1) + 0.5f) * height / 1000),
                    (int) ((n.get(i + 2) + 0.5f) * width / 1000), (int) ((n.get(i + 3) + 0.5f) * height / 1000)});
        }
        return out;
    }
}
