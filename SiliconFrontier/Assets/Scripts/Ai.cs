using System;
using System.Collections.Generic;
using System.Linq;
using UnityEngine;

namespace SF
{
    // Generative AI as an emergent industry event. Nothing is scripted: every company (player or rival) accumulates six capability
    // pillars from its real research frontier, staff, infrastructure and investment; a company that passes all seven readiness
    // conditions can train a model, release it with a strategy, and only genuine adoption (viral buzz x users) triggers the revolution.
    [Serializable] public class AiCo
    {
        public float[] inv = new float[6];                 // dedicated investment: 0 architecture, 1 data, 3 training methods, 4 alignment
        public float eff = 1f, valid, units, servers;      // research efficiency, validation progress, training clusters, inference servers
        public int stage, gen, releaseMonth = -1, strategy, audience, avail = 1, loss, path, lastTrain = -99, dataBuys, focus, mFocus, tFocus; public bool api, devTools, startup, onDevice, distilled;
        public int arch, mArch, tArch, prec, mPrec, tPrec, dstrat, tDstrat, distillLeft, licensed = -1; public float align = .5f, mAlign = .5f, tAlign = .5f;   // free design choices: architecture, precision, data strategy, alignment effort
        public float logN = 10.5f, logD = 11.8f, mN = 10f, tN, tLoss;   // draft plan (log10 params / tokens), live model, snapshot of the run in progress
        public float feeRate = .12f, pressure, osIncome; public int cases, blockUntil; public int openMask, decisions, planUntil; public string plan = ""; public float shareMul = 1f, priceMul = 1f, mkMul = 1f; public int lastDecision = -99; public string lastStatement = "", lastSource = ""; public List<AiSite> sites = new List<AiSite>(); public List<AiCo> lines = new List<AiCo>(); public float usedUnits; public float trainLeft, quality, price, limit = .5f, buzz, overload; public float[] users = new float[3]; public float rev, cost; public string name = "";
    }

    [Serializable] public class AiWorld
    {
        public bool revolution; public int pioneer = -9, month = -1; public string pioneerName = "", product = "";
        public float hype, supply = 130f, demand, shortage, gpuIdx = 1f, gridMW = 60f, gridDemand, gridIdx = 1f; public bool[] wave = new bool[5]; public List<string> history = new List<string>(); public int lastNews = -99, waveMonth; public float dataUsed;
    }


    // a datacenter you own: where it is, how it is powered and cooled, how much power it can deliver (MW)
    [Serializable] public class AiSite { public int id, region, source, cooling, buildLeft; public float mw; public string name = ""; }

    // a feature the player invented: what it does (cap), how it runs (tier 1 cloud, 2 on-device, 3 NPU) and how deep the integration goes
    [Serializable] public class AiFeature { public int id, cap, tier; public float depth; public string name = ""; }

    public static class Ai
    {
        public static readonly string[] Strat = { "Public Research Preview", "Freemium", "Subscription", "Enterprise First", "API Platform", "Open-Weight Release" };
        public static readonly string[] StratHint = { "free for everyone: viral but expensive", "free tier + paid plan", "paid only: fewer users, real revenue", "businesses first: slow buzz, big contracts", "developers pay per use", "weights are public: huge buzz, no direct revenue, rivals learn from it" };
        public static readonly string[] Aud = { "Consumers", "Developers", "Enterprises" }, Avail = { "Waitlist", "Limited regions", "Global" };
        public static readonly string[] Pil = { "Model architecture", "Training data", "Compute", "Training methods", "Alignment", "Deployment" };
        public static readonly string[] Cond = { "Model capability", "Research validation", "Training feasibility", "Inference efficiency", "Operational reliability", "Deployment readiness", "Financial sustainability" };
        public static readonly string[] Cats = { "Model capability", "Training efficiency", "Inference efficiency", "Multimodal", "Hardware performance", "Infrastructure capacity", "Developer adoption", "Commercial adoption" };
        public static readonly string[] Wave = { "Conversational AI", "Multimodal AI", "Professional AI", "AI Agents", "AI Everywhere" };
        public static readonly float[] Th = { 1f, 1f, 1f, .8f, .8f, .8f };
        static readonly float[][] Acc = { new[] { .9f, .5f, .2f }, new[] { .85f, .5f, .35f }, new[] { .5f, .45f, .4f }, new[] { .08f, .2f, .9f }, new[] { .2f, .9f, .55f }, new[] { .6f, 1f, .45f } };
        static readonly float[] Ease = { .8f, .85f, .8f, .6f, .6f, .5f }, Att = { 1.6f, 1.2f, .8f, .35f, .6f, 1.4f }, ConsConv = { 0, .06f, .9f, 0, 0, 0 }, DevPay = { 0, .4f, .4f, .5f, 1f, 0 }, EntPay = { 0, .3f, .4f, 1f, .6f, .15f }, CostMul = { 1, 1, 1, 1, 1, .25f };
        static readonly float[][] AudM = { new[] { 1.2f, .8f, .6f }, new[] { .7f, 1.3f, .9f }, new[] { .5f, .9f, 1.4f } };
        static readonly float[] Share = { .03f, .08f, .25f, .35f, .06f }, PoolBase = { 3.0e6f, 3.0e5f, 9e3f }, PriceRef = { 25f, 90f, 2200f }, PriceMul = { 1f, 3f, 75f };
        static readonly float[][] FocusM = { new[] { 1f, 1f, 1f }, new[] { .85f, 1.4f, 1.1f }, new[] { 1.3f, .9f, .9f }, new[] { .8f, 1.15f, 1.4f } }; static readonly int[] FocusWave = { 0, 2, 1, 3 };
        public static readonly string[] Focus = { "Text assistant", "Coding model", "Multimodal", "Agent" };
        static readonly string[] Suffix = { "Mind", "Spark", "Lumen", "Atlas", "Muse", "Nova" };
        public const float ServerCost = 6e5f; public static float CostScale = 1f;   // CostScale: calibration knob for rival AI spending

        // ---------- identity helpers (id -1 is the player) ----------
        // model "lines": a company can run several models. Line k>=1 of owner o has id o+1000k (player: -1-1000k); owner-level state (clusters, power, research) is shared.
        public static int Own(int id) { return id < 0 ? -1 : id % 1000; }
        static int LineIdx(int id) { return id < 0 ? (-id - 1) / 1000 : id / 1000; }
        public static int LineId(int owner, int k) { return k == 0 ? owner : owner < 0 ? -1 - 1000 * k : owner + 1000 * k; }
        public static AiCo Get(GameState s, int id) { var core = id < 0 ? s.me : s.comps[id % 1000].ai; int k = LineIdx(id); return k == 0 || k > core.lines.Count ? core : core.lines[k - 1]; }
        public static IEnumerable<int> Lines(GameState s, int owner) { yield return owner; var core = Get(s, owner); for (int k = 1; k <= core.lines.Count; k++) yield return LineId(owner, k); }
        static IEnumerable<int> LiveLines(GameState s) { foreach (int o in Ids(s)) foreach (int l in Lines(s, o)) if (Get(s, l).stage == 3) yield return l; }
        public static AiCo Top(GameState s, int owner) { AiCo best = null; foreach (int l in Lines(s, owner)) { var m = Get(s, l); if (m.stage == 3 && (best == null || m.quality > best.quality)) best = m; } return best ?? Get(s, owner); }
        public static int AddLine(GameState s)
        {
            var c = s.me; var m = new AiCo { price = 20, strategy = 1, avail = 2, limit = .6f, audience = c.audience, logN = c.logN, logD = c.logD, arch = c.arch, prec = c.prec, dstrat = c.dstrat, align = c.align, focus = (c.focus + 1) % 4, name = "" };
            c.lines.Add(m); Game.Notify(); return LineId(-1, c.lines.Count);
        }
        public static string Name(GameState s, int id) { return id < 0 ? s.company : s.comps[id % 1000].name; }
        static float Cash(GameState s, int id) { return id < 0 ? s.cash : s.comps[id % 1000].cash; }
        static IEnumerable<int> Ids(GameState s) { yield return -1; foreach (var c in s.comps) if (Corp.Alive(c)) yield return c.id; }
        public static void Init(Competitor c, System.Random r, bool startup) { c.ai.eff = startup ? .9f + 1.3f * (float)r.NextDouble() : .75f + .9f * (float)r.NextDouble(); c.ai.path = r.Next(3); c.ai.startup = startup; }
        public static float ShareOf(GameState s, Competitor c) { return Share[Mathf.Clamp(c.arch, 0, 4)] * (s.aiw.revolution ? (c.arch == 4 ? 3f : 1.8f) : 1f) * (c.ai.startup ? 2.5f : 1f) * c.ai.shareMul * (c.mega ? .3f : 1f); }
        static float Hype(GameState s) { return s.aiw.revolution ? .3f + .7f * s.aiw.hype : .1f; }

        static float Lv(GameState s, int id, Domain d, P p) { return id < 0 ? Research.Frontier(s, (int)d, (int)p) : s.comps[id % 1000].lvl[(int)d] * s.comps[id % 1000].bias[(int)p]; }
        static float Staff(GameState s) { var l = s.staff.Where(e => e.dept == 0).Select(e => e.dom[7] / 100f).OrderByDescending(x => x).Take(5).ToList(); return l.Count == 0 ? 0 : l.Sum() / 5f; }

