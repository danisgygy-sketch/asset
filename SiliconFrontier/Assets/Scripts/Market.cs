using System;
using System.Collections.Generic;
using UnityEngine;

namespace SF
{
    public static class Market
    {
        static readonly int[][] Covers = {
            new[] { 0, 1, 2, 3, 5, 6, 7 }, new[] { 0, 1, 5, 6, 7, 8 }, new[] { 0, 1, 2, 4, 6, 8 }, new[] { 0, 2, 3, 4, 5 }, new[] { 3, 4, 6, 7, 8 } };
        static readonly float[] ArchTier = { .35f, .78f, .62f, .5f, .6f };
        static readonly float[] ArchRate = { .15f, .2f, .3f, .18f, .2f };
        static readonly float[] ArchPrice = { .9f, 1.12f, 1.05f, .95f, 1f };
        static readonly float[] ArchRep = { 50, 70, 60, 55, 65 };
        static readonly float[][] ArchBias = {
            new[] { .8f, 1.2f, 1.4f, .8f, .9f, 1.3f }, new[] { 1.4f, .8f, .8f, 1.3f, 1.2f, 1.0f }, new[] { 1.2f, 1.1f, 1.1f, 1.1f, 1.0f, .8f },
            new[] { 1f, 1f, 1f, 1f, 1f, 1f }, new[] { 1.1f, 1.3f, .9f, .9f, 1f, 1.2f } };

        public static int[] CoveredBy(int arch) { return Covers[Mathf.Clamp(arch, 0, 4)]; }
        static readonly int[] AllCats = { 0, 1, 2, 3, 4, 5, 6, 7, 8 };
        public static int[] CoveredBy(Competitor c) { return c.mega ? AllCats : Covers[Mathf.Clamp(c.arch, 0, 4)]; }   // the multinational is in every sector
        // Gulugulu Corporation: a multinational with enormous resources in nearly every sector; its CEO is Gemini (or its offline rules)
        public static Competitor AddMega(GameState s, System.Random r)
        {
            var c = new Competitor { id = s.comps.Count, name = "Gulugulu Corporation", arch = 3, mega = true, reach = .12f, bornMonth = s.day / 30 };
            for (int d = 0; d < 8; d++) c.lvl[d] = .45f + .25f * (float)r.NextDouble(); for (int p = 0; p < 6; p++) c.bias[p] = 1f;
            Corp.InitFinance(c, 3e10f); Ai.Init(c, r, false); c.ai.eff = .9f; s.comps.Add(c);
            c.ai.inv[1] = 1.0f; c.ai.units = 40; c.ai.servers = 80;   // search-scale data, a TPU-style fleet and datacenters on three continents on day one
            c.ai.sites.Add(new AiSite { id = s.nextId++, name = "Texas DC1", region = 1, source = 0, cooling = 1, mw = 120, buildLeft = 0 }); c.ai.sites.Add(new AiSite { id = s.nextId++, name = "Nordics DC2", region = 0, source = 2, cooling = 1, mw = 80, buildLeft = 0 }); c.ai.sites.Add(new AiSite { id = s.nextId++, name = "Singapore DC3", region = 2, source = 0, cooling = 1, mw = 60, buildLeft = 0 });
            foreach (int cat in CoveredBy(c)) { var p = Design(s, c, cat, r); p.launchMonth = -r.Next(0, 10); c.products.Add(p); }
            return c;
        }

        public static float Q(float num, float den) { return Mathf.Log(Mathf.Max(.01f, num) / Mathf.Max(.01f, den)); }

        public static float Attract(GameState s, Product p, int seg, float rep, out float q)
        {
            float y = Calc.Yrs(s);
            float rr = K.SegRel[seg]; var w = K.SegW[seg];
            float ratio = p.st.perf / Calc.PerfRef(seg, y);
            q = w[0] * Q(p.st.perf, Calc.PerfRef(seg, y)) + w[1] * Q(p.st.feat, Calc.FeatRef(seg, y)) + w[2] * Q(p.st.eff, Calc.EffRef(seg, y))
                + w[3] * Q(Calc.Rel(p), rr) - K.SegEl[seg] * Q(p.price, Calc.PriceRef(p.cat, seg)) + .4f * (rep - 50f) / 50f + p.hype + Ai.Device(s, p, seg) + Net.Appeal(s, p.owner) + Net.Stars(s, p) + (p.cat == (int)Cat.Phone ? p.look.Appeal(seg) : 0f);
            q = Mathf.Clamp(q, -3f, 3f);
            float a = Mathf.Exp(2.2f * q);
            if (ratio < .55f) a *= Mathf.Pow(ratio / .55f, 4f);
            int age = Mathf.Max(0, s.day / 30 - p.launchMonth);
            return a * Mathf.Exp(-.015f * age);
        }

        public static float Demand(GameState s, int cat, int seg)
        {
            float y = Calc.Yrs(s);
            return Defs.C[cat].demand * K.SegFrac[seg] * Mathf.Pow(1.04f, y) * s.trend[cat] * Calc.Mod(s, "demand") * Calc.Mod(s, "demand" + cat);
        }

