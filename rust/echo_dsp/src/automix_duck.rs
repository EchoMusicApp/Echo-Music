use std::f64::consts::PI;

const MIX_EASE_MS: f64 = 15.0;

pub struct AutomixDuckEngine {
    sample_rate: i32,
    current_mix: f32,
    b0: f64,
    b1: f64,
    b2: f64,
    a1: f64,
    a2: f64,
    x1_l: f64,
    x2_l: f64,
    y1_l: f64,
    y2_l: f64,
    x1_r: f64,
    x2_r: f64,
    y1_r: f64,
    y2_r: f64,
}

impl AutomixDuckEngine {
    pub fn new() -> Self {
        Self {
            sample_rate: 44100,
            current_mix: 0.0,
            b0: 1.0,
            b1: 0.0,
            b2: 0.0,
            a1: 0.0,
            a2: 0.0,
            x1_l: 0.0,
            x2_l: 0.0,
            y1_l: 0.0,
            y2_l: 0.0,
            x1_r: 0.0,
            x2_r: 0.0,
            y1_r: 0.0,
            y2_r: 0.0,
        }
    }

    pub fn configure(&mut self, sample_rate: i32, shelf_freq_hz: f64, max_duck_db: f64) {
        self.sample_rate = sample_rate.max(8000);
        let a_val = 10.0_f64.powf(max_duck_db / 20.0).sqrt();
        let omega = 2.0 * PI * shelf_freq_hz / self.sample_rate as f64;
        let sin_omega = omega.sin();
        let cos_omega = omega.cos();
        let alpha = sin_omega / 2.0 * 2.0_f64.sqrt();
        let two_sqrt_a_alpha = 2.0 * a_val.sqrt() * alpha;
        let a_plus_1 = a_val + 1.0;
        let a_minus_1 = a_val - 1.0;

        let rb0 = a_val * (a_plus_1 - a_minus_1 * cos_omega + two_sqrt_a_alpha);
        let rb1 = 2.0 * a_val * (a_minus_1 - a_plus_1 * cos_omega);
        let rb2 = a_val * (a_plus_1 - a_minus_1 * cos_omega - two_sqrt_a_alpha);
        let ra0 = a_plus_1 + a_minus_1 * cos_omega + two_sqrt_a_alpha;
        let ra1 = -2.0 * (a_minus_1 + a_plus_1 * cos_omega);
        let ra2 = a_plus_1 + a_minus_1 * cos_omega - two_sqrt_a_alpha;

        if ra0 != 0.0 {
            self.b0 = rb0 / ra0;
            self.b1 = rb1 / ra0;
            self.b2 = rb2 / ra0;
            self.a1 = ra1 / ra0;
            self.a2 = ra2 / ra0;
        }
    }

    pub fn flush(&mut self) {
        self.x1_l = 0.0;
        self.x2_l = 0.0;
        self.y1_l = 0.0;
        self.y2_l = 0.0;
        self.x1_r = 0.0;
        self.x2_r = 0.0;
        self.y1_r = 0.0;
        self.y2_r = 0.0;
        self.current_mix = 0.0;
    }

    pub fn process_pcm16(
        &mut self,
        target_mix: f32,
        channels: i32,
        input: &[i16],
        output: &mut [i16],
    ) {
        let len = input.len().min(output.len());
        let ease = ((1000.0 / (MIX_EASE_MS * self.sample_rate as f64)) as f32).clamp(0.0, 1.0);
        let target = target_mix.clamp(0.0, 1.0);

        match channels {
            1 => {
                for i in 0..len {
                    self.current_mix += (target - self.current_mix) * ease;
                    let inp = input[i] as f64 / 32768.0;
                    let filtered = self.b0 * inp + self.b1 * self.x1_l + self.b2 * self.x2_l
                        - self.a1 * self.y1_l
                        - self.a2 * self.y2_l;
                    self.x2_l = self.x1_l;
                    self.x1_l = inp;
                    self.y2_l = self.y1_l;
                    self.y1_l = filtered;
                    let out = inp + (filtered - inp) * self.current_mix as f64;
                    output[i] = (out * 32768.0).clamp(-32768.0, 32767.0) as i16;
                }
            }
            2 => {
                let frames = len / 2;
                for frame in 0..frames {
                    let idx = frame * 2;
                    self.current_mix += (target - self.current_mix) * ease;
                    let mix = self.current_mix as f64;

                    let in_l = input[idx] as f64 / 32768.0;
                    let filtered_l = self.b0 * in_l + self.b1 * self.x1_l + self.b2 * self.x2_l
                        - self.a1 * self.y1_l
                        - self.a2 * self.y2_l;
                    self.x2_l = self.x1_l;
                    self.x1_l = in_l;
                    self.y2_l = self.y1_l;
                    self.y1_l = filtered_l;
                    let out_l = in_l + (filtered_l - in_l) * mix;

                    let in_r = input[idx + 1] as f64 / 32768.0;
                    let filtered_r = self.b0 * in_r + self.b1 * self.x1_r + self.b2 * self.x2_r
                        - self.a1 * self.y1_r
                        - self.a2 * self.y2_r;
                    self.x2_r = self.x1_r;
                    self.x1_r = in_r;
                    self.y2_r = self.y1_r;
                    self.y1_r = filtered_r;
                    let out_r = in_r + (filtered_r - in_r) * mix;

                    output[idx] = (out_l * 32768.0).clamp(-32768.0, 32767.0) as i16;
                    output[idx + 1] = (out_r * 32768.0).clamp(-32768.0, 32767.0) as i16;
                }
            }
            _ => {
                output[..len].copy_from_slice(&input[..len]);
            }
        }
    }
}
