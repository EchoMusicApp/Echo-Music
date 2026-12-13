pub mod automix_duck;
pub mod biquad;
pub mod spatial_reverb;
pub mod stereo_widener;

use automix_duck::AutomixDuckEngine;
use biquad::EqualizerEngine;
use jni::objects::{JByteBuffer, JClass, JDoubleArray, JIntArray};
use jni::sys::{jboolean, jdouble, jfloat, jint, jlong, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use spatial_reverb::SpatialReverbEngine;
use stereo_widener::process_stereo_widener_pcm16;

unsafe fn direct_i16_slice<'a>(
    env: &JNIEnv<'a>,
    buf: &JByteBuffer<'a>,
    byte_offset: jint,
    byte_len: jint,
) -> Option<&'a [i16]> {
    if byte_len <= 0 {
        return None;
    }
    let ptr = env.get_direct_buffer_address(buf).ok()?;
    let ptr = ptr.add(byte_offset.max(0) as usize) as *const i16;
    Some(std::slice::from_raw_parts(ptr, (byte_len as usize) / 2))
}

unsafe fn direct_i16_slice_mut<'a>(
    env: &JNIEnv<'a>,
    buf: &JByteBuffer<'a>,
    byte_offset: jint,
    byte_len: jint,
) -> Option<&'a mut [i16]> {
    if byte_len <= 0 {
        return None;
    }
    let ptr = env.get_direct_buffer_address(buf).ok()?;
    let ptr = ptr.add(byte_offset.max(0) as usize) as *mut i16;
    Some(std::slice::from_raw_parts_mut(ptr, (byte_len as usize) / 2))
}

// ── EqualizerEngine JNI ──────────────────────────────────────────────────────

#[no_mangle]
pub extern "system" fn Java_echo_music_dsp_core_NativeDspBridge_nativeEqCreate(
    _env: JNIEnv,
    _class: JClass,
) -> jlong {
    Box::into_raw(Box::new(EqualizerEngine::new())) as jlong
}

