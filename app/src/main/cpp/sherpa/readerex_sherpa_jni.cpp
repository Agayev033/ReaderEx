#include <jni.h>
#include <android/log.h>
#include <dirent.h>
#include <sys/stat.h>

#include <algorithm>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#include "sherpa-onnx/c-api/c-api.h"

#define LOG_TAG "ReaderEXSherpa"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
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

bool pathExists(const std::string& p) {
  struct stat st{};
  return stat(p.c_str(), &st) == 0;
}

bool isDir(const std::string& p) {
  struct stat st{};
  return stat(p.c_str(), &st) == 0 && S_ISDIR(st.st_mode);
}

std::vector<std::string> listFiles(const std::string& dir) {
  std::vector<std::string> files;
  DIR* d = opendir(dir.c_str());
  if (!d) return files;
  struct dirent* ent = nullptr;
  while ((ent = readdir(d)) != nullptr) {
    std::string name(ent->d_name);
    if (name == "." || name == "..") continue;
    files.push_back(dir + "/" + name);
  }
  closedir(d);
  std::sort(files.begin(), files.end());
  return files;
}

std::string findFirstMatching(
    const std::vector<std::string>& files,
    const std::string& needle,
    const std::string& suffix) {
  for (const auto& f : files) {
    const size_t slash = f.find_last_of('/');
    const std::string base = slash == std::string::npos ? f : f.substr(slash + 1);
    const bool hasSuffix = suffix.empty() ||
        (base.size() >= suffix.size() &&
         base.compare(base.size() - suffix.size(), suffix.size(), suffix) == 0);
    if (hasSuffix && (needle.empty() || base.find(needle) != std::string::npos)) {
      return f;
    }
  }
  return "";
}

std::mutex gTtsMutex;
const SherpaOnnxOfflineTts* gTts = nullptr;
std::string gTtsModelDir;

std::mutex gAsrMutex;
const SherpaOnnxOfflineRecognizer* gAsr = nullptr;
std::string gAsrModelDir;

const SherpaOnnxOfflineTts* getOrCreateTts(const std::string& modelDir) {
  if (gTts && gTtsModelDir == modelDir) return gTts;
  if (gTts) {
    SherpaOnnxDestroyOfflineTts(gTts);
    gTts = nullptr;
    gTtsModelDir.clear();
  }
  if (!isDir(modelDir)) return nullptr;

  const auto files = listFiles(modelDir);
  const std::string onnxPath = findFirstMatching(files, "model", ".onnx").empty()
      ? findFirstMatching(files, "", ".onnx")
      : findFirstMatching(files, "model", ".onnx");
  const std::string tokensPath = findFirstMatching(files, "tokens", ".txt");
  if (onnxPath.empty() || tokensPath.empty()) {
    LOGE("Missing .onnx or tokens.txt in TTS dir: %s", modelDir.c_str());
    return nullptr;
  }

  const std::string voicesPath = findFirstMatching(files, "voices", ".bin");
  const std::string lexiconPath = findFirstMatching(files, "lexicon", ".txt");
  const std::string dataDirPath = modelDir + "/espeak-ng-data";
  const bool hasDataDir = isDir(dataDirPath);

  SherpaOnnxOfflineTtsConfig config{};
  std::memset(&config, 0, sizeof(config));
  config.model.num_threads = 2;
  config.model.debug = 0;
  config.model.provider = "cpu";
  config.max_num_sentences = 1;

  if (!voicesPath.empty()) {
    config.model.kokoro.model = onnxPath.c_str();
    config.model.kokoro.voices = voicesPath.c_str();
    config.model.kokoro.tokens = tokensPath.c_str();
    config.model.kokoro.data_dir = hasDataDir ? dataDirPath.c_str() : "";
    config.model.kokoro.lexicon = lexiconPath.empty() ? "" : lexiconPath.c_str();
  } else {
    config.model.vits.model = onnxPath.c_str();
    config.model.vits.tokens = tokensPath.c_str();
    config.model.vits.data_dir = hasDataDir ? dataDirPath.c_str() : "";
    config.model.vits.lexicon = lexiconPath.empty() ? "" : lexiconPath.c_str();
  }

  const SherpaOnnxOfflineTts* tts = SherpaOnnxCreateOfflineTts(&config);
  if (!tts) {
    LOGE("SherpaOnnxCreateOfflineTts failed for %s", modelDir.c_str());
    return nullptr;
  }
  gTts = tts;
  gTtsModelDir = modelDir;
  LOGI("Initialized sherpa-onnx TTS from %s", modelDir.c_str());
  return gTts;
}

