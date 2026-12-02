using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using UnityEngine;
using SF;

namespace SF.Tools
{
    // Audio cannot be listened to in a headless build, so this checks what can be measured (levels, clicks, loop seams, pitch, brightness)
    // and exports WAV files so a person can listen.
    public static class SfxCheck
    {
        public static void Run()
        {
            try { Check(); } catch (Exception e) { UnityEngine.Debug.LogError("SFXCHECK EXCEPTION " + e); UnityEditor.EditorApplication.Exit(2); return; }
            UnityEditor.EditorApplication.Exit(0);
        }
        static float Goertzel(float[] x, int from, int n, float hz)
        {
            float w = 2f * Mathf.PI * hz / Sfx.SR, c = 2f * Mathf.Cos(w), s0, s1 = 0, s2 = 0; for (int i = 0; i < n; i++) { s0 = x[from + i] + c * s1 - s2; s2 = s1; s1 = s0; }
            return Mathf.Sqrt(Mathf.Max(0, s1 * s1 + s2 * s2 - c * s1 * s2)) / n;
        }
        static float Centroid(float[] x)
        {
            float num = 0, den = 0; int n = Mathf.Min(x.Length, Sfx.SR * 8); for (float hz = 100; hz < 5000; hz *= 1.06f) { float m = Goertzel(x, 0, n, hz); num += hz * m; den += m; } return num / Mathf.Max(1e-6f, den);
        }
        static void Check()
        {
            string dir = Environment.GetEnvironmentVariable("SF_AUDIO_OUT") ?? "/tmp/sf_audio"; Directory.CreateDirectory(dir);
            foreach (var name in new[] { "click", "back", "confirm", "error", "coin", "notify", "research", "launch", "alert", "stinger", "fail", "music_day", "music_night" })
            {
                var sw = Stopwatch.StartNew(); var d = Sfx.Synth(name); sw.Stop(); bool loop = name.StartsWith("music"); float peak = 0, sum = 0;
                foreach (float v in d) { if (float.IsNaN(v) || float.IsInfinity(v)) throw new Exception(name + " has NaN"); peak = Mathf.Max(peak, Mathf.Abs(v)); sum += v * v; }
                float rms = Mathf.Sqrt(sum / d.Length); UnityEngine.Debug.Log("SFX " + name + ": " + (d.Length / (float)Sfx.SR).ToString("0.00") + "s peak " + peak.ToString("0.00") + " rms " + rms.ToString("0.000") + " synth " + sw.ElapsedMilliseconds + "ms");
                if (peak > .98f || peak < .3f) throw new Exception(name + " level out of range " + peak); if (rms < (loop ? .03f : .01f)) throw new Exception(name + " is nearly silent");
                if (!loop) { int tail = Sfx.SR / 200; for (int i = d.Length - tail; i < d.Length; i++) if (Mathf.Abs(d[i]) > .03f) throw new Exception(name + " ends with a click"); }
                else
                {
                    float seam = Mathf.Abs(d[0] - d[d.Length - 1]), typical = 0; for (int i = 1000; i < 2000; i++) typical += Mathf.Abs(d[i] - d[i - 1]); typical /= 1000f; if (seam > typical * 8f + .02f) throw new Exception(name + " loop seam clicks (" + seam + " vs " + typical + ")");
                    if (sw.ElapsedMilliseconds > 4000) throw new Exception(name + " synthesis too slow");
                }
                File.WriteAllBytes(Path.Combine(dir, name + ".wav"), Sfx.Wav(d));
            }
            var cf = Sfx.Synth("confirm"); int n = Sfx.SR / 14; float best = 0, bestHz = 0; for (float hz = 300; hz < 1500; hz += 4) { float m = Goertzel(cf, 0, n, hz); if (m > best) { best = m; bestHz = hz; } }
            if (Mathf.Abs(bestHz - 523.25f) > 30f) throw new Exception("confirm starts at " + bestHz + " Hz, expected about 523"); UnityEngine.Debug.Log("confirm pitch " + bestHz);
            var day = Sfx.Synth("music_day"); var night = Sfx.Synth("music_night"); if (day.Length != night.Length) throw new Exception("day and night loops must be the same length to crossfade");
            float cd = Centroid(day), cn = Centroid(night); UnityEngine.Debug.Log("brightness day " + cd + " Hz, night " + cn + " Hz"); if (cd <= cn) throw new Exception("the day loop should be brighter than the night loop");
            UnityEngine.Debug.Log("SFXCHECK PASSED");
        }
    }
}
