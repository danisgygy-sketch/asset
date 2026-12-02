using System;
using System.Collections.Generic;
using System.Linq;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.UI;

namespace SF
{
    public class DragRotate : MonoBehaviour, IDragHandler { public void OnDrag(PointerEventData e) { Showcase.Spin(-e.delta.x); } }

    public static class Designers
    {
        static void Err(string e) { if (e != null) UIM.Toast(e); }
        static string N(float v) { return v >= 1e6f ? (v / 1e6f).ToString("0.0") + "M" : v >= 1000 ? (v / 1000f).ToString("0.0") + "k" : v.ToString("0"); }
        static readonly List<GameObject> overlays = new List<GameObject>();
        public static void ClearOverlays() { foreach (var g in overlays) if (g != null) UnityEngine.Object.Destroy(g); overlays.Clear(); }

        static RectTransform Dialog(string title, float width, out GameObject overlay)
        {
            overlays.RemoveAll(x => x == null);
            var o = U.Img(UIM.Root, new Color(.9f, .94f, .98f, .55f), false); U.Fill(o.rectTransform); o.rectTransform.SetAsLastSibling(); overlay = o.gameObject; overlays.Add(o.gameObject);
            var bp = W.Blueprint(o.rectTransform); var r = bp.rectTransform; r.anchorMin = r.anchorMax = new Vector2(.5f, .5f); r.pivot = new Vector2(.5f, .5f); r.sizeDelta = new Vector2(width, 100);
            var v = r.gameObject.AddComponent<VerticalLayoutGroup>(); v.padding = new RectOffset(40, 40, 30, 36); v.spacing = 16; v.childControlWidth = v.childControlHeight = true; v.childForceExpandWidth = true; v.childForceExpandHeight = false;
            r.gameObject.AddComponent<ContentSizeFitter>().verticalFit = ContentSizeFitter.FitMode.PreferredSize;
            var t = W.Label(r, title.ToUpper(), 42, W.Yellow); U.LE(t, 60); return r;
        }

        public static void Confirm(string msg, Action yes)
        {
            GameObject o; var r = Dialog("Are you sure?", 1000, out o); U.T(r, msg, 32, W.White, TextAnchor.MiddleLeft, FontStyle.Normal);
            var row = U.Row(r, 16); U.LE(row, 96); W.TextBtn(row, "CANCEL", U.Ghost(.2f), 96, () => UnityEngine.Object.Destroy(o), 34); W.TextBtn(row, "CONFIRM", U.Good, 96, () => { UnityEngine.Object.Destroy(o); yes(); }, 34);
        }

        public static void EventDialog(int idx)
        {
            Sfx.Play("alert"); var S = Game.S; var ev = Events.All[idx]; GameObject o; ClearOverlays(); var r = Dialog(ev.Title, 1200, out o);
            U.T(r, Events.TextFor(S, idx), 34, W.White, TextAnchor.MiddleLeft, FontStyle.Normal);
            for (int i = 0; i < ev.Choices.Length; i++)
            {
                int k = i; var ch = ev.Choices[i]; var row = U.Row(r, 16, TextAnchor.MiddleLeft); U.LE(row, 110);
                var b = W.TextBtn(row, ch.Label.ToUpper(), i == 0 ? U.Accent : U.Ghost(.22f), 100, () => { UnityEngine.Object.Destroy(o); UIM.eventOpen = false; Events.Choose(S, idx, k); UIM.CheckPending(); }, 30, true, i == 0 ? U.OnAccent : (Color?)null);
                U.LE(b.transform, -1, 520, 0); var d = U.T(row, ch.Desc, 26, U.Dim, TextAnchor.MiddleLeft, FontStyle.Normal); U.LE(d, -1, -1, 1);
            }
        }

        public static void Victory()
        {
            ClearOverlays(); GameObject o; var r = Dialog("You win", 1100, out o); Sfx.Play("launch");
            U.T(r, "Your company is a Global Tech Empire and your ecosystem no longer pays Gulugulu's toll. You can keep playing as long as you like.", 32, W.White, TextAnchor.MiddleLeft, FontStyle.Normal);
            W.TextBtn(r, "KEEP PLAYING", U.Good, 100, () => UnityEngine.Object.Destroy(o), 38);
        }
        public static void GameOver()
        {
            Sfx.Play("fail");
            ClearOverlays(); GameObject o; var r = Dialog("Bankruptcy", 1000, out o);
            U.T(r, "Your company ran out of money. It peaked as a " + Game.S.stage + "-star " + K.Stage[Game.S.stage] + ".", 32, W.White, TextAnchor.MiddleLeft, FontStyle.Normal);
            if (Game.HasSave()) W.TextBtn(r, "LOAD LAST SAVE", U.Accent, 96, () => { if (Game.Load()) { UnityEngine.Object.Destroy(o); Resume(); } }, 34, true, U.OnAccent);
            W.TextBtn(r, "NEW COMPANY", U.Good, 96, () => { UnityEngine.Object.Destroy(o); NewGame(); }, 34);
        }

        static void Resume() { UIM.ResetFlags(); if (Campus.I != null) Campus.I.Build(); UIM.SetHud(true); UIM.UpdateHud(); UIM.CheckPending(); }

        public static void TitleScreen()
        {
            ClearOverlays(); UIM.SetHud(false); GameObject o; var r = Dialog("Silicon Frontier", 1000, out o);
            W.Label(r, "TECH EMPIRE", 56, W.White, TextAnchor.MiddleLeft); U.T(r, "Technology should be created by your decisions, not unlocked from a list.", 28, U.Dim, TextAnchor.MiddleLeft, FontStyle.Italic);
            if (Game.HasSave()) W.TextBtn(r, "CONTINUE", U.Accent, 110, () => { if (Game.Load()) { UnityEngine.Object.Destroy(o); Resume(); } else UIM.Toast("Save could not be loaded"); }, 40, true, U.OnAccent);
            W.TextBtn(r, "NEW COMPANY", U.Good, 110, () => { UnityEngine.Object.Destroy(o); NewGame(); }, 40);
        }