        // six capability pillars from the company's actual state
        public static float[] Pillars(GameState s, int id)
        {
            var a = Get(s, Own(id)); float st = id < 0 ? Staff(s) : 0, lab = id < 0 ? .04f * s.labLevel : 0, fr = PowerFrac(s, id); var p = new float[6];
            p[0] = .6f * Lv(s, id, Domain.Software, P.Perf) + .4f * Lv(s, id, Domain.Architecture, P.Perf) + .3f * st + lab + a.inv[0];
            p[1] = a.inv[1] + .2f * Lv(s, id, Domain.Memory, P.Dens);
            p[2] = .5f * Lv(s, id, Domain.Fabrication, P.Perf) + .5f * Lv(s, id, Domain.Memory, P.Band) + .25f * a.units * fr * (1f + .3f * Lv(s, id, Domain.Fabrication, P.Perf));
            p[3] = .6f * Lv(s, id, Domain.Software, P.Eff) + .4f * Lv(s, id, Domain.Architecture, P.Eff) + .2f * st + a.inv[3];
            p[4] = Lv(s, id, Domain.Software, P.Rel) + .2f * st + a.inv[4];
            p[5] = .5f * Lv(s, id, Domain.Thermal, P.Therm) + .5f * Lv(s, id, Domain.Power, P.Eff) + .25f * a.servers * fr;
            return p;
        }
        // ---------- datacenters, power and cooling ----------
        public static readonly string[] RegionName = { "Nordics (cold, cheap hydro)", "US Texas (big grid)", "Singapore (hot, dear)", "Gulf (cheap power, very hot)" }, SourceName = { "Grid connection", "On-site gas turbines", "Solar + storage", "Nuclear (SMR)" }, CoolName = { "Air cooling", "Liquid cooling", "Immersion" };
        static readonly float[] RegPue = { -.12f, 0f, .15f, .2f }, RegPrice = { .8f, 1f, 1.3f, .6f }, SrcCost = { 6e6f, 9e6f, 12e6f, 30e6f }, SrcMonths = { 6, 10, 9, 48 }, SrcPrice = { 70f, 90f, 30f, 25f }, SrcAvail = { 1f, 1f, .45f, 1f }, CoolPue = { 1.5f, 1.2f, 1.08f }, CoolCost = { 0f, 1.5e6f, 3e6f };
        public const float MwPerUnit = .14f, MwPerServer = .06f;
        static List<AiSite> Sites(GameState s, int id) { return id < 0 ? s.sites : s.comps[id % 1000].ai.sites; }
        public static float SiteMW(GameState s, int id = -1) { float m = 2f; foreach (var x in Sites(s, id)) if (x.buildLeft <= 0) m += x.mw * SrcAvail[x.source]; return m; }   // 2 MW: the campus' own connection
        public static float Need(GameState s, int id = -1) { var a = Get(s, Own(id)); return a.units * MwPerUnit + a.servers * MwPerServer; }
        public static float PowerFrac(GameState s, int id) { float n = Need(s, id); return n <= 0 ? 1f : Mathf.Min(1f, SiteMW(s, id) / n); }
        public static float Pue(GameState s, int id = -1) { float m = 0, v = 0; foreach (var x in Sites(s, id)) if (x.buildLeft <= 0) { m += x.mw; v += x.mw * (CoolPue[x.cooling] + RegPue[x.region]); } return (v + 3f) / (m + 2f); }
        public static float PowerPrice(GameState s, int id = -1) { float m = 0, v = 0; foreach (var x in Sites(s, id)) if (x.buildLeft <= 0) { m += x.mw; v += x.mw * SrcPrice[x.source] * RegPrice[x.region] * (x.source <= 1 ? s.aiw.gridIdx : 1f); } return (v + 2f * 70f * s.aiw.gridIdx) / (m + 2f); }
        public static float PowerCost(GameState s, int id = -1) { return Mathf.Min(Need(s, id), SiteMW(s, id)) * Pue(s, id) * 720f * PowerPrice(s, id); }   // MW x PUE x hours x $/MWh
        public static float SiteCost(int source, int cooling, float mw) { return mw * (SrcCost[source] + CoolCost[cooling]); }
        public static string BuildSite(GameState s, int region, int source, int cooling, float mw, int id = -1)
        {
            if (mw <= 0) return "Choose a capacity"; if (id < 0 && !RegionOpen(s, region)) return RegionLock(region); float cost = SiteCost(source, cooling, mw); if (Cash(s, id) < cost) return "Not enough cash"; if (id < 0) s.cash -= cost; else s.comps[id].cash -= cost;
            var l = Sites(s, id); l.Add(new AiSite { id = s.nextId++, name = RegionName[region].Split(' ')[0] + " DC" + (l.Count + 1), region = region, source = source, cooling = cooling, mw = mw, buildLeft = (int)SrcMonths[source] + (int)(mw / 40f) }); Game.Notify(); return null;
        }
        // rivals build their own datacenters when their clusters outgrow their power: region by personality, nuclear for the patient
        static void RivalSite(GameState s, Competitor c, System.Random r)
        {
            var a = c.ai; if (a.sites.Any(x => x.buildLeft > 0) || Need(s, c.id) <= SiteMW(s, c.id) * .85f) return; int ar = Mathf.Clamp(c.arch, 0, 4);
            int region = new[] { 3, 0, 1, r.NextDouble() < .5 ? 0 : 1, 2 }[ar], source = ar == 3 && r.NextDouble() < .2 ? 3 : ar == 2 && r.NextDouble() < .3 ? 1 : 0, cooling = s.aiw.revolution || ar == 1 ? 1 : 0;
            float mw = Mathf.Max(10f, Mathf.Ceil(Need(s, c.id) * 1.6f - SiteMW(s, c.id))); float cost = SiteCost(source, cooling, mw); if (c.cash < cost * 3f) { mw = Mathf.Max(5f, mw / 3f); cost = SiteCost(source, cooling, mw); if (c.cash < cost * 3f) return; }
            BuildSite(s, region, source, cooling, mw, c.id); Pulse.News(c.name + " is building a " + mw.ToString("0") + " MW datacenter in " + RegionName[region].Split(' ')[0] + " (" + SourceName[source].ToLower() + ").");
        }
        // ---------- regions: where your users are and how far your servers are from them ----------
        // markets open as the company grows, so expansion is something you earn: Americas at the start, then Nordics, Asia-Pacific and the Gulf
        public static readonly int[] RegionStage = { 1, 0, 2, 3 };
        public static bool RegionOpen(GameState s, int region) { return s.stage >= RegionStage[region]; }
        public static string RegionLock(int region) { return "Locked: reach " + K.Stage[RegionStage[region]]; }
        static void UnlockCheck(GameState s)
        {
            int mask = 0; for (int i = 0; i < 4; i++) if (RegionOpen(s, i)) mask |= 1 << i; var a = s.me;
            if (a.openMask == 0) { a.openMask = mask; return; }
            for (int i = 0; i < 4; i++) if ((mask & (1 << i)) != 0 && (a.openMask & (1 << i)) == 0) { Game.Say("New market open: " + RegionName[i].Split(' ')[0] + ". " + Mathf.Round(RegW[i] * 100) + "% more of the world can now use your AI."); Pulse.News(s.company + " expands into " + RegionName[i].Split(' ')[0] + "."); }
            a.openMask = mask;
        }
        public static readonly float[] RegW = { .2f, .35f, .30f, .15f };   // share of AI demand: Europe/Nordics, Americas, Asia-Pacific, Middle East & Africa
        static readonly float[,] Lat = { { 15, 110, 220, 90 }, { 110, 15, 160, 180 }, { 220, 160, 15, 120 }, { 90, 180, 120, 15 } };   // round-trip ms between server region and user region
        public static float[] RegionLatency(GameState s, int id)
        {
            var lat = new float[4]; for (int u = 0; u < 4; u++) { lat[u] = Lat[1, u]; foreach (var x in Sites(s, id)) if (x.buildLeft <= 0) lat[u] = Mathf.Min(lat[u], Lat[x.region, u]); }   // the campus connection sits in the Americas
            return lat;
        }
        // share of each customer segment you can actually serve well: interactive chat is latency sensitive, API and enterprise less so
        public static float Coverage(GameState s, int id, int avail, int k, float[] lat = null)
        {
            lat = lat ?? RegionLatency(s, id); float c = 0;
            for (int u = 0; u < 4; u++) { if (id < 0 && !RegionOpen(s, u)) continue; float served = avail == 2 ? 1f : avail == 1 ? (lat[u] <= 130f ? 1f : .25f) : (lat[u] <= 40f ? 1f : 0f); float ref0 = k == 0 ? 180f : 400f; c += RegW[u] * served / (1f + Mathf.Pow(lat[u] / ref0, 2f)); }
            return c;
        }

        static float Validated(GameState s, int id)
        {
            if (id >= 0) return s.comps[id % 1000].ai.valid;
            int n = 0; foreach (var l in s.researchLog) if (l.techId >= 0 && (l.outcome == "Breakthrough" || l.outcome == "Success")) { var t = s.techs.Find(x => x.id == l.techId); if (t != null && (t.domain == (int)Domain.Software || t.domain == (int)Domain.Architecture)) n++; }
            return n;
        }
        // ---------- scaling-law training economics ----------
        // Loss follows the Chinchilla fit L = E + A/N^a + B/D^b; compute is 6ND FLOPs; throughput comes from the company's real GPU products.
        public struct Plan { public float own, logN, logD, C, months, rent, cost, L, Q, tokens, inferUser; public int arch; public bool tokOk, ok; }
        const float SecMonth = 2.63e6f;
        public static float GpuPerf(GameState s, int id)
        {
            float best = 0; var l = id < 0 ? s.products.Where(x => x.cat == (int)Cat.GPU && x.state >= (int)PState.Testing && x.state != (int)PState.Retired) : s.comps[id % 1000].products.Where(x => x.cat == (int)Cat.GPU);
            foreach (var x in l) best = Mathf.Max(best, x.st.perf); return best > 0 ? best : .8f * Calc.PerfRef(1, Calc.Yrs(s));
        }
        public static float Mfu(float train) { return .22f + .26f * train / (train + 1.2f); }
        public static float FlopsPerUnit(GameState s, int id) { return 100f * 1.4e14f * GpuPerf(s, id) / 100f * Mfu(Pillars(s, id)[3]); }   // 100 accelerators per cluster
        public static float UnitMarket(GameState s) { return 100f * 40f * Calc.PriceRef((int)Cat.GPU, 1) * 1.35f * Calc.Mod(s, "fab"); }
        public static float UnitCost(GameState s, int id)
        {
            var l = id < 0 ? s.products.Where(x => x.cat == (int)Cat.GPU && x.state >= (int)PState.Testing && x.state != (int)PState.Retired).OrderByDescending(x => x.st.perf).ToList() : new List<Product>();
            return l.Count > 0 ? 100f * 40f * l[0].st.cost * 1.35f * Calc.Mod(s, "fab") : UnitMarket(s);   // vertical integration: your own GPUs at cost
        }
        public static float RentPrice(GameState s) { return UnitMarket(s) * Mathf.Clamp(.05f * Mathf.Pow(Mathf.Max(.2f, s.aiw.shortage), 1.2f), .02f, .1f); }
        public static float DataCap(GameState s) { var w = s.aiw; return 1.5e13f * Mathf.Pow(1.1f, Calc.Yrs(s)) * (1f + (w.wave[2] ? .8f : 0) + (w.wave[3] ? .6f : 0)) * (1f - Mathf.Min(.7f, w.dataUsed / 6e13f)); }
        public static float Tokens(GameState s, int id) { return Mathf.Min(2e11f * Mathf.Pow(3f, Pillars(s, id)[1]), DataCap(s) * .5f); }
        public static float QFromLoss(GameState s, int id, float L, int focus, bool dev, float align = .5f) { float E = Mathf.Clamp01(Pillars(s, id)[4] / Th[4] + (align - .5f) * .6f); return Mathf.Exp(2.2f * (2f - L)) * (.6f + .4f * E) * (align > .85f ? .93f : 1f) * (focus == 2 ? .92f : 1f) * (dev ? .85f : 1f); }
        public static readonly string[] ArchName = { "Dense transformer", "Mixture of experts", "State-space (linear)" }, PrecName = { "FP16", "FP8", "INT4 quantised" }, DataName = { "Web-scale crawl", "Licensed & curated", "Synthetic-heavy" }, Tier = { "No AI", "Cloud assistant", "On-device model", "NPU co-processor" };
        static readonly float[] ArchAct = { 1f, .25f, .5f }, PrecInf = { 1f, .6f, .35f };
        public static float Active(float logN, int arch, int prec) { return Mathf.Pow(10f, logN) * ArchAct[Mathf.Clamp(arch, 0, 2)] * PrecInf[Mathf.Clamp(prec, 0, 2)] / 7e10f; }

