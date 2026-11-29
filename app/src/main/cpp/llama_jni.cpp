// Puente JNI mínimo entre Kotlin y llama.cpp para la prueba de rendimiento.
// - Carga un modelo GGUF en CPU.
// - Ejecuta un prompt con la plantilla de chat del modelo.
// - Guarda el estado tras el system prompt y lo restaura en cada llamada.
// - Restringe la salida con una gramática GBNF (JSON válido siempre).
// - Devuelve métricas de tiempo en un JSON.

#include <jni.h>
#include <llama.h>

#include <chrono>
#include <cmath>
#include <cstdio>
#include <string>
#include <vector>

#ifdef __ANDROID__
#include <android/log.h>
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "llama-jni", __VA_ARGS__)
#else
#define LOGI(...) do { fprintf(stderr, __VA_ARGS__); fprintf(stderr, "\n"); } while (0)
#endif

#pragma GCC diagnostic ignored "-Wdeprecated-declarations"

namespace {

struct Engine {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    // Checkpoint del estado tras procesar el prefijo (system prompt). Funciona también con
    // modelos híbridos/recurrentes (Qwen3.5), que no permiten recortar la caché a mitad de camino.
    std::vector<llama_token> prefix_tokens;
    std::vector<uint8_t> prefix_state;
};

using Clock = std::chrono::steady_clock;

double ms_since(Clock::time_point t0) {
    return std::chrono::duration<double, std::milli>(Clock::now() - t0).count();
}

std::string jstr(JNIEnv * env, jstring s) {
    if (!s) return {};
    const char * c = env->GetStringUTFChars(s, nullptr);
    std::string out(c);
    env->ReleaseStringUTFChars(s, c);
    return out;
}

jstring to_jstring(JNIEnv * env, const std::string & s) {
    // NewStringUTF espera "modified UTF-8"; para texto normal en español alcanza,
    // pero lo pasamos por un byte[] + String(bytes, UTF_8) para ser robustos con emojis.
    jbyteArray bytes = env->NewByteArray((jsize) s.size());
    env->SetByteArrayRegion(bytes, 0, (jsize) s.size(), (const jbyte *) s.data());
    jclass str_cls = env->FindClass("java/lang/String");
    jmethodID ctor = env->GetMethodID(str_cls, "<init>", "([BLjava/lang/String;)V");
    jstring enc = env->NewStringUTF("UTF-8");
    auto out = (jstring) env->NewObject(str_cls, ctor, bytes, enc);
    env->DeleteLocalRef(bytes);
    env->DeleteLocalRef(enc);
    env->DeleteLocalRef(str_cls);
    return out;
}

std::string json_escape(const std::string & s) {
    std::string o;
    o.reserve(s.size() + 8);
    for (unsigned char c : s) {
        switch (c) {
            case '"': o += "\\\""; break;
            case '\\': o += "\\\\"; break;
            case '\n': o += "\\n"; break;
            case '\r': o += "\\r"; break;
            case '\t': o += "\\t"; break;
            default:
                if (c < 0x20) {
                    char buf[8];
                    snprintf(buf, sizeof(buf), "\\u%04x", c);
                    o += buf;
                } else {
                    o += (char) c;
                }
        }
    }
    return o;
}

std::vector<llama_token> tokenize(const llama_vocab * vocab, const std::string & text, bool add_special) {
    int n = -llama_tokenize(vocab, text.c_str(), (int32_t) text.size(), nullptr, 0, add_special, true);
    std::vector<llama_token> toks(n);
    int got = llama_tokenize(vocab, text.c_str(), (int32_t) text.size(), toks.data(), n, add_special, true);
    toks.resize(got > 0 ? got : 0);
    return toks;
}

std::string piece(const llama_vocab * vocab, llama_token t) {
    char buf[256];
    int n = llama_token_to_piece(vocab, t, buf, sizeof(buf), 0, false);
    if (n < 0) {
        std::string big(-n, '\0');
        llama_token_to_piece(vocab, t, big.data(), (int32_t) big.size(), 0, false);
        return big;
    }
    return std::string(buf, n);
}

std::string apply_template(const llama_model * model, const std::string & system, const std::string & user) {
    const char * tmpl = llama_model_chat_template(model, nullptr);
    llama_chat_message msgs[2] = {{"system", system.c_str()}, {"user", user.c_str()}};
    std::vector<char> buf(2 * (system.size() + user.size()) + 512);
    int n = llama_chat_apply_template(tmpl, msgs, 2, true, buf.data(), (int32_t) buf.size());
    if (n > (int) buf.size()) {
        buf.resize(n + 1);
        n = llama_chat_apply_template(tmpl, msgs, 2, true, buf.data(), (int32_t) buf.size());
    }
    if (n < 0) {
        // Plantilla desconocida: ChatML genérico.
        return "<|im_start|>system\n" + system + "<|im_end|>\n<|im_start|>user\n" + user +
               "<|im_end|>\n<|im_start|>assistant\n";
    }
    return std::string(buf.data(), n);
}

// Decodifica tokens en lotes de n_batch. Devuelve false si falla.
bool decode_tokens(Engine * e, llama_token * toks, int n) {
    const int n_batch = (int) llama_n_batch(e->ctx);
    for (int i = 0; i < n; i += n_batch) {
        int chunk = std::min(n_batch, n - i);
        llama_batch b = llama_batch_get_one(toks + i, chunk);
        if (llama_decode(e->ctx, b) != 0) return false;
    }
    return true;
}

// Muestreo greedy con gramática, optimizado: primero prueba el token más probable
// contra la gramática y solo si no es válido aplica la gramática al vocabulario entero.
llama_token sample_greedy_grammar(Engine * e, llama_sampler * grammar, std::vector<llama_token_data> & cand,
                                  double & t_grammar_ms) {
    const int n_vocab = llama_vocab_n_tokens(e->vocab);
    const float * logits = llama_get_logits_ith(e->ctx, -1);

    int best = 0;
    for (int i = 1; i < n_vocab; i++) if (logits[i] > logits[best]) best = i;
    if (!grammar) return best;

    auto t0 = Clock::now();
    llama_token_data single = {best, logits[best], 0.0f};
    llama_token_data_array one = {&single, 1, -1, false};
    llama_sampler_apply(grammar, &one);
    if (!std::isinf(single.logit)) {
        t_grammar_ms += ms_since(t0);
        return best;
    }

    cand.resize(n_vocab);
    for (int i = 0; i < n_vocab; i++) cand[i] = {i, logits[i], 0.0f};
    llama_token_data_array all = {cand.data(), cand.size(), -1, false};
    llama_sampler_apply(grammar, &all);
    int b = -1;
    for (size_t i = 0; i < all.size; i++) {
        if (std::isinf(all.data[i].logit)) continue;
        if (b < 0 || all.data[i].logit > all.data[b].logit) b = (int) i;
    }
    t_grammar_ms += ms_since(t0);
    return b < 0 ? best : all.data[b].id;
}

void quiet_log(ggml_log_level level, const char * text, void *) {
    if (level >= GGML_LOG_LEVEL_WARN) LOGI("%s", text);
}

}  // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_ar_lorenzo_agenda_spike_LlamaBridge_nativeInit(JNIEnv *, jobject) {
    llama_log_set(quiet_log, nullptr);
    llama_backend_init();
}