        public static void NewGame()
        {
            string name = "Nova Silicon"; int focus = 0, spec = 0, diff = 1, mode = 0; ClearOverlays(); GameObject o; var r = Dialog("Found your company", 1300, out o);
            U.Input(r, name, v => name = v, 36);
            Text fh = null;
            W.Stepper(r, "Strategy", () => K.Focus[focus].ToUpper(), () => focus / 4f, () => focus = (focus + 4) % 5, () => focus = (focus + 1) % 5, () => { if (fh != null) fh.text = K.FocusHint[focus]; });
            fh = U.T(r, K.FocusHint[focus], 26, W.Yellow, TextAnchor.MiddleLeft, FontStyle.Normal);
            W.Stepper(r, "Specialty (+30 knowledge)", () => K.Dom[spec].ToUpper(), () => spec / 7f, () => spec = (spec + 7) % 8, () => spec = (spec + 1) % 8);
            string[] dn = { "COMFORTABLE  $4M", "STANDARD  $3M", "HARD  $2M" };
            W.Stepper(r, "Difficulty", () => dn[diff], () => diff / 2f, () => diff = (diff + 2) % 3, () => diff = (diff + 1) % 3);
            string[] mn = { "CAREER  goals and bankruptcy", "SANDBOX  $50M, no bankruptcy" };
            W.Stepper(r, "Mode", () => mn[mode], () => mode, () => mode = 1 - mode, () => mode = 1 - mode);
            W.TextBtn(r, "START COMPANY", U.Good, 110, () => { Game.NewGame(string.IsNullOrWhiteSpace(name) ? "Nova Silicon" : name.Trim(), focus, spec, diff, mode); UnityEngine.Object.Destroy(o); Resume(); }, 40);
        }

        // ================= RESEARCH DESIGNER =================
        static readonly string[] AppIcon = { "bulb", "flask", "gear", "building", "plus", "os" };

