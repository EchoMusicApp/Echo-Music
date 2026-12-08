pub mod descriptor_parser;
pub mod spsc_ring_buffer;
pub mod usb_stream_engine;

use descriptor_parser::parse_descriptors;
use jni::objects::{JByteArray, JObject, JValue};
use jni::sys::{jboolean, jdouble, jint, jlong, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use spsc_ring_buffer::{SpscRingBuffer, DEFAULT_CAPACITY};
use std::sync::{Mutex, OnceLock};
use usb_stream_engine::UsbStreamEngine;

const NATIVE_DRIVER_VERSION: &str = "1.0.0-usbaudio";

static TEST_RING_BUFFER: OnceLock<SpscRingBuffer> = OnceLock::new();
static STREAM_ENGINE: OnceLock<Mutex<UsbStreamEngine>> = OnceLock::new();

fn test_ring_buffer() -> &'static SpscRingBuffer {
    TEST_RING_BUFFER.get_or_init(|| SpscRingBuffer::new(DEFAULT_CAPACITY))
}

fn stream_engine() -> &'static Mutex<UsbStreamEngine> {
    STREAM_ENGINE.get_or_init(|| Mutex::new(UsbStreamEngine::new()))
}

#[no_mangle]
pub extern "system" fn Java_echo_music_usbaudio_UsbAudioDriver_nativeGetVersion(
    env: JNIEnv,
    _thiz: JObject,
) -> jstring {
    env.new_string(NATIVE_DRIVER_VERSION)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_echo_music_usbaudio_UsbAudioDriver_nativeTestRingBufferWrite(
    env: JNIEnv,
    _thiz: JObject,
    data: JByteArray,
) -> jint {
    if data.is_null() {
        return 0;
    }
    let Ok(bytes) = env.convert_byte_array(&data) else {
        return 0;
    };
    test_ring_buffer().write(&bytes) as jint
}

#[no_mangle]
pub extern "system" fn Java_echo_music_usbaudio_UsbAudioDriver_nativeTestRingBufferRead<'a>(
    env: JNIEnv<'a>,
    _thiz: JObject<'a>,
    size: jint,
) -> JByteArray<'a> {
    if size <= 0 {
        return env
            .new_byte_array(0)
            .unwrap_or_else(|_| JByteArray::default());
    }
    let mut temp = vec![0u8; size as usize];
    let read_bytes = test_ring_buffer().read(&mut temp);
    let Ok(arr) = env.new_byte_array(read_bytes as i32) else {
        return JByteArray::default();
    };
    if read_bytes > 0 {
        let signed: &[i8] =
            unsafe { std::slice::from_raw_parts(temp.as_ptr() as *const i8, read_bytes) };
        let _ = env.set_byte_array_region(&arr, 0, signed);
    }
    arr
}

#[no_mangle]
pub extern "system" fn Java_echo_music_usbaudio_UsbAudioDriver_nativeTestRingBufferFlush(
    _env: JNIEnv,
    _thiz: JObject,
) {
    test_ring_buffer().flush();
}

