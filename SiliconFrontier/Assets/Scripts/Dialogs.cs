using System;
using System.Collections.Generic;
using System.Linq;
using UnityEngine;
using UnityEngine.UI;

namespace SF
{
    public static class Dialogs
    {
        static void Err(string e) { if (e != null) UIM.Toast(e); }

        // ---------- overlays ----------
        static readonly List<GameObject> overlays = new List<GameObject>();
        public static void ClearOverlays() { foreach (var g in overlays) if (g != null) UnityEngine.Object.Destroy(g); overlays.Clear(); }
        static RectTransform Overlay(out RectTransform card)
        {
            overlays.RemoveAll(x => x == null);
            var o = U.Img(UIM.Root, new Color(0, 0, 0, .78f), false).rectTransform; U.Fill(o); o.SetAsLastSibling(); overlays.Add(o.gameObject);
            card = U.Card(o, U.Panel, 32, 16); card.anchorMin = new Vector2(.06f, .5f); card.anchorMax = new Vector2(.94f, .5f); card.pivot = new Vector2(.5f, .5f);
            card.gameObject.AddComponent<ContentSizeFitter>().verticalFit = ContentSizeFitter.FitMode.PreferredSize; return o;
        }

        public static void Confirm(string msg, Action yes)
        {
            RectTransform card; var o = Overlay(out card); U.T(card, msg, 34, U.Txt, TextAnchor.UpperCenter);
            var r = U.Row(card, 14); U.Btn(r, "Cancel", () => UnityEngine.Object.Destroy(o.gameObject), U.Panel2, 30, 92);
            U.Btn(r, "Confirm", () => { UnityEngine.Object.Destroy(o.gameObject); yes(); }, U.Warn, 30, 92);
        }

        public static void EventDialog(int idx)
        {
            ClearOverlays(); var S = Game.S; var ev = Events.All[idx]; RectTransform card; var o = Overlay(out card);
            U.T(card, ev.Title, 44, U.Accent, TextAnchor.UpperLeft, FontStyle.Bold); U.T(card, Events.TextFor(S, idx), 32);
            for (int i = 0; i < ev.Choices.Length; i++)
            {
                int k = i; var ch = ev.Choices[i];
                U.Btn(card, ch.Label, () => { UnityEngine.Object.Destroy(o.gameObject); UIM.eventOpen = false; Events.Choose(S, idx, k); UIM.CheckPending(); }, i == 0 ? U.Accent : U.Panel2, 30, 90);
                U.Small(card, ch.Desc);
            }
        }

        public static void GameOver()
        {
            ClearOverlays(); RectTransform card; var o = Overlay(out card);
            U.T(card, "Bankruptcy", 50, U.Bad, TextAnchor.UpperCenter, FontStyle.Bold);
            U.T(card, "Your company ran out of money. Valuation peaked as a " + K.Stage[Game.S.stage] + ".", 32, U.Txt, TextAnchor.UpperCenter);
            if (Game.HasSave()) U.Btn(card, "Load last save", () => { if (Game.Load()) { UnityEngine.Object.Destroy(o.gameObject); Resume(); } }, U.Accent, 30, 90);
            U.Btn(card, "New company", () => { UnityEngine.Object.Destroy(o.gameObject); NewGame(); }, U.Good, 30, 90);
        }

        static void Resume() { UIM.ResetFlags(); Showcase.Rebuild(); UIM.UpdateHud(); UIM.ShowTab(0); UIM.CheckPending(); }

        public static void TitleScreen()
        {
            UIM.Open("Silicon Frontier: Tech Empire", c =>
            {
                U.Space(c, 40); U.T(c, "SILICON FRONTIER", 64, U.Accent, TextAnchor.UpperCenter, FontStyle.Bold); U.T(c, "TECH EMPIRE", 44, U.Txt, TextAnchor.UpperCenter, FontStyle.Bold);
                U.T(c, "Technology should be created by your decisions, not unlocked from a list.", 28, U.Dim, TextAnchor.UpperCenter); U.Space(c, 30);
                if (Game.HasSave()) U.Btn(c, "Continue", () => { if (Game.Load()) { UIM.CloseAll_NoRefresh(); Resume(); } else UIM.Toast("Save could not be loaded"); }, U.Accent, 40, 120);
                U.Btn(c, "New company", () => NewGame(), U.Good, 40, 120);
            });
        }

