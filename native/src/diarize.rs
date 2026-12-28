//! Lightweight, 0-MB-overhead offline acoustic speaker diarizer.
//!
//! Extracts a 30-dim speaker embedding per speech segment:
//! - 13 MFCCs (c1..c13) mean + 13 MFCCs std (26 dims)
//! - Autocorrelation pitch log(F0) mean + std (2 dims)
//! - Spectral centroid mean + std (2 dims)
//!
//! Performs online cosine-similarity clustering with EMA centroid updates.
//! Best for turn-taking conversations (2–4 speakers); requires >= 0.6 s of
//! voiced audio to introduce a new speaker so short interjections do not flip IDs.

use std::f32::consts::PI;

const SAMPLE_RATE: f32 = 16_000.0;
const FRAME_LEN: usize = 400; // 25 ms @ 16 kHz
const HOP_LEN: usize = 160; // 10 ms @ 16 kHz
const N_FFT: usize = 512;
const N_BINS: usize = N_FFT / 2 + 1;
const N_MELS: usize = 20;
const N_MFCC: usize = 13; // c1..c13
const FEAT_DIM: usize = N_MFCC + 2; // + log(F0) + spectral centroid
const EMB_DIM: usize = FEAT_DIM * 2; // mean + std
const MIN_VOICED_FRAMES: usize = 60; // ~0.6 s of voiced audio to create a new speaker
const MIN_FRAMES_ANY: usize = 12;

fn hz_to_mel(hz: f32) -> f32 {
    2595.0 * (1.0 + hz / 700.0).log10()
}

fn mel_to_hz(mel: f32) -> f32 {
    700.0 * (10.0f32.powf(mel / 2595.0) - 1.0)
}

/// Iterative radix-2 Cooley-Tukey FFT in-place (N must be a power of 2).
fn fft_in_place(re: &mut [f32], im: &mut [f32]) {
    let n = re.len();
    let mut j = 0usize;
    for i in 1..n {
        let mut bit = n >> 1;
        while (j & bit) != 0 {
            j ^= bit;
            bit >>= 1;
        }
        j ^= bit;
        if i < j {
            re.swap(i, j);
            im.swap(i, j);
        }
    }

    let mut len = 2usize;
    while len <= n {
        let half = len >> 1;
        let angle = -2.0 * PI / (len as f32);
        let wlen_re = angle.cos();
        let wlen_im = angle.sin();
        let mut i = 0usize;
        while i < n {
            let mut w_re = 1.0f32;
            let mut w_im = 0.0f32;
            for k in 0..half {
                let u_re = re[i + k];
                let u_im = im[i + k];
                let v_re = re[i + k + half] * w_re - im[i + k + half] * w_im;
                let v_im = re[i + k + half] * w_im + im[i + k + half] * w_re;
                re[i + k] = u_re + v_re;
                im[i + k] = u_im + v_im;
                re[i + k + half] = u_re - v_re;
                im[i + k + half] = u_im - v_im;
                let next_re = w_re * wlen_re - w_im * wlen_im;
                let next_im = w_re * wlen_im + w_im * wlen_re;
                w_re = next_re;
                w_im = next_im;
            }
            i += len;
        }
        len <<= 1;
    }
}

pub struct Diarizer {
    max_speakers: usize,
    threshold: f32,
    centroids: Vec<[f32; EMB_DIM]>,
    last_speaker: i32,
    hann: [f32; FRAME_LEN],
    mel_filters: Vec<Vec<(usize, f32)>>,
    dct_cos: [[f32; N_MELS]; N_MFCC],
}

