using System;
using System.Collections;
using System.Collections.Generic;
using UnityEngine;

namespace SF
{
    // All audio is synthesised in code at startup: no audio files, nothing to license. Soft lo-fi music (a day and a night loop of the
    // same length that crossfade with the in-game light) and a small family of UI and event sounds built from bells, plucks and pads.
    public static class Sfx
    {
        public const int SR = 22050;
        public static bool Enabled = true;
        static AudioSource day, night, fx; static readonly Dictionary<string, AudioClip> clips = new Dictionary<string, AudioClip>(); static float lastPlay;
        static string Get(string k, string d) { try { return PlayerPrefs.GetString(k, d); } catch { return d; } }
        static void Set(string k, string v) { try { PlayerPrefs.SetString(k, v); PlayerPrefs.Save(); } catch { } }
        public static bool MusicOn { get { return Get("sf_music", "1") == "1"; } set { Set("sf_music", value ? "1" : "0"); } }
        public static bool SfxOn { get { return Get("sf_sfx", "1") == "1"; } set { Set("sf_sfx", value ? "1" : "0"); } }
        public static float MusicVol { get { float v; return float.TryParse(Get("sf_musicvol", ".7"), System.Globalization.NumberStyles.Float, System.Globalization.CultureInfo.InvariantCulture, out v) ? v : .5f; } set { Set("sf_musicvol", Mathf.Clamp01(value).ToString(System.Globalization.CultureInfo.InvariantCulture)); } }
        public static float SfxVol { get { float v; return float.TryParse(Get("sf_sfxvol", "1"), System.Globalization.NumberStyles.Float, System.Globalization.CultureInfo.InvariantCulture, out v) ? v : .8f; } set { Set("sf_sfxvol", Mathf.Clamp01(value).ToString(System.Globalization.CultureInfo.InvariantCulture)); } }

        // ---------- synthesis primitives ----------
        static float Hz(int midi) { return 440f * Mathf.Pow(2f, (midi - 69) / 12f); }
        static float Env(float t, float len, float a, float r) { float e = Mathf.Min(1f, t / Mathf.Max(.0005f, a)); float tail = len - t; if (tail < r) e *= Mathf.Max(0, tail / r); return e; }
        // wave 0 sine, 1 triangle, 2 bell (inharmonic partials, long decay), 3 pluck (fast-decaying upper partial)
        static void Voice(float[] buf, float startSec, float hz, float len, int wave, float gain, float attack, float release, bool wrap = false, float decay = 0f)
        {
            int n = (int)(len * SR), s0 = (int)(startSec * SR); float w = 2f * Mathf.PI * hz / SR;
            for (int i = 0; i < n; i++)
            {
                float t = i / (float)SR, ph = w * i, v;
                switch (wave)
                {
                    case 1: v = 2f * Mathf.Abs(2f * (ph / (2f * Mathf.PI) - Mathf.Floor(ph / (2f * Mathf.PI) + .5f))) - 1f; break;
                    case 2: v = Mathf.Sin(ph) + .45f * Mathf.Sin(ph * 2.76f) * Mathf.Exp(-t * 6f) + .22f * Mathf.Sin(ph * 5.4f) * Mathf.Exp(-t * 11f); break;
                    case 3: v = Mathf.Sin(ph) + .5f * Mathf.Sin(ph * 2f) * Mathf.Exp(-t * 14f) + .2f * Mathf.Sin(ph * 3f) * Mathf.Exp(-t * 22f); break;
                    default: v = Mathf.Sin(ph); break;
                }
                float e = Env(t, len, attack, release) * (decay > 0 ? Mathf.Exp(-t * decay) : 1f); int idx = s0 + i;
                if (idx >= buf.Length) { if (!wrap) break; idx %= buf.Length; } buf[idx] += v * e * gain;
            }
        }
        static void Noise(float[] buf, float startSec, float len, float gain, int seed, float lp)
        {
            var r = new System.Random(seed); int n = (int)(len * SR), s0 = (int)(startSec * SR); float y = 0;
            for (int i = 0; i < n && s0 + i < buf.Length; i++) { y += lp * (((float)r.NextDouble() * 2f - 1f) - y); buf[s0 + i] += y * gain * Mathf.Exp(-i / (float)n * 5f); }
        }
        // phone speakers are quiet: peaks go near full scale (0.95 max, never clip)
        static void Normalize(float[] b, float peak)
        {
            float m = 0; for (int i = 0; i < b.Length; i++) m = Mathf.Max(m, Mathf.Abs(b[i])); if (m < 1e-6f) return; float g = Mathf.Min(.95f, peak * 1.7f) / m; for (int i = 0; i < b.Length; i++) b[i] *= g;
        }
        // Schroeder reverb; on a doubled buffer so a loop's tail wraps into its start
        static float[] Reverb(float[] x, float mix)
        {
            int N = x.Length; var y = new float[N * 2]; for (int i = 0; i < y.Length; i++) y[i] = x[i % N]; int[] d = { 779, 839, 911, 953 }; var wet = new float[y.Length];
            foreach (int dl in d) { var line = new float[dl]; float lpf = 0; for (int i = 0; i < y.Length; i++) { int k = i % dl; lpf += .45f * (line[k] - lpf); float o = y[i] + lpf * .78f; line[k] = o; wet[i] += o * .25f; } }
            var res = new float[N]; for (int i = 0; i < N; i++) res[i] = x[i] * (1f - mix * .5f) + wet[N + i] * mix * .5f; return res;
        }

