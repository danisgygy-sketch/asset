using System;
using System.Collections.Generic;
using System.Linq;
using UnityEngine;
using UnityEngine.UI;

namespace SF
{
    // Visual list screens: icon cards, bars and tiles instead of paragraphs.
    public static class Sheets
    {
        static string N(float v) { return v >= 1e6f ? (v / 1e6f).ToString("0.0") + "M" : v >= 1000 ? (v / 1000f).ToString("0.0") + "k" : v.ToString("0"); }
        static void Err(string e) { if (e != null) { UIM.Toast(e); Sfx.Play("error"); } }
        static string Hx(Color c) { return "#" + ColorUtility.ToHtmlStringRGB(c); }

        public static RectTransform Card(Transform p, float h = -1, float a = .14f)
        {
            var img = U.Img(p, new Color(1, 1, 1, a)); var r = img.rectTransform; var v = r.gameObject.AddComponent<VerticalLayoutGroup>(); v.padding = new RectOffset(20, 20, 16, 16); v.spacing = 8;
            v.childControlWidth = v.childControlHeight = true; v.childForceExpandWidth = true; v.childForceExpandHeight = false; if (h > 0) U.LE(r, h); return r;
        }
        public static RectTransform Grid(Transform p, int cols, float cellH)
        {
            var r = U.Obj("Grid", p); var g = r.gameObject.AddComponent<GridLayoutGroup>(); g.constraint = GridLayoutGroup.Constraint.FixedColumnCount; g.constraintCount = cols;
            g.cellSize = new Vector2((1100f - (cols - 1) * 16) / cols, cellH); g.spacing = new Vector2(16, 16); return r;
        }
        static RectTransform HRow(Transform p, float h, float sp = 12) { var r = U.Row(p, sp, TextAnchor.MiddleLeft); U.LE(r, h); return r; }
        static void Title(Transform p, string t) { var x = W.Label(p, t, 30, W.Yellow); U.LE(x, 52); }
        static Text Small(Transform p, string t, Color? c = null) { return U.T(p, t, 24, c ?? U.Dim, TextAnchor.MiddleLeft, FontStyle.Normal); }

        // ================= RESEARCH =================
        public static void Research()
        {
            var S = Game.S;
            UIM.OpenSheet("Research", "flask", left =>
            {
                Title(left, "Knowledge");
                for (int d = 0; d < 8; d++) W.Stat(left, K.Dom[d].Split(' ')[0], Mathf.Clamp01(S.knowledge[d] / 300f), S.knowledge[d].ToString("0"), K.DomCol[d]);
                U.Space(left, 6);
                W.TextBtn(left, "+ NEW RESEARCH", U.Good, 96, () => Designers.ResearchDesigner(Game.NewDraft(0)), 36);
            }, new List<SheetPage> {
                new SheetPage { icon = "flask", label = "Lab", build = c =>
                {
                    if (S.projects.Count > 0) Title(c, "In progress");
                    foreach (var p in S.projects)
                    {
                        var pp = p; var cd = Card(c, 170); var r = HRow(cd, 74); W.Icon(r, Ico.Dom[p.domain], K.DomCol[p.domain], 60); var t = W.Label(r, p.name.ToUpper(), 34); U.LE(t, -1, -1, 1);
                        var xb = W.RoundBtn(r, "trash", U.Ghost(.15f), 64, () => Designers.Confirm("Cancel " + pp.name + "? Spent money is lost.", () => Game.CancelResearch(pp)));
                        W.Stat(cd, "PROGRESS", p.progress, (p.progress * 100).ToString("0") + "% · " + ((1 - p.progress) * p.months).ToString("0.0") + " mo", W.Yellow);
                    }
                    Title(c, "Technologies");
                    var g = Grid(c, 2, 250);
                    foreach (var t in S.techs.OrderBy(x => x.baseline).ThenByDescending(x => x.month))
                    {
                        var tt = t; var cd = Card(g, -1, t.baseline ? .08f : .16f); var r = HRow(cd, 60); W.Icon(r, Ico.Dom[t.domain], K.DomCol[t.domain], 50);
                        var n = W.Label(r, t.name.ToUpper() + (t.gen > 1 ? "  G" + t.gen : ""), 26); U.LE(n, -1, -1, 1); n.horizontalOverflow = HorizontalWrapMode.Overflow;
                        int shown = 0; for (int i = 0; i < 6; i++) if (Mathf.Abs(t.fx[i]) > .005f && shown++ < 3) W.Stat(cd, K.Par[i], Mathf.Clamp01(Mathf.Abs(t.fx[i]) / 2f), (t.fx[i] > 0 ? "+" : "") + t.fx[i].ToString("0.00"), t.fx[i] > 0 ? U.Good : U.Bad);
                        if (shown == 0) Small(cd, "Starting technology");
                        if (!t.baseline) W.TextBtn(cd, "BUILD ON THIS", U.Ghost(.2f), 56, () => { var d = Game.NewDraft(tt.domain); d.baseTech = tt.id; d.approaches = 1 << (int)Approach.Refine; Designers.ResearchDesigner(d); }, 24);
                    }
                } },
                new SheetPage { icon = "bulb", label = "History", build = c =>
                {
                    if (S.researchLog.Count == 0) Small(c, "No finished research yet.");
                    foreach (var l in S.researchLog)
                    {
                        var col = l.outcome == "Breakthrough" ? U.Good : l.outcome == "Success" ? U.Accent : l.outcome == "Failure" ? U.Bad : U.Warn;
                        var cd = Card(c, -1, .12f); var r = HRow(cd, 56); W.Chip(r, l.outcome.ToUpper(), col, 22); var t = W.Label(r, l.name.ToUpper(), 28); U.LE(t, -1, -1, 1); Small(r, Game.MonthStr(l.month));
                        if (l.note != "") Small(cd, l.note);
                    }
                } } }, null, true);
        }

        // ================= PRODUCTS =================
        static Color StateCol(PState s) { return s == PState.OnMarket ? U.Good : s == PState.Testing ? U.Warn : U.Accent; }

        public static void Products()
        {
            var S = Game.S;
            UIM.OpenSheet("Products", "chip", left =>
            {
                float rev = S.products.Sum(p => p.lastRevenue), sold = S.products.Sum(p => p.lastSold);
                Title(left, "Last month"); W.Stat(left, "Revenue", Mathf.Clamp01(rev / 2e6f), Game.Money(rev), W.Yellow); W.Stat(left, "Units sold", Mathf.Clamp01(sold / 30000f), N(sold), U.Accent);
                float used = S.products.Where(p => p.state == (int)PState.OnMarket && p.cat != (int)Cat.OS && !p.outsource).Sum(p => (p.auto ? Mathf.Max(p.lastSold, 0) : p.target) * Defs.C[p.cat].capCost);
                Title(left, "Factory"); W.Stat(left, "Capacity", Mathf.Clamp01(used / Mathf.Max(1, Game.Capacity)), N(used) + "/" + N(Game.Capacity), used > Game.Capacity ? U.Bad : U.Good);
                if (S.capacityQueued > 0) Small(left, "Expansion +" + S.capacityQueued + " in " + S.capacityMonths + " months");
                W.TextBtn(left, "EXPAND +3000  (" + Game.Money(250000) + ")", U.Ghost(.2f), 70, () => Err(Game.BuyCapacity()), 26, S.capacityQueued <= 0);
                U.Space(left, 8); W.TextBtn(left, "+ DESIGN PRODUCT", U.Good, 96, () => Designers.ProductDesigner(Game.NewProduct(0), true), 36);
            }, new List<SheetPage> { new SheetPage { icon = "chip", label = "Products", build = c =>
            {
                var list = S.products.Where(p => p.state != (int)PState.Retired).OrderBy(p => p.state == (int)PState.OnMarket ? 1 : 0).ToList();
                if (list.Count == 0) { var e = Card(c); Small(e, "No products yet. Tap DESIGN PRODUCT: a CPU or RAM stick is a good first step."); }
                var g = Grid(c, 2, 470);
                foreach (var p in list) ProductCard(g, p);
            } } }, null, true);
        }

