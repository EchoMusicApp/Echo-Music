use jni::objects::{JClass, JObject, JString, JValue};
use jni::JNIEnv;
use regex::Regex;
use std::sync::OnceLock;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum VersionType {
    Original,
    Remix,
    Live,
    Acoustic,
    Remaster,
    Instrumental,
    Cover,
    Edit,
    Extended,
    RadioEdit,
    Slowed,
    SpedUp,
    OtherVersion,
}

impl VersionType {
    pub fn as_kotlin_name(&self) -> &'static str {
        match self {
            VersionType::Original => "ORIGINAL",
            VersionType::Remix => "REMIX",
            VersionType::Live => "LIVE",
            VersionType::Acoustic => "ACOUSTIC",
            VersionType::Remaster => "REMASTER",
            VersionType::Instrumental => "INSTRUMENTAL",
            VersionType::Cover => "COVER",
            VersionType::Edit => "EDIT",
            VersionType::Extended => "EXTENDED",
            VersionType::RadioEdit => "RADIO_EDIT",
            VersionType::Slowed => "SLOWED",
            VersionType::SpedUp => "SPED_UP",
            VersionType::OtherVersion => "OTHER_VERSION",
        }
    }
}

#[derive(Debug, Clone)]
pub struct VersionInfo {
    pub version_type: VersionType,
    pub description: String,
}

#[derive(Debug, Clone)]
pub struct CleanedMetadata {
    pub raw_title: String,
    pub raw_artist: String,
    pub clean_title: String,
    pub primary_artist: String,
    pub clean_artist: String,
    pub featured_artists: Vec<String>,
    pub version: Option<VersionInfo>,
    pub junk_tags: Vec<String>,
}

struct Rules {
    junk_patterns: Vec<Regex>,
    version_patterns: Vec<(Regex, VersionType)>,
    dash_split: Regex,
    right_junk: Regex,
    pipe_trailing: Regex,
    pipe_junk_word: Regex,
    hashtag: Regex,
    bracket: Regex,
    feat_in_bracket: Regex,
    inline_feat: Regex,
    whitespace: Regex,
    emoji_strip: Regex,
}

static RULES: OnceLock<Rules> = OnceLock::new();

fn rules() -> &'static Rules {
    RULES.get_or_init(|| Rules {
        junk_patterns: vec![
            Regex::new(r"(?i)\s*\(.*?\b(official\s+music\s+video|official\s+video|official\s+audio|music\s+video|lyric\s+video|lyrics\s+video|official\s+visualizer|visualizer|video|audio|mv|pv|hd|hq|4k|1080p|720p|60fps|uhd)\b.*?\)").unwrap(),
            Regex::new(r"(?i)\s*\[.*?\b(official\s+music\s+video|official\s+video|official\s+audio|music\s+video|lyric\s+video|lyrics\s+video|official\s+visualizer|visualizer|video|audio|mv|pv|hd|hq|4k|1080p|720p|60fps|uhd)\b.*?\]").unwrap(),
            Regex::new(r"(?i)\s*【.*?\b(official|mv|pv|video|audio|lyrics)\b.*?】").unwrap(),
            Regex::new(r"(?i)\s*「.*?\b(official|mv|pv|video|audio|lyrics)\b.*?」").unwrap(),
            Regex::new(r"\s*\|.*$").unwrap(),
            Regex::new(r"\s*//.*$").unwrap(),
            Regex::new(r"\s*#\w+").unwrap(),
            Regex::new(r"(?i)\s*-\s*(official|video|audio|lyrics|lyric|visualizer).*$").unwrap(),
        ],
        version_patterns: vec![
            (Regex::new(r"(?i)\b(remix|flip|bootleg|vip|re-edit|club mix|dub)\b").unwrap(), VersionType::Remix),
            (Regex::new(r"(?i)\b(live|session|unplugged|in concert|live at [a-zA-Z0-9\s]+)\b").unwrap(), VersionType::Live),
            (Regex::new(r"(?i)\b(acoustic|orchestral|symphonic)\b").unwrap(), VersionType::Acoustic),
            (Regex::new(r"(?i)\b(remaster|remastered|deluxe|anniversary)\b").unwrap(), VersionType::Remaster),
            (Regex::new(r"(?i)\b(instrumental|karaoke)\b").unwrap(), VersionType::Instrumental),
            (Regex::new(r"(?i)\b(cover)\b").unwrap(), VersionType::Cover),
            (Regex::new(r"(?i)\b(radio edit|edit)\b").unwrap(), VersionType::RadioEdit),
            (Regex::new(r"(?i)\b(extended|extended mix)\b").unwrap(), VersionType::Extended),
            (Regex::new(r"(?i)\b(slowed|slowed \+ reverb|reverb)\b").unwrap(), VersionType::Slowed),
            (Regex::new(r"(?i)\b(sped up|nightcore)\b").unwrap(), VersionType::SpedUp),
        ],
        dash_split: Regex::new(r"\s+-\s+").unwrap(),
        right_junk: Regex::new(r"(?i)^\b(official\s+video|official\s+music\s+video|official\s+audio|music\s+video|lyric\s+video|lyrics\s+video|official\s+visualizer|visualizer|video|audio|mv|pv|hd|hq|4k|1080p|720p|60fps|uhd)\b$").unwrap(),
        pipe_trailing: Regex::new(r"\s*(?:\||//)\s*(.*)$").unwrap(),
        pipe_junk_word: Regex::new(r"(?i)\b(official|video|visualizer|audio|mv|pv|lyrics?|remaster|hd|4k)\b").unwrap(),
        hashtag: Regex::new(r"\s*#\w+").unwrap(),
        bracket: Regex::new(r"(\(([^()]*)\)|\[([^\[\]]*)\]|【([^【】]*)】|「([^「」]*)」)").unwrap(),
        feat_in_bracket: Regex::new(r"(?i)^(?:feat\.?|ft\.?|featuring)\s+(.+)$").unwrap(),
        inline_feat: Regex::new(r"(?i)(?:\s+|^)(?:feat\.?|ft\.?|featuring)\s+([^()\[\]\-|]+)").unwrap(),
        whitespace: Regex::new(r"\s+").unwrap(),
        emoji_strip: Regex::new(r"[\p{So}\p{Cn}]").unwrap(),
    })
}

