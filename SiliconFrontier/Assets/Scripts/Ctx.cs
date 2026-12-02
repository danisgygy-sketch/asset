using System.Collections.Generic;
using System.Linq;
using UnityEngine;
using UnityEngine.UI;

namespace SF
{
    // Context panel shown when a campus building is selected: relevant stats and actions, slides in from the right.
    public static class Ctx
    {
        static RectTransform panel, body; static string key = ""; static float target = 640, cur = 640; const float W_ = 590;

        public static void Build(RectTransform hud)
        {
            var img = U.Img(hud, new Color(U.Panel.r, U.Panel.g, U.Panel.b, .97f)); panel = img.rectTransform; panel.anchorMin = new Vector2(1, 0); panel.anchorMax = new Vector2(1, 1); panel.pivot = new Vector2(1, .5f);
            panel.offsetMin = new Vector2(-W_ - 24, UIM.NavH + 20); panel.offsetMax = new Vector2(-24, -(UIM.TopH + 20)); var o = img.gameObject.AddComponent<Outline>(); o.effectColor = U.Ghost(.08f); o.effectDistance = new Vector2(2, -2);
            body = U.Obj("Body", panel); U.Fill(body); var v = body.gameObject.AddComponent<VerticalLayoutGroup>(); v.padding = new RectOffset(26, 26, 22, 22); v.spacing = 12; v.childControlWidth = v.childControlHeight = true; v.childForceExpandWidth = true; v.childForceExpandHeight = false;
            panel.gameObject.SetActive(false); Slide(false, true);
        }

        static void Slide(bool open, bool instant = false) { target = open ? 0 : W_ + 60; if (instant) cur = target; Apply(); }
        static void Apply() { if (panel == null) return; panel.anchoredPosition = new Vector2(cur, 0); }

        public static void Tick(float dt)
        {
            if (panel == null) return; if (Mathf.Abs(cur - target) > .5f) { cur = Mathf.Lerp(cur, target, 1f - Mathf.Exp(-dt * 12f)); Apply(); } else if (target > 0 && panel.gameObject.activeSelf) { panel.gameObject.SetActive(false); }
        }

        public static void Show(string k) { if (string.IsNullOrEmpty(k)) { Hide(); return; } key = k; panel.gameObject.SetActive(true); Fill(); Slide(true); }
        public static void Hide() { key = ""; Slide(false); }
        public static void Refresh() { if (!string.IsNullOrEmpty(key) && panel != null && panel.gameObject.activeSelf) Fill(); }

        static void Block(Transform p, string label, float v, string val, Color c)
        {
            var b = U.Obj("blk", p); var vl = b.gameObject.AddComponent<VerticalLayoutGroup>(); vl.spacing = 4; vl.childControlWidth = vl.childControlHeight = true; vl.childForceExpandWidth = true; vl.childForceExpandHeight = false;
            var r = U.Row(b, 10, TextAnchor.MiddleLeft); U.LE(r, 30); var l = W.Label(r, label.ToUpper(), 22, U.Dim); U.LE(l, -1, -1, 1); l.horizontalOverflow = HorizontalWrapMode.Overflow; W.Label(r, val, 26, W.White, TextAnchor.MiddleRight);
            var bg = U.Img(b, U.Ghost(.09f)); U.LE(bg.rectTransform, 14); var f = U.Img(bg.transform, c); f.rectTransform.anchorMin = Vector2.zero; f.rectTransform.anchorMax = new Vector2(Mathf.Clamp01(v), 1); f.rectTransform.offsetMin = f.rectTransform.offsetMax = Vector2.zero;
        }

        static void Header(string icon, string title, Color c, int stars = -1)
        {
            var r = U.Row(body, 14, TextAnchor.MiddleLeft); U.LE(r, 74); var ic = U.Img(r, new Color(c.r, c.g, c.b, .2f)); U.LE(ic.rectTransform, 66, 66, 0); var i2 = W.Icon(ic.transform, icon, c, 42); i2.rectTransform.anchorMin = i2.rectTransform.anchorMax = new Vector2(.5f, .5f); i2.rectTransform.sizeDelta = new Vector2(42, 42); i2.rectTransform.anchoredPosition = Vector2.zero;
            var col = U.Obj("c", r); var cv = col.gameObject.AddComponent<VerticalLayoutGroup>(); cv.childControlWidth = cv.childControlHeight = true; cv.childForceExpandHeight = false; U.LE(col, -1, -1, 1);
            var t = W.Label(col, title.ToUpper(), title.Length > 18 ? 27 : 32, W.White); t.horizontalOverflow = HorizontalWrapMode.Overflow;
            if (stars >= 0) { var sr = U.Row(col, 2, TextAnchor.MiddleLeft); U.LE(sr, 28); for (int i = 0; i < 5; i++) W.Icon(sr, "star", i < stars ? c : U.Ghost(.18f), 24); }
            W.RoundBtn(r, "close", U.Ghost(.12f), 56, () => Campus.Deselect());
        }

