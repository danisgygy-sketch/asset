using System;
using System.Collections.Generic;
using UnityEngine;

namespace SF
{
    // TECHPULSE: community feed generated from real simulation state (launch quality, price, recalls, stock, rival news).
    [Serializable] public class Post { public int id, month, kind, prod = -1, topic; public string who, text; public float tone; public bool reply, done; }   // kind 0 review, 1 news, 2 comment; topic 0 recall, 1 overpriced, 2 stock

    public static class Pulse
    {
        public static readonly string[] Infl = { "Kira Chen", "TechDozer", "Pixel Pete", "Dr. Amara" };
        public static readonly string[] Focus = { "performance", "value", "efficiency", "reliability" };
        static readonly float[] Reach = { .8f, 1f, .6f, .5f };
        const float SeedCost = 40000f;

        public static void AddPost(GameState s, Post p) { Add(s, p); }
        static void Add(GameState s, Post p) { p.id = s.nextId++; p.month = Game.Month; s.feed.Insert(0, p); if (s.feed.Count > 120) s.feed.RemoveAt(120); }
        static readonly string[] Handles = { "bytehound", "nina_builds", "gearhead42", "mobilemike", "ssd_sam", "lowpoly_lena" };
        // community voice reacting to a real simulation event (persona = audience segment)
        public static void Voice(string persona, string text, float tone) { var s = Game.S; Add(s, new Post { kind = 2, who = persona + " @" + Handles[(s.feed.Count + text.Length) % 6], text = text, tone = tone, topic = -1 }); Gemini.Flavor(s.feed[0], persona); }
        public static void News(string text) { Add(Game.S, new Post { kind = 1, who = "TECHPULSE", text = text }); }

        // one influencer's 1..10 score; axis-specific term makes each reviewer weigh something different
        public static float Score(GameState s, Product p, int i, System.Random r)
        {
            float y = Calc.Yrs(s); float q = -9, qs; for (int sg = 0; sg < 4; sg++) { Market.Attract(s, p, sg, p.owner < 0 ? s.rep : 60, out qs); q = Mathf.Max(q, qs); } q -= p.hype;   // judged in the segment it suits best
            float sp = i == 0 ? Market.Q(p.st.perf, Calc.PerfRef(1, y)) : i == 1 ? -Market.Q(p.price, Calc.PriceRef(p.cat, 1)) : i == 2 ? Market.Q(p.st.eff, Calc.EffRef(1, y)) : Market.Q(Calc.Rel(p), 80f);
            float seed = p.owner < 0 && (p.seeded & (1 << i)) != 0 ? .4f : 0f;
            return Mathf.Round(Mathf.Clamp(6.5f + 2f * (.5f * q + .8f * sp) + Research.Gauss(r) * .4f + seed, 1f, 10f) * 10f) / 10f;
        }

        public static float AvgScore(GameState s, Product p)
        {
            float t = 0; int n = 0; foreach (var f in s.feed) if (f.kind == 0 && f.prod == p.id) { t += f.tone * 3.5f + 6.5f; n++; }
            return n > 0 ? t / n : 0;
        }

        public static string Seed(Product p)
        {
            var s = Game.S; if (p.reviewed || p.seeded != 0) return "Already seeded or reviewed";
            if (s.cash < SeedCost) return "Not enough cash"; s.cash -= SeedCost; p.seeded = 15; Game.Notify(); return null;
        }