        static void ProductCard(Transform g, Product p)
        {
            var pp = p; var d = Defs.C[p.cat]; var S = Game.S; float y = Calc.Yrs(S); var cd = Card(g, -1, .15f);
            var r = HRow(cd, 90); W.Icon(r, Ico.Cat[p.cat], StateCol((PState)p.state), 78); var nm = W.Label(r, p.name.ToUpper(), 32); U.LE(nm, -1, -1, 1); nm.horizontalOverflow = HorizontalWrapMode.Overflow;
            W.Chip(r, ((PState)p.state == PState.OnMarket ? "LIVE" : (PState)p.state == PState.Testing ? "QA" : "DEV"), StateCol((PState)p.state), 22);
            W.Stat(cd, "Performance", p.st.perf / Calc.PerfRef(1, y) / 2f, p.st.perf.ToString("0"), null); W.Stat(cd, "Features", p.st.feat / Calc.FeatRef(1, y) / 2f, p.st.feat.ToString("0"), null);
            W.Stat(cd, "Efficiency", p.st.eff / Calc.EffRef(1, y) / 2f, p.st.eff.ToString("0"), null); W.Stat(cd, "Reliability", Calc.Rel(p) / 100f, Calc.Rel(p).ToString("0"), null);
            switch ((PState)p.state)
            {
                case PState.Developing:
                    W.Stat(cd, "Development", p.progress, ((1 - p.progress) * p.devMonths).ToString("0.0") + " mo left", W.Yellow);
                    W.TextBtn(cd, "CANCEL", U.Ghost(.15f), 60, () => Designers.Confirm("Cancel " + pp.name + "?", () => { pp.state = (int)PState.Retired; Game.Notify(); }), 24); break;
                case PState.Testing:
                    Small(cd, "Defect risk " + (p.defects > .1f ? "HIGH" : p.defects > .05f ? "MEDIUM" : "LOW") + " · QA " + p.qaRounds + "/3");
                    var b = HRow(cd, 76); W.TextBtn(b, "QA " + Game.Money(Game.QaCost(p)), U.Ghost(.2f), 76, () => Err(Game.RunQA(pp)), 24, p.qaRounds < 3); W.TextBtn(b, "LAUNCH", U.Good, 76, () => Designers.LaunchDialog(pp), 30); break;
                case PState.OnMarket:
                    Small(cd, N(p.lastSold) + " sold · " + Game.Money(p.lastRevenue) + " · stock " + N(p.inventory) + (p.rating > 0 ? " · " + p.rating.ToString("0.0") + " stars (" + N(p.nrev) + ")" : ""));
                    if (p.shortfall > 1) U.T(cd, "FACTORY FULL: sales are being lost", 24, U.Bad, TextAnchor.MiddleLeft, FontStyle.Bold);
                    W.Stepper(cd, "Price", () => "$" + pp.price.ToString("0"), () => pp.price / Mathf.Max(1, Calc.PriceRef(pp.cat, 3)), () => pp.price = Mathf.Max(1, Mathf.Round(pp.price * .97f)), () => pp.price = Mathf.Round(pp.price * 1.03f + 1), null, W.Yellow, 170);
                    var ac = HRow(cd, 76, 10);
                    W.RoundBtn(ac, "gear", p.auto ? U.Good : U.Ghost(.2f), 72, () => { pp.auto = !pp.auto; if (!pp.auto && pp.target <= 0) pp.target = Mathf.Max(500, pp.lastSold); Game.Notify(); });
                    W.RoundBtn(ac, "truck", p.outsource ? W.Yellow : U.Ghost(.2f), 72, () => { pp.outsource = !pp.outsource; Game.Notify(); }, p.outsource ? U.OnAccent : Color.white);
                    W.RoundBtn(ac, "plus", U.Accent, 72, () => Designers.ProductDesigner(Designers.Clone(pp), true), U.OnAccent);
                    W.RoundBtn(ac, "trash", new Color(.9f, .3f, .3f, .8f), 72, () => Designers.Confirm("Discontinue " + pp.name + "? Remaining stock is written off.", () => Game.Retire(pp)));
                    var sp = U.Obj("sp", ac); U.LE(sp, -1, -1, 1); break;
            }
        }

        // ================= MANUFACTURING =================
        public static void Manufacturing()
        {
            var S = Game.S;
            UIM.OpenSheet("Manufacturing", "factory", left =>
            {
                var live = S.products.Where(p => p.state == (int)PState.OnMarket && p.cat != (int)Cat.OS).ToList(); float used = live.Where(p => !p.outsource).Sum(p => Mathf.Max(p.lastSold, 0) * Defs.C[p.cat].capCost), sold = live.Sum(p => p.lastSold), inv = live.Sum(p => p.inventory);
                Title(left, "Factory"); W.Stat(left, "Capacity", Mathf.Clamp01(used / Mathf.Max(1, Game.Capacity)), N(used) + "/" + N(Game.Capacity), used > Game.Capacity ? U.Bad : U.Good);
                W.Stat(left, "Output / mo", Mathf.Clamp01(sold / Mathf.Max(1, Game.Capacity)), N(sold), UIM.NavCol[3]); W.Stat(left, "Inventory", Mathf.Clamp01(inv / Mathf.Max(1, Game.Capacity * 1.5f)), N(inv), U.Accent);
                string st = live.Count == 0 ? "IDLE" : live.Exists(p => p.shortfall > 1) ? "OVER CAPACITY" : live.Exists(p => p.outsource) ? "OUTSOURCING" : "RUNNING"; var r = HRow(left, 56); W.Chip(r, st, st == "RUNNING" ? U.Good : st == "IDLE" ? U.Dim : st == "OVER CAPACITY" ? U.Bad : U.Warn, 24);
                if (S.capacityQueued > 0) Small(left, "Expansion +" + S.capacityQueued + " in " + S.capacityMonths + " months");
                W.TextBtn(left, "EXPAND +3000  (" + Game.Money(250000) + ")", UIM.NavCol[3], 76, () => Err(Game.BuyCapacity()), 26, S.capacityQueued <= 0, U.Panel);
                Small(left, "Smartphone x3, Laptop x6, GPU x2 capacity per unit. Outsourcing costs +30% but is unlimited.");
            }, new List<SheetPage> {
                new SheetPage { icon = "factory", label = "Lines", build = c =>
                {
                    var list = S.products.Where(p => p.state == (int)PState.OnMarket && p.cat != (int)Cat.OS).ToList();
                    if (list.Count == 0) { var e = Card(c); Small(e, "No product is in production. Launch a product from the Products tab."); }
                    var g = Grid(c, 2, 470); foreach (var p in list) ProductCard(g, p);
                } },
                new SheetPage { icon = "truck", label = "Stock", build = c =>
                {
                    foreach (var p in S.products.Where(x => x.state == (int)PState.OnMarket && x.cat != (int)Cat.OS))
                    {
                        var cd = Card(c, -1, .12f); var r = HRow(cd, 64); W.Icon(r, Ico.Cat[p.cat], UIM.NavCol[3], 52); var t = W.Label(r, p.name.ToUpper(), 28); U.LE(t, -1, -1, 1); W.Chip(r, N(p.inventory) + " IN STOCK", U.Ghost(.2f), 22);
                        W.Stat(cd, "Value", Mathf.Clamp01(p.inventory * p.st.cost / 2e6f), Game.Money(p.inventory * p.st.cost), U.Accent); Small(cd, N(p.lastSold) + " sold last month · cost $" + p.st.cost.ToString("0.00") + "/unit");
                    }
                } } }, null, true);
        }

