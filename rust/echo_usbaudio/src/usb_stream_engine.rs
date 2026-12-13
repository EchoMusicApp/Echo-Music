use crate::spsc_ring_buffer::{SpscRingBuffer, DEFAULT_CAPACITY};
use std::ffi::c_void;
use std::mem::size_of;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Mutex};
use std::thread::{self, JoinHandle};

pub const NUM_URBS: usize = 8;
pub const PACKETS_PER_URB: usize = 8;
pub const MICROFRAMES_PER_SEC: u32 = 8000;

const USBDEVFS_URB_TYPE_ISO: u8 = 0;

#[repr(C)]
struct UsbdevfsCtrltransfer {
    b_request_type: u8,
    b_request: u8,
    w_value: u16,
    w_index: u16,
    w_length: u16,
    timeout: u32,
    data: *mut c_void,
}

#[repr(C)]
struct UsbdevfsSetinterface {
    interface: u32,
    altsetting: u32,
}

#[repr(C)]
struct UsbdevfsIoctl {
    ifno: i32,
    ioctl_code: i32,
    data: *mut c_void,
}

#[repr(C)]
#[derive(Clone, Copy, Default)]
struct UsbdevfsIsoPacketDesc {
    length: u32,
    actual_length: u32,
    status: u32,
}

#[repr(C)]
struct UsbdevfsUrb {
    urb_type: u8,
    endpoint: u8,
    status: i32,
    flags: u32,
    buffer: *mut c_void,
    buffer_length: i32,
    actual_length: i32,
    start_frame: i32,
    number_of_packets: i32,
    error_count: i32,
    signr: u32,
    usercontext: *mut c_void,
}

const fn ioc(dir: u32, ty: u8, nr: u8, size: usize) -> libc::c_ulong {
    (((dir as u32) << 30) | ((size as u32) << 16) | ((ty as u32) << 8) | (nr as u32))
        as libc::c_ulong
}

const fn io(ty: u8, nr: u8) -> libc::c_ulong {
    ioc(0, ty, nr, 0)
}
const fn iow<T>(ty: u8, nr: u8) -> libc::c_ulong {
    ioc(1, ty, nr, size_of::<T>())
}
const fn ior<T>(ty: u8, nr: u8) -> libc::c_ulong {
    ioc(2, ty, nr, size_of::<T>())
}
const fn iowr<T>(ty: u8, nr: u8) -> libc::c_ulong {
    ioc(3, ty, nr, size_of::<T>())
}

const USBDEVFS_CONTROL: libc::c_ulong = iowr::<UsbdevfsCtrltransfer>(b'U', 0);
const USBDEVFS_SETINTERFACE: libc::c_ulong = ior::<UsbdevfsSetinterface>(b'U', 4);
const USBDEVFS_SUBMITURB: libc::c_ulong = ior::<UsbdevfsUrb>(b'U', 10);
const USBDEVFS_DISCARDURB: libc::c_ulong = io(b'U', 11);
const USBDEVFS_REAPURB: libc::c_ulong = iow::<*mut c_void>(b'U', 12);
const USBDEVFS_REAPURBNDELAY: libc::c_ulong = iow::<*mut c_void>(b'U', 13);
const USBDEVFS_CLAIMINTERFACE: libc::c_ulong = ior::<u32>(b'U', 15);
const USBDEVFS_RELEASEINTERFACE: libc::c_ulong = ior::<u32>(b'U', 16);
const USBDEVFS_IOCTL: libc::c_ulong = iowr::<UsbdevfsIoctl>(b'U', 18);
const USBDEVFS_DISCONNECT: libc::c_ulong = io(b'U', 22);
const USBDEVFS_CONNECT: libc::c_ulong = io(b'U', 23);
const USBDEVFS_GET_SPEED: libc::c_ulong = io(b'U', 31);

struct UrbContext {
    urb_storage: Vec<u8>,
    buffer: Vec<u8>,
    submitted: bool,
}

