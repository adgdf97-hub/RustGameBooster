//! RAM monitoring from /proc/meminfo (readable by normal apps on Android 14).
use std::fs;

#[derive(Debug, Default, Clone, PartialEq)]
pub struct MemInfo {
    pub total_kb: u64,
    pub free_kb: u64,
    pub available_kb: u64,
    pub buffers_kb: u64,
    pub cached_kb: u64,
    pub swap_total_kb: u64,
    pub swap_free_kb: u64,
}

impl MemInfo {
    pub fn used_kb(&self) -> u64 {
        self.total_kb.saturating_sub(self.available_kb)
    }
    pub fn used_pct(&self) -> f32 {
        if self.total_kb == 0 {
            return 0.0;
        }
        (self.used_kb() as f64 / self.total_kb as f64 * 100.0) as f32
    }
}

pub fn parse_meminfo(text: &str) -> Option<MemInfo> {
    let mut m = MemInfo::default();
    let mut have_avail = false;
    for line in text.lines() {
        let (k, v) = match line.split_once(':') {
            Some(x) => x,
            None => continue,
        };
        let n = match v.split_whitespace().next().and_then(|s| s.parse::<u64>().ok()) {
            Some(n) => n,
            None => continue,
        };
        match k.trim() {
            "MemTotal" => m.total_kb = n,
            "MemFree" => m.free_kb = n,
            "MemAvailable" => {
                m.available_kb = n;
                have_avail = true;
            }
            "Buffers" => m.buffers_kb = n,
            "Cached" => m.cached_kb = n,
            "SwapTotal" => m.swap_total_kb = n,
            "SwapFree" => m.swap_free_kb = n,
            _ => {}
        }
    }
    if m.total_kb == 0 {
        return None;
    }
    if !have_avail {
        m.available_kb = (m.free_kb + m.buffers_kb + m.cached_kb).min(m.total_kb);
    }
    Some(m)
}

pub fn read_meminfo(path: &std::path::Path) -> Option<MemInfo> {
    parse_meminfo(&fs::read_to_string(path).ok()?)
}

/// Rolling history of RAM usage percentage (for min / max / average).
#[derive(Debug)]
pub struct RamHistory {
    cap: usize,
    buf: std::collections::VecDeque<f32>,
}

impl RamHistory {
    pub fn new(cap: usize) -> Self {
        Self { cap: cap.max(1), buf: Default::default() }
    }
    pub fn push(&mut self, v: f32) {
        if self.buf.len() == self.cap {
            self.buf.pop_front();
        }
        self.buf.push_back(v);
    }
    pub fn min(&self) -> Option<f32> {
        self.buf.iter().cloned().fold(None, |a, v| Some(a.map_or(v, |x: f32| x.min(v))))
    }
    pub fn max(&self) -> Option<f32> {
        self.buf.iter().cloned().fold(None, |a, v| Some(a.map_or(v, |x: f32| x.max(v))))
    }
    pub fn avg(&self) -> Option<f32> {
        if self.buf.is_empty() {
            None
        } else {
            Some(self.buf.iter().sum::<f32>() / self.buf.len() as f32)
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    const SAMPLE: &str = "MemTotal:        3800000 kB\nMemFree:          200000 kB\nMemAvailable:    1900000 kB\nBuffers:           50000 kB\nCached:           900000 kB\nSwapTotal:       2000000 kB\nSwapFree:        1500000 kB\n";

    #[test]
    fn parses_meminfo() {
        let m = parse_meminfo(SAMPLE).unwrap();
        assert_eq!(m.total_kb, 3_800_000);
        assert_eq!(m.available_kb, 1_900_000);
        assert_eq!(m.used_kb(), 1_900_000);
        assert!((m.used_pct() - 50.0).abs() < 0.01);
        assert_eq!(m.swap_free_kb, 1_500_000);
    }
    #[test]
    fn falls_back_without_memavailable() {
        let m = parse_meminfo("MemTotal: 1000 kB\nMemFree: 100 kB\nBuffers: 50 kB\nCached: 150 kB\n").unwrap();
        assert_eq!(m.available_kb, 300);
    }
    #[test]
    fn rejects_garbage() {
        assert!(parse_meminfo("nonsense").is_none());
    }
    #[test]
    fn history_stats() {
        let mut h = RamHistory::new(3);
        for v in [10.0, 20.0, 30.0, 40.0] {
            h.push(v);
        }
        assert_eq!(h.min(), Some(20.0));
        assert_eq!(h.max(), Some(40.0));
        assert_eq!(h.avg(), Some(30.0));
    }
}
