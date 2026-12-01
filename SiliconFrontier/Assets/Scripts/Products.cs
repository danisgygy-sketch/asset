using System;
using System.Collections.Generic;
using UnityEngine;

namespace SF
{
    // Pure formulas: spec + technologies + parts -> product stats. Same code scores player and AI products.
    public static class Calc
    {
        static float Pw(float x, float e) { return Mathf.Pow(Mathf.Max(x, 0.0001f), e); }
        static float Mx(float a, float b) { return Mathf.Max(a, b); }
        static float Cl(float v, float a, float b) { return Mathf.Clamp(v, a, b); }
        static float L2(float x) { return Mathf.Log(Mathf.Max(x, 0.0001f), 2f); }

        public static float Yrs(GameState s) { return s.day / 360f; }
        public static float PerfRef(int seg, float yrs) { return 100f * K.SegPerf[seg] * Mathf.Pow(1.22f, yrs); }
        public static float FeatRef(int seg, float yrs) { return 100f * Mathf.Pow(K.SegPerf[seg], .6f) * Mathf.Pow(1.12f, yrs); }
        public static float EffRef(int seg, float yrs) { return 100f * Mathf.Pow(K.SegPerf[seg], .3f) * Mathf.Pow(1.15f, yrs); }
        public static float PriceRef(int cat, int seg) { return Defs.C[cat].priceRef * K.SegPrice[seg]; }

        public static float Mod(GameState s, string key)
        {
            float v = 1f; foreach (var m in s.mods) if (m.key == key) v *= m.value; return v;
        }

        public static float Reach(float brand) { return .004f + .55f * Mathf.Pow(Mathf.Clamp01(brand / 100f), 1.6f); }

        public static float Complexity(int cat, float[] spec)
        {
            var f = Defs.C[cat].fields; float t = 0;
            for (int i = 0; i < f.Length; i++) t += Mathf.InverseLerp(f[i].min, f[i].max, spec[i]);
            return t / f.Length;
        }

        public static float Rel(Product p) { return Mathf.Clamp(p.st.rel * (1f - .8f * p.defects), 5, 99); }

        public static Stats MarketPart(GameState s, Cat c, float tier, Cat host)
        {
            float y = Yrs(s), pm = 100f * Mathf.Pow(1.22f, y);
            float perf = pm * Mathf.Lerp(.45f, 2f, tier), r = perf / pm;
            var st = new Stats { perf = perf, rel = 78 + 12 * tier, eff = 100f * Mathf.Lerp(.6f, 1.5f, tier) * Mathf.Pow(1.15f, y), feat = 100f * Mathf.Lerp(.6f, 1.6f, tier) * Mathf.Pow(1.12f, y) };
            float idx = (c == Cat.RAM || c == Cat.Storage) ? Mod(s, "mem") : Mod(s, "fab");
            st.cost = Defs.C[(int)c].priceRef * .42f * Mathf.Pow(r, 1.15f) * idx / Mathf.Pow(1.03f, y);
            bool ph = host == Cat.Phone;
            switch (c)
            {
                case Cat.CPU: st.power = 20f * Pw(r, .9f) / Mathf.Pow(1.1f, y); break;
                case Cat.GPU: st.power = 42f * Pw(r, .9f) / Mathf.Pow(1.1f, y); break;
                case Cat.RAM: st.cap = ph ? Mathf.Lerp(4, 16, tier) : Mathf.Lerp(8, 64, tier); st.feat = 100f * Pw(st.cap / 8f, .5f); st.power = st.cap * .35f; break;
                case Cat.Storage: st.cap = ph ? Mathf.Lerp(64, 1024, tier) : Mathf.Lerp(256, 4096, tier); st.feat = 100f * Pw(st.cap / 512f, .5f); st.power = 2; break;
                case Cat.Battery: st.cap = ph ? Mathf.Lerp(10, 28, tier) : Mathf.Lerp(35, 95, tier); st.cost = st.cap * .2f + 6; break;
                case Cat.OS: st.perf = 100f * Mathf.Lerp(.7f, 1.6f, tier) * Mathf.Pow(1.1f, y); st.cost = 8 + tier * 10; break;
            }
            return st;
        }