impl UrbContext {
    fn new(urb_storage_size: usize, buf_size: usize) -> Self {
        Self {
            urb_storage: vec![0u8; urb_storage_size],
            buffer: vec![0u8; buf_size],
            submitted: false,
        }
    }

    fn urb_mut(&mut self) -> &mut UsbdevfsUrb {
        unsafe { &mut *(self.urb_storage.as_mut_ptr() as *mut UsbdevfsUrb) }
    }

    fn iso_descs_mut(&mut self, count: usize) -> &mut [UsbdevfsIsoPacketDesc] {
        unsafe {
            let ptr = self
                .urb_storage
                .as_mut_ptr()
                .add(size_of::<UsbdevfsUrb>()) as *mut UsbdevfsIsoPacketDesc;
            std::slice::from_raw_parts_mut(ptr, count)
        }
    }
}

struct StreamSharedState {
    streaming: AtomicBool,
    flush_requested: AtomicBool,
    frames_played: AtomicU64,
    volume_multiplier_bits: AtomicU64,
    ring_buffer: SpscRingBuffer,
    active_urbs: Mutex<(Vec<Box<UrbContext>>, Vec<Box<UrbContext>>)>,
}

pub struct UsbStreamEngine {
    shared: Arc<StreamSharedState>,
    thread: Option<JoinHandle<()>>,
    fd: i32,
    interface_number: i32,
}

impl UsbStreamEngine {
    pub fn new() -> Self {
        Self {
            shared: Arc::new(StreamSharedState {
                streaming: AtomicBool::new(false),
                flush_requested: AtomicBool::new(false),
                frames_played: AtomicU64::new(0),
                volume_multiplier_bits: AtomicU64::new(1.0_f64.to_bits()),
                ring_buffer: SpscRingBuffer::new(DEFAULT_CAPACITY),
                active_urbs: Mutex::new((Vec::new(), Vec::new())),
            }),
            thread: None,
            fd: -1,
            interface_number: 0,
        }
    }

    pub fn calculate_nominal_packet_samples(sample_rate: u32) -> u32 {
        sample_rate / MICROFRAMES_PER_SEC
    }