        public static void NewGame()
        {
            string name = "Nova Silicon"; int focus = 0, spec = 0, diff = 1;
            UIM.CloseAll_NoRefresh();
            UIM.Open("Found your company", c =>
            {
                U.Small(c, "Company name"); U.Input(c, name, v => name = v);
                U.Chooser(c, "Strategy", K.Focus, focus, i => { focus = i; UIM.RebuildTop(); }, K.FocusHint[focus]);
                U.Chooser(c, "Starting specialty (+30 knowledge)", K.Dom, spec, i => { spec = i; UIM.RebuildTop(); });
                U.Chooser(c, "Difficulty", new[] { "Comfortable ($4M)", "Standard ($3M)", "Hard ($2M)" }, diff, i => { diff = i; UIM.RebuildTop(); });
                U.Space(c, 10);
                U.Btn(c, "Start company", () =>
                {
                    Game.NewGame(string.IsNullOrWhiteSpace(name) ? "Nova Silicon" : name.Trim(), focus, spec, diff); UIM.CloseAll_NoRefresh(); Resume();
                }, U.Good, 40, 120);
            });
        }

        // ---------- Research designer ----------
        public static void ResearchDesigner(ResearchProject d) { UIM.Open("Custom Research", c => BuildResearch(c, d)); }