impl Diarizer {
    pub fn new(max_speakers: usize, threshold: f32) -> Self {
        let mut hann = [0.0f32; FRAME_LEN];
        for (i, w) in hann.iter_mut().enumerate() {
            *w = 0.5 - 0.5 * (2.0 * PI * (i as f32) / ((FRAME_LEN - 1) as f32)).cos();
        }

        let mel_min = hz_to_mel(120.0);
        let mel_max = hz_to_mel(7000.0);
        let mut bin_points = [0usize; N_MELS + 2];
        for (m, bp) in bin_points.iter_mut().enumerate() {
            let mel = mel_min + (mel_max - mel_min) * (m as f32) / ((N_MELS + 1) as f32);
            let hz = mel_to_hz(mel);
            let bin = ((hz * (N_FFT as f32)) / SAMPLE_RATE).round() as isize;
            *bp = bin.clamp(0, (N_BINS - 1) as isize) as usize;
        }

        let mut mel_filters = Vec::with_capacity(N_MELS);
        for m in 0..N_MELS {
            let left = bin_points[m];
            let center = bin_points[m + 1];
            let right = bin_points[m + 2];
            let mut weights = Vec::new();
            if center > left {
                for k in left..center {
                    let w = (k - left) as f32 / (center - left) as f32;
                    if w > 0.0 {
                        weights.push((k, w));
                    }
                }
            }
            if right > center {
                for k in center..=right {
                    let w = (right - k) as f32 / (right - center) as f32;
                    if w > 0.0 {
                        weights.push((k, w));
                    }
                }
            }
            mel_filters.push(weights);
        }

        let mut dct_cos = [[0.0f32; N_MELS]; N_MFCC];
        for c in 0..N_MFCC {
            let k = (c + 1) as f32; // skip c0 (loudness)
            for m in 0..N_MELS {
                dct_cos[c][m] = (PI * k * (m as f32 + 0.5) / (N_MELS as f32)).cos();
            }
        }

        Self {
            max_speakers: max_speakers.clamp(2, 6),
            threshold: threshold.clamp(0.4, 0.98),
            centroids: Vec::new(),
            last_speaker: 1,
            hann,
            mel_filters,
            dct_cos,
        }
    }

    pub fn reset(&mut self) {
        self.centroids.clear();
        self.last_speaker = 1;
    }

    /// Identifies the 1-based speaker ID for the given 16 kHz mono PCM segment.
    pub fn identify(&mut self, pcm: &[f32]) -> i32 {
        let Some((emb, voiced_frames)) = self.extract_embedding(pcm) else {
            return self.last_speaker;
        };

        if self.centroids.is_empty() {
            if voiced_frames >= MIN_FRAMES_ANY {
                self.centroids.push(emb);
                self.last_speaker = 1;
            }
            return 1;
        }

        let mut best_idx = 0usize;
        let mut best_sim = -2.0f32;
        for (i, c) in self.centroids.iter().enumerate() {
            let sim = dot(&emb, c);
            if sim > best_sim {
                best_sim = sim;
                best_idx = i;
            }
        }

        if best_sim >= self.threshold
            || self.centroids.len() >= self.max_speakers
            || voiced_frames < MIN_VOICED_FRAMES
        {
            // Gently update matched centroid with EMA when the segment is long enough.
            if voiced_frames >= MIN_FRAMES_ANY && best_sim >= self.threshold {
                let c = &mut self.centroids[best_idx];
                for i in 0..EMB_DIM {
                    c[i] = 0.85 * c[i] + 0.15 * emb[i];
                }
                l2_normalize(c);
            }
            let id = (best_idx + 1) as i32;
            self.last_speaker = id;
            id
        } else {
            self.centroids.push(emb);
            let id = self.centroids.len() as i32;
            self.last_speaker = id;
            id
        }
    }

