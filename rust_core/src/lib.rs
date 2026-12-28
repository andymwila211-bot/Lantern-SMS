pub mod analytics;
pub mod lighting;
pub mod phone;
pub mod sanitize;
pub mod tool_parser;

use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jfloat, jint, jlong, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;

fn get_string(env: &mut JNIEnv, input: &JString) -> String {
    env.get_string(input)
        .map(|s| s.into())
        .unwrap_or_default()
}

fn to_jstring(env: &mut JNIEnv, value: &str) -> jstring {
    env.new_string(value)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_lantern_sms_nativebridge_LanternNative_normalizePhoneNative(
    mut env: JNIEnv,
    _class: JClass,
    raw: JString,
    default_country: JString,
) -> jstring {
    let raw_s = get_string(&mut env, &raw);
    let cc_s = get_string(&mut env, &default_country);
    let result = phone::normalize_e164(&raw_s, &cc_s);
    to_jstring(&mut env, &result)
}

#[no_mangle]
pub extern "system" fn Java_com_lantern_sms_nativebridge_LanternNative_numbersMatchNative(
    mut env: JNIEnv,
    _class: JClass,
    a: JString,
    b: JString,
    default_country: JString,
) -> jboolean {
    let a_s = get_string(&mut env, &a);
    let b_s = get_string(&mut env, &b);
    let cc_s = get_string(&mut env, &default_country);
    if phone::numbers_match(&a_s, &b_s, &cc_s) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_lantern_sms_nativebridge_LanternNative_isShortCodeOrAlphaNative(
    mut env: JNIEnv,
    _class: JClass,
    raw: JString,
) -> jboolean {
    let raw_s = get_string(&mut env, &raw);
    if phone::is_short_code_or_alphanumeric(&raw_s) {
        JNI_TRUE
    } else {
        JNI_FALSE
    }
}

#[no_mangle]
pub extern "system" fn Java_com_lantern_sms_nativebridge_LanternNative_sanitizeMessageNative(
    mut env: JNIEnv,
    _class: JClass,
    raw: JString,
    max_chars: jint,
) -> jstring {
    let raw_s = get_string(&mut env, &raw);
    let res = sanitize::sanitize_untrusted_message(&raw_s, max_chars.max(1) as usize);
    to_jstring(&mut env, &res)
}

#[no_mangle]
pub extern "system" fn Java_com_lantern_sms_nativebridge_LanternNative_quoteUntrustedSmsNative(
    mut env: JNIEnv,
    _class: JClass,
    sender: JString,
    body: JString,
    timestamp_iso: JString,
) -> jstring {
    let s = get_string(&mut env, &sender);
    let b = get_string(&mut env, &body);
    let ts = get_string(&mut env, &timestamp_iso);
    let res = sanitize::quote_untrusted_sms(&s, &b, &ts);
    to_jstring(&mut env, &res)
}

#[no_mangle]
pub extern "system" fn Java_com_lantern_sms_nativebridge_LanternNative_finalizeAutoReplyNative(
    mut env: JNIEnv,
    _class: JClass,
    raw_reply: JString,
    disclosure_tag: JString,
    max_chars: jint,
) -> jstring {
    let r = get_string(&mut env, &raw_reply);
    let t = get_string(&mut env, &disclosure_tag);
    let res = sanitize::finalize_auto_reply(&r, &t, max_chars.max(40) as usize);
    to_jstring(&mut env, &res)
}

#[no_mangle]
pub extern "system" fn Java_com_lantern_sms_nativebridge_LanternNative_parseAssistantJsonNative(
    mut env: JNIEnv,
    _class: JClass,
    raw_content: JString,
    origin_is_owner_command: jboolean,
) -> jstring {
    let content = get_string(&mut env, &raw_content);
    let is_owner = origin_is_owner_command == JNI_TRUE;
    let res = tool_parser::parse_fallback_assistant_json(&content, is_owner);
    to_jstring(&mut env, &res)
}

#[no_mangle]
pub extern "system" fn Java_com_lantern_sms_nativebridge_LanternNative_validateToolCallNative(
    mut env: JNIEnv,
    _class: JClass,
    tool_name: JString,
    args_json: JString,
    origin_is_owner_command: jboolean,
) -> jstring {
    let name = get_string(&mut env, &tool_name);
    let args_str = get_string(&mut env, &args_json);
    let args_val = serde_json::from_str(&args_str)
        .unwrap_or_else(|_| serde_json::Value::Object(Default::default()));
    let validated = tool_parser::validate_tool_call(&name, args_val, origin_is_owner_command == JNI_TRUE);
    let out = serde_json::to_string(&validated).unwrap_or_else(|_| "{}".to_string());
    to_jstring(&mut env, &out)
}

#[no_mangle]
pub extern "system" fn Java_com_lantern_sms_nativebridge_LanternNative_searchMessagesJsonNative(
    mut env: JNIEnv,
    _class: JClass,
    messages_json: JString,
    query: JString,
    limit: jint,
) -> jstring {
    let mj = get_string(&mut env, &messages_json);
    let q = get_string(&mut env, &query);
    let records: Vec<analytics::MsgRecord> = serde_json::from_str(&mj).unwrap_or_default();
    let hits = analytics::search_messages_tfidf(&records, &q, limit.max(1) as usize);
    let out = serde_json::to_string(&hits).unwrap_or_else(|_| "[]".to_string());
    to_jstring(&mut env, &out)
}

#[no_mangle]
pub extern "system" fn Java_com_lantern_sms_nativebridge_LanternNative_computeAnalyticsJsonNative(
    mut env: JNIEnv,
    _class: JClass,
    messages_json: JString,
    now_ms: jlong,
    configured_delay_minutes: jint,
) -> jstring {
    let mj = get_string(&mut env, &messages_json);
    let records: Vec<analytics::MsgRecord> = serde_json::from_str(&mj).unwrap_or_default();
    let report = analytics::compute_analytics(&records, now_ms, configured_delay_minutes);
    let out = serde_json::to_string(&report).unwrap_or_else(|_| "{}".to_string());
    to_jstring(&mut env, &out)
}

#[no_mangle]
pub extern "system" fn Java_com_lantern_sms_nativebridge_LanternNative_scoreUrgencyNative(
    mut env: JNIEnv,
    _class: JClass,
    text: JString,
) -> jfloat {
    let t = get_string(&mut env, &text);
    analytics::score_urgency(&t) as jfloat
}

#[no_mangle]
pub extern "system" fn Java_com_lantern_sms_nativebridge_LanternNative_coneIntensityNative(
    _env: JNIEnv,
    _class: JClass,
    px: jfloat,
    py: jfloat,
    lamp_x: jfloat,
    lamp_y: jfloat,
    cone_radius: jfloat,
    spread: jfloat,
) -> jfloat {
    lighting::cone_intensity(px, py, lamp_x, lamp_y, cone_radius, spread)
}

#[no_mangle]
pub extern "system" fn Java_com_lantern_sms_nativebridge_LanternNative_neglectFlameNative(
    _env: JNIEnv,
    _class: JClass,
    unanswered_elapsed_ms: jlong,
    delay_ms: jlong,
) -> jfloat {
    lighting::neglect_state(unanswered_elapsed_ms, delay_ms).0
}

#[no_mangle]
pub extern "system" fn Java_com_lantern_sms_nativebridge_LanternNative_neglectCobwebsNative(
    _env: JNIEnv,
    _class: JClass,
    unanswered_elapsed_ms: jlong,
    delay_ms: jlong,
) -> jint {
    lighting::neglect_state(unanswered_elapsed_ms, delay_ms).1
}

#[no_mangle]
pub extern "system" fn Java_com_lantern_sms_nativebridge_LanternNative_hashLampColorNative(
    mut env: JNIEnv,
    _class: JClass,
    key: JString,
) -> jint {
    let k = get_string(&mut env, &key);
    lighting::hash_lamp_color(&k) as jint
}