        // ================= MARKET =================
        public static void Market()
        {
            var S = Game.S;
            UIM.OpenSheet("Market", "chart", left =>
            {
                Title(left, "Category"); int cols = 3; var g = U.Obj("tiles", left); var gl = g.gameObject.AddComponent<GridLayoutGroup>(); gl.cellSize = new Vector2(190, 136); gl.spacing = new Vector2(10, 10); gl.constraint = GridLayoutGroup.Constraint.FixedColumnCount; gl.constraintCount = cols;
                for (int i = 0; i < 9; i++) { int k = i; W.Tile(g, Ico.Cat[i], Defs.C[i].name.Split(' ')[0].ToUpper(), UIM.MarketCat == i, () => { UIM.MarketCat = k; UIM.RebuildTop(); }, 190, 136); }
                U.LE(g, 3 * 136 + 20);
                float tr = S.trend[UIM.MarketCat]; var r = HRow(left, 60); W.Chip(r, "TREND " + (tr > 1.05f ? "RISING" : tr < .95f ? "FALLING" : "STABLE"), tr > 1.05f ? U.Good : tr < .95f ? U.Bad : U.Accent, 24);
            }, new List<SheetPage> {
                new SheetPage { icon = "chart", label = "Market", build = MarketPage },
                new SheetPage { icon = "building", label = "Rivals", build = c =>
                {
                    var list = S.comps.OrderBy(x => x.status).ThenByDescending(x => x.rev).ToList(); float maxCash = Mathf.Max(1f, list.Where(Corp.Alive).Select(x => x.cash).DefaultIfEmpty(1).Max());
                    var g = Grid(c, 2, 600);
                    foreach (var cp in list)
                    {
                        bool live = Corp.Alive(cp); var cd = Card(g, -1, live ? .14f : .07f); var r = HRow(cd, 56); var n = W.Label(r, cp.name.ToUpper(), 24, live ? W.White : U.Dim); U.LE(n, -1, -1, 1); n.horizontalOverflow = HorizontalWrapMode.Wrap; n.resizeTextForBestFit = true; n.resizeTextMinSize = 16; n.resizeTextMaxSize = 24;
                        W.Chip(r, live ? (cp.mega ? "CEO: GEMINI" : K.Arch[cp.arch].ToUpper()) : (cp.status == 1 ? "BANKRUPT" : "ACQUIRED"), live ? U.Ghost(.22f) : (cp.status == 1 ? U.Bad : U.Warn), 20);
                        if (!live) { Small(cd, "Exited " + Game.MonthStr(cp.endMonth) + ". Last known revenue " + Game.Money(cp.rev) + "/mo."); continue; }
                        W.Stat(cd, "Cash", cp.cash / maxCash, Game.Money(cp.cash), U.Accent); W.Stat(cd, "Revenue/mo", Mathf.Clamp01(cp.rev / Mathf.Max(1f, list.Max(x => x.rev))), Game.Money(cp.rev), W.Yellow);
                        W.Stat(cd, "Profit/mo", Mathf.Clamp01(Mathf.Abs(cp.profit) / Mathf.Max(1f, cp.rev) * 5f), Game.Money(cp.profit), cp.profit >= 0 ? U.Good : U.Bad); W.Stat(cd, "Market share", cp.share * 2f, (cp.share * 100).ToString("0.0") + "%", W.Yellow);
                        Small(cd, cp.products.Count + " products · R&D " + (cp.rdSpend / Mathf.Max(1, cp.rev) * 100).ToString("0") + "% of revenue · " + (cp.debt > 0 ? "debt " + Game.Money(cp.debt) : "no debt") + (cp.partner >= 0 && cp.partner < S.comps.Count ? " · partner " + S.comps[cp.partner].name.Split(' ')[0] : ""));
                        if (cp.mega && cp.ai.plan.Length > 0) Small(cd, "Plan to " + Game.MonthStr(cp.ai.planUntil) + ": " + (cp.ai.plan.Length > 80 ? cp.ai.plan.Substring(0, 80) + "..." : cp.ai.plan), W.Yellow);
                        if (cp.ai.lastStatement.Length > 0) Small(cd, "CEO (" + cp.ai.lastSource + ", " + Game.MonthStr(cp.ai.lastDecision) + "): " + (cp.ai.lastStatement.Length > 80 ? cp.ai.lastStatement.Substring(0, 80) + "..." : cp.ai.lastStatement), cp.ai.lastSource == "Gemini" ? U.Accent : (Color?)null);
                        float pr; string ob = Corp.Objective(S, cp, out pr); Small(cd, "Goal: " + ob); W.Stat(cd, "Progress", pr, (pr * 100).ToString("0") + "%", U.Good);
                        var bars = U.Row(cd, 8, TextAnchor.LowerCenter); U.LE(bars, 80);
                        for (int i = 0; i < 8; i++) { var col = U.Obj("col", bars); var v = col.gameObject.AddComponent<VerticalLayoutGroup>(); v.childAlignment = TextAnchor.LowerCenter; v.childControlWidth = v.childControlHeight = true; v.childForceExpandHeight = false; var im = U.Img(col, K.DomCol[i]); U.LE(im.rectTransform, Mathf.Clamp(cp.lvl[i] / 3f * 70f, 5, 70)); }
                    }
                } },
                new SheetPage { icon = "truck", label = "Orders", build = c =>
                {
                    if (S.deals.Count == 0) Small(c, "No contract offers right now. New offers appear monthly.");   // kind 4 = framework contract
                    foreach (var dl in S.deals.ToList())
                    {
                        var dd = dl; var cd = Card(c); var r = HRow(cd, 80); W.Icon(r, Ico.Cat[dl.cat], W.Yellow, 64); var t = W.Label(r, dl.client.ToUpper() + "  " + N(dl.qty) + " " + Defs.C[dl.cat].name.ToUpper(), 28); U.LE(t, -1, -1, 1);
                        W.Chip(r, Game.Money(dl.price * dl.qty), U.Good, 24); if (dl.kind > 0) Small(cd, (dl.kind == 4 ? "FRAMEWORK CONTRACT: " + N(dl.qty) + " units delivered automatically every month for 12 months" : dl.kind == 3 ? "AI LAB ORDER: priced from the live compute shortage" : dl.kind == 1 ? "GOVERNMENT TENDER: reputation +6 on completion, harsher penalty" : "RETAIL CHAIN: " + Game.Money(dl.advance) + " paid upfront (refunded if you fail), brand +4") + (dl.kind == 4 ? "" : " · early delivery bonus +8%"), W.Yellow);
                        Small(cd, "$" + dl.price.ToString("0") + "/unit · min perf " + dl.minPerf.ToString("0") + " · penalty " + Game.Money(dl.penalty));
                        if (!dl.active) { Small(cd, "Offer until " + Game.MonthStr(dl.dueMonth) + (dl.kind == 4 ? " · runs 12 months, shortages cost half the price" : " · 6 months to deliver")); W.TextBtn(cd, "ACCEPT", U.Good, 70, () => Game.AcceptDeal(dd), 30); }
                        else
                        {
                            if (dl.kind == 4) { Small(cd, "Delivered so far: " + N(dl.delivered) + " units · ends " + Game.MonthStr(dl.dueMonth)); continue; }
                            W.Stat(cd, "Delivered", (float)dl.delivered / dl.qty, dl.delivered + "/" + dl.qty, U.Good);
                            var cand = S.products.Where(p => p.cat == dl.cat && p.state == (int)PState.OnMarket && p.inventory >= 1 && p.st.perf >= dl.minPerf).OrderByDescending(p => p.inventory).FirstOrDefault();
                            if (cand != null) W.TextBtn(cd, "DELIVER " + N(Mathf.Min(dl.qty - dl.delivered, cand.inventory)) + " FROM " + cand.name.ToUpper(), U.Accent, 70, () => Err(Game.Deliver(dd, cand)), 24, true, U.OnAccent);
                            else Small(cd, "No stocked product meets the minimum performance.", U.Warn);
                        }
                    }
                } },
                new SheetPage { icon = "link", label = "Deals", build = c =>
                {
                    Title(c, "Technology licensing");
                    if (S.licenses.Count == 0) Small(c, "No licensing offers right now.");
                    foreach (var l in S.licenses.ToList())
                    {
                        var ll = l; var cp = S.comps[l.comp]; var cd = Card(c);
                        if (l.kind == 0) { var r = HRow(cd, 60); W.Icon(r, Ico.Dom[l.domain], K.DomCol[l.domain], 50); var t = W.Label(r, "BUY: " + l.name.ToUpper(), 26); U.LE(t, -1, -1, 1); t.horizontalOverflow = HorizontalWrapMode.Overflow; Small(cd, U.Fx(l.fx).Replace("<color=#4ADE80>", "").Replace("</color>", "")); W.TextBtn(cd, "LICENSE FOR " + Game.Money(l.fee), U.Accent, 66, () => Game.AcceptLicense(ll), 26, S.cash >= l.fee, U.OnAccent); }
                        else if (l.kind == 1) { W.Label(cd, cp.name.ToUpper() + " WANTS: " + l.name.ToUpper(), 26); Small(cd, Game.Money(l.royalty) + "/month for 18 months (they also advance in " + K.Dom[l.domain] + ")"); W.TextBtn(cd, "LICENSE IT OUT", U.Good, 66, () => Game.AcceptLicense(ll), 26); }
                        else W.Label(cd, "LICENSED TO " + cp.name.ToUpper() + ": " + Game.Money(l.royalty) + "/MO · " + l.monthsLeft + " MO LEFT", 24, U.Good);
                    }
                    Title(c, "University partnerships (25k/mo, 12 mo)");
                    var row = U.Obj("tiles", c); var gl = row.gameObject.AddComponent<GridLayoutGroup>(); gl.cellSize = new Vector2(230, 140); gl.spacing = new Vector2(12, 12);
                    for (int dm = 0; dm < 8; dm++) { int k = dm; bool has = S.partners.Exists(p => p.domain == k); W.Tile(row, Ico.Dom[dm], K.Dom[dm].Split(' ')[0].ToUpper() + (has ? " ✓" : ""), has, () => Err(Game.StartPartnership(k)), 230, 140, has ? (Color?)null : K.DomCol[dm]); }
                } },
                new SheetPage { icon = "people", label = "Pulse", build = PulsePage },
                new SheetPage { icon = "atom", label = "AI Lab", build = AiLabPage },
                new SheetPage { icon = "bulb", label = "AI Race", build = AiRacePage } }, null, true);
        }