    fn extract_embedding(&self, pcm: &[f32]) -> Option<([f32; EMB_DIM], usize)> {
        if pcm.len() < FRAME_LEN {
            return None;
        }

        // First pass: estimate frame energies to pick voiced frames cleanly.
        let mut frame_starts = Vec::new();
        let mut energies = Vec::new();
        let mut start = 0usize;
        while start + FRAME_LEN <= pcm.len() {
            let mut sq = 0.0f32;
            for i in 0..FRAME_LEN {
                let s = pcm[start + i];
                sq += s * s;
            }
            let rms = (sq / (FRAME_LEN as f32)).sqrt();
            frame_starts.push(start);
            energies.push(rms);
            start += HOP_LEN;
        }
        if frame_starts.is_empty() {
            return None;
        }

        let mut sorted = energies.clone();
        sorted.sort_by(|a, b| a.partial_cmp(b).unwrap_or(std::cmp::Ordering::Equal));
        let p85 = sorted[(sorted.len() * 85 / 100).min(sorted.len() - 1)];
        let gate = (p85 * 0.25).max(0.012);

        let mut sum = [0.0f64; FEAT_DIM];
        let mut sum_sq = [0.0f64; FEAT_DIM];
        let mut voiced = 0usize;

        let mut re = [0.0f32; N_FFT];
        let mut im = [0.0f32; N_FFT];
        let mut power = [0.0f32; N_BINS];
        let mut log_mel = [0.0f32; N_MELS];

        for (idx, &s0) in frame_starts.iter().enumerate() {
            if energies[idx] < gate {
                continue;
            }
            voiced += 1;

            // Windowed FFT
            re.fill(0.0);
            im.fill(0.0);
            for i in 0..FRAME_LEN {
                re[i] = pcm[s0 + i] * self.hann[i];
            }
            fft_in_place(&mut re, &mut im);

            let mut spec_num = 0.0f32;
            let mut spec_den = 1e-9f32;
            for k in 0..N_BINS {
                let p = re[k] * re[k] + im[k] * im[k];
                power[k] = p;
                spec_num += (k as f32) * p;
                spec_den += p;
            }
            // Normalized spectral centroid in [0, 1] scaled gently
            let centroid = (spec_num / spec_den) / (N_BINS as f32);

            // Log-Mel energies
            for (m, weights) in self.mel_filters.iter().enumerate() {
                let mut e = 1e-8f32;
                for &(k, w) in weights {
                    e += power[k] * w;
                }
                log_mel[m] = e.ln();
            }

            // 13 MFCCs (c1..c13)
            let mut feat = [0.0f32; FEAT_DIM];
            for c in 0..N_MFCC {
                let mut acc = 0.0f32;
                for m in 0..N_MELS {
                    acc += log_mel[m] * self.dct_cos[c][m];
                }
                feat[c] = acc * 0.1; // scale into similar range as pitch/centroid
            }

            // Autocorrelation pitch estimate (70 Hz - 350 Hz -> lag 45..228)
            let log_f0 = estimate_log_f0(&pcm[s0..s0 + FRAME_LEN]);
            feat[N_MFCC] = log_f0;
            feat[N_MFCC + 1] = centroid * 2.5;

            for d in 0..FEAT_DIM {
                let v = feat[d] as f64;
                sum[d] += v;
                sum_sq[d] += v * v;
            }
        }

        if voiced < MIN_FRAMES_ANY {
            return None;
        }

        let inv_n = 1.0 / (voiced as f64);
        let mut emb = [0.0f32; EMB_DIM];
        for d in 0..FEAT_DIM {
            let mean = sum[d] * inv_n;
            let var = (sum_sq[d] * inv_n - mean * mean).max(0.0);
            let std = var.sqrt();
            emb[d] = mean as f32;
            // Weight std slightly lower than mean for stability across varying mic volume
            emb[FEAT_DIM + d] = (std * 0.6) as f32;
        }
        l2_normalize(&mut emb);
        Some((emb, voiced))
    }
}

fn estimate_log_f0(frame: &[f32]) -> f32 {
    let min_lag = 45usize; // ~355 Hz
    let max_lag = 228usize; // ~70 Hz
    let mut e0 = 1e-8f32;
    for &s in frame {
        e0 += s * s;
    }
    let mut best_lag = 0usize;
    let mut best_r = 0.0f32;
    for lag in min_lag..=max_lag.min(frame.len() - 1) {
        let mut acc = 0.0f32;
        let lim = frame.len() - lag;
        for i in 0..lim {
            acc += frame[i] * frame[i + lag];
        }
        let r = acc / e0;
        if r > best_r {
            best_r = r;
            best_lag = lag;
        }
    }
    if best_lag > 0 && best_r > 0.28 {
        let f0 = SAMPLE_RATE / (best_lag as f32);
        // Normalize log(F0) around ~150 Hz so pitch carries strong speaker signal
        ((f0 / 150.0).ln()) * 1.4
    } else {
        0.0
    }
}

fn dot(a: &[f32; EMB_DIM], b: &[f32; EMB_DIM]) -> f32 {
    let mut s = 0.0f32;
    for i in 0..EMB_DIM {
        s += a[i] * b[i];
    }
    s
}

fn l2_normalize(v: &mut [f32; EMB_DIM]) {
    let mut sq = 0.0f32;
    for x in v.iter() {
        sq += *x * *x;
    }
    let norm = sq.sqrt();
    if norm > 1e-8 {
        let inv = 1.0 / norm;
        for x in v.iter_mut() {
            *x *= inv;
        }
    }
}
