#ifndef READEREX_H
#define READEREX_H
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

float readerex_compute_progress(int32_t current_index, int32_t total_units, float inner_fraction);
int64_t readerex_max_allowed_spine_index(int32_t mode, int64_t current_chapter, int64_t total_chapters);
int64_t readerex_estimate_remaining_minutes(int64_t total_words, float progress_fraction, int32_t wpm);
int32_t readerex_next_sm2_interval_days(int32_t repetitions, int32_t interval_days, float ease_factor, int32_t quality);
int32_t readerex_core_version(char *out, int32_t capacity);

#ifdef __cplusplus
}
#endif
#endif
