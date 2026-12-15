#include "llama.h"
#include <jni.h>
#include <algorithm>
#include <stdexcept>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

// The Kotlin owner serializes calls on one worker and closes the handle in finally.
namespace {
struct Writer {
    std::unique_ptr<llama_model, decltype(&llama_model_free)> model{nullptr, llama_model_free};
    std::unique_ptr<llama_context, decltype(&llama_free)> ctx{nullptr, llama_free};
    const llama_vocab *vocab = nullptr;
};
void fail(JNIEnv *env, const char *why) {
    if (!env->ExceptionCheck()) env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), why);
}
std::vector<llama_token> tokenize(JNIEnv *env, Writer &w, jbyteArray input) {
    const auto n = env->GetArrayLength(input);
    if (n <= 0 || n > 131072) throw std::runtime_error("Invalid text size");
    std::string text(n, '\0');
    env->GetByteArrayRegion(input, 0, n, reinterpret_cast<jbyte *>(text.data()));
    std::vector<llama_token> tokens(n + 8);
    int size = llama_tokenize(w.vocab, text.data(), n, tokens.data(), tokens.size(), false, true);
    if (size <= 0) throw std::runtime_error("Tokenization failed");
    tokens.resize(size);
    return tokens;
}
} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_pro_slide_LocalWriter_open(JNIEnv *env, jobject, jstring path) {
    try {
        static std::once_flag init;
        std::call_once(init, [] {
            llama_log_set([](ggml_log_level, const char *, void *) {}, nullptr);
            llama_backend_init();
        });
        auto w = std::make_unique<Writer>();
        auto mp = llama_model_default_params();
        mp.n_gpu_layers = 0;
        mp.load_mode = LLAMA_LOAD_MODE_MMAP;
        const char *name = env->GetStringUTFChars(path, nullptr);
        if (!name) return 0;
        w->model.reset(llama_model_load_from_file(name, mp));
        env->ReleaseStringUTFChars(path, name);
        if (!w->model) { fail(env, "Cannot load local model"); return 0; }
        w->vocab = llama_model_get_vocab(w->model.get());
        auto cp = llama_context_default_params();
        cp.n_ctx = 2048;
        cp.n_batch = 128;
        cp.n_ubatch = 128;
        cp.n_threads = 2;
        cp.n_threads_batch = 3;
        cp.no_perf = true;
        w->ctx.reset(llama_init_from_model(w->model.get(), cp));
        if (!w->ctx) { fail(env, "Not enough memory for AI"); return 0; }
        return reinterpret_cast<jlong>(w.release());
    } catch (...) { fail(env, "Local model unavailable"); return 0; }
}

extern "C" JNIEXPORT jint JNICALL
Java_pro_slide_LocalWriter_count(JNIEnv *env, jobject, jlong handle, jbyteArray input) {
    try { return tokenize(env, *reinterpret_cast<Writer *>(handle), input).size(); }
    catch (...) { fail(env, "Text cannot be tokenized"); return -1; }
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_pro_slide_LocalWriter_generate(JNIEnv *env, jobject owner, jlong handle, jbyteArray input) {
    try {
        auto &w = *reinterpret_cast<Writer *>(handle);
        auto tokens = tokenize(env, w, input);
        if (tokens.size() > 1728) { fail(env, "Text is too long"); return nullptr; }
        jmethodID keep = env->GetMethodID(env->GetObjectClass(owner), "canContinue", "()Z");
        if (!keep) return nullptr;
        auto allowed = [&]{ return env->CallBooleanMethod(owner, keep) && !env->ExceptionCheck(); };
        auto ctx = w.ctx.get();
        llama_memory_clear(llama_get_memory(ctx), true);
        std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler(
            llama_sampler_chain_init(llama_sampler_chain_default_params()),llama_sampler_free);
        llama_sampler_chain_add(sampler.get(), llama_sampler_init_penalties(llama_vocab_n_tokens(w.vocab), 64, 1.07f, 0, 0));
        llama_sampler_chain_add(sampler.get(), llama_sampler_init_greedy());
        for (size_t pos = 0; pos < tokens.size(); pos += 128) {
            if (!allowed()) return nullptr;
            int len = std::min<size_t>(128, tokens.size() - pos);
            if (llama_decode(ctx, llama_batch_get_one(tokens.data() + pos, len)) != 0) {
                fail(env, "Model could not process the sources"); return nullptr;
            }
        }
        std::string out;
        for (int i = 0; i < 288; ++i) {
            if (!allowed()) return nullptr;
            llama_token token = llama_sampler_sample(sampler.get(), ctx, -1);
            if (llama_vocab_is_eog(w.vocab, token)) break;
            char piece[1024];
            int len = llama_token_to_piece(w.vocab, token, piece, sizeof(piece), 0, false);
            if (len < 0) { fail(env, "Invalid token"); return nullptr; }
            out.append(piece, len);
            if (llama_decode(ctx, llama_batch_get_one(&token, 1)) != 0) {
                fail(env, "Generation failed"); return nullptr;
            }
        }
        auto bytes = env->NewByteArray(out.size());
        if (bytes) env->SetByteArrayRegion(bytes,0,out.size(),reinterpret_cast<const jbyte *>(out.data()));
        return bytes;
    } catch (...) { fail(env,"Local generation failed"); return nullptr; }
}

extern "C" JNIEXPORT void JNICALL
Java_pro_slide_LocalWriter_release(JNIEnv *, jobject, jlong handle) {
    delete reinterpret_cast<Writer *>(handle);
}