        public static void ResearchDesigner(ResearchProject d)
        {
            var S = Game.S; Action assess = null; Action<float, string> sCap = null, sDif = null, sFun = null, sTim = null; Text oddsTxt = null; LayoutElement[] seg = new LayoutElement[4]; Text errTxt = null;
            Action changed = () => { if (assess != null) assess(); };
            Action<RectTransform> left = l =>
            {
                var top = U.Row(l, 14, TextAnchor.MiddleLeft); U.LE(top, 120); W.Icon(top, Ico.Dom[d.domain], K.DomCol[d.domain], 110);
                var col = U.Obj("c", top); var cv = col.gameObject.AddComponent<VerticalLayoutGroup>(); cv.childControlWidth = cv.childControlHeight = true; cv.childForceExpandHeight = false; U.LE(col, -1, -1, 1);
                U.Input(col, d.name, v => d.name = v, 32); W.Label(col, K.Dom[d.domain].ToUpper(), 24, K.DomCol[d.domain]);
                U.T(l, "GOAL", 22, U.Dim, TextAnchor.MiddleLeft, FontStyle.Bold); U.Input(l, d.goal, v => d.goal = v, 28);
                U.Space(l, 6); W.Label(l, "FORECAST", 28, W.Yellow);
                sCap = W.StatLive(l, "Capability", U.Accent); sDif = W.StatLive(l, "Difficulty", U.Warn); sFun = W.StatLive(l, "Funding", W.Yellow); sTim = W.StatLive(l, "Schedule", W.Yellow);
                var bar = U.Row(l, 0); U.LE(bar, 40); var cols = new[] { U.Good, U.Accent, U.Warn, U.Bad };
                for (int i = 0; i < 4; i++) { var im = U.Img(bar, cols[i], false); seg[i] = U.LE(im.rectTransform, 40, -1, 1); }
                oddsTxt = U.T(l, "", 24, W.White, TextAnchor.MiddleLeft, FontStyle.Bold); errTxt = U.T(l, "", 24, U.Bad, TextAnchor.MiddleLeft, FontStyle.Bold); assess();
            };
            assess = () =>
            {
                if (sCap == null) return; var e = Research.Evaluate(S, d); var o = Research.Odds(S, d, e);
                sCap(e.cap / 3f, e.cap.ToString("0.00")); sDif(e.diff / 3f, e.diff.ToString("0.00")); sFun(Mathf.Min(e.fund, 2f) / 2f, (e.fund * 100).ToString("0") + "%"); sTim(Mathf.Min(e.time, 2f) / 2f, (e.time * 100).ToString("0") + "%");
                for (int i = 0; i < 4; i++) seg[i].flexibleWidth = Mathf.Max(.001f, o[i] * 100f);
                oddsTxt.text = "<color=#4ADE80>BREAKTHROUGH " + (o[0] * 100).ToString("0") + "%</color>  <color=#35D0E8>SUCCESS " + (o[1] * 100).ToString("0") + "%</color>\n<color=#FBBF24>PARTIAL " + (o[2] * 100).ToString("0") + "%</color>  <color=#F87171>FAIL " + (o[3] * 100).ToString("0") + "%</color>";
                errTxt.text = e.error ?? "";
            };
            var pages = new List<SheetPage>
            {
                new SheetPage { icon = "atom", label = "Field", build = c =>
                {
                    var g = U.Obj("g", c); var gl = g.gameObject.AddComponent<GridLayoutGroup>(); gl.cellSize = new Vector2(250, 150); gl.spacing = new Vector2(12, 12); gl.constraint = GridLayoutGroup.Constraint.FixedColumnCount; gl.constraintCount = 4;
                    for (int i = 0; i < 8; i++) { int k = i; W.Tile(g, Ico.Dom[i], K.Dom[i].Split(' ')[0].ToUpper(), d.domain == i, () => { d.domain = k; d.baseTech = -1; d.comboTech = -1; UIM.RebuildTop(); }, 250, 150, K.DomCol[i]); }
                    var inDom = S.techs.Where(t => t.domain == d.domain).ToList(); var fxT = U.T(c, "", 24, W.White, TextAnchor.MiddleLeft, FontStyle.Normal);
                    Func<int> bi = () => d.baseTech < 0 ? 0 : Mathf.Max(0, inDom.FindIndex(t => t.id == d.baseTech) + 1);
                    Action<int> setBase = i => { i = (i + inDom.Count + 1) % (inDom.Count + 1); d.baseTech = i == 0 ? -1 : inDom[i - 1].id; fxT.text = i == 0 ? "A fresh branch starts at 60% of your best known values and can take a new direction." : U.Fx(inDom[i - 1].fx); };
                    W.Stepper(c, "Build on", () => bi() == 0 ? "FRESH BRANCH" : inDom[bi() - 1].name.ToUpper(), () => bi() / (float)Mathf.Max(1, inDom.Count), () => setBase(bi() - 1), () => setBase(bi() + 1), changed); setBase(bi());
                    var all = S.techs.Where(t => t.id != d.baseTech).ToList();
                    Func<int> ci = () => d.comboTech < 0 ? 0 : Mathf.Max(0, all.FindIndex(t => t.id == d.comboTech) + 1);
                    Action<int> setCombo = i => { i = (i + all.Count + 1) % (all.Count + 1); d.comboTech = i == 0 ? -1 : all[i - 1].id; };
                    W.Stepper(c, "Combine with", () => ci() == 0 ? "NONE" : all[ci() - 1].name.ToUpper(), () => ci() / (float)Mathf.Max(1, all.Count), () => setCombo(ci() - 1), () => setCombo(ci() + 1), changed);
                    U.T(c, "Combining blends two technologies, with synergy where both are strong. Even from different fields.", 22, U.Dim, TextAnchor.MiddleLeft, FontStyle.Normal);
                } },
                new SheetPage { icon = "chart", label = "Targets", build = c =>
                {
                    for (int i = 0; i < 6; i++)
                    {
                        int k = i; float fr = Research.Frontier(S, d.domain, i); U.T(c, K.ParHint[i].ToUpper() + "   ·   NOW " + fr.ToString("0.00"), 20, U.Dim, TextAnchor.MiddleLeft, FontStyle.Bold);
                        W.Stepper(c, K.Par[i], () => d.w[k] > .001f ? "+" + d.w[k].ToString("0.0") : d.w[k] < -.001f ? d.w[k].ToString("0.0") : "OFF", () => (d.w[k] + 1f) / 2f, () => d.w[k] = Mathf.Round(Mathf.Max(-1f, d.w[k] - .1f) * 10f) / 10f, () => d.w[k] = Mathf.Round(Mathf.Min(1f, d.w[k] + .1f) * 10f) / 10f, changed, d.w[i] < 0 ? U.Bad : W.Yellow);
                    }
                    U.T(c, "+ improve a parameter.  - sacrifice it on purpose to make the others easier.", 22, U.Dim, TextAnchor.MiddleLeft, FontStyle.Normal);
                } },
                new SheetPage { icon = "bulb", label = "Approach", build = c =>
                {
                    var g = U.Obj("g", c); var gl = g.gameObject.AddComponent<GridLayoutGroup>(); gl.cellSize = new Vector2(330, 170); gl.spacing = new Vector2(14, 14); gl.constraint = GridLayoutGroup.Constraint.FixedColumnCount; gl.constraintCount = 3;
                    for (int i = 0; i < 6; i++) { int k = i; W.Tile(g, AppIcon[i], K.AppName[i].ToUpper(), Research.Has(d.approaches, (Approach)i), () => { d.approaches ^= 1 << k; UIM.RebuildTop(); }, 330, 170); }
                    for (int i = 0; i < 6; i++) if (Research.Has(d.approaches, (Approach)i)) U.T(c, "• " + K.AppName[i] + ": " + K.AppHint[i], 24, W.White, TextAnchor.MiddleLeft, FontStyle.Normal);
                    if (Research.Has(d.approaches, Approach.Reverse))
                    {
                        if (d.reverseComp < 0) d.reverseComp = 0;
                        W.Stepper(c, "Reverse engineer", () => S.comps[d.reverseComp].name.ToUpper(), () => d.reverseComp / (float)Mathf.Max(1, S.comps.Count - 1), () => d.reverseComp = (d.reverseComp + S.comps.Count - 1) % S.comps.Count, () => d.reverseComp = (d.reverseComp + 1) % S.comps.Count, changed);
                        U.T(c, "Results are capped at their current level. 12% chance of a patent lawsuit.", 22, U.Warn, TextAnchor.MiddleLeft, FontStyle.Normal);
                    }
                    changed();
                } },
                new SheetPage { icon = "people", label = "Team", build = c =>
                {
                    var rs = S.staff.Where(e => e.dept == (int)Dept.RnD).ToList();
                    if (rs.Count == 0) U.T(c, "Hire researchers in Company > Team.", 28, U.Warn, TextAnchor.MiddleLeft, FontStyle.Bold);
                    var g = U.Obj("g", c); var gl = g.gameObject.AddComponent<GridLayoutGroup>(); gl.cellSize = new Vector2(330, 170); gl.spacing = new Vector2(14, 14); gl.constraint = GridLayoutGroup.Constraint.FixedColumnCount; gl.constraintCount = 3;
                    foreach (var e in rs) { var ee = e; bool sel = d.team.Contains(e.id); W.Tile(g, "people", e.name.ToUpper() + "\nSKILL " + (e.dom[d.domain] * .7f + e.skill * .3f).ToString("0") + (e.busy >= 0 ? " · BUSY" : ""), sel, () => { if (ee.busy >= 0) return; if (sel) d.team.Remove(ee.id); else d.team.Add(ee.id); UIM.RebuildTop(); }, 330, 170); }
                    float maxB = Mathf.Max(60000f, Mathf.Min(S.cash * .9f, 4000000f)); maxB = Mathf.Floor(maxB / 10000f) * 10000f; d.budget = Mathf.Clamp(d.budget, 20000f, maxB);
                    W.Stepper(c, "Budget", () => Game.Money(d.budget), () => (d.budget - 20000f) / Mathf.Max(1f, maxB - 20000f), () => d.budget = Mathf.Max(20000f, d.budget - 10000f), () => d.budget = Mathf.Min(maxB, d.budget + 10000f), changed);
                    W.Stepper(c, "Duration", () => d.months + " MONTHS", () => (d.months - 2f) / 22f, () => d.months = Mathf.Max(2, d.months - 1), () => d.months = Mathf.Min(24, d.months + 1), changed);
                    W.Stepper(c, "Risk", () => d.risk < .25f ? "CONSERVATIVE" : d.risk < .6f ? "BALANCED" : "RADICAL", () => d.risk, () => d.risk = Mathf.Max(0, Mathf.Round((d.risk - .05f) * 100f) / 100f), () => d.risk = Mathf.Min(1, Mathf.Round((d.risk + .05f) * 100f) / 100f), changed);
                    U.T(c, "Radical: higher gains and variance, more side effects. Conservative: steadier.", 22, U.Dim, TextAnchor.MiddleLeft, FontStyle.Normal);
                } },
                new SheetPage { icon = "chart", label = "Result", build = c =>
                {
                    var e = Research.Evaluate(S, d); float gm = e.gainMul * (S.focus == 0 ? 1.1f : 1f) * (.85f + .5f * d.risk);
                    W.Label(c, "TYPICAL SUCCESS", 28, W.Yellow);
                    for (int i = 0; i < 6; i++) if (d.w[i] > .001f) W.Stat(c, K.Par[i], .35f * d.w[i] * gm * 2f, "+" + (.35f * d.w[i] * gm).ToString("0.00"), U.Good); else if (d.w[i] < -.001f) W.Stat(c, K.Par[i], .175f * -d.w[i] * gm * 2f, (-.175f * -d.w[i] * gm).ToString("0.00"), U.Bad);
                    var o = Research.Odds(S, d, e); W.Label(c, "OUTCOME ODDS", 28, W.Yellow);
                    string[] on = { "Breakthrough", "Success", "Partial", "Failure" }; var cols = new[] { U.Good, U.Accent, U.Warn, U.Bad };
                    for (int i = 0; i < 4; i++) W.Stat(c, on[i], o[i], (o[i] * 100).ToString("0") + "%", cols[i]);
                    foreach (var n in e.notes) U.T(c, "• " + n, 24, U.Warn, TextAnchor.MiddleLeft, FontStyle.Normal);
                    if (e.error != null) U.T(c, e.error, 28, U.Bad, TextAnchor.MiddleLeft, FontStyle.Bold);
                    U.T(c, "Press the green check to start. Money is spent monthly over the duration.", 24, U.Dim, TextAnchor.MiddleLeft, FontStyle.Normal);
                } } };
            UIM.OpenSheet("Custom research", "flask", left, pages, () => { var err = Game.StartResearch(d); if (err != null) UIM.Toast(err); else UIM.Close(); });
        }