        public static Stats Part(GameState s, PartRef pr, Cat c, Cat host, out bool own)
        {
            own = false;
            if (pr.pid == -2) return new Stats { perf = 0, feat = 0, eff = 100, rel = 90, cost = 0, power = 0 };
            if (pr.pid >= 0) { var p = s.products.Find(x => x.id == pr.pid); if (p != null) { own = true; return p.st; } }
            return MarketPart(s, c, pr.tier, host);
        }

        public static float Eco(GameState s, bool ownOS) { return ownOS ? Mathf.Min(.25f, s.osBase[0] / 1.5e6f * .25f) * (s.focus == 4 ? 1.5f : 1f) : 0; }

        public static void Compute(GameState s, Product p)
        {
            var d = Defs.C[p.cat]; var sp = p.spec; var st = new Stats(); Cat cat = (Cat)p.cat;
            Func<int, P, float> X = (i, q) => (i * 6 + (int)q < p.fx.Length) ? p.fx[i * 6 + (int)q] : 0f;
            var pt = new Stats[d.parts.Length]; bool ownOS = false;
            for (int i = 0; i < pt.Length; i++) { bool o; pt[i] = Part(s, p.parts[i], d.parts[i], cat, out o); if (d.parts[i] == Cat.OS && o) ownOS = true; }
            float eco = Eco(s, ownOS); float fab = Mod(s, "fab"), mem = Mod(s, "mem");
            switch (cat)
            {
                case Cat.CPU:
                {
                    float cores = sp[0], clk = sp[1], cache = sp[2];
                    float ipc = Mx(.3f, 1 + .6f * X(1, P.Perf) + .2f * X(0, P.Perf));
                    float perf = Pw(cores, .8f) * clk * ipc * (1 + .06f * L2(cache) * (1 + .2f * X(1, P.Band))) * 10f / 1.07f;
                    float pow = (cores * Pw(clk, 2.3f) * .45f + cache * .05f + 4f) * .9f / Mx(.4f, 1 + .5f * X(0, P.Eff) + .4f * X(1, P.Eff));
                    float area = (cores * 8 + cache * .9f + 40) / Mx(.4f, 1 + .5f * X(0, P.Dens) + .1f * X(1, P.Dens));
                    float yld = Mathf.Exp(-area / (400f * Mx(.3f, 1 + .6f * X(0, P.Rel) + .2f * X(1, P.Rel))));
                    float capw = 95f * Mx(.3f, 1 + .5f * (X(0, P.Therm) + X(1, P.Therm)));
                    if (pow > capw) perf *= Pw(capw / pow, .7f);
                    st.perf = perf; st.power = pow; st.cost = (area * .35f / yld + 4f) * fab;
                    st.rel = 100f * Cl(.80f + .05f * (X(0, P.Rel) + X(1, P.Rel)) + .1f * X(0, P.Therm) - .04f * Mx(0, clk - 4f) * (1 - .3f * (X(0, P.Therm) + X(1, P.Therm))), .3f, .99f);
                    st.feat = Mx(20, 100f * (1 + .2f * L2(cores / 4f) + .1f * L2(cache / 8f)));
                    st.eff = 100f * (perf / pow) / 5f;
                    st.info = "TDP " + pow.ToString("0") + "W · die " + area.ToString("0") + "mm² · yield " + (yld * 100).ToString("0") + "%" + (pow > capw ? " · THROTTLES" : "");
                    break;
                }
                case Cat.GPU:
                {
                    float units = sp[0], clk = sp[1], vram = sp[2], bus = sp[3];
                    float comp = units * clk * Mx(.3f, 1 + .7f * X(1, P.Perf) + .2f * X(0, P.Perf)) * 4.2f;
                    float bw = bus / 8f * 6f * Mx(.3f, 1 + .8f * X(2, P.Band));
                    float bwcap = bw * Mx(.3f, 1 + .5f * X(1, P.Band)) * 1.1f;
                    float perf = Mathf.Min(comp, bwcap); bool bwLim = bwcap < comp;
                    perf *= Pw(Mathf.Min(1f, vram / (2f + perf / 40f)), .4f);
                    float pow = (units * Pw(clk, 2.2f) * .55f + 8f) / Mx(.4f, 1 + .5f * X(0, P.Eff) + .4f * X(1, P.Eff)) + vram * 1.2f / Mx(.5f, 1 + .4f * X(2, P.Eff)) + bus * .04f;
                    float area = (units * 2.2f + bus * .15f + 30f) / Mx(.4f, 1 + .5f * X(0, P.Dens));
                    float yld = Mathf.Exp(-area / (350f * Mx(.3f, 1 + .6f * X(0, P.Rel) + .2f * X(1, P.Rel))));
                    float capw = 250f * Mx(.3f, 1 + .5f * (X(0, P.Therm) + X(1, P.Therm)));
                    if (pow > capw) perf *= Pw(capw / pow, .7f);
                    st.perf = perf; st.power = pow; st.cap = vram;
                    st.cost = (area * .4f / yld + vram * 6f * mem / Mx(.5f, 1 + .3f * X(2, P.Dens)) + 12f + bus * .05f * fab);
                    st.rel = 100f * Cl(.80f + .05f * (X(0, P.Rel) + X(1, P.Rel)) + .08f * X(0, P.Therm) - .03f * Mx(0, clk - 2.2f), .3f, .99f);
                    st.feat = 100f * Pw(vram / 6f, .3f); st.eff = 100f * (perf / pow) / 2.4f;
                    st.info = "TDP " + pow.ToString("0") + "W · die " + area.ToString("0") + "mm² · " + (bwLim ? "BANDWIDTH-LIMITED" : "compute-limited") + (pow > capw ? " · THROTTLES" : "");
                    break;
                }
                case Cat.RAM:
                {
                    float cap = sp[0], spd = sp[1];
                    st.perf = 100f * Pw(spd / 3200f, .7f) * Pw(cap / 8f, .35f) * Mx(.3f, 1 + .5f * X(0, P.Perf) + .3f * X(0, P.Band));
                    st.power = cap * .35f * Pw(spd / 3200f, 1.5f) / Mx(.4f, 1 + .5f * X(0, P.Eff));
                    st.cost = cap * 3.2f * mem * Pw(spd / 3200f, .5f) / Mx(.5f, 1 + .3f * X(0, P.Dens)) + 3f;
                    st.rel = 100f * Cl(.9f + .05f * X(0, P.Rel) - .03f * Mx(0, spd / 3200f - 2f), .3f, .99f);
                    st.feat = 100f * Pw(cap / 8f, .5f); st.cap = cap; st.eff = 100f * (st.perf / st.power) / (100f / 2.8f);
                    st.info = cap.ToString("0") + " GB @ " + spd.ToString("0") + " MT/s · " + st.power.ToString("0.0") + "W";
                    break;
                }
                case Cat.Storage:
                {
                    float cap = sp[0], spd = sp[1];
                    st.perf = 100f * Pw(spd / 3500f, .6f) * Pw(cap / 512f, .2f) * Mx(.3f, 1 + .5f * X(0, P.Perf) + .2f * X(0, P.Band));
                    st.power = 1.5f + spd / 3500f * 2.5f / Mx(.4f, 1 + .5f * X(0, P.Eff));
                    st.cost = cap * .055f * mem / Mx(.5f, 1 + .3f * X(0, P.Dens)) + spd * .003f + 4f;
                    st.rel = 100f * Cl(.9f + .05f * X(0, P.Rel), .3f, .99f); st.feat = 100f * Pw(cap / 512f, .5f); st.cap = cap;
                    st.eff = 100f * (st.perf / st.power) / (100f / 4f);
                    st.info = cap.ToString("0") + " GB · " + spd.ToString("0") + " MB/s";
                    break;
                }
                case Cat.Battery:
                {
                    float wh = sp[0], chg = sp[1]; float dens = 250f * Mx(.4f, 1 + .6f * X(0, P.Dens) + .2f * X(0, P.Eff));
                    st.perf = 100f * Pw(chg / 30f, .5f) * Mx(.3f, 1 + .3f * X(0, P.Perf));
                    st.feat = 100f * Pw(wh / 50f, .6f); st.eff = 100f * dens / 250f; st.cap = wh;
                    st.cost = wh * .2f / Mx(.5f, 1 + .2f * X(0, P.Dens)) + chg * .08f + 3f; st.power = 0;
                    st.rel = 100f * Cl(.9f + .06f * X(0, P.Rel) - .04f * Mx(0, chg / 60f - 1f) + .03f * X(0, P.Therm), .3f, .99f);
                    st.info = wh.ToString("0") + " Wh · " + chg.ToString("0") + "W · " + (wh / dens).ToString("0.00") + " kg";
                    break;
                }
                case Cat.Board:
                {
                    float vrm = sp[0], ch = sp[1], pcie = sp[2], lay = sp[3];
                    st.perf = 100f * (.35f * vrm / 8f * Mx(.3f, 1 + .3f * X(0, P.Perf)) + .25f * ch / 2f + .3f * (pcie - 2f) / 2f + .1f * lay / 6f);
                    st.power = 3f + vrm * .4f / Mx(.4f, 1 + .4f * X(0, P.Eff));
                    st.cost = 25f + vrm * 2.2f / Mx(.5f, 1 + .2f * X(0, P.Dens)) + ch * 5f + pcie * 8f + lay * 3f;
                    st.rel = 100f * Cl(.85f + .01f * lay + .004f * vrm + .05f * X(1, P.Rel), .3f, .99f);
                    st.feat = 100f * (.5f * (pcie - 2f) / 2f + .5f * ch / 2f); st.eff = 100f * 6.2f / st.power;
                    st.info = vrm.ToString("0") + "-phase · PCIe " + pcie.ToString("0") + " · " + ch.ToString("0") + "ch";
                    break;
                }
                case Cat.Phone:
                {
                    Stats cpu = pt[0], ram = pt[1], sto = pt[2], bat = pt[3], os = pt[4];
                    float inch = sp[0], dq = sp[1], mp = sp[2], sg = sp[3];
                    float dispPerf = Mx(20, 100f * (1 + .25f * (dq - 4f)) * (1 + .5f * X(0, P.Perf)));
                    st.perf = (.6f * cpu.perf + .2f * ram.perf + .1f * sto.perf + .1f * dispPerf) * Pw(os.perf / 100f, .25f);
                    float cam = 100f * Pw(mp / 48f, .3f) * Pw(sg / 4f, .5f) * Mx(.3f, 1 + .5f * X(1, P.Perf) + .3f * X(1, P.Dens));
                    float disp = 100f * Pw(dq / 4f, .6f) * Mx(.3f, 1 + .4f * X(0, P.Perf) + .2f * X(0, P.Eff)) * Pw(inch / 6.4f, .3f);
                    float bulk = Mx(1f, bat.cap / 22f);
                    st.feat = (.35f * cam + .35f * disp + .1f * sto.feat + .2f * os.feat) * Pw(1f / bulk, .4f) * (1 + eco);
                    float avgW = (.5f + cpu.power * .045f + inch * inch * .006f * Pw(dq, .5f) / Mx(.4f, 1 + .5f * X(0, P.Eff)) + mp * .002f) / Pw(os.eff / 100f, .5f);
                    float hours = bat.cap / avgW; st.eff = 100f * hours / 10f; st.power = avgW; st.cap = bat.cap;
                    st.cost = cpu.cost + ram.cost + sto.cost + bat.cost + os.cost + inch * inch * .45f * Pw(dq, .8f) / Mx(.5f, 1 + .3f * X(0, P.Dens)) + mp * .25f + Pw(sg, 1.6f) * 3f + 38f;
                    st.rel = .97f * (cpu.rel + ram.rel + sto.rel + bat.rel) / 4f + 8f * X(0, P.Rel);
                    st.info = hours.ToString("0.0") + "h screen-on · " + inch.ToString("0.0") + "\" · " + mp.ToString("0") + "MP" + (eco > 0 ? " · ecosystem +" + (eco * 100).ToString("0") + "%" : "");
                    break;
                }
                case Cat.Laptop:
                {
                    Stats cpu = pt[0], gpu = pt[1], ram = pt[2], sto = pt[3], bat = pt[4], os = pt[5]; bool hasG = p.parts[1].pid != -2;
                    float inch = sp[0], dq = sp[1], cool = sp[2];
                    float heat = cpu.power + gpu.power; float cc = (15f + cool * 9f) * Mx(.3f, 1 + .5f * X(1, P.Therm));
                    float thr = Mathf.Min(1f, cc / Mx(heat, 1f)); float tp = Pw(thr, .6f);
                    st.perf = (.5f * cpu.perf * tp + .25f * (hasG ? gpu.perf * tp : .35f * cpu.perf) + .15f * ram.perf + .1f * sto.perf) * Pw(os.perf / 100f, .25f);
                    float avgW = (2f + .05f * heat + inch * .18f * Pw(dq, .5f) / Mx(.4f, 1 + .5f * X(0, P.Eff))) / Pw(os.eff / 100f, .5f);
                    float hours = bat.cap / avgW; st.eff = 100f * hours / 8f; st.power = avgW; st.cap = bat.cap;
                    float weight = .6f + inch * .06f + bat.cap / 220f + cool * .07f + (hasG ? .25f : 0);
                    float port = 100f * Pw(2f / weight, .6f);
                    float disp = 100f * Pw(dq / 4f, .6f) * Mx(.3f, 1 + .4f * X(0, P.Perf) + .2f * X(0, P.Eff)) * Pw(inch / 14f, .2f);
                    st.feat = (.4f * disp + .3f * port + .15f * ram.feat + .15f * sto.feat) * (1 + eco);
                    st.cost = cpu.cost + gpu.cost + ram.cost + sto.cost + bat.cost + os.cost + inch * inch * .25f * Pw(dq, .8f) / Mx(.5f, 1 + .3f * X(0, P.Dens)) + cool * 6f + 140f;
                    st.rel = .97f * (cpu.rel + gpu.rel + ram.rel + sto.rel + bat.rel) / 5f + 8f * X(1, P.Rel);
                    st.info = hours.ToString("0.0") + "h battery · " + weight.ToString("0.0") + "kg" + (thr < 1 ? " · THROTTLES " + ((1 - thr) * 100).ToString("0") + "%" : "");
                    break;
                }
                case Cat.OS:
                {
                    float feat = sp[0], opt = sp[1], sec = sp[2];
                    st.perf = 100f * Pw(opt / 40f, .8f) * Mx(.3f, 1 + .5f * X(0, P.Perf));
                    st.feat = 100f * Pw(feat / 40f, .7f) * Mx(.3f, 1 + .4f * X(0, P.Dens));
                    st.eff = 100f * Pw(opt / 40f, .4f) * Mx(.3f, 1 + .5f * X(0, P.Eff));
                    st.rel = 100f * Cl(.78f + .002f * sec + .08f * X(0, P.Rel) - .0015f * feat, .3f, .99f);
                    st.cost = 2f + feat * .04f; st.power = 0;
                    st.info = "installed base " + (s.osBase[0] / 1000f).ToString("0") + "k";
                    break;
                }
            }
            if (p.owner == -1 && s.focus == 1) st.cost *= .9f;
            st.cost = Mx(.5f, st.cost);
            if (p.owner == -1)   // immature technology: teething reliability
                foreach (int t in p.techIds) { var tt = s.techs.Find(x => x.id == t); if (tt != null && !tt.baseline) st.rel -= 5f * Mx(0, 1f - tt.uses / 2f); }
            st.rel = Cl(st.rel, 5, 99); st.perf = Mx(1, st.perf); st.feat = Mx(1, st.feat); st.eff = Mx(1, st.eff);
            p.st = st;
        }

        public static float[] SlotFx(GameState s, int cat, int[] techIds)
        {
            var fx = new float[techIds.Length * 6];
            for (int i = 0; i < techIds.Length; i++)
            {
                var t = s.techs.Find(x => x.id == techIds[i]);
                if (t != null) Array.Copy(t.fx, 0, fx, i * 6, 6);
            }
            return fx;
        }

        public static void DevPlan(GameState s, Product p, int engineers)
        {
            var d = Defs.C[p.cat]; float cx = Complexity(p.cat, p.spec);
            p.devCost = d.devCost * (.6f + .8f * cx) * (s.focus == 0 ? 1f : 1f);
            float spd = Mathf.Clamp(Mathf.Sqrt(Mathf.Max(1, engineers) / 4f), .5f, 2.5f);
            p.devMonths = Mathf.Max(2f, d.devMonths * (.7f + .6f * cx) / spd);
            p.defects = Mathf.Clamp01(.05f + .12f * cx);
        }
    }
}