        static void BuildResearch(RectTransform c, ResearchProject d)
        {
            var S = Game.S; Action refresh = null;
            U.Small(c, "Project name"); U.Input(c, d.name, v => d.name = v);
            U.Small(c, "Goal (what are you trying to achieve?)"); U.Input(c, d.goal, v => d.goal = v);
            U.Chooser(c, "Technology field", K.Dom, d.domain, i => { d.domain = i; d.baseTech = -1; d.comboTech = -1; UIM.RebuildTop(); });
            var inDom = S.techs.Where(t => t.domain == d.domain).ToList();
            var bo = new List<string> { "None (fresh branch)" }; bo.AddRange(inDom.Select(t => t.name + " (gen " + t.gen + ")"));
            int bi = d.baseTech < 0 ? 0 : Mathf.Max(0, inDom.FindIndex(t => t.id == d.baseTech) + 1);
            U.Chooser(c, "Build on technology", bo.ToArray(), bi, i => { d.baseTech = i == 0 ? -1 : inDom[i - 1].id; UIM.RebuildTop(); }, bi > 0 ? U.Fx(inDom[bi - 1].fx) : "A fresh branch starts at 60% of your best known values and can take a new direction.");
            var all = S.techs.Where(t => t.id != d.baseTech).ToList(); var co = new List<string> { "None" }; co.AddRange(all.Select(t => t.name + " (" + K.Dom[t.domain].Split(' ')[0] + ")"));
            int ci = d.comboTech < 0 ? 0 : Mathf.Max(0, all.FindIndex(t => t.id == d.comboTech) + 1);
            U.Chooser(c, "Combine with another technology", co.ToArray(), ci, i => { d.comboTech = i == 0 ? -1 : all[i - 1].id; UIM.RebuildTop(); }, ci > 0 ? "Blends both, with synergy where both are strong. " + U.Fx(all[ci - 1].fx) : "Optional: fuse two technologies, even from different fields.");

            U.H(c, "Targets"); U.Small(c, "+ improve a parameter. - deliberately sacrifice it to make the rest easier. Hard to push what you already lead in.");
            for (int i = 0; i < 6; i++)
            {
                int k = i; float fr = Research.Frontier(S, d.domain, i);
                U.SliderRow(c, K.Par[i] + " <color=#8FA0BF>(now " + fr.ToString("0.00") + ")</color>", -1f, 1f, .1f, d.w[i], v => v.ToString("+0.0;-0.0;0"), v => { d.w[k] = v; if (refresh != null) refresh(); });
            }

            U.H(c, "Approaches"); U.Small(c, "Combine several. Each changes cost, speed, variance, gains and knowledge.");
            for (int i = 0; i < 6; i += 2)
            {
                var r = U.Row(c, 8);
                for (int k = i; k < i + 2; k++) { int kk = k; bool on = Research.Has(d.approaches, (Approach)k); U.Btn(r, (on ? "[x] " : "[ ] ") + K.AppName[k], () => { d.approaches ^= 1 << kk; UIM.RebuildTop(); }, on ? U.Accent : U.Panel2, 24, 92); }
            }
            for (int k = 0; k < 6; k++) if (Research.Has(d.approaches, (Approach)k)) U.Small(c, K.AppName[k] + ": " + K.AppHint[k]);
            if (Research.Has(d.approaches, Approach.Reverse))
                U.Chooser(c, "Reverse engineer which rival?", S.comps.Select(x => x.name + " (" + K.Dom[d.domain].Split(' ')[0] + " lvl " + x.lvl[d.domain].ToString("0.0") + ")").ToArray(), Mathf.Max(0, d.reverseComp), i => { d.reverseComp = i; UIM.RebuildTop(); }, "Results are capped at their current level. 12% chance of a patent lawsuit.");
            if (Research.Has(d.approaches, Approach.Reverse) && d.reverseComp < 0) d.reverseComp = 0;

            U.H(c, "Risk, team and budget");
            U.SliderRow(c, "Risk appetite", 0, 1, .05f, d.risk, v => v < .25f ? "Conservative" : v < .6f ? "Balanced" : "Radical", v => { d.risk = v; if (refresh != null) refresh(); });
            U.Small(c, "Radical: higher gains and variance, more side effects. Conservative: steadier.");
            U.Small(c, "Researchers (domain skill shown)");
            var rs = S.staff.Where(e => e.dept == (int)Dept.RnD).ToList();
            if (rs.Count == 0) U.Small(c, "Hire researchers in Company > Staff.", U.Warn);
            foreach (var e in rs)
            {
                var ee = e; bool sel = d.team.Contains(e.id); bool busy = e.busy >= 0;
                U.Btn(c, (sel ? "[x] " : "[ ] ") + e.name + "  skill " + (e.dom[d.domain] * .7f + e.skill * .3f).ToString("0") + (busy ? "  (busy)" : ""), () => { if (sel) d.team.Remove(ee.id); else d.team.Add(ee.id); UIM.RebuildTop(); }, sel ? U.Accent : U.Panel2, 26, 78, !busy);
            }
            float maxB = Mathf.Max(60000f, Mathf.Min(S.cash * .9f, 4000000f)); maxB = Mathf.Floor(maxB / 10000f) * 10000f; d.budget = Mathf.Clamp(d.budget, 20000f, maxB);
            U.SliderRow(c, "Total budget", 20000, maxB, 10000, d.budget, v => Game.Money(v), v => { d.budget = v; if (refresh != null) refresh(); });
            U.SliderRow(c, "Duration", 2, 24, 1, d.months, v => v.ToString("0") + " months", v => { d.months = (int)v; if (refresh != null) refresh(); });

            var ac = U.Card(c, U.Panel2); U.H(ac, "Assessment");
            var l1 = U.T(ac, "", 28); var l2 = U.T(ac, "", 26); var l3 = U.T(ac, "", 26, U.Dim); U.Small(ac, "Outcome odds (simulated with the real formulas)");
            var bar = U.Row(ac, 0); bar.GetComponent<HorizontalLayoutGroup>().childForceExpandWidth = true; var cols = new[] { U.Good, U.Accent, U.Warn, U.Bad }; var segs = new LayoutElement[4];
            for (int i = 0; i < 4; i++) { var im = U.Img(bar, cols[i], false); segs[i] = U.LE(im.rectTransform, 36, -1, 1); }
            var l4 = U.T(ac, "", 24); var l5 = U.T(ac, "", 26, U.Warn);
            refresh = () =>
            {
                var e = Research.Evaluate(S, d); var o = Research.Odds(S, d, e);
                l1.text = "Team capability <b>" + e.cap.ToString("0.00") + "</b>  vs  difficulty <b>" + e.diff.ToString("0.00") + "</b>";
                l2.text = "Funding <b>" + (e.fund * 100).ToString("0") + "%</b> of recommended (" + Game.Money(e.reqBudget) + ")\nSchedule <b>" + (e.time * 100).ToString("0") + "%</b> of recommended (" + e.reqMonths.ToString("0.0") + " mo)";
                float gm = e.gainMul * (S.focus == 0 ? 1.1f : 1f) * (.85f + .5f * d.risk); string g = "";
                for (int i = 0; i < 6; i++) if (d.w[i] > .001f) g += K.Par[i] + " +" + (.35f * d.w[i] * gm).ToString("0.00") + "  "; else if (d.w[i] < -.001f) g += "<color=#F87171>" + K.Par[i] + " " + (-.175f * -d.w[i] * gm).ToString("0.00") + "</color>  ";
                l3.text = "Typical success: " + (g == "" ? "-" : g) + "\n" + string.Join("\n", e.notes.ToArray());
                for (int i = 0; i < 4; i++) segs[i].flexibleWidth = Mathf.Max(.001f, o[i] * 100f);
                l4.text = "<color=#4ADE80>Breakthrough " + (o[0] * 100).ToString("0") + "%</color> · <color=#35D0E8>Success " + (o[1] * 100).ToString("0") + "%</color> · <color=#FBBF24>Partial " + (o[2] * 100).ToString("0") + "%</color> · <color=#F87171>Fail " + (o[3] * 100).ToString("0") + "%</color>";
                l5.text = e.error ?? "";
            };
            refresh();
            U.Btn(c, "Start research", () => { var err = Game.StartResearch(d); if (err != null) UIM.Toast(err); else { UIM.Close(); UIM.Refresh(); } }, U.Good, 40, 120);
        }