        // ================= PRODUCT DESIGNER =================
        public static Product Clone(Product p)
        {
            var n = Game.NewProduct(p.cat); n.name = p.name + " II"; Array.Copy(p.spec, n.spec, p.spec.Length);
            for (int i = 0; i < p.parts.Length; i++) n.parts[i] = new PartRef { pid = p.parts[i].pid, tier = p.parts[i].tier };
            Game.Refresh(n); n.price = Mathf.Round(p.price); return n;
        }

        static void Title(Transform p, string t) { var x = W.Label(p, t, 30, W.Yellow); U.LE(x, 52); }
        static Text Small(Transform p, string t, Color? c = null) { return U.T(p, t, 24, c ?? U.Dim, TextAnchor.MiddleLeft, FontStyle.Normal); }
        class Box { public Product p; }
        static string FmtSpec(Field f, float v) { return (f.step < 1 ? v.ToString("0.0#") : v.ToString("0")) + (f.unit != "" ? " " + f.unit : ""); }

        public static void ProductDesigner(Product p0, bool isNew)
        {
            var b = new Box { p = p0 }; Text info = null; Sheet sh = null;
            Action refreshInfo = () => { if (info != null && b.p != null) { Game.Refresh(b.p); info.text = "UNIT COST $" + b.p.st.cost.ToString("0.00") + "   ·   DEV " + Game.Money(b.p.devCost) + " / " + b.p.devMonths.ToString("0") + " MO"; } };
            Action<RectTransform> left = l =>
            {
                if (isNew)
                {
                    var row = U.Row(l, 6, TextAnchor.MiddleCenter); U.LE(row, 70);
                    for (int i = 0; i < 9; i++) { int k = i; W.RoundBtn(row, Ico.Cat[i], b.p.cat == i ? W.Yellow : U.Ghost(.16f), 62, () => { var n = Game.NewProduct(k); b.p = n; Showcase.Preview(k, n); UIM.Rebuild(sh, false); }, b.p.cat == i ? U.OnAccent : Color.white); }
                }
                var raw = U.Obj("3D", l).gameObject.AddComponent<RawImage>(); raw.texture = Showcase.ModelRT; U.LE(raw, 420); raw.gameObject.AddComponent<DragRotate>(); Showcase.Preview(b.p.cat, b.p);
                U.Input(l, b.p.name, v => b.p.name = v, 34); info = U.T(l, "", 24, W.Yellow, TextAnchor.MiddleLeft, FontStyle.Bold); refreshInfo();
                W.Label(l, Defs.C[b.p.cat].name.ToUpper() + (isNew ? "   ·   DRAG TO ROTATE" : ""), 24, U.Dim);
            };
            var pages = new List<SheetPage>
            {
                new SheetPage { icon = "gear", label = "Spec", build = c =>
                {
                    var p = b.p; var def = Defs.C[p.cat];
                    for (int i = 0; i < def.fields.Length; i++)
                    {
                        var f = def.fields[i]; int k = i; float m = f.step * Mathf.Max(1f, Mathf.Round((f.max - f.min) / f.step / 40f));
                        W.Stepper(c, f.name, () => FmtSpec(f, p.spec[k]), () => (p.spec[k] - f.min) / (f.max - f.min), () => p.spec[k] = Mathf.Max(f.min, Mathf.Round((p.spec[k] - m) / f.step) * f.step), () => p.spec[k] = Mathf.Min(f.max, Mathf.Round((p.spec[k] + m) / f.step) * f.step), refreshInfo);
                    }
                } },
                new SheetPage { icon = "atom", label = "Tech", build = c =>
                {
                    var p = b.p; var def = Defs.C[p.cat]; if (def.domains.Length == 0) return;
                    for (int i = 0; i < def.domains.Length; i++)
                    {
                        int k = i; int dom = (int)def.domains[i]; var list = S().techs.Where(t => t.domain == dom).ToList(); var fxT = U.T(c, "", 24, W.White, TextAnchor.MiddleLeft, FontStyle.Normal);
                        Func<int> idx = () => Mathf.Max(0, list.FindIndex(t => t.id == p.techIds[k]));
                        Action<int> set = j => { j = (j + list.Count) % list.Count; p.techIds[k] = list[j].id; var tt = list[j]; p.fx = Calc.SlotFx(S(), p.cat, p.techIds); fxT.text = U.Fx(tt.fx) + (tt.baseline || tt.uses >= 2 ? "" : "  <color=#FBBF24>UNPROVEN: LESS RELIABLE</color>"); };
                        W.Stepper(c, K.Dom[dom], () => list[idx()].name.ToUpper() + (list[idx()].gen > 1 ? " G" + list[idx()].gen : ""), () => idx() / (float)Mathf.Max(1, list.Count - 1), () => set(idx() - 1), () => set(idx() + 1), refreshInfo, K.DomCol[dom]); set(idx());
                    }
                    U.T(c, "Technologies come from your own research. Better ones raise performance, efficiency and reliability.", 22, U.Dim, TextAnchor.MiddleLeft, FontStyle.Normal);
                } },
                new SheetPage { icon = "board", label = "Parts", build = c =>
                {
                    var p = b.p; var def = Defs.C[p.cat]; if (def.parts.Length == 0) { U.T(c, "This product has no sub-components.", 28, W.White, TextAnchor.MiddleLeft, FontStyle.Bold); return; }
                    for (int i = 0; i < def.parts.Length; i++)
                    {
                        int k = i; var pc = def.parts[i]; var part = p.parts[i]; bool opt = p.cat == (int)Cat.Laptop && pc == Cat.GPU;
                        var own = S().products.Where(x => x.cat == (int)pc && (x.state == (int)PState.OnMarket || x.state == (int)PState.Testing)).ToList();
                        int nm = 5, n = nm + own.Count + (opt ? 1 : 0);
                        Func<int> idx = () => part.pid == -2 ? n - 1 : part.pid >= 0 ? nm + Mathf.Max(0, own.FindIndex(x => x.id == part.pid)) : Mathf.Clamp(Mathf.RoundToInt(part.tier * 4), 0, 4);
                        Action<int> set = j => { j = (j + n) % n; if (opt && j == n - 1) part.pid = -2; else if (j < nm) { part.pid = -1; part.tier = j / 4f; } else part.pid = own[j - nm].id; };
                        W.Stepper(c, Defs.C[(int)pc].name, () => { int j = idx(); return opt && j == n - 1 ? "NONE (INTEGRATED)" : j < nm ? "MARKET " + (j * 25) + "%" : "OWN: " + own[j - nm].name.ToUpper(); }, () => idx() / (float)Mathf.Max(1, n - 1), () => set(idx() - 1), () => set(idx() + 1), refreshInfo, pc == Cat.OS ? U.Accent : W.Yellow);
                    }
                    U.T(c, "Buy market parts at a quality tier, or use your own products (built at your cost). Own OS builds your ecosystem.", 22, U.Dim, TextAnchor.MiddleLeft, FontStyle.Normal);
                } },
                new SheetPage { icon = "chart", label = "Stats", build = c =>
                {
                    var p = b.p; Game.Refresh(p); var st = p.st; float y = Calc.Yrs(S());
                    W.Stat(c, "Performance", st.perf / Calc.PerfRef(1, y) / 2f, st.perf.ToString("0"), null); W.Stat(c, "Features", st.feat / Calc.FeatRef(1, y) / 2f, st.feat.ToString("0"), null);
                    W.Stat(c, "Efficiency", st.eff / Calc.EffRef(1, y) / 2f, st.eff.ToString("0"), null); W.Stat(c, "Reliability", Calc.Rel(p) / 100f, Calc.Rel(p).ToString("0"), null);
                    var r = U.Row(c, 10, TextAnchor.MiddleLeft); U.LE(r, 60); W.Chip(r, "COST $" + st.cost.ToString("0.00"), U.Ghost(.25f), 26); W.Chip(r, "POWER " + st.power.ToString("0.0") + "W", U.Ghost(.25f), 26);
                    U.T(c, st.info, 26, W.Yellow, TextAnchor.MiddleLeft, FontStyle.Bold);
                    W.Label(c, "FIT PER SEGMENT (vs expected performance)", 24, W.White);
                    var g = U.Row(c, 10); U.LE(g, 70);
                    for (int s = 0; s < 4; s++) { float rr = st.perf / Calc.PerfRef(s, y); W.Chip(g, K.SegName[s].ToUpper() + " " + (rr * 100).ToString("0") + "%", rr >= 1 ? U.Hex("3E9E6A") : rr >= .55f ? U.Hex("B45309") : U.Hex("B91C1C"), 22); }
                    U.T(c, "Development " + Game.Money(p.devCost) + " over " + p.devMonths.ToString("0.0") + " months with " + Game.Engineers + " engineers. Initial defect risk " + (p.defects * 100).ToString("0") + "% (reduce with QA).", 24, U.Dim, TextAnchor.MiddleLeft, FontStyle.Normal);
                    if (Game.Engineers < 1) U.T(c, "You need at least one engineer.", 26, U.Bad, TextAnchor.MiddleLeft, FontStyle.Bold);
                } } };
            pages.Insert(1, new SheetPage { icon = "phone", label = "Look", build = c =>
            {
                var p = b.p; if (p.cat != (int)Cat.Phone) { Title(c, "Case design"); Small(c, "Physical design is available for smartphones: length, width, thickness, corners, lenses, finish, colour and a folding screen."); return; }
                var k = p.look; k.Clamp(); Action re = () => { Showcase.Preview(6, p); Game.Refresh(p); };
                Title(c, "Body"); Small(c, k.Inches.ToString("0.0") + " inch screen · " + k.Mm.ToString("0.0") + " mm thick · unit cost x" + k.CostMul().ToString("0.00"));
                W.Stepper(c, "Length", () => (5.0f + 2.8f * k.len).ToString("0.0") + " in", () => k.len, () => { k.len = Mathf.Max(0, k.len - .1f); re(); }, () => { k.len = Mathf.Min(1, k.len + .1f); re(); });
                W.Stepper(c, "Width", () => Mathf.Round(k.wid * 100) + "%", () => k.wid, () => { k.wid = Mathf.Max(0, k.wid - .1f); re(); }, () => { k.wid = Mathf.Min(1, k.wid + .1f); re(); });
                W.Stepper(c, "Thickness", () => k.Mm.ToString("0.0") + " mm", () => k.thick, () => { k.thick = Mathf.Max(0, k.thick - .1f); re(); }, () => { k.thick = Mathf.Min(1, k.thick + .1f); re(); });
                W.Stepper(c, "Corner radius", () => Mathf.Round(k.corner * 100) + "%", () => k.corner, () => { k.corner = Mathf.Max(0, k.corner - .1f); re(); }, () => { k.corner = Mathf.Min(1, k.corner + .1f); re(); });
                Title(c, "Style");
                W.Stepper(c, "Rear lenses", () => k.cam.ToString(), () => (k.cam - 1) / 3f, () => { k.cam = Mathf.Max(1, k.cam - 1); re(); }, () => { k.cam = Mathf.Min(4, k.cam + 1); re(); });
                W.Stepper(c, "Finish", () => Look.MatName[k.mat], () => k.mat / 2f, () => { k.mat = (k.mat + 2) % 3; re(); }, () => { k.mat = (k.mat + 1) % 3; re(); });
                W.Stepper(c, "Colour", () => Look.ColName[k.col], () => k.col / 7f, () => { k.col = (k.col + 7) % 8; re(); }, () => { k.col = (k.col + 1) % 8; re(); });
                W.Stepper(c, "Front cut-out", () => Look.NotchName[k.notch], () => k.notch / 2f, () => { k.notch = (k.notch + 2) % 3; re(); }, () => { k.notch = (k.notch + 1) % 3; re(); });
                W.TextBtn(c, k.fold == 1 ? "FOLDING SCREEN: ON (+45% cost, premium appeal)" : "FOLDING SCREEN: OFF", k.fold == 1 ? U.Good : U.Ghost(.2f), 64, () => { k.fold = 1 - k.fold; re(); UIM.RebuildTop(); }, 22);
                Small(c, "Big and thin phones please premium and enthusiast buyers; budget buyers want a cheap, plain body.");
            } });
            pages[0].icon = "gear";
            sh = UIM.OpenSheet("Design", Ico.Cat[p0.cat], left, pages, () => { Game.Refresh(b.p); var e = Game.StartDev(b.p); if (e != null) UIM.Toast(e); else { UIM.CloseAll_NoRefresh(); Sheets.Products(); } });
        }
        static GameState S() { return Game.S; }

