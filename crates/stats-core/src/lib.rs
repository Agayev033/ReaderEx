//! Deterministic reading streak, progress, and ETA analytics (mirrors Android `ReadingStatsCalculator`).

use serde::{Deserialize, Serialize};
use std::collections::HashSet;

/// One persisted reading session record.
#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct SessionSample {
    /// Days since Unix epoch.
    pub day_epoch: i64,
    /// Duration in seconds.
    pub duration_seconds: u64,
}

/// Computes consecutive active reading days ending at `today_epoch` (or `today_epoch - 1` if today is still empty).
pub fn calculate_streak_days(sessions: &[SessionSample], today_epoch: i64) -> u32 {
    let active: HashSet<i64> = sessions
        .iter()
        .filter(|s| s.duration_seconds > 0)
        .map(|s| s.day_epoch)
        .collect();
    if active.is_empty() {
        return 0;
    }
    let mut cursor = if active.contains(&today_epoch) {
        today_epoch
    } else if active.contains(&(today_epoch - 1)) {
        today_epoch - 1
    } else {
        return 0;
    };
    let mut streak = 0u32;
    while active.contains(&cursor) {
        streak += 1;
        cursor -= 1;
    }
    streak
}

/// Estimates remaining reading minutes given word count, progress fraction `[0.0, 1.0]`, and reading speed (WPM).
pub fn estimate_remaining_minutes(
    total_words: u64,
    progress_fraction: f32,
    wpm: u32,
) -> Option<u64> {
    if total_words == 0 || progress_fraction >= 0.999 {
        return None;
    }
    let safe_wpm = wpm.clamp(80, 600) as u64;
    let clamped = progress_fraction.clamp(0.0, 1.0);
    let remaining_words = (total_words as f64 * (1.0 - clamped as f64)).ceil() as u64;
    if remaining_words == 0 {
        return None;
    }
    Some(remaining_words.div_ceil(safe_wpm).max(1))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn streak_handles_today_and_yesterday_grace() {
        let samples = vec![
            SessionSample {
                day_epoch: 100,
                duration_seconds: 120,
            },
            SessionSample {
                day_epoch: 99,
                duration_seconds: 300,
            },
            SessionSample {
                day_epoch: 98,
                duration_seconds: 60,
            },
            SessionSample {
                day_epoch: 96,
                duration_seconds: 90,
            },
        ];
        assert_eq!(calculate_streak_days(&samples, 100), 3);
        assert_eq!(calculate_streak_days(&samples, 101), 3);
        assert_eq!(calculate_streak_days(&samples, 102), 0);
    }

    #[test]
    fn eta_rounds_up_and_returns_none_when_finished() {
        assert_eq!(estimate_remaining_minutes(1000, 0.5, 250), Some(2));
        assert_eq!(estimate_remaining_minutes(1000, 1.0, 250), None);
        assert_eq!(estimate_remaining_minutes(0, 0.2, 220), None);
    }
}
