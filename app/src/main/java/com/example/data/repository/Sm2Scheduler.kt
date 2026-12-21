package com.example.data.repository

import kotlin.math.roundToInt

/** Result of an SM-2 spaced repetition calculation. */
data class Sm2Update(
  val repetitions: Int,
  val intervalDays: Int,
  val easeFactor: Float,
  val nextReviewMs: Long,
)

/**
 * Pure, deterministic SM-2 spaced repetition scheduler.
 * Quality scale: 0=Again, 3=Hard, 4=Good, 5=Easy.
 */
object Sm2Scheduler {
  private const val MIN_EASE_FACTOR = 1.3f
  private const val DAY_MS = 86_400_000L

  fun computeNext(
    currentRepetitions: Int,
    currentIntervalDays: Int,
    currentEaseFactor: Float,
    quality: Int,
    nowMs: Long = System.currentTimeMillis(),
  ): Sm2Update {
    val q = quality.coerceIn(0, 5)
    val newReps: Int
    val newInterval: Int
    if (q < 3) {
      newReps = 0
      newInterval = 1
    } else {
      newReps = currentRepetitions + 1
      newInterval = when (newReps) {
        1 -> 1
        2 -> 6
        else -> (currentIntervalDays * currentEaseFactor).roundToInt().coerceAtLeast(1)
      }
    }
    val efDelta = 0.1f - (5 - q) * (0.08f + (5 - q) * 0.02f)
    val newEf = (currentEaseFactor + efDelta).coerceAtLeast(MIN_EASE_FACTOR)
    return Sm2Update(
      repetitions = newReps,
      intervalDays = newInterval,
      easeFactor = newEf,
      nextReviewMs = nowMs + newInterval * DAY_MS,
    )
  }
}