        // ================= LAUNCH =================


        // training run designer: scaling-law preview (Chinchilla loss, 6ND compute, real GPU throughput, data limits)
        public static void AiTrain(int mid = -1)
        {
            var S = Game.S; var a = Ai.Get(S, mid); GameObject o; ClearOverlays(); var r = Dialog(a.stage == 0 ? "Design training run" : "Train next generation", 1400, out o); r.localScale = new Vector3(.78f, .78f, 1f);
            Action again = () => { UnityEngine.Object.Destroy(o); AiTrain(mid); };
            var pl = Ai.Evaluate(S, mid, a.logN, a.logD, a.arch, a.focus);
            W.Stepper(r, "Model size", () => (Mathf.Pow(10f, a.logN) / 1e9f).ToString("0") + "B parameters", () => (a.logN - 8f) / 6.5f, () => { a.logN = Mathf.Max(8f, a.logN - .25f); again(); }, () => { a.logN = a.logN + .25f; again(); });
            W.Stepper(r, "Training tokens", () => (Mathf.Pow(10f, a.logD) / 1e12f).ToString("0.00") + "T", () => (a.logD - 9f) / 6f, () => { a.logD = Mathf.Max(9f, a.logD - .1f); again(); }, () => { a.logD = a.logD + .1f; again(); }, null, U.Accent);
            W.Stepper(r, "Alignment effort", () => Mathf.Round(a.align * 100) + "%", () => a.align, () => { a.align = Mathf.Max(0, a.align - .1f); again(); }, () => { a.align = Mathf.Min(1, a.align + .1f); again(); }, null, U.Good);
            var r1 = U.Row(r, 12); U.LE(r1, 76);
            W.TextBtn(r1, Ai.ArchName[a.arch].ToUpper(), U.Accent, 72, () => { a.arch = (a.arch + 1) % 3; again(); }, 20, true, U.OnAccent);
            W.TextBtn(r1, Ai.PrecName[a.prec].ToUpper(), U.Accent, 72, () => { a.prec = (a.prec + 1) % 3; again(); }, 20, true, U.OnAccent);
            W.TextBtn(r1, Ai.DataName[a.dstrat].ToUpper(), U.Accent, 72, () => { a.dstrat = (a.dstrat + 1) % 3; again(); }, 20, true, U.OnAccent);
            var r2 = U.Row(r, 12); U.LE(r2, 76);
            W.TextBtn(r2, ("FOCUS: " + Ai.Focus[a.focus]).ToUpper(), U.Ghost(.25f), 72, () => { a.focus = (a.focus + 1) % 4; again(); }, 22);
            W.TextBtn(r2, "AUTO (CHINCHILLA)", U.Good, 72, () => { var b = Ai.Best(S, mid, a.arch, a.focus); a.logN = b.logN; a.logD = b.logD; again(); }, 22);
            Func<float, string> sci = v => v.ToString("0.0e+0");
            U.T(r, "Compute " + sci(pl.C) + " FLOPs · " + pl.months.ToString("0.0") + " months · " + (a.units).ToString("0") + " own clusters" + (pl.rent > .05f ? " + " + pl.rent.ToString("0.0") + " rented" : "") + " · run cost " + Game.Money(pl.cost), 26, W.White, TextAnchor.MiddleLeft, FontStyle.Normal);
            U.T(r, "Data needed " + (Mathf.Pow(10f, a.logD) / 1e12f).ToString("0.00") + "T of " + (pl.tokens / 1e12f).ToString("0.00") + "T tokens you can use" + (pl.tokOk ? "" : "  (NOT ENOUGH DATA)"), 26, pl.tokOk ? U.Good : U.Bad, TextAnchor.MiddleLeft, FontStyle.Normal);
            float q = Ai.QFromLoss(S, mid, pl.L, a.focus, false, a.align);
            W.Stat(r, "Predicted loss", Mathf.Clamp01((3.2f - pl.L) / 1.5f), pl.L.ToString("0.00") + " (floor 1.69)", U.Accent); W.Stat(r, "Predicted quality", Mathf.Clamp01(q / 2f), q.ToString("0.00") + (q < .9f ? "  TOO WEAK" : ""), q >= .9f ? U.Good : U.Bad);
            W.Stat(r, "Inference cost / user", Mathf.Clamp01(pl.inferUser / 4f), "$" + pl.inferUser.ToString("0.00") + "/mo", W.Yellow);
            var row = U.Row(r, 16); U.LE(row, 110); W.TextBtn(row, "CANCEL", U.Ghost(.2f), 110, () => UnityEngine.Object.Destroy(o), 36);
            W.TextBtn(row, "START TRAINING", U.Good, 110, () => { var e = Ai.StartTraining(S, mid); if (e != null) UIM.Toast(e); else { UnityEngine.Object.Destroy(o); UIM.RebuildTop(); } }, 36);
        }