JNIEXPORT jlong JNICALL
Java_ar_lorenzo_agenda_spike_LlamaBridge_nativeLoad(JNIEnv * env, jobject, jstring jpath, jint n_threads, jint n_ctx) {
    std::string path = jstr(env, jpath);
    auto mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    llama_model * model = llama_model_load_from_file(path.c_str(), mp);
    if (!model) return 0;

    auto cp = llama_context_default_params();
    cp.n_ctx = (uint32_t) n_ctx;
    cp.n_batch = 512;
    cp.n_ubatch = 512;
    cp.n_threads = n_threads;
    cp.n_threads_batch = n_threads;
    llama_context * ctx = llama_init_from_model(model, cp);
    if (!ctx) {
        llama_model_free(model);
        return 0;
    }
    auto * e = new Engine();
    e->model = model;
    e->ctx = ctx;
    e->vocab = llama_model_get_vocab(model);
    return (jlong) e;
}

JNIEXPORT jstring JNICALL
Java_ar_lorenzo_agenda_spike_LlamaBridge_nativeModelInfo(JNIEnv * env, jobject, jlong handle) {
    auto * e = (Engine *) handle;
    char desc[256] = {0};
    llama_model_desc(e->model, desc, sizeof(desc));
    const char * tmpl = llama_model_chat_template(e->model, nullptr);
    std::string info = std::string(desc) + " | " + std::to_string(llama_model_size(e->model) / (1024 * 1024)) +
                       " MB | vocab " + std::to_string(llama_vocab_n_tokens(e->vocab)) +
                       " | plantilla " + (tmpl ? "propia" : "ninguna (ChatML)");
    return to_jstring(env, info);
}