        public static Plan Evaluate(GameState s, int id, float logN, float logD, int arch, int focus)
        {
            var a = Get(s, id); var core = Get(s, Own(id)); var p = Pillars(s, id); var w = s.aiw; var pl = new Plan { logN = logN, logD = logD, arch = arch }; int pr = Mathf.Clamp(a.prec, 0, 2), ds = Mathf.Clamp(a.dstrat, 0, 2);
            float N = Mathf.Pow(10f, logN), D = Mathf.Pow(10f, logD), M = Mathf.Pow(1.9f, Calc.Yrs(s)) * (1f + .5f * p[0]);   // algorithmic progress: compute-equivalent multiplier
            float Ne = N * Mathf.Sqrt(M) * new[] { 1f, .45f, .85f }[arch], De = D * Mathf.Sqrt(M) * (.6f + .2f * Mathf.Min(p[1], 2f)) * new[] { 1f, 1.25f, .8f }[ds];
            pl.L = 1.69f + 406.4f / Mathf.Pow(Ne, .34f) + 410.7f / Mathf.Pow(De, .28f) + new[] { 0f, .015f, .05f }[pr] + (pr == 1 && Lv(s, id, Domain.Fabrication, P.Perf) < .5f ? .04f : 0f) + (ds == 2 ? .03f : 0f);   // low precision needs fab know-how; synthetic data risks collapse
            pl.C = 6f * N * D * new[] { 1f, .3f, .7f }[arch] * new[] { 1f, .6f, .45f }[pr];
            float rate = FlopsPerUnit(s, id) * SecMonth, need = pl.C / (rate * 6f), rentable = Mathf.Max(0, w.supply - w.demand) * .6f;
            float busy = 0; foreach (int l in Lines(s, Own(id))) { var o = Get(s, l); if (o != a && o.trainLeft > 0) busy += o.usedUnits; } float ownU = Mathf.Max(0, core.units * PowerFrac(s, id) - busy); pl.own = ownU; pl.rent = Mathf.Clamp(need - ownU, 0, rentable); float use = Mathf.Max(.01f, ownU + pl.rent);
            pl.months = pl.C / (rate * use); pl.cost = pl.rent * pl.months * RentPrice(s) + 200000f + pl.months * 120000f + a.align * 1.2e6f + (ds == 1 ? D / 1e12f * 400000f : 0f);   // run cost: rented compute + researchers
            pl.tokens = Tokens(s, id) * new[] { 1f, .4f, 2.5f }[ds]; pl.tokOk = D <= pl.tokens * 1.001f; pl.Q = QFromLoss(s, id, pl.L, focus, false, a.align);
            pl.inferUser = 1.8f * Mathf.Pow(Mathf.Max(.02f, Active(logN, arch, pr)), .8f) / (1f + .6f * (p[3] + p[5]) / 2f);
            pl.ok = pl.tokOk && pl.months <= 240f; return pl;   // no hard cap: a run that takes decades is simply not worth starting
        }
        // the best affordable plan for this company: Chinchilla-style D = 20N, limited by data, compute and cash
        public static Plan Best(GameState s, int id, int arch = 0, int focus = 0)
        {
            Plan best = default(Plan); bool have = false; float budget = Cash(s, id) * .45f, tok = Tokens(s, id);
            for (float ln = 9f; ln <= 13.5f; ln += .25f)
            {
                float ld = Mathf.Min(Mathf.Log10(20f * Mathf.Pow(10f, ln)), Mathf.Log10(tok)); var pl = Evaluate(s, id, ln, ld, arch, focus);
                bool prac = pl.ok && pl.months <= 24f, bprac = have && best.ok && best.months <= 24f;   // the auto-planner stays practical; you can still choose longer runs by hand
                if (!have || (prac && pl.cost <= budget && (!bprac || best.cost > budget || pl.Q / (1f + pl.inferUser / 4f) > best.Q / (1f + best.inferUser / 4f))) || (!bprac && pl.months < best.months)) { best = pl; have = true; }
            }
            return best;
        }
        // the cheapest plan that clears the quality bar: the benchmark for the breakthrough conditions
        public static Plan Viable(GameState s, int id)
        {
            float tok = Tokens(s, id);
            for (float ln = 9f; ln <= 13.5f; ln += .25f) { float ld = Mathf.Min(Mathf.Log10(20f * Mathf.Pow(10f, ln)), Mathf.Log10(tok)); var pl = Evaluate(s, id, ln, ld, 0, 0); if (pl.ok && pl.Q >= .95f) return pl; }
            return Best(s, id);
        }
        public static float TrainCost(GameState s, int id) { return Viable(s, id).cost; }

        // the seven breakthrough conditions, each as progress (>= 1 means met)
        public static float[] Conds(GameState s, int id)
        {
            var p = Pillars(s, id); var a = Get(s, Own(id)); var b = Viable(s, id);
            return new[] { b.Q / .9f, Validated(s, id) / 2f, Mathf.Min(b.tokens / Mathf.Pow(10f, b.logD), 12f / Mathf.Max(.1f, b.months)), 2.2f / Mathf.Max(.05f, b.inferUser), p[4] / Th[4], CapFor(s, id) / 60000f, Cash(s, id) / (2f * (b.cost + 6f * (a.units * 14000f + a.servers * 6000f))) };
        }
        public static bool Ready(GameState s, int id) { foreach (var c in Conds(s, id)) if (c < .999f) return false; return true; }
        static float Qe(GameState s, AiCo a) { float yrs = s.aiw.revolution ? (Game.Month - s.aiw.month) / 12f : 0; return a.quality / (1f + .08f * yrs); }   // expectations rise: stale models lose ground

        // ---------- history / community ----------
        static void Hist(GameState s, string text) { s.aiw.history.Insert(0, Game.MonthStr(Game.Month) + ": " + text); Game.Say(text); Pulse.News(text); }
        static string Pct(float v) { return Mathf.Round(v * 100f).ToString("0"); }
        static void Chorus(GameState s, System.Random r, string ev, string who, string prod, float x)
        {
            switch (ev)
            {
                case "release": Pulse.Voice("Tech Journalist", who + " launched " + prod + " (" + Strat[Mathf.Clamp((int)x, 0, 5)] + "). Everyone is watching to see who signs up.", .2f); break;
                case "revolution":
                    Pulse.Voice("Tech Journalist", "A startup-sized idea just changed the way people use computers: " + prod + " from " + who + " passed " + Mathf.Round(x / 1000f) + "k users.", .6f);
                    Pulse.Voice("Developer", "Developers debate whether AI will transform software development. " + prod + " already writes half my boilerplate.", .4f);
                    Pulse.Voice("Investor", "Major technology companies are announcing competing AI projects. Capital is flooding into AI infrastructure.", .5f);
                    Pulse.Voice("AI Researcher", "The architecture behind " + prod + " is not secret anymore. Expect every lab to chase it.", .3f); break;
                case "shortage":
                    Pulse.Voice("Gamer", "GPU demand is skyrocketing after the public AI launch. Graphics cards cost " + Pct(x - 1f) + "% more than last year.", -.6f);
                    Pulse.Voice("Hardware Enthusiast", "Accelerator allocation is sold out for months. Memory prices are climbing too.", -.3f);
                    Pulse.Voice("Investor", "Chipmakers are the real winners of the AI boom.", .4f); break;
                case "cost": Pulse.Voice("Business Owner", "AI infrastructure costs are becoming a major concern. Our API bill doubled and electricity is up " + Pct(x - 1f) + "%.", -.4f); break;
                case "outage": Pulse.Voice("Consumer", prod + " is down again. " + who + " clearly can't keep up with demand.", -.5f); break;
                case "open": Pulse.Voice("AI Researcher", who + " released the weights of " + prod + ". A gift to the open community.", .6f); Pulse.Voice("Developer", "Running " + prod + " locally at last. Now everyone can build on it.", .5f); break;
                case "wave": Pulse.Voice("Tech Journalist", "A new chapter: " + prod + " is emerging, led by " + who + ".", .4f); Pulse.Voice("Consumer", "Everything I use now has " + prod + " built in.", .3f); break;
                case "sunset": Pulse.Voice("Investor", who + " is shutting down " + prod + " after months of losses. AI is not a free lunch.", -.4f); break;
            }
        }
        static int FindId(GameState s, string name) { if (name == s.company) return -1; var c = s.comps.Find(x => x.name == name); return c != null ? c.id : -1; }