        static void Btn(string label, Color c, System.Action a, bool en = true) { W.TextBtn(body, label, c, 76, a, 26, en, en ? (Color?)U.Panel : null); }
        static void Sub(string t) { var x = W.Label(body, t.ToUpper(), 22, U.Dim); U.LE(x, 34); }

        static void Fill()
        {
            U.Clear(body); var S = Game.S; if (S == null) return;
            switch (key)
            {
                case "lab":
                {
                    var c = UIM.NavCol[1]; Header("flask", "Research Laboratory", c, S.labLevel);
                    int rd = Game.Count(Dept.RnD), busy = S.staff.Count(e => e.dept == 0 && e.busy >= 0);
                    Block(body, "Laboratory level", S.labLevel / 5f, "Lv " + S.labLevel + " / 5", c); Block(body, "Research capacity", rd == 0 ? 0 : busy / (float)rd, busy + " / " + rd + " busy", c);
                    float q = Mathf.Clamp01(S.labLevel * .17f + S.knowledge.Average() / 400f); Block(body, "Equipment quality", q, (q * 100).ToString("0") + "%", c);
                    Sub("Active projects (" + S.projects.Count + ")");
                    if (S.projects.Count == 0) { var t = U.T(body, "No research running. Start one to improve your technology.", 24, U.Dim, TextAnchor.UpperLeft, FontStyle.Normal); }
                    foreach (var p in S.projects.Take(3)) Block(body, p.name, p.progress, (p.progress * 100).ToString("0") + "%", K.DomCol[p.domain]);
                    U.Space(body, 4); Btn("OPEN RESEARCH", c, () => UIM.NavTo(1)); Btn(S.labLevel >= 5 ? "LAB MAX LEVEL" : "UPGRADE LAB  " + Game.Money(Game.LabCost()), U.Ghost(.85f), () => { var e = Game.UpgradeLab(); if (e != null) UIM.Toast(e); }, S.labLevel < 5 && S.cash >= Game.LabCost()); break;
                }
                case "factory":
                {
                    var c = UIM.NavCol[3]; Header("factory", "Manufacturing Facility", c, Mathf.Clamp(1 + (int)(Game.Capacity / 6000f), 1, 5));
                    var live = S.products.Where(p => p.state == (int)PState.OnMarket && p.cat != (int)Cat.OS).ToList(); float used = live.Where(p => !p.outsource).Sum(p => Mathf.Max(p.lastSold, 0) * Defs.C[p.cat].capCost); float sold = live.Sum(p => p.lastSold), inv = live.Sum(p => p.inventory);
                    Block(body, "Production capacity", Mathf.Clamp01(used / Mathf.Max(1, Game.Capacity)), Fmt(used) + " / " + Fmt(Game.Capacity), used > Game.Capacity ? U.Bad : c);
                    Block(body, "Current production", Mathf.Clamp01(sold / Mathf.Max(1, Game.Capacity)), Fmt(sold) + " units / mo", c); Block(body, "Inventory", Mathf.Clamp01(inv / Mathf.Max(1, Game.Capacity * 1.5f)), Fmt(inv) + " units", U.Accent);
                    string st = live.Count == 0 ? "IDLE" : live.Exists(p => p.shortfall > 1) ? "OVER CAPACITY" : live.Exists(p => p.outsource) ? "OUTSOURCING" : "RUNNING"; Color sc = st == "RUNNING" ? U.Good : st == "IDLE" ? U.Dim : st == "OVER CAPACITY" ? U.Bad : U.Warn;
                    Sub("Operational status"); var r = U.Row(body, 8, TextAnchor.MiddleLeft); U.LE(r, 48); W.Chip(r, st, sc, 24);
                    U.Space(body, 4); Btn("OPEN MANUFACTURING", c, () => UIM.NavTo(3)); Btn("EXPAND +3000  " + Game.Money(250000), U.Ghost(.85f), () => { var e = Game.BuyCapacity(); if (e != null) UIM.Toast(e); }, S.capacityQueued <= 0 && S.cash >= 250000); break;
                }
                case "studio":
                {
                    var c = UIM.NavCol[2]; Header("chip", "Product Design Studio", c);
                    Block(body, "Engineers", Mathf.Clamp01(Game.Engineers / 8f), Game.Engineers + " staff", c); var dev = S.products.Where(p => p.state == (int)PState.Developing).ToList(); var qa = S.products.Where(p => p.state == (int)PState.Testing).ToList();
                    Sub("In development (" + dev.Count + ")"); foreach (var p in dev.Take(3)) Block(body, p.name, p.progress, ((1 - p.progress) * p.devMonths).ToString("0.0") + " mo", c);
                    if (qa.Count > 0) { Sub("Ready for QA / launch"); foreach (var p in qa.Take(2)) { var t = W.Label(body, p.name.ToUpper(), 26, U.Good); } }
                    Block(body, "Released products", Mathf.Clamp01(S.products.Count(p => p.state == (int)PState.OnMarket) / 9f), S.products.Count(p => p.state == (int)PState.OnMarket) + " live", U.Accent);
                    U.Space(body, 4); Btn("DESIGN NEW PRODUCT", c, () => Designers.ProductDesigner(Game.NewProduct(0), true)); Btn("OPEN PRODUCTS", U.Ghost(.85f), () => UIM.NavTo(2)); break;
                }
                case "hq":
                {
                    var c = UIM.NavCol[5]; Header("building", "Company Headquarters", c, S.stage);
                    if (S.stage + 1 < K.StageVal.Length) Block(body, "Progress to " + K.Stage[S.stage + 1], Mathf.Clamp01((S.valuation - K.StageVal[S.stage]) / (K.StageVal[S.stage + 1] - K.StageVal[S.stage])), Game.Money(S.valuation), c);
                    Block(body, "Staff", S.staff.Count / (float)Game.StaffCap, S.staff.Count + " / " + Game.StaffCap, U.Accent); Block(body, "Office level", S.officeLevel / 5f, "Lv " + S.officeLevel + " / 5", c);
                    Block(body, "Reputation", S.rep / 100f, S.rep.ToString("0"), S.rep >= 50 ? U.Good : U.Warn);
                    if (S.stage < 4) { Sub("Next stage unlocks"); var uk = U.T(body, new[] { "Cafe, gym, Series A funding, framework contracts, more staff", "Museum of Tech, bus and EV traffic, port crane, Series B, university", "Quantum lab, IPO and the stock exchange, bigger datacenters", "A global ecosystem: the way out of Gulugulu's shadow" }[S.stage], 22, U.Dim, TextAnchor.UpperLeft); U.LE(uk, 90); }
                    U.Space(body, 4); Btn("OPEN COMPANY", c, () => UIM.NavTo(5)); Btn(S.officeLevel >= 5 ? "OFFICE MAX LEVEL" : "UPGRADE OFFICE  " + Game.Money(Game.OfficeCost()), U.Ghost(.85f), () => { var e = Game.UpgradeOffice(); if (e != null) UIM.Toast(e); }, S.officeLevel < 5 && S.cash >= Game.OfficeCost()); break;
                }
                case "museum":
                {
                    var c = UIM.NavCol[1]; Header("star", "Museum of Tech", c); var done = S.products.Where(p => p.state == (int)PState.OnMarket || p.state == (int)PState.Retired).ToList(); double units = done.Sum(p => p.totalSold);
                    Block(body, "Products launched", Mathf.Min(1f, done.Count / 20f), done.Count + " (goal 20)", c); Block(body, "Units sold, all time", Mathf.Min(1f, (float)(units / 1e6)), units >= 1e6 ? (units / 1e6).ToString("0.0") + "M" : units.ToString("0"), U.Accent);
                    Block(body, "Patents filed", Mathf.Min(1f, S.patents.Count / 10f), S.patents.Count.ToString(), U.Good); Sub("Hall of fame");
                    foreach (var p in done.OrderByDescending(x => x.totalSold).Take(5)) Block(body, p.name, Mathf.Clamp01(p.rating / 5f), (p.rating > 0 ? p.rating.ToString("0.0") + " stars · " : "") + (p.totalSold >= 1000 ? (p.totalSold / 1000).ToString("0.0") + "k" : p.totalSold.ToString("0")) + " sold", W.Yellow);
                    if (done.Count == 0) Sub("Nothing on display yet: launch your first product"); break;
                }
                case "sign":
                {
                    var c = UIM.NavCol[4]; Header("chart", "Brand & Marketing", c);
                    Block(body, "Brand awareness", S.brand / 100f, S.brand.ToString("0") + " / 100", c); Block(body, "Market reach", Calc.Reach(S.brand) / .6f, (Calc.Reach(S.brand) * 100).ToString("0.0") + "%", c); Block(body, "Reputation", S.rep / 100f, S.rep.ToString("0"), S.rep >= 50 ? U.Good : U.Warn);
                    Sub("Monthly marketing budget"); W.Stepper(body, "Budget", () => Game.Money(S.marketing), () => S.marketing / 2000000f, () => S.marketing = Mathf.Max(0, S.marketing - 25000), () => S.marketing = Mathf.Min(2000000, S.marketing + 25000), null, c, 230);
                    U.Space(body, 4); Btn("OPEN MARKET", c, () => UIM.NavTo(4)); break;
                }
            }
        }
        static string Fmt(float v) { return v >= 1000 ? (v / 1000f).ToString("0.0") + "k" : v.ToString("0"); }
    }
}