    #[allow(clippy::too_many_arguments)]
    pub fn start_stream(
        &mut self,
        fd: i32,
        interface_number: i32,
        alt_setting: i32,
        data_ep: i32,
        sync_ep: i32,
        sample_rate: u32,
        bit_depth: u32,
        channels: u32,
    ) -> i32 {
        if self.shared.streaming.load(Ordering::Relaxed) {
            self.stop_stream();
        }

        self.fd = fd;
        self.interface_number = interface_number;

        if fd >= 0 && interface_number >= 0 {
            unsafe {
                let mut ctl = UsbdevfsIoctl {
                    ifno: interface_number,
                    ioctl_code: USBDEVFS_DISCONNECT as i32,
                    data: std::ptr::null_mut(),
                };
                libc::ioctl(fd, USBDEVFS_IOCTL as _, &mut ctl);

                let mut ifno = interface_number;
                if libc::ioctl(fd, USBDEVFS_CLAIMINTERFACE as _, &mut ifno) < 0 {
                    let err = std::io::Error::last_os_error().raw_os_error().unwrap_or(libc::EIO);
                    if err != libc::EBUSY {
                        return -err;
                    }
                }

                let mut setif = UsbdevfsSetinterface {
                    interface: interface_number as u32,
                    altsetting: alt_setting as u32,
                };
                if libc::ioctl(fd, USBDEVFS_SETINTERFACE as _, &mut setif) < 0 {
                    let err = std::io::Error::last_os_error().raw_os_error().unwrap_or(libc::EIO);
                    return -err;
                }

                let mut rate_bytes3 = [
                    (sample_rate & 0xFF) as u8,
                    ((sample_rate >> 8) & 0xFF) as u8,
                    ((sample_rate >> 16) & 0xFF) as u8,
                ];
                let mut ctrl = UsbdevfsCtrltransfer {
                    b_request_type: 0x22,
                    b_request: 0x01,
                    w_value: 0x0100,
                    w_index: data_ep as u16,
                    w_length: 3,
                    timeout: 1000,
                    data: rate_bytes3.as_mut_ptr() as *mut c_void,
                };
                if libc::ioctl(fd, USBDEVFS_CONTROL as _, &mut ctrl) < 0 {
                    let mut rate_bytes4 = [
                        (sample_rate & 0xFF) as u8,
                        ((sample_rate >> 8) & 0xFF) as u8,
                        ((sample_rate >> 16) & 0xFF) as u8,
                        ((sample_rate >> 24) & 0xFF) as u8,
                    ];
                    ctrl.b_request_type = 0x21;
                    ctrl.w_index = interface_number as u16;
                    ctrl.w_length = 4;
                    ctrl.data = rate_bytes4.as_mut_ptr() as *mut c_void;
                    libc::ioctl(fd, USBDEVFS_CONTROL as _, &mut ctrl);
                }
            }
        }

        let bytes_per_sample = (bit_depth + 7) / 8;
        let bytes_per_frame = bytes_per_sample * channels;

        let mut intervals_per_sec = MICROFRAMES_PER_SEC;
        if fd >= 0 {
            let speed = unsafe { libc::ioctl(fd, USBDEVFS_GET_SPEED as _) };
            if speed == 2 || speed == 1 {
                intervals_per_sec = 1000;
            }
        }

        let fractional_step = (((sample_rate as u64) << 16) / (intervals_per_sec as u64)) as u32;

        self.shared.ring_buffer.flush();
        self.shared.frames_played.store(0, Ordering::Release);
        self.shared.flush_requested.store(false, Ordering::Release);
        self.shared.streaming.store(true, Ordering::Release);

        let shared = Arc::clone(&self.shared);
        self.thread = Some(thread::spawn(move || {
            stream_loop(
                shared,
                fd,
                data_ep,
                sync_ep,
                sample_rate,
                bytes_per_sample,
                bytes_per_frame,
                intervals_per_sec,
                fractional_step,
            );
        }));

        0
    }

    pub fn stop_stream(&mut self) -> i32 {
        self.shared.streaming.store(false, Ordering::Release);
        if let Some(handle) = self.thread.take() {
            let _ = handle.join();
        }

        if self.fd >= 0 {
            if let Ok(mut guard) = self.shared.active_urbs.lock() {
                let (ref mut data_urbs, ref mut sync_urbs) = *guard;
                let mut pending = 0usize;
                for ctx in data_urbs.iter_mut() {
                    if ctx.submitted {
                        unsafe {
                            libc::ioctl(
                                self.fd,
                                USBDEVFS_DISCARDURB as _,
                                ctx.urb_mut() as *mut UsbdevfsUrb,
                            );
                        }
                        pending += 1;
                    }
                }
                for ctx in sync_urbs.iter_mut() {
                    if ctx.submitted {
                        unsafe {
                            libc::ioctl(
                                self.fd,
                                USBDEVFS_DISCARDURB as _,
                                ctx.urb_mut() as *mut UsbdevfsUrb,
                            );
                        }
                        pending += 1;
                    }
                }

                while pending > 0 {
                    let mut reaped: *mut UsbdevfsUrb = std::ptr::null_mut();
                    let res = unsafe { libc::ioctl(self.fd, USBDEVFS_REAPURB as _, &mut reaped) };
                    if res != 0 {
                        let err = std::io::Error::last_os_error().raw_os_error().unwrap_or(0);
                        if err == libc::EINTR {
                            continue;
                        }
                        break;
                    }
                    if !reaped.is_null() {
                        unsafe {
                            let uc = (*reaped).usercontext as *mut UrbContext;
                            if !uc.is_null() {
                                (*uc).submitted = false;
                            }
                        }
                    }
                    pending -= 1;
                }

                data_urbs.clear();
                sync_urbs.clear();
            }

            if self.interface_number >= 0 {
                unsafe {
                    let mut setif = UsbdevfsSetinterface {
                        interface: self.interface_number as u32,
                        altsetting: 0,
                    };
                    libc::ioctl(self.fd, USBDEVFS_SETINTERFACE as _, &mut setif);

                    let mut ifno = self.interface_number;
                    libc::ioctl(self.fd, USBDEVFS_RELEASEINTERFACE as _, &mut ifno);

                    let mut ctl = UsbdevfsIoctl {
                        ifno: self.interface_number,
                        ioctl_code: USBDEVFS_CONNECT as i32,
                        data: std::ptr::null_mut(),
                    };
                    libc::ioctl(self.fd, USBDEVFS_IOCTL as _, &mut ctl);
                }
            }
        }

        0
    }