        static int sReg, sSrc, sCool; static float sMw = 10f;
        // datacenter designer: region, power source, cooling and capacity; real build times and costs
        public static void AiSite()
        {
            var S = Game.S; GameObject o; ClearOverlays(); var r = Dialog("Build a datacenter", 1400, out o); r.localScale = new Vector3(.8f, .8f, 1f);
            Action again = () => { UnityEngine.Object.Destroy(o); AiSite(); };
            U.Chooser(r, "Region", System.Array.ConvertAll(new[] { 0, 1, 2, 3 }, i => Ai.RegionName[i] + (Ai.RegionOpen(S, i) ? "" : "  [" + Ai.RegionLock(i) + "]")), sReg, i => { sReg = i; again(); }); U.Chooser(r, "Power source", Ai.SourceName, sSrc, i => { sSrc = i; again(); }); U.Chooser(r, "Cooling", Ai.CoolName, sCool, i => { sCool = i; again(); });
            W.Stepper(r, "Capacity", () => sMw.ToString("0") + " MW", () => Mathf.Clamp01(Mathf.Log10(sMw) / 4f), () => { sMw = Mathf.Max(1f, sMw > 100 ? sMw - 100 : sMw > 10 ? sMw - 10 : sMw - 1); again(); }, () => { sMw = sMw >= 100 ? sMw + 100 : sMw >= 10 ? sMw + 10 : sMw + 1; again(); });
            float cost = Ai.SiteCost(sSrc, sCool, sMw); int months = new[] { 6, 10, 9, 48 }[sSrc] + (int)(sMw / 40f); float pue = new[] { 1.5f, 1.2f, 1.08f }[sCool] + new[] { -.12f, 0f, .15f, .2f }[sReg];
            U.T(r, "Cost " + Game.Money(cost) + " · online in " + months + " months · PUE " + pue.ToString("0.00") + " · supports about " + Mathf.Floor(sMw * new[] { 1f, 1f, .45f, 1f }[sSrc] / Ai.MwPerUnit) + " clusters\nNow: " + Ai.Need(S).ToString("0.0") + " MW needed, " + Ai.SiteMW(S).ToString("0.0") + " MW available." + (Ai.Need(S) > Ai.SiteMW(S) ? " Short of power: your clusters are throttled." : ""), 26, W.White, TextAnchor.MiddleLeft, FontStyle.Normal);
            var row = U.Row(r, 16); U.LE(row, 110); W.TextBtn(row, "CANCEL", U.Ghost(.2f), 110, () => UnityEngine.Object.Destroy(o), 36);
            W.TextBtn(row, Ai.RegionOpen(S, sReg) ? "BUILD" : "LOCKED", U.Good, 110, () => { var e = Ai.BuildSite(S, sReg, sSrc, sCool, sMw); if (e != null) UIM.Toast(e); else { UnityEngine.Object.Destroy(o); UIM.RebuildTop(); } }, 40);
        }