JNIEXPORT void JNICALL
Java_ar_lorenzo_agenda_spike_LlamaBridge_nativeSetThreads(JNIEnv *, jobject, jlong handle, jint n_threads) {
    auto * e = (Engine *) handle;
    llama_set_n_threads(e->ctx, n_threads, n_threads);
}

JNIEXPORT void JNICALL
Java_ar_lorenzo_agenda_spike_LlamaBridge_nativeClearCache(JNIEnv *, jobject, jlong handle) {
    auto * e = (Engine *) handle;
    llama_memory_clear(llama_get_memory(e->ctx), true);
    e->prefix_tokens.clear();
    e->prefix_state.clear();
}

// Ejecuta system + user y devuelve un JSON con la salida y las métricas.
JNIEXPORT jstring JNICALL
Java_ar_lorenzo_agenda_spike_LlamaBridge_nativeRun(JNIEnv * env, jobject, jlong handle, jstring jsystem,
                                                    jstring juser, jstring jgrammar, jint max_tokens) {
    auto * e = (Engine *) handle;
    const auto t_start = Clock::now();
    llama_memory_t mem = llama_get_memory(e->ctx);

    // Se arma la plantilla con un marcador en lugar del mensaje para separar el prefijo fijo
    // (system + inicio del turno del usuario) del resto, que cambia en cada llamada.
    static const std::string MARK = "@@MSG_USUARIO@@";
    const std::string tmpl = apply_template(e->model, jstr(env, jsystem), MARK);
    const size_t pos = tmpl.find(MARK);
    std::string prefix_str = pos == std::string::npos ? "" : tmpl.substr(0, pos);
    std::string rest_str = pos == std::string::npos ? apply_template(e->model, jstr(env, jsystem), jstr(env, juser))
                                                    : jstr(env, juser) + tmpl.substr(pos + MARK.size());

    std::vector<llama_token> prefix = tokenize(e->vocab, prefix_str, true);
    std::vector<llama_token> rest = tokenize(e->vocab, rest_str, prefix.empty());
    const int n_prompt = (int) (prefix.size() + rest.size());
    if (n_prompt + max_tokens >= (int) llama_n_ctx(e->ctx)) {
        return to_jstring(env, "{\"error\":\"prompt demasiado largo para el contexto\"}");
    }

    const auto t_prompt0 = Clock::now();
    llama_memory_clear(mem, true);
    int n_reused = 0;
    double t_restore_ms = 0;
    bool restored = false;
    if (!prefix.empty() && prefix == e->prefix_tokens && !e->prefix_state.empty()) {
        auto t0 = Clock::now();
        size_t n = llama_state_seq_set_data(e->ctx, e->prefix_state.data(), e->prefix_state.size(), 0);
        t_restore_ms = ms_since(t0);
        if (n > 0) {
            restored = true;
            n_reused = (int) prefix.size();
        } else {
            llama_memory_clear(mem, true);
        }
    }
    if (!restored && !prefix.empty()) {
        if (!decode_tokens(e, prefix.data(), (int) prefix.size())) {
            llama_memory_clear(mem, true);
            return to_jstring(env, "{\"error\":\"falló llama_decode del prefijo\"}");
        }
        e->prefix_tokens = prefix;
        e->prefix_state.resize(llama_state_seq_get_size(e->ctx, 0));
        size_t n = llama_state_seq_get_data(e->ctx, e->prefix_state.data(), e->prefix_state.size(), 0);
        e->prefix_state.resize(n);
    }
    const int n_eval = n_prompt - n_reused;
    if (!decode_tokens(e, rest.data(), (int) rest.size())) {
        llama_memory_clear(mem, true);
        return to_jstring(env, "{\"error\":\"falló llama_decode del prompt\"}");
    }
    const double t_prompt_ms = ms_since(t_prompt0);

    const std::string gstr = jstr(env, jgrammar);
    llama_sampler * grammar = nullptr;
    if (!gstr.empty()) {
        grammar = llama_sampler_init_grammar(e->vocab, gstr.c_str(), "root");
        if (!grammar) return to_jstring(env, "{\"error\":\"gramática inválida\"}");
    }

    std::string out;
    std::vector<llama_token_data> cand;
    double t_grammar_ms = 0;
    double t_first_token_ms = -1;
    int n_gen = 0;
    const auto t_gen0 = Clock::now();
    for (; n_gen < max_tokens; n_gen++) {
        llama_token t = sample_greedy_grammar(e, grammar, cand, t_grammar_ms);
        if (llama_vocab_is_eog(e->vocab, t)) break;
        if (grammar) llama_sampler_accept(grammar, t);
        out += piece(e->vocab, t);
        if (t_first_token_ms < 0) t_first_token_ms = ms_since(t_start);
        if (!decode_tokens(e, &t, 1)) break;
    }
    const double t_gen_ms = ms_since(t_gen0);
    if (grammar) llama_sampler_free(grammar);

    char metrics[640];
    snprintf(metrics, sizeof(metrics),
             "\"n_prompt\":%d,\"n_reused\":%d,\"n_eval\":%d,\"t_prompt_ms\":%.1f,\"t_restore_ms\":%.1f,"
             "\"state_kb\":%d,\"n_gen\":%d,\"t_gen_ms\":%.1f,\"t_grammar_ms\":%.1f,\"t_first_ms\":%.1f,"
             "\"t_total_ms\":%.1f",
             n_prompt, n_reused, n_eval, t_prompt_ms, t_restore_ms, (int) (e->prefix_state.size() / 1024), n_gen,
             t_gen_ms, t_grammar_ms, t_first_token_ms, ms_since(t_start));
    std::string res = "{\"output\":\"" + json_escape(out) + "\"," + metrics + "}";
    return to_jstring(env, res);
}

