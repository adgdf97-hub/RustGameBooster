// Host-side check: prints a real snapshot of this machine as JSON.
fn main() {
    let mut e = rgb_engine::engine::Engine::default();
    let p = rgb_engine::engine::Paths::default();
    let now = 10_000_000_000i64;
    for i in 0..61 {
        e.fps.tick(now + i * 16_666_667);
    }
    let _ = e.snapshot_json(now, &p);
    println!("{}", e.snapshot_json(now + 61 * 16_666_667, &p));
}