        // ---------- Product designer ----------
        class Box { public Product p; }

        public static void ProductDesigner(Product p0, bool isNew) { var b = new Box { p = p0 }; UIM.Open("Product Design", c => BuildProduct(c, b, isNew)); }

        static string FmtSpec(Field f, float v) { return (f.step < 1 ? v.ToString("0.0#") : v.ToString("0")) + (f.unit != "" ? " " + f.unit : ""); }

        static void BuildProduct(RectTransform c, Box b, bool isNew)
        {
            var S = Game.S; var p = b.p; var def = Defs.C[p.cat]; Action refresh = null;
            var pvw = U.Obj("3D", c).gameObject.AddComponent<RawImage>(); pvw.texture = Showcase.ModelRT; U.LE(pvw, 420); Showcase.Preview(p.cat);
            if (isNew) U.Chooser(c, "Category", Defs.C.Select(x => x.name).ToArray(), p.cat, i => { var n = Game.NewProduct(i); n.name = p.name.StartsWith(def.name) ? n.name : p.name; b.p = n; UIM.RebuildTop(); });
            U.Small(c, "Product name"); U.Input(c, p.name, v => p.name = v);
            U.H(c, "Specification");
            for (int i = 0; i < def.fields.Length; i++)
            {
                var f = def.fields[i]; int k = i;
                U.SliderRow(c, f.name, f.min, f.max, f.step, p.spec[i], v => FmtSpec(f, v), v => { p.spec[k] = v; Game.Refresh(p); if (refresh != null) refresh(); });
            }
            if (def.domains.Length > 0) U.H(c, "Technologies");
            for (int i = 0; i < def.domains.Length; i++)
            {
                int k = i; int dom = (int)def.domains[i]; var list = S.techs.Where(t => t.domain == dom).ToList();
                int idx = Mathf.Max(0, list.FindIndex(t => t.id == p.techIds[i]));
                var tt = list[idx]; string sub = U.Fx(tt.fx) + (tt.baseline || tt.uses >= 2 ? "" : "\n<color=#FBBF24>Unproven: lower reliability until used in 2 launches</color>");
                U.Chooser(c, K.Dom[dom], list.Select(t => t.name + (t.gen > 1 ? " Gen " + t.gen : "")).ToArray(), idx, j => { p.techIds[k] = list[j].id; Game.Refresh(p); UIM.RebuildTop(); }, sub);
            }
            if (def.parts.Length > 0) U.H(c, "Components");
            for (int i = 0; i < def.parts.Length; i++)
            {
                int k = i; var pc = def.parts[i]; var part = p.parts[i];
                var own = S.products.Where(x => x.cat == (int)pc && (x.state == (int)PState.OnMarket || x.state == (int)PState.Testing)).ToList();
                var opts = new List<string> { "Market part (buy)" }; opts.AddRange(own.Select(x => "Own: " + x.name)); bool optional = p.cat == (int)Cat.Laptop && pc == Cat.GPU; if (optional) opts.Add("None (integrated)");
                int idx = part.pid == -2 ? opts.Count - 1 : part.pid >= 0 ? Mathf.Max(0, own.FindIndex(x => x.id == part.pid) + 1) : 0;
                string sub = null;
                if (idx > 0 && !(optional && idx == opts.Count - 1)) { var o = own[idx - 1]; sub = "perf " + o.st.perf.ToString("0") + " · cost $" + o.st.cost.ToString("0") + " (your internal cost)" + (pc == Cat.OS ? " · builds your ecosystem" : ""); }
                U.Chooser(c, Defs.C[(int)pc].name, opts.ToArray(), idx, j => { if (optional && j == opts.Count - 1) part.pid = -2; else if (j == 0) part.pid = -1; else part.pid = own[j - 1].id; Game.Refresh(p); UIM.RebuildTop(); }, sub);
                if (part.pid == -1)
                {
                    var ms = Calc.MarketPart(S, pc, part.tier, (Cat)p.cat);
                    U.SliderRow(c, "  Market tier", 0, 1, .05f, part.tier, v => (v * 100).ToString("0") + "%", v => { part.tier = v; Game.Refresh(p); if (refresh != null) refresh(); });
                }
            }
            var pv = U.Card(c, U.Panel2); U.H(pv, "Live preview"); var t1 = U.T(pv, "", 30); var t2 = U.T(pv, "", 26, U.Dim); var t3 = U.T(pv, "", 28); var t4 = U.T(pv, "", 26, U.Warn);
            refresh = () =>
            {
                Game.Refresh(p); float y = Calc.Yrs(S); var st = p.st;
                t1.text = "Performance <b>" + st.perf.ToString("0") + "</b>   Features <b>" + st.feat.ToString("0") + "</b>\nEfficiency <b>" + st.eff.ToString("0") + "</b>   Reliability <b>" + Calc.Rel(p).ToString("0") + "</b>\nUnit cost <b>$" + st.cost.ToString("0.00") + "</b>   Power <b>" + st.power.ToString("0.0") + " W</b>";
                t2.text = st.info;
                string seg = ""; for (int s = 0; s < 4; s++) { float r = st.perf / Calc.PerfRef(s, y); seg += K.SegName[s] + ": " + (r * 100).ToString("0") + "% of expected perf" + (r < .55f ? " <color=#F87171>(too weak)</color>" : r >= 1 ? " <color=#4ADE80>(meets)</color>" : "") + "\n"; }
                t3.text = seg + "Suggested price for mainstream: $" + (Calc.PriceRef(p.cat, 1) * Mathf.Pow(st.perf / Calc.PerfRef(1, y), .8f)).ToString("0");
                t4.text = "Development: " + Game.Money(p.devCost) + " over " + p.devMonths.ToString("0.0") + " months (" + Game.Engineers + " engineers)" + (Game.Engineers < 1 ? "\nYou need an engineer." : "") + "\nInitial defect risk " + (p.defects * 100).ToString("0") + "% (reduce with QA)";
            };
            refresh();
            U.Btn(c, "Start development", () => { Game.Refresh(p); var e = Game.StartDev(p); if (e != null) UIM.Toast(e); else { UIM.CloseAll_NoRefresh(); UIM.ShowTab(2); } }, U.Good, 40, 120);
        }