    pub fn write_audio(&self, data: &[u8]) -> usize {
        self.shared.ring_buffer.write(data)
    }

    pub fn available_write(&self) -> usize {
        self.shared.ring_buffer.available_write()
    }

    pub fn set_volume_multiplier(&self, multiplier: f64) {
        self.shared
            .volume_multiplier_bits
            .store(multiplier.to_bits(), Ordering::Relaxed);
    }

    pub fn flush(&self) {
        if !self.shared.streaming.load(Ordering::Relaxed) {
            self.shared.ring_buffer.flush();
            self.shared.frames_played.store(0, Ordering::Release);
        } else {
            self.shared.flush_requested.store(true, Ordering::Release);
        }
    }

    pub fn get_frames_played(&self) -> u64 {
        self.shared.frames_played.load(Ordering::Relaxed)
    }

    pub fn has_pending_data(&self) -> bool {
        self.shared.ring_buffer.available_read() > 0
    }
}

impl Drop for UsbStreamEngine {
    fn drop(&mut self) {
        self.stop_stream();
    }
}

#[allow(clippy::too_many_arguments)]
fn stream_loop(
    shared: Arc<StreamSharedState>,
    fd: i32,
    data_ep: i32,
    sync_ep: i32,
    sample_rate: u32,
    bytes_per_sample: u32,
    bytes_per_frame: u32,
    intervals_per_sec: u32,
    fractional_step: u32,
) {
    unsafe {
        let mut param: libc::sched_param = std::mem::zeroed();
        param.sched_priority = 2;
        libc::pthread_setschedparam(libc::pthread_self(), libc::SCHED_FIFO, &param);
    }

    let max_samples_per_pkt = (sample_rate + intervals_per_sec - 1) / intervals_per_sec + 4;
    let max_packet_size = max_samples_per_pkt * bytes_per_frame;
    let urb_buffer_size = (max_packet_size * PACKETS_PER_URB as u32) as usize;
    let urb_storage_size =
        size_of::<UsbdevfsUrb>() + size_of::<UsbdevfsIsoPacketDesc>() * PACKETS_PER_URB;

    let mut data_urbs: Vec<Box<UrbContext>> = Vec::with_capacity(NUM_URBS);
    let mut sync_urbs: Vec<Box<UrbContext>> = Vec::new();
    let mut any_submitted = false;

    for _ in 0..NUM_URBS {
        let mut ctx = Box::new(UrbContext::new(urb_storage_size, urb_buffer_size));
        let ctx_ptr: *mut UrbContext = &mut *ctx;
        let buf_ptr = ctx.buffer.as_mut_ptr() as *mut c_void;

        {
            let u = ctx.urb_mut();
            u.urb_type = USBDEVFS_URB_TYPE_ISO;
            u.endpoint = data_ep as u8;
            u.buffer = buf_ptr;
            u.buffer_length = urb_buffer_size as i32;
            u.number_of_packets = PACKETS_PER_URB as i32;
            u.usercontext = ctx_ptr as *mut c_void;
        }
        for desc in ctx.iso_descs_mut(PACKETS_PER_URB) {
            desc.length = max_packet_size;
            desc.actual_length = 0;
            desc.status = 0;
        }

        if fd >= 0 {
            let res = unsafe { libc::ioctl(fd, USBDEVFS_SUBMITURB as _, ctx.urb_mut()) };
            if res == 0 {
                ctx.submitted = true;
                any_submitted = true;
            }
        }
        data_urbs.push(ctx);
    }

    if sync_ep > 0 {
        let sync_storage_size = size_of::<UsbdevfsUrb>() + size_of::<UsbdevfsIsoPacketDesc>();
        for _ in 0..2 {
            let mut sctx = Box::new(UrbContext::new(sync_storage_size, 4));
            let sctx_ptr: *mut UrbContext = &mut *sctx;
            let buf_ptr = sctx.buffer.as_mut_ptr() as *mut c_void;

            {
                let su = sctx.urb_mut();
                su.urb_type = USBDEVFS_URB_TYPE_ISO;
                su.endpoint = (sync_ep as u8) | 0x80;
                su.buffer = buf_ptr;
                su.buffer_length = 4;
                su.number_of_packets = 1;
                su.usercontext = sctx_ptr as *mut c_void;
            }
            for desc in sctx.iso_descs_mut(1) {
                desc.length = 4;
                desc.actual_length = 0;
                desc.status = 0;
            }
            if fd >= 0 {
                let res = unsafe { libc::ioctl(fd, USBDEVFS_SUBMITURB as _, sctx.urb_mut()) };
                if res == 0 {
                    sctx.submitted = true;
                }
            }
            sync_urbs.push(sctx);
        }
    }

    if fd >= 0 && !any_submitted {
        shared.streaming.store(false, Ordering::Release);
        return;
    }

    if let Ok(mut guard) = shared.active_urbs.lock() {
        *guard = (data_urbs, sync_urbs);
    }

    let mut fractional_accum: u32 = 0;
    let mut feedback_rate_q16: u32 = fractional_step;

    while shared.streaming.load(Ordering::Relaxed) {
        if shared.flush_requested.swap(false, Ordering::AcqRel) {
            shared.ring_buffer.flush();
            fractional_accum = 0;
            shared.frames_played.store(0, Ordering::Release);
        }

        if fd < 0 {
            unsafe { libc::usleep(1000) };
            continue;
        }

        let mut reaped_urb: *mut UsbdevfsUrb = std::ptr::null_mut();
        let ret = unsafe { libc::ioctl(fd, USBDEVFS_REAPURBNDELAY as _, &mut reaped_urb) };

        if ret == 0 && !reaped_urb.is_null() {
            let ctx = unsafe { &mut *((*reaped_urb).usercontext as *mut UrbContext) };
            ctx.submitted = false;

            let endpoint = unsafe { (*reaped_urb).endpoint };
            if sync_ep > 0 && endpoint == ((sync_ep as u8) | 0x80) {
                let raw_fb = if intervals_per_sec == 1000 {
                    let fb1014 = (ctx.buffer[0] as u32)
                        | ((ctx.buffer[1] as u32) << 8)
                        | ((ctx.buffer[2] as u32) << 16);
                    if fb1014 > 0 {
                        fb1014 << 2
                    } else {
                        0
                    }
                } else {
                    (ctx.buffer[0] as u32)
                        | ((ctx.buffer[1] as u32) << 8)
                        | ((ctx.buffer[2] as u32) << 16)
                        | ((ctx.buffer[3] as u32) << 24)
                };

                if raw_fb > 0 && fractional_step > 0 {
                    let min_fb = fractional_step * 8 / 10;
                    let max_fb = fractional_step * 12 / 10;
                    if raw_fb >= min_fb && raw_fb <= max_fb {
                        feedback_rate_q16 = raw_fb;
                    }
                }

                for desc in ctx.iso_descs_mut(1) {
                    desc.actual_length = 0;
                    desc.status = 0;
                }
                if unsafe { libc::ioctl(fd, USBDEVFS_SUBMITURB as _, reaped_urb) } == 0 {
                    ctx.submitted = true;
                }
                continue;
            }

            let mut total_length: i32 = 0;
            let mut offset = 0usize;
            let mult = f64::from_bits(shared.volume_multiplier_bits.load(Ordering::Relaxed));
            let apply_vol = (mult - 1.0).abs() > 1e-6;

            for p in 0..PACKETS_PER_URB {
                fractional_accum = fractional_accum.wrapping_add(feedback_rate_q16);
                let mut samples_to_send = fractional_accum >> 16;
                fractional_accum &= 0xFFFF;
                samples_to_send = samples_to_send.min(max_samples_per_pkt);

                let bytes_to_send = (samples_to_send * bytes_per_frame) as usize;
                let pkt_slice = &mut ctx.buffer[offset..offset + bytes_to_send];
                let read_bytes = shared.ring_buffer.read(pkt_slice);

                if bytes_per_frame > 0 {
                    shared
                        .frames_played
                        .fetch_add((read_bytes / bytes_per_frame as usize) as u64, Ordering::Relaxed);
                }

                if read_bytes < bytes_to_send {
                    pkt_slice[read_bytes..].fill(0);
                }

                if apply_vol {
                    apply_software_volume(pkt_slice, bytes_per_sample, mult);
                }

                let desc = &mut ctx.iso_descs_mut(PACKETS_PER_URB)[p];
                desc.length = bytes_to_send as u32;
                desc.actual_length = 0;
                desc.status = 0;

                offset += bytes_to_send;
                total_length += bytes_to_send as i32;
            }

            {
                let u = ctx.urb_mut();
                u.buffer_length = total_length;
                u.number_of_packets = PACKETS_PER_URB as i32;
            }

            if unsafe { libc::ioctl(fd, USBDEVFS_SUBMITURB as _, ctx.urb_mut()) } == 0 {
                ctx.submitted = true;
            }
        } else {
            unsafe { libc::usleep(if intervals_per_sec == 1000 { 1000 } else { 125 }) };
        }
    }
}

