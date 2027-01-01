//! Pure SM-2 spaced repetition scheduling and vocabulary flashcard state.

use serde::{Deserialize, Serialize};

/// Milliseconds in one 24-hour day.
pub const DAY_MS: u64 = 86_400_000;

/// Minimum allowed SM-2 ease factor.
pub const MIN_EASE_FACTOR: f32 = 1.3;

/// Persistent scheduling state for a vocabulary card.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub struct CardSchedule {
    /// Number of consecutive successful reviews.
    pub repetitions: u32,
    /// Current interval in days before the next review.
    pub interval_days: u32,
    /// SM-2 ease factor multiplier (`>= 1.3`).
    pub ease_factor: f32,
    /// Unix timestamp in milliseconds for the next review.
    pub next_review_ms: u64,
}

/// Computes the next SM-2 scheduling state for a review quality in `0..=5`.
///
/// Quality scale: `0` = Again, `3` = Hard, `4` = Good, `5` = Easy.
pub fn compute_next_sm2(current: &CardSchedule, quality: u8, now_ms: u64) -> CardSchedule {
    let q = quality.min(5);
    let ease = if current.ease_factor.is_finite() {
        current.ease_factor.clamp(MIN_EASE_FACTOR, 10.0)
    } else {
        2.5
    };
    let (new_reps, new_interval) = if q < 3 {
        (0, 1)
    } else {
        let reps = current.repetitions.saturating_add(1);
        let interval = match reps {
            1 => 1,
            2 => 6,
            _ => ((current.interval_days as f32) * ease)
                .round()
                .clamp(1.0, u32::MAX as f32) as u32,
        };
        (reps, interval)
    };
    let diff = f32::from(5 - q);
    let ef_delta = 0.1 - diff * (0.08 + diff * 0.02);
    let new_ef = (ease + ef_delta).max(MIN_EASE_FACTOR);

    CardSchedule {
        repetitions: new_reps,
        interval_days: new_interval,
        ease_factor: new_ef,
        next_review_ms: now_ms.saturating_add(u64::from(new_interval).saturating_mul(DAY_MS)),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn good_reviews_progress_one_six_then_scaled() {
        let initial = CardSchedule {
            repetitions: 0,
            interval_days: 0,
            ease_factor: 2.5,
            next_review_ms: 0,
        };
        let r1 = compute_next_sm2(&initial, 4, 1_000);
        assert_eq!(r1.repetitions, 1);
        assert_eq!(r1.interval_days, 1);

        let r2 = compute_next_sm2(&r1, 4, 1_000);
        assert_eq!(r2.repetitions, 2);
        assert_eq!(r2.interval_days, 6);

        let r3 = compute_next_sm2(&r2, 4, 1_000);
        assert_eq!(r3.repetitions, 3);
        assert_eq!(r3.interval_days, 15);
    }

    #[test]
    fn failed_review_resets_reps_and_clamps_ease() {
        let card = CardSchedule {
            repetitions: 5,
            interval_days: 30,
            ease_factor: 1.4,
            next_review_ms: 0,
        };
        let reset = compute_next_sm2(&card, 0, 0);
        assert_eq!(reset.repetitions, 0);
        assert_eq!(reset.interval_days, 1);
        assert!((reset.ease_factor - MIN_EASE_FACTOR).abs() < 1e-5);
    }
}