        // ---------- sound effects ----------
        public static float[] Synth(string name)
        {
            float[] b; switch (name)
            {
                case "click": b = new float[(int)(.07f * SR)]; Voice(b, 0, 1180, .06f, 0, .6f, .001f, .05f, false, 40f); Noise(b, 0, .012f, .08f, 1, .5f); Normalize(b, .45f); return b;
                case "back": b = new float[(int)(.08f * SR)]; Voice(b, 0, 760, .07f, 0, .6f, .001f, .06f, false, 38f); Normalize(b, .4f); return b;
                case "confirm": b = new float[(int)(.32f * SR)]; Voice(b, 0, Hz(72), .24f, 3, .5f, .003f, .2f, false, 9f); Voice(b, .07f, Hz(79), .24f, 3, .5f, .003f, .2f, false, 9f); Normalize(b, .5f); return b;
                case "error": b = new float[(int)(.34f * SR)]; Voice(b, 0, Hz(45), .16f, 1, .5f, .004f, .1f, false, 6f); Voice(b, .15f, Hz(43), .18f, 1, .5f, .004f, .12f, false, 6f); Normalize(b, .45f); return b;
                case "coin": b = new float[(int)(.7f * SR)]; Voice(b, 0, Hz(88), .6f, 2, .5f, .001f, .4f, false, 5f); Voice(b, .06f, Hz(95), .55f, 2, .4f, .001f, .4f, false, 6f); Normalize(b, .5f); return b;
                case "notify": b = new float[(int)(.6f * SR)]; Voice(b, 0, Hz(79), .5f, 2, .5f, .002f, .35f, false, 5f); Normalize(b, .4f); return b;
                case "research": b = new float[(int)(1.0f * SR)]; int[] ar = { 72, 76, 79, 84 }; for (int i = 0; i < 4; i++) Voice(b, i * .11f, Hz(ar[i]), .6f, 2, .45f, .002f, .4f, false, 4.5f); Normalize(b, .5f); return b;
                case "launch": b = new float[(int)(1.7f * SR)]; foreach (int m in new[] { 60, 64, 67, 72 }) Voice(b, 0, Hz(m), 1.5f, 1, .25f, .15f, .8f); for (int i = 0; i < 5; i++) Voice(b, .35f + i * .09f, Hz(84 + i * 2), .5f, 2, .3f, .002f, .3f, false, 6f); Normalize(b, .55f); return b;
                case "alert": b = new float[(int)(.7f * SR)]; Voice(b, 0, Hz(64), .3f, 0, .5f, .01f, .2f, false, 3f); Voice(b, .3f, Hz(57), .38f, 0, .5f, .01f, .3f, false, 3f); Normalize(b, .45f); return b;
                case "stinger": b = new float[(int)(3.2f * SR)]; foreach (int m in new[] { 48, 55, 60, 64, 67, 71 }) Voice(b, 0, Hz(m), 3.0f, 1, .16f, .9f, 1.4f); for (int i = 0; i < 6; i++) Voice(b, 1.0f + i * .16f, Hz(72 + new[] { 0, 4, 7, 12, 16, 19 }[i]), 1.4f, 2, .3f, .002f, .8f, false, 3f); b = Reverb(b, .5f); Normalize(b, .6f); return b;
                case "fail": b = new float[(int)(1.4f * SR)]; foreach (int m in new[] { 45, 48, 52 }) Voice(b, 0, Hz(m), 1.3f, 1, .25f, .2f, .9f, false, 1.5f); Normalize(b, .45f); return b;
                case "music_day": return Music(false);
                default: return Music(true);   // music_night
            }
        }
        // ---------- music: eight bars at 72 BPM, seamless loop ----------
        static float[] Music(bool night)
        {
            float beat = 60f / 72f, bar = beat * 4f; int bars = 8; var b = new float[(int)(bar * bars * SR)];
            int[][] chords = night ? new[] { new[] { 57, 60, 64, 67, 71 }, new[] { 53, 57, 60, 64 }, new[] { 60, 64, 67, 71, 74 }, new[] { 52, 55, 59, 62 } } : new[] { new[] { 60, 64, 67, 71 }, new[] { 57, 60, 64, 67 }, new[] { 53, 57, 60, 64 }, new[] { 55, 59, 62, 64 } };
            // bass sits at 100-200 Hz: below that phone speakers play nothing
            int[] roots = night ? new[] { 45, 41, 48, 40 } : new[] { 48, 45, 41, 43 }; int[] pent = night ? new[] { 69, 72, 74, 76, 79, 81 } : new[] { 72, 74, 76, 79, 81, 84 }; var rnd = new System.Random(night ? 7 : 3);
            float[] pad = new float[b.Length], mel = new float[b.Length], low = new float[b.Length], hat = new float[b.Length];
            for (int br = 0; br < bars; br++)
            {
                float t0 = br * bar; var ch = chords[br % 4];
                foreach (int m in ch) { Voice(pad, t0, Hz(m), bar + 1.4f, 1, .06f, 1.3f, 1.6f, true); Voice(pad, t0, Hz(m) * 1.004f, bar + 1.4f, 0, .05f, 1.3f, 1.6f, true); }
                Voice(low, t0, Hz(roots[br % 4]), beat * 1.9f, 0, .3f, .02f, .5f, true); Voice(low, t0 + beat * 2f, Hz(roots[br % 4]), beat * 1.9f, 0, .24f, .02f, .5f, true);
                for (int h = 0; h < 8; h++) { if (rnd.NextDouble() < (night ? .18 : .4)) Voice(mel, t0 + h * beat * .5f, Hz(pent[rnd.Next(pent.Length)]), 1.9f, 2, .18f, .004f, 1.2f, true, 1.1f); if (!night && h % 2 == 1) Noise(hat, t0 + h * beat * .5f, .03f, .05f, br * 8 + h, .6f); }
            }
            for (int i = 0; i < b.Length; i++) b[i] = pad[i] + mel[i] * 1.0f + low[i] + hat[i];
            b = Reverb(b, .35f); Normalize(b, .55f); return b;
        }

