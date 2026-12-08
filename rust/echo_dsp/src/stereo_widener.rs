#[inline]
pub fn process_stereo_widener_pcm16(
    width: f32,
    channels: i32,
    input: &[i16],
    output: &mut [i16],
) {
    let len = input.len().min(output.len());
    if channels != 2 {
        output[..len].copy_from_slice(&input[..len]);
        return;
    }

    let w = width.clamp(1.0, 2.0) as f64;
    let frames = len / 2;
    for frame in 0..frames {
        let idx = frame * 2;
        let left = input[idx] as f64;
        let right = input[idx + 1] as f64;

        let mid = (left + right) * 0.5;
        let side = (left - right) * 0.5 * w;

        let mut out_left = mid + side;
        let mut out_right = mid - side;

        let peak = out_left.abs().max(out_right.abs());
        if peak > 32767.0 {
            let scale = 32767.0 / peak;
            out_left *= scale;
            out_right *= scale;
        }

        output[idx] = out_left as i16;
        output[idx + 1] = out_right as i16;
    }
}