const ARTIST_SEPARATORS: [&str; 10] = [
    " & ",
    ", ",
    " feat. ",
    " feat ",
    " ft. ",
    " ft ",
    " featuring ",
    " and ",
    " x ",
    " X ",
];

fn sanitize_unicode(input: &str) -> String {
    let mut text = input
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">");
    for ch in ['‘', '’', '´', '`'] {
        text = text.replace(ch, "'");
    }
    for ch in ['“', '”'] {
        text = text.replace(ch, "\"");
    }
    let text = rules().emoji_strip.replace_all(&text, "");
    text.trim().to_string()
}

fn contains_ignore_case(haystack: &str, needle: &str) -> bool {
    if needle.is_empty() {
        return true;
    }
    haystack.to_lowercase().contains(&needle.to_lowercase())
}

fn ends_with_ignore_case(s: &str, suffix: &str) -> bool {
    let s_lower = s.to_lowercase();
    let suf_lower = suffix.to_lowercase();
    s_lower.ends_with(&suf_lower)
}

fn split_camel_case(text: &str) -> String {
    if text.contains(' ')
        || text.chars().all(|c| !c.is_alphabetic() || c.is_uppercase())
        || text.chars().all(|c| !c.is_alphabetic() || c.is_lowercase())
    {
        return text.to_string();
    }
    let mut out = String::with_capacity(text.len() + 4);
    let mut prev_lower = false;
    for ch in text.chars() {
        if prev_lower && ch.is_uppercase() {
            out.push(' ');
        }
        out.push(ch);
        prev_lower = ch.is_lowercase();
    }
    out
}

fn scrub_channel_junk(artist: &str) -> String {
    let mut cleaned = artist.trim().to_string();
    if ends_with_ignore_case(&cleaned, " - Topic") {
        let len = cleaned.len().saturating_sub(8);
        cleaned = cleaned[..len].trim().to_string();
    } else if ends_with_ignore_case(&cleaned, "- Topic") {
        let len = cleaned.len().saturating_sub(7);
        cleaned = cleaned[..len].trim().to_string();
    }

    if ends_with_ignore_case(&cleaned, "VEVO") {
        let len = cleaned.len().saturating_sub(4);
        let base = cleaned[..len].trim();
        cleaned = split_camel_case(base);
    }

    if ends_with_ignore_case(&cleaned, " Records") {
        let len = cleaned.len().saturating_sub(8);
        cleaned = cleaned[..len].trim().to_string();
    } else if ends_with_ignore_case(&cleaned, " Official") {
        let len = cleaned.len().saturating_sub(9);
        cleaned = cleaned[..len].trim().to_string();
    }

    cleaned.trim().to_string()
}

