using System;
using System.Collections.Generic;
using System.Linq;
using UnityEngine;

namespace SF
{
    [Serializable] public class NetMood { public int owner; public float[] p = new float[8]; public float shock; }
    [Serializable] public class Campaign { public int kind, owner, left; public float strength; public string reason = ""; }   // 0 boycott, 1 viral, 2 petition to regulators, 3 open-source fandom
    [Serializable] public class NetState { public List<NetMood> moods = new List<NetMood>(); public List<Campaign> camps = new List<Campaign>(); public float power = 1f; public string hot = ""; public int lastPlan = -99, cool; }

    // The netizens of TECHPULSE as a force of their own. Eight crowds hold a mood about every company, fed by what the company really does.
    // Moods spread between crowds (herding), harden into campaigns (boycotts, viral hype, petitions to regulators, open-source fandom) that move
    // real sales and regulators, and grow stronger once AI tools put a bot army in every crowd's hands. With a second Gemini key the crowd
    // gains a mind of its own: it reads the headlines and decides what to be angry or excited about.
    public static class Net
    {
        public static readonly string[] Persona = { "Consumers", "Developers", "Gamers", "Hardware enthusiasts", "AI researchers", "Business owners", "Investors", "Tech journalists" };
        static readonly string[] Voice = { "Consumer", "Developer", "Gamer", "Hardware Enthusiast", "AI Researcher", "Business Owner", "Investor", "Tech Journalist" };
        static readonly float[] Wt = { .35f, .1f, .15f, .12f, .08f, .08f, .06f, .06f }, ShockK = { .4f, .25f, .3f, .25f, .2f, .3f, .25f, .45f };
        public static readonly string[] CampName = { "Boycott", "Viral hype", "Petition to regulators", "Open-source fandom" };
        static float Fin(float v) { return float.IsNaN(v) || float.IsInfinity(v) ? 0f : v; }

