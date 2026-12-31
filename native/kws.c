// Buddy's wake word ("Hey Buddy"): sherpa-onnx's keyword spotter over the microphone, all on the phone.
// Started by app.buddy.assistant.WakeWord as its own process; the sherpa-onnx libraries lie beside the model.
// Build: native/build.sh → libbuddykws.so (a program)
//   usage: libbuddykws.so <model dir> <threshold> <sherpa-onnx version it was built against>
//   in:  16-bit little-endian mono PCM at 16 kHz, without end; the end of stdin ends it
//   out: "READY" once, then "WAKE" each time the phrase is heard; "ERROR <why>" and exit 1 when it can't go on
#include <dlfcn.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include "c-api.h"

#define SYM(name) typeof(&name) p_##name = (typeof(&name)) dlsym(h, #name); \
    if (!p_##name) { printf("ERROR sherpa-onnx has no %s\n", #name); return 1; }

#define CHUNK 1600 /* 100 ms */

int main(int argc, char **argv) {
    setvbuf(stdout, NULL, _IOLBF, 0);
    if (argc < 4) { printf("ERROR usage: kws <model dir> <threshold> <sherpa-onnx version>\n"); return 2; }
    // by their full paths, ONNX Runtime first: not every linker (an ARM translator's) looks in LD_LIBRARY_PATH
    char so[4096];
    snprintf(so, sizeof so, "%s/libonnxruntime.so", argv[1]);
    if (!dlopen(so, RTLD_NOW | RTLD_GLOBAL)) { printf("ERROR %s\n", dlerror()); return 1; }
    snprintf(so, sizeof so, "%s/libsherpa-onnx-c-api.so", argv[1]);
    void *h = dlopen(so, RTLD_NOW);
    if (!h) { printf("ERROR %s\n", dlerror()); return 1; }
    // the version first: the structs below must be the ones this program was built with, or it may crash
    SYM(SherpaOnnxGetVersionStr)
    const char *version = p_SherpaOnnxGetVersionStr();
    if (!version || strcmp(version, argv[3]) != 0) {
        printf("ERROR sherpa-onnx %s is not %s\n", version ? version : "(unknown)", argv[3]);
        return 1;
    }
    SYM(SherpaOnnxCreateKeywordSpotter) SYM(SherpaOnnxCreateKeywordStream) SYM(SherpaOnnxOnlineStreamAcceptWaveform)
    SYM(SherpaOnnxIsKeywordStreamReady) SYM(SherpaOnnxDecodeKeywordStream) SYM(SherpaOnnxResetKeywordStream)
    SYM(SherpaOnnxGetKeywordResult) SYM(SherpaOnnxDestroyKeywordResult)
    char enc[4096], dec[4096], join[4096], tok[4096], words[4096];
    snprintf(enc, sizeof enc, "%s/encoder.int8.onnx", argv[1]);
    snprintf(dec, sizeof dec, "%s/decoder.int8.onnx", argv[1]);
    snprintf(join, sizeof join, "%s/joiner.int8.onnx", argv[1]);
    snprintf(tok, sizeof tok, "%s/tokens.txt", argv[1]);
    snprintf(words, sizeof words, "%s/keywords.txt", argv[1]);
    SherpaOnnxKeywordSpotterConfig c;
    memset(&c, 0, sizeof c);
    c.feat_config.sample_rate = 16000;
    c.feat_config.feature_dim = 80;
    c.model_config.transducer.encoder = enc;
    c.model_config.transducer.decoder = dec;
    c.model_config.transducer.joiner = join;
    c.model_config.tokens = tok;
    c.model_config.num_threads = 1;
    c.model_config.provider = "cpu";
    c.max_active_paths = 8; // (4 missed "Buddy" said the Spanish way far more often)
    c.num_trailing_blanks = 1;
    c.keywords_score = 2.0f;
    c.keywords_threshold = (float) atof(argv[2]);
    c.keywords_file = words;
    const SherpaOnnxKeywordSpotter *k = p_SherpaOnnxCreateKeywordSpotter(&c);
    const SherpaOnnxOnlineStream *s = k ? p_SherpaOnnxCreateKeywordStream(k) : NULL;
    if (!s) { printf("ERROR the model didn't load\n"); return 1; }
    printf("READY\n");
    int16_t pcm[CHUNK];
    float f[CHUNK];
    while (fread(pcm, sizeof pcm[0], CHUNK, stdin) == CHUNK) {
        for (int i = 0; i < CHUNK; i++) f[i] = pcm[i] / 32768.0f;
        p_SherpaOnnxOnlineStreamAcceptWaveform(s, 16000, f, CHUNK);
        while (p_SherpaOnnxIsKeywordStreamReady(k, s)) {
            p_SherpaOnnxDecodeKeywordStream(k, s);
            const SherpaOnnxKeywordResult *r = p_SherpaOnnxGetKeywordResult(k, s);
            if (r && r->keyword && r->keyword[0]) {
                printf("WAKE\n");
                p_SherpaOnnxResetKeywordStream(k, s);
            }
            if (r) p_SherpaOnnxDestroyKeywordResult(r);
        }
    }
    return 0;
}
