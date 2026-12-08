use std::f64::consts::PI;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(i32)]
pub enum FilterType {
    Pk = 0,
    Lsc = 1,
    Hsc = 2,
}

impl FilterType {
    pub fn from_i32(v: i32) -> Self {
        match v {
            1 => FilterType::Lsc,
            2 => FilterType::Hsc,
            _ => FilterType::Pk,
        }
    }
}

#[derive(Debug, Clone)]
pub struct BiquadFilter {
    pub a0: f64,
    pub a1: f64,
    pub a2: f64,
    pub b0: f64,
    pub b1: f64,
    pub b2: f64,
    x1_l: f64,
    x2_l: f64,
    y1_l: f64,
    y2_l: f64,
    x1_r: f64,
    x2_r: f64,
    y1_r: f64,
    y2_r: f64,
}

impl BiquadFilter {
    pub fn new(sample_rate: i32, frequency: f64, gain: f64, q: f64, filter_type: FilterType) -> Self {
        let mut f = Self {
            a0: 1.0,
            a1: 0.0,
            a2: 0.0,
            b0: 1.0,
            b1: 0.0,
            b2: 0.0,
            x1_l: 0.0,
            x2_l: 0.0,
            y1_l: 0.0,
            y2_l: 0.0,
            x1_r: 0.0,
            x2_r: 0.0,
            y1_r: 0.0,
            y2_r: 0.0,
        };
        f.calculate_coefficients(sample_rate, frequency, gain, q, filter_type);
        f
    }

    fn calculate_coefficients(
        &mut self,
        sample_rate: i32,
        frequency: f64,
        gain: f64,
        q: f64,
        filter_type: FilterType,
    ) {
        let safe_sr = if sample_rate >= 22 { sample_rate as f64 } else { 44100.0 };
        let safe_freq = frequency.clamp(10.0, (safe_sr / 2.0) - 1.0);
        let safe_q = if q.is_finite() && q > 0.0 { q } else { 1.41 };

        match filter_type {
            FilterType::Pk => {
                let a = 10.0_f64.powf(gain / 40.0);
                let omega = 2.0 * PI * safe_freq / safe_sr;
                let sin_omega = omega.sin();
                let cos_omega = omega.cos();
                let alpha = sin_omega / (2.0 * safe_q);

                self.b0 = 1.0 + alpha * a;
                self.b1 = -2.0 * cos_omega;
                self.b2 = 1.0 - alpha * a;
                self.a0 = 1.0 + alpha / a;
                self.a1 = -2.0 * cos_omega;
                self.a2 = 1.0 - alpha / a;
            }
            FilterType::Lsc => {
                let a = 10.0_f64.powf(gain / 20.0).sqrt();
                let omega = 2.0 * PI * safe_freq / safe_sr;
                let sin_omega = omega.sin();
                let cos_omega = omega.cos();
                let alpha = sin_omega / 2.0 * 2.0_f64.sqrt();
                let two_sqrt_a_alpha = 2.0 * a.sqrt() * alpha;
                let a_plus_1 = a + 1.0;
                let a_minus_1 = a - 1.0;

                self.b0 = a * (a_plus_1 - a_minus_1 * cos_omega + two_sqrt_a_alpha);
                self.b1 = 2.0 * a * (a_minus_1 - a_plus_1 * cos_omega);
                self.b2 = a * (a_plus_1 - a_minus_1 * cos_omega - two_sqrt_a_alpha);
                self.a0 = a_plus_1 + a_minus_1 * cos_omega + two_sqrt_a_alpha;
                self.a1 = -2.0 * (a_minus_1 + a_plus_1 * cos_omega);
                self.a2 = a_plus_1 + a_minus_1 * cos_omega - two_sqrt_a_alpha;
            }
            FilterType::Hsc => {
                let a = 10.0_f64.powf(gain / 20.0).sqrt();
                let omega = 2.0 * PI * safe_freq / safe_sr;
                let sin_omega = omega.sin();
                let cos_omega = omega.cos();
                let alpha = sin_omega / 2.0 * 2.0_f64.sqrt();
                let two_sqrt_a_alpha = 2.0 * a.sqrt() * alpha;
                let a_plus_1 = a + 1.0;
                let a_minus_1 = a - 1.0;

                self.b0 = a * (a_plus_1 + a_minus_1 * cos_omega + two_sqrt_a_alpha);
                self.b1 = -2.0 * a * (a_minus_1 + a_plus_1 * cos_omega);
                self.b2 = a * (a_plus_1 + a_minus_1 * cos_omega - two_sqrt_a_alpha);
                self.a0 = a_plus_1 - a_minus_1 * cos_omega + two_sqrt_a_alpha;
                self.a1 = 2.0 * (a_minus_1 - a_plus_1 * cos_omega);
                self.a2 = a_plus_1 - a_minus_1 * cos_omega - two_sqrt_a_alpha;
            }
        }

        if self.a0 != 0.0 {
            self.b0 /= self.a0;
            self.b1 /= self.a0;
            self.b2 /= self.a0;
            self.a1 /= self.a0;
            self.a2 /= self.a0;
            self.a0 = 1.0;
        }
    }

