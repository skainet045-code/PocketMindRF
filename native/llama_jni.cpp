#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <cstdint>
#include <mutex>
#include <string>
#include <vector>
#include "llama.h"

namespace {
constexpr const char *TAG = "PocketMindLLM";
constexpr int32_t CONTEXT_TOKENS = 4096;
constexpr int32_t MAX_PROMPT_TOKENS = 3584;
constexpr int32_t MAX_BATCH_TOKENS = 512;
constexpr int32_t MAX_GENERATION_TOKENS = 512;
std::mutex g_mutex;
llama_model *g_model = nullptr;
llama_context *g_context = nullptr;
llama_sampler *g_sampler = nullptr;
bool g_backend_initialized = false;

void release_model() {
    if (g_sampler) { llama_sampler_free(g_sampler); g_sampler = nullptr; }
    if (g_context) { llama_free(g_context); g_context = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
}
std::string from_java(JNIEnv *env, jstring value) {
    if (!value) return {};
    const char *chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}
jstring to_java(JNIEnv *env, const std::string &value) { return env->NewStringUTF(value.c_str()); }
jstring fail(JNIEnv *env, const char *message) { return to_java(env, message); }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_pocketmind_jarvis_llm_LlamaBridge_nativeLoadModel(
        JNIEnv *env, jobject, jstring model_path, jint context_size, jint threads) {
    std::lock_guard<std::mutex> lock(g_mutex);
    release_model();
    const std::string path = from_java(env, model_path);
    if (path.empty()) return fail(env, "GGUF path is empty.");
    if (!g_backend_initialized) { llama_backend_init(); g_backend_initialized = true; }

    llama_model_params model_params = llama_model_default_params();
    model_params.load_mode = LLAMA_LOAD_MODE_MMAP;
    g_model = llama_model_load_from_file(path.c_str(), model_params);
    if (!g_model) return fail(env, "Could not load GGUF model. Check file and available RAM.");

    llama_context_params params = llama_context_default_params();
    params.n_ctx = static_cast<uint32_t>(std::clamp(context_size, 512, CONTEXT_TOKENS));
    params.n_batch = MAX_BATCH_TOKENS;
    params.n_ubatch = MAX_BATCH_TOKENS;
    params.n_threads = std::clamp(threads, 1, 4);
    params.n_threads_batch = params.n_threads;
    g_context = llama_init_from_model(g_model, params);
    if (!g_context) {
        release_model();
        return fail(env, "Could not allocate llama context. Close other apps or reduce context.");
    }
    g_sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (!g_sampler) {
        release_model();
        return fail(env, "Could not create sampler.");
    }
    llama_sampler_chain_add(g_sampler, llama_sampler_init_greedy());
    __android_log_print(ANDROID_LOG_INFO, TAG, "Model loaded: mmap, ctx=%u, threads=%d",
                        params.n_ctx, params.n_threads);
    return nullptr;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_pocketmind_jarvis_llm_LlamaBridge_nativeGenerate(
        JNIEnv *env, jobject, jstring java_prompt, jint max_tokens, jobject callback) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_model || !g_context || !g_sampler) return fail(env, "Load a GGUF model first.");
    const std::string prompt = from_java(env, java_prompt);
    if (prompt.empty()) return fail(env, "Prompt is empty.");
    if (prompt.size() > 65536) return fail(env, "Prompt is too large.");

    jclass callback_class = env->GetObjectClass(callback);
    if (!callback_class) return fail(env, "Token callback class unavailable.");
    jmethodID on_token = env->GetMethodID(callback_class, "onToken", "(Ljava/lang/String;)V");
    env->DeleteLocalRef(callback_class);
    if (!on_token) return fail(env, "Token callback method unavailable.");

    const llama_vocab *vocab = llama_model_get_vocab(g_model);
    std::vector<llama_token> tokens(std::max<size_t>(64, prompt.size() + 8));
    int32_t count = llama_tokenize(vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
                                   tokens.data(), static_cast<int32_t>(tokens.size()), true, false);
    if (count < 0) {
        const int32_t required = -count;
        if (required <= 0 || required > MAX_PROMPT_TOKENS)
            return fail(env, "Prompt exceeds the 3584-token input budget.");
        tokens.resize(static_cast<size_t>(required));
        count = llama_tokenize(vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
                               tokens.data(), static_cast<int32_t>(tokens.size()), true, false);
    }
    if (count <= 0 || count > MAX_PROMPT_TOKENS)
        return fail(env, "Prompt exceeds the 3584-token input budget.");
    tokens.resize(static_cast<size_t>(count));
    llama_memory_clear(llama_get_memory(g_context), true);
    llama_sampler_reset(g_sampler);

    for (int32_t offset = 0; offset < count; offset += MAX_BATCH_TOKENS) {
        const int32_t chunk = std::min(MAX_BATCH_TOKENS, count - offset);
        llama_batch batch = llama_batch_get_one(tokens.data() + offset, chunk);
        if (llama_decode(g_context, batch) != 0)
            return fail(env, "llama_decode failed while processing prompt.");
    }

    const int32_t limit = std::clamp(max_tokens, 1, MAX_GENERATION_TOKENS);
    char piece[1024];
    for (int32_t i = 0; i < limit; ++i) {
        const llama_token token = llama_sampler_sample(g_sampler, g_context, -1);
        llama_sampler_accept(g_sampler, token);
        if (llama_vocab_is_eog(vocab, token)) break;
        const int32_t size = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, false);
        if (size > 0) {
            const std::string value(piece, static_cast<size_t>(size));
            jstring token_text = to_java(env, value);
            if (!token_text) return fail(env, "Could not allocate token text.");
            env->CallVoidMethod(callback, on_token, token_text);
            env->DeleteLocalRef(token_text);
            if (env->ExceptionCheck()) return fail(env, "Token callback raised an exception.");
        }
        llama_batch next = llama_batch_get_one(const_cast<llama_token *>(&token), 1);
        if (llama_decode(g_context, next) != 0) break;
    }
    return nullptr;
}

extern "C" JNIEXPORT void JNICALL
Java_com_pocketmind_jarvis_llm_LlamaBridge_nativeClose(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    release_model();
}