#[no_mangle]
pub extern "system" fn Java_echo_music_usbaudio_UsbAudioDriver_nativeParseDescriptors<'a>(
    mut env: JNIEnv<'a>,
    _thiz: JObject<'a>,
    descriptors: JByteArray<'a>,
) -> JObject<'a> {
    let bytes = if descriptors.is_null() {
        Vec::new()
    } else {
        env.convert_byte_array(&descriptors).unwrap_or_default()
    };
    let caps = parse_descriptors(&bytes);

    let Ok(list_cls) = env.find_class("java/util/ArrayList") else {
        return JObject::null();
    };
    let Ok(int_cls) = env.find_class("java/lang/Integer") else {
        return JObject::null();
    };
    let Ok(dac_fmt_cls) = env.find_class("echo/music/usbaudio/model/DacFormat") else {
        return JObject::null();
    };
    let Ok(caps_cls) = env.find_class("echo/music/usbaudio/model/DacCapabilities") else {
        return JObject::null();
    };

    let Ok(formats_list) = env.new_object(&list_cls, "()V", &[]) else {
        return JObject::null();
    };

    for fmt in &caps.supported_formats {
        let Ok(rates_list) = env.new_object(&list_cls, "()V", &[]) else {
            return JObject::null();
        };
        for &r in &fmt.sample_rates {
            if let Ok(rate_obj) =
                env.call_static_method(&int_cls, "valueOf", "(I)Ljava/lang/Integer;", &[JValue::Int(r as i32)])
            {
                if let Ok(obj) = rate_obj.l() {
                    let _ = env.call_method(&rates_list, "add", "(Ljava/lang/Object;)Z", &[JValue::Object(&obj)]);
                }
            }
        }

        let sync_ep_obj = if let Some(ep) = fmt.sync_endpoint_address {
            match env.call_static_method(
                &int_cls,
                "valueOf",
                "(I)Ljava/lang/Integer;",
                &[JValue::Int(ep as i32)],
            ) {
                Ok(v) => v.l().unwrap_or_else(|_| JObject::null()),
                Err(_) => JObject::null(),
            }
        } else {
            JObject::null()
        };

        if let Ok(fmt_obj) = env.new_object(
            &dac_fmt_cls,
            "(IIILjava/lang/Integer;IIILjava/util/List;)V",
            &[
                JValue::Int(fmt.interface_number as i32),
                JValue::Int(fmt.alt_setting as i32),
                JValue::Int(fmt.endpoint_address as i32),
                JValue::Object(&sync_ep_obj),
                JValue::Int(fmt.bit_depth as i32),
                JValue::Int(fmt.subslot_bytes as i32),
                JValue::Int(fmt.channels as i32),
                JValue::Object(&rates_list),
            ],
        ) {
            let _ = env.call_method(
                &formats_list,
                "add",
                "(Ljava/lang/Object;)Z",
                &[JValue::Object(&fmt_obj)],
            );
        }
    }

    let Ok(sample_rates_list) = env.new_object(&list_cls, "()V", &[]) else {
        return JObject::null();
    };
    for &r in &caps.supported_sample_rates {
        if let Ok(rate_obj) =
            env.call_static_method(&int_cls, "valueOf", "(I)Ljava/lang/Integer;", &[JValue::Int(r as i32)])
        {
            if let Ok(obj) = rate_obj.l() {
                let _ = env.call_method(
                    &sample_rates_list,
                    "add",
                    "(Ljava/lang/Object;)Z",
                    &[JValue::Object(&obj)],
                );
            }
        }
    }

    let clock_id_obj = if let Some(cid) = caps.clock_source_id {
        match env.call_static_method(
            &int_cls,
            "valueOf",
            "(I)Ljava/lang/Integer;",
            &[JValue::Int(cid as i32)],
        ) {
            Ok(v) => v.l().unwrap_or_else(|_| JObject::null()),
            Err(_) => JObject::null(),
        }
    } else {
        JObject::null()
    };

    let vol_fu_obj = if let Some(fid) = caps.volume_feature_unit_id {
        match env.call_static_method(
            &int_cls,
            "valueOf",
            "(I)Ljava/lang/Integer;",
            &[JValue::Int(fid as i32)],
        ) {
            Ok(v) => v.l().unwrap_or_else(|_| JObject::null()),
            Err(_) => JObject::null(),
        }
    } else {
        JObject::null()
    };

    match env.new_object(
        &caps_cls,
        "(ILjava/util/List;Ljava/util/List;Ljava/lang/Integer;ZLjava/lang/Integer;FFF)V",
        &[
            JValue::Int(caps.uac_version),
            JValue::Object(&formats_list),
            JValue::Object(&sample_rates_list),
            JValue::Object(&clock_id_obj),
            JValue::Bool(if caps.has_hardware_volume { JNI_TRUE } else { JNI_FALSE }),
            JValue::Object(&vol_fu_obj),
            JValue::Float(caps.min_volume_db),
            JValue::Float(caps.max_volume_db),
            JValue::Float(caps.volume_res_db),
        ],
    ) {
        Ok(obj) => obj,
        Err(_) => JObject::null(),
    }
}

