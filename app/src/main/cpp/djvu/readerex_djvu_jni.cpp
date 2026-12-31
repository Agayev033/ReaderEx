#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <string>
#include <vector>

#include "libdjvu/ddjvuapi.h"

#define LOG_TAG "ReaderEXDjVu"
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

void waitForMessage(ddjvu_context_t* ctx, ddjvu_message_tag_t targetTag) {
  const ddjvu_message_t* msg = nullptr;
  while ((msg = ddjvu_message_wait(ctx)) != nullptr) {
    ddjvu_message_tag_t tag = msg->m_any.tag;
    ddjvu_message_pop(ctx);
    if (tag == targetTag || tag == DDJVU_ERROR) {
      break;
    }
  }
}

}  // namespace

extern "C" JNIEXPORT jint JNICALL
Java_com_example_data_reader_NativeDjvuBridge_nativeGetPageCount(
    JNIEnv* env,
    jclass /*clazz*/,
    jstring jFilePath) {
  const std::string path = jstringToStd(env, jFilePath);
  if (path.empty()) return 0;

  ddjvu_context_t* ctx = ddjvu_context_create("readerex");
  if (!ctx) return 0;

  ddjvu_document_t* doc = ddjvu_document_create_by_filename_utf8(ctx, path.c_str(), 1);
  if (!doc) {
    ddjvu_context_release(ctx);
    return 0;
  }

  while (!ddjvu_document_decoding_done(doc)) {
    waitForMessage(ctx, DDJVU_DOCINFO);
  }

  const int pages = ddjvu_document_get_pagenum(doc);
  ddjvu_document_release(doc);
  ddjvu_context_release(ctx);
  return static_cast<jint>(std::max(0, pages));
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_example_data_reader_NativeDjvuBridge_nativeRenderPageArgb(
    JNIEnv* env,
    jclass /*clazz*/,
    jstring jFilePath,
    jint pageIndex,
    jint targetWidth) {
  const std::string path = jstringToStd(env, jFilePath);
  if (path.empty()) return nullptr;

  ddjvu_context_t* ctx = ddjvu_context_create("readerex");
  if (!ctx) return nullptr;

  ddjvu_document_t* doc = ddjvu_document_create_by_filename_utf8(ctx, path.c_str(), 1);
  if (!doc) {
    ddjvu_context_release(ctx);
    return nullptr;
  }

  while (!ddjvu_document_decoding_done(doc)) {
    waitForMessage(ctx, DDJVU_DOCINFO);
  }

  const int totalPages = ddjvu_document_get_pagenum(doc);
  if (pageIndex < 0 || pageIndex >= totalPages) {
    ddjvu_document_release(doc);
    ddjvu_context_release(ctx);
    return nullptr;
  }

  ddjvu_page_t* page = ddjvu_page_create_by_pageno(doc, pageIndex);
  if (!page) {
    ddjvu_document_release(doc);
    ddjvu_context_release(ctx);
    return nullptr;
  }

  while (!ddjvu_page_decoding_done(page)) {
    waitForMessage(ctx, DDJVU_PAGEINFO);
  }

  const int origW = ddjvu_page_get_width(page);
  const int origH = ddjvu_page_get_height(page);
  if (origW <= 0 || origH <= 0) {
    ddjvu_page_release(page);
    ddjvu_document_release(doc);
    ddjvu_context_release(ctx);
    return nullptr;
  }

  const int outW = std::clamp(static_cast<int>(targetWidth), 256, 2200);
  const int outH = std::clamp(static_cast<int>(static_cast<double>(origH) * outW / origW), 256, 3600);

  ddjvu_rect_t rect{0, 0, static_cast<unsigned int>(outW), static_cast<unsigned int>(outH)};
  ddjvu_format_t* fmt = ddjvu_format_create(DDJVU_FORMAT_RGB24, 0, nullptr);
  ddjvu_format_set_row_order(fmt, 1);

  std::vector<unsigned char> rgb(static_cast<size_t>(outW) * static_cast<size_t>(outH) * 3u);
  const int rendered = ddjvu_page_render(
      page,
      DDJVU_RENDER_COLOR,
      &rect,
      &rect,
      fmt,
      static_cast<unsigned long>(outW * 3),
      reinterpret_cast<char*>(rgb.data()));

  ddjvu_format_release(fmt);
  ddjvu_page_release(page);
  ddjvu_document_release(doc);
  ddjvu_context_release(ctx);

  if (!rendered) {
    LOGE("ddjvu_page_render failed for page %d", pageIndex);
    return nullptr;
  }

  const size_t pixelCount = static_cast<size_t>(outW) * static_cast<size_t>(outH);
  std::vector<jint> out(pixelCount + 2u);
  out[0] = outW;
  out[1] = outH;
  for (size_t i = 0; i < pixelCount; ++i) {
    const unsigned char r = rgb[i * 3u];
    const unsigned char g = rgb[i * 3u + 1u];
    const unsigned char b = rgb[i * 3u + 2u];
    out[i + 2u] = static_cast<jint>(0xFF000000u | (r << 16) | (g << 8) | b);
  }

  jintArray arr = env->NewIntArray(static_cast<jsize>(out.size()));
  if (!arr) return nullptr;
  env->SetIntArrayRegion(arr, 0, static_cast<jsize>(out.size()), out.data());
  return arr;
}
