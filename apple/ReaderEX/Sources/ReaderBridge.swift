import Foundation

/// Thin Swift facade over the C ABI exported by `libreaderex_core_ffi.a`.
enum ReaderBridge {
    static var coreVersion: String {
        var buffer = [CChar](repeating: 0, count: 32)
        let length = readerex_core_version(&buffer, Int32(buffer.count))
        return length > 0 ? String(cString: buffer) : "unknown"
    }

    static func progress(current: Int, total: Int, fraction: Float) -> Float {
        readerex_compute_progress(Int32(current), Int32(total), fraction)
    }

    static func remainingMinutes(words: Int, progress: Float, wpm: Int = 220) -> Int {
        Int(readerex_estimate_remaining_minutes(Int64(words), progress, Int32(wpm)))
    }

    static func maxAllowedSpineIndex(mode: Int32, currentChapter: Int64, totalChapters: Int64) -> Int64 {
        readerex_max_allowed_spine_index(mode, currentChapter, totalChapters)
    }

    static func nextSm2IntervalDays(
        repetitions: Int,
        intervalDays: Int,
        easeFactor: Float,
        quality: Int
    ) -> Int {
        Int(readerex_next_sm2_interval_days(
            Int32(repetitions), Int32(intervalDays), easeFactor, Int32(quality)
        ))
    }
}
