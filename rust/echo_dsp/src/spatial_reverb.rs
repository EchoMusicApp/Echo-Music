use std::f64::consts::PI;

const COMB_DELAYS_BASE: [usize; 4] = [1557, 1617, 1491, 1422];
const ALLPASS_DELAYS_BASE: [usize; 2] = [556, 441];
const STEREO_SPREAD: usize = 23;
const ALLPASS_FEEDBACK: f32 = 0.5;

pub struct SpatialReverbEngine {
    sample_rate: i32,
    comb_l: [Vec<f32>; 4],
    comb_r: [Vec<f32>; 4],
    comb_idx_l: [usize; 4],
    comb_idx_r: [usize; 4],
    comb_filter_l: [f32; 4],
    comb_filter_r: [f32; 4],
    allpass_l: [Vec<f32>; 2],
    allpass_r: [Vec<f32>; 2],
    allpass_idx_l: [usize; 2],
    allpass_idx_r: [usize; 2],
    phase_8d: f64,
}

impl SpatialReverbEngine {
    pub fn new() -> Self {
        let mut eng = Self {
            sample_rate: 44100,
            comb_l: [vec![0.0; 1], vec![0.0; 1], vec![0.0; 1], vec![0.0; 1]],
            comb_r: [vec![0.0; 1], vec![0.0; 1], vec![0.0; 1], vec![0.0; 1]],
            comb_idx_l: [0; 4],
            comb_idx_r: [0; 4],
            comb_filter_l: [0.0; 4],
            comb_filter_r: [0.0; 4],
            allpass_l: [vec![0.0; 1], vec![0.0; 1]],
            allpass_r: [vec![0.0; 1], vec![0.0; 1]],
            allpass_idx_l: [0; 2],
            allpass_idx_r: [0; 2],
            phase_8d: 0.0,
        };
        eng.configure(44100);
        eng
    }

    pub fn configure(&mut self, sample_rate: i32) {
        self.sample_rate = sample_rate.max(8000);
        let scale = self.sample_rate as f32 / 44100.0;
        for i in 0..4 {
            let len_l = ((COMB_DELAYS_BASE[i] as f32 * scale) as usize).max(32);
            let len_r = (((COMB_DELAYS_BASE[i] + STEREO_SPREAD) as f32 * scale) as usize).max(32);
            self.comb_l[i] = vec![0.0; len_l];
            self.comb_r[i] = vec![0.0; len_r];
            self.comb_idx_l[i] = 0;
            self.comb_idx_r[i] = 0;
            self.comb_filter_l[i] = 0.0;
            self.comb_filter_r[i] = 0.0;
        }
        for i in 0..2 {
            let len_l = ((ALLPASS_DELAYS_BASE[i] as f32 * scale) as usize).max(16);
            let len_r = (((ALLPASS_DELAYS_BASE[i] + STEREO_SPREAD) as f32 * scale) as usize).max(16);
            self.allpass_l[i] = vec![0.0; len_l];
            self.allpass_r[i] = vec![0.0; len_r];
            self.allpass_idx_l[i] = 0;
            self.allpass_idx_r[i] = 0;
        }
        self.phase_8d = 0.0;
    }

    pub fn flush(&mut self) {
        for i in 0..4 {
            self.comb_l[i].fill(0.0);
            self.comb_r[i].fill(0.0);
            self.comb_filter_l[i] = 0.0;
            self.comb_filter_r[i] = 0.0;
        }
        for i in 0..2 {
            self.allpass_l[i].fill(0.0);
            self.allpass_r[i].fill(0.0);
        }
    }

