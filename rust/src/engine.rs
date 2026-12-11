use crate::cpu::{self, LoadTracker};
use crate::fps::FrameTracker;
use crate::mem::{self, RamHistory};
use crate::thermal;
use std::path::PathBuf;
use std::time::{SystemTime, UNIX_EPOCH};

pub struct Paths {
    pub meminfo: PathBuf,
    pub proc_stat: PathBuf,
    pub thermal: PathBuf,
    pub power: PathBuf,
    pub cpu: PathBuf,
}

impl Default for Paths {
    fn default() -> Self {
        Self {
            meminfo: "/proc/meminfo".into(),
            proc_stat: "/proc/stat".into(),
            thermal: "/sys/class/thermal".into(),
            power: "/sys/class/power_supply".into(),
            cpu: "/sys/devices/system/cpu".into(),
        }
    }
}

pub struct Engine {
    pub ram: RamHistory,
    pub fps: FrameTracker,
    pub load: LoadTracker,
}

impl Default for Engine {
    fn default() -> Self {
        Self { ram: RamHistory::new(120), fps: FrameTracker::default(), load: LoadTracker::default() }
    }
}

fn f(o: Option<f32>) -> String {
    match o {
        Some(v) if v.is_finite() => format!("{:.1}", v),
        _ => "null".to_string(),
    }
}

impl Engine {
    /// One JSON document with everything the UI needs. Every sensor that is not
    /// readable on this device is reported as null instead of a fake value.
    pub fn snapshot_json(&mut self, now_ns: i64, p: &Paths) -> String {
        let ts_ms = SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_millis()).unwrap_or(0);

        let mem_json = match mem::read_meminfo(&p.meminfo) {
            Some(m) => {
                self.ram.push(m.used_pct());
                format!(
                    "{{\"ok\":true,\"total_kb\":{},\"available_kb\":{},\"used_kb\":{},\"used_pct\":{},\"swap_total_kb\":{},\"swap_free_kb\":{},\"min_pct\":{},\"max_pct\":{},\"avg_pct\":{}}}",
                    m.total_kb, m.available_kb, m.used_kb(), f(Some(m.used_pct())), m.swap_total_kb, m.swap_free_kb,
                    f(self.ram.min()), f(self.ram.max()), f(self.ram.avg())
                )
            }
            None => "{\"ok\":false}".to_string(),
        };

        let t = thermal::read_report(&p.thermal, &p.power);
        let thermal_json = format!(
            "{{\"cpu_c\":{},\"gpu_c\":{},\"battery_c\":{},\"zones_total\":{},\"zones_readable\":{}}}",
            f(t.cpu_c), f(t.gpu_c), f(t.battery_c), t.zones_total, t.zones_readable
        );

        let c = cpu::read_cpu(&p.cpu);
        let load = self.load.update(cpu::read_proc_stat(&p.proc_stat));
        let freqs: Vec<String> = c.freq_mhz.iter().map(|v| v.to_string()).collect();
        let cpu_json = format!(
            "{{\"cores_online\":{},\"freq_mhz\":[{}],\"max_freq_mhz\":{},\"load_pct\":{}}}",
            c.cores_online,
            freqs.join(","),
            c.max_freq_mhz.map(|v| v.to_string()).unwrap_or_else(|| "null".into()),
            f(load)
        );

        let s = self.fps.stats(now_ns);
        let fps_json = format!(
            "{{\"fps\":{},\"frame_ms\":{},\"worst_ms\":{},\"jank\":{},\"samples\":{}}}",
            f(Some(s.fps)), f(Some(s.frame_ms)), f(Some(s.worst_ms)), s.jank, s.samples
        );

        format!(
            "{{\"ts_ms\":{},\"mem\":{},\"thermal\":{},\"cpu\":{},\"fps\":{}}}",
            ts_ms, mem_json, thermal_json, cpu_json, fps_json
        )
    }
}