        // ---------- playback ----------
        static AudioClip Clip(string name, float[] data, bool loop) { var c = AudioClip.Create(name, data.Length, 1, SR, false); c.SetData(data, 0); return c; }
        public static void Init(GameObject host, bool enable)
        {
            // nothing is audible without an AudioListener, and the cameras are created in code: this was the reason for total silence on a device
            if (UnityEngine.Object.FindFirstObjectByType<AudioListener>() == null) host.AddComponent<AudioListener>();
            AudioListener.pause = false; AudioListener.volume = 1f; Enabled = enable; if (!enable) return;
            // every step is guarded: one failure must not silence the rest, and the reason is shown in System > Sound
            try { fx = host.AddComponent<AudioSource>(); fx.playOnAwake = false; fx.spatialBlend = 0; } catch (System.Exception e) { LastError = "fx: " + e.Message; }
            foreach (var n in new[] { "click", "back", "confirm", "error", "coin", "notify", "research", "launch", "alert", "stinger", "fail" }) { try { clips[n] = Clip(n, Synth(n), false); } catch (System.Exception e) { LastError = n + ": " + e.Message; } }
            try { day = host.AddComponent<AudioSource>(); night = host.AddComponent<AudioSource>(); foreach (var s in new[] { day, night }) { s.loop = true; s.playOnAwake = false; s.spatialBlend = 0; s.volume = 0; } } catch (System.Exception e) { LastError = "loops: " + e.Message; }
            try { LoadTracks(host); } catch (System.Exception e) { tracks = null; LastError = "tracks: " + e.Message; }
            try { if (tracks == null) Boot.Host.StartCoroutine(BuildMusic()); } catch (System.Exception e) { LastError = "synth music: " + e.Message; }   // pre-rendered soundtrack when present, synthesised loops otherwise
        }