fn split_artists(artist_string: &str) -> (String, Vec<String>) {
    if artist_string.trim().is_empty() {
        return (String::new(), Vec::new());
    }
    let mut current_tokens = vec![artist_string.to_string()];
    for sep in ARTIST_SEPARATORS {
        let mut next_tokens = Vec::new();
        for token in current_tokens {
            for part in token.split(sep) {
                next_tokens.push(part.to_string());
            }
        }
        current_tokens = next_tokens;
    }
    let cleaned: Vec<String> = current_tokens
        .into_iter()
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
        .collect();
    if cleaned.is_empty() {
        (String::new(), Vec::new())
    } else {
        let primary = cleaned[0].clone();
        let others = cleaned[1..].to_vec();
        (primary, others)
    }
}

struct TagExtractionResult {
    cleaned_title: String,
    junk_tags: Vec<String>,
    featured_artists: Vec<String>,
    version: Option<VersionInfo>,
}

fn extract_tags_and_versions(title: &str) -> TagExtractionResult {
    let r = rules();
    let mut working_title = title.to_string();
    let mut junk_tags = Vec::new();
    let mut featured_artists = Vec::new();
    let mut version: Option<VersionInfo> = None;

    if let Some(caps) = r.pipe_trailing.captures(&working_title) {
        let trailing = caps.get(1).map(|m| m.as_str().trim()).unwrap_or("");
        let is_junk = r.junk_patterns.iter().any(|p| p.is_match(trailing))
            || r.pipe_junk_word.is_match(trailing);
        if is_junk {
            junk_tags.push(trailing.to_string());
            let start = caps.get(0).unwrap().start();
            working_title = working_title[..start].trim().to_string();
        }
    }

    for m in r.hashtag.find_iter(&working_title) {
        junk_tags.push(m.as_str().trim().to_string());
    }
    working_title = r.hashtag.replace_all(&working_title, "").trim().to_string();

    let matches: Vec<(String, String)> = r
        .bracket
        .captures_iter(&working_title)
        .map(|cap| {
            let full = cap.get(0).map(|m| m.as_str()).unwrap_or("").to_string();
            let content = cap
                .get(2)
                .or_else(|| cap.get(3))
                .or_else(|| cap.get(4))
                .or_else(|| cap.get(5))
                .map(|m| m.as_str().trim())
                .unwrap_or("")
                .to_string();
            (full, content)
        })
        .collect();

    for (full_match, content) in matches {
        if let Some(feat_caps) = r.feat_in_bracket.captures(&content) {
            let artists_str = feat_caps.get(1).map(|m| m.as_str().trim()).unwrap_or("");
            let (first, rest) = split_artists(artists_str);
            if !first.is_empty() {
                featured_artists.push(first);
            }
            featured_artists.extend(rest);
            working_title = working_title.replacen(&full_match, " ", 1);
            continue;
        }

        let mut matched_version: Option<VersionInfo> = None;
        for (pattern, vtype) in &r.version_patterns {
            if pattern.is_match(&content) {
                matched_version = Some(VersionInfo {
                    version_type: *vtype,
                    description: content.clone(),
                });
                break;
            }
        }
        if let Some(mv) = matched_version {
            if version.is_none() {
                version = Some(mv);
            }
            working_title = working_title.replacen(&full_match, " ", 1);
            continue;
        }

        let is_junk = r
            .junk_patterns
            .iter()
            .any(|p| p.is_match(&full_match) || p.is_match(&content));
        if is_junk {
            let tag = if content.trim().is_empty() {
                full_match.clone()
            } else {
                content.clone()
            };
            junk_tags.push(tag);
            working_title = working_title.replacen(&full_match, " ", 1);
        }
    }

    if let Some(inline_caps) = r.inline_feat.captures(&working_title) {
        let full_m = inline_caps.get(0).unwrap();
        let artists_str = inline_caps.get(1).map(|m| m.as_str().trim()).unwrap_or("");
        let (first, rest) = split_artists(artists_str);
        if !first.is_empty() {
            featured_artists.push(first);
        }
        featured_artists.extend(rest);
        let mut next = String::with_capacity(working_title.len());
        next.push_str(&working_title[..full_m.start()]);
        next.push_str(&working_title[full_m.end()..]);
        working_title = next.trim().to_string();
    }

    TagExtractionResult {
        cleaned_title: working_title.trim().to_string(),
        junk_tags,
        featured_artists,
        version,
    }
}