        // ================= GENERATIVE AI =================
        static void AiLabPage(RectTransform c)
        {
            var S = Game.S; var a = S.me; var w = S.aiw; var p = Ai.Pillars(S, -1); var cn = Ai.Conds(S, -1);
            Title(c, "Generative AI lab");
            Small(c, w.revolution ? "THE GENERATIVE AI REVOLUTION began " + Game.MonthStr(w.month) + ": " + w.pioneerName + " with " + w.product + "." : "Pre-revolution era: no company has made generative AI mainstream yet. Any company can.", w.revolution ? W.Yellow : (Color?)null);
            var g = Grid(c, 2, 70);
            for (int k = 0; k < 6; k++) W.Stat(g, Ai.Pil[k], p[k] / (Ai.Th[k] * 1.5f), p[k].ToString("0.00") + " / " + Ai.Th[k].ToString("0.0"), W.Grade(p[k] / Ai.Th[k] * .6f));
            Title(c, "Breakthrough conditions");
            for (int k = 0; k < 7; k++) { var r = HRow(c, 40); W.Label(r, (cn[k] >= .999f ? "OK  " : Mathf.Round(cn[k] * 100) + "%  ") + Ai.Cond[k].ToUpper(), 24, cn[k] >= .999f ? U.Good : U.Warn); }
            Title(c, "Infrastructure");
            var cd = Card(c); Small(cd, "Data licences " + a.dataBuys + " · training clusters " + a.units + " · inference servers " + a.servers + ". Idle clusters are rented to other AI companies: rent rises with the global compute shortage (now " + w.shortage.ToString("0.00") + ").");
            var br = HRow(cd, 70);
            W.TextBtn(br, "DATA " + Game.Money(Ai.DataCost(S)), U.Accent, 66, () => Err(Ai.BuyData(S)), 22, S.cash >= Ai.DataCost(S), U.OnAccent);
            W.TextBtn(br, "CLUSTER " + Game.Money(Ai.UnitCost(S, -1)), U.Accent, 66, () => Err(Ai.BuildCluster(S)), 22, S.cash >= Ai.UnitCost(S, -1), U.OnAccent);
            W.TextBtn(br, "SERVERS " + Game.Money(Ai.ServerCost), U.Accent, 66, () => Err(Ai.BuildServers(S)), 22, S.cash >= Ai.ServerCost, U.OnAccent);
            Title(c, "Datacenters and power");
            { var mk = new List<string>(); int nx = -1; for (int i = 0; i < 4; i++) { if (Ai.RegionOpen(S, i)) mk.Add(Ai.RegionName[i].Split(' ')[0]); else if (nx < 0 || Ai.RegionStage[i] < Ai.RegionStage[nx]) nx = i; } Small(c, "Open markets: " + string.Join(", ", mk) + (nx >= 0 ? " · next: " + Ai.RegionName[nx].Split(' ')[0] + " opens at " + K.Stage[Ai.RegionStage[nx]] : " · the whole world is open"), U.Accent); }
            cd = Card(c); float need = Ai.Need(S), have = Ai.SiteMW(S); W.Stat(cd, "Power: need vs available", Mathf.Clamp01(need / Mathf.Max(.1f, have)), need.ToString("0.0") + " / " + have.ToString("0.0") + " MW" + (need > have ? "  THROTTLED " + Mathf.Round((1f - have / need) * 100) + "%" : ""), need > have ? U.Bad : U.Good);
            Small(cd, "PUE " + Ai.Pue(S).ToString("0.00") + " · power " + Game.Money(Ai.PowerCost(S)) + "/mo at $" + Ai.PowerPrice(S).ToString("0") + "/MWh · grid price x" + S.aiw.gridIdx.ToString("0.00") + " (world AI load " + S.aiw.gridDemand.ToString("0") + " of " + S.aiw.gridMW.ToString("0") + " MW)");
            foreach (var st in S.sites) Small(cd, st.name + " · " + st.mw.ToString("0") + " MW · " + Ai.SourceName[st.source] + " · " + Ai.CoolName[st.cooling] + (st.buildLeft > 0 ? " · online in " + st.buildLeft + " mo" : " · online"), st.buildLeft > 0 ? U.Warn : U.Good);
            W.TextBtn(cd, "BUILD A DATACENTER", U.Good, 62, Designers.AiSite, 22);
            Title(c, "Models");
            cd = Card(c);
            float fl = Ai.FlopsPerUnit(S, -1); Small(cd, "Cluster = 100 accelerators from your best GPU (perf " + Ai.GpuPerf(S, -1).ToString("0") + ") = " + (fl / 1e15f).ToString("0.0") + " PFLOP/s effective · own GPU products cut cluster cost · training data available " + (Ai.Tokens(S, -1) / 1e12f).ToString("0.00") + "T tokens of " + (Ai.DataCap(S) / 1e12f).ToString("0") + "T on the internet.");
            Action<int> modelCard = mid =>
            {
                var m = Ai.Get(S, mid); var cdm = Card(c); W.Label(cdm, mid == -1 ? "PRIMARY MODEL" : "MODEL LINE " + (Mathf.Abs(mid + 1) / 1000), 22, W.Yellow);
            if (m.stage == 0) { bool okm = (mid != -1 || Ai.Get(S, -1).gen > 0 || Ai.Ready(S, -1)); Small(cdm, okm ? "All conditions met. Design your training run: model size, data, architecture." : "Raise every condition to 100% before a training run can succeed.", okm ? U.Good : U.Warn); W.TextBtn(cdm, "DESIGN TRAINING RUN", U.Good, 70, () => Designers.AiTrain(mid), 28, okm); }
            else if (m.stage == 1) Small(cdm, "Training in progress: " + m.trainLeft + " months left.", W.Yellow);
            else if (m.stage == 2) { Small(cdm, "Model trained. Quality " + m.quality.ToString("0.00") + (m.quality >= 1.2f ? " (excellent)" : " (usable)") + ". Choose how to bring it to the world.", U.Good); W.TextBtn(cdm, "RELEASE " + (m.name == "" ? "MODEL" : m.name.ToUpper()), U.Good, 70, () => Designers.AiRelease(mid), 28); }
            else
            {
                Small(cdm, m.name.ToUpper() + " · " + Ai.Strat[m.strategy] + " · " + Ai.Focus[m.mFocus] + " · " + (Mathf.Pow(10f, m.mN) / 1e9f).ToString("0") + "B" + " " + Ai.ArchName[m.mArch] + " " + new[] { "FP16", "FP8", "INT4" }[m.mPrec] + " · quality " + m.quality.ToString("0.00") + " · gen " + m.gen + (m.onDevice ? " · ON-DEVICE" : ""), W.Yellow);
                W.Stat(cdm, "Consumers", Mathf.Clamp01(m.users[0] / 1.5e6f), m.users[0].ToString("N0"), U.Accent); W.Stat(cdm, "Developers", Mathf.Clamp01(m.users[1] / 1.5e5f), m.users[1].ToString("N0"), U.Accent); W.Stat(cdm, "Enterprises", Mathf.Clamp01(m.users[2] / 4.5e3f), m.users[2].ToString("N0"), U.Accent);
                W.Stat(cdm, "Buzz", Mathf.Clamp01(m.buzz / 10f), m.buzz.ToString("0.0") + " / 10", W.Yellow); W.Stat(cdm, "Server load", Mathf.Clamp01(m.overload * 2f), m.overload > .02f ? "OVERLOADED +" + Mathf.Round(m.overload * 100) + "%" : "OK", m.overload > .1f ? U.Bad : U.Good);
                Small(cdm, "Revenue " + Game.Money(m.rev) + "/mo · inference cost " + Game.Money(m.cost) + "/mo · profit " + Game.Money(m.rev - m.cost) + "/mo", m.rev >= m.cost ? U.Good : U.Bad);
                W.Stepper(cdm, "Price", () => "$" + m.price.ToString("0"), () => m.price / 100f, () => m.price = Mathf.Max(0, m.price - 5), () => m.price = Mathf.Min(100, m.price + 5), UIM.RebuildTop);
                W.Stepper(cdm, "Usage limit", () => Mathf.Round(m.limit * 100) + "%", () => m.limit, () => m.limit = Mathf.Max(0, m.limit - .1f), () => m.limit = Mathf.Min(1, m.limit + .1f), UIM.RebuildTop, U.Accent);
                var r2m = HRow(cdm, 70);
                W.TextBtn(r2m, m.trainLeft > 0 ? "NEXT-GEN IN " + m.trainLeft : "TRAIN NEXT-GEN", U.Accent, 66, () => Designers.AiTrain(mid), 22, m.trainLeft <= 0, U.OnAccent);
                bool hasDevm = S.products.Any(x => (x.cat == (int)Cat.Phone || x.cat == (int)Cat.Laptop) && x.state == (int)PState.OnMarket);
                W.TextBtn(r2m, m.onDevice ? "ON-DEVICE: ON" : "ON-DEVICE EDITION", m.onDevice ? U.Good : U.Accent, 66, () => { m.onDevice = !m.onDevice; UIM.RebuildTop(); }, 22, hasDevm, U.OnAccent);
                W.TextBtn(r2m, "SHUT DOWN", U.Bad, 66, () => Designers.Confirm("Shut down " + m.name + "? Users leave immediately.", () => { Ai.Sunset(S, mid); UIM.RebuildTop(); }), 22);
            }
            };
            foreach (int mid in Ai.Lines(S, -1).ToList()) modelCard(mid);
            W.TextBtn(c, "ASK THE AI ADVISOR", U.Accent, 62, Designers.AiAdvisor, 22, true, U.OnAccent);
            W.TextBtn(c, "ADD ANOTHER MODEL LINE", U.Good, 62, () => { Ai.AddLine(S); UIM.RebuildTop(); }, 22, a.gen > 0 || a.stage >= 2);

            Title(c, "AI inside your products");
            bool odm; int srcm; float mq = Ai.ModelQ(S, out odm, out srcm); cd = Card(c);
            Small(cd, mq > 0 ? "Model behind your features: " + (srcm >= 0 ? "licensed from " + S.comps[srcm].name : "your own " + a.name) + " · quality " + mq.ToString("0.00") + (odm ? " · on-device ready" : "") : "No model yet. Release your own or license one from a rival to power product features.", mq > 0 ? U.Good : U.Warn);
            var lr = HRow(cd, 66); var lic = S.comps.Where(x => Corp.Alive(x) && x.ai.stage == 3).ToList();
            W.TextBtn(lr, a.licensed >= 0 && a.licensed < S.comps.Count ? "LICENSED: " + S.comps[a.licensed].name.ToUpper() : "LICENSE A RIVAL'S MODEL", U.Accent, 62, () => { int n = lic.FindIndex(x => x.id == a.licensed) + 1; Err(Ai.License(S, n >= lic.Count ? -1 : lic[n].id)); UIM.RebuildTop(); }, 20, lic.Count > 0 || a.licensed >= 0, U.OnAccent);
            W.TextBtn(lr, a.distilled ? "ON-DEVICE EDITION READY" : a.distillLeft > 0 ? "DISTILLING " + a.distillLeft + " MO" : "DISTIL ON-DEVICE " + Game.Money(Ai.DistillCost(a)), U.Good, 62, () => { Err(Ai.Distill(S)); UIM.RebuildTop(); }, 20, a.stage == 3 && !a.distilled && a.distillLeft <= 0);
            W.TextBtn(cd, "DESIGN A NEW AI FEATURE (" + S.features.Count + " created)", U.Good, 62, Designers.AiFeature, 22);
            foreach (var pp in S.products.Where(x => x.state != (int)PState.Developing && x.state != (int)PState.Retired).ToList())
            {
                var prod = pp; var pc = Card(c, -1, .12f); var pr = HRow(pc, 44); W.Label(pr, prod.name.ToUpper(), 24, W.White); W.Chip(pr, "+" + Mathf.Round(Ai.Bonus(S, prod) * 100) + " APPEAL", U.Good, 18);
                var tr = HRow(pc, 60); for (int tt = 0; tt < 4; tt++) { int tier = tt; W.TextBtn(tr, Ai.Tier[tt].ToUpper(), prod.ai == tt ? U.Good : U.Ghost(.2f), 56, () => { Err(Ai.SetTier(S, prod, tier)); UIM.RebuildTop(); }, 17); }
                for (int fi = 0; fi < S.features.Count; fi += 3) { var fr = HRow(pc, 56); foreach (var ft in S.features.Skip(fi).Take(3).ToList()) { var f2 = ft; W.TextBtn(fr, f2.name.ToUpper(), prod.feats.Contains(f2.id) ? U.Good : U.Ghost(.2f), 52, () => { Err(Ai.Attach(S, prod, f2.id)); UIM.RebuildTop(); }, 17); } }
                if (prod.ai > 0) Small(pc, prod.ai == 1 ? "Every active device costs inference each month." : prod.ai == 2 ? "+$2 per unit for weights and memory; works offline." : "+$6 per unit for the NPU die; best with an on-device model.", W.Yellow);
            }
        }