        public static NetMood Mood(GameState s, int owner)
        {
            foreach (var m in s.net.moods) if (m.owner == owner) return m; var n = new NetMood { owner = owner }; s.net.moods.Add(n); return n;
        }
        public static string Who(GameState s, int owner) { return owner < 0 ? s.company : s.comps[owner].name; }
        static bool Valid(GameState s, int owner) { return owner == -1 || (owner >= 0 && owner < s.comps.Count && Corp.Alive(s.comps[owner])); }
        public static float Opinion(GameState s, int owner) { var m = Mood(s, owner); float o = 0; for (int i = 0; i < 8; i++) o += Wt[i] * Mathf.Clamp(m.p[i] * s.net.power, -1f, 1f); return o; }
        // what the crowd does to demand for this company's products: a loved company sells, a boycotted one barely does
        public static float Appeal(GameState s, int owner)
        {
            float ov = Overall(s, owner), a = .5f * Opinion(s, owner) + (ov > 0 ? .15f * (ov - 3f) / 2f : 0f); foreach (var c in s.net.camps) if (c.owner == owner) a += c.kind == 0 ? -1.1f * c.strength : c.kind == 1 ? .5f * c.strength : c.kind == 3 ? .35f * c.strength : 0f;
            return Mathf.Clamp(a, -1.6f, 1f);
        }
        // ---------- user ratings: every live product has stars and written reviews; the company's overall rating colours everything it sells ----------
        public static float Overall(GameState s, int owner)
        {
            var l = (owner < 0 ? s.products : s.comps[owner].products).Where(x => x.state == (int)PState.OnMarket && x.rating > 0).ToList(); if (l.Count == 0) return 0f;
            float w = l.Sum(x => Mathf.Max(1f, x.lastRevenue)); return l.Sum(x => x.rating * Mathf.Max(1f, x.lastRevenue)) / w;
        }
        public static float Stars(GameState s, Product p)
        {
            float o = p.owner < 0 || (p.owner < s.comps.Count) ? Overall(s, p.owner) : 0f; return (p.rating > 0 ? .35f * (p.rating - 3f) / 2f : 0f) + (o > 0 ? .2f * (o - 3f) / 2f : 0f);
        }
        static readonly string[][] Say = {
            new[] { "Broken on arrival. Never again.", "Support ignored me and it keeps failing.", "Total waste of money." },
            new[] { "Too expensive for what it does.", "Okay, but rivals give more for less.", "Slow and overpriced." },
            new[] { "Does the job. Nothing special.", "Fine for the price.", "Decent, but not exciting." },
            new[] { "Really good, I would buy it again.", "Fast, solid and fair price.", "Better than I expected." },
            new[] { "Best purchase this year!", "Flawless. Everyone should own one.", "Blows the competition away." } };
        static void Rate(GameState s, System.Random r)
        {
            var all = new List<Product>(s.products); foreach (var c in s.comps) if (Corp.Alive(c)) all.AddRange(c.products);
            foreach (var p in all)
            {
                if (p.state != (int)PState.OnMarket) continue; var m = Mood(s, p.owner);
                float st = 3f + 1.6f * QV(s, p) - 6f * p.defects - (p.shortfall > p.lastSold * .3f ? .5f : 0f) + .5f * m.p[0] + (float)(r.NextDouble() - .5) * .3f; st = Mathf.Clamp(Fin(st), 1f, 5f);
                p.rating = p.rating <= 0 ? st : Mathf.Lerp(p.rating, st, .35f); p.nrev += Mathf.Max(1, Mathf.RoundToInt(Mathf.Sqrt(Mathf.Max(0f, p.lastSold))));
                if (p.owner < 0 && r.NextDouble() < .6)
                {
                    int star = Mathf.Clamp(Mathf.RoundToInt(st + (float)(r.NextDouble() - .5)), 1, 5), k = star <= 1 ? 0 : star == 2 ? 1 : star == 3 ? 2 : star == 4 ? 3 : 4;
                    var line = Say[k][r.Next(3)]; var po = new Post { kind = 2, who = new string('\u2605', star) + new string('\u2606', 5 - star) + " " + p.name, prod = p.id, tone = (star - 3) / 2f, topic = -1, text = line };
                    Pulse.AddPost(s, po);
                }
            }
        }
        public static void Shock(GameState s, int owner, float amount) { if (Valid(s, owner)) { var m = Mood(s, owner); m.shock = Mathf.Clamp(m.shock + amount, -1f, 1f); } }
        public static float PetitionPush(GameState s, int owner) { float p = 0; foreach (var c in s.net.camps) if (c.kind == 2 && c.owner == owner) p += 1.5f * c.strength; return p; }