// Guarda en disco el checkpoint del prefijo: [magic][n_tokens][tokens][n_bytes][estado].
JNIEXPORT jboolean JNICALL
Java_ar_lorenzo_agenda_spike_LlamaBridge_nativeSavePrefix(JNIEnv * env, jobject, jlong handle, jstring jpath) {
    auto * e = (Engine *) handle;
    if (e->prefix_tokens.empty() || e->prefix_state.empty()) return JNI_FALSE;
    FILE * f = fopen(jstr(env, jpath).c_str(), "wb");
    if (!f) return JNI_FALSE;
    const uint32_t magic = 0x41474E44;  // "AGND"
    const uint64_t nt = e->prefix_tokens.size(), nb = e->prefix_state.size();
    bool ok = fwrite(&magic, sizeof(magic), 1, f) == 1 && fwrite(&nt, sizeof(nt), 1, f) == 1 &&
              fwrite(e->prefix_tokens.data(), sizeof(llama_token), nt, f) == nt &&
              fwrite(&nb, sizeof(nb), 1, f) == 1 && fwrite(e->prefix_state.data(), 1, nb, f) == nb;
    fclose(f);
    return ok ? JNI_TRUE : JNI_FALSE;
}

// Carga el checkpoint. Si no corresponde al prompt actual o al modelo, nativeRun lo detecta y reprocesa.
JNIEXPORT jboolean JNICALL
Java_ar_lorenzo_agenda_spike_LlamaBridge_nativeLoadPrefix(JNIEnv * env, jobject, jlong handle, jstring jpath) {
    auto * e = (Engine *) handle;
    FILE * f = fopen(jstr(env, jpath).c_str(), "rb");
    if (!f) return JNI_FALSE;
    uint32_t magic = 0;
    uint64_t nt = 0, nb = 0;
    bool ok = fread(&magic, sizeof(magic), 1, f) == 1 && magic == 0x41474E44 && fread(&nt, sizeof(nt), 1, f) == 1 &&
              nt > 0 && nt < 100000;
    std::vector<llama_token> toks;
    std::vector<uint8_t> state;
    if (ok) {
        toks.resize(nt);
        ok = fread(toks.data(), sizeof(llama_token), nt, f) == nt && fread(&nb, sizeof(nb), 1, f) == 1 && nb > 0 &&
             nb < (1ull << 31);
    }
    if (ok) {
        state.resize(nb);
        ok = fread(state.data(), 1, nb, f) == nb;
    }
    fclose(f);
    if (!ok) return JNI_FALSE;
    e->prefix_tokens = std::move(toks);
    e->prefix_state = std::move(state);
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_ar_lorenzo_agenda_spike_LlamaBridge_nativeFree(JNIEnv *, jobject, jlong handle) {
    auto * e = (Engine *) handle;
    if (!e) return;
    llama_free(e->ctx);
    llama_model_free(e->model);
    delete e;
}

}  // extern "C"
