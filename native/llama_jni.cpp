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
constexpr int32_t MAX_PROMPT_TOKENS = 512;
constexpr int32_t MAX_GENERATION_TOKENS = 512;

std::mutex g_mutex;
llama_model *g_model = nullptr;
llama_context *g_context = nullptr;
llama_sampler *g_sampler = nullptr;
bool g_backend_initialized = false;

void release_model() {
    if (g_sampler) {
        llama_sampler_free(g_sampler);
        g_sampler = nullptr;
    }
    if (g_context) {
        llama_free(g_context);
        g_context = nullptr;
    }
    if (g_model) {
        llama_model_free(g_model);
        g_model = nullptr;
    }
}

std::string from_java(JNIEnv *env, jstring value) {
    if (!value) return {};
    const char *chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

jstring to_java(JNIEnv *env, const std::string &value) {
    return env->NewStringUTF(value.c_str());
}
} // namespace

extern "C"
JNIEXPORT jstring JNICALL
Java_com_pocketmind_jarvis_llm_LlamaNative_nativeLoadModel(
        JNIEnv *env, jobject, jstring model_path, jint context_size, jint threads) {
    std::lock_guard<std::mutex> lock(g_mutex);
    release_model();

    const std::string path = from_java(env, model_path);
    if (path.empty()) return to_java(env, "Путь к GGUF-модели пуст.");

    if (!g_backend_initialized) {
        llama_backend_init();
        g_backend_initialized = true;
    }

    llama_model_params model_params = llama_model_default_params();
    g_model = llama_model_load_from_file(path.c_str(), model_params);
    if (!g_model) {
        return to_java(env, "Не удалось загрузить GGUF. Проверьте файл и свободную память.");
    }

    llama_context_params context_params = llama_context_default_params();
    context_params.n_ctx = static_cast<uint32_t>(std::clamp(context_size, 512, 4096));
    context_params.n_batch = 512;
    context_params.n_ubatch = 512;
    context_params.n_threads = std::clamp(threads, 2, 4);
    context_params.n_threads_batch = context_params.n_threads;

    g_context = llama_init_from_model(g_model, context_params);
    if (!g_context) {
        release_model();
        return to_java(env, "Не удалось создать контекст модели. Уменьшите размер контекста.");
    }

    g_sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    if (!g_sampler) {
        release_model();
        return to_java(env, "Не удалось создать sampler.");
    }
    llama_sampler_chain_add(g_sampler, llama_sampler_init_greedy());

    __android_log_print(ANDROID_LOG_INFO, TAG, "GGUF model loaded");
    return nullptr;
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_pocketmind_jarvis_llm_LlamaNative_nativeGenerate(
        JNIEnv *env, jobject, jstring java_prompt, jint max_tokens) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_model || !g_context || !g_sampler) {
        return to_java(env, "Сначала загрузите локальную GGUF-модель.");
    }

    const std::string prompt = from_java(env, java_prompt);
    if (prompt.empty()) return to_java(env, "Введите текст запроса.");
    if (prompt.size() > 32768) return to_java(env, "Запрос слишком длинный.");

    const llama_vocab *vocab = llama_model_get_vocab(g_model);
    std::vector<llama_token> tokens(std::max<size_t>(64, prompt.size() + 8));
    int32_t token_count = llama_tokenize(
        vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
        tokens.data(), static_cast<int32_t>(tokens.size()), true, false
    );
    if (token_count < 0) {
        const int32_t required = -token_count;
        if (required <= 0 || required > MAX_PROMPT_TOKENS) {
            return to_java(env, "Запрос превышает лимит токенов.");
        }
        tokens.resize(static_cast<size_t>(required));
        token_count = llama_tokenize(
            vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
            tokens.data(), static_cast<int32_t>(tokens.size()), true, false
        );
    }
    if (token_count <= 0 || token_count > MAX_PROMPT_TOKENS) {
        return to_java(env, "Запрос слишком длинный для текущего прототипа.");
    }
    tokens.resize(static_cast<size_t>(token_count));

    llama_memory_clear(llama_get_memory(g_context), true);
    llama_sampler_reset(g_sampler);

    llama_batch batch = llama_batch_get_one(tokens.data(), token_count);
    if (llama_decode(g_context, batch) != 0) {
        return to_java(env, "Ошибка обработки входного текста моделью.");
    }

    const int32_t output_limit = std::clamp(max_tokens, 1, MAX_GENERATION_TOKENS);
    std::string output;
    output.reserve(static_cast<size_t>(output_limit) * 4);
    char piece[512];

    for (int32_t i = 0; i < output_limit; ++i) {
        const llama_token token = llama_sampler_sample(g_sampler, g_context, -1);
        llama_sampler_accept(g_sampler, token);
        if (llama_vocab_is_eog(vocab, token)) break;

        const int32_t piece_size = llama_token_to_piece(
            vocab, token, piece, static_cast<int32_t>(sizeof(piece)), 0, false
        );
        if (piece_size > 0) output.append(piece, static_cast<size_t>(piece_size));

        llama_batch next = llama_batch_get_one(const_cast<llama_token *>(&token), 1);
        if (llama_decode(g_context, next) != 0) break;
    }

    return to_java(env, output);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_pocketmind_jarvis_llm_LlamaNative_nativeClose(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    release_model();
}
