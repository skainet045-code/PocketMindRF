#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <atomic>
#include <cstdint>
#include <mutex>
#include <cmath>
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
std::atomic<bool> g_cancel_requested{false};
llama_model *g_model = nullptr;
llama_context *g_context = nullptr;
llama_sampler *g_sampler = nullptr;
bool g_backend_initialized = false;
bool g_embedding_mode = false;

void release_model() {
    if (g_sampler) { llama_sampler_free(g_sampler); g_sampler = nullptr; }
    if (g_context) { llama_free(g_context); g_context = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    g_embedding_mode = false;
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

bool next_codepoint(const std::string &bytes, size_t &offset, uint32_t &codepoint) {
    if (offset >= bytes.size()) return false;
    const auto first = static_cast<uint8_t>(bytes[offset]);
    size_t length = 0;
    if (first <= 0x7f) { length = 1; codepoint = first; }
    else if (first >= 0xc2 && first <= 0xdf) { length = 2; codepoint = first & 0x1f; }
    else if (first >= 0xe0 && first <= 0xef) { length = 3; codepoint = first & 0x0f; }
    else if (first >= 0xf0 && first <= 0xf4) { length = 4; codepoint = first & 0x07; }
    else { ++offset; codepoint = 0xfffd; return true; }
    if (bytes.size() - offset < length) return false;
    for (size_t i = 1; i < length; ++i) {
        const auto next = static_cast<uint8_t>(bytes[offset + i]);
        if ((next & 0xc0) != 0x80) { ++offset; codepoint = 0xfffd; return true; }
        codepoint = (codepoint << 6) | (next & 0x3f);
    }
    const bool invalid = (length == 3 && first == 0xe0 && static_cast<uint8_t>(bytes[offset + 1]) < 0xa0)
            || (length == 3 && first == 0xed && static_cast<uint8_t>(bytes[offset + 1]) >= 0xa0)
            || (length == 4 && first == 0xf0 && static_cast<uint8_t>(bytes[offset + 1]) < 0x90)
            || (length == 4 && first == 0xf4 && static_cast<uint8_t>(bytes[offset + 1]) >= 0x90);
    if (invalid) { ++offset; codepoint = 0xfffd; return true; }
    offset += length;
    return true;
}

bool emit_utf16(JNIEnv *env, jobject callback, jmethodID method, const std::vector<jchar> &units) {
    if (units.empty()) return true;
    jstring text = env->NewString(units.data(), static_cast<jsize>(units.size()));
    if (!text) return false;
    env->CallVoidMethod(callback, method, text);
    env->DeleteLocalRef(text);
    return !env->ExceptionCheck();
}


jstring fail(JNIEnv *env, const char *message) { return to_java(env, message); }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_pocketmind_jarvis_llm_LlamaBridge_nativeLoadModel(
        JNIEnv *env, jobject, jstring model_path, jint context_size, jint threads, jboolean embedding_mode) {
    std::lock_guard<std::mutex> lock(g_mutex);
    release_model();
    const std::string path = from_java(env, model_path);
    if (path.empty()) return fail(env, "GGUF path is empty.");
    if (!g_backend_initialized) { llama_backend_init(); g_backend_initialized = true; }

    llama_model_params model_params = llama_model_default_params();
    model_params.load_mode = LLAMA_LOAD_MODE_MMAP;
    g_model = llama_model_load_from_file(path.c_str(), model_params);
    if (!g_model) return fail(env, "Could not load GGUF model. Check file and available RAM.");

    g_embedding_mode = embedding_mode == JNI_TRUE;
    if (g_embedding_mode && !llama_model_has_encoder(g_model)) {
        release_model();
        return fail(env, "Embedding model must provide an encoder architecture.");
    }
    llama_context_params params = llama_context_default_params();
    params.n_ctx = static_cast<uint32_t>(std::clamp(context_size, 512, CONTEXT_TOKENS));
    params.n_batch = MAX_BATCH_TOKENS;
    params.n_ubatch = MAX_BATCH_TOKENS;
    params.n_threads = std::clamp(threads, 1, 4);
    params.n_threads_batch = params.n_threads;
    params.embeddings = g_embedding_mode;
    if (g_embedding_mode) {
        params.pooling_type = LLAMA_POOLING_TYPE_MEAN;
        params.attention_type = LLAMA_ATTENTION_TYPE_NON_CAUSAL;
    }
    g_context = llama_init_from_model(g_model, params);
    if (!g_context) {
        release_model();
        return fail(env, "Could not allocate llama context. Close other apps or reduce context.");
    }
    if (!g_embedding_mode) {
        g_sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
        if (!g_sampler) {
            release_model();
            return fail(env, "Could not create sampler.");
        }
        llama_sampler_chain_add(g_sampler, llama_sampler_init_penalties(
                llama_vocab_n_tokens(llama_model_get_vocab(g_model)), 64, 1.1f, 0.0f, 0.0f));
        llama_sampler_chain_add(g_sampler, llama_sampler_init_temp(0.7f));
        llama_sampler_chain_add(g_sampler, llama_sampler_init_dist(0));
    }
    __android_log_print(ANDROID_LOG_INFO, TAG, "Model loaded: mmap, ctx=%u, threads=%d",
                        params.n_ctx, params.n_threads);
    return nullptr;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_pocketmind_jarvis_llm_LlamaBridge_nativeGenerate(
        JNIEnv *env, jobject, jstring java_prompt, jint max_tokens, jobject callback) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_model || !g_context || !g_sampler || g_embedding_mode) return fail(env, "Load a chat GGUF model first.");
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
        if (g_cancel_requested.load(std::memory_order_relaxed)) return nullptr;
        const int32_t chunk = std::min(MAX_BATCH_TOKENS, count - offset);
        llama_batch batch = llama_batch_get_one(tokens.data() + offset, chunk);
        if (llama_decode(g_context, batch) != 0)
            return fail(env, "llama_decode failed while processing prompt.");
    }

    const int32_t limit = std::clamp(max_tokens, 1, MAX_GENERATION_TOKENS);
    char piece[1024];
    std::string pending_utf8;
    for (int32_t i = 0; i < limit; ++i) {
        if (g_cancel_requested.load(std::memory_order_relaxed)) return nullptr;
        const llama_token token = llama_sampler_sample(g_sampler, g_context, -1);
        llama_sampler_accept(g_sampler, token);
        if (llama_vocab_is_eog(vocab, token)) break;
        const int32_t size = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, false);
        if (size > 0) {
            pending_utf8.append(piece, static_cast<size_t>(size));
            size_t offset = 0;
            std::vector<jchar> utf16;
            while (offset < pending_utf8.size()) {
                uint32_t codepoint = 0;
                if (!next_codepoint(pending_utf8, offset, codepoint)) break;
                if (codepoint <= 0xffff) {
                    utf16.push_back(static_cast<jchar>(codepoint));
                } else {
                    codepoint -= 0x10000;
                    utf16.push_back(static_cast<jchar>(0xd800 + (codepoint >> 10)));
                    utf16.push_back(static_cast<jchar>(0xdc00 + (codepoint & 0x3ff)));
                }
            }
            if (!emit_utf16(env, callback, on_token, utf16))
                return fail(env, "Token callback raised an exception.");
            pending_utf8.erase(0, offset);
        }
        llama_batch next = llama_batch_get_one(const_cast<llama_token *>(&token), 1);
        if (llama_decode(g_context, next) != 0) break;
    }
    if (!pending_utf8.empty()) {
        const std::vector<jchar> replacement_character{static_cast<jchar>(0xfffd)};
        if (!emit_utf16(env, callback, on_token, replacement_character))
            return fail(env, "Token callback raised an exception.");
    }
    return nullptr;
}


extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_pocketmind_jarvis_llm_LlamaBridge_nativeEmbed(
        JNIEnv *env, jobject, jstring java_text) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_model || !g_context || !g_embedding_mode)
        return nullptr;
    const std::string text = from_java(env, java_text);
    if (text.empty() || text.size() > 8192) return nullptr;

    const llama_vocab *vocab = llama_model_get_vocab(g_model);
    std::vector<llama_token> tokens(std::max<size_t>(64, text.size() + 8));
    int32_t count = llama_tokenize(vocab, text.c_str(), static_cast<int32_t>(text.size()),
                                   tokens.data(), static_cast<int32_t>(tokens.size()), true, false);
    if (count < 0) {
        const int32_t required = -count;
        if (required <= 0 || required > 8192) return nullptr;
        tokens.resize(static_cast<size_t>(required));
        count = llama_tokenize(vocab, text.c_str(), static_cast<int32_t>(text.size()),
                               tokens.data(), static_cast<int32_t>(tokens.size()), true, false);
    }
    if (count <= 0) return nullptr;
    // E5's trained input window is 512 tokens; reserve room for special tokens.
    count = std::min(count, 510);
    tokens.resize(static_cast<size_t>(count));
    // Encoder-only models use llama_encode and do not maintain a decoder KV cache.
    llama_batch batch = llama_batch_get_one(tokens.data(), count);
    if (llama_encode(g_context, batch) != 0) return nullptr;

    const float *embedding = llama_get_embeddings_seq(g_context, 0);
    const int32_t dimensions = llama_model_n_embd_out(g_model);
    if (!embedding || dimensions <= 0 || dimensions > 4096) return nullptr;
    double norm = 0.0;
    for (int32_t i = 0; i < dimensions; ++i) norm += static_cast<double>(embedding[i]) * embedding[i];
    if (norm <= 0.0) return nullptr;
    const float inverse_norm = static_cast<float>(1.0 / std::sqrt(norm));
    jfloatArray output = env->NewFloatArray(dimensions);
    if (!output) return nullptr;
    std::vector<jfloat> normalized(static_cast<size_t>(dimensions));
    for (int32_t i = 0; i < dimensions; ++i) normalized[static_cast<size_t>(i)] = embedding[i] * inverse_norm;
    env->SetFloatArrayRegion(output, 0, dimensions, normalized.data());
    return output;
}

extern "C" JNIEXPORT void JNICALL
Java_com_pocketmind_jarvis_llm_LlamaBridge_nativeBeginGeneration(JNIEnv *, jobject) {
    g_cancel_requested.store(false, std::memory_order_relaxed);
}

extern "C" JNIEXPORT void JNICALL
Java_com_pocketmind_jarvis_llm_LlamaBridge_nativeCancel(JNIEnv *, jobject) {
    g_cancel_requested.store(true, std::memory_order_relaxed);
}

extern "C" JNIEXPORT void JNICALL
Java_com_pocketmind_jarvis_llm_LlamaBridge_nativeClose(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    release_model();
}
