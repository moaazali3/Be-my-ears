//! JNI bridge for Be My Ears (`eg.bemyears.engine.NativeTinyAsr`).
//!
//! Lifetime invariant:
//! - Every `Transcription` (`filePtr`) and `Session` (`sessionPtr`) borrows a
//!   heap-pinned `Models` instance created by `nativeLoad`.
//! - Callers MUST free all `filePtr` and `sessionPtr` handles before calling
//!   `nativeFree` on their parent `modelPtr`.
//! - A single `filePtr` or `sessionPtr` is NOT thread-safe; serialize calls per handle.

mod diarize;

use diarize::Diarizer;
use jni::objects::{JClass, JFloatArray, JString};
use jni::sys::{jboolean, jfloat, jint, jlong, jstring, JNI_TRUE};
use jni::JNIEnv;
use std::fmt::Write as _;
use tinyasr::{Event, Models, Options, Session, Transcription, Word};

fn throw_runtime(env: &mut JNIEnv, msg: &str) {
    let _ = env.throw_new("java/lang/RuntimeException", msg);
}

fn empty_jstring(env: &mut JNIEnv) -> jstring {
    env.new_string("")
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

fn json_escape(out: &mut String, s: &str) {
    for ch in s.chars() {
        match ch {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if (c as u32) < 0x20 => {
                let _ = write!(out, "\\u{:04x}", c as u32);
            }
            c => out.push(c),
        }
    }
}

fn write_words_json(out: &mut String, words: &[Word]) {
    out.push('[');
    for (i, w) in words.iter().enumerate() {
        if i > 0 {
            out.push(',');
        }
        out.push_str("{\"text\":\"");
        json_escape(out, &w.text);
        let _ = write!(
            out,
            "\",\"start\":{:.3},\"end\":{:.3},\"join\":{}}}",
            w.start, w.end, w.join
        );
    }
    out.push(']');
}

fn format_words_text(words: &[Word]) -> String {
    let mut out = String::new();
    for w in words {
        if !out.is_empty() && !w.join {
            out.push(' ');
        }
        out.push_str(&w.text);
    }
    out
}

fn events_to_json(events: &[Event]) -> String {
    let mut out = String::from("[");
    for (i, ev) in events.iter().enumerate() {
        if i > 0 {
            out.push(',');
        }
        match ev {
            Event::Commit(words) => {
                out.push_str("{\"type\":\"commit\",\"words\":");
                write_words_json(&mut out, words);
                out.push('}');
            }
            Event::Replace(words) => {
                out.push_str("{\"type\":\"replace\",\"words\":");
                write_words_json(&mut out, words);
                out.push('}');
            }
            Event::Partial { open, tail } => {
                out.push_str("{\"type\":\"partial\",\"open\":");
                write_words_json(&mut out, open);
                out.push_str(",\"tail\":");
                write_words_json(&mut out, tail);
                out.push('}');
            }
            Event::Eou { at, p } => {
                let _ = write!(out, "{{\"type\":\"eou\",\"at\":{:.3},\"p\":{:.4}}}", at, p);
            }
        }
    }
    out.push(']');
    out
}

fn read_f32_array(env: &JNIEnv, arr: &JFloatArray) -> Result<Vec<f32>, String> {
    let len = env
        .get_array_length(arr)
        .map_err(|e| format!("get_array_length: {e}"))? as usize;
    let mut buf = vec![0f32; len];
    if len > 0 {
        env.get_float_array_region(arr, 0, &mut buf)
            .map_err(|e| format!("get_float_array_region: {e}"))?;
    }
    Ok(buf)
}

fn get_opt_string(env: &mut JNIEnv, s: &JString) -> Option<String> {
    if s.is_null() {
        return None;
    }
    env.get_string(s)
        .ok()
        .map(|js| js.to_string_lossy().into_owned())
        .filter(|v| !v.trim().is_empty())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_eg_bemyears_engine_NativeTinyAsr_nativeVersion(
    _env: JNIEnv,
    _class: JClass,
) -> jint {
    tinyasr::version() as jint
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_eg_bemyears_engine_NativeTinyAsr_nativeLoad(
    mut env: JNIEnv,
    _class: JClass,
    asr_path: JString,
    vad_path: JString,
    threads: jint,
) -> jlong {
    let asr = match env.get_string(&asr_path) {
        Ok(s) => s.to_string_lossy().into_owned(),
        Err(e) => {
            throw_runtime(&mut env, &format!("invalid asrPath: {e}"));
            return 0;
        }
    };
    let vad = match env.get_string(&vad_path) {
        Ok(s) => s.to_string_lossy().into_owned(),
        Err(e) => {
            throw_runtime(&mut env, &format!("invalid vadPath: {e}"));
            return 0;
        }
    };

    let mut models = match Models::load_file(&asr, &vad) {
        Ok(m) => m,
        Err(err) => {
            throw_runtime(&mut env, err);
            return 0;
        }
    };

    let n_threads = (threads.max(1)) as usize;
    models.set_threads(n_threads);

    Box::into_raw(Box::new(models)) as jlong
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_eg_bemyears_engine_NativeTinyAsr_nativeFree(
    _env: JNIEnv,
    _class: JClass,
    model_ptr: jlong,
) {
    if model_ptr != 0 {
        unsafe {
            drop(Box::from_raw(model_ptr as *mut Models));
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_eg_bemyears_engine_NativeTinyAsr_nativeFileNew(
    mut env: JNIEnv,
    _class: JClass,
    model_ptr: jlong,
    lang: JString,
    beam: jint,
    context_hint: JString,
) -> jlong {
    if model_ptr == 0 {
        throw_runtime(&mut env, "modelPtr is null");
        return 0;
    }
    let lang_str = match env.get_string(&lang) {
        Ok(s) => s.to_string_lossy().into_owned(),
        Err(e) => {
            throw_runtime(&mut env, &format!("invalid lang: {e}"));
            return 0;
        }
    };
    let ctx = get_opt_string(&mut env, &context_hint);

    // Safety: model_ptr points to a heap-allocated Models that outlives this Transcription.
    let models: &'static Models = unsafe { &*(model_ptr as *const Models) };
    let beam_val = if beam <= 0 {
        tinyasr::DEFAULT_BEAM
    } else {
        beam as usize
    };
    let mut tx = match Transcription::new(models, &lang_str, beam_val) {
        Ok(t) => t,
        Err(err) => {
            throw_runtime(&mut env, &err);
            return 0;
        }
    };

    if let Some(hint) = ctx {
        tx.set_context(&[(&hint, 1.5)], 0.0);
    }

    Box::into_raw(Box::new(tx)) as jlong
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_eg_bemyears_engine_NativeTinyAsr_nativeFilePush(
    mut env: JNIEnv,
    _class: JClass,
    file_ptr: jlong,
    pcm: JFloatArray,
) -> jstring {
    if file_ptr == 0 {
        return empty_jstring(&mut env);
    }
    let samples = match read_f32_array(&env, &pcm) {
        Ok(v) => v,
        Err(e) => {
            throw_runtime(&mut env, &e);
            return empty_jstring(&mut env);
        }
    };
    let tx = unsafe { &mut *(file_ptr as *mut Transcription<'static>) };
    tx.push(&samples);

    let mut all_words = Vec::new();
    while let Some(piece) = tx.next() {
        all_words.extend(piece);
    }
    let text = format_words_text(&all_words);
    env.new_string(text)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_eg_bemyears_engine_NativeTinyAsr_nativeFileFinish(
    mut env: JNIEnv,
    _class: JClass,
    file_ptr: jlong,
) -> jstring {
    if file_ptr == 0 {
        return empty_jstring(&mut env);
    }
    let tx = unsafe { &mut *(file_ptr as *mut Transcription<'static>) };
    tx.finish();

    let mut all_words = Vec::new();
    while let Some(piece) = tx.next() {
        all_words.extend(piece);
    }
    let text = format_words_text(&all_words);
    env.new_string(text)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_eg_bemyears_engine_NativeTinyAsr_nativeFileFree(
    _env: JNIEnv,
    _class: JClass,
    file_ptr: jlong,
) {
    if file_ptr != 0 {
        unsafe {
            drop(Box::from_raw(file_ptr as *mut Transcription<'static>));
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_eg_bemyears_engine_NativeTinyAsr_nativeSessionNew(
    mut env: JNIEnv,
    _class: JClass,
    model_ptr: jlong,
    lang: JString,
    beam: jint,
    low_cpu: jboolean,
    context_hint: JString,
) -> jlong {
    if model_ptr == 0 {
        throw_runtime(&mut env, "modelPtr is null");
        return 0;
    }
    let lang_str = match env.get_string(&lang) {
        Ok(s) => s.to_string_lossy().into_owned(),
        Err(e) => {
            throw_runtime(&mut env, &format!("invalid lang: {e}"));
            return 0;
        }
    };
    let ctx = get_opt_string(&mut env, &context_hint);

    // Safety: model_ptr points to a heap-allocated Models that outlives this Session.
    let models: &'static Models = unsafe { &*(model_ptr as *const Models) };
    let opt = Options {
        beam: if beam <= 0 {
            tinyasr::DEFAULT_BEAM
        } else {
            beam as usize
        },
        low_cpu: low_cpu == JNI_TRUE,
        ..Options::default()
    };

    let mut session = match Session::new(models, &lang_str, opt) {
        Ok(s) => s,
        Err(err) => {
            throw_runtime(&mut env, &err);
            return 0;
        }
    };

    if let Some(hint) = ctx {
        session.set_context(&[(&hint, 1.5)], 0.0);
    }

    Box::into_raw(Box::new(session)) as jlong
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_eg_bemyears_engine_NativeTinyAsr_nativeSessionPush(
    mut env: JNIEnv,
    _class: JClass,
    session_ptr: jlong,
    pcm: JFloatArray,
) -> jstring {
    if session_ptr == 0 {
        return env
            .new_string("[]")
            .map(|s| s.into_raw())
            .unwrap_or(std::ptr::null_mut());
    }
    let samples = match read_f32_array(&env, &pcm) {
        Ok(v) => v,
        Err(e) => {
            throw_runtime(&mut env, &e);
            return empty_jstring(&mut env);
        }
    };
    let session = unsafe { &mut *(session_ptr as *mut Session<'static>) };
    let events = session.push(&samples);
    let json = events_to_json(&events);
    env.new_string(json)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_eg_bemyears_engine_NativeTinyAsr_nativeSessionFinish(
    env: JNIEnv,
    _class: JClass,
    session_ptr: jlong,
) -> jstring {
    if session_ptr == 0 {
        return env
            .new_string("[]")
            .map(|s| s.into_raw())
            .unwrap_or(std::ptr::null_mut());
    }
    let session = unsafe { &mut *(session_ptr as *mut Session<'static>) };
    let events = session.finish();
    let json = events_to_json(&events);
    env.new_string(json)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_eg_bemyears_engine_NativeTinyAsr_nativeSessionFree(
    _env: JNIEnv,
    _class: JClass,
    session_ptr: jlong,
) {
    if session_ptr != 0 {
        unsafe {
            drop(Box::from_raw(session_ptr as *mut Session<'static>));
        }
    }
}

fn pieces_to_json(pieces: &[Vec<Word>]) -> String {
    let mut out = String::from("[");
    let mut first = true;
    for piece in pieces {
        if piece.is_empty() {
            continue;
        }
        let text = format_words_text(piece);
        if text.trim().is_empty() {
            continue;
        }
        let start = piece.first().map(|w| w.start).unwrap_or(0.0);
        let end = piece.last().map(|w| w.end).unwrap_or(start);
        if !first {
            out.push(',');
        }
        first = false;
        out.push_str("{\"text\":\"");
        json_escape(&mut out, &text);
        let _ = write!(out, "\",\"start\":{:.3},\"end\":{:.3}}}", start, end);
    }
    out.push(']');
    out
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_eg_bemyears_engine_NativeTinyAsr_nativeFilePushSegments(
    mut env: JNIEnv,
    _class: JClass,
    file_ptr: jlong,
    pcm: JFloatArray,
) -> jstring {
    if file_ptr == 0 {
        return env
            .new_string("[]")
            .map(|s| s.into_raw())
            .unwrap_or(std::ptr::null_mut());
    }
    let samples = match read_f32_array(&env, &pcm) {
        Ok(v) => v,
        Err(e) => {
            throw_runtime(&mut env, &e);
            return empty_jstring(&mut env);
        }
    };
    let tx = unsafe { &mut *(file_ptr as *mut Transcription<'static>) };
    tx.push(&samples);

    let mut pieces = Vec::new();
    while let Some(piece) = tx.next() {
        pieces.push(piece);
    }
    let json = pieces_to_json(&pieces);
    env.new_string(json)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_eg_bemyears_engine_NativeTinyAsr_nativeFileFinishSegments(
    env: JNIEnv,
    _class: JClass,
    file_ptr: jlong,
) -> jstring {
    if file_ptr == 0 {
        return env
            .new_string("[]")
            .map(|s| s.into_raw())
            .unwrap_or(std::ptr::null_mut());
    }
    let tx = unsafe { &mut *(file_ptr as *mut Transcription<'static>) };
    tx.finish();

    let mut pieces = Vec::new();
    while let Some(piece) = tx.next() {
        pieces.push(piece);
    }
    let json = pieces_to_json(&pieces);
    env.new_string(json)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_eg_bemyears_engine_NativeTinyAsr_nativeDiarizerNew(
    _env: JNIEnv,
    _class: JClass,
    max_speakers: jint,
    threshold: jfloat,
) -> jlong {
    let d = Diarizer::new(max_speakers.max(2) as usize, threshold);
    Box::into_raw(Box::new(d)) as jlong
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_eg_bemyears_engine_NativeTinyAsr_nativeDiarizerIdentify(
    mut env: JNIEnv,
    _class: JClass,
    diarizer_ptr: jlong,
    pcm: JFloatArray,
) -> jint {
    if diarizer_ptr == 0 {
        return 1;
    }
    let samples = match read_f32_array(&env, &pcm) {
        Ok(v) => v,
        Err(e) => {
            throw_runtime(&mut env, &e);
            return 1;
        }
    };
    let d = unsafe { &mut *(diarizer_ptr as *mut Diarizer) };
    d.identify(&samples) as jint
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_eg_bemyears_engine_NativeTinyAsr_nativeDiarizerReset(
    _env: JNIEnv,
    _class: JClass,
    diarizer_ptr: jlong,
) {
    if diarizer_ptr != 0 {
        let d = unsafe { &mut *(diarizer_ptr as *mut Diarizer) };
        d.reset();
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_eg_bemyears_engine_NativeTinyAsr_nativeDiarizerFree(
    _env: JNIEnv,
    _class: JClass,
    diarizer_ptr: jlong,
) {
    if diarizer_ptr != 0 {
        unsafe {
            drop(Box::from_raw(diarizer_ptr as *mut Diarizer));
        }
    }
}