        // ---------- player actions ----------
        static string Spend(GameState s, float cost) { if (s.cash < cost) return "Not enough cash"; s.cash -= cost; Game.Notify(); return null; }
        public static float DataCost(GameState s) { return 250000f * (1f + .4f * s.me.dataBuys); }
        public static string BuyData(GameState s) { var e = Spend(s, DataCost(s)); if (e == null) { s.me.inv[1] += .15f; s.me.dataBuys++; } return e; }
        public static string BuildCluster(GameState s) { var e = Spend(s, UnitCost(s, -1)); if (e == null) s.me.units++; return e; }
        public static string BuildServers(GameState s) { var e = Spend(s, ServerCost); if (e == null) s.me.servers++; return e; }
        public static string StartTraining(GameState s, int id)
        {
            var a = Get(s, id); if (a.trainLeft > 0) return "Training already running"; if (a.stage == 0 && Own(id) == id && Get(s, id).gen == 0 && !Ready(s, id)) return "Breakthrough conditions are not met";
            var pl = Evaluate(s, id, a.logN, a.logD, a.arch, a.focus);
            if (!pl.tokOk) return "Not enough training data: need " + (Mathf.Pow(10f, a.logD) / 1e12f).ToString("0.0") + "T tokens, you have " + (pl.tokens / 1e12f).ToString("0.0") + "T";
            if (pl.months > 240f) return "This run would take " + (pl.months / 12f).ToString("0") + " years: add clusters or shrink the model";
            if (Cash(s, id) < pl.cost) return "Not enough cash for this run (" + Game.Money(pl.cost) + ")";
            if (id < 0) s.cash -= pl.cost; else s.comps[id % 1000].cash -= pl.cost; a.usedUnits = pl.own;
            a.tN = a.logN; a.tArch = a.arch; a.tPrec = a.prec; a.tDstrat = a.dstrat; a.tAlign = a.align; a.tFocus = a.focus; a.tLoss = pl.L; a.trainLeft = Mathf.Max(1f, Mathf.Ceil(pl.months)); s.aiw.dataUsed += Mathf.Pow(10f, a.logD);
            if (a.stage == 0) a.stage = 1; a.lastTrain = Game.Month; Game.Notify(); return null;
        }
        static void RivalTrain(GameState s, Competitor c, System.Random r, int lid = -2, int forceFocus = -1)
        {
            if (lid == -2) lid = c.id; var a = Get(s, lid); int ar = Mathf.Clamp(c.arch, 0, 4); var w = s.aiw; int arc = ar == 0 ? 1 : ar == 2 ? (r.NextDouble() < .5 ? 1 : 2) : 0;   // personalities pick different architectures, precision, data and alignment
            int f = 0; if (!w.wave[1] && (ar == 3 || ar == 1) && r.NextDouble() < .5) f = 2; else if (w.wave[1] && !w.wave[2] && (ar == 2 || ar == 0)) f = 1; else if (w.wave[2] && !w.wave[3] && (ar == 2 || ar == 3)) f = 3; else if (r.NextDouble() < .15) f = r.Next(4);
            if (forceFocus >= 0) f = forceFocus; a.prec = ar == 0 || ar == 2 ? 1 : 0; a.dstrat = ar == 1 ? 1 : ar == 2 && w.revolution ? 2 : 0; a.align = ar == 1 ? .75f : ar == 2 ? .35f : .55f; var b = Best(s, lid, arc, f); a.logN = b.logN; a.logD = b.logD; a.arch = arc; a.focus = f; StartTraining(s, lid);
        }
        public static string Release(GameState s, int id)
        {
            var a = Get(s, id); if (a.stage != 2) return "No trained model to release"; if (string.IsNullOrWhiteSpace(a.name)) return "Give the product a name";
            a.stage = 3; a.releaseMonth = Game.Month; a.loss = 0; a.users = new float[3]; a.buzz = 0; Hist(s, Name(s, id) + " released " + a.name + " (" + Strat[a.strategy] + ").");
            Chorus(s, new System.Random(Game.Month), "release", Name(s, id), a.name, a.strategy); if (a.strategy == 5) Chorus(s, new System.Random(1), "open", Name(s, id), a.name, 0);
            Game.Notify(); return null;
        }
        public static void Sunset(GameState s, int id) { var a = Get(s, id); if (a.stage != 3) return; a.stage = 2; a.users = new float[3]; a.buzz = 0; Hist(s, Name(s, id) + " shut down " + a.name + "."); Chorus(s, null, "sunset", Name(s, id), a.name, 0); Game.Notify(); }


        // ---------- AI inside your products (combine with phones, laptops, chips, OS) ----------
        static readonly float[] CatAi = { .7f, .7f, .3f, .3f, .2f, .7f, 1f, 1f, .7f };
        // the model behind your product features: your own live model, or one licensed from a rival
        public static float ModelQ(GameState s, out bool onDev, out int src)
        {
            var a = Top(s, -1); onDev = false; src = -1; var core = s.me;
            if (a.stage == 3) { onDev = Lines(s, -1).Any(l => Get(s, l).stage == 3 && Get(s, l).onDevice && Get(s, l).distilled); return Qe(s, a); }
            if (core.licensed >= 0 && core.licensed < s.comps.Count) { var c = s.comps[core.licensed]; var tc = Top(s, c.id); if (Corp.Alive(c) && tc.stage == 3) { onDev = tc.onDevice; src = core.licensed; return Qe(s, tc) * .9f; } }
            return 0f;
        }
        public static readonly string[] CapName = { "Chat assistant", "Camera & vision", "Voice & translation", "Writing & summaries", "Coding helper", "Autonomous agent", "Health & wellness", "Privacy vault" };
        static readonly float[][] CapCat = {   // how much each product category benefits: CPU GPU RAM SSD BAT BOARD PHONE LAPTOP OS
            new[] { .6f, .6f, .2f, .2f, .1f, .5f, 1f, 1f, .9f }, new[] { .2f, .5f, .1f, .1f, .1f, .2f, 1.2f, .6f, .3f }, new[] { .15f, .15f, .1f, .1f, .1f, .15f, 1f, .7f, .6f },
            new[] { .2f, .2f, .1f, .1f, .1f, .2f, .7f, 1.1f, .9f }, new[] { .8f, .6f, .1f, .1f, .1f, .3f, .2f, 1.2f, .9f }, new[] { .2f, .2f, .1f, .1f, .1f, .2f, .8f, .9f, 1f },
            new[] { .1f, .1f, .1f, .1f, .3f, .1f, 1.1f, .3f, .2f }, new[] { .5f, .2f, .2f, .2f, .1f, .6f, 1f, .9f, .6f } };
        // how well the backing model actually delivers a capability (multimodal for vision, coding focus for code, ...)
        static float CapFit(int cap, int focus, int tier, float align)
        {
            switch (cap)
            {
                case 1: return focus == 2 ? 1.2f : .5f; case 2: return focus == 2 ? 1.1f : .6f; case 3: return focus == 0 ? 1.1f : .9f; case 4: return focus == 1 ? 1.3f : .5f;
                case 5: return focus == 3 ? 1.3f : .5f; case 6: return .9f; case 7: return tier == 2 ? 1.3f : .3f; default: return 1f;
            }
        }
        static int ModelFocus(GameState s, out float align) { var a = Top(s, -1); align = a.mAlign; if (a.stage == 3) return a.mFocus; var core = s.me; if (core.licensed >= 0 && core.licensed < s.comps.Count) { var c = s.comps[core.licensed]; var tc = Top(s, c.id); if (Corp.Alive(c) && tc.stage == 3) { align = tc.mAlign; return tc.mFocus; } } return 0; }
        public static float FeatBonus(GameState s, Product p)
        {
            bool od; int src; float q = ModelQ(s, out od, out src), al; int fo = ModelFocus(s, out al); float tot = 0;
            foreach (int id in p.feats)
            {
                var f = s.features.Find(x => x.id == id); if (f == null) continue;
                float b = f.tier == 1 ? .25f * q : f.tier == 2 ? (od ? .3f * q * .9f : 0f) : .12f + (od ? .12f : q > 0 ? .04f : 0f);
                tot += f.depth * b * CapFit(f.cap, fo, f.tier, al) * CapCat[f.cap][p.cat];
            }
            return tot * (s.aiw.revolution ? .6f + .6f * s.aiw.hype : .5f) * Mathf.Min(1f, 1.5f / Mathf.Max(1f, Mathf.Sqrt(p.feats.Count)));   // each extra feature adds less; there is no hard cap
        }
        public static float FitPreview(GameState s, int cap, int tier) { float al; int fo = ModelFocus(s, out al); return CapFit(cap, fo, tier, al); }
        public static float DesignCost(float depth, int tier) { return 120000f + 500000f * depth * (tier == 3 ? 1.5f : 1f); }
        public static string CreateFeature(GameState s, string name, int cap, int tier, float depth)
        {
            if (string.IsNullOrWhiteSpace(name)) name = CapName[cap]; var e = Spend(s, DesignCost(depth, tier)); if (e != null) return e;
            s.features.Add(new AiFeature { id = s.nextId++, name = name.Trim(), cap = cap, tier = tier, depth = depth }); Game.Notify(); return null;
        }
        public static string Attach(GameState s, Product p, int fid)
        {
            if (p.feats.Contains(fid)) { p.feats.Remove(fid); Game.Notify(); return null; }
            p.feats.Add(fid); if (p.state == (int)PState.OnMarket) Announce(s, p); Game.Notify(); return null;
        }
        public static void DeleteFeature(GameState s, int fid) { s.features.RemoveAll(f => f.id == fid); foreach (var p in s.products) p.feats.Remove(fid); Game.Notify(); }
        public static float Bonus(GameState s, Product p)
        {
            if (p.ai == 0) return FeatBonus(s, p); bool od; int src; float q = ModelQ(s, out od, out src); float b = p.ai == 1 ? .22f * q : p.ai == 2 ? (od ? .29f * q : 0f) : .1f + (od ? .15f : q > 0 ? .05f : 0f);
            return b * CatAi[p.cat] * (s.aiw.revolution ? .6f + .6f * s.aiw.hype : .5f) + FeatBonus(s, p);   // customers care once the world is talking about AI
        }
        public static float UnitExtra(Product p)
        {
            if (p.owner >= 0) return 0f; float x = p.ai == 2 ? 2f : p.ai == 3 ? 6f : 0f; var s = Game.S; if (s != null) foreach (int id in p.feats) { var f = s.features.Find(y => y.id == id); if (f != null) x += f.tier == 2 ? 1f + 3f * f.depth : f.tier == 3 ? 3f + 5f * f.depth : 0f; } return x;
        }
        public static string SetTier(GameState s, Product p, int tier)
        {
            bool od; int src; float q = ModelQ(s, out od, out src);
            if (tier == 1 && q <= 0) return "Needs a live model: release your own or license one from a rival";
            if (tier == 2 && !od) return "Needs an on-device model: distil your own edition or license a rival's";
            p.ai = tier; if (tier > 0 && p.state == (int)PState.OnMarket) Announce(s, p); Game.Notify(); return null;
        }
        public static void Announce(GameState s, Product p)
        {
            if ((p.ai == 0 && p.feats.Count == 0) || p.aiShown) return; p.aiShown = true; float buzz = s.aiw.revolution ? .6f + .6f * s.aiw.hype : .5f; s.brand = Mathf.Min(100, s.brand + 1.5f * buzz);
            string fn = string.Join(", ", p.feats.Select(id => s.features.Find(f => f.id == id)).Where(f => f != null).Select(f => f.name));
            Pulse.Voice(p.cat == (int)Cat.Phone || p.cat == (int)Cat.Laptop ? "Consumer" : "Tech Journalist", fn.Length > 0 ? p.name + " introduces " + fn + (p.ai > 0 ? " on top of " + Tier[p.ai].ToLower() : "") + "." : p.name + (p.ai == 1 ? " ships with a built-in cloud AI assistant." : p.ai == 2 ? " runs AI fully on the device: private, offline, no subscription." : " adds an NPU co-processor so AI features run efficiently on the chip."), .5f);
            Game.Say(p.name + " launches with AI: " + (fn.Length > 0 ? fn : Tier[p.ai].ToLower()));
        }
        public static float DistillCost(AiCo a) { return 150000f + Mathf.Pow(10f, a.mN) / 1e9f * 8000f; }
        public static string Distill(GameState s)
        {
            var a = s.me; if (a.stage != 3) return "Release a model first"; if (a.distilled || a.distillLeft > 0) return "Already distilled or in progress"; if (Qe(s, a) < .9f) return "The teacher model is too weak to distil";
            var e = Spend(s, DistillCost(a)); if (e == null) a.distillLeft = 2; return e;
        }
        public static string License(GameState s, int comp)
        {
            if (comp >= s.comps.Count) return "No such company"; if (comp >= 0 && (!Corp.Alive(s.comps[comp]) || s.comps[comp].ai.stage != 3)) return "That company has no live model"; s.me.licensed = comp; Game.Notify(); return null;
        }