        public static string LastError = "";
        public static string Status()
        {
            var sb = new System.Text.StringBuilder();
            sb.Append("engine on: ").Append(Enabled).Append(" · listener: ").Append(UnityEngine.Object.FindFirstObjectByType<AudioListener>() != null).Append(" · output ").Append(AudioSettings.outputSampleRate).Append(" Hz\n");
            sb.Append("effects ").Append(clips.Count).Append(" clips · fx source: ").Append(fx != null).Append(" · master ").Append(AudioListener.volume.ToString("0.0")).Append(AudioListener.pause ? " PAUSED" : "").Append("\n");
            sb.Append("soundtrack: ").Append(tracks != null ? "files loaded" : "synthesised loops").Append(tracks != null && cur >= 0 ? " · track " + cur + (ts[act] != null && ts[act].isPlaying ? " playing, vol " + ts[act].volume.ToString("0.00") : " NOT playing") : "").Append("\n");
            if (LastError.Length > 0) sb.Append("error: ").Append(LastError);
            return sb.ToString();
        }
        // a plain tone through a brand-new source: if this is silent the problem is the device or the Unity audio engine, not the game's sound code
        public static void Beep()
        {
            var g = new GameObject("Beep"); var s = g.AddComponent<AudioSource>(); s.spatialBlend = 0; int n = SR / 2; var d = new float[n]; for (int i = 0; i < n; i++) d[i] = Mathf.Sin(2f * Mathf.PI * 660f * i / SR) * .6f * Mathf.Min(1f, i / 400f) * Mathf.Min(1f, (n - i) / 800f);
            var c = AudioClip.Create("beep", n, 1, SR, false); c.SetData(d, 0); s.PlayOneShot(c, 1f); UnityEngine.Object.Destroy(g, 1.2f);
        }

