#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <atomic>
#include <cstdint>
#include <cstring>
#include <limits>
#include <mutex>
#include <memory>
#include <cmath>
#include <string>
#include <vector>
#include "llama.h"

namespace {
constexpr const char *TAG = "PocketMindLLM";
constexpr int32_t CONTEXT_TOKENS = 8192;
constexpr int32_t MAX_PROMPT_TOKENS = 7168;
int32_t g_batch_tokens = 256;
constexpr int32_t MAX_GENERATION_TOKENS = 512;
std::mutex g_mutex;
std::atomic<uint64_t> g_generation_id{0};
std::atomic<uint64_t> g_cancelled_generation{0};
inline bool generation_cancelled(jlong id) {
    return static_cast<uint64_t>(id) != g_generation_id.load(std::memory_order_relaxed) ||
           static_cast<uint64_t>(id) == g_cancelled_generation.load(std::memory_order_relaxed);
}
llama_model *g_model = nullptr;
llama_context *g_context = nullptr;
llama_sampler *g_sampler = nullptr;
bool g_backend_initialized = false;
bool g_embedding_mode = false;
std::vector<llama_token> g_cached_prompt_tokens;

void release_model() {
    if (g_sampler) { llama_sampler_free(g_sampler); g_sampler = nullptr; }
    if (g_context) { llama_free(g_context); g_context = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    g_embedding_mode = false;
    g_cached_prompt_tokens.clear();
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

// JNI calls originate from the Java-created inference worker, so this JNIEnv
// is already attached. Send complete UTF-8 code-point sequences as byte arrays;
// Java's modified UTF-8 rules are never involved.
bool emit_utf8(JNIEnv *env, jobject callback, jmethodID method, const std::string &bytes) {
    if (bytes.empty()) return true;
    if (bytes.size() > static_cast<size_t>(std::numeric_limits<jsize>::max())) return false;
    jbyteArray data = env->NewByteArray(static_cast<jsize>(bytes.size()));
    if (!data) return false;
    env->SetByteArrayRegion(data, 0, static_cast<jsize>(bytes.size()),
                            reinterpret_cast<const jbyte *>(bytes.data()));
    if (!env->ExceptionCheck()) env->CallVoidMethod(callback, method, data);
    env->DeleteLocalRef(data);
    return !env->ExceptionCheck();
}

size_t complete_utf8_prefix(const std::string &bytes) {
    size_t offset = 0;
    while (offset < bytes.size()) {
        const uint8_t lead = static_cast<uint8_t>(bytes[offset]);
        const size_t length = lead <= 0x7f ? 1 :
            (lead >= 0xc2 && lead <= 0xdf ? 2 :
            (lead >= 0xe0 && lead <= 0xef ? 3 :
            (lead >= 0xf0 && lead <= 0xf4 ? 4 : 1)));
        if (bytes.size() - offset < length) break;
        bool valid = true;
        for (size_t i = 1; i < length; ++i) {
            if ((static_cast<uint8_t>(bytes[offset + i]) & 0xc0) != 0x80) {
                valid = false;
                break;
            }
        }
        if (valid && length == 3) {
            const uint8_t second = static_cast<uint8_t>(bytes[offset + 1]);
            valid = !(lead == 0xe0 && second < 0xa0) && !(lead == 0xed && second >= 0xa0);
        }
        if (valid && length == 4) {
            const uint8_t second = static_cast<uint8_t>(bytes[offset + 1]);
            valid = !(lead == 0xf0 && second < 0x90) && !(lead == 0xf4 && second >= 0x90);
        }
        // Invalid bytes are passed through as a complete one-byte sequence;
        // Kotlin's UTF-8 decoder replaces malformed input safely.
        offset += valid ? length : 1;
    }
    return offset;
}


jstring fail(JNIEnv *env, const char *message) { return to_java(env, message); }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_pocketmind_jarvis_llm_LlamaBridge_nativeLoadModel(
        JNIEnv *env, jobject, jstring model_path, jint context_size, jint threads, jint batch_threads, jint batch_tokens, jint ubatch_tokens, jboolean embedding_mode) {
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
    params.n_batch = static_cast<uint32_t>(std::clamp(batch_tokens, 64, 1024));
    g_batch_tokens = static_cast<int32_t>(params.n_batch);
    params.n_ubatch = static_cast<uint32_t>(std::clamp(ubatch_tokens, 64, static_cast<int32_t>(std::min<uint32_t>(512, params.n_batch))));
    params.n_threads = std::clamp(threads, 1, 16);
    params.n_threads_batch = std::clamp(batch_threads, 1, 16);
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

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_pocketmind_jarvis_llm_LlamaBridge_nativeChatTemplate(JNIEnv *env, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_model) return nullptr;
    const char *value = llama_model_chat_template(g_model, nullptr);
    if (!value || value[0] == '\\0') return nullptr;
    const size_t length = std::strlen(value);
    if (length > static_cast<size_t>(std::numeric_limits<jsize>::max())) return nullptr;
    jbyteArray result = env->NewByteArray(static_cast<jsize>(length));
    if (!result) return nullptr;
    env->SetByteArrayRegion(result, 0, static_cast<jsize>(length),
                            reinterpret_cast<const jbyte *>(value));
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        env->DeleteLocalRef(result);
        return nullptr;
    }
    return result;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_pocketmind_jarvis_llm_LlamaBridge_nativeGenerate(
        JNIEnv *env, jobject, jstring java_prompt, jint max_tokens, jlong generation_id, jobject callback) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (generation_cancelled(generation_id)) return nullptr;
    if (!g_model || !g_context || !g_sampler || g_embedding_mode) return fail(env, "Load a chat GGUF model first.");
    const std::string prompt = from_java(env, java_prompt);
    if (prompt.empty()) return fail(env, "Prompt is empty.");
    if (prompt.size() > 65536) return fail(env, "Prompt is too large.");

    jclass callback_class = env->GetObjectClass(callback);
    if (!callback_class) return fail(env, "Token callback class unavailable.");
    jmethodID on_token = env->GetMethodID(callback_class, "onToken", "([B)V");
    env->DeleteLocalRef(callback_class);
    if (!on_token) return fail(env, "Token callback method unavailable.");

    const llama_vocab *vocab = llama_model_get_vocab(g_model);
    std::vector<llama_token> tokens(std::max<size_t>(64, prompt.size() + 8));
    const int32_t prompt_limit = std::min(MAX_PROMPT_TOKENS, static_cast<int32_t>(llama_n_ctx(g_context)) - 1);
    int32_t count = llama_tokenize(vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
                                   tokens.data(), static_cast<int32_t>(tokens.size()), true, false);
    if (count < 0) {
        const int32_t required = -count;
        if (required <= 0 || required > prompt_limit)
            return fail(env, "Prompt exceeds the model context input budget.");
        tokens.resize(static_cast<size_t>(required));
        count = llama_tokenize(vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
                               tokens.data(), static_cast<int32_t>(tokens.size()), true, false);
    }
    if (count <= 0 || count > prompt_limit)
        return fail(env, "Prompt exceeds the model context input budget.");
    tokens.resize(static_cast<size_t>(count));
    // Reuse the longest unchanged prompt prefix (normally the system prompt).
    // Re-decode the final shared token so the logits are refreshed after KV truncation.
    llama_memory_t memory = llama_get_memory(g_context);
    size_t common_prefix = 0;
    const size_t comparable = std::min(tokens.size(), g_cached_prompt_tokens.size());
    while (common_prefix < comparable && tokens[common_prefix] == g_cached_prompt_tokens[common_prefix]) {
        ++common_prefix;
    }
    size_t reuse_prefix = common_prefix > 0 ? common_prefix - 1 : 0;
    if (reuse_prefix == 0 || g_cached_prompt_tokens.empty()) {
        llama_memory_clear(memory, true);
        reuse_prefix = 0;
    } else if (!llama_memory_seq_rm(memory, 0, static_cast<llama_pos>(reuse_prefix), -1)) {
        // If the backend cannot truncate a partial sequence safely, fall back to a clean prefill.
        llama_memory_clear(memory, true);
        reuse_prefix = 0;
    }
    llama_sampler_reset(g_sampler);

    std::unique_ptr<llama_batch_ext, decltype(&llama_batch_ext_free)> batch(
            llama_batch_ext_init(g_context), llama_batch_ext_free);
    if (!batch) {
        llama_memory_clear(memory, true);
        g_cached_prompt_tokens.clear();
        return fail(env, "Не удалось выделить llama batch.");
    }

    llama_pos position = static_cast<llama_pos>(reuse_prefix);
    for (int32_t offset = static_cast<int32_t>(reuse_prefix); offset < count; offset += g_batch_tokens) {
        if (generation_cancelled(generation_id)) {
            llama_memory_clear(memory, true);
            g_cached_prompt_tokens.clear();
            return nullptr;
        }
        llama_batch_ext_clear(batch.get());
        const int32_t chunk = std::min(g_batch_tokens, count - offset);
        for (int32_t i = 0; i < chunk; ++i) {
            const int32_t index = llama_batch_ext_add_token(batch.get(), 0, tokens[offset + i]);
            if (index < 0) {
                llama_memory_clear(memory, true);
                g_cached_prompt_tokens.clear();
                return fail(env, "Не удалось добавить токен промпта в batch.");
            }
            const llama_pos token_position = position++;
            if (!llama_batch_ext_set_pos(batch.get(), index, &token_position) ||
                !llama_batch_ext_set_output_logits(batch.get(), index, offset + i == count - 1)) {
                llama_memory_clear(memory, true);
                g_cached_prompt_tokens.clear();
                return fail(env, "Не удалось настроить позицию/logits токена промпта.");
            }
        }
        const int32_t decode_result = llama_process(
                g_context, LLAMA_PROCESS_TYPE_DECODE, batch.get());
        if (decode_result != 0) {
            __android_log_print(ANDROID_LOG_ERROR, TAG, "Prompt prefill failed: %d", decode_result);
            llama_memory_clear(memory, true);
            g_cached_prompt_tokens.clear();
            return fail(env, decode_result == 1
                    ? "Недостаточно места в KV-кэше для промпта. Уменьшите историю чата."
                    : "llama_process завершился ошибкой при обработке промпта.");
        }
    }
    g_cached_prompt_tokens = tokens;

    const int32_t available_tokens = static_cast<int32_t>(llama_n_ctx(g_context)) - count;
    if (available_tokens <= 0) {
        llama_memory_clear(memory, true);
        g_cached_prompt_tokens.clear();
        return fail(env, "Prompt fills the entire model context; shorten the chat history.");
    }
    const int32_t limit = std::clamp(max_tokens, 1, std::min(MAX_GENERATION_TOKENS, available_tokens));
    char piece[1024];
    std::string pending_utf8;
    for (int32_t i = 0; i < limit; ++i) {
        if (generation_cancelled(generation_id)) break;
        const llama_token token = llama_sampler_sample(g_sampler, g_context, -1);
        llama_sampler_accept(g_sampler, token);
        // Qwen's <|im_end|> and <|endoftext|> map to EOT/EOS. The vocabulary
        // EOG predicate also covers model-specific end-of-generation tokens.
        if (llama_vocab_is_eog(vocab, token) ||
            token == llama_vocab_eot(vocab) || token == llama_vocab_eos(vocab)) break;

        const int32_t size = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, false);
        if (size < 0) {
            return fail(env, "Не удалось преобразовать сгенерированный токен в UTF-8.");
        }
        if (size > 0) {
            pending_utf8.append(piece, static_cast<size_t>(size));
            const size_t complete = complete_utf8_prefix(pending_utf8);
            if (complete > 0) {
                if (!emit_utf8(env, callback, on_token, pending_utf8.substr(0, complete))) {
                    if (env->ExceptionCheck()) env->ExceptionClear();
                    return fail(env, "Ошибка JNI при передаче UTF-8 токена в Kotlin.");
                }
                pending_utf8.erase(0, complete);
            }
        }

        llama_batch_ext_clear(batch.get());
        const int32_t index = llama_batch_ext_add_token(batch.get(), 0, token);
        if (index < 0) return fail(env, "Не удалось добавить токен ответа в batch.");
        const llama_pos token_position = position++;
        if (!llama_batch_ext_set_pos(batch.get(), index, &token_position) ||
            !llama_batch_ext_set_output_logits(batch.get(), index, true)) {
            return fail(env, "Не удалось настроить batch следующего токена.");
        }
        const int32_t decode_result = llama_process(
                g_context, LLAMA_PROCESS_TYPE_DECODE, batch.get());
        if (decode_result != 0) {
            __android_log_print(ANDROID_LOG_ERROR, TAG, "Token decode failed at %d: %d", i, decode_result);
            llama_memory_clear(memory, true);
            g_cached_prompt_tokens.clear();
            return fail(env, "llama_process завершился ошибкой во время генерации токена.");
        }
    }
    if (!pending_utf8.empty() && !emit_utf8(env, callback, on_token, pending_utf8)) {
        if (env->ExceptionCheck()) env->ExceptionClear();
        return fail(env, "Ошибка JNI при передаче последнего UTF-8 фрагмента.");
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
    // Encoder-only models use the current extended batch API as well.
    std::unique_ptr<llama_batch_ext, decltype(&llama_batch_ext_free)> batch(
            llama_batch_ext_init(g_context), llama_batch_ext_free);
    if (!batch) return nullptr;
    for (int32_t i = 0; i < count; ++i) {
        const int32_t index = llama_batch_ext_add_token(batch.get(), 0, tokens[static_cast<size_t>(i)]);
        if (index < 0) return nullptr;
        const llama_pos position = i;
        if (!llama_batch_ext_set_pos(batch.get(), index, &position) ||
            !llama_batch_ext_set_output_embd(batch.get(), index, true)) return nullptr;
    }
    if (llama_process(g_context, LLAMA_PROCESS_TYPE_ENCODE, batch.get()) != 0) return nullptr;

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

extern "C" JNIEXPORT jlong JNICALL
Java_com_pocketmind_jarvis_llm_LlamaBridge_nativeBeginGeneration(JNIEnv *, jobject) {
    return static_cast<jlong>(g_generation_id.fetch_add(1, std::memory_order_relaxed) + 1);
}

extern "C" JNIEXPORT void JNICALL
Java_com_pocketmind_jarvis_llm_LlamaBridge_nativeCancel(JNIEnv *, jobject, jlong generation_id) {
    g_cancelled_generation.store(static_cast<uint64_t>(generation_id), std::memory_order_relaxed);
}

extern "C" JNIEXPORT void JNICALL
Java_com_pocketmind_jarvis_llm_LlamaBridge_nativeClose(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    release_model();
}