        // offline advisor: rules read from the same simulation state, so it always works
        public static List<string> LocalAdvice(GameState s)
        {
            var l = new List<string>(); var w = s.aiw; var me = s.me; float need = Need(s), have = SiteMW(s);
            if (need > have) l.Add("Your clusters need " + need.ToString("0.0") + " MW but only " + have.ToString("0.0") + " MW is online. Build a datacenter, or training and serving stay throttled.");
            foreach (int id in Lines(s, -1)) { var m = Get(s, id); if (m.stage != 3) continue; if (m.overload > .1f) l.Add(m.name + " is overloaded by " + Mathf.Round(m.overload * 100) + "%: add inference servers or tighten its usage limit."); else if (m.rev < m.cost) l.Add(m.name + " loses " + Game.Money(m.cost - m.rev) + "/month: raise its price, move to a paid plan, or distil a cheaper edition."); }
            var lat = RegionLatency(s, -1); int worst = 0; for (int u = 1; u < 4; u++) if (lat[u] * RegW[u] > lat[worst] * RegW[worst]) worst = u; if (Coverage(s, -1, 2, 0) < .8f && (me.stage >= 2 || w.revolution)) l.Add("Users in " + RegionName[worst].Split(' ')[0] + " wait " + lat[worst].ToString("0") + " ms. A datacenter there lifts your reach.");
            if (me.stage == 0 && Ready(s, -1)) l.Add("Every breakthrough condition is met: design a training run before a rival does.");
            if (Top(s, -1).stage == 3 && s.products.Any(p => p.state == (int)PState.OnMarket && p.ai == 0 && p.feats.Count == 0 && (p.cat == (int)Cat.Phone || p.cat == (int)Cat.Laptop))) l.Add("You run a live model but your phones and laptops carry no AI. Design a feature and attach it.");
            if (w.revolution && w.shortage > 1f && s.products.Any(p => p.cat == (int)Cat.GPU && p.state == (int)PState.OnMarket)) l.Add("Compute is short and AI labs are ordering hardware. Push your GPUs and check Orders for lab contracts.");
            if (s.sentiment < -.3f) l.Add("Community sentiment is negative: answer the open TECHPULSE complaints.");
            { int nx = -1; for (int i = 0; i < 4; i++) if (!RegionOpen(s, i) && (nx < 0 || RegionStage[i] < RegionStage[nx])) nx = i; if (nx >= 0) l.Add(RegionName[nx].Split(' ')[0] + " opens when you reach " + K.Stage[RegionStage[nx]] + ": +" + Mathf.Round(RegW[nx] * 100) + "% of the world to serve."); }
            if (l.Count == 0) l.Add("Nothing is on fire. Invest in research and data to widen your lead.");
            return l;
        }


        // ---------- autonomous rival CEOs: the same decision format is produced by local rules or by Gemini ----------
        [Serializable] public class Decision
        {
            public float ai_focus = -1, price_mult = -1, marketing = -1, model_price = -1; public int build_dc = -1, power_source = 0, cooling = 0, train_line = -1, strategy = -1, partner = -1, acquire = -1, sector_push = -1, horizon_weeks = -1; public string statement = "", vision = "";
        }
        static bool Fin(float v) { return !float.IsNaN(v) && !float.IsInfinity(v); }
        // validation lives here: whatever the source (rules, Gemini, a hostile reply), every value is clamped, whitelisted or ignored
        public static string Apply(GameState s, Competitor c, Decision d, string source, System.Random r)
        {
            var a = c.ai; var notes = new List<string>(); int ar = Mathf.Clamp(c.arch, 0, 4);
            if (Fin(d.ai_focus) && d.ai_focus >= 0) { a.shareMul = Mathf.Clamp(d.ai_focus, .3f, 2.5f); notes.Add("AI focus x" + a.shareMul.ToString("0.0")); }
            if (Fin(d.price_mult) && d.price_mult >= 0) { a.priceMul = Mathf.Clamp(d.price_mult, .8f, 1.25f); notes.Add("pricing x" + a.priceMul.ToString("0.00")); }
            if (Fin(d.marketing) && d.marketing >= 0) { a.mkMul = Mathf.Clamp(d.marketing, .5f, 2f); notes.Add("marketing x" + a.mkMul.ToString("0.0")); }
            var m = Top(s, c.id);
            if (m.stage == 3) { if (d.strategy >= 0 && d.strategy <= 5 && d.strategy != m.strategy) { m.strategy = d.strategy; if (d.strategy == 0 || d.strategy == 5) m.price = 0; else if (m.price <= 0) m.price = 20; notes.Add("moves " + m.name + " to " + Strat[d.strategy]); } if (Fin(d.model_price) && d.model_price >= 0) { m.price = Mathf.Clamp(d.model_price, 0, 100); notes.Add("prices " + m.name + " at $" + m.price.ToString("0")); } }
            if (d.build_dc >= 0 && d.build_dc <= 3 && !a.sites.Any(x => x.buildLeft > 0))
            {
                int src = Mathf.Clamp(d.power_source, 0, 3), cool = Mathf.Clamp(d.cooling, 0, 2); float mw = Mathf.Clamp(Mathf.Ceil(Need(s, c.id) * 1.6f - SiteMW(s, c.id)), 10f, 500f), cost = SiteCost(src, cool, mw);
                if (c.cash > cost * 3f && BuildSite(s, d.build_dc, src, cool, mw, c.id) == null) notes.Add("builds a " + mw.ToString("0") + " MW datacenter in " + RegionName[d.build_dc].Split(' ')[0]);
            }
            if (d.train_line >= 0 && d.train_line <= 3 && a.stage == 3 && a.lines.Count < 8 && c.cash > TrainCost(s, c.id) * 6f)
            { var ln = new AiCo { price = 20, strategy = 1, avail = 2, limit = .6f }; a.lines.Add(ln); RivalTrain(s, c, r, LineId(c.id, a.lines.Count), d.train_line); if (ln.trainLeft <= 0) a.lines.Remove(ln); else notes.Add("starts a " + Focus[d.train_line].ToLower() + " model"); }
            if (d.partner >= 0 && d.partner < s.comps.Count && d.partner != c.id && Corp.Alive(s.comps[d.partner]) && c.partner < 0 && s.comps[d.partner].partner < 0) { c.partner = d.partner; s.comps[d.partner].partner = c.id; notes.Add("partners with " + s.comps[d.partner].name); }
            if (c.mega)
            {
                if (d.acquire >= 0) { var e = Corp.Takeover(s, c, d.acquire); if (e == null) notes.Add("acquires " + s.comps[d.acquire].name); }
                if (d.sector_push >= 0 && Corp.Push(s, c, d.sector_push, r)) notes.Add("pushes into " + Defs.C[d.sector_push].name);
                string vis = (d.vision ?? "").Replace("\n", " ").Trim(); if (vis.Length > 0) { if (vis.Length > 200) vis = vis.Substring(0, 200); a.plan = vis; a.planUntil = Game.Month + Mathf.Clamp(d.horizon_weeks < 0 ? 8 : d.horizon_weeks, 2, 26) / 4 + 1; }
            }
            string st = (d.statement ?? "").Replace("\n", " ").Trim(); if (st.Length > 160) st = st.Substring(0, 160);
            a.lastDecision = Game.Month; a.lastSource = source; a.lastStatement = st.Length > 0 ? st : string.Join(", ", notes);
            if (st.Length > 0 || notes.Any(x => x.StartsWith("builds") || x.StartsWith("starts") || x.StartsWith("partners") || x.StartsWith("acquires") || x.StartsWith("pushes"))) Pulse.News(c.name + (source == "Gemini" ? " (CEO Gemini): " : ": ") + (st.Length > 0 ? st : "decided to " + string.Join(", ", notes)) + ".");
            return a.lastStatement;
        }
        // offline CEO: reads the same numbers and answers in the same format
        public static Decision LocalDecision(GameState s, Competitor c, System.Random r)
        {
            var d = new Decision(); var a = c.ai; var w = s.aiw; float margin = c.rev > 0 ? c.profit / c.rev : 0; int ar = Mathf.Clamp(c.arch, 0, 4);
            if (c.profit < 0 && c.loss >= 2) { d.ai_focus = a.shareMul * .8f; d.price_mult = 1.04f; d.marketing = .8f; d.statement = "Cost discipline: trimming AI spend and lifting prices to protect the balance sheet"; }
            else if (margin > .2f && w.revolution) { d.ai_focus = a.shareMul * 1.2f; d.marketing = 1.2f; d.price_mult = .98f; d.statement = "Doubling down on AI while margins are strong"; }
            else { d.ai_focus = a.shareMul + (1f - a.shareMul) * .3f; d.price_mult = 1f + (a.priceMul - 1f) * .5f; d.marketing = 1f + (a.mkMul - 1f) * .5f; }
            if (w.revolution && a.stage == 3 && ar != 0 && r.NextDouble() < .2) d.train_line = !w.wave[1] ? 2 : !w.wave[2] ? 1 : 3;
            if (Need(s, c.id) > SiteMW(s, c.id) * .9f && r.NextDouble() < .5) { d.build_dc = new[] { 3, 0, 1, 0, 2 }[ar]; d.cooling = w.revolution ? 1 : 0; }
            if (r.NextDouble() > .12) d.statement = "";   // not every decision is a press release
            return d;
        }
        static string RivalPrompt(GameState s, Competitor c)
        {
            var a = c.ai; var w = s.aiw; var top = Top(s, c.id); var sb = new System.Text.StringBuilder();
            sb.AppendLine("You are the CEO of " + c.name + ", a " + K.Arch[Mathf.Clamp(c.arch, 0, 4)] + " company in a tech-industry simulation. Decide this quarter's moves.");
            sb.AppendLine("Finances: cash " + Game.Money(c.cash) + ", debt " + Game.Money(c.debt) + ", revenue/mo " + Game.Money(c.rev) + ", profit/mo " + Game.Money(c.profit) + ", market share " + (c.share * 100).ToString("0.0") + "%, R&D " + (c.rdSpend / Mathf.Max(1, c.rev) * 100).ToString("0") + "% of revenue, loss streak " + c.loss + ".");
            sb.AppendLine("Current stances: ai_focus x" + a.shareMul.ToString("0.0") + ", price_mult x" + a.priceMul.ToString("0.00") + ", marketing x" + a.mkMul.ToString("0.0") + ". Products: " + c.products.Count + ".");
            sb.AppendLine("AI lab: stage " + a.stage + " (0 research, 1 training, 2 trained, 3 live), model quality " + top.quality.ToString("0.00") + ", users " + top.users[0].ToString("0") + "/" + top.users[1].ToString("0") + "/" + top.users[2].ToString("0") + ", model profit " + Game.Money(top.rev - top.cost) + ", lines " + (a.lines.Count + 1) + ", clusters " + a.units.ToString("0") + ", power need " + Need(s, c.id).ToString("0.0") + " of " + SiteMW(s, c.id).ToString("0.0") + " MW, datacenters " + a.sites.Count + ".");
            sb.AppendLine("World: AI revolution " + (w.revolution ? "started " + Game.MonthStr(w.month) + " by " + w.pioneerName : "has not happened") + ", waves on " + string.Join("", Array.ConvertAll(w.wave, x => x ? "1" : "0")) + ", compute shortage " + w.shortage.ToString("0.00") + ", grid price index " + w.gridIdx.ToString("0.00") + ", rivals alive " + s.comps.Count(Corp.Alive) + ".");
            sb.AppendLine("Reply with ONE JSON object only, no markdown. Omit keys you do not want to change. Keys: ai_focus (0.3-2.5 multiplier on AI R&D), price_mult (0.8-1.25), marketing (0.5-2.0), strategy (0 preview,1 freemium,2 subscription,3 enterprise,4 api,5 open-weight), model_price (0-100), build_dc (region 0 Nordics,1 Texas,2 Singapore,3 Gulf; with power_source 0 grid,1 gas,2 solar,3 nuclear and cooling 0 air,1 liquid,2 immersion), train_line (focus 0 text,1 coding,2 multimodal,3 agent: starts another model), partner (index of a rival company 0-" + (s.comps.Count - 1) + "), statement (one public sentence in your voice).");
            sb.Append("Rival indexes: " + string.Join(", ", s.comps.Where(Corp.Alive).Select(x => x.id + "=" + x.name)));
            return sb.ToString();
        }
        public static Decision ParseDecision(string reply)
        {
            if (string.IsNullOrEmpty(reply)) return null; int i = reply.IndexOf('{'), j = reply.LastIndexOf('}'); if (i < 0 || j <= i) return null;
            try { return JsonUtility.FromJson<Decision>(reply.Substring(i, j - i + 1)); } catch { return null; }
        }
        static void Decide(GameState s, System.Random r)
        {
            int m = Game.Month;
            foreach (var c in s.comps.Where(c => Corp.Alive(c) && !c.mega && m - c.ai.lastDecision >= 4 + c.id % 3).ToList()) Apply(s, c, LocalDecision(s, c, r), "rules", r);
        }

