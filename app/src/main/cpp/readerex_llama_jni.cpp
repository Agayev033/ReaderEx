#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <string>
#include <vector>

#include "llama.h"

#define LOG_TAG "ReaderEXLlama"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

std::string jstringToStd(JNIEnv* env, jstring jstr) {
  if (!jstr) return "";
  const char* chars = env->GetStringUTFChars(jstr, nullptr);
  if (!chars) return "";
  std::string out(chars);
  env->ReleaseStringUTFChars(jstr, chars);
  return out;
}

jstring stdToJstring(JNIEnv* env, const std::string& str) {
  return env->NewStringUTF(str.c_str());
}

}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_data_ai_NativeLlamaBridge_nativeCompletePrompt(
    JNIEnv* env,
    jclass /*clazz*/,
    jstring jModelPath,
    jstring jSystemPrompt,
    jstring jUserPrompt,
    jint jMaxTokens,
    jint jContextLength) {
  const std::string modelPath = jstringToStd(env, jModelPath);
  const std::string systemPrompt = jstringToStd(env, jSystemPrompt);
  const std::string userPrompt = jstringToStd(env, jUserPrompt);
  const int maxTokens = std::clamp(static_cast<int>(jMaxTokens), 32, 1024);
  const int ctxSize = std::clamp(static_cast<int>(jContextLength), 512, 8192);

  if (modelPath.empty()) {
    return stdToJstring(env, "");
  }

  llama_backend_init();

  llama_model_params mparams = llama_model_default_params();
  mparams.n_gpu_layers = 0;  // Safe default; Vulkan layer offload can be tuned per device tier.

  llama_model* model = llama_model_load_from_file(modelPath.c_str(), mparams);
  if (!model) {
    LOGE("Failed to load GGUF model: %s", modelPath.c_str());
    llama_backend_free();
    return stdToJstring(env, "");
  }

  const llama_vocab* vocab = llama_model_get_vocab(model);

  llama_context_params cparams = llama_context_default_params();
  cparams.n_ctx = static_cast<uint32_t>(ctxSize);
  cparams.n_batch = 256;
  cparams.n_threads = 4;
  cparams.n_threads_batch = 4;

  llama_context* ctx = llama_init_from_model(model, cparams);
  if (!ctx) {
    LOGE("Failed to initialize llama context");
    llama_model_free(model);
    llama_backend_free();
    return stdToJstring(env, "");
  }

  std::string prompt;
  if (!systemPrompt.empty()) {
    prompt.append(systemPrompt);
    prompt.append("\n\n");
  }
  prompt.append("User: ");
  prompt.append(userPrompt);
  prompt.append("\nAssistant: ");

  const int nPromptEstimate = -llama_tokenize(
      vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()), nullptr, 0, true, true);
  if (nPromptEstimate <= 0 || nPromptEstimate >= ctxSize - 16) {
    LOGE("Prompt token length out of bounds: %d", nPromptEstimate);
    llama_free(ctx);
    llama_model_free(model);
    llama_backend_free();
    return stdToJstring(env, "");
  }

  std::vector<llama_token> tokens(static_cast<size_t>(nPromptEstimate));
  const int nTokens = llama_tokenize(
      vocab,
      prompt.c_str(),
      static_cast<int32_t>(prompt.size()),
      tokens.data(),
      static_cast<int32_t>(tokens.size()),
      true,
      true);
  if (nTokens < 0) {
    llama_free(ctx);
    llama_model_free(model);
    llama_backend_free();
    return stdToJstring(env, "");
  }
  tokens.resize(static_cast<size_t>(nTokens));

  llama_sampler_chain_params sparams = llama_sampler_chain_default_params();
  llama_sampler* smpl = llama_sampler_chain_init(sparams);
  llama_sampler_chain_add(smpl, llama_sampler_init_temp(0.6f));
  llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.9f, 1));
  llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

  llama_batch batch = llama_batch_get_one(tokens.data(), static_cast<int32_t>(tokens.size()));
  if (llama_decode(ctx, batch) != 0) {
    LOGE("Initial prompt decode failed");
    llama_sampler_free(smpl);
    llama_free(ctx);
    llama_model_free(model);
    llama_backend_free();
    return stdToJstring(env, "");
  }

  std::string output;
  output.reserve(static_cast<size_t>(maxTokens) * 6);
  char buf[256];

  for (int i = 0; i < maxTokens; ++i) {
    llama_token next = llama_sampler_sample(smpl, ctx, -1);
    if (llama_vocab_is_eog(vocab, next)) break;

    int n = llama_token_to_piece(vocab, next, buf, sizeof(buf), 0, true);
    if (n > 0) {
      output.append(buf, static_cast<size_t>(n));
    }

    batch = llama_batch_get_one(&next, 1);
    if (llama_decode(ctx, batch) != 0) break;
  }

  llama_sampler_free(smpl);
  llama_free(ctx);
  llama_model_free(model);
  llama_backend_free();

  return stdToJstring(env, output);
}