        public static IEnumerable<Product> InCat(GameState s, int cat, Product extra)
        {
            foreach (var c in s.comps) foreach (var p in c.products) if (p.cat == cat && p.state == (int)PState.OnMarket) yield return p;
            foreach (var p in s.products) if (p.cat == cat && p.state == (int)PState.OnMarket && (extra == null || p.id != extra.id)) yield return p;
            if (extra != null) yield return extra;
        }

        // expected monthly demand (units) per product in one segment
        public static Dictionary<Product, float> Split(GameState s, int cat, int seg, Product extra, Dictionary<Product, float> qOut = null)
        {
            var list = new List<Product>(InCat(s, cat, extra)); var res = new Dictionary<Product, float>();
            if (list.Count == 0) return res;
            float demand = Demand(s, cat, seg);
            var groups = new Dictionary<int, List<KeyValuePair<Product, float>>>();
            foreach (var p in list)
            {
                float rep = p.owner < 0 ? s.rep : ArchRep[s.comps.Find(c => c.id == p.owner).arch]; float q;
                float a = Attract(s, p, seg, rep, out q); if (qOut != null) qOut[p] = q;
                if (!groups.ContainsKey(p.owner)) groups[p.owner] = new List<KeyValuePair<Product, float>>();
                groups[p.owner].Add(new KeyValuePair<Product, float>(p, a));
            }
            float W = 0, rsum = 0; var weights = new Dictionary<Product, float>();
            foreach (var g in groups)
            {
                float reach = g.Key < 0 ? Calc.Reach(s.brand) : s.comps.Find(c => c.id == g.Key).reach; rsum += reach;
                g.Value.Sort((a, b) => b.Value.CompareTo(a.Value));
                for (int k = 0; k < g.Value.Count; k++) { float wgt = reach * g.Value[k].Value * Mathf.Pow(.5f, k); weights[g.Value[k].Key] = wgt; W += wgt; }
            }
            float served = Mathf.Min(.95f, rsum);
            foreach (var kv in weights) res[kv.Key] = W > 0 ? demand * served * kv.Value / W : 0;
            return res;
        }

        public static float Forecast(GameState s, Product p)
        {
            float t = 0; for (int seg = 0; seg < 4; seg++) { var d = Split(s, p.cat, seg, p); float v; if (d.TryGetValue(p, out v)) t += v; }
            return t;
        }

        // returns revenue, cogs
        public static void SellMonth(GameState s, out float revenue, out float cogs)
        {
            revenue = cogs = 0; foreach (var p in s.products) { p.lastSold = 0; p.lastRevenue = 0; }
            foreach (var c in s.comps) foreach (var p in c.products) p.lastSold = 0;
            for (int cat = 0; cat < 9; cat++)
                for (int seg = 0; seg < 4; seg++)
                {
                    var qd = new Dictionary<Product, float>(); var d = Split(s, cat, seg, null, qd);
                    foreach (var kv in d)
                    {
                        var p = kv.Key; float units = kv.Value;
                        if (p.owner < 0)
                        {
                            p.lastQ = Mathf.Lerp(p.lastQ, qd[p], .3f);
                            float u = (cat == (int)Cat.OS) ? units : Mathf.Min(units, p.inventory);
                            if (cat != (int)Cat.OS) p.inventory -= u;
                            p.lastSold += u; p.lastRevenue += u * p.price; p.totalSold += u;
                            float unit = (p.st.cost + Ai.UnitExtra(p)) * (p.outsource ? 1.3f : 1f); float cg = u * unit;
                            revenue += u * p.price; cogs += cg; p.totalProfit += u * p.price - cg;
                            if (cat == (int)Cat.OS) s.osBase[0] += u;
                            else if (cat == (int)Cat.Phone || cat == (int)Cat.Laptop) foreach (var pr in p.parts) if (pr.pid >= 0) { var o = s.products.Find(x => x.id == pr.pid); if (o != null && o.cat == (int)Cat.OS) s.osBase[0] += u; }
                        }
                        else p.lastSold += units;
                    }
                }
            s.osBase[0] *= .99f;
        }

        public static float PlayerShareTotal(GameState s) { float tot = 0, mine = 0; for (int cat = 0; cat < 9; cat++) foreach (var q in InCat(s, cat, null)) { tot += q.lastSold; if (q.owner < 0) mine += q.lastSold; } return tot > 0 ? mine / tot : 0; }
        public static float ShareOf(GameState s, int cat, Product p)
        {
            float tot = 0, mine = 0;
            foreach (var q in InCat(s, cat, null)) { tot += q.lastSold; if (q.owner < 0) mine += q.lastSold; }
            return tot > 0 ? mine / tot : 0;
        }

