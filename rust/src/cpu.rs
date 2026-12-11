//! CPU info readable without root: online cores, per-core frequency, and system load
//! when /proc/stat is accessible (Android 8+ usually denies it to apps -> None).
use std::fs;
use std::path::Path;

pub fn parse_online(s: &str) -> usize {
    let mut n = 0;
    for part in s.trim().split(',') {
        let part = part.trim();
        if part.is_empty() {
            continue;
        }
        match part.split_once('-') {
            Some((a, b)) => {
                if let (Ok(a), Ok(b)) = (a.parse::<usize>(), b.parse::<usize>()) {
                    if b >= a {
                        n += b - a + 1;
                    }
                }
            }
            None => {
                if part.parse::<usize>().is_ok() {
                    n += 1;
                }
            }
        }
    }
    n
}

#[derive(Debug, Default, Clone, PartialEq)]
pub struct CpuReport {
    pub cores_online: usize,
    pub freq_mhz: Vec<u32>,
    pub max_freq_mhz: Option<u32>,
}

pub fn read_cpu(root: &Path) -> CpuReport {
    let mut r = CpuReport::default();
    let mut dirs = 0;
    let mut max_khz: Option<u64> = None;
    if let Ok(rd) = fs::read_dir(root) {
        let mut entries: Vec<_> = rd
            .flatten()
            .filter(|e| {
                let n = e.file_name().to_string_lossy().to_string();
                n.len() > 3 && n.starts_with("cpu") && n[3..].chars().all(|c| c.is_ascii_digit())
            })
            .collect();
        entries.sort_by_key(|e| e.file_name().to_string_lossy()[3..].parse::<u32>().unwrap_or(0));
        for e in entries {
            dirs += 1;
            let f = e.path().join("cpufreq");
            if let Some(k) = fs::read_to_string(f.join("scaling_cur_freq")).ok().and_then(|s| s.trim().parse::<u64>().ok()) {
                r.freq_mhz.push((k / 1000) as u32);
            }
            if let Some(k) = fs::read_to_string(f.join("cpuinfo_max_freq")).ok().and_then(|s| s.trim().parse::<u64>().ok()) {
                max_khz = Some(max_khz.map_or(k, |m| m.max(k)));
            }
        }
    }
    r.cores_online = fs::read_to_string(root.join("online")).map(|s| parse_online(&s)).unwrap_or(0);
    if r.cores_online == 0 {
        r.cores_online = dirs;
    }
    r.max_freq_mhz = max_khz.map(|k| (k / 1000) as u32);
    r
}

pub fn parse_proc_stat(text: &str) -> Option<(u64, u64)> {
    let line = text.lines().find(|l| l.starts_with("cpu "))?;
    let v: Vec<u64> = line.split_whitespace().skip(1).filter_map(|x| x.parse().ok()).collect();
    if v.len() < 4 {
        return None;
    }
    let idle = v[3] + v.get(4).copied().unwrap_or(0);
    let total: u64 = v.iter().take(8).sum();
    Some((total.saturating_sub(idle), total))
}

#[derive(Debug, Default)]
pub struct LoadTracker {
    prev: Option<(u64, u64)>,
}

impl LoadTracker {
    pub fn update(&mut self, cur: Option<(u64, u64)>) -> Option<f32> {
        let cur = cur?;
        let out = self.prev.and_then(|p| {
            let dt = cur.1.checked_sub(p.1)?;
            let db = cur.0.checked_sub(p.0)?;
            if dt == 0 {
                None
            } else {
                Some((db as f64 / dt as f64 * 100.0).clamp(0.0, 100.0) as f32)
            }
        });
        self.prev = Some(cur);
        out
    }
}

pub fn read_proc_stat(path: &Path) -> Option<(u64, u64)> {
    parse_proc_stat(&fs::read_to_string(path).ok()?)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn online_ranges() {
        assert_eq!(parse_online("0-7\n"), 8);
        assert_eq!(parse_online("0-3,6-7"), 6);
        assert_eq!(parse_online("0"), 1);
        assert_eq!(parse_online(""), 0);
    }
    #[test]
    fn load_delta() {
        let a = parse_proc_stat("cpu  100 0 100 800 0 0 0 0\ncpu0 1 1 1 1\n").unwrap();
        let b = parse_proc_stat("cpu  200 0 200 1000 0 0 0 0\n").unwrap();
        let mut t = LoadTracker::default();
        assert_eq!(t.update(Some(a)), None); // first sample has no delta
        let l = t.update(Some(b)).unwrap(); // busy +200, total +400 -> 50 %
        assert!((l - 50.0).abs() < 0.01, "{}", l);
        assert_eq!(t.update(None), None);
    }
}