    #[allow(clippy::too_many_arguments)]
    pub fn process_pcm16(
        &mut self,
        reverb_on: bool,
        room_size: f32,
        wet: f32,
        damping: f32,
        spatial_on: bool,
        spatial_speed_hz: f32,
        spatial_depth: f32,
        input: &[i16],
        output: &mut [i16],
    ) {
        let len = input.len().min(output.len());
        if !reverb_on && !spatial_on {
            output[..len].copy_from_slice(&input[..len]);
            return;
        }

        let room = (0.70 + room_size * 0.27).clamp(0.65, 0.97);
        let damp1 = damping.clamp(0.05, 0.95);
        let damp2 = 1.0 - damp1;
        let wet_val = wet.clamp(0.0, 0.75);
        let dry = 1.0 - (wet_val * 0.35);
        let phase_step = (2.0 * PI * spatial_speed_hz as f64) / self.sample_rate as f64;
        let depth = spatial_depth.clamp(0.0, 1.0);
        let pi_f32 = std::f32::consts::PI;

        let frames = len / 2;
        for frame in 0..frames {
            let idx = frame * 2;
            let mut l = input[idx] as f32 / 32768.0;
            let mut r = input[idx + 1] as f32 / 32768.0;

            if spatial_on {
                let pan = (self.phase_8d.sin() as f32 * depth).clamp(-0.95, 0.95);
                let angle = (pan + 1.0) * (pi_f32 * 0.25);
                let gain_l = angle.cos() * 1.15;
                let gain_r = angle.sin() * 1.15;
                let mid = 0.5 * (l + r);
                let side = 0.5 * (l - r);
                l = mid * gain_l + side * 0.85;
                r = mid * gain_r - side * 0.85;
                self.phase_8d += phase_step;
                if self.phase_8d > 2.0 * PI {
                    self.phase_8d -= 2.0 * PI;
                }
            }

            if reverb_on {
                let mono_in = (l + r) * 0.015;
                let mut out_l = 0.0_f32;
                let mut out_r = 0.0_f32;

                for i in 0..4 {
                    let buf_l = &mut self.comb_l[i];
                    let idx_l = self.comb_idx_l[i];
                    let y_l = buf_l[idx_l];
                    self.comb_filter_l[i] = y_l * damp2 + self.comb_filter_l[i] * damp1;
                    buf_l[idx_l] = mono_in + self.comb_filter_l[i] * room;
                    self.comb_idx_l[i] = if idx_l + 1 >= buf_l.len() { 0 } else { idx_l + 1 };
                    out_l += y_l;

                    let buf_r = &mut self.comb_r[i];
                    let idx_r = self.comb_idx_r[i];
                    let y_r = buf_r[idx_r];
                    self.comb_filter_r[i] = y_r * damp2 + self.comb_filter_r[i] * damp1;
                    buf_r[idx_r] = mono_in + self.comb_filter_r[i] * room;
                    self.comb_idx_r[i] = if idx_r + 1 >= buf_r.len() { 0 } else { idx_r + 1 };
                    out_r += y_r;
                }

                for i in 0..2 {
                    let ap_l = &mut self.allpass_l[i];
                    let idx_l = self.allpass_idx_l[i];
                    let buf_val_l = ap_l[idx_l];
                    let new_out_l = -out_l + buf_val_l;
                    ap_l[idx_l] = out_l + buf_val_l * ALLPASS_FEEDBACK;
                    self.allpass_idx_l[i] = if idx_l + 1 >= ap_l.len() { 0 } else { idx_l + 1 };
                    out_l = new_out_l;

                    let ap_r = &mut self.allpass_r[i];
                    let idx_r = self.allpass_idx_r[i];
                    let buf_val_r = ap_r[idx_r];
                    let new_out_r = -out_r + buf_val_r;
                    ap_r[idx_r] = out_r + buf_val_r * ALLPASS_FEEDBACK;
                    self.allpass_idx_r[i] = if idx_r + 1 >= ap_r.len() { 0 } else { idx_r + 1 };
                    out_r = new_out_r;
                }

                l = l * dry + out_l * wet_val * 16.0;
                r = r * dry + out_r * wet_val * 16.0;
            }

            output[idx] = (l * 32767.0).clamp(-32768.0, 32767.0) as i16;
            output[idx + 1] = (r * 32767.0).clamp(-32768.0, 32767.0) as i16;
        }
    }
}