        // ---------- AI ----------
        public static void CreateComps(GameState s, System.Random r)
        {
            var names = new List<string>(K.CompNames);
            for (int i = 0; i < 5; i++)
            {
                int ni = r.Next(names.Count); var c = new Competitor { id = i, name = names[ni], arch = i }; names.RemoveAt(ni);
                for (int d = 0; d < 8; d++) c.lvl[d] = (.1f + .25f * (float)r.NextDouble()) * (i == 2 ? 1.3f : 1f);
                for (int p = 0; p < 6; p++) c.bias[p] = ArchBias[i][p] * (.9f + .2f * (float)r.NextDouble());
                c.reach = new[] { .3f, .14f, .1f, .2f, .12f }[i] * .12f * (.9f + .2f * (float)r.NextDouble()); Corp.InitFinance(c, 15e6f); Ai.Init(c, r, false);
                s.comps.Add(c);
                foreach (int cat in Covers[i]) { var p = Design(s, c, cat, r); p.launchMonth = -r.Next(0, 10); c.products.Add(p); }
            }
            AddMega(s, r);
        }

        static float Tiered(Field f, float tier)
        {
            float x = tier * 2f, v = x < 1f ? Mathf.Lerp(f.min, f.def, x) : Mathf.Lerp(f.def, f.max, Mathf.Pow(x - 1f, 1.5f) * .6f);
            return Mathf.Clamp(Mathf.Round(v / f.step) * f.step, f.min, f.max);
        }

        public static Product Design(GameState s, Competitor c, int cat, System.Random r, float tierShift = 0f, float defects = .03f)
        {
            var d = Defs.C[cat]; float tier = Mathf.Clamp(ArchTier[c.arch] + ((float)r.NextDouble() - .5f) * .16f + tierShift, .15f, .95f);
            var p = new Product { id = s.nextId++, cat = cat, owner = c.id, state = (int)PState.OnMarket, bornMonth = s.day / 30, launchMonth = s.day / 30, defects = defects };
            p.name = c.name.Split(' ')[0] + " " + d.name + " " + (100 + r.Next(900));
            p.spec = new float[d.fields.Length];
            for (int i = 0; i < p.spec.Length; i++) p.spec[i] = Tiered(d.fields[i], tier * (.92f + .16f * (float)r.NextDouble()));
            p.techIds = new int[d.domains.Length]; p.fx = new float[d.domains.Length * 6];
            for (int i = 0; i < d.domains.Length; i++) for (int q = 0; q < 6; q++) p.fx[i * 6 + q] = c.lvl[(int)d.domains[i]] * c.bias[q];
            p.parts = new PartRef[d.parts.Length]; for (int i = 0; i < p.parts.Length; i++) p.parts[i] = new PartRef { pid = -1, tier = Mathf.Clamp01(tier + ((float)r.NextDouble() - .5f) * .2f) };
            if (cat == (int)Cat.Laptop && tier < .45f) p.parts[1].pid = -2;
            Calc.Compute(s, p);
            int seg = tier < .4f ? 0 : tier < .65f ? 1 : tier < .85f ? 2 : 3;
            float y = Calc.Yrs(s);
            p.price = Mathf.Max(p.st.cost * 1.15f, Calc.PriceRef(cat, seg) * Mathf.Pow(p.st.perf / Calc.PerfRef(seg, y), .75f) * ArchPrice[c.arch]);
            p.price = Mathf.Round(p.price);
            return p;
        }

        static readonly string[] EntrantNames = { "Kyros Labs", "Nimbus Silicon", "Arcline Tech", "Pulsar Devices", "Vertex Micro", "Helix Works", "Obsidian Systems", "Lumen Compute" };

        public static Competitor NewEntrant(GameState s, System.Random r)
        {
            var used = new System.Collections.Generic.HashSet<string>(); foreach (var x in s.comps) used.Add(x.name); string nm = null; foreach (var n in EntrantNames) if (!used.Contains(n)) { nm = n; break; } if (nm == null) nm = "Startup " + s.comps.Count;
            int a = r.Next(5); var c = new Competitor { id = s.comps.Count, name = nm, arch = a, reach = .02f, bornMonth = s.day / 30 }; Corp.InitFinance(c, 8e6f); Ai.Init(c, r, true);
            for (int d = 0; d < 8; d++) { float avg = 0; int n = 0; foreach (var x in s.comps) if (Corp.Alive(x)) { avg += x.lvl[d]; n++; } c.lvl[d] = (n > 0 ? avg / n : .3f) * .7f + .1f * (float)r.NextDouble(); }
            for (int p = 0; p < 6; p++) c.bias[p] = ArchBias[a][p] * (.9f + .2f * (float)r.NextDouble());
            s.comps.Add(c); int k = 0; foreach (int cat in Covers[a]) if (k++ < 3) { var p = Design(s, c, cat, r); p.launchMonth = s.day / 30; c.products.Add(p); }
            return c;
        }

        // monthly world update: demand trends, then every rival company runs its own month (Corp.cs)
        public static void StepWorld(GameState s, System.Random r)
        {
            for (int i = 0; i < 9; i++) s.trend[i] = Mathf.Clamp(s.trend[i] + (1f - s.trend[i]) * .08f + Research.Gauss(r) * .04f, .6f, 1.5f);
            Corp.Month(s, r); if ((s.day / 30) % 12 == 0) Corp.Year(s, r);
        }
    }
}