        // ---------- Gulugulu Corporation: a multinational in nearly every sector, led by Gemini ----------
        static float SectorShare(GameState s, Competitor c, int cat)
        {
            float tot = 0, own = 0; foreach (var p in Market.InCat(s, cat, null)) { tot += p.lastSold; if (p.owner == c.id) own += p.lastSold; } return tot > 0 ? own / tot : 0;
        }
        static Decision LocalMega(GameState s, Competitor c, System.Random r)
        {
            var d = LocalDecision(s, c, r); var a = c.ai; var w = s.aiw; var top = Top(s, c.id); int m = Game.Month;
            if (m >= a.planUntil)   // the plan has run out: set a new direction
            {
                int weak = -1; float lo = 9; for (int cat = 0; cat < 9; cat++) { float sh = SectorShare(s, c, cat); if (sh < lo && Defs.C[cat].demand > 0) { lo = sh; weak = cat; } }
                d.horizon_weeks = 8; d.sector_push = weak >= 0 && r.NextDouble() < .6 ? weak : -1;
                d.vision = !w.revolution ? "Build the strongest AI foundation across every Gulugulu product line" : top.stage < 3 ? "Ship the flagship Gulugulu model and own the AI platform" : s.sentiment > -2f && lo < .2f ? "Close the gap in " + (weak >= 0 ? Defs.C[weak].name : "our weakest sector") + " while scaling AI everywhere" : "Defend leadership and integrate AI into every product";
                var prey = s.comps.Where(x => Corp.Alive(x) && !x.mega && x.ai.stage >= 1 && x.cash < c.cash * .05f).OrderByDescending(x => x.ai.valid).FirstOrDefault(); if (w.revolution && prey != null && r.NextDouble() < .15) d.acquire = prey.id;
                d.statement = "Gulugulu plan: " + d.vision;
            }
            return d;
        }
        static string MegaPrompt(GameState s, Competitor c)
        {
            var a = c.ai; var sb = new System.Text.StringBuilder();
            sb.AppendLine("You are Gemini, the CEO of Gulugulu Corporation: a multinational with enormous resources and products in nearly every technology sector (chips, memory, storage, phones, laptops, operating systems, AI models, cloud). You act twice a month. Each turn you set the direction for the coming weeks, and your plan persists until your next turn, so stay consistent unless the situation changed.");
            sb.AppendLine("Previous plan: " + (a.plan.Length > 0 ? a.plan + " (runs until " + Game.MonthStr(a.planUntil) + ")" : "none yet") + ". Your last statement: " + a.lastStatement);
            sb.Append("Your market share by sector: "); for (int cat = 0; cat < 9; cat++) sb.Append(Defs.C[cat].name + " " + Mathf.Round(SectorShare(s, c, cat) * 100) + "%, "); sb.AppendLine();
            sb.AppendLine("The player's company: share " + Mathf.Round(Market.PlayerShareTotal(s) * 100) + "% overall, AI stage " + s.me.stage + ", brand " + s.brand.ToString("0") + ".");
            string rp = RivalPrompt(s, c); int nl = rp.IndexOf('\n'); sb.Append(rp.Substring(nl + 1));
            sb.AppendLine(); sb.Append("Extra keys for you: vision (one sentence: the direction you are setting), horizon_weeks (2-26: how long this plan should stand), sector_push (0-8: category index to launch a stronger product in now: " + string.Join(", ", Enumerable.Range(0, 9).Select(i => i + "=" + Defs.C[i].name)) + "), acquire (index of a rival to buy if you can afford it).");
            return sb.ToString();
        }
        // twice a month: Gemini reads the situation and plans; without a key (or when busy) the offline management rules plan instead
        public static void Gulugulu(GameState s)
        {
            var c = s.comps.Find(x => x.mega); if (c == null || !Corp.Alive(c)) return; c.ai.decisions++; int m = Game.Month; var r = Game.Rng();
            if (Gemini.RivalsOn && Gemini.Ready()) { var cc = c; Gemini.Ask(MegaPrompt(s, cc), reply => { var d = ParseDecision(reply); var gs = Game.S; if (gs == null || !Corp.Alive(cc)) return; var rr = new System.Random(gs.seed ^ gs.day ^ 77); Apply(gs, cc, d ?? LocalMega(gs, cc, rr), d != null ? "Gemini" : "rules", rr); }, 600); }
            else Apply(s, c, LocalMega(s, c, r), "rules", r);
        }

        // ---------- monthly simulation ----------
        public static float Cap(GameState s, int id) { var a = Get(s, Own(id)); return Mathf.Max(5000f, (a.servers + .4f * a.units) * PowerFrac(s, id) * 80000f * (1f + .4f * Pillars(s, id)[5])); }   // owner-wide serving capacity in 7B-model user equivalents
        public static float CapFor(GameState s, int id) { var a = Get(s, id); return Cap(s, id) / Mathf.Pow(Mathf.Max(.02f, Active(a.mN, a.mArch, a.mPrec)), .8f); }

        public static void Month(GameState s, System.Random r, out float pRev, out float pCost)
        {
            var w = s.aiw; pRev = pCost = 0; var ids = Ids(s).ToList(); UnlockCheck(s);
            // global compute market: demand from every company's clusters vs. a slowly growing, lagging supply
            w.demand = ids.Sum(i => Get(s, i).units + .8f * Get(s, i).servers); w.supply += w.supply * .012f + Mathf.Max(0, w.demand * 1.1f - w.supply) * .05f; w.shortage = w.demand / w.supply;
            float elec = 1f + .3f * Mathf.Clamp(w.shortage, 0, 2);
            w.gridDemand = ids.Sum(i => { var g = Get(s, i); return g.units * MwPerUnit + g.servers * MwPerServer; }); w.gridMW += w.gridMW * .01f + Mathf.Max(0, w.gridDemand * 1.2f - w.gridMW) * .04f; w.gridIdx = 1f + 1.2f * Mathf.Max(0, w.gridDemand / w.gridMW - .5f);
            if (w.gridIdx > 1.4f && s.aiw.revolution && (Game.Month + 3) % 9 == 0) Pulse.Voice("Business Owner", "Electricity for data centers is now a bottleneck: grid prices are up " + Mathf.Round((w.gridIdx - 1f) * 100) + "%.", -.5f);
            foreach (var x in s.sites) if (x.buildLeft > 0 && --x.buildLeft <= 0) { Game.Say(x.name + " is online: " + x.mw.ToString("0") + " MW"); Pulse.News(s.company + " opened a " + x.mw.ToString("0") + " MW datacenter (" + SourceName[x.source].ToLower() + ")."); }
            foreach (var c in s.comps) if (Corp.Alive(c)) foreach (var x in c.ai.sites) if (x.buildLeft > 0 && --x.buildLeft <= 0) Pulse.News(c.name + " opened a " + x.mw.ToString("0") + " MW datacenter in " + RegionName[x.region].Split(' ')[0] + ".");
            foreach (int id in ids)
            {
                var a = Get(s, id); float opex = PowerCost(s, id) + a.units * 6000f + a.servers * 3000f + Lines(s, id).Count(l => Get(s, l).stage == 3 && Get(s, l).devTools) * 30000f;
                float rent = Lines(s, id).Any(l => Get(s, l).trainLeft > 0) ? 0 : a.units * PowerFrac(s, id) * .85f * RentPrice(s) * Mathf.Min(1f, w.shortage * 1.3f);
                if (id < 0) { pRev += rent; pCost += opex; } else s.comps[id].cash += rent - opex;
                foreach (int l in Lines(s, id).ToList()) { var ln = Get(s, l); if (ln.trainLeft > 0 && --ln.trainLeft <= 0) Finish(s, l, r); }
            }
            if (s.me.distillLeft > 0 && --s.me.distillLeft <= 0) { s.me.distilled = true; Game.Say("Distilled on-device edition ready"); Pulse.News(s.company + " distilled a compact on-device model."); }
            { bool od; int src; ModelQ(s, out od, out src); var tm = Top(s, -1); float k = tm.stage == 3 ? Mathf.Pow(Mathf.Max(.02f, Active(tm.mN, tm.mArch, tm.mPrec)), .8f) : 1f;
              foreach (var p in s.products) if ((p.ai > 0 || p.feats.Count > 0) && p.state == (int)PState.OnMarket)
              {
                  foreach (int fid in p.feats) { var f = s.features.Find(x => x.id == fid); if (f == null) continue; if (f.tier == 1) pCost += p.lastSold * 18f * .5f * k * f.depth; if (src >= 0 && f.tier <= 2) { float fr = p.lastSold * (f.tier == 2 ? 5f : 3f) * f.depth; pCost += fr; s.comps[src].cash += fr; } if (f.cap == 6 && s.me.mAlign < .6f && r.NextDouble() < .05 * f.depth) { s.brand = Mathf.Max(0, s.brand - 3f); s.rep = Mathf.Max(0, s.rep - 2f); Pulse.Voice("Tech Journalist", p.name + "'s " + f.name + " gave unsafe health advice. Regulators are asking questions.", -.8f); } }
                  if (p.ai == 1) pCost += p.lastSold * 18f * .5f * k;                       // cloud assistant: every active device keeps costing inference
                  if (src >= 0 && p.ai >= 1 && p.ai <= 2) { float roy = p.lastSold * (p.ai == 2 ? 5f : 3f); pCost += roy; s.comps[src].cash += roy; }   // licensed model: royalty per device to the rival
              } }
            foreach (var c in s.comps.ToList()) if (Corp.Alive(c)) Rival(s, c, r);
            Serve(s, r, ref pRev, ref pCost);
            World(s, r); Decide(s, r);
        }