        // ---------- Launch ----------
        public static void LaunchDialog(Product p) { UIM.Open("Launch " + p.name, c => BuildLaunch(c, p)); }

        static void BuildLaunch(RectTransform c, Product p)
        {
            var S = Game.S; float y = Calc.Yrs(S); float sug = Mathf.Round(Mathf.Max(p.st.cost * 1.25f, Calc.PriceRef(p.cat, 1) * Mathf.Pow(p.st.perf / Calc.PerfRef(1, y), .8f) * .95f));
            float price = sug, camp = Mathf.Min(100000f, Mathf.Max(0, S.cash * .1f)); p.launchMonth = Game.Month;
            U.T(c, "Perf " + p.st.perf.ToString("0") + " · Feat " + p.st.feat.ToString("0") + " · Eff " + p.st.eff.ToString("0") + " · Rel " + Calc.Rel(p).ToString("0") + " · cost $" + p.st.cost.ToString("0.00"), 28);
            float step = sug < 100 ? 1 : sug < 1000 ? 5 : 10; float max = Mathf.Max(sug * 3f, Calc.PriceRef(p.cat, 3) * 2f); float min = Mathf.Max(1, Mathf.Ceil(p.st.cost / step) * step);
            var fc = U.Card(c, U.Panel2); var f1 = U.T(fc, "", 30); var f2 = U.T(fc, "", 26, U.Dim);
            Action upd = () =>
            {
                p.price = price; p.hype = .15f + .4f * camp / (camp + 200000f); float tot = Market.Forecast(S, p); string seg = "";
                for (int s = 0; s < 4; s++) { var d = Market.Split(S, p.cat, s, p); float v; if (d.TryGetValue(p, out v)) seg += K.SegName[s] + " " + v.ToString("0") + "   "; }
                f1.text = "Forecast: <b>" + tot.ToString("0") + " units/month</b>\nRevenue " + Game.Money(tot * price) + " · gross profit " + Game.Money(tot * (price - p.st.cost));
                f2.text = seg + "\nForecast assumes the current market and your brand reach (" + (Calc.Reach(S.brand) * 100).ToString("0.0") + "%). Production follows demand automatically."
                    + (p.cat != (int)Cat.OS && tot * Defs.C[p.cat].capCost > Game.Capacity ? "\n<color=#FBBF24>Demand exceeds factory capacity: expand or outsource.</color>" : "");
            };
            U.SliderRow(c, "Price", min, max, step, Mathf.Clamp(price, min, max), v => "$" + v.ToString("0"), v => { price = v; upd(); });
            U.SliderRow(c, "Launch campaign", 0, 1500000, 50000, camp, v => Game.Money(v), v => { camp = v; upd(); });
            U.Small(c, "A campaign raises launch hype (short-term sales) and brand awareness (long-term reach).");
            upd();
            U.Btn(c, "Launch product", () => { if (S.cash < camp) { UIM.Toast("Not enough cash for the campaign"); return; } Game.Launch(p, price, Mathf.Max(500, Market.Forecast(S, p)), camp); UIM.Close(); UIM.Refresh(); }, U.Good, 40, 120);
        }
    }
}