#[no_mangle]
pub extern "system" fn Java_echo_music_usbaudio_UsbAudioDriver_nativeCalculateNominalPacketSamples(
    _env: JNIEnv,
    _thiz: JObject,
    sample_rate: jint,
) -> jint {
    UsbStreamEngine::calculate_nominal_packet_samples(sample_rate.max(0) as u32) as jint
}

#[allow(clippy::too_many_arguments)]
#[no_mangle]
pub extern "system" fn Java_echo_music_usbaudio_UsbAudioDriver_nativeStartStream(
    _env: JNIEnv,
    _thiz: JObject,
    fd: jint,
    interface_number: jint,
    alt_setting: jint,
    data_ep: jint,
    sync_ep: jint,
    sample_rate: jint,
    bit_depth: jint,
    channels: jint,
) -> jint {
    let Ok(mut engine) = stream_engine().lock() else {
        return -1;
    };
    engine.start_stream(
        fd,
        interface_number,
        alt_setting,
        data_ep,
        sync_ep,
        sample_rate.max(0) as u32,
        bit_depth.max(0) as u32,
        channels.max(0) as u32,
    )
}

#[no_mangle]
pub extern "system" fn Java_echo_music_usbaudio_UsbAudioDriver_nativeGetAvailableWrite(
    _env: JNIEnv,
    _thiz: JObject,
) -> jint {
    let Ok(engine) = stream_engine().lock() else {
        return 0;
    };
    engine.available_write() as jint
}

#[no_mangle]
pub extern "system" fn Java_echo_music_usbaudio_UsbAudioDriver_nativeStopStream(
    _env: JNIEnv,
    _thiz: JObject,
) -> jint {
    let Ok(mut engine) = stream_engine().lock() else {
        return -1;
    };
    engine.stop_stream()
}

#[no_mangle]
pub extern "system" fn Java_echo_music_usbaudio_UsbAudioDriver_nativeWriteAudio(
    env: JNIEnv,
    _thiz: JObject,
    buffer: JByteArray,
    size: jint,
) -> jint {
    if buffer.is_null() || size <= 0 {
        return 0;
    }
    let Ok(bytes) = env.convert_byte_array(&buffer) else {
        return 0;
    };
    let to_write = bytes.len().min(size as usize);
    if to_write == 0 {
        return 0;
    }
    let Ok(engine) = stream_engine().lock() else {
        return 0;
    };
    engine.write_audio(&bytes[..to_write]) as jint
}

#[no_mangle]
pub extern "system" fn Java_echo_music_usbaudio_UsbAudioDriver_nativeSetVolumeMultiplier(
    _env: JNIEnv,
    _thiz: JObject,
    multiplier: jdouble,
) {
    if let Ok(engine) = stream_engine().lock() {
        engine.set_volume_multiplier(multiplier);
    }
}

#[no_mangle]
pub extern "system" fn Java_echo_music_usbaudio_UsbAudioDriver_nativeFlushStream(
    _env: JNIEnv,
    _thiz: JObject,
) {
    if let Ok(engine) = stream_engine().lock() {
        engine.flush();
    }
}

#[no_mangle]
pub extern "system" fn Java_echo_music_usbaudio_UsbAudioDriver_nativeGetFramesPlayed(
    _env: JNIEnv,
    _thiz: JObject,
) -> jlong {
    let Ok(engine) = stream_engine().lock() else {
        return 0;
    };
    engine.get_frames_played() as jlong
}

#[no_mangle]
pub extern "system" fn Java_echo_music_usbaudio_UsbAudioDriver_nativeHasPendingData(
    _env: JNIEnv,
    _thiz: JObject,
) -> jboolean {
    let Ok(engine) = stream_engine().lock() else {
        return JNI_FALSE;
    };
    if engine.has_pending_data() {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}