        static string fName = ""; static int fCap, fTier = 1; static float fDepth = .5f;
        // feature designer: invent your own AI feature (what it does, how it runs, how deep it goes), then attach it to any product
        public static void AiFeature()
        {
            var S = Game.S; GameObject o; ClearOverlays(); var r = Dialog("Design an AI feature", 1400, out o); r.localScale = new Vector3(.8f, .8f, 1f);
            Action again = () => { UnityEngine.Object.Destroy(o); AiFeature(); };
            U.Input(r, fName, v => fName = v, 32);
            U.Chooser(r, "What it does", Ai.CapName, fCap, i => { fCap = i; again(); });
            U.Chooser(r, "How it runs", new[] { Ai.Tier[1], Ai.Tier[2], Ai.Tier[3] }, fTier - 1, i => { fTier = i + 1; again(); });
            W.Stepper(r, "Integration depth", () => Mathf.Round(fDepth * 100) + "%", () => fDepth, () => { fDepth = Mathf.Max(.1f, fDepth - .1f); again(); }, () => { fDepth = Mathf.Min(1f, fDepth + .1f); again(); });
            float fit = Ai.FitPreview(S, fCap, fTier); float unit = fTier == 2 ? 1f + 3f * fDepth : fTier == 3 ? 3f + 5f * fDepth : 0f;
            U.T(r, "Fit with your model: " + Mathf.Round(fit * 100) + "%" + (fit < .7f ? "  (your model is not built for this: train a matching focus)" : "") + "\nDesign cost " + Game.Money(Ai.DesignCost(fDepth, fTier)) + " · +$" + unit.ToString("0.0") + " per unit" + (fTier == 1 ? " · cloud inference per active device" : ""), 26, fit < .7f ? U.Warn : W.White, TextAnchor.MiddleLeft, FontStyle.Normal);
            var row = U.Row(r, 16); U.LE(row, 110); W.TextBtn(row, "CANCEL", U.Ghost(.2f), 110, () => UnityEngine.Object.Destroy(o), 36);
            W.TextBtn(row, "CREATE FEATURE", U.Good, 110, () => { var e = Ai.CreateFeature(S, fName, fCap, fTier, fDepth); if (e != null) UIM.Toast(e); else { fName = ""; UnityEngine.Object.Destroy(o); UIM.RebuildTop(); } }, 36);
        }


        public static void AiAdvisor()
        {
            var S = Game.S; GameObject o; ClearOverlays(); var r = Dialog("AI advisor", 1300, out o); r.localScale = new Vector3(.85f, .85f, 1f);
            foreach (var line in Ai.LocalAdvice(S)) U.T(r, "• " + line, 26, W.White, TextAnchor.MiddleLeft, FontStyle.Normal);
            var g = U.T(r, Gemini.Key.Length > 10 ? "Asking Gemini..." : "Add a Gemini API key in Company > System for adaptive advice from the model.", 26, U.Accent, TextAnchor.MiddleLeft, FontStyle.Normal);
            if (Gemini.Key.Length > 10) Gemini.Advise(S, t => { if (g != null) g.text = t != null ? "Gemini: " + t : "Gemini unavailable (" + Gemini.LastError + "). The offline advice above still applies."; });
            var row = U.Row(r, 16); U.LE(row, 100); W.TextBtn(row, "CLOSE", U.Accent, 96, () => UnityEngine.Object.Destroy(o), 36, true, U.OnAccent);
        }