        static void AiRacePage(RectTransform c)
        {
            var S = Game.S; var w = S.aiw;
            Title(c, "Global AI race");
            var cd = Card(c); W.Stat(cd, "Public interest", w.hype, Mathf.Round(w.hype * 100) + "%", W.Yellow); W.Stat(cd, "Compute use", Mathf.Clamp01(w.shortage / 2f), w.demand.ToString("0") + " / " + w.supply.ToString("0") + (w.shortage > 1f ? "  SHORTAGE" : ""), w.shortage > 1f ? U.Bad : U.Good);
            Small(cd, "Algorithmic progress x" + Mathf.Pow(1.9f, Calc.Yrs(S)).ToString("0.0") + " compute-equivalent · internet training data " + (Ai.DataCap(S) / 1e12f).ToString("0") + "T tokens (" + Mathf.Round(Mathf.Min(70f, w.dataUsed / 6e11f)) + "% consumed) · cluster rent " + Game.Money(Ai.RentPrice(S)) + "/mo.");
            Small(cd, "GPU price pressure x" + w.gpuIdx.ToString("0.00") + " · chips and memory get dearer, AI labs order hardware, salaries rise with the boom.");
            Title(c, "Waves");
            for (int k = 0; k < 5; k++) { var r = HRow(c, 40); W.Label(r, (w.wave[k] ? "ON  " : "...  ") + Ai.Wave[k].ToUpper(), 24, w.wave[k] ? U.Good : U.Dim); }
            Title(c, "Rankings (eight separate races)");
            var g = Grid(c, 2, 240);
            for (int k = 0; k < 8; k++)
            {
                var card = Card(g, -1, .12f); W.Label(card, Ai.Cats[k].ToUpper(), 24, W.Yellow); var rk = Ai.Rank(S, k); int i = 0;
                foreach (var e in rk.Take(3)) { i++; Small(card, i + ". " + Ai.Name(S, e.Key) + "  " + (k >= 6 ? Mathf.Round(e.Value).ToString("N0") : e.Value.ToString("0.00")), e.Key < 0 ? W.Yellow : (Color?)null); }
            }
            Title(c, "Industry history");
            if (w.history.Count == 0) Small(c, "Nothing recorded yet.");
            foreach (var h in w.history.Take(12)) Small(c, h);
        }



        static void GoalsPage(RectTransform c)
        {
            var S = Game.S; Title(c, S.mode == 1 ? "Sandbox" : "Career goals");
            if (S.mode == 1) { Small(c, "Sandbox: no goals, no bankruptcy. Build anything you like and watch the industry react."); return; }
            var st = Goals.Status(S); int nx = Goals.Next(S); Small(c, st.Count(x => x) + " of " + st.Length + " done" + (S.won ? " · you have won, and you can keep playing" : ""), U.Accent);
            for (int i = 0; i < st.Length; i++) { var cd = Card(c, -1, st[i] ? .08f : i == nx ? .2f : .1f); var r = HRow(cd, 44); W.Label(r, (st[i] ? "Done  " : i == nx ? "Next  " : "") + Goals.Name[i], 28, st[i] ? U.Good : i == nx ? W.Yellow : U.Dim, TextAnchor.MiddleLeft, i == nx ? FontStyle.Bold : FontStyle.Normal); if (!st[i]) Small(cd, Goals.Hint[i]); }
        }

        static void EcosystemPage(RectTransform c)
        {
            var S = Game.S; var parts = new float[5]; float ind = Mega.Independence(S, parts); var g = Mega.Get(S);
            Title(c, "Ecosystem");
            var top = Card(c); W.Stat(top, "Independence from Gulugulu", ind, Mathf.Round(ind * 100) + "%", ind > .5f ? U.Good : ind > .2f ? U.Warn : U.Bad);
            Small(top, g != null ? "Gulugulu takes " + Mathf.Round(g.ai.feeRate * 100) + "% of phone and laptop revenue. Your effective fee: " + Mathf.Round(g.ai.feeRate * (1f - .9f * ind) * 100) + "%. Build your own platform to stop paying it." : "Gulugulu is gone: no platform fee to pay.");
            string[] hint = { "Ship an OS product and put it in your devices: installed base " + S.osBase[0].ToString("N0") + " of 500,000.", "Run your OS on both phones and laptops.", "Developers follow users and your AI: dev users and OS base count.", "Put AI features in your products; needs a live or licensed model.", "Rivals adopt your OS once it has 300,000 users, paying you a 3% royalty instead of Gulugulu's fee." };
            for (int i = 0; i < 5; i++) { var cd = Card(c, -1, .12f); W.Stat(cd, Mega.EcoName[i], parts[i], Mathf.Round(parts[i] * 100) + "%", W.Grade(parts[i] * .6f)); Small(cd, hint[i]); }
            var lic = S.comps.Where(x => x.osLicense && Corp.Alive(x)).ToList();
            Small(c, lic.Count > 0 ? "OS licensees: " + string.Join(", ", lic.Select(x => x.name)) + " · royalties flow to you every month." : "No rival runs your OS yet.", lic.Count > 0 ? U.Good : (Color?)null);
        }

        static void PulsePage(RectTransform c)
        {
            var S = Game.S; Title(c, "TECHPULSE community");
            W.Stat(c, "Sentiment", (S.sentiment + 1f) / 2f, (S.sentiment >= 0 ? "+" : "") + (S.sentiment * 100).ToString("0"), S.sentiment >= 0 ? U.Good : U.Bad);
            float ovr = Net.Overall(S, -1); if (ovr > 0) W.Stat(c, "Overall rating", ovr / 5f, ovr.ToString("0.0") + " / 5", ovr >= 3.5f ? U.Good : ovr >= 2.5f ? U.Warn : U.Bad);
            var om = Net.Mood(S, -1); var oc = Card(c, -1, .12f); W.Label(oc, "PUBLIC OPINION · POWER x" + S.net.power.ToString("0.0") + (S.net.hot.Length > 0 ? " · HOT: " + S.net.hot.ToUpper() : ""), 22);
            for (int i = 0; i < 8; i++) { float v = Mathf.Clamp(om.p[i] * S.net.power, -1f, 1f); W.Stat(oc, Net.Persona[i], (v + 1f) / 2f, (v >= 0 ? "+" : "") + (v * 100).ToString("0"), v >= 0 ? U.Good : U.Bad); }
            foreach (var cp in S.net.camps.Where(x => x.owner == -1 || x.kind != 2).Take(6)) Small(oc, Net.CampName[cp.kind] + " vs " + Net.Who(S, cp.owner) + " · " + (cp.strength * 100).ToString("0") + "% · " + cp.left + " mo: " + cp.reason, cp.kind == 0 || cp.kind == 2 ? U.Bad : U.Good);
            var er = HRow(oc, 64); W.TextBtn(er, "OPEN AMA", U.Accent, 60, () => Err(Net.Engage(S, 0)), 22, true, U.OnAccent); W.TextBtn(er, "PUBLIC APOLOGY", U.Good, 60, () => Err(Net.Engage(S, 1)), 22);
            Small(c, "Reviews and comments come from your real launches, prices, stock and recalls. Sentiment moves brand each month.");
            foreach (var p in S.products.Where(x => !x.reviewed && x.state != (int)PState.Developing && x.state != (int)PState.Retired && x.seeded == 0).ToList())
            {
                var pp = p; var cd = Card(c); W.Label(cd, "SEND REVIEW UNITS", 26); Small(cd, p.name + ": $40k to four reviewers: scores +0.4, but a 25% chance a glowing review is exposed as sponsored.");
                W.TextBtn(cd, "SEND UNITS", U.Accent, 62, () => Err(Pulse.Seed(pp)), 26, S.cash >= 40000, U.OnAccent);
            }
            foreach (var f in S.feed.ToList())
            {
                var ff = f; var cd = Card(c, -1, ff.reply && !ff.done ? .2f : .12f); var r = HRow(cd, 44);
                var who = W.Label(r, ff.who.ToUpper(), 22, ff.kind == 1 ? W.Yellow : ff.tone >= 0 ? U.Good : U.Bad); U.LE(who, -1, -1, 1); W.Chip(r, Game.MonthStr(ff.month), U.Ghost(.2f), 18);
                var tx = Small(cd, ff.text);
                if (ff.reply && !ff.done)
                {
                    float cost = 30000f * (1 + S.stage); var br = HRow(cd, 64);
                    W.TextBtn(br, ff.topic == 1 ? "CUT PRICE 7% · " + Game.Money(cost) : ff.topic == 2 ? "FIX SUPPLY · " + Game.Money(cost) : "APOLOGISE · " + Game.Money(cost), U.Good, 60, () => Err(Pulse.Respond(ff, 0)), 22, S.cash >= cost);
                    W.TextBtn(br, "STATEMENT", U.Accent, 60, () => Err(Pulse.Respond(ff, 1)), 22, true, U.OnAccent);
                }
            }
            if (S.feed.Count == 0) Small(c, "Quiet for now. Launch a product and TECHPULSE will start talking.");
        }