        public static void Month(GameState s, System.Random r)
        {
            int m = Game.Month; Ignore(s);
            // launch reviews (player + rivals), first month after launch
            var all = new List<Product>(s.products); foreach (var c in s.comps) if (c.status == 0) all.AddRange(c.products);
            foreach (var p in all)
            {
                if (p.reviewed || p.state != (int)PState.OnMarket || p.launchMonth < m - 1) continue;
                p.reviewed = true; bool mine = p.owner < 0; int pick = r.Next(4); float sum = 0; int cnt = 0;
                for (int i = 0; i < 4; i++)
                {
                    if (mine ? false : i != pick) continue;
                    float sc = Score(s, p, i, r); float tone = (sc - 6.5f) / 3.5f; sum += tone; cnt++;
                    bool backlash = mine && (p.seeded & (1 << i)) != 0 && sc > 7.5f && r.NextDouble() < .25;
                    if (backlash) { tone = -.6f; sc = Mathf.Max(3f, sc - 3f); }
                    string verdict = sc >= 8.5f ? "Instant recommendation" : sc >= 7f ? "Solid, with caveats" : sc >= 5f ? "Hard to recommend at this price" : "Avoid";
                    Add(s, new Post { kind = mine ? 0 : 1, who = Infl[i], prod = p.id, tone = tone, text = p.name + " " + sc.ToString("0.0") + "/10 (" + Focus[i] + "): " + verdict + (backlash ? ". Undisclosed sponsorship spotted." : ".") });
                    if (mine) { p.hype += tone * .12f * Reach[i]; s.brand = Mathf.Clamp(s.brand + tone * 1.5f * Reach[i], 0, 100); }
                }
                if (mine && cnt > 0) { float tot = sum / cnt; Game.Say("TECHPULSE reviews of " + p.name + ": " + (tot * 3.5f + 6.5f).ToString("0.0") + "/10"); s.sentiment = Mathf.Clamp(s.sentiment + tot * .5f, -1f, 1f); }
            }
            // organic comments about player products
            foreach (var p in s.products)
            {
                if (p.state != (int)PState.OnMarket || p.lastSold <= 0) continue;
                float ref1 = Calc.PriceRef(p.cat, 1) * Mathf.Pow(Mathf.Max(.2f, p.st.perf / Calc.PerfRef(1, Calc.Yrs(s))), .8f);
                if (p.price > ref1 * 1.5f && r.NextDouble() < .5) Comment(s, p, 1, -.4f, "Who is buying the " + p.name + " at $" + p.price.ToString("0") + "? Rivals offer more for less.");
                else if (p.price < ref1 * .8f && r.NextDouble() < .4) Comment(s, p, -1, .4f, p.name + " is the best value in " + Defs.C[p.cat].name + " right now.");
                if (p.shortfall > p.lastSold * .3f && r.NextDouble() < .5) Comment(s, p, 2, -.3f, "Can't find the " + p.name + " in stock anywhere.");
            }
            // rival collapse / acquisitions are covered by Corp via News(); decay sentiment toward neutral and let it move brand
            s.sentiment *= .85f; s.brand = Mathf.Clamp(s.brand + s.sentiment * .8f, 0, 100);
        }

        static void Comment(GameState s, Product p, int topic, float tone, string text)
        {
            Add(s, new Post { kind = 2, who = "@" + new[] { "bytehound", "nina_builds", "gearhead42", "mobilemike", "ssd_sam", "lowpoly_lena" }[(p.id + s.feed.Count) % 6], prod = p.id, tone = tone, topic = topic, text = text, reply = topic >= 0 });
            s.sentiment = Mathf.Clamp(s.sentiment + tone * .08f, -1f, 1f);
        }

        public static void Recall(Product p) { Net.Shock(Game.S, -1, -.5f); Comment(Game.S, p, 0, -.9f, "Recall! My " + p.name + " is defective. Support has been useless."); Game.S.sentiment = Mathf.Clamp(Game.S.sentiment - .2f, -1f, 1f); }

        // responses: 0 = apologise / fix (costs), 1 = public statement (free, weaker)
        public static string Respond(Post f, int opt)
        {
            var s = Game.S; var p = s.products.Find(x => x.id == f.prod); if (f.done) return "Already answered";
            float cost = opt == 0 ? 30000f * (1 + s.stage) : 0f; if (s.cash < cost) return "Not enough cash";
            s.cash -= cost; f.done = true; f.reply = false;
            float eff = opt == 0 ? 1f : .4f;
            if (f.topic == 1 && opt == 0 && p != null) { p.price = Mathf.Round(p.price * .93f); }   // overpriced: actually cut the price
            if (f.topic == 2 && opt == 0 && p != null) { p.auto = true; }
            s.sentiment = Mathf.Clamp(s.sentiment + (f.topic == 0 ? .35f : .2f) * eff, -1f, 1f); if (f.topic == 0) s.rep = Mathf.Min(100, s.rep + 1.5f * eff);
            Game.Notify(); return null;
        }

        public static void Ignore(GameState s) { foreach (var f in s.feed) if (f.reply && !f.done && f.month < Game.Month - 1) { f.done = true; f.reply = false; s.sentiment = Mathf.Clamp(s.sentiment - .1f, -1f, 1f); } }
    }
}