        public static void AiRelease(int mid = -1)
        {
            var S = Game.S; var a = Ai.Get(S, mid); GameObject o; ClearOverlays(); var r = Dialog("Release " + (string.IsNullOrEmpty(a.name) ? "your model" : a.name), 1400, out o); r.localScale = new Vector3(.78f, .78f, 1f);
            Action again = () => { UnityEngine.Object.Destroy(o); AiRelease(mid); };
            U.Input(r, a.name, v => a.name = v, 32);
            U.Chooser(r, "Release strategy", Ai.Strat, a.strategy, i => { a.strategy = i; if (i == 0 || i == 5) a.price = 0; else if (a.price <= 0) a.price = 20; again(); }, Ai.StratHint[a.strategy]);
            U.Chooser(r, "Target audience", Ai.Aud, a.audience, i => { a.audience = i; again(); });
            U.Chooser(r, "Availability", Ai.Avail, a.avail, i => { a.avail = i; again(); });
            W.Stepper(r, "Price ($/user/month)", () => "$" + a.price.ToString("0"), () => a.price / 100f, () => { a.price = Mathf.Max(0, a.price - 5); again(); }, () => { a.price = Mathf.Min(100, a.price + 5); again(); });
            W.Stepper(r, "Usage limits (100% = unlimited)", () => Mathf.Round(a.limit * 100) + "%", () => a.limit, () => { a.limit = Mathf.Max(0, a.limit - .1f); again(); }, () => { a.limit = Mathf.Min(1, a.limit + .1f); again(); }, null, U.Accent);
            var tg = U.Row(r, 16); U.LE(tg, 80);
            W.TextBtn(tg, "API ACCESS: " + (a.api ? "ON" : "OFF"), a.api ? U.Good : U.Ghost(.2f), 76, () => { a.api = !a.api; again(); }, 26);
            W.TextBtn(tg, "DEV TOOLS: " + (a.devTools ? "ON ($30k/mo)" : "OFF"), a.devTools ? U.Good : U.Ghost(.2f), 76, () => { a.devTools = !a.devTools; again(); }, 26);
            var ap = Ai.Appeal(S, mid, a); float[] pool = { .6f, .3f, .1f }; float score = 0; for (int k = 0; k < 3; k++) score += pool[k] * ap[k] / (ap[k] + .6f);
            U.T(r, "Consumers " + Mathf.Round(ap[0] / (ap[0] + .6f) * 100) + "%  ·  Developers " + Mathf.Round(ap[1] / (ap[1] + .6f) * 100) + "%  ·  Enterprises " + Mathf.Round(ap[2] / (ap[2] + .6f) * 100) + "%", 26, U.Accent, TextAnchor.MiddleLeft, FontStyle.Normal);
            W.Stat(r, "Market disruption score", score, Mathf.Round(score * 100) + "", W.Yellow);
            var row = U.Row(r, 16); U.LE(row, 110); W.TextBtn(row, "LATER", U.Ghost(.2f), 110, () => UnityEngine.Object.Destroy(o), 36);
            W.TextBtn(row, "RELEASE", U.Good, 110, () => { var e = Ai.Release(S, mid); if (e != null) UIM.Toast(e); else { UnityEngine.Object.Destroy(o); UIM.RebuildTop(); } }, 40);
        }

        public static void LaunchDialog(Product p)
        {
            var S = Game.S; float y = Calc.Yrs(S); GameObject o; var r = Dialog("Launch " + p.name, 1300, out o);
            float sug = Mathf.Round(Mathf.Max(p.st.cost * 1.25f, Calc.PriceRef(p.cat, 1) * Mathf.Pow(p.st.perf / Calc.PerfRef(1, y), .8f) * .95f)); float price = sug, camp = Mathf.Min(100000f, Mathf.Max(0, S.cash * .1f));
            float step = sug < 100 ? 1 : sug < 1000 ? 5 : 10; float max = Mathf.Max(sug * 2.2f, p.st.cost * 3f), min = Mathf.Max(1, Mathf.Ceil(p.st.cost / step) * step); p.launchMonth = Game.Month;
            var sU = W.StatLive(r, "Units / month", U.Accent); var sR = W.StatLive(r, "Revenue", W.Yellow); var sP = W.StatLive(r, "Gross profit", U.Good); var warn = U.T(r, "", 26, U.Warn, TextAnchor.MiddleLeft, FontStyle.Bold); var segT = U.T(r, "", 24, W.White, TextAnchor.MiddleLeft, FontStyle.Normal);
            Action upd = () =>
            {
                p.price = price; p.hype = .15f + .4f * camp / (camp + 200000f); float tot = Market.Forecast(S, p); string seg = "";
                for (int s = 0; s < 4; s++) { var d = Market.Split(S, p.cat, s, p); float v; if (d.TryGetValue(p, out v)) seg += K.SegName[s].ToUpper() + " " + N(v) + "   "; }
                sU(tot / 30000f, N(tot)); sR(tot * price / 3e6f, Game.Money(tot * price)); sP(Mathf.Max(0, tot * (price - p.st.cost)) / 2e6f, Game.Money(tot * (price - p.st.cost))); segT.text = seg;
                warn.text = p.cat != (int)Cat.OS && tot * Defs.C[p.cat].capCost > Game.Capacity ? "DEMAND EXCEEDS FACTORY CAPACITY: EXPAND OR OUTSOURCE" : "";
            };
            float pm = Mathf.Max(step, (max - min) / 40f); pm = Mathf.Max(step, Mathf.Round(pm / step) * step);
            W.Stepper(r, "Price", () => "$" + price.ToString("0"), () => (price - min) / (max - min), () => price = Mathf.Max(min, price - pm), () => price = Mathf.Min(max, price + pm), upd);
            W.Stepper(r, "Launch campaign", () => Game.Money(camp), () => camp / 1500000f, () => camp = Mathf.Max(0, camp - 50000), () => camp = Mathf.Min(1500000, camp + 50000), upd, U.Accent);
            upd();
            var row = U.Row(r, 16); U.LE(row, 110); W.TextBtn(row, "CANCEL", U.Ghost(.2f), 110, () => UnityEngine.Object.Destroy(o), 36);
            W.TextBtn(row, "LAUNCH", U.Good, 110, () => { if (S.cash < camp) { UIM.Toast("Not enough cash for the campaign"); return; } Game.Launch(p, price, Mathf.Max(500, Market.Forecast(S, p)), camp); UnityEngine.Object.Destroy(o); }, 40);
        }
    }
}
