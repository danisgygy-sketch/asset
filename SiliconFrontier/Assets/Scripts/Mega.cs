using System;
using System.Linq;
using UnityEngine;

namespace SF
{
    // What makes Gulugulu Corporation as powerful as the real thing, and what keeps that power in check:
    //  - a search/ads machine that funds everything (and erodes when someone else's AI takes the consumers),
    //  - a platform fee on every phone and laptop sold (a cut of the whole industry),
    //  - a head start in data, accelerators and datacenters,
    //  - and regulators who fine it and force remedies as its dominance grows.
    public static class Mega
    {
        public static Competitor Get(GameState s) { return s.comps.Find(c => c.mega && Corp.Alive(c)); }
        static float ConsumerUsers(GameState s, int owner) { return Ai.Lines(s, owner).Sum(l => Ai.Get(s, l).users[0]); }

        // monthly search/ads income: grows with the digital economy, shrinks when rivals' AI answers replace search
        public static float Ads(GameState s, Competitor c)
        {
            float growth = Mathf.Pow(1.008f, Game.Month), erosion = 0;
            if (s.aiw.revolution)
            {
                float mine = ConsumerUsers(s, c.id), others = ConsumerUsers(s, -1) + s.comps.Where(x => x != c && Corp.Alive(x)).Sum(x => ConsumerUsers(s, x.id));
                erosion = .5f * others / (others + mine + 1e5f) * Mathf.Clamp01((Game.Month - s.aiw.month) / 24f);
            }
            return 6e8f * growth * (1f - erosion);
        }
        // the platform's cut of phone and laptop revenue, owned stores and default settings in one number
        public static float Fee(GameState s, float phoneLaptopRevenue, bool ownPlatform)
        {
            var g = Get(s); if (g == null || phoneLaptopRevenue <= 0) return 0; return phoneLaptopRevenue * g.ai.feeRate * (ownPlatform ? .5f : 1f);
        }
        static float Sat(float v) { return Mathf.Clamp01(v); }
        public static readonly string[] EcoName = { "Own operating system", "Multiplatform reach", "Developer ecosystem", "AI & services", "OS licensees" };
        // how far you stand outside Gulugulu's platform: the more of your own ecosystem exists, the less of the fee you pay
        public static float Independence(GameState s, float[] parts = null)
        {
            var p = parts ?? new float[5]; var os = s.products.Where(x => x.cat == (int)Cat.OS && x.state == (int)PState.OnMarket).ToList();
            p[0] = os.Count > 0 ? Sat(s.osBase[0] / 5e5f) : 0f;
            int cats = 0; foreach (int cat in new[] { (int)Cat.Phone, (int)Cat.Laptop }) if (s.products.Any(d => d.cat == cat && d.state == (int)PState.OnMarket && d.parts.Any(pr => pr.pid >= 0 && os.Any(o => o.id == pr.pid)))) cats++;
            p[1] = cats / 2f;
            float devUsers = Ai.Lines(s, -1).Sum(l => Ai.Get(s, l).users[1]); p[2] = Sat((devUsers + s.osBase[0] / 20f) / 1e5f);
            int ai = s.products.Count(x => x.state == (int)PState.OnMarket && (x.ai > 0 || x.feats.Count > 0)); bool model = Ai.Top(s, -1).stage == 3 || s.me.licensed >= 0; p[3] = Sat(ai / 3f) * (model ? 1f : .4f);
            p[4] = Sat(s.comps.Count(c => c.osLicense && Corp.Alive(c)) / 2f);
            return Mathf.Clamp01(.35f * p[0] + .2f * p[1] + .15f * p[2] + .1f * p[3] + .2f * p[4]);
        }
        public static float PlayerFee(GameState s)
        {
            float rev = 0; foreach (var p in s.products) if (p.state == (int)PState.OnMarket && (p.cat == (int)Cat.Phone || p.cat == (int)Cat.Laptop)) rev += p.lastRevenue;
            return Fee(s, rev, false) * (1f - .9f * Independence(s));
        }
        // rivals that tire of the 12% fee adopt your OS for a 3% royalty once it has enough users
        public static void Step(GameState s, System.Random r)
        {
            var g = Get(s); if (g == null || s.osBase[0] < 3e5f || !s.products.Any(x => x.cat == (int)Cat.OS && x.state == (int)PState.OnMarket)) return;
            foreach (var c in s.comps) if (!c.mega && !c.osLicense && Corp.Alive(c) && c.products.Any(p => p.cat == 6 || p.cat == 7) && r.NextDouble() < .06f * g.ai.feeRate / .12f) { c.osLicense = true; Pulse.News(c.name + " ships its phones and laptops on " + s.company + "'s operating system instead of paying Gulugulu's platform fee."); Game.Say(c.name + " licenses your OS"); }
        }
        public static void PayPlayer(GameState s, float royalty) { s.me.osIncome += royalty; }
        public static void Receive(GameState s, float fee) { var g = Get(s); if (g != null) { g.cash += fee; g.profit += fee; } }

        // dominance draws regulators: fines, a lower platform fee, a shrinking footprint and a freeze on takeovers
        public static void Regulate(GameState s, Competitor c, float annualRevenue)
        {
            var a = c.ai; a.pressure += Mathf.Max(0, c.share - .2f) * 3f + Net.PetitionPush(s, c.id);   // petitions from the crowd add to the regulators' file   // real antitrust cases take years to build
            if (a.pressure < 10f) return;
            a.pressure = 0; a.cases++; Net.Shock(s, c.id, -.3f); float fine = .04f * annualRevenue; c.cash -= fine; float old = a.feeRate; a.feeRate = Mathf.Max(.04f, a.feeRate * .75f); a.blockUntil = Game.Month + 18; c.reach *= .88f;
            Pulse.News("Regulators fined " + c.name + " " + Game.Money(fine) + " for abusing its dominance, cut its platform fee from " + Mathf.Round(old * 100) + "% to " + Mathf.Round(a.feeRate * 100) + "% and froze its acquisitions for 18 months.");
            Game.Say("Antitrust ruling against " + c.name + ": platform fee now " + Mathf.Round(a.feeRate * 100) + "%");
        }
        public static bool Blocked(GameState s, Competitor c) { return c.mega && Game.Month < c.ai.blockUntil; }
    }
}
