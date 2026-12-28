#!/usr/bin/env node
// TinyASR PoC: raw f32le 16kHz mono PCM file -> Egyptian Arabic transcript (offline, WASM single-thread)
import fs from 'fs'; import zlib from 'zlib'; import path from 'path';
import { fileURLToPath } from 'url';
const dir = path.dirname(fileURLToPath(import.meta.url));
const [pcmPath, lang = 'ar-EG'] = process.argv.slice(2);
if (!pcmPath) { console.error('usage: transcribe.mjs <pcm.f32> [lang]'); process.exit(1); }
const t0 = performance.now();
const wasm = fs.readFileSync(path.join(dir, 'tinyasr.wasm'));
const ex = new WebAssembly.Instance(new WebAssembly.Module(wasm), { env: { now: () => performance.now() / 1000 } }).exports;
const MEM = ex.memory;
const mem = () => new Uint8Array(MEM.buffer);
const str = p => { if (!p) return null; const m = mem(); let e = p; while (m[e]) e++; return new TextDecoder().decode(m.slice(p, e)); };
const put = b => { const p = ex.tinyasr_alloc(b.length); mem().set(b, p); return [p, b.length]; };
const model = zlib.gunzipSync(fs.readFileSync(path.join(dir, 'models/ar.tzf.gz')));
const vad = zlib.gunzipSync(fs.readFileSync(path.join(dir, 'models/silero_vad.onnx.gz')));
const a = put(model), v = put(vad), err = ex.tinyasr_alloc(512);
const M = ex.tinyasr_load(a[0], a[1], v[0], v[1], err, 512);
if (!M) { console.error('load failed:', str(err)); process.exit(1); }
const loadMs = performance.now() - t0;
const raw = fs.readFileSync(pcmPath);
const x = new Float32Array(raw.buffer, raw.byteOffset, Math.floor(raw.length / 4));
const l = put(new TextEncoder().encode(lang + '\0'));
const f = ex.tinyasr_file_new(M, l[0], 1, err, 512);
if (!f) { console.error('file_new failed:', str(err)); process.exit(1); }
const words = [];
const drain = () => { for (let r; (r = ex.tinyasr_file_next(f));) words.push(...JSON.parse(str(r))); };
const t1 = performance.now();
for (let off = 0; off < x.length; off += 80000) {
  const ch = x.subarray(off, Math.min(off + 80000, x.length));
  const p = ex.tinyasr_alloc(ch.length * 4);
  new Float32Array(MEM.buffer, p, ch.length).set(ch);
  ex.tinyasr_file_push(f, p, ch.length);
  ex.tinyasr_dealloc(p, ch.length * 4);
  drain();
}
ex.tinyasr_file_finish(f); drain();
const secs = x.length / 16000, took = (performance.now() - t1) / 1000;
console.log(words.map(w => w.w ?? w.text ?? w.word ?? '').join(' ').replace(/\s+([،.؟!])/g, '$1').trim() || JSON.stringify(words));
console.error(`[tinyasr] audio=${secs.toFixed(1)}s transcribe=${took.toFixed(2)}s speed=${(secs / took).toFixed(1)}x realtime load=${(loadMs / 1000).toFixed(2)}s lang=${str(ex.tinyasr_file_lang(f))} rss=${(process.memoryUsage().rss / 1048576).toFixed(0)}MB words=${words.length}`);
if (process.env.WORDS_JSON) console.error(JSON.stringify(words.slice(0, 5)));
