use std::collections::BTreeSet;

const USB_CLASS_AUDIO: u8 = 0x01;
const USB_SUBCLASS_AUDIOCONTROL: u8 = 0x01;
const USB_SUBCLASS_AUDIOSTREAMING: u8 = 0x02;

const UAC_VERSION_1: u8 = 0x00;
const UAC_VERSION_2: u8 = 0x20;

const USB_DT_INTERFACE: u8 = 0x04;
const USB_DT_ENDPOINT: u8 = 0x05;
const USB_DT_CS_INTERFACE: u8 = 0x24;

const UAC_FEATURE_UNIT: u8 = 0x06;
const UAC2_CLOCK_SOURCE: u8 = 0x0A;

const UAC_AS_GENERAL: u8 = 0x01;
const UAC_FORMAT_TYPE: u8 = 0x02;
const UAC_FORMAT_TYPE_I: u8 = 0x01;

#[derive(Debug, Clone)]
pub struct ParsedFormat {
    pub interface_number: u8,
    pub alt_setting: u8,
    pub endpoint_address: u8,
    pub sync_endpoint_address: Option<u8>,
    pub bit_depth: u8,
    pub subslot_bytes: u8,
    pub channels: u8,
    pub sample_rates: Vec<u32>,
}

impl Default for ParsedFormat {
    fn default() -> Self {
        Self {
            interface_number: 0,
            alt_setting: 0,
            endpoint_address: 0,
            sync_endpoint_address: None,
            bit_depth: 16,
            subslot_bytes: 2,
            channels: 2,
            sample_rates: Vec::new(),
        }
    }
}

#[derive(Debug, Clone)]
pub struct ParsedDacCapabilities {
    pub uac_version: i32,
    pub supported_formats: Vec<ParsedFormat>,
    pub supported_sample_rates: Vec<u32>,
    pub clock_source_id: Option<u8>,
    pub has_hardware_volume: bool,
    pub volume_feature_unit_id: Option<u8>,
    pub min_volume_db: f32,
    pub max_volume_db: f32,
    pub volume_res_db: f32,
}

impl Default for ParsedDacCapabilities {
    fn default() -> Self {
        Self {
            uac_version: 1,
            supported_formats: Vec::new(),
            supported_sample_rates: Vec::new(),
            clock_source_id: None,
            has_hardware_volume: false,
            volume_feature_unit_id: None,
            min_volume_db: 0.0,
            max_volume_db: 0.0,
            volume_res_db: 0.0,
        }
    }
}