        // ---------- soundtrack: one full-length track per company stage plus a night piece, and three ambience beds ----------
        static AudioClip[] tracks, tracksB, beds, ev; static int variant; static float variantT; static readonly AudioSource[] ts = new AudioSource[2]; static AudioSource[] bs; static int cur = -1, act;
        public static bool Raining;   // set by the campus weather
        static void LoadTracks(GameObject host)
        {
            var t = new AudioClip[6]; var tb = new AudioClip[6]; bool any = false; for (int i = 0; i < 6; i++) { t[i] = Resources.Load<AudioClip>("Audio/music_" + i); tb[i] = Resources.Load<AudioClip>("Audio/music_" + i + "b"); any |= t[i] != null; } tracksB = tb; ev = new[] { Resources.Load<AudioClip>("Audio/music_title"), Resources.Load<AudioClip>("Audio/music_victory"), Resources.Load<AudioClip>("Audio/music_over"), Resources.Load<AudioClip>("Audio/music_crisis"), Resources.Load<AudioClip>("Audio/music_ai") };
            if (!any) return; tracks = t; beds = new[] { Resources.Load<AudioClip>("Audio/amb_city"), Resources.Load<AudioClip>("Audio/amb_night"), Resources.Load<AudioClip>("Audio/amb_rain") }; bs = new AudioSource[3];
            for (int k = 0; k < 2; k++) { ts[k] = host.AddComponent<AudioSource>(); ts[k].loop = true; ts[k].playOnAwake = false; ts[k].spatialBlend = 0; ts[k].volume = 0; }
            for (int k = 0; k < 3; k++) { bs[k] = host.AddComponent<AudioSource>(); bs[k].loop = true; bs[k].playOnAwake = false; bs[k].spatialBlend = 0; bs[k].volume = 0; bs[k].clip = beds[k]; if (beds[k] != null) bs[k].Play(); }
        }
        static void TickTracks(float dt, float n, float v)
        {
            var gs = Game.S; int want;   // 0-5 era tracks, 6 title, 7 victory, 8 game over, 9 crisis, 10 AI revolution
            if (gs == null) want = 6; else if (gs.gameOver) want = 8; else if (gs.won) want = 7; else if (gs.mode == 0 && (gs.cash < 250000f || gs.negMonths > 0)) want = 9; else if (n > .55f) want = 5; else if (gs.aiw.revolution && gs.stage >= 2) want = 10; else want = Mathf.Clamp(gs.stage, 0, 4);
            if (want >= 6 && ev[want - 6] == null) want = gs != null ? (n > .55f ? 5 : Mathf.Clamp(gs.stage, 0, 4)) : 0; if (want < 6 && tracks[want] == null) want = System.Array.FindIndex(tracks, c => c != null);
            variantT += dt; if (variantT > 420f) { variantT = 0; variant = 1 - variant; cur = -1; }   // every seven minutes the other piece of the same era takes over
            if (want != cur) { act = 1 - act; ts[act].clip = want >= 6 ? ev[want - 6] : variant == 1 && tracksB[want] != null ? tracksB[want] : tracks[want]; ts[act].time = 0; ts[act].Play(); cur = want; }
            for (int k = 0; k < 2; k++) { float tg = k == act ? v : 0f; ts[k].volume = Mathf.MoveTowards(ts[k].volume, tg, dt * .3f); if (k != act && ts[k].volume <= 0f && ts[k].isPlaying) ts[k].Stop(); }
            float sv = SfxOn ? SfxVol : 0f, rain = Raining ? 1f : 0f; float[] tgt = { (1f - n) * (1f - .7f * rain) * .35f * sv, n * (1f - .8f * rain) * .4f * sv, rain * .5f * sv };
            for (int k = 0; k < 3; k++) if (bs[k] != null) bs[k].volume = Mathf.MoveTowards(bs[k].volume, tgt[k], dt * .25f);
        }
        static IEnumerator BuildMusic()
        {
            // the loops are pure maths, so they are rendered on a worker thread and the game never stalls
            var td = System.Threading.Tasks.Task.Run(() => Synth("music_day")); var tn = System.Threading.Tasks.Task.Run(() => Synth("music_night"));
            while (!td.IsCompleted || !tn.IsCompleted) yield return null;
            day.clip = Clip("music_day", td.Result, true); night.clip = Clip("music_night", tn.Result, true); day.Play(); night.Play();
        }
        public static void Play(string name, float vol = 1f)
        {
            if (!Enabled || fx == null || !SfxOn) return; AudioClip c; if (!clips.TryGetValue(name, out c)) return;
            if ((name == "click" || name == "notify") && Time.unscaledTime - lastPlay < .05f) return; lastPlay = Time.unscaledTime; fx.PlayOneShot(c, vol * SfxVol);
        }
        public static void Click() { Play("click"); }
        // crossfade the two aligned loops with the light of the campus
        public static void Tick(float dt)
        {
            if (!Enabled || day == null) return; float n = Lighting.I != null ? Mathf.Clamp01(Lighting.I.Night) : 0f, v = MusicOn ? MusicVol : 0f;
            if (tracks != null) { TickTracks(dt, n, v); day.volume = night.volume = 0f; return; }
            float k = 1f - Mathf.Exp(-dt * 1.2f); day.volume = Mathf.Lerp(day.volume, v * (1f - n), k); night.volume = Mathf.Lerp(night.volume, v * n, k);
        }

        // 16-bit mono WAV bytes, used by the audio check to export what the game plays
        public static byte[] Wav(float[] d)
        {
            var ms = new System.IO.MemoryStream(); var w = new System.IO.BinaryWriter(ms); int n = d.Length;
            w.Write(new[] { 'R', 'I', 'F', 'F' }); w.Write(36 + n * 2); w.Write(new[] { 'W', 'A', 'V', 'E', 'f', 'm', 't', ' ' }); w.Write(16); w.Write((short)1); w.Write((short)1); w.Write(SR); w.Write(SR * 2); w.Write((short)2); w.Write((short)16); w.Write(new[] { 'd', 'a', 't', 'a' }); w.Write(n * 2);
            for (int i = 0; i < n; i++) w.Write((short)(Mathf.Clamp(d[i], -1f, 1f) * 32767f)); return ms.ToArray();
        }
    }
}