        static void MarketPage(RectTransform c)
        {
            var S = Game.S; int cat = UIM.MarketCat; var d = Defs.C[cat]; float y = Calc.Yrs(S);
            Title(c, d.name + " segments");
            var row = U.Row(c, 12, TextAnchor.LowerCenter); U.LE(row, 260);
            float mx = 0; for (int s = 0; s < 4; s++) mx = Mathf.Max(mx, SF.Market.Demand(S, cat, s));
            for (int s = 0; s < 4; s++)
            {
                float dem = SF.Market.Demand(S, cat, s); var col = U.Obj("col", row); var v = col.gameObject.AddComponent<VerticalLayoutGroup>(); v.childAlignment = TextAnchor.LowerCenter; v.spacing = 4; v.childControlWidth = v.childControlHeight = true; v.childForceExpandHeight = false;
                U.T(col, N(dem) + "/mo", 24, W.Yellow, TextAnchor.MiddleCenter, FontStyle.Bold); var brow = U.Row(col, 0, TextAnchor.LowerCenter); U.LE(brow, Mathf.Max(10, dem / mx * 130)); var bar = U.Img(brow, new Color(.55f + .1f * s, .85f - .1f * s, 1f)); U.LE(bar.rectTransform, -1, 150, 0);
                U.T(col, K.SegName[s].ToUpper(), 22, W.White, TextAnchor.MiddleCenter, FontStyle.Bold); U.T(col, "perf " + Calc.PerfRef(s, y).ToString("0") + " · $" + Calc.PriceRef(cat, s).ToString("0"), 20, U.Dim, TextAnchor.MiddleCenter, FontStyle.Normal);
            }
            Title(c, "Who is winning");
            var all = SF.Market.InCat(S, cat, null).OrderByDescending(p => p.lastSold).ToList(); float tot = Mathf.Max(1, all.Sum(p => p.lastSold));
            if (all.Count == 0) Small(c, "Nobody sells this yet.");
            foreach (var p in all)
            {
                bool me = p.owner < 0; var cd = Card(c, -1, me ? .3f : .1f); var r = HRow(cd, 50);
                var nm = W.Label(r, (me ? "YOU · " : S.comps.Find(x => x.id == p.owner).name.Split(' ')[0].ToUpper() + " · ") + p.name.ToUpper(), 24, me ? W.Yellow : W.White); U.LE(nm, -1, 520, 0); nm.horizontalOverflow = HorizontalWrapMode.Overflow;
                var bg = U.Img(r, new Color(0, 0, 0, .35f)); U.LE(bg.rectTransform, 24, -1, 1); var f = U.Img(bg.transform, me ? W.Yellow : U.Accent); f.rectTransform.anchorMin = Vector2.zero; f.rectTransform.anchorMax = new Vector2(Mathf.Clamp01(p.lastSold / tot * 1.6f), 1); f.rectTransform.offsetMin = f.rectTransform.offsetMax = Vector2.zero;
                var vt = W.Label(r, (p.lastSold / tot * 100).ToString("0") + "%", 24, W.White, TextAnchor.MiddleRight); U.LE(vt, -1, 90, 0);
                Small(cd, "perf " + p.st.perf.ToString("0") + " · feat " + p.st.feat.ToString("0") + " · eff " + p.st.eff.ToString("0") + " · rel " + Calc.Rel(p).ToString("0") + " · $" + p.price.ToString("0") + " · " + N(p.lastSold) + " units");
            }
        }

        // ================= COMPANY =================
        public static void Company(int page)
        {
            var S = Game.S;
            var sh = UIM.OpenSheet("Company", "building", left =>
            {
                var r = U.Row(left, 6, TextAnchor.MiddleLeft); U.LE(r, 60); for (int i = 0; i < 5; i++) W.Icon(r, "star", i <= S.stage ? W.Yellow : U.Ghost(.2f), 54);
                W.Label(left, K.Stage[S.stage].ToUpper(), 30, W.Yellow);
                if (S.stage + 1 < K.StageVal.Length) { float pr = (S.valuation - K.StageVal[S.stage]) / (K.StageVal[S.stage + 1] - K.StageVal[S.stage]); W.Stat(left, "Next stage", pr, (Mathf.Clamp01(pr) * 100).ToString("0") + "%", W.Yellow); }
                W.Stat(left, "Brand", S.brand / 100f, S.brand.ToString("0"), U.Accent); W.Stat(left, "Reputation", S.rep / 100f, S.rep.ToString("0"), S.rep >= 50 ? U.Good : U.Warn);
                W.Stat(left, "Team", S.staff.Count / (float)Game.StaffCap, S.staff.Count + "/" + Game.StaffCap, U.Accent);
            }, new List<SheetPage> {
                new SheetPage { icon = "coin", label = "Finance", build = FinancePage }, new SheetPage { icon = "star", label = "Goals", build = GoalsPage }, new SheetPage { icon = "people", label = "Team", build = TeamPage },
                new SheetPage { icon = "factory", label = "Facilities", build = FacilityPage }, new SheetPage { icon = "link", label = "Ecosystem", build = EcosystemPage }, new SheetPage { icon = "gear", label = "System", build = SystemPage } }, null, true);
            if (page > 0) UIM.SetPage(sh, page);
        }