        static void Finish(GameState s, int id, System.Random r)
        {
            var a = Get(s, id); a.trainLeft = 0; string who = Name(s, id); float L = a.tLoss + .02f * Research.Gauss(r), q = QFromLoss(s, id, L, a.tFocus, false, a.tAlign);
            Pulse.Voice("AI Researcher", who + " trained a " + (Mathf.Pow(10f, a.tN) / 1e9f).ToString("0") + "B-parameter " + (a.tArch == 1 ? "mixture-of-experts " : a.tArch == 2 ? "state-space " : "") + "model: final loss " + L.ToString("0.00") + ", quality " + q.ToString("0.00") + ".", q >= .9f ? .3f : -.3f);
            if (q >= .9f)
            {
                bool first = a.stage == 1; if (first) a.stage = 2; a.quality = q; a.mN = a.tN; a.mArch = a.tArch; a.mPrec = a.tPrec; a.mAlign = a.tAlign; a.mFocus = a.tFocus; a.gen++;
                if (id < 0) { Game.Say(first ? "Training complete: loss " + L.ToString("0.00") + ", quality " + q.ToString("0.00") + ". Choose a release strategy in AI Lab." : "Next-gen model ready: quality " + q.ToString("0.00")); Pulse.News(who + " finished training a " + (q > 1.2f ? "remarkable" : "capable") + " model."); }
            }
            else { a.stage = a.stage == 1 ? 0 : a.stage; a.inv[0] += .1f; if (id < 0) { Game.Say("Training run underperformed (loss " + L.ToString("0.00") + ", quality " + q.ToString("0.00") + "). The lessons raised your architecture knowledge; try a bigger model or more data."); Pulse.News(who + " reported a failed training run."); } }
        }

        // rival decisions: invest, train, release, adapt, refresh
        static void Rival(GameState s, Competitor c, System.Random r)
        {
            var a = c.ai; int ar = Mathf.Clamp(c.arch, 0, 4); var w = s.aiw; int m = Game.Month; RivalSite(s, c, r);
            float extra = a.startup && a.stage == 0 ? Mathf.Max(0, c.cash) * .03f : 0; c.cash -= extra;
            float budget = Mathf.Min(c.rdSpend * ShareOf(s, c), Mathf.Max(0, c.cash) * .25f) * CostScale + extra;
            if (budget > 0 && (a.stage == 0 || a.overload > .1f || a.stage == 3)) Invest(s, c, budget, r);
            if (a.stage == 0 && Ready(s, c.id) && r.NextDouble() < .5) RivalTrain(s, c, r);
            foreach (int lid in Lines(s, c.id).ToList())
            {
                var mdl = Get(s, lid);
                if (mdl.stage == 2)
                {
                    bool wait = !w.revolution && ((c.mega && mdl.quality < 1.4f) || (ar == 4 && m < 60) || (ar == 0 && mdl.quality < 1.2f) || (ar == 1 && mdl.quality < 1.05f));
                    if (!wait)
                    {
                        mdl.strategy = ar == 3 ? (w.revolution ? 1 : (r.NextDouble() < .25 ? 5 : 0)) : ar == 2 ? 1 : ar == 1 ? 2 : ar == 0 ? (w.revolution && r.NextDouble() < .4 ? 5 : 4) : (w.revolution ? 1 : 3);
                        mdl.audience = mdl.strategy == 4 ? 1 : mdl.strategy == 3 ? 2 : 0; mdl.avail = 2; mdl.api = mdl.strategy >= 3; mdl.devTools = ar != 0; mdl.limit = .6f; mdl.price = new[] { 0f, 20f, 20f, 20f, 20f, 0f }[mdl.strategy] * (ar == 1 ? 1.4f : 1f);
                        mdl.name = c.name.Split(' ')[0] + " " + Suffix[(c.id + mdl.gen + LineIdx(lid) * 2) % Suffix.Length]; Release(s, lid);
                    }
                }
                else if (mdl.stage == 3)
                {
                    float profit = mdl.rev - mdl.cost; mdl.loss = profit < 0 ? mdl.loss + 1 : 0;
                    if (mdl.loss >= 6 && mdl.strategy < 2 && (mdl.cost - mdl.rev > c.cash * .03f || mdl.cost - mdl.rev > c.rev * .2f)) { mdl.strategy = 2; mdl.price = 20; mdl.loss = 0; }
                    else if (mdl.loss >= 12 && mdl.strategy != 5 && (mdl.cost - mdl.rev > c.cash * .02f || mdl.cost - mdl.rev > c.rev * .15f)) { Sunset(s, lid); mdl.loss = 0; }
                    else if (m - mdl.lastTrain >= 24 && mdl.trainLeft <= 0 && c.cash > TrainCost(s, c.id) * 4 && r.NextDouble() < .15) RivalTrain(s, c, r, lid);
                    if (w.wave[3] && !mdl.onDevice && c.products.Any(x => x.cat == (int)Cat.Phone || x.cat == (int)Cat.Laptop) && r.NextDouble() < .06) { mdl.onDevice = true; Pulse.News(c.name + " shipped an on-device edition of " + mdl.name + " for its phones and laptops."); }
                }
            }
            // a successful lab opens another model line (a different focus), more often when it is rich
            if (a.stage == 3 && c.cash > TrainCost(s, c.id) * 8 && r.NextDouble() < .012 / (1 + a.lines.Count)) { var ln = new AiCo { price = 20, strategy = 1, avail = 2, limit = .6f }; a.lines.Add(ln); RivalTrain(s, c, r, LineId(c.id, a.lines.Count)); if (ln.trainLeft <= 0) a.lines.Remove(ln); else Pulse.News(c.name + " started training a second model line."); }
        }

        static void Invest(GameState s, Competitor c, float budget, System.Random r)
        {
            var a = c.ai; var p = Pillars(s, c.id); var wt = new float[6]; float sum = 0; float openBoost = s.aiw.revolution && s.comps.Any(x => x.ai.stage == 3 && x.ai.strategy == 5) ? 1.15f : 1f;
            for (int k = 0; k < 6; k++)
            {
                wt[k] = Mathf.Max(.02f, Th[k] * 1.15f - p[k]) * ((a.path == 0 && (k == 2 || k == 5)) || (a.path == 1 && k == 1) || (a.path == 2 && (k == 0 || k == 3 || k == 4)) ? 1.4f : 1f);
                if (a.stage == 2 || a.overload > .05f) wt[k] *= k == 5 ? 4f : .2f; sum += wt[k];
            }
            a.valid += budget / 6e6f;
            for (int k = 0; k < 6; k++)
            {
                float sp = budget * wt[k] / sum * a.eff * openBoost / (1f + .3f * p[k]);
                switch (k) { case 0: a.inv[0] += sp / 55e6f; break; case 1: a.inv[1] += sp / 45e6f; break; case 2: a.units += sp / UnitCost(s, c.id); break; case 3: a.inv[3] += sp / 45e6f; break; case 4: a.inv[4] += sp / 40e6f; break; default: a.servers += sp / ServerCost; break; }
            }
        }

        // appeal of one released model per customer segment (consumers, developers, enterprises)
        public static float[] Appeal(GameState s, int id, AiCo m)
        {
            float q = Qe(s, m) * (m.onDevice ? .85f : 1f), brand = id < 0 ? .5f + .5f * s.brand / 100f : .5f + Mathf.Min(.5f, s.comps[Own(id)].reach * 4f); var lat = RegionLatency(s, id);
            float lim = .6f + .4f * m.limit, rel = 1f / (1f + 1.5f * m.overload); var ap = new float[3]; var T = Acc[m.strategy];
            for (int k = 0; k < 3; k++)
            {
                float dev = k == 1 ? ((m.strategy >= 4 || m.api ? 1f : .35f) * (m.devTools ? 1.25f : 1f)) : 1f;
                ap[k] = Mathf.Pow(q, 3f) * T[k] * dev * Ease[m.strategy] * lim * brand * Mathf.Exp(Net.Appeal(s, Own(id))) * Coverage(s, id, m.avail, k, lat) * rel / (1f + Mathf.Pow(m.price * PriceMul[k] / PriceRef[k], 1.6f)) * AudM[m.audience][k] * (1f + (FocusM[m.mFocus][k] - 1f) * (s.aiw.wave[FocusWave[m.mFocus]] ? 1f : .3f));
            }
            return ap;
        }
        static float Pool(GameState s, int k)
        {
            var w = s.aiw.wave; float v = PoolBase[k] * (1f + .05f * Calc.Yrs(s));
            return k == 0 ? v * (w[1] ? 1.6f : 1f) * (w[4] ? 1.3f : 1f) : k == 1 ? v * (w[2] ? 1.5f : 1f) : v * (w[2] ? 2.5f : 1f);
        }
        static float Interest(GameState s, AiCo a) { float i = .02f + .98f * a.buzz / (a.buzz + 6f); return s.aiw.revolution ? Mathf.Max(i, .55f * s.aiw.hype) : i; }