const SherpaOnnxOfflineRecognizer* getOrCreateAsr(
    const std::string& modelDir,
    const std::string& languageHint) {
  if (gAsr && gAsrModelDir == modelDir) return gAsr;
  if (gAsr) {
    SherpaOnnxDestroyOfflineRecognizer(gAsr);
    gAsr = nullptr;
    gAsrModelDir.clear();
  }
  if (!isDir(modelDir)) return nullptr;

  const auto files = listFiles(modelDir);
  const std::string tokensPath = findFirstMatching(files, "tokens", ".txt");
  const std::string encoderPath = findFirstMatching(files, "encoder", ".onnx");
  const std::string decoderPath = findFirstMatching(files, "decoder", ".onnx");
  const std::string joinerPath = findFirstMatching(files, "joiner", ".onnx");

  if (tokensPath.empty() || encoderPath.empty() || decoderPath.empty()) {
    LOGE("Missing encoder/decoder/tokens in ASR dir: %s", modelDir.c_str());
    return nullptr;
  }

  SherpaOnnxOfflineRecognizerConfig config{};
  std::memset(&config, 0, sizeof(config));
  config.feat_config.sample_rate = 16000;
  config.feat_config.feature_dim = 80;
  config.model_config.tokens = tokensPath.c_str();
  config.model_config.num_threads = 2;
  config.model_config.debug = 0;
  config.model_config.provider = "cpu";
  config.decoding_method = "greedy_search";

  if (!joinerPath.empty()) {
    // Parakeet / Zipformer Transducer
    config.model_config.transducer.encoder = encoderPath.c_str();
    config.model_config.transducer.decoder = decoderPath.c_str();
    config.model_config.transducer.joiner = joinerPath.c_str();
    config.model_config.model_type = "nemo_transducer";
  } else {
    // Whisper ONNX
    config.model_config.whisper.encoder = encoderPath.c_str();
    config.model_config.whisper.decoder = decoderPath.c_str();
    config.model_config.whisper.language = languageHint.empty() ? "" : languageHint.c_str();
    config.model_config.whisper.task = "transcribe";
  }

  const SherpaOnnxOfflineRecognizer* rec = SherpaOnnxCreateOfflineRecognizer(&config);
  if (!rec) {
    LOGE("SherpaOnnxCreateOfflineRecognizer failed for %s", modelDir.c_str());
    return nullptr;
  }
  gAsr = rec;
  gAsrModelDir = modelDir;
  LOGI("Initialized sherpa-onnx ASR from %s", modelDir.c_str());
  return gAsr;
}

}  // namespace

extern "C" JNIEXPORT jboolean JNICALL
Java_com_example_data_audio_NativeSherpaBridge_nativeSynthesizeToWav(
    JNIEnv* env,
    jclass /*clazz*/,
    jstring jModelDir,
    jstring jText,
    jstring jOutWavPath,
    jint speakerId,
    jfloat speed) {
  const std::string modelDir = jstringToStd(env, jModelDir);
  const std::string text = jstringToStd(env, jText);
  const std::string outWav = jstringToStd(env, jOutWavPath);
  if (modelDir.empty() || text.empty() || outWav.empty()) return JNI_FALSE;

  std::lock_guard<std::mutex> lock(gTtsMutex);
  const SherpaOnnxOfflineTts* tts = getOrCreateTts(modelDir);
  if (!tts) return JNI_FALSE;

  const float clampedSpeed = std::clamp(static_cast<float>(speed), 0.5f, 2.0f);
  const SherpaOnnxGeneratedAudio* audio =
      SherpaOnnxOfflineTtsGenerate(tts, text.c_str(), static_cast<int32_t>(speakerId), clampedSpeed);
  if (!audio || audio->n <= 0 || !audio->samples) {
    if (audio) SherpaOnnxDestroyOfflineTtsGeneratedAudio(audio);
    return JNI_FALSE;
  }

  const int32_t ok = SherpaOnnxWriteWave(audio->samples, audio->n, audio->sample_rate, outWav.c_str());
  SherpaOnnxDestroyOfflineTtsGeneratedAudio(audio);
  return (ok == 1 && pathExists(outWav)) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_data_audio_NativeSherpaBridge_nativeTranscribeWav(
    JNIEnv* env,
    jclass /*clazz*/,
    jstring jModelDir,
    jstring jWavPath,
    jstring jLanguageHint) {
  const std::string modelDir = jstringToStd(env, jModelDir);
  const std::string wavPath = jstringToStd(env, jWavPath);
  const std::string langHint = jstringToStd(env, jLanguageHint);
  if (modelDir.empty() || wavPath.empty() || !pathExists(wavPath)) return nullptr;

  std::lock_guard<std::mutex> lock(gAsrMutex);
  const SherpaOnnxOfflineRecognizer* rec = getOrCreateAsr(modelDir, langHint);
  if (!rec) return nullptr;

  const SherpaOnnxWave* wave = SherpaOnnxReadWave(wavPath.c_str());
  if (!wave || !wave->samples || wave->num_samples <= 0) {
    if (wave) SherpaOnnxFreeWave(wave);
    LOGE("SherpaOnnxReadWave failed for %s", wavPath.c_str());
    return nullptr;
  }

  const SherpaOnnxOfflineStream* stream = SherpaOnnxCreateOfflineStream(rec);
  if (!stream) {
    SherpaOnnxFreeWave(wave);
    return nullptr;
  }

  SherpaOnnxAcceptWaveformOffline(stream, wave->sample_rate, wave->samples, wave->num_samples);
  SherpaOnnxDecodeOfflineStream(rec, stream);
  const SherpaOnnxOfflineRecognizerResult* result = SherpaOnnxGetOfflineStreamResult(stream);

  jstring jOut = nullptr;
  if (result && result->text) {
    jOut = env->NewStringUTF(result->text);
  }
  if (result) SherpaOnnxDestroyOfflineRecognizerResult(result);
  SherpaOnnxDestroyOfflineStream(stream);
  SherpaOnnxFreeWave(wave);
  return jOut;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_data_audio_NativeSherpaBridge_nativeRelease(
    JNIEnv* /*env*/,
    jclass /*clazz*/) {
  {
    std::lock_guard<std::mutex> lock(gTtsMutex);
    if (gTts) {
      SherpaOnnxDestroyOfflineTts(gTts);
      gTts = nullptr;
      gTtsModelDir.clear();
    }
  }
  {
    std::lock_guard<std::mutex> lock(gAsrMutex);
    if (gAsr) {
      SherpaOnnxDestroyOfflineRecognizer(gAsr);
      gAsr = nullptr;
      gAsrModelDir.clear();
    }
  }
}