        static void FinancePage(RectTransform c)
        {
            var S = Game.S; Title(c, "Capital and supply");
            var kc = Card(c, -1, .12f); W.Label(kc, "FUNDING · YOU OWN " + Mathf.Round(S.owner * 100) + "%", 24);
            Small(kc, S.round >= 4 ? "You are public. Buy shares back to regain control." : Capital.RoundName[S.round] + ": sell " + Mathf.Round(new[] { 12, 15, 15, 25 }[S.round]) + "% for about " + Game.Money(Capital.Proceeds(S)) + (Capital.RoundOpen(S) ? "" : " (needs stage " + S.round + ")") + ". Investors take a share of profit and expect yearly growth.");
            var kr = HRow(kc, 64); if (S.round < 4) W.TextBtn(kr, "RAISE " + Capital.RoundName[S.round].ToUpper(), U.Good, 60, () => Err(Capital.Raise(S)), 22, Capital.RoundOpen(S)); W.TextBtn(kr, "BUY BACK 5% · " + Game.Money(Capital.BuybackCost(S)), U.Ghost(.2f), 60, () => Err(Capital.Buyback(S)), 20, S.owner < .99f);
            if (S.round > 0) Small(kc, "Investor patience: " + S.missYears + " missed year(s)" + (S.owner < .5f ? " · with under 50% ownership two misses cost you the company" : ""), S.missYears > 0 ? U.Warn : (Color?)null);
            var sc = Card(c, -1, .12f); W.Label(sc, "SUPPLY CHAIN · " + (S.sourcing == 1 ? "TWO SOURCES" : "ONE SOURCE"), 24);
            Small(sc, S.disruptLeft > 0 ? "Disruption: " + S.disruptName + ". Parts cost x" + Capital.CostMul(S).ToString("0.00") + " for " + S.disruptLeft + " more months." : "No disruption. Two sources cost 6% more but cut a shock's damage by 70%.", S.disruptLeft > 0 ? U.Bad : (Color?)null);
            W.TextBtn(sc, S.sourcing == 1 ? "SWITCH TO ONE SOURCE (CHEAPER)" : "SWITCH TO TWO SOURCES (SAFER)", U.Accent, 60, () => { S.sourcing = 1 - S.sourcing; UIM.RebuildTop(); }, 20, true, U.OnAccent);
            var pc = Card(c, -1, .12f); W.Label(pc, "PATENTS · " + S.patents.Count + " FILED · LAWSUIT RISK -" + Mathf.Round(Patents.Defence(S) * 100) + "%", 24);
            Small(pc, "Rivals pay royalties on your patents each month, and a portfolio wins court cases. Only technologies you invented qualify.");
            foreach (var tc in Patents.Candidates(S).Take(3)) { var tt = tc; float pcost = Patents.Cost(S, tt); W.TextBtn(pc, "PATENT " + tt.name.ToUpper() + " · " + Game.Money(pcost), U.Accent, 56, () => { Err(Patents.File(S, tt.id)); UIM.RebuildTop(); }, 20, S.cash >= pcost, U.OnAccent); }
            if (Patents.Candidates(S).Count == 0) Small(pc, S.techs.Exists(t => !t.baseline) ? "All your inventions are patented." : "Invent a technology in Research first.");
            Title(c, "Profit by month");
            var hist = S.history.Skip(Mathf.Max(0, S.history.Count - 14)).ToList(); float mx = Mathf.Max(50000f, hist.Count > 0 ? hist.Max(h => Mathf.Abs(h.profit)) : 0);
            var row = U.Row(c, 8, TextAnchor.MiddleCenter); U.LE(row, 300); row.GetComponent<HorizontalLayoutGroup>().childForceExpandHeight = true;
            if (hist.Count == 0) Small(row, "No monthly report yet.");
            foreach (var h in hist)
            {
                var col = U.Obj("col", row); var v = col.gameObject.AddComponent<VerticalLayoutGroup>(); v.childControlWidth = v.childControlHeight = true; v.childForceExpandHeight = true; v.spacing = 0;
                var up = U.Obj("up", col); var upv = up.gameObject.AddComponent<VerticalLayoutGroup>(); upv.childAlignment = TextAnchor.LowerCenter; upv.childControlWidth = upv.childControlHeight = true; upv.childForceExpandHeight = false;
                var dn = U.Obj("dn", col); var dnv = dn.gameObject.AddComponent<VerticalLayoutGroup>(); dnv.childAlignment = TextAnchor.UpperCenter; dnv.childControlWidth = dnv.childControlHeight = true; dnv.childForceExpandHeight = false;
                var bar = U.Img(h.profit >= 0 ? up : dn, h.profit >= 0 ? U.Good : U.Bad); U.LE(bar.rectTransform, Mathf.Max(4, Mathf.Abs(h.profit) / mx * 130));
            }
            if (hist.Count > 0)
            {
                var h = hist[hist.Count - 1]; Title(c, "Income statement (last month)"); var g = Grid(c, 3, 100); float opex = h.salaries + h.rd + h.marketing + h.upkeep;
                Action<string, string, Color> cell = (k, v, col) => { var cd = Card(g, -1, .12f); Small(cd, k.ToUpper()); U.T(cd, v, 32, col, TextAnchor.MiddleLeft, FontStyle.Bold); };
                cell("Revenue", Game.Money(h.revenue), W.White); cell("Cost of goods", Game.Money(-h.cogs), U.Dim); cell("Gross profit", Game.Money(h.revenue - h.cogs), h.revenue - h.cogs >= 0 ? U.Good : U.Bad);
                cell("Salaries", Game.Money(-h.salaries), U.Dim); cell("R&D", Game.Money(-h.rd), U.Dim); cell("Marketing", Game.Money(-h.marketing), U.Dim); cell("Facilities", Game.Money(-h.upkeep), U.Dim); cell("Operating expenses", Game.Money(-opex), U.Warn);
                cell("Interest + tax", Game.Money(-(h.interest + h.tax)), U.Dim); cell("Net profit", Game.Money(h.profit), h.profit >= 0 ? U.Good : U.Bad); cell("Cash flow", Game.Money(h.cashFlow), h.cashFlow >= 0 ? U.Good : U.Bad); cell("Margin", h.revenue > 0 ? (h.profit / h.revenue * 100).ToString("0.0") + "%" : "-", W.White);
                Title(c, "Balance and market"); var g2 = Grid(c, 3, 100);
                cell2(g2, "Cash", Game.Money(S.cash), S.cash >= 0 ? W.White : U.Bad); cell2(g2, "Debt", Game.Money(Game.LoanTotal()), Game.LoanTotal() > 0 ? U.Warn : U.Dim); cell2(g2, "Inventory value", Game.Money(Game.InventoryValue()), W.White);
                if (S.history.Count > 0 && S.history[S.history.Count - 1].platform > 0) cell2(g2, "Gulugulu platform fee", Game.Money(S.history[S.history.Count - 1].platform) + "/mo", U.Warn);
                cell2(g2, "Market share (revenue)", (Game.PlayerShare() * 100).ToString("0.0") + "%", U.Accent); cell2(g2, "Valuation", Game.Money(S.valuation), W.White); cell2(g2, "Industry rank", "#" + (1 + S.comps.Count(x => Corp.Alive(x) && x.rev > h.revenue)) + " of " + (1 + Corp.AliveCount(S)), U.Accent);
            }
            Title(c, "Loans  ·  debt " + Game.Money(Game.LoanTotal()) + "  ·  limit " + Game.Money(Game.CreditLimit()));
            var lr = HRow(c, 90); foreach (var a in new[] { 500000f, 1000000f, 3000000f }) { float aa = a; W.TextBtn(lr, "BORROW " + Game.Money(a), U.Ghost(.2f), 80, () => Err(Game.Borrow(aa)), 26); }
            foreach (var l in S.loans) Small(c, Game.Money(l.amount) + " left · " + l.monthsLeft + " months");
        }

        static void cell2(Transform g, string k, string v, Color col) { var cd = Card(g, -1, .12f); Small(cd, k.ToUpper()); U.T(cd, v, 32, col, TextAnchor.MiddleLeft, FontStyle.Bold); }

        static void TeamPage(RectTransform c)
        {
            var S = Game.S; Title(c, "Your team");
            var g = Grid(c, 3, 300); var dcol = new[] { U.Accent, U.Good, W.Yellow, U.Hex("F472B6") };
            foreach (var e in S.staff.ToList())
            {
                var ee = e; var cd = Card(g, -1, .14f); var r = HRow(cd, 70); W.Icon(r, "people", dcol[e.dept], 62); var n = W.Label(r, e.name.ToUpper(), 24); U.LE(n, -1, -1, 1); n.horizontalOverflow = HorizontalWrapMode.Overflow;
                W.Chip(cd, K.DeptName[e.dept].ToUpper() + (e.busy >= 0 ? " · BUSY" : ""), dcol[e.dept] * .7f, 20); W.Stat(cd, "Skill", e.skill / 100f, e.skill.ToString("0"), dcol[e.dept]); Small(cd, Game.Money(e.salary) + "/mo");
                var b = HRow(cd, 60, 8); if (e.dept == 0) { int bd = Enumerable.Range(0, 8).OrderByDescending(i => e.dom[i]).First(); W.TextBtn(b, "TRAIN " + K.Dom[bd].Split(' ')[0].ToUpper(), U.Ghost(.2f), 56, () => Err(Game.Train(ee, bd)), 20); }
                W.RoundBtn(b, "trash", new Color(.9f, .3f, .3f, .8f), 56, () => Designers.Confirm("Fire " + ee.name + "? (costs 1 month salary)", () => Game.Fire(ee)));
            }
            Title(c, "Hire  (" + S.staff.Count + "/" + Game.StaffCap + ")"); var hg = Grid(c, 3, 250);
            foreach (var e in S.candidates.ToList())
            {
                var ee = e; var cd = Card(hg, -1, .08f); var r = HRow(cd, 60); W.Icon(r, "people", dcol[e.dept], 52); var n = W.Label(r, e.name.ToUpper(), 22); U.LE(n, -1, -1, 1); n.horizontalOverflow = HorizontalWrapMode.Overflow;
                W.Chip(cd, K.DeptName[e.dept].ToUpper(), dcol[e.dept] * .7f, 20); W.Stat(cd, "Skill", e.skill / 100f, e.skill.ToString("0"), dcol[e.dept]);
                W.TextBtn(cd, "HIRE " + Game.Money(e.salary) + "/MO", U.Good, 56, () => Err(Game.Hire(ee)), 22);
            }
        }

        static void FacilityPage(RectTransform c)
        {
            var S = Game.S; var g = Grid(c, 3, 400);
            Action<string, string, int, string, string, Action, bool> fac = (icon, name, lvl, d1, btn, act, en) =>
            {
                var cd = Card(g, -1, .14f); W.Icon(cd, icon, W.Yellow, 90); W.Label(cd, name.ToUpper(), 30); var r = U.Row(cd, 4, TextAnchor.MiddleLeft); U.LE(r, 40); for (int i = 0; i < 5; i++) W.Icon(r, "star", i < lvl ? W.Yellow : U.Ghost(.2f), 38);
                Small(cd, d1); W.TextBtn(cd, btn, U.Accent, 64, act, 24, en, U.OnAccent);
            };
            fac("flask", "Research lab", S.labLevel, "Each level +0.15 research capability. Level 2 unlocks lab prototyping.", S.labLevel >= 5 ? "MAX" : "UPGRADE " + Game.Money(Game.LabCost()), () => Err(Game.UpgradeLab()), S.labLevel < 5);
            fac("building", "Office", S.officeLevel, "Staff capacity " + Game.StaffCap + ". $8k/month per level.", S.officeLevel >= 5 ? "MAX" : "UPGRADE " + Game.Money(Game.OfficeCost()), () => Err(Game.UpgradeOffice()), S.officeLevel < 5);
            fac("factory", "Factory", Mathf.Clamp(1 + (int)(Game.Capacity / 6000f), 1, 5), "Capacity " + N(Game.Capacity) + (S.capacityQueued > 0 ? " · +" + S.capacityQueued + " in " + S.capacityMonths + " mo" : "") + ". Outsourcing = +30% cost, unlimited.", "EXPAND +3000 " + Game.Money(250000), () => Err(Game.BuyCapacity()), S.capacityQueued <= 0);
            Title(c, "Marketing budget");
            W.Stepper(c, "Per month", () => Game.Money(S.marketing), () => S.marketing / 2000000f, () => S.marketing = Mathf.Max(0, S.marketing - 25000), () => S.marketing = Mathf.Min(2000000, S.marketing + 25000), null, W.Yellow);
            Small(c, "Raises brand awareness, which decides how much of the market can even see your products.");
        }

