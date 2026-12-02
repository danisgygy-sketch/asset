using System;
using System.Collections;
using System.Text;
using UnityEngine;
using UnityEngine.Networking;

namespace SF
{
    // Optional Gemini connection. The game is fully playable offline; with a key it becomes more adaptive:
    // TECHPULSE comments are reworded into natural community voices and the AI advisor reads your real numbers.
    // The key lives only in this device's PlayerPrefs (never in the save file) and is sent only to Google's API.
    public static class Gemini
    {
        const string KeyPref = "sf_gemini_key", ModelPref = "sf_gemini_model", CapPref = "sf_gemini_cap";
        // two independent connections, each with its own API key, request budget and queue: channel 0 is the Gulugulu CEO and the advisor, channel 1 is the netizens of TECHPULSE
        public static string LastError = ""; static readonly bool[] busy = new bool[2]; static readonly int[] used = new int[2]; public static bool Busy { get { return busy[0]; } }
        [Serializable] class GPart { public string text; } [Serializable] class GContent { public GPart[] parts; } [Serializable] class GCand { public GContent content; } [Serializable] class GResp { public GCand[] candidates; }

        static string Get(string k, string d) { try { return PlayerPrefs.GetString(k, d); } catch { return d; } }
        static void Set(string k, string v) { try { PlayerPrefs.SetString(k, v); PlayerPrefs.Save(); } catch { } }
        public static string Key { get { return Get(KeyPref, ""); } set { Set(KeyPref, (value ?? "").Trim()); } }
        public static string Key2 { get { return Get(KeyPref + "2", ""); } set { Set(KeyPref + "2", (value ?? "").Trim()); } }
        public static string KeyOf(int ch) { return ch == 1 ? Key2 : Key; }
        public static int CapOf(int ch) { int v; return int.TryParse(Get(CapPref + (ch == 1 ? "2" : ""), "30"), out v) ? v : 30; }
        public static void SetCap(int ch, int v) { Set(CapPref + (ch == 1 ? "2" : ""), Mathf.Max(0, v).ToString()); }
        public static bool NetizensOn { get { return Get("sf_gemini_net", "1") == "1"; } set { Set("sf_gemini_net", value ? "1" : "0"); } }   // let Gemini voice the netizens
        public const string DefaultModel = "gemini-3.5-flash-lite";
        // retired generations (1.x, 2.x) fall back to the default so an old saved name cannot keep returning 404
        public static string Model { get { var m = Get(ModelPref, DefaultModel); return m.StartsWith("gemini-1") || m.StartsWith("gemini-2") ? DefaultModel : m; } set { Set(ModelPref, string.IsNullOrWhiteSpace(value) ? DefaultModel : value.Trim()); } }
        [Serializable] class GModel { public string name = ""; public string[] supportedGenerationMethods = new string[0]; }
        [Serializable] class GList { public GModel[] models = new GModel[0]; }
        // choose the newest "lite" model your key can call: 3.5 first, then any lite, then any flash; null if nothing fits
        public static string PickModel(string json)
        {
            GList l; try { l = JsonUtility.FromJson<GList>(json); } catch { return null; } if (l == null || l.models == null) return null; string best = null; int bs = 0;
            foreach (var m in l.models)
            {
                if (m == null || string.IsNullOrEmpty(m.name) || Array.IndexOf(m.supportedGenerationMethods ?? new string[0], "generateContent") < 0) continue; string n = m.name.StartsWith("models/") ? m.name.Substring(7) : m.name; string lo = n.ToLowerInvariant();
                if (!lo.StartsWith("gemini") || lo.Contains("image") || lo.Contains("tts") || lo.Contains("embed") || lo.Contains("live") || lo.Contains("audio") || lo.Contains("robotics") || lo.Contains("computer")) continue;
                int sc = (lo.Contains("3.5") ? 100 : lo.Contains("3.") ? 60 : lo.Contains("2.5") ? 10 : 0) + (lo.Contains("lite") ? 50 : 0) + (lo.Contains("flash") ? 20 : 0) - (lo.Contains("preview") || lo.Contains("exp") ? 5 : 0) - (lo.Contains("pro") ? 30 : 0);
                if (sc > bs) { bs = sc; best = n; }
            }
            return best;
        }
        // ask the account which models exist and keep the best match; done gets the chosen name or null
        public static void Detect(int ch, Action<string> done)
        {
            if (Boot.Host == null || KeyOf(ch).Length <= 10) { done(null); return; } Boot.Host.StartCoroutine(DetectRoutine(ch, done));
        }
        static IEnumerator DetectRoutine(int ch, Action<string> done)
        {
            string pick = null;
            using (var rq = UnityWebRequest.Get("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200"))
            {
                rq.SetRequestHeader("x-goog-api-key", KeyOf(ch)); rq.timeout = 20; yield return rq.SendWebRequest();
                if (rq.result == UnityWebRequest.Result.Success) pick = PickModel(rq.downloadHandler.text); else LastError = rq.responseCode + " " + rq.error + " (model list)";
            }
            if (pick != null) { Model = pick; LastError = ""; }
            done(pick);
        }
        public static int MonthlyCap { get { int v; return int.TryParse(Get(CapPref, "30"), out v) ? v : 30; } set { Set(CapPref, Mathf.Max(0, value).ToString()); } }   // cost guard on requests per game month; 0 = no limit
        public static bool RivalsOn { get { return Get("sf_gemini_rivals", "1") == "1"; } set { Set("sf_gemini_rivals", value ? "1" : "0"); } }   // let Gemini act as the rival CEOs
        public static bool Ready(int ch = 0) { return !busy[ch] && KeyOf(ch).Length > 10 && (CapOf(ch) == 0 || used[ch] < CapOf(ch)); }
        public static void NewMonth() { used[0] = used[1] = 0; }

