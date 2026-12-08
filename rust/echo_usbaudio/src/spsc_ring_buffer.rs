use std::cell::UnsafeCell;
use std::sync::atomic::{AtomicUsize, Ordering};

pub const DEFAULT_CAPACITY: usize = 128 * 1024;

#[repr(align(64))]
struct CachePaddedAtomicUsize(AtomicUsize);

pub struct SpscRingBuffer {
    capacity: usize,
    mask: usize,
    buffer: UnsafeCell<Vec<u8>>,
    write_index: CachePaddedAtomicUsize,
    read_index: CachePaddedAtomicUsize,
}

unsafe impl Send for SpscRingBuffer {}
unsafe impl Sync for SpscRingBuffer {}

fn next_power_of_two(val: usize) -> usize {
    if val <= 1 {
        1
    } else {
        val.next_power_of_two()
    }
}

impl SpscRingBuffer {
    pub fn new(capacity: usize) -> Self {
        let cap = next_power_of_two(capacity);
        Self {
            capacity: cap,
            mask: cap - 1,
            buffer: UnsafeCell::new(vec![0u8; cap]),
            write_index: CachePaddedAtomicUsize(AtomicUsize::new(0)),
            read_index: CachePaddedAtomicUsize(AtomicUsize::new(0)),
        }
    }

    pub fn write(&self, data: &[u8]) -> usize {
        if data.is_empty() {
            return 0;
        }
        let current_write = self.write_index.0.load(Ordering::Relaxed);
        let current_read = self.read_index.0.load(Ordering::Acquire);

        let occupied = current_write.wrapping_sub(current_read);
        let free_space = self.capacity - occupied;
        let bytes_to_write = data.len().min(free_space);
        if bytes_to_write == 0 {
            return 0;
        }

        let start_offset = current_write & self.mask;
        let first_chunk = bytes_to_write.min(self.capacity - start_offset);
        let second_chunk = bytes_to_write - first_chunk;

        unsafe {
            let buf = &mut *self.buffer.get();
            buf[start_offset..start_offset + first_chunk].copy_from_slice(&data[..first_chunk]);
            if second_chunk > 0 {
                buf[..second_chunk].copy_from_slice(&data[first_chunk..first_chunk + second_chunk]);
            }
        }

        self.write_index
            .0
            .store(current_write.wrapping_add(bytes_to_write), Ordering::Release);
        bytes_to_write
    }

    pub fn read(&self, dest: &mut [u8]) -> usize {
        if dest.is_empty() {
            return 0;
        }
        let current_read = self.read_index.0.load(Ordering::Relaxed);
        let current_write = self.write_index.0.load(Ordering::Acquire);

        let occupied = current_write.wrapping_sub(current_read);
        let bytes_to_read = dest.len().min(occupied);
        if bytes_to_read == 0 {
            return 0;
        }

        let start_offset = current_read & self.mask;
        let first_chunk = bytes_to_read.min(self.capacity - start_offset);
        let second_chunk = bytes_to_read - first_chunk;

        unsafe {
            let buf = &*self.buffer.get();
            dest[..first_chunk].copy_from_slice(&buf[start_offset..start_offset + first_chunk]);
            if second_chunk > 0 {
                dest[first_chunk..first_chunk + second_chunk]
                    .copy_from_slice(&buf[..second_chunk]);
            }
        }

        self.read_index
            .0
            .store(current_read.wrapping_add(bytes_to_read), Ordering::Release);
        bytes_to_read
    }

    pub fn available_read(&self) -> usize {
        let current_read = self.read_index.0.load(Ordering::Relaxed);
        let current_write = self.write_index.0.load(Ordering::Acquire);
        current_write.wrapping_sub(current_read)
    }

    pub fn available_write(&self) -> usize {
        let current_write = self.write_index.0.load(Ordering::Relaxed);
        let current_read = self.read_index.0.load(Ordering::Acquire);
        let occupied = current_write.wrapping_sub(current_read);
        self.capacity - occupied
    }

    pub fn flush(&self) {
        let current_write = self.write_index.0.load(Ordering::Relaxed);
        self.read_index.0.store(current_write, Ordering::Release);
    }
}