    #[inline]
    pub fn process_sample(&mut self, input: f64) -> f64 {
        let output = self.b0 * input + self.b1 * self.x1_l + self.b2 * self.x2_l
            - self.a1 * self.y1_l
            - self.a2 * self.y2_l;
        self.x2_l = self.x1_l;
        self.x1_l = input;
        self.y2_l = self.y1_l;
        self.y1_l = output;
        output
    }

    #[inline]
    pub fn process_stereo(&mut self, input_l: f64, input_r: f64) -> (f64, f64) {
        let out_l = self.b0 * input_l + self.b1 * self.x1_l + self.b2 * self.x2_l
            - self.a1 * self.y1_l
            - self.a2 * self.y2_l;
        self.x2_l = self.x1_l;
        self.x1_l = input_l;
        self.y2_l = self.y1_l;
        self.y1_l = out_l;

        let out_r = self.b0 * input_r + self.b1 * self.x1_r + self.b2 * self.x2_r
            - self.a1 * self.y1_r
            - self.a2 * self.y2_r;
        self.x2_r = self.x1_r;
        self.x1_r = input_r;
        self.y2_r = self.y1_r;
        self.y1_r = out_r;

        (out_l, out_r)
    }

    pub fn reset(&mut self) {
        self.x1_l = 0.0;
        self.x2_l = 0.0;
        self.y1_l = 0.0;
        self.y2_l = 0.0;
        self.x1_r = 0.0;
        self.x2_r = 0.0;
        self.y1_r = 0.0;
        self.y2_r = 0.0;
    }
}

pub struct EqualizerEngine {
    pub filters: Vec<BiquadFilter>,
    pub preamp_gain: f64,
}

impl EqualizerEngine {
    pub fn new() -> Self {
        Self {
            filters: Vec::new(),
            preamp_gain: 1.0,
        }
    }

    pub fn configure_bands(
        &mut self,
        sample_rate: i32,
        preamp_db: f64,
        freqs: &[f64],
        gains: &[f64],
        qs: &[f64],
        types: &[i32],
    ) {
        self.preamp_gain = 10.0_f64.powf(preamp_db / 20.0);
        self.filters.clear();
        let count = freqs.len().min(gains.len()).min(qs.len()).min(types.len());
        let nyquist = sample_rate as f64 / 2.0;
        for i in 0..count {
            if freqs[i] < nyquist {
                self.filters.push(BiquadFilter::new(
                    sample_rate,
                    freqs[i],
                    gains[i],
                    qs[i],
                    FilterType::from_i32(types[i]),
                ));
            }
        }
    }

    pub fn reset(&mut self) {
        for f in &mut self.filters {
            f.reset();
        }
    }

    pub fn process_pcm16(&mut self, channels: i32, input: &[i16], output: &mut [i16]) {
        let len = input.len().min(output.len());
        match channels {
            1 => {
                for i in 0..len {
                    let mut s = input[i] as f64 / 32768.0;
                    for f in &mut self.filters {
                        s = f.process_sample(s);
                    }
                    s *= self.preamp_gain;
                    output[i] = (s * 32768.0).clamp(-32768.0, 32767.0) as i16;
                }
            }
            2 => {
                let frames = len / 2;
                for frame in 0..frames {
                    let idx = frame * 2;
                    let mut l = input[idx] as f64 / 32768.0;
                    let mut r = input[idx + 1] as f64 / 32768.0;
                    for f in &mut self.filters {
                        let (nl, nr) = f.process_stereo(l, r);
                        l = nl;
                        r = nr;
                    }
                    l *= self.preamp_gain;
                    r *= self.preamp_gain;
                    output[idx] = (l * 32768.0).clamp(-32768.0, 32767.0) as i16;
                    output[idx + 1] = (r * 32768.0).clamp(-32768.0, 32767.0) as i16;
                }
            }
            _ => {
                output[..len].copy_from_slice(&input[..len]);
            }
        }
    }
}