        // ---------- what each crowd looks at ----------
        static float QV(GameState s, Product p) { float y = Calc.Yrs(s); return Mathf.Clamp(.9f * Mathf.Log(Mathf.Max(.05f, p.st.perf / Calc.PerfRef(1, y))) - .7f * Mathf.Log(Mathf.Max(.05f, p.price / Mathf.Max(1f, Calc.PriceRef(p.cat, 1)))), -1f, 1f); }
        static float[] Targets(GameState s, int owner)
        {
            var prods = (owner < 0 ? s.products.Where(x => x.state == (int)PState.OnMarket) : s.comps[owner].products).ToList(); float y = Calc.Yrs(s); var t = new float[8];
            Func<IEnumerable<Product>, float> avg = l => { var a = l.ToList(); return a.Count == 0 ? 0f : a.Average(x => QV(s, x)); };
            float qual = avg(prods), gpuq = avg(prods.Where(x => x.cat == 0 || x.cat == 1)); if (!prods.Any(x => x.cat <= 1)) gpuq = qual * .6f;
            var hw = prods.Where(x => x.cat <= 5).ToList(); float effq = hw.Count == 0 ? 0f : hw.Average(x => Mathf.Clamp(.9f * Mathf.Log(Mathf.Max(.05f, x.st.eff / Calc.EffRef(1, y))), -1f, 1f));
            var m = Ai.Top(s, owner); bool live = m.stage == 3; float modelq = live ? Mathf.Clamp(m.quality - 1f, -.5f, 1f) : 0f, open = live ? (m.strategy == 5 ? .8f : m.price <= 0 ? .3f : 0f) : 0f, out0 = live ? -Mathf.Clamp01(m.overload * 2f) * .6f : 0f;
            bool mega = owner >= 0 && s.comps[owner].mega; float profit = owner < 0 ? (s.history.Count > 0 ? s.history[s.history.Count - 1].profit : 0f) : s.comps[owner].profit; float growth = profit > 0 ? .3f : -.4f;
            bool fresh = prods.Any(x => Game.Month - x.launchMonth <= 3) || (live && Game.Month - m.releaseMonth <= 3); float novelty = (fresh ? .4f : 0f) + (live ? .1f : 0f);
            float toll = mega ? -.4f * s.comps[owner].ai.feeRate / .12f : 0f;   // the whole industry resents the platform fee
            t[0] = Mathf.Clamp(.6f * qual + .2f * open + out0 + .1f * toll, -1f, 1f); t[1] = Mathf.Clamp(.5f * open + .3f * modelq + .2f * qual + toll, -1f, 1f); t[2] = Mathf.Clamp(.8f * gpuq + .2f * qual, -1f, 1f);
            t[3] = Mathf.Clamp(.6f * effq + .4f * gpuq + .5f * toll, -1f, 1f); t[4] = Mathf.Clamp(.5f * modelq + .5f * open, -1f, 1f); t[5] = Mathf.Clamp(.5f * qual + .4f * (live ? out0 / .6f * .6f + .3f : 0f) + toll, -1f, 1f);
            t[6] = Mathf.Clamp(growth + .3f * qual, -1f, 1f); t[7] = Mathf.Clamp(novelty + .4f * qual + (mega ? -.1f * s.comps[owner].ai.cases : 0f), -1f, 1f);
            float ov = Overall(s, owner); if (ov > 0) for (int i = 0; i < 8; i++) t[i] = Mathf.Clamp(t[i] + .3f * (ov - 3f) / 2f, -1f, 1f);   // the star rating pulls every crowd the same way
            return t;
        }

        public static void Month(GameState s, System.Random r)
        {
            Rate(s, r); var n = s.net; n.power = Mathf.Clamp(1f + (s.aiw.revolution ? .8f + 1.2f * s.aiw.hype : 0f), 1f, 3f); if (n.cool > 0) n.cool--;   // AI tools put a bot army behind every crowd
            foreach (int o in new[] { -1 }.Concat(s.comps.Where(Corp.Alive).Select(c => c.id)))
            {
                var m = Mood(s, o); var tg = Targets(s, o); float mean = m.p.Average();
                for (int i = 0; i < 8; i++) { m.p[i] += .28f * (tg[i] - m.p[i]) + .12f * (mean - m.p[i]) + m.shock * ShockK[i] * .5f + (float)(r.NextDouble() * 2 - 1) * .04f * n.power; m.p[i] = Mathf.Clamp(Fin(m.p[i]), -1f, 1f); }
                m.shock *= .75f; Triggers(s, o, r);
            }
            for (int i = n.camps.Count - 1; i >= 0; i--) { var c = n.camps[i]; c.left--; c.strength *= .93f; if (c.left <= 0 || !Valid(s, c.owner) || c.strength < .05f) n.camps.RemoveAt(i); }
            s.sentiment = Mathf.Clamp(.5f * s.sentiment + .5f * Opinion(s, -1), -1f, 1f);
            if (Gemini.NetizensOn && Gemini.Ready(1)) Plan(s);
        }
        static void Triggers(GameState s, int o, System.Random r)
        {
            var n = s.net; float op = Opinion(s, o); var m = Mood(s, o); string who = Who(s, o); int worst = 0, best = 0; for (int i = 1; i < 8; i++) { if (m.p[i] < m.p[worst]) worst = i; if (m.p[i] > m.p[best]) best = i; }
            if (op < -.3f && !n.camps.Any(c => c.kind == 0 && c.owner == o)) Start(s, 0, o, Mathf.Clamp((-op - .15f) * 1.1f * n.power, .15f, .85f), 3 + r.Next(5), Persona[worst] + " are fed up");
            else if (op > .4f && !n.camps.Any(c => c.kind == 1 && c.owner == o)) Start(s, 1, o, Mathf.Clamp((op - .2f) * 1.2f, .15f, .8f), 3 + r.Next(4), Persona[best] + " cannot stop talking about it");
            var top = Ai.Top(s, o); if (top.stage == 3 && top.strategy == 5 && m.p[1] > .3f && !n.camps.Any(c => c.kind == 3 && c.owner == o)) Start(s, 3, o, .5f, 5, "developers rally behind the open weights");
            if (o >= 0 && s.comps[o].mega && (m.p[0] + m.p[1] + m.p[7]) / 3f < -.12f && !n.camps.Any(c => c.kind == 2 && c.owner == o)) Start(s, 2, o, Mathf.Clamp(-(m.p[0] + m.p[1] + m.p[7]) / 3f * 2f, .2f, .8f), 4, "netizens ask regulators to act on the platform fee");
        }
        static void Start(GameState s, int kind, int owner, float strength, int months, string reason)
        {
            s.net.camps.Add(new Campaign { kind = kind, owner = owner, strength = Mathf.Clamp01(strength), left = months, reason = reason }); string who = Who(s, owner); int p = kind == 0 ? 0 : kind == 1 ? 7 : kind == 2 ? 7 : 1;
            Pulse.Voice(Voice[p], kind == 0 ? "#Boycott" + who.Replace(" ", "") + ": " + reason + "." : kind == 1 ? who + " is trending everywhere: " + reason + "." : kind == 2 ? "Petition against " + who + ": " + reason + "." : who + " released open weights and " + reason + ".", kind == 0 || kind == 2 ? -.8f : .7f);
            if (owner == -1 && kind == 0) Game.Say("Netizens are boycotting you: " + reason); if (owner == -1 && kind == 1) Game.Celebrate("TRENDING", s.company + " is all over TECHPULSE");
        }
        public static void Leak(GameState s, Competitor c, Product cur, System.Random r)
        {
            if (r.NextDouble() > .12f * s.net.power) return; Pulse.Voice("Tech Journalist", "Rumour: " + c.name + " is preparing a successor to its " + cur.name + ". " + (cur.st.perf > 0 ? "Insiders expect it to beat " + Mathf.Round(cur.st.perf) + " performance." : ""), .1f);
        }