pub fn parse_descriptors(data: &[u8]) -> ParsedDacCapabilities {
    let mut caps = ParsedDacCapabilities::default();
    let mut all_sample_rates = BTreeSet::new();

    if data.len() < 9 {
        return caps;
    }

    let mut offset = 0usize;
    let mut current_iface_class: i32 = -1;
    let mut current_iface_subclass: i32 = -1;
    let mut current_format: Option<ParsedFormat> = None;

    while offset + 2 <= data.len() {
        let desc_len = data[offset] as usize;
        let desc_type = data[offset + 1];

        if desc_len == 0 || offset + desc_len > data.len() {
            break;
        }

        let desc = &data[offset..offset + desc_len];

        if desc_type == USB_DT_INTERFACE && desc_len >= 9 {
            let iface_num = desc[2];
            let alt_setting = desc[3];
            current_iface_class = desc[5] as i32;
            current_iface_subclass = desc[6] as i32;
            let iface_protocol = desc[7];

            if current_iface_class == USB_CLASS_AUDIO as i32
                && current_iface_subclass == USB_SUBCLASS_AUDIOCONTROL as i32
            {
                if iface_protocol == UAC_VERSION_2 {
                    caps.uac_version = 2;
                } else if iface_protocol == UAC_VERSION_1 {
                    caps.uac_version = 1;
                }
            }

            if let Some(fmt) = current_format.take() {
                if !fmt.sample_rates.is_empty() || caps.uac_version == 2 {
                    caps.supported_formats.push(fmt);
                }
            }

            if current_iface_class == USB_CLASS_AUDIO as i32
                && current_iface_subclass == USB_SUBCLASS_AUDIOSTREAMING as i32
                && alt_setting > 0
            {
                current_format = Some(ParsedFormat {
                    interface_number: iface_num,
                    alt_setting,
                    ..ParsedFormat::default()
                });
            }
        } else if desc_type == USB_DT_CS_INTERFACE && desc_len >= 3 {
            let subtype = desc[2];

            if current_iface_class == USB_CLASS_AUDIO as i32
                && current_iface_subclass == USB_SUBCLASS_AUDIOCONTROL as i32
            {
                if caps.uac_version == 2 && subtype == UAC2_CLOCK_SOURCE && desc_len >= 8 {
                    caps.clock_source_id = Some(desc[3]);
                    all_sample_rates.insert(48000);
                } else if subtype == UAC_FEATURE_UNIT && desc_len >= 6 {
                    caps.has_hardware_volume = true;
                    caps.volume_feature_unit_id = Some(desc[3]);
                }
            } else if current_iface_class == USB_CLASS_AUDIO as i32
                && current_iface_subclass == USB_SUBCLASS_AUDIOSTREAMING as i32
            {
                if subtype == UAC_AS_GENERAL {
                    if let Some(fmt) = current_format.as_mut() {
                        if caps.uac_version == 2 && desc_len >= 11 {
                            fmt.channels = desc[10];
                        }
                    }
                } else if subtype == UAC_FORMAT_TYPE && desc_len >= 4 {
                    if let Some(fmt) = current_format.as_mut() {
                        let format_type = desc[3];
                        if format_type == UAC_FORMAT_TYPE_I {
                            if caps.uac_version == 2 && desc_len >= 6 {
                                fmt.subslot_bytes = desc[4];
                                fmt.bit_depth = desc[5];
                            } else if desc_len >= 8 {
                                fmt.channels = desc[4];
                                fmt.subslot_bytes = desc[5];
                                fmt.bit_depth = desc[6];
                                let sam_freq_type = desc[7] as usize;

                                if sam_freq_type > 0 && desc_len >= 8 + sam_freq_type * 3 {
                                    for i in 0..sam_freq_type {
                                        let fo = 8 + i * 3;
                                        let freq = (desc[fo] as u32)
                                            | ((desc[fo + 1] as u32) << 8)
                                            | ((desc[fo + 2] as u32) << 16);
                                        fmt.sample_rates.push(freq);
                                        all_sample_rates.insert(freq);
                                    }
                                } else if sam_freq_type == 0 && desc_len >= 14 {
                                    let min_rate = (desc[8] as u32)
                                        | ((desc[9] as u32) << 8)
                                        | ((desc[10] as u32) << 16);
                                    let max_rate = (desc[11] as u32)
                                        | ((desc[12] as u32) << 8)
                                        | ((desc[13] as u32) << 16);
                                    for rate in [44100u32, 48000, 88200, 96000, 176400, 192000] {
                                        if rate >= min_rate && rate <= max_rate {
                                            fmt.sample_rates.push(rate);
                                            all_sample_rates.insert(rate);
                                        }
                                    }
                                    if fmt.sample_rates.is_empty() && min_rate > 0 {
                                        fmt.sample_rates.push(min_rate);
                                        all_sample_rates.insert(min_rate);
                                        if max_rate != min_rate {
                                            fmt.sample_rates.push(max_rate);
                                            all_sample_rates.insert(max_rate);
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else if desc_type == USB_DT_ENDPOINT && desc_len >= 7 {
            if let Some(fmt) = current_format.as_mut() {
                let ep_addr = desc[2];
                let ep_attr = desc[3] & 0x03;
                if ep_attr == 0x01 {
                    if (ep_addr & 0x80) == 0 {
                        fmt.endpoint_address = ep_addr;
                    } else {
                        fmt.sync_endpoint_address = Some(ep_addr);
                    }
                }
            }
        }

        offset += desc_len;
    }

    if let Some(fmt) = current_format.take() {
        if !fmt.sample_rates.is_empty() || caps.uac_version == 2 {
            caps.supported_formats.push(fmt);
        }
    }

    caps.supported_sample_rates = all_sample_rates.into_iter().collect();
    caps
}
