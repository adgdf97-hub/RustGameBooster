//! Frame pacing statistics from timestamps pushed by Android's Choreographer.
//! NOTE: this measures the display/vsync cadence seen by the overlay, which is a
//! proxy for smoothness. A non-root app cannot read another app's real render FPS.
use std::collections::VecDeque;

const WINDOW_NS: i64 = 1_000_000_000;
const STALE_NS: i64 = 1_500_000_000;

#[derive(Debug, Default, Clone, PartialEq)]
pub struct FrameStats {
    pub fps: f32,
    pub frame_ms: f32,
    pub worst_ms: f32,
    pub jank: u32,
    pub samples: usize,
}

#[derive(Debug, Default)]
pub struct FrameTracker {
    ts: VecDeque<i64>,
}

impl FrameTracker {
    pub fn tick(&mut self, t_ns: i64) {
        if let Some(&last) = self.ts.back() {
            if t_ns <= last {
                return;
            }
        }
        self.ts.push_back(t_ns);
        while let Some(&f) = self.ts.front() {
            if t_ns - f > WINDOW_NS {
                self.ts.pop_front();
            } else {
                break;
            }
        }
    }

    pub fn reset(&mut self) {
        self.ts.clear();
    }

    /// `now_ns` must come from the same monotonic clock as the ticks.
    pub fn stats(&self, now_ns: i64) -> FrameStats {
        let n = self.ts.len();
        let mut s = FrameStats { samples: n, ..Default::default() };
        if n < 2 {
            return s;
        }
        let first = *self.ts.front().unwrap();
        let last = *self.ts.back().unwrap();
        if now_ns - last > STALE_NS {
            return s; // overlay stopped receiving frames
        }
        let deltas: Vec<i64> = self.ts.iter().zip(self.ts.iter().skip(1)).map(|(a, b)| b - a).collect();
        let mut sorted = deltas.clone();
        sorted.sort_unstable();
        let median = sorted[sorted.len() / 2] as f64;
        s.fps = ((n - 1) as f64 / ((last - first) as f64 / 1e9)) as f32;
        s.frame_ms = (*deltas.last().unwrap() as f64 / 1e6) as f32;
        s.worst_ms = (*sorted.last().unwrap() as f64 / 1e6) as f32;
        s.jank = deltas.iter().filter(|&&d| d as f64 > median * 1.5).count() as u32;
        s
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    const MS: i64 = 1_000_000;

    #[test]
    fn steady_60fps() {
        let mut t = FrameTracker::default();
        let step = 1_000_000_000 / 60;
        let mut now = 5_000_000_000i64;
        for _ in 0..120 {
            t.tick(now);
            now += step;
        }
        let s = t.stats(now);
        assert!((s.fps - 60.0).abs() < 1.0, "{:?}", s);
        assert_eq!(s.jank, 0);
    }
    #[test]
    fn detects_jank() {
        let mut t = FrameTracker::default();
        let mut now = 0i64;
        for i in 0..30 {
            t.tick(now);
            now += if i == 15 { 60 * MS } else { 16 * MS };
        }
        let s = t.stats(now);
        assert_eq!(s.jank, 1);
        assert!(s.worst_ms >= 59.0);
    }
    #[test]
    fn stale_and_reset() {
        let mut t = FrameTracker::default();
        t.tick(0);
        t.tick(16 * MS);
        assert_eq!(t.stats(10_000 * MS).fps, 0.0);
        t.reset();
        assert_eq!(t.stats(0).samples, 0);
    }
    #[test]
    fn ignores_non_monotonic() {
        let mut t = FrameTracker::default();
        t.tick(100);
        t.tick(50);
        assert_eq!(t.stats(100).samples, 1);
    }
}