        static void SystemPage(RectTransform c)
        {
            var g = Grid(c, 2, 120);
            W.TextBtn(g, "SAVE NOW", U.Accent, 100, () => { Game.Save(); UIM.Toast("Saved"); }, 32, true, U.OnAccent);
            W.TextBtn(g, "LOAD LAST SAVE", U.Ghost(.2f), 100, () => { if (Game.Load()) { UIM.CloseAll_NoRefresh(); UIM.ResetFlags(); if (Campus.I != null) Campus.I.Build(); UIM.SetHud(true); UIM.UpdateHud(); UIM.Toast("Loaded"); } else UIM.Toast("No save found"); }, 32);
            W.TextBtn(g, "NEW COMPANY", U.Warn, 100, () => Designers.Confirm("Start a new company? Unsaved progress is lost.", () => Designers.NewGame()), 32, true, U.OnAccent);
            Title(c, "Display"); var g2 = Grid(c, 2, 100);
            W.TextBtn(g2, "LIGHTING: " + Lighting.ModeName[Lighting.Mode], U.Ghost(.2f), 90, () => { Lighting.SetMode(Lighting.Mode + 1); UIM.RebuildTop(); }, 26);
            W.TextBtn(g2, "EFFECTS: " + Lighting.QualityName[Lighting.Quality], U.Ghost(.2f), 90, () => { Lighting.SetQuality((Lighting.Quality + 1) % 3); UIM.RebuildTop(); }, 26);
            Small(c, "AUTO cycles morning, golden hour, dusk and night. LOW quality disables post-processing for older phones. The game autosaves every month.");
            Title(c, "Sound");
            var sc = Card(c, -1, .12f); Small(sc, "All music and sounds are generated in the game itself: soft loops that shift with the light of the campus, and gentle bells for your actions.");
            var sr = HRow(sc, 64);
            W.TextBtn(sr, Sfx.MusicOn ? "MUSIC: ON" : "MUSIC: OFF", Sfx.MusicOn ? U.Good : U.Ghost(.2f), 60, () => { Sfx.MusicOn = !Sfx.MusicOn; UIM.RebuildTop(); }, 20);
            W.TextBtn(sr, "MUSIC VOLUME " + Mathf.Round(Sfx.MusicVol * 100) + "%", U.Ghost(.2f), 60, () => { Sfx.MusicVol = Sfx.MusicVol >= .99f ? 0f : Sfx.MusicVol + .25f; UIM.RebuildTop(); }, 20);
            var sr2 = HRow(sc, 64);
            W.TextBtn(sr2, Sfx.SfxOn ? "SOUND FX: ON" : "SOUND FX: OFF", Sfx.SfxOn ? U.Good : U.Ghost(.2f), 60, () => { Sfx.SfxOn = !Sfx.SfxOn; UIM.RebuildTop(); }, 20);
            var sr3 = HRow(sc, 64); W.TextBtn(sr3, "TEST BEEP", U.Accent, 60, () => Sfx.Beep(), 22, true, U.OnAccent); W.TextBtn(sr3, "TEST GAME SOUND", U.Ghost(.2f), 60, () => { Sfx.Play("coin"); Sfx.Play("launch"); }, 22);
            Small(sc, Sfx.Status(), Sfx.LastError.Length > 0 ? U.Bad : (Color?)null);
            W.TextBtn(sr2, "FX VOLUME " + Mathf.Round(Sfx.SfxVol * 100) + "%", U.Ghost(.2f), 60, () => { Sfx.SfxVol = Sfx.SfxVol >= .99f ? .2f : Sfx.SfxVol + .2f; Sfx.Play("confirm"); UIM.RebuildTop(); }, 20);
            Title(c, "Gemini (optional)");
            var gc = Card(c, -1, .12f); Small(gc, "Paste a Gemini API key to make TECHPULSE voices and the AI advisor adaptive. The key stays on this device only. Offline play never needs it.");
            var kin = U.Input(gc, "", v => { if (v.Length > 10) Gemini.Key = v; }, 26); kin.contentType = InputField.ContentType.Password; kin.text = ""; kin.ForceLabelUpdate();
            Small(gc, Gemini.Key.Length > 10 ? "Key saved (" + Gemini.Key.Length + " characters). Model: " + Gemini.Model + " · requests per month: " + (Gemini.MonthlyCap == 0 ? "unlimited" : Gemini.MonthlyCap.ToString()) : "No key set: everything runs offline.", Gemini.Key.Length > 10 ? U.Good : U.Warn);
            var mi = U.Input(gc, Gemini.Model, v => { if (v.Length > 5) Gemini.Model = v; }, 24); mi.ForceLabelUpdate();
            W.TextBtn(gc, "FIND THE RIGHT MODEL FOR MY KEY", U.Accent, 56, () => Gemini.Detect(Gemini.Key.Length > 10 ? 0 : 1, p => { UIM.Toast(p != null ? "Using model: " + p : "No model found: " + Gemini.LastError); UIM.RebuildTop(); }), 20, Gemini.Key.Length > 10 || Gemini.Key2.Length > 10, U.OnAccent);
            W.TextBtn(gc, Gemini.RivalsOn ? "GULUGULU CEO = GEMINI: ON" : "GULUGULU CEO = GEMINI: OFF (RULES)", Gemini.RivalsOn ? U.Good : U.Ghost(.2f), 60, () => { Gemini.RivalsOn = !Gemini.RivalsOn; UIM.RebuildTop(); }, 20);
            var gr = HRow(gc, 64);
            W.TextBtn(gr, "REQUESTS: " + (Gemini.MonthlyCap == 0 ? "UNLIMITED" : Gemini.MonthlyCap + "/MO"), U.Ghost(.2f), 60, () => { Gemini.MonthlyCap = Gemini.MonthlyCap == 0 ? 10 : Gemini.MonthlyCap >= 100 ? 0 : Gemini.MonthlyCap * 2; UIM.RebuildTop(); }, 20);
            W.TextBtn(gr, "TEST CONNECTION", U.Accent, 60, () => Gemini.Ask("Reply with the single word OK.", t => UIM.Toast(t != null ? "Gemini replied: " + t : "Gemini error: " + Gemini.LastError), 20), 20, Gemini.Key.Length > 10, U.OnAccent);
            W.TextBtn(gr, "CLEAR KEY", U.Bad, 60, () => { Gemini.Key = ""; UIM.RebuildTop(); }, 20, Gemini.Key.Length > 10);
            var nc = Card(c, -1, .12f); W.Label(nc, "NETIZENS (SECOND KEY)", 24); Small(nc, "A separate Gemini key lets the TECHPULSE crowd decide what to be angry or excited about. It is independent of the key above.");
            var kin2 = U.Input(nc, "", v => { if (v.Length > 10) Gemini.Key2 = v; }, 26); kin2.contentType = InputField.ContentType.Password; kin2.text = ""; kin2.ForceLabelUpdate();
            Small(nc, Gemini.Key2.Length > 10 ? "Key 2 saved (" + Gemini.Key2.Length + " characters) · requests per month: " + (Gemini.CapOf(1) == 0 ? "unlimited" : Gemini.CapOf(1).ToString()) : "No second key: the crowd follows built-in rules.", Gemini.Key2.Length > 10 ? U.Good : U.Warn);
            W.TextBtn(nc, Gemini.NetizensOn ? "NETIZENS = GEMINI: ON" : "NETIZENS = GEMINI: OFF (RULES)", Gemini.NetizensOn ? U.Good : U.Ghost(.2f), 60, () => { Gemini.NetizensOn = !Gemini.NetizensOn; UIM.RebuildTop(); }, 20);
            var nr = HRow(nc, 64);
            W.TextBtn(nr, "REQUESTS: " + (Gemini.CapOf(1) == 0 ? "UNLIMITED" : Gemini.CapOf(1) + "/MO"), U.Ghost(.2f), 60, () => { int v = Gemini.CapOf(1); Gemini.SetCap(1, v == 0 ? 10 : v >= 100 ? 0 : v * 2); UIM.RebuildTop(); }, 20);
            W.TextBtn(nr, "TEST KEY 2", U.Accent, 60, () => Gemini.Ask("Reply with the single word OK.", t => UIM.Toast(t != null ? "Key 2 replied: " + t : "Key 2 error: " + Gemini.LastError), 20, 1), 20, Gemini.Key2.Length > 10, U.OnAccent);
            W.TextBtn(nr, "CLEAR KEY 2", U.Bad, 60, () => { Gemini.Key2 = ""; UIM.RebuildTop(); }, 20, Gemini.Key2.Length > 10);
            var cd = Card(c, -1, .1f); Small(cd, "Silicon Frontier: Tech Empire"); U.T(cd, "\"Technology should be created by the player's decisions, not merely unlocked from a predefined list.\"", 24, W.White, TextAnchor.UpperLeft, FontStyle.Italic);
        }
    }
}