#[no_mangle]
pub extern "system" fn Java_echo_music_dsp_core_NativeDspBridge_nativeEqDestroy(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle != 0 {
        unsafe {
            drop(Box::from_raw(handle as *mut EqualizerEngine));
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_echo_music_dsp_core_NativeDspBridge_nativeEqConfigure(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    sample_rate: jint,
    preamp_db: jdouble,
    freqs: JDoubleArray,
    gains: JDoubleArray,
    qs: JDoubleArray,
    types: JIntArray,
) {
    if handle == 0 {
        return;
    }
    let engine = unsafe { &mut *(handle as *mut EqualizerEngine) };

    let len = env.get_array_length(&freqs).unwrap_or(0).max(0) as usize;
    let mut f_vec = vec![0.0_f64; len];
    let mut g_vec = vec![0.0_f64; len];
    let mut q_vec = vec![0.0_f64; len];
    let mut t_vec = vec![0_i32; len];

    if len > 0 {
        let _ = env.get_double_array_region(&freqs, 0, &mut f_vec);
        let _ = env.get_double_array_region(&gains, 0, &mut g_vec);
        let _ = env.get_double_array_region(&qs, 0, &mut q_vec);
        let _ = env.get_int_array_region(&types, 0, &mut t_vec);
    }

    engine.configure_bands(sample_rate, preamp_db, &f_vec, &g_vec, &q_vec, &t_vec);
}

#[no_mangle]
pub extern "system" fn Java_echo_music_dsp_core_NativeDspBridge_nativeEqReset(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle != 0 {
        let engine = unsafe { &mut *(handle as *mut EqualizerEngine) };
        engine.reset();
    }
}

#[no_mangle]
pub extern "system" fn Java_echo_music_dsp_core_NativeDspBridge_nativeEqProcessPcm16(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    channels: jint,
    input_buf: JByteBuffer,
    input_offset: jint,
    input_bytes: jint,
    output_buf: JByteBuffer,
) -> jboolean {
    if handle == 0 {
        return JNI_FALSE;
    }
    let engine = unsafe { &mut *(handle as *mut EqualizerEngine) };
    unsafe {
        let Some(input) = direct_i16_slice(&env, &input_buf, input_offset, input_bytes) else {
            return JNI_FALSE;
        };
        let Some(output) = direct_i16_slice_mut(&env, &output_buf, 0, input_bytes) else {
            return JNI_FALSE;
        };
        engine.process_pcm16(channels, input, output);
    }
    JNI_TRUE
}

// ── StereoWidener JNI ────────────────────────────────────────────────────────

#[no_mangle]
pub extern "system" fn Java_echo_music_dsp_core_NativeDspBridge_nativeStereoWidenerProcessPcm16(
    env: JNIEnv,
    _class: JClass,
    width: jfloat,
    channels: jint,
    input_buf: JByteBuffer,
    input_offset: jint,
    input_bytes: jint,
    output_buf: JByteBuffer,
) -> jboolean {
    unsafe {
        let Some(input) = direct_i16_slice(&env, &input_buf, input_offset, input_bytes) else {
            return JNI_FALSE;
        };
        let Some(output) = direct_i16_slice_mut(&env, &output_buf, 0, input_bytes) else {
            return JNI_FALSE;
        };
        process_stereo_widener_pcm16(width, channels, input, output);
    }
    JNI_TRUE
}

// ── SpatialReverb JNI ────────────────────────────────────────────────────────

#[no_mangle]
pub extern "system" fn Java_echo_music_dsp_core_NativeDspBridge_nativeReverbCreate(
    _env: JNIEnv,
    _class: JClass,
) -> jlong {
    Box::into_raw(Box::new(SpatialReverbEngine::new())) as jlong
}

#[no_mangle]
pub extern "system" fn Java_echo_music_dsp_core_NativeDspBridge_nativeReverbDestroy(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle != 0 {
        unsafe {
            drop(Box::from_raw(handle as *mut SpatialReverbEngine));
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_echo_music_dsp_core_NativeDspBridge_nativeReverbConfigure(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    sample_rate: jint,
) {
    if handle != 0 {
        let engine = unsafe { &mut *(handle as *mut SpatialReverbEngine) };
        engine.configure(sample_rate);
    }
}

#[no_mangle]
pub extern "system" fn Java_echo_music_dsp_core_NativeDspBridge_nativeReverbFlush(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle != 0 {
        let engine = unsafe { &mut *(handle as *mut SpatialReverbEngine) };
        engine.flush();
    }
}

#[no_mangle]
pub extern "system" fn Java_echo_music_dsp_core_NativeDspBridge_nativeReverbProcessPcm16(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    reverb_on: jboolean,
    room_size: jfloat,
    wet: jfloat,
    damping: jfloat,
    spatial_on: jboolean,
    spatial_speed_hz: jfloat,
    spatial_depth: jfloat,
    input_buf: JByteBuffer,
    input_offset: jint,
    input_bytes: jint,
    output_buf: JByteBuffer,
) -> jboolean {
    if handle == 0 {
        return JNI_FALSE;
    }
    let engine = unsafe { &mut *(handle as *mut SpatialReverbEngine) };
    unsafe {
        let Some(input) = direct_i16_slice(&env, &input_buf, input_offset, input_bytes) else {
            return JNI_FALSE;
        };
        let Some(output) = direct_i16_slice_mut(&env, &output_buf, 0, input_bytes) else {
            return JNI_FALSE;
        };
        engine.process_pcm16(
            reverb_on == JNI_TRUE,
            room_size,
            wet,
            damping,
            spatial_on == JNI_TRUE,
            spatial_speed_hz,
            spatial_depth,
            input,
            output,
        );
    }
    JNI_TRUE
}

// ── AutomixDuck JNI ──────────────────────────────────────────────────────────

#[no_mangle]
pub extern "system" fn Java_echo_music_dsp_core_NativeDspBridge_nativeDuckCreate(
    _env: JNIEnv,
    _class: JClass,
) -> jlong {
    Box::into_raw(Box::new(AutomixDuckEngine::new())) as jlong
}

#[no_mangle]
pub extern "system" fn Java_echo_music_dsp_core_NativeDspBridge_nativeDuckDestroy(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle != 0 {
        unsafe {
            drop(Box::from_raw(handle as *mut AutomixDuckEngine));
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_echo_music_dsp_core_NativeDspBridge_nativeDuckConfigure(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    sample_rate: jint,
    shelf_freq_hz: jdouble,
    max_duck_db: jdouble,
) {
    if handle != 0 {
        let engine = unsafe { &mut *(handle as *mut AutomixDuckEngine) };
        engine.configure(sample_rate, shelf_freq_hz, max_duck_db);
    }
}

#[no_mangle]
pub extern "system" fn Java_echo_music_dsp_core_NativeDspBridge_nativeDuckFlush(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle != 0 {
        let engine = unsafe { &mut *(handle as *mut AutomixDuckEngine) };
        engine.flush();
    }
}

#[no_mangle]
pub extern "system" fn Java_echo_music_dsp_core_NativeDspBridge_nativeDuckProcessPcm16(
    env: JNIEnv,
    _class: JClass,
    handle: jlong,
    target_mix: jfloat,
    channels: jint,
    input_buf: JByteBuffer,
    input_offset: jint,
    input_bytes: jint,
    output_buf: JByteBuffer,
) -> jboolean {
    if handle == 0 {
        return JNI_FALSE;
    }
    let engine = unsafe { &mut *(handle as *mut AutomixDuckEngine) };
    unsafe {
        let Some(input) = direct_i16_slice(&env, &input_buf, input_offset, input_bytes) else {
            return JNI_FALSE;
        };
        let Some(output) = direct_i16_slice_mut(&env, &output_buf, 0, input_bytes) else {
            return JNI_FALSE;
        };
        engine.process_pcm16(target_mix, channels, input, output);
    }
    JNI_TRUE
}