fn split_artist_title(title: &str, artist: &str) -> (String, String) {
    let r = rules();
    let parts: Vec<&str> = r.dash_split.split(title).collect();
    if parts.len() >= 2 {
        let potential_artist = parts[0].trim();
        let potential_title = parts[1..].join(" - ").trim().to_string();

        if !potential_title.trim().is_empty() {
            let is_right_junk = potential_title.starts_with('(')
                || potential_title.starts_with('[')
                || potential_title.starts_with('【')
                || potential_title.starts_with('「')
                || extract_tags_and_versions(&potential_title)
                    .cleaned_title
                    .trim()
                    .is_empty()
                || r.version_patterns
                    .iter()
                    .any(|(p, _)| p.find(&potential_title).map(|m| m.start() == 0 && m.end() == potential_title.len()).unwrap_or(false))
                || r.junk_patterns
                    .iter()
                    .any(|p| p.find(&potential_title).map(|m| m.start() == 0 && m.end() == potential_title.len()).unwrap_or(false))
                || r.right_junk.is_match(&potential_title);

            if !artist.trim().is_empty() {
                if !is_right_junk
                    && (contains_ignore_case(potential_artist, artist)
                        || contains_ignore_case(artist, potential_artist)
                        || contains_ignore_case(artist, "Topic")
                        || contains_ignore_case(artist, "VEVO"))
                {
                    return (potential_title, potential_artist.to_string());
                }
            } else if !is_right_junk {
                return (potential_title, potential_artist.to_string());
            }
        }
    }
    (title.to_string(), artist.to_string())
}

fn normalize_title(title: &str) -> String {
    let collapsed = rules().whitespace.replace_all(title, " ");
    collapsed
        .trim()
        .trim_end_matches(['-', '–', '—', '|', '/'])
        .trim()
        .to_string()
}

pub fn clean(raw_title: &str, raw_artist: &str) -> CleanedMetadata {
    let mut junk_tags = Vec::new();
    let mut featured_artists = Vec::new();
    let mut detected_version: Option<VersionInfo> = None;

    let current_title = sanitize_unicode(raw_title);
    let mut current_artist = sanitize_unicode(raw_artist);

    let (mut current_title, split_artist) = split_artist_title(&current_title, &current_artist);
    if !split_artist.trim().is_empty() {
        current_artist = split_artist;
    }

    let extraction = extract_tags_and_versions(&current_title);
    current_title = extraction.cleaned_title;
    junk_tags.extend(extraction.junk_tags);
    if detected_version.is_none() {
        detected_version = extraction.version;
    }
    featured_artists.extend(extraction.featured_artists);

    current_artist = scrub_channel_junk(&current_artist);

    let (primary_artist, split_others) = split_artists(&current_artist);
    featured_artists.extend(split_others);

    current_title = normalize_title(&current_title);

    let clean_artist = if current_artist.trim().is_empty() {
        primary_artist.clone()
    } else {
        current_artist
    };

    let mut deduped_feat = Vec::new();
    for feat in featured_artists {
        if !feat.trim().is_empty()
            && !feat.eq_ignore_ascii_case(&primary_artist)
            && !deduped_feat.contains(&feat)
        {
            deduped_feat.push(feat);
        }
    }

    CleanedMetadata {
        raw_title: raw_title.to_string(),
        raw_artist: raw_artist.to_string(),
        clean_title: current_title,
        primary_artist,
        clean_artist,
        featured_artists: deduped_feat,
        version: detected_version,
        junk_tags,
    }
}

