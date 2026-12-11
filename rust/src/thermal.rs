//! Temperature monitoring from sysfs, as far as Android lets a normal app read it.
//! On many devices some or all thermal zones are unreadable without root; callers
//! must treat every value as optional.
use std::fs;
use std::path::Path;

#[derive(Debug, Clone, PartialEq)]
pub struct Zone {
    pub kind: String,
    pub temp_c: f32,
}

#[derive(Debug, Default, Clone, PartialEq)]
pub struct ThermalReport {
    pub cpu_c: Option<f32>,
    pub gpu_c: Option<f32>,
    pub battery_c: Option<f32>,
    pub zones_total: usize,
    pub zones_readable: usize,
}

fn plausible(c: f32) -> Option<f32> {
    if c > -30.0 && c < 150.0 {
        Some(c)
    } else {
        None
    }
}

/// thermal_zone*/temp is normally millidegrees C, a few kernels report whole degrees.
pub fn zone_raw_to_c(raw: i64) -> Option<f32> {
    if raw == 0 {
        return None;
    }
    let c = if raw.abs() >= 1000 { raw as f32 / 1000.0 } else { raw as f32 };
    plausible(c)
}

/// power_supply/*/temp is tenths of a degree C (e.g. 312 = 31.2 C).
pub fn battery_raw_to_c(raw: i64) -> Option<f32> {
    plausible(raw as f32 / 10.0)
}

pub fn is_cpu_kind(kind: &str) -> bool {
    let k = kind.to_ascii_lowercase();
    const BAD: [&str; 22] = [
        "battery", "bat", "charger", "usb", "skin", "quiet", "modem", "wifi", "xo-therm", "pmic",
        "bms", "camera", "flash", "display", "gpu", "npu", "nsp", "video", "ddr", "emmc", "ufs",
        "pa-therm",
    ];
    if BAD.iter().any(|b| k.contains(b)) {
        return false;
    }
    const GOOD: [&str; 12] = [
        "cpu", "soc", "tsens", "apss", "big", "little", "cluster", "prime", "mid", "core", "ap-",
        "ap_",
    ];
    GOOD.iter().any(|g| k.contains(g))
}

pub fn is_gpu_kind(kind: &str) -> bool {
    kind.to_ascii_lowercase().contains("gpu")
}

/// Returns (zones found, readable zones).
pub fn read_zones(root: &Path) -> (usize, Vec<Zone>) {
    let mut total = 0;
    let mut out = Vec::new();
    let rd = match fs::read_dir(root) {
        Ok(r) => r,
        Err(_) => return (0, out),
    };
    for e in rd.flatten() {
        let name = e.file_name().to_string_lossy().to_string();
        if !name.starts_with("thermal_zone") {
            continue;
        }
        total += 1;
        let p = e.path();
        let temp = fs::read_to_string(p.join("temp")).ok().and_then(|s| s.trim().parse::<i64>().ok());
        let kind = fs::read_to_string(p.join("type")).map(|s| s.trim().to_string()).unwrap_or_default();
        if let Some(c) = temp.and_then(zone_raw_to_c) {
            out.push(Zone { kind, temp_c: c });
        }
    }
    (total, out)
}

pub fn read_battery_c(power_root: &Path) -> Option<f32> {
    let direct = power_root.join("battery").join("temp");
    if let Some(c) = fs::read_to_string(&direct).ok().and_then(|s| s.trim().parse::<i64>().ok()).and_then(battery_raw_to_c) {
        return Some(c);
    }
    for e in fs::read_dir(power_root).ok()?.flatten() {
        let p = e.path();
        let is_batt = fs::read_to_string(p.join("type")).map(|s| s.trim().eq_ignore_ascii_case("battery")).unwrap_or(false);
        if is_batt {
            if let Some(c) = fs::read_to_string(p.join("temp")).ok().and_then(|s| s.trim().parse::<i64>().ok()).and_then(battery_raw_to_c) {
                return Some(c);
            }
        }
    }
    None
}

fn max_f(it: impl Iterator<Item = f32>) -> Option<f32> {
    it.fold(None, |a, v| Some(a.map_or(v, |x: f32| x.max(v))))
}

pub fn read_report(thermal_root: &Path, power_root: &Path) -> ThermalReport {
    let (total, zones) = read_zones(thermal_root);
    ThermalReport {
        cpu_c: max_f(zones.iter().filter(|z| is_cpu_kind(&z.kind)).map(|z| z.temp_c)),
        gpu_c: max_f(zones.iter().filter(|z| is_gpu_kind(&z.kind)).map(|z| z.temp_c)),
        battery_c: read_battery_c(power_root),
        zones_total: total,
        zones_readable: zones.len(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::path::PathBuf;

    fn tmp(name: &str) -> PathBuf {
        let p = std::env::temp_dir().join(format!("rgb_{}_{}", name, std::process::id()));
        let _ = fs::remove_dir_all(&p);
        fs::create_dir_all(&p).unwrap();
        p
    }
    fn zone(root: &Path, n: u32, kind: &str, temp: &str) {
        let d = root.join(format!("thermal_zone{}", n));
        fs::create_dir_all(&d).unwrap();
        fs::write(d.join("type"), format!("{}\n", kind)).unwrap();
        fs::write(d.join("temp"), format!("{}\n", temp)).unwrap();
    }

    #[test]
    fn conversions() {
        assert_eq!(zone_raw_to_c(45000), Some(45.0));
        assert_eq!(zone_raw_to_c(42), Some(42.0));
        assert_eq!(zone_raw_to_c(0), None);
        assert_eq!(zone_raw_to_c(-274000), None);
        assert_eq!(battery_raw_to_c(312), Some(31.2));
    }
    #[test]
    fn classifies() {
        assert!(is_cpu_kind("cpu-0-0-usr"));
        assert!(is_cpu_kind("mtktscpu"));
        assert!(is_cpu_kind("soc-thmzone"));
        assert!(!is_cpu_kind("battery"));
        assert!(!is_cpu_kind("gpuss-0-usr"));
        assert!(!is_cpu_kind("usb-therm"));
    }
    #[test]
    fn reads_report_from_fixture() {
        let t = tmp("thermal");
        let p = tmp("power");
        zone(&t, 0, "cpu-0-0-usr", "51000");
        zone(&t, 1, "cpu-1-0-usr", "58000");
        zone(&t, 2, "gpuss-0-usr", "47000");
        zone(&t, 3, "battery", "33000");
        zone(&t, 4, "broken", "not-a-number");
        fs::create_dir_all(p.join("battery")).unwrap();
        fs::write(p.join("battery/temp"), "331\n").unwrap();
        let r = read_report(&t, &p);
        assert_eq!(r.cpu_c, Some(58.0));
        assert_eq!(r.gpu_c, Some(47.0));
        assert_eq!(r.battery_c, Some(33.1));
        assert_eq!((r.zones_total, r.zones_readable), (5, 4));
    }
    #[test]
    fn missing_dirs_are_not_fatal() {
        let r = read_report(Path::new("/nonexistent/a"), Path::new("/nonexistent/b"));
        assert_eq!(r, ThermalReport::default());
    }
}