fn apply_software_volume(pkt: &mut [u8], bytes_per_sample: u32, mult: f64) {
    match bytes_per_sample {
        2 => {
            for chunk in pkt.chunks_exact_mut(2) {
                let sample = i16::from_le_bytes([chunk[0], chunk[1]]) as f64;
                let scaled = (sample * mult).clamp(-32768.0, 32767.0) as i16;
                chunk.copy_from_slice(&scaled.to_le_bytes());
            }
        }
        3 => {
            for chunk in pkt.chunks_exact_mut(3) {
                let mut sample =
                    (chunk[0] as u32) | ((chunk[1] as u32) << 8) | ((chunk[2] as u32) << 16);
                if (sample & 0x0080_0000) != 0 {
                    sample |= 0xFF00_0000;
                }
                let scaled = ((sample as i32) as f64 * mult).clamp(-8388608.0, 8388607.0) as i32;
                chunk[0] = (scaled & 0xFF) as u8;
                chunk[1] = ((scaled >> 8) & 0xFF) as u8;
                chunk[2] = ((scaled >> 16) & 0xFF) as u8;
            }
        }
        4 => {
            for chunk in pkt.chunks_exact_mut(4) {
                let sample = i32::from_le_bytes([chunk[0], chunk[1], chunk[2], chunk[3]]) as f64;
                let scaled = (sample * mult).clamp(-2147483648.0, 2147483647.0) as i32;
                chunk.copy_from_slice(&scaled.to_le_bytes());
            }
        }
        _ => {}
    }
}