#[no_mangle]
pub extern "system" fn Java_com_music_echo_metadata_cleaner_NativeMetadataCleaner_nativeClean<'a>(
    mut env: JNIEnv<'a>,
    _class: JClass<'a>,
    raw_title: JString<'a>,
    raw_artist: JString<'a>,
) -> JObject<'a> {
    let title: String = env
        .get_string(&raw_title)
        .map(|s| s.into())
        .unwrap_or_default();
    let artist: String = env
        .get_string(&raw_artist)
        .map(|s| s.into())
        .unwrap_or_default();

    let res = clean(&title, &artist);

    let Ok(list_cls) = env.find_class("java/util/ArrayList") else {
        return JObject::null();
    };
    let Ok(feat_list) = env.new_object(&list_cls, "()V", &[]) else {
        return JObject::null();
    };
    for feat in &res.featured_artists {
        if let Ok(s) = env.new_string(feat) {
            let _ = env.call_method(&feat_list, "add", "(Ljava/lang/Object;)Z", &[JValue::Object(&s)]);
        }
    }

    let Ok(junk_list) = env.new_object(&list_cls, "()V", &[]) else {
        return JObject::null();
    };
    for junk in &res.junk_tags {
        if let Ok(s) = env.new_string(junk) {
            let _ = env.call_method(&junk_list, "add", "(Ljava/lang/Object;)Z", &[JValue::Object(&s)]);
        }
    }

    let version_obj = if let Some(ref v) = res.version {
        let Ok(vtype_cls) = env.find_class("com/music/echo/metadata/models/VersionType") else {
            return JObject::null();
        };
        let Ok(vtype_val) = env
            .get_static_field(
                &vtype_cls,
                v.version_type.as_kotlin_name(),
                "Lcom/music/echo/metadata/models/VersionType;",
            )
            .and_then(|val| val.l())
        else {
            return JObject::null();
        };
        let Ok(vinfo_cls) = env.find_class("com/music/echo/metadata/models/VersionInfo") else {
            return JObject::null();
        };
        let Ok(desc_str) = env.new_string(&v.description) else {
            return JObject::null();
        };
        env.new_object(
            &vinfo_cls,
            "(Lcom/music/echo/metadata/models/VersionType;Ljava/lang/String;)V",
            &[JValue::Object(&vtype_val), JValue::Object(&desc_str)],
        )
        .unwrap_or_else(|_| JObject::null())
    } else {
        JObject::null()
    };

    let Ok(cleaned_cls) = env.find_class("com/music/echo/metadata/models/CleanedMetadata") else {
        return JObject::null();
    };
    let Ok(j_raw_title) = env.new_string(&res.raw_title) else {
        return JObject::null();
    };
    let Ok(j_raw_artist) = env.new_string(&res.raw_artist) else {
        return JObject::null();
    };
    let Ok(j_clean_title) = env.new_string(&res.clean_title) else {
        return JObject::null();
    };
    let Ok(j_primary_artist) = env.new_string(&res.primary_artist) else {
        return JObject::null();
    };
    let Ok(j_clean_artist) = env.new_string(&res.clean_artist) else {
        return JObject::null();
    };

    env.new_object(
        &cleaned_cls,
        "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/util/List;Lcom/music/echo/metadata/models/VersionInfo;Ljava/util/List;)V",
        &[
            JValue::Object(&j_raw_title),
            JValue::Object(&j_raw_artist),
            JValue::Object(&j_clean_title),
            JValue::Object(&j_primary_artist),
            JValue::Object(&j_clean_artist),
            JValue::Object(&feat_list),
            JValue::Object(&version_obj),
            JValue::Object(&junk_list),
        ],
    )
    .unwrap_or_else(|_| JObject::null())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_official_video_stripped() {
        let r = clean("Alan Walker - Faded (Official Music Video) [4K]", "Alan Walker");
        assert_eq!(r.clean_title, "Faded");
        assert_eq!(r.primary_artist, "Alan Walker");
        assert!(r.version.is_none());
    }

    #[test]
    fn test_remix_preserved() {
        let r = clean(
            "Illenium - Crawl Outta Love (The Glitch Mob Remix) [Official Audio]",
            "Illenium",
        );
        assert_eq!(r.clean_title, "Crawl Outta Love");
        assert_eq!(r.primary_artist, "Illenium");
        let v = r.version.unwrap();
        assert_eq!(v.version_type, VersionType::Remix);
        assert_eq!(v.description, "The Glitch Mob Remix");
    }

    #[test]
    fn test_vevo_and_topic() {
        assert_eq!(clean("Blank Space", "TaylorSwiftVEVO").primary_artist, "Taylor Swift");
        assert_eq!(clean("Yellow", "Coldplay - Topic").primary_artist, "Coldplay");
    }
}