        public static string Esc(string s)
        {
            var sb = new StringBuilder(); foreach (char ch in s ?? "") { switch (ch) { case '\\': sb.Append("\\\\"); break; case '"': sb.Append("\\\""); break; case '\n': sb.Append("\\n"); break; case '\r': break; case '\t': sb.Append("\\t"); break; default: if (ch < 32) sb.Append(' '); else sb.Append(ch); break; } }
            return sb.ToString();
        }
        public static string BuildBody(string prompt, int maxTokens = 300) { return "{\"contents\":[{\"parts\":[{\"text\":\"" + Esc(prompt) + "\"}]}],\"generationConfig\":{\"maxOutputTokens\":" + maxTokens + ",\"temperature\":0.9}}"; }
        public static string ParseText(string json)
        {
            try { var r = JsonUtility.FromJson<GResp>(json); if (r != null && r.candidates != null && r.candidates.Length > 0 && r.candidates[0].content != null && r.candidates[0].content.parts != null && r.candidates[0].content.parts.Length > 0) return r.candidates[0].content.parts[0].text; } catch { }
            return null;
        }

        // done(null) on any failure: the caller keeps its offline text
        public static void Ask(string prompt, Action<string> done, int maxTokens = 300, int ch = 0)
        {
            if (!Ready(ch) || Boot.Host == null) { done(null); return; }
            busy[ch] = true; used[ch]++; Boot.Host.StartCoroutine(Request(prompt, done, maxTokens, ch));
        }
        static IEnumerator Request(string prompt, Action<string> done, int maxTokens, int ch)
        {
            string text = null; bool retried = false;
            again:
            using (var rq = new UnityWebRequest("https://generativelanguage.googleapis.com/v1beta/models/" + UnityWebRequest.EscapeURL(Model) + ":generateContent", "POST"))
            {
                rq.uploadHandler = new UploadHandlerRaw(Encoding.UTF8.GetBytes(BuildBody(prompt, maxTokens))); rq.downloadHandler = new DownloadHandlerBuffer();
                rq.SetRequestHeader("Content-Type", "application/json"); rq.SetRequestHeader("x-goog-api-key", KeyOf(ch)); rq.timeout = 20;
                yield return rq.SendWebRequest();
                if (rq.result == UnityWebRequest.Result.Success) { text = ParseText(rq.downloadHandler.text); LastError = text == null ? "Empty reply" : ""; } else LastError = rq.responseCode + " " + rq.error + " (model " + Model + ")";   // the key is never logged
                if (rq.responseCode == 404 && !retried) { retried = true; string old = Model; string pick = null; bool got = false; Detect(ch, p => { pick = p; got = true; }); while (!got) yield return null; if (pick != null && pick != old) goto again; }   // the model name is gone: find one that exists and try once more
            }
            busy[ch] = false; done(text != null ? text.Trim() : null);
        }

        // reword a community comment so it sounds like a person, keeping every fact
        public static void Flavor(Post post, string persona)
        {
            if (!Ready(1)) return;
            Ask("Rewrite this as one short, natural comment from a " + persona + " on a tech forum. Keep every number and company name exactly. Max 30 words. Output only the comment.\n\n" + post.text, t => { if (!string.IsNullOrEmpty(t) && t.Length < 400) { post.text = t.Trim('"', ' ', '\n'); Game.Notify(); } }, 120, 1);
        }

        // compact, privacy-light state summary (no company name) for the advisor
        public static string Summary(GameState s)
        {
            var sb = new StringBuilder(); var w = s.aiw; var top = Ai.Top(s, -1);
            sb.AppendLine("Year " + (2026 + Game.Month / 12) + ", cash " + Game.Money(s.cash) + ", brand " + s.brand.ToString("0") + ", reputation " + s.rep.ToString("0") + ", sentiment " + s.sentiment.ToString("0.00") + ".");
            sb.AppendLine("AI revolution: " + (w.revolution ? "started " + Game.MonthStr(w.month) + " by " + w.pioneerName : "not yet") + "; waves on: " + string.Join(",", System.Array.ConvertAll(w.wave, x => x ? "1" : "0")) + "; compute shortage " + w.shortage.ToString("0.00") + "; grid price index " + w.gridIdx.ToString("0.00") + ".");
            sb.AppendLine("My infrastructure: clusters " + s.me.units.ToString("0") + ", servers " + s.me.servers.ToString("0") + ", power need " + Ai.Need(s).ToString("0.0") + " of " + Ai.SiteMW(s).ToString("0.0") + " MW, PUE " + Ai.Pue(s).ToString("0.00") + ", datacenters " + s.sites.Count + ".");
            foreach (int l in Ai.Lines(s, -1)) { var m = Ai.Get(s, l); sb.AppendLine("Model line: stage " + m.stage + ", quality " + m.quality.ToString("0.00") + ", users " + m.users[0].ToString("0") + "/" + m.users[1].ToString("0") + "/" + m.users[2].ToString("0") + ", revenue " + Game.Money(m.rev) + ", cost " + Game.Money(m.cost) + ", overload " + m.overload.ToString("0.00") + "."); }
            for (int k = 0; k < 8; k++) { var rk = Ai.Rank(s, k); if (rk.Count > 0) sb.Append(Ai.Cats[k] + " leader: " + (rk[0].Key < 0 ? "me" : Ai.Name(s, rk[0].Key)) + "; "); }
            return sb.ToString();
        }
        public static void Advise(GameState s, Action<string> done)
        {
            Ask("You are the strategy advisor in a tech-company simulation game. Based on this state, give 4 short, concrete recommendations (one line each, with the reason). No preamble.\n\n" + Summary(s), done, 400);
        }
    }
}