        // ---------- the player answers the crowd ----------
        public static string Engage(GameState s, int kind)
        {
            if (s.net.cool > 0) return "The community needs a moment before the next campaign"; float cost = (kind == 0 ? 50000f : 150000f) * (1 + s.stage); if (s.cash < cost) return "Not enough cash (" + Game.Money(cost) + ")";
            s.cash -= cost; s.net.cool = 1; var m = Mood(s, -1); for (int i = 0; i < 8; i++) m.p[i] = Mathf.Clamp(m.p[i] + (kind == 0 ? .12f : .18f), -1f, 1f);
            foreach (var c in s.net.camps) if (c.owner == -1 && c.kind == 0) c.strength *= kind == 0 ? .75f : .4f; if (kind == 1) Shock(s, -1, .3f);
            Pulse.Voice("Consumer", kind == 0 ? s.company + " held an open community AMA and answered the hard questions." : s.company + " apologised publicly and promised fixes.", .5f); Game.Notify(); return null;
        }

        // ---------- Gemini as the crowd's mind (second key) ----------
        [Serializable] public class NMood { public int owner = -9, persona = -1; public float delta; }
        [Serializable] public class NPost { public int persona = -1; public string text = ""; }
        [Serializable] public class NCamp { public int kind = -1, owner = -9; public float strength; public string reason = ""; }
        [Serializable] public class NPlan { public string hot = ""; public NMood[] moods; public NPost[] posts; public NCamp campaign; }
        static string Prompt(GameState s)
        {
            var sb = new System.Text.StringBuilder(); var n = s.net;
            sb.AppendLine("You are the collective voice of TECHPULSE, an online tech community of eight crowds: " + string.Join(", ", Persona.Select((x, i) => i + "=" + x)) + ". Decide how the community reacts this month.");
            sb.AppendLine("Community power x" + n.power.ToString("0.0") + (s.aiw.revolution ? " (AI tools amplify everything)" : "") + ". Previous hot topic: " + (n.hot.Length > 0 ? n.hot : "none") + ".");
            foreach (int o in new[] { -1 }.Concat(s.comps.Where(Corp.Alive).Select(c => c.id))) sb.AppendLine("Company " + o + " (" + (o < 0 ? "the player, " : "") + Who(s, o) + "): " + string.Join(" ", Mood(s, o).p.Select((v, i) => i + ":" + v.ToString("0.00"))) + (n.camps.Any(c => c.owner == o) ? " campaigns: " + string.Join(",", n.camps.Where(c => c.owner == o).Select(c => CampName[c.kind])) : ""));
            sb.AppendLine("Recent headlines: " + string.Join(" | ", s.feed.Take(8).Select(f => f.text.Length > 110 ? f.text.Substring(0, 110) : f.text)));
            sb.AppendLine("Gulugulu (multinational) charges a platform fee of " + Mathf.Round((Mega.Get(s) != null ? Mega.Get(s).ai.feeRate : 0f) * 100) + "%. AI revolution: " + (s.aiw.revolution ? "yes" : "not yet") + ".");
            sb.Append("Reply with ONE JSON object only, no markdown, grounded in the facts above: {\"hot\": \"the topic everyone talks about\", \"moods\": [{\"owner\": company number, \"persona\": 0-7, \"delta\": -0.3 to 0.3}], \"posts\": [{\"persona\": 0-7, \"text\": \"a short comment in that crowd's voice\"}], \"campaign\": {\"kind\": 0 boycott/1 viral/2 petition/3 fandom, \"owner\": company number, \"strength\": 0.1-0.8, \"reason\": \"why\"}}. At most 4 moods, 4 posts, and omit campaign if none.");
            return sb.ToString();
        }
        static void Plan(GameState s)
        {
            s.net.lastPlan = Game.Month; Gemini.Ask(Prompt(s), reply => { var gs = Game.S; if (gs == null) return; var d = ParsePlan(reply); if (d != null) ApplyPlan(gs, d); }, 700, 1);
        }
        public static NPlan ParsePlan(string reply)
        {
            if (string.IsNullOrEmpty(reply)) return null; int i = reply.IndexOf('{'), j = reply.LastIndexOf('}'); if (i < 0 || j <= i) return null;
            try { return JsonUtility.FromJson<NPlan>(reply.Substring(i, j - i + 1)); } catch { return null; }
        }
        // whatever the crowd's mind says, it is clamped and checked against the facts before it touches the economy
        public static void ApplyPlan(GameState s, NPlan d)
        {
            if (!string.IsNullOrWhiteSpace(d.hot)) s.net.hot = d.hot.Trim().Substring(0, Math.Min(100, d.hot.Trim().Length));
            if (d.moods != null) foreach (var m in d.moods.Take(4)) if (m != null && Valid(s, m.owner) && m.persona >= 0 && m.persona < 8) { var nm = Mood(s, m.owner); nm.p[m.persona] = Mathf.Clamp(nm.p[m.persona] + Mathf.Clamp(Fin(m.delta), -.3f, .3f), -1f, 1f); }
            if (d.posts != null) foreach (var p in d.posts.Take(4)) if (p != null && p.persona >= 0 && p.persona < 8 && !string.IsNullOrWhiteSpace(p.text)) Pulse.Voice(Voice[p.persona], p.text.Trim().Substring(0, Math.Min(220, p.text.Trim().Length)), 0f);
            var c = d.campaign; if (c != null && c.kind >= 0 && c.kind <= 3 && Valid(s, c.owner) && !s.net.camps.Any(x => x.kind == c.kind && x.owner == c.owner))
            {
                float st = Mathf.Clamp(Fin(c.strength), .1f, .8f), op = Opinion(s, c.owner);
                if ((c.kind == 0 && op > -.1f) || (c.kind == 1 && op < .1f)) st *= .35f;   // a crowd cannot boycott what it likes
                if (c.kind == 2 && !(c.owner >= 0 && s.comps[c.owner].mega)) return;
                Start(s, c.kind, c.owner, st, 4, string.IsNullOrWhiteSpace(c.reason) ? "the community has had enough" : c.reason.Trim().Substring(0, Math.Min(120, c.reason.Trim().Length)));
            }
        }
    }
}