        static void Serve(GameState s, System.Random r, ref float pRev, ref float pCost)
        {
            var live = LiveLines(s).ToList(); if (live.Count == 0) return;
            var ap = live.ToDictionary(i => i, i => Appeal(s, i, Get(s, i))); var tot = new float[3]; foreach (var kv in ap) for (int k = 0; k < 3; k++) tot[k] += kv.Value[k];
            float elec = 1f + .3f * Mathf.Clamp(s.aiw.shortage, 0, 2); var w = s.aiw; var load = new Dictionary<int, float>();
            foreach (int id in live)   // every model line grows toward its share of the market; they all draw on the owner's one set of servers
            {
                var a = Get(s, id); float interest = Interest(s, a);
                for (int k = 0; k < 3; k++) a.users[k] += (Pool(s, k) * interest * ap[id][k] / (tot[k] + .6f) - a.users[k]) * .35f;
                load[id] = (a.users[0] + 8f * a.users[1] + 150f * a.users[2]) * Mathf.Pow(Mathf.Max(.02f, Active(a.mN, a.mArch, a.mPrec)), .8f);
            }
            foreach (var g in live.GroupBy(Own))
            {
                float need = g.Sum(i => load[i]), cap = Cap(s, g.Key);
                foreach (int id in g) { var a = Get(s, id); if (need > cap) { float f = cap / need; for (int k = 0; k < 3; k++) a.users[k] *= f; a.overload = Mathf.Lerp(a.overload, need / cap - 1f, .5f); } else a.overload *= .6f; }
            }
            foreach (int id in live)
            {
                var a = Get(s, id); int o = Own(id);
                float arpuMul = w.wave[3] ? 1.6f : 1f, ent = a.users[2] * a.price * 75f * EntPay[a.strategy] * arpuMul;
                a.rev = a.users[0] * ConsConv[a.strategy] * a.price + a.users[1] * a.price * 3f * DevPay[a.strategy] + ent;
                var p = Pillars(s, id); a.cost = ((a.onDevice ? .1f : 1f) * a.users[0] + 6f * a.users[1] + 120f * a.users[2]) * 1.8f * Mathf.Pow(Mathf.Max(.02f, Active(a.mN, a.mArch, a.mPrec)), .8f) / (1f + .6f * (p[3] + p[5]) / 2f) * (.4f + .6f * a.limit) * CostMul[a.strategy] * elec;
                float lu = a.users[0] + 3f * a.users[1] + 20f * a.users[2]; a.buzz = a.buzz * .9f + lu / 4e4f * Att[a.strategy] * Qe(s, a) * .1f;
                if (o < 0) { pRev += a.rev; pCost += a.cost; } else s.comps[o].cash += a.rev - a.cost;
                if (a.overload > .3f && (Game.Month + o + 1) % 6 == 0) Chorus(s, r, "outage", Name(s, id), a.name, 0);
                if (a.mAlign < .3f && r.NextDouble() < .04) { a.buzz += 1f; if (o < 0) { s.brand = Mathf.Max(0, s.brand - 4f); s.sentiment = Mathf.Max(-1f, s.sentiment - .2f); } Pulse.Voice("Tech Journalist", Name(s, id) + "'s " + a.name + " produced harmful output and regulators are asking questions.", -.7f); }   // too little alignment effort bites
                if (!w.revolution && a.buzz >= 10f && lu >= 150000f && Game.Month - a.releaseMonth >= 2) Trigger(s, r, id, lu);
            }
        }

        static void Trigger(GameState s, System.Random r, int id, float users)
        {
            Sfx.Play("stinger"); var w = s.aiw; var a = Get(s, id); w.revolution = true; w.pioneer = Own(id); w.month = Game.Month; w.pioneerName = Name(s, id); w.product = a.name; w.hype = 1f; w.wave[0] = true; w.waveMonth = Game.Month;
            Hist(s, "THE GENERATIVE AI REVOLUTION: " + w.pioneerName + "'s " + a.name + " (" + Strat[a.strategy] + ") reached " + Mathf.Round(users / 1000f) + "k active users. The industry will never be the same.");
            Chorus(s, r, "revolution", w.pioneerName, a.name, users); if (id < 0) s.brand = Mathf.Min(100, s.brand + 15);
        }

        // hype, waves, price/demand effects of the AI boom, long-term evolution
        static void World(GameState s, System.Random r)
        {
            var w = s.aiw; var live = LiveLines(s).ToList(); int m = Game.Month;
            float loc = live.Count > 0 ? live.Max(i => Interest(s, Get(s, i))) : 0; w.hype = w.revolution ? Mathf.Max(w.hype * .97f, loc * .9f) : loc * .6f;
            if (w.revolution)
            {
                Func<bool> gap = () => m - w.waveMonth >= 9;   // adoption needs time to spread between waves
                // new waves emerge from real capability: no calendar unlocks
                Func<Func<int, float>, float> best = f => live.Count == 0 ? 0 : live.Max(f); Func<int, float[]> P = i => Pillars(s, i);
                Func<Func<int, float>, int> lead = f => live.OrderByDescending(f).First();
                Func<int, bool> shipped = f => live.Any(i => Get(s, i).mFocus == f && Qe(s, Get(s, i)) >= .9f);
                if (gap() && !w.wave[1] && shipped(2) && best(i => Mm(s, i)) >= .9f) Emerge(s, r, 1, lead(i => Mm(s, i)));
                if (gap() && !w.wave[2] && w.wave[1] && shipped(1) && best(i => Mathf.Sqrt(P(i)[0] * P(i)[4])) >= 1.15f && live.Sum(i => Get(s, i).users[2]) >= 1500) Emerge(s, r, 2, lead(i => Mathf.Sqrt(P(i)[0] * P(i)[4])));
                if (gap() && !w.wave[3] && w.wave[2] && shipped(3) && best(i => Agent(s, i)) >= 1.3f && live.Sum(i => Get(s, i).users[1]) >= 40000) Emerge(s, r, 3, lead(i => Agent(s, i)));
                if (gap() && !w.wave[4] && w.wave[3] && live.Any(i => Get(s, i).onDevice) && DeviceBest(s) >= 1.1f) Emerge(s, r, 4, lead(i => P(i)[3]));
            }
            if (w.revolution && w.shortage > 1.15f && m - w.lastNews >= 6) { w.lastNews = m; Chorus(s, r, "shortage", w.pioneerName, "", w.gpuIdx); if (w.shortage > 1.4f) Chorus(s, r, "cost", "", "", 1f + .3f * Mathf.Clamp(w.shortage, 0, 2)); }
            // price and demand pressure on the consumer hardware market
            s.mods.RemoveAll(x => x.ai); float h = Hype(s), pull = Mathf.Clamp(w.shortage, 0, 2.5f) * h, tight = Mathf.Clamp(w.shortage - .8f, 0, 2) * h;
            Action<string, float> M = (k, v) => { if (Mathf.Abs(v - 1f) > .005f) s.mods.Add(new Modifier { key = k, value = v, monthsLeft = 2, ai = true }); };
            M("demand1", 1f + .45f * pull); M("demand2", 1f + .35f * pull); M("demand3", 1f + .25f * pull); M("demand0", 1f + .12f * pull); M("demand5", 1f + .12f * pull);
            if (w.wave[4]) { M("demand6", 1.2f); M("demand7", 1.2f); }
            M("fab", 1f + .25f * tight); M("mem", 1f + .35f * tight); M("salary", w.revolution ? 1f + .5f * h : 1f); w.gpuIdx = Calc.Mod(s, "fab") * Calc.Mod(s, "demand1");
        }

        static void Emerge(GameState s, System.Random r, int k, int id) { s.aiw.wave[k] = true; s.aiw.waveMonth = Game.Month; Hist(s, Wave[k] + " emerges, led by " + Name(s, id) + "."); Chorus(s, r, "wave", Name(s, id), Wave[k], 0); }
        public static float Mm(GameState s, int id) { var p = Pillars(s, id); return .4f * p[0] + .3f * p[1] + .3f * Lv(s, id, Domain.Optics, P.Perf) * 2f; }
        public static float Agent(GameState s, int id) { var p = Pillars(s, id); return (p[0] + 1.25f * p[4] + 1.25f * p[5]) / 3.5f; }
        static float DeviceBest(GameState s)
        {
            float y = Calc.Yrs(s), b = 0; foreach (var p in Market.InCat(s, (int)Cat.Phone, null).Concat(Market.InCat(s, (int)Cat.Laptop, null))) b = Mathf.Max(b, p.st.eff / Calc.EffRef(1, y)); return b;
        }
        // on-device AI: once AI Everywhere emerges, efficient phones and laptops are more attractive
        public static float Device(GameState s, Product p, int seg)
        {
            if (p.owner < 0) return Bonus(s, p);
            if (p.cat != (int)Cat.Phone && p.cat != (int)Cat.Laptop) return 0f; var a = Top(s, p.owner); float own = a.stage == 3 && a.onDevice ? 1f : (s.aiw.wave[4] ? .35f : 0f);   // your own on-device model sells your devices
            return own * Mathf.Clamp(.3f * Market.Q(p.st.eff, Calc.EffRef(seg, Calc.Yrs(s))) + .1f, -.2f, .5f);
        }

        // eight separate leaderboards; there is no universal score
        public static List<KeyValuePair<int, float>> Rank(GameState s, int cat)
        {
            var res = new List<KeyValuePair<int, float>>(); float y = Calc.Yrs(s);
            foreach (int id in Ids(s))
            {
                var a = Top(s, id); var core = Get(s, id); var p = Pillars(s, id); float v = 0;
                switch (cat)
                {
                    case 0: v = p[0] * (a.quality > 0 ? a.quality : .7f); break; case 1: v = p[3]; break; case 2: v = p[5]; break; case 3: v = Mm(s, id); break;
                    case 4: { var gp = id < 0 ? s.products.Where(x => x.cat == (int)Cat.GPU && x.state == (int)PState.OnMarket) : s.comps[id].products.Where(x => x.cat == (int)Cat.GPU); v = gp.Select(x => x.st.perf / Calc.PerfRef(1, y)).DefaultIfEmpty(0).Max(); break; }
                    case 5: v = core.units + .8f * core.servers; break; case 6: v = Lines(s, id).Sum(l => Get(s, l).users[1]); break; default: v = Lines(s, id).Sum(l => Get(s, l).rev); break;
                }
                res.Add(new KeyValuePair<int, float>(id, v));
            }
            return res.OrderByDescending(x => x.Value).ToList();
        }

        public static void Absorb(Competitor buyer, Competitor t)
        {
            var b = buyer.ai; var a = t.ai; for (int k = 0; k < 6; k++) b.inv[k] = Mathf.Max(b.inv[k], .8f * a.inv[k]); b.units += .5f * a.units; b.servers += .5f * a.servers; b.eff = Mathf.Max(b.eff, .9f * a.eff); b.valid = Mathf.Max(b.valid, a.valid);
            if (a.stage >= 2 && b.stage < 2) { b.stage = 2; b.quality = a.quality * .9f; } b.lines.AddRange(a.lines); t.ai = new AiCo();
        }

        // yearly: funding for promising startups, architecture breakthroughs, power and data bottlenecks
        public static void Year(GameState s, System.Random r)
        {
            foreach (var c in s.comps) if (Corp.Alive(c) && c.ai.startup && c.ai.stage == 0 && c.ai.eff > 1.3f && c.cash < 3e7f) c.cash += 5e6f * c.ai.eff;
            if (!s.aiw.revolution) return;
            var live = Ids(s).ToList(); var lead = live.OrderByDescending(i => Pillars(s, i)[3]).First(); Get(s, lead).inv[0] += .1f;
            Hist(s, Name(s, lead) + " unveiled a more efficient model architecture.");
        }
    }
}
