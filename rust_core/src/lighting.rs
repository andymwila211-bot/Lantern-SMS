//! Fast lantern lighting math, neglect dimming, and deterministic contact lamp color hashing.

/// Non-linear light cone intensity falloff in [0.0, 1.0].
pub fn cone_intensity(
    px: f32,
    py: f32,
    lamp_x: f32,
    lamp_y: f32,
    cone_radius: f32,
    spread: f32,
) -> f32 {
    let dx = px - lamp_x;
    let dy = py - lamp_y;
    let dist = (dx * dx + dy * dy).sqrt();
    let r = cone_radius.max(1.0);

    // Stronger downward bias to mimic a hanging lantern casting a cone.
    let downward_bias = if dy >= 0.0 {
        let horizontal_penalty = (dx.abs() / (dy * spread.max(0.25) + r * 0.28)).clamp(0.0, 1.6);
        1.0 / (1.0 + horizontal_penalty * horizontal_penalty * 0.65)
    } else {
        let up_dist = (-dy / (r * 0.45)).clamp(0.0, 2.0);
        (1.0 - up_dist * 0.55).max(0.08)
    };

    let radial = (1.0 / (1.0 + (dist / (r * 0.55)).powf(2.15))).clamp(0.0, 1.0);
    (radial * downward_bias).clamp(0.0, 1.0)
}

/// Computes neglect flame multiplier (1.0 fresh, gently dims after 1h, visibly low at delay_ms)
/// and cobweb strand count (0 until delay_ms passes, grows a few strands per day, capped at 18).
pub fn neglect_state(unanswered_elapsed_ms: i64, delay_ms: i64) -> (f32, i32) {
    if unanswered_elapsed_ms <= 0 {
        return (1.0, 0);
    }
    let one_hour = 3_600_000_i64;
    let delay = delay_ms.max(60_000);

    let flame = if unanswered_elapsed_ms < one_hour.min(delay / 2) {
        1.0
    } else if unanswered_elapsed_ms < delay {
        let start = one_hour.min(delay / 2) as f32;
        let t = ((unanswered_elapsed_ms as f32 - start) / (delay as f32 - start).max(1.0))
            .clamp(0.0, 1.0);
        1.0 - t * 0.52
    } else {
        let over_days = ((unanswered_elapsed_ms - delay) as f32) / 86_400_000.0;
        (0.48 - over_days * 0.08).clamp(0.24, 0.48)
    };

    let cobwebs = if unanswered_elapsed_ms <= delay {
        0
    } else {
        let over_days = ((unanswered_elapsed_ms - delay) as f64) / 86_400_000.0;
        (2.0 + over_days * 3.0).floor().clamp(1.0, 18.0) as i32
    };

    (flame, cobwebs)
}

/// Deterministic warm/muted ARGB lamp color hashed from a contact key (FNV-1a).
/// Picks from restrained physical-glass hues (amber, copper, sage, slate, silver-blue, muted rose).
pub fn hash_lamp_color(key: &str) -> u32 {
    let palette: [u32; 8] = [
        0xFFE5A456, // warm amber
        0xFFD98A54, // burnished copper
        0xFFE2BE6B, // honey glass
        0xFFA8B89A, // muted sage
        0xFF8AA8BE, // dusty slate blue
        0xFF9CB6CC, // silver blue
        0xFFC9938C, // soft terracotta
        0xFFB5A3C4, // dusk heather
    ];

    let mut hash: u32 = 2166136261;
    for b in key.bytes() {
        hash ^= b as u32;
        hash = hash.wrapping_mul(16777619);
    }
    palette[(hash as usize) % palette.len()]
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn neglect_curves_properly() {
        let (f0, c0) = neglect_state(0, 14_400_000);
        assert_eq!(f0, 1.0);
        assert_eq!(c0, 0);

        let (f4, c4) = neglect_state(14_400_000, 14_400_000);
        assert!(f4 <= 0.5);
        assert_eq!(c4, 0);

        let (f_old, c_old) = neglect_state(14_400_000 + 86_400_000 * 2, 14_400_000);
        assert!(f_old < f4);
        assert!(c_old >= 6);
    }

    #[test]
    fn cone_is_brighter_below_lamp() {
        let below = cone_intensity(500.0, 400.0, 500.0, 150.0, 700.0, 0.85);
        let side = cone_intensity(900.0, 150.0, 500.0, 150.0, 700.0, 0.85);
        assert!(below > side);
    }
}
