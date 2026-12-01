using System;
using System.Collections.Generic;
using System.Linq;
using UnityEngine;
using UnityEngine.UI;

namespace SF
{
    public static class Tabs_
    {
        static string N(float v) { return v >= 1e6f ? (v / 1e6f).ToString("0.00") + "M" : v >= 1000 ? (v / 1000f).ToString("0.0") + "k" : v.ToString("0"); }
        static string Hex(Color c) { return "#" + ColorUtility.ToHtmlStringRGB(c); }
        static void Act(string err) { if (err != null) UIM.Toast(err); }
        static string[] CatNames() { return Defs.C.Select(d => d.name).ToArray(); }

        static void Kpi(Transform row, string title, string val, Color col)
        {
            var c = U.Card(row, null, 18, 2); U.Small(c, title); U.T(c, val, 38, col, TextAnchor.UpperLeft, FontStyle.Bold);
        }

        // ================= HOME =================
        public static void HomeTab(RectTransform c)
        {
            var S = Game.S;
            var raw = U.Obj("3D", c).gameObject.AddComponent<RawImage>(); raw.texture = Showcase.HomeRT; U.LE(raw, 600);
            var row = U.Row(c, 12); Kpi(row, "Cash", Game.Money(S.cash), S.cash < 0 ? U.Bad : U.Txt);
            float lastP = S.history.Count > 0 ? S.history[S.history.Count - 1].profit : 0; Kpi(row, "Profit / mo", Game.Money(lastP), lastP >= 0 ? U.Good : U.Bad);
            row = U.Row(c, 12); Kpi(row, "Brand", S.brand.ToString("0") + " / 100", U.Accent); Kpi(row, "Reputation", S.rep.ToString("0") + " / 100", S.rep >= 50 ? U.Good : U.Warn);
            var st = U.Card(c); U.H(st, K.Stage[S.stage]);
            if (S.stage + 1 < K.StageVal.Length) { float lo = K.StageVal[S.stage], hi = K.StageVal[S.stage + 1]; U.Bar(st, (S.valuation - lo) / (hi - lo), U.Accent, Game.Money(S.valuation) + " / " + Game.Money(hi)); U.Small(st, "Next: " + K.Stage[S.stage + 1] + " (company valuation)"); }
            else U.Small(st, "You rule the industry. Valuation " + Game.Money(S.valuation));
            U.Chooser(c, "3D showcase", CatNames(), Showcase.CatIdx, i => { Showcase.Show(i); UIM.Refresh(); });

            var al = U.Card(c); U.H(al, "Needs attention");
            int n = 0;
            int idle = S.staff.FindAll(e => e.dept == 0 && e.busy < 0).Count;
            if (S.projects.Count == 0) { U.T(al, "No research running. " + idle + " researchers idle.", 30, U.Warn); n++; }
            else if (idle > 0) { U.T(al, idle + " researcher(s) idle.", 30, U.Warn); n++; }
            foreach (var p in S.products) if (p.state == (int)PState.Testing) { U.T(al, p.name + " finished development: launch it!", 30, U.Good); n++; }
            foreach (var p in S.products) if (p.state == (int)PState.OnMarket && p.shortfall > 1) { U.T(al, p.name + ": factory is full, sales are being lost.", 30, U.Bad); n++; }
            if (!S.products.Exists(p => p.state == (int)PState.OnMarket || p.state == (int)PState.Developing || p.state == (int)PState.Testing)) { U.T(al, "No products yet. Design one in the Products tab.", 30, U.Warn); n++; }
            float burn = S.history.Count > 0 ? S.history[S.history.Count - 1].salaries + S.history[S.history.Count - 1].upkeep : 0;
            if (S.history.Count > 2 && lastP < 0 && S.cash < -lastP * 4) { U.T(al, "Cash runway is short: " + (S.cash / Mathf.Max(1, -lastP)).ToString("0.0") + " months.", 30, U.Bad); n++; }
            foreach (var d in S.deals) if (d.active) { U.T(al, "Contract: " + d.qty + " " + Defs.C[d.cat].name + " due " + Game.MonthStr(d.dueMonth), 30, U.Warn); n++; }
            if (n == 0) U.Small(al, "All good. Keep innovating.");

            var nw = U.Card(c); U.H(nw, "Industry news");
            for (int i = 0; i < Mathf.Min(8, S.log.Count); i++) U.T(nw, S.log[i], 26, i == 0 ? U.Txt : U.Dim);
        }

        // ================= RESEARCH =================
        public static void ResearchTab(RectTransform c)
        {
            var S = Game.S;
            U.Btn(c, "+ New Custom Research", () => Dialogs.ResearchDesigner(Game.NewDraft(0)), U.Accent, 36, 110);
            var kc = U.Card(c); U.H(kc, "Company knowledge");
            for (int d = 0; d < 8; d++) { var r = U.Row(kc, 12); var t = U.T(r, K.Dom[d], 26, K.DomCol[d]); U.LE(t, -1, 300, 0); U.Bar(r, Mathf.Clamp01(S.knowledge[d] / 300f), K.DomCol[d], S.knowledge[d].ToString("0"), 30); }
            U.Small(kc, "Knowledge makes research more capable. Even failures add to it.");

            if (S.projects.Count > 0) U.H(c, "Active research");
            foreach (var p in S.projects)
            {
                var pc = U.Card(c); U.T(pc, p.name + "  <color=" + Hex(K.DomCol[p.domain]) + ">" + K.Dom[p.domain] + "</color>", 34, U.Txt, TextAnchor.UpperLeft, FontStyle.Bold);
                var targets = new List<string>(); for (int i = 0; i < 6; i++) if (p.w[i] > .001f) targets.Add(K.Par[i] + " +" + p.w[i].ToString("0.0")); else if (p.w[i] < -.001f) targets.Add(K.Par[i] + " -" + (-p.w[i]).ToString("0.0"));
                U.Small(pc, string.Join(", ", targets.ToArray()) + (p.goal != "" ? "\n\"" + p.goal + "\"" : ""));
                U.Bar(pc, p.progress, U.Accent, (p.progress * 100).ToString("0") + "% · " + ((1 - p.progress) * p.months).ToString("0.0") + " mo left · spent " + Game.Money(p.spent));
                var pp = p; U.Btn(pc, "Cancel project", () => Dialogs.Confirm("Cancel " + pp.name + "? Spent money is lost.", () => Game.CancelResearch(pp)), U.Panel2, 28, 76);
            }

            U.H(c, "Technology library");
            var techs = S.techs.OrderBy(t => t.baseline).ThenByDescending(t => t.month).ToList();
            foreach (var t in techs)
            {
                var tc = U.Card(c, t.baseline ? U.Panel : U.Panel2); var tt = t;
                U.T(tc, t.name + (t.gen > 1 ? "  Gen " + t.gen : ""), 32, U.Txt, TextAnchor.UpperLeft, FontStyle.Bold);
                U.Small(tc, "<color=" + Hex(K.DomCol[t.domain]) + ">" + K.Dom[t.domain] + "</color> · " + t.origin + (t.uses > 0 ? " · used in " + t.uses + " launches" : ""));
                U.T(tc, U.Fx(t.fx), 26);
                if (!t.baseline) U.Btn(tc, "Refine / build on this", () => { var d = Game.NewDraft(tt.domain); d.baseTech = tt.id; d.approaches = 1 << (int)Approach.Refine; Dialogs.ResearchDesigner(d); }, U.Panel, 26, 70);
            }
            if (S.researchLog.Count > 0)
            {
                var lg = U.Card(c); U.H(lg, "Research log");
                foreach (var l in S.researchLog.Take(10))
                {
                    var col = l.outcome == "Breakthrough" ? U.Good : l.outcome == "Success" ? U.Accent : l.outcome == "Failure" ? U.Bad : U.Warn;
                    U.T(lg, "<color=" + Hex(col) + ">" + l.outcome + "</color> · " + l.name + "  <color=#8FA0BF>" + Game.MonthStr(l.month) + "</color>", 28);
                    if (l.note != "") U.Small(lg, l.note);
                }
            }
        }

        // ================= PRODUCTS =================
        public static Product Clone(Product p)
        {
            var n = Game.NewProduct(p.cat); n.name = p.name + " II"; Array.Copy(p.spec, n.spec, p.spec.Length);
            for (int i = 0; i < p.parts.Length; i++) n.parts[i] = new PartRef { pid = p.parts[i].pid, tier = p.parts[i].tier };
            Game.Refresh(n); n.price = Mathf.Round(p.price); return n;
        }

        public static void ProductsTab(RectTransform c)
        {
            var S = Game.S;
            U.Btn(c, "+ Design New Product", () => Dialogs.ProductDesigner(Game.NewProduct((int)Cat.CPU), true), U.Accent, 36, 110);
            var order = S.products.OrderBy(p => p.state == (int)PState.OnMarket ? 1 : p.state == (int)PState.Retired ? 9 : 0).ToList();
            if (order.Count == 0) { var e = U.Card(c); U.Small(e, "No products yet. Start with a CPU or RAM stick: cheaper to develop. Better technologies from Research make better products."); }
            int retired = 0;
            foreach (var p in order)
            {
                var d = Defs.C[p.cat]; var pp = p;
                if (p.state == (int)PState.Retired) { retired++; continue; }
                var pc = U.Card(c, p.state == (int)PState.OnMarket ? U.Panel2 : U.Panel);
                U.T(pc, p.name + "  <color=#8FA0BF>" + d.name + "</color>", 34, U.Txt, TextAnchor.UpperLeft, FontStyle.Bold);
                U.T(pc, "Perf <b>" + p.st.perf.ToString("0") + "</b> · Feat <b>" + p.st.feat.ToString("0") + "</b> · Eff <b>" + p.st.eff.ToString("0") + "</b> · Rel <b>" + Calc.Rel(p).ToString("0") + "</b> · Cost <b>$" + p.st.cost.ToString("0") + "</b>", 26);
                U.Small(pc, p.st.info);
                switch ((PState)p.state)
                {
                    case PState.Developing:
                        U.Bar(pc, p.progress, U.Warn, "Development " + (p.progress * 100).ToString("0") + "% · " + ((1 - p.progress) * p.devMonths).ToString("0.0") + " mo left");
                        U.Btn(pc, "Cancel development", () => Dialogs.Confirm("Cancel " + pp.name + "?", () => { pp.state = (int)PState.Retired; Game.Notify(); }), U.Panel2, 26, 70);
                        break;
                    case PState.Testing:
                        var risk = p.defects > .1f ? "<color=#F87171>High</color>" : p.defects > .05f ? "<color=#FBBF24>Medium</color>" : "<color=#4ADE80>Low</color>";
                        U.T(pc, "Defect risk: " + risk + " · QA rounds " + p.qaRounds + "/3", 28);
                        var r = U.Row(pc, 10);
                        U.Btn(r, "Run QA\n" + Game.Money(Game.QaCost(p)), () => Act(Game.RunQA(pp)), U.Panel, 26, 100, p.qaRounds < 3);
                        U.Btn(r, "Launch...", () => Dialogs.LaunchDialog(pp), U.Good, 30, 100);
                        break;
                    case PState.OnMarket:
                        var share = Market.ShareOf(S, p.cat, p);
                        U.T(pc, "Sold last month: <b>" + N(p.lastSold) + "</b> · Revenue " + Game.Money(p.lastRevenue) + " · Inventory " + N(p.inventory) + "\nMargin/unit " + Game.Money(p.price - p.st.cost) + " · Lifetime profit " + Game.Money((float)p.totalProfit), 26);
                        if (p.shortfall > 1) U.T(pc, "Factory full: built " + N(Mathf.Max(0, p.lastSold + p.inventory)) + ", wanted " + N(p.shortfall) + " more. Expand capacity (Company > Facilities) or outsource.", 26, U.Bad);
                        var pr = U.Row(pc, 8);
                        U.Btn(pr, "-5%", () => { pp.price = Mathf.Max(1, Mathf.Round(pp.price * .95f)); Game.Notify(); }, U.Panel, 30, 80); U.LE(pr.GetChild(0), -1, 130, 0);
                        var pt = U.T(pr, "Price $" + pp.price.ToString("0"), 34, U.Txt, TextAnchor.MiddleCenter, FontStyle.Bold); U.LE(pt, 80, -1, 1);
                        U.Btn(pr, "+5%", () => { pp.price = Mathf.Round(pp.price * 1.05f + 1); Game.Notify(); }, U.Panel, 30, 80); U.LE(pr.GetChild(2), -1, 130, 0);
                        if (p.cat != (int)Cat.OS)
                        {
                            var mr = U.Row(pc, 8);
                            U.Btn(mr, p.auto ? "Production: AUTO" : "Production: MANUAL", () => { pp.auto = !pp.auto; if (!pp.auto && pp.target <= 0) pp.target = Mathf.Max(500, pp.lastSold); Game.Notify(); }, p.auto ? U.Good : U.Warn, 24, 76);
                            U.Btn(mr, p.outsource ? "Outsourced (+30%)" : "Own factory", () => { pp.outsource = !pp.outsource; Game.Notify(); }, p.outsource ? U.Warn : U.Panel, 24, 76);
                            if (!p.auto) U.SliderRow(pc, "Units / month", 0, Mathf.Max(1000, Game.Capacity), 100, p.target, v => N(v), v => pp.target = v);
                        }
                        U.Small(pc, "Market share in " + d.name + ": " + (share * 100).ToString("0.0") + "%");
                        var br = U.Row(pc, 8);
                        U.Btn(br, "Next generation", () => Dialogs.ProductDesigner(Clone(pp), true), U.Accent, 26, 76);
                        U.Btn(br, "Discontinue", () => Dialogs.Confirm("Discontinue " + pp.name + "? Remaining stock is written off.", () => Game.Retire(pp)), U.Panel, 26, 76);
                        break;
                }
            }
            if (retired > 0) U.Small(c, retired + " retired/cancelled product(s) hidden.");
        }

        // ================= MARKET =================
        public static void MarketTab(RectTransform c)
        {
            var S = Game.S; int cat = UIM.MarketCat; var d = Defs.C[cat]; float y = Calc.Yrs(S);
            U.Chooser(c, "Category", CatNames(), cat, i => { UIM.MarketCat = i; UIM.Refresh(); });
            var sc = U.Card(c); U.H(sc, d.name + " market");
            for (int s = 0; s < 4; s++)
            {
                float dem = SF.Market.Demand(S, cat, s);
                U.T(sc, "<b>" + K.SegName[s] + "</b>  demand " + N(dem) + "/mo\n<color=#8FA0BF>expects perf " + Calc.PerfRef(s, y).ToString("0") + " · feat " + Calc.FeatRef(s, y).ToString("0") + " · ~$" + Calc.PriceRef(cat, s).ToString("0") + "</color>", 27);
            }
            float tr = S.trend[cat]; U.Small(sc, "Trend: " + (tr > 1.05f ? "<color=#4ADE80>rising</color>" : tr < .95f ? "<color=#F87171>falling</color>" : "stable") + " (" + (tr * 100).ToString("0") + "%). Expectations grow ~22% per year.");
            var pc = U.Card(c); U.H(pc, "Products on sale");
            var all = SF.Market.InCat(S, cat, null).OrderByDescending(p => p.lastSold).ToList();
            float tot = all.Sum(p => p.lastSold);
            foreach (var p in all)
            {
                string who = p.owner < 0 ? "<color=#35D0E8>YOU</color>" : S.comps.Find(x => x.id == p.owner).name;
                U.T(pc, who + " · " + p.name + "\nperf " + p.st.perf.ToString("0") + " · feat " + p.st.feat.ToString("0") + " · eff " + p.st.eff.ToString("0") + " · rel " + Calc.Rel(p).ToString("0") + " · $" + p.price.ToString("0") + "\n<color=#8FA0BF>" + N(p.lastSold) + " units (" + (tot > 0 ? p.lastSold / tot * 100 : 0).ToString("0") + "%)</color>", 25, p.owner < 0 ? U.Txt : U.Dim);
            }
            if (all.Count == 0) U.Small(pc, "Nobody sells this yet.");

            U.H(c, "Competitors");
            foreach (var cp in S.comps)
            {
                var cc = U.Card(c); U.T(cc, cp.name + "  <color=#8FA0BF>" + K.Arch[cp.arch] + "</color>", 32, U.Txt, TextAnchor.UpperLeft, FontStyle.Bold);
                U.Small(cc, "Market reach " + (cp.reach * 100).ToString("0") + "% · " + cp.products.Count + " products");
                string lv = ""; for (int i = 0; i < 8; i++) lv += "<color=" + Hex(K.DomCol[i]) + ">" + K.Dom[i].Split(' ')[0].Substring(0, 3) + " " + cp.lvl[i].ToString("0.0") + "</color>  ";
                U.T(cc, lv, 24);
            }

            U.H(c, "Contracts");
            foreach (var dl in S.deals.ToList())
            {
                var dc = U.Card(c, U.Panel2); var dd = dl;
                U.T(dc, dl.client + " wants " + N(dl.qty) + " " + Defs.C[dl.cat].name, 32, U.Txt, TextAnchor.UpperLeft, FontStyle.Bold);
                U.Small(dc, "Min perf " + dl.minPerf.ToString("0") + " · $" + dl.price.ToString("0") + "/unit (" + Game.Money(dl.price * dl.qty) + ") · penalty " + Game.Money(dl.penalty));
                if (!dl.active) { U.Small(dc, "Offer expires " + Game.MonthStr(dl.dueMonth) + ". You get 6 months to deliver."); U.Btn(dc, "Accept contract", () => Game.AcceptDeal(dd), U.Good, 28, 80); }
                else
                {
                    U.Bar(dc, (float)dl.delivered / dl.qty, U.Good, dl.delivered + " / " + dl.qty + " delivered · due " + Game.MonthStr(dl.dueMonth));
                    var cand = S.products.Where(p => p.cat == dl.cat && p.state == (int)PState.OnMarket && p.inventory >= 1 && p.st.perf >= dl.minPerf).OrderByDescending(p => p.inventory).FirstOrDefault();
                    if (cand != null) U.Btn(dc, "Deliver " + N(Mathf.Min(dl.qty - dl.delivered, cand.inventory)) + " from " + cand.name, () => Act(Game.Deliver(dd, cand)), U.Accent, 26, 80);
                    else U.Small(dc, "No product with enough stock meets the performance requirement.", U.Warn);
                }
            }
            if (S.deals.Count == 0) U.Small(c, "No contract offers right now. Offers appear monthly.");

            U.H(c, "Technology licensing");
            foreach (var l in S.licenses.ToList())
            {
                var lc = U.Card(c, U.Panel2); var ll = l; var cp = S.comps[l.comp];
                if (l.kind == 0) { U.T(lc, "License in: " + l.name, 30, U.Txt, TextAnchor.UpperLeft, FontStyle.Bold); U.T(lc, U.Fx(l.fx), 25); U.Btn(lc, "Buy license " + Game.Money(l.fee), () => Game.AcceptLicense(ll), U.Accent, 26, 76, S.cash >= l.fee); }
                else if (l.kind == 1) { U.T(lc, cp.name + " wants to license your " + l.name, 30, U.Txt, TextAnchor.UpperLeft, FontStyle.Bold); U.Small(lc, Game.Money(l.royalty) + "/month for 18 months. They also advance in " + K.Dom[l.domain] + "."); U.Btn(lc, "License it out", () => Game.AcceptLicense(ll), U.Good, 26, 76); }
                else U.T(lc, "Licensing " + l.name + " to " + cp.name + ": " + Game.Money(l.royalty) + "/mo, " + l.monthsLeft + " mo left", 26, U.Good);
            }
            if (S.licenses.Count == 0) U.Small(c, "No licensing offers right now.");

            U.H(c, "University partnerships");
            var pa = U.Card(c); U.Small(pa, "$25k/month for 12 months: +4 knowledge per month in a field and 8% cheaper research there.");
            for (int dm = 0; dm < 8; dm += 2)
            {
                var r = U.Row(pa, 8);
                for (int k = dm; k < dm + 2; k++) { int kk = k; bool has = S.partners.Exists(p => p.domain == kk); U.Btn(r, K.Dom[k] + (has ? "\n(active)" : ""), () => { Act(Game.StartPartnership(kk)); }, has ? U.Good : U.Panel, 24, 90, !has); }
            }
        }

        // ================= COMPANY =================
        public static void CompanyTab(RectTransform c)
        {
            var S = Game.S; string[] subs = { "Finance", "Staff", "Facilities", "System" };
            var row = U.Row(c, 8); for (int i = 0; i < 4; i++) { int k = i; U.Btn(row, subs[i], () => { UIM.CompanySub = k; UIM.Refresh(); }, UIM.CompanySub == i ? U.Accent : U.Panel2, 26, 80); }
            switch (UIM.CompanySub)
            {
                case 0: Finance(c); break; case 1: Staff(c); break; case 2: Facilities(c); break; default: SystemTab(c); break;
            }
        }

        static void Finance(RectTransform c)
        {
            var S = Game.S;
            var fc = U.Card(c); U.H(fc, "Last month");
            if (S.history.Count > 0)
            {
                var h = S.history[S.history.Count - 1];
                U.T(fc, "Revenue " + Game.Money(h.revenue) + "\nCost of goods " + Game.Money(-h.cogs) + "\nSalaries " + Game.Money(-h.salaries) + "\nR&D and development " + Game.Money(-h.rd) + "\nMarketing " + Game.Money(-h.marketing) + "\nFacilities & misc " + Game.Money(-h.upkeep) + "\nInterest " + Game.Money(-h.interest) + "\nTax & investors " + Game.Money(-h.tax) + "\n<b>Net " + Game.Money(h.profit) + "</b>", 28);
            }
            else U.Small(fc, "No monthly report yet.");
            var hc = U.Card(c); U.H(hc, "Recent months");
            foreach (var h in S.history.AsEnumerable().Reverse().Take(8)) U.T(hc, Game.MonthStr(h.month) + "   rev " + Game.Money(h.revenue) + "   <color=" + (h.profit >= 0 ? "#4ADE80" : "#F87171") + ">" + Game.Money(h.profit) + "</color>", 26);
            var lc = U.Card(c); U.H(lc, "Loans"); U.Small(lc, "Debt " + Game.Money(Game.LoanTotal()) + " · credit limit " + Game.Money(Game.CreditLimit()) + " · 1.2%/month, 18 months");
            foreach (var l in S.loans) U.T(lc, Game.Money(l.amount) + " left · " + l.monthsLeft + " mo", 26);
            var r = U.Row(lc, 8); foreach (var a in new[] { 500000f, 1000000f, 3000000f }) { float aa = a; U.Btn(r, "Borrow\n" + Game.Money(a), () => Act(Game.Borrow(aa)), U.Panel2, 26, 100); }
            if (S.investorShare > 0) U.Small(lc, "Investors take " + (S.investorShare * 100).ToString("0") + "% of profits.");
        }

        static void Staff(RectTransform c)
        {
            var S = Game.S;
            var sc = U.Card(c); U.H(sc, "Team " + S.staff.Count + "/" + Game.StaffCap);
            string t = ""; for (int i = 0; i < 4; i++) t += K.DeptName[i] + " " + Game.Count((Dept)i) + "   "; U.T(sc, t, 28);
            U.Small(sc, "R&D: research · Engineering: speeds product development · Production: +250 capacity each · Marketing: brand growth");
            U.H(c, "Candidates");
            foreach (var e in S.candidates.ToList())
            {
                var ec = U.Card(c); var ee = e; U.T(ec, e.name + "  <color=#8FA0BF>" + K.DeptName[e.dept] + "</color>  skill " + e.skill.ToString("0"), 30, U.Txt, TextAnchor.UpperLeft, FontStyle.Bold);
                if (e.dept == 0) { var top = Enumerable.Range(0, 8).OrderByDescending(i => e.dom[i]).Take(2).ToList(); U.Small(ec, "Best in " + string.Join(", ", top.Select(i => K.Dom[i] + " " + e.dom[i].ToString("0")).ToArray())); }
                U.Btn(ec, "Hire for " + Game.Money(e.salary) + "/mo", () => Act(Game.Hire(ee)), U.Good, 26, 76);
            }
            U.H(c, "Employees");
            foreach (var e in S.staff.ToList())
            {
                var ec = U.Card(c); var ee = e; int bd = Enumerable.Range(0, 8).OrderByDescending(i => e.dom[i]).First();
                U.T(ec, e.name + "  <color=#8FA0BF>" + K.DeptName[e.dept] + "</color>  skill " + e.skill.ToString("0") + (e.busy >= 0 ? "  <color=#FBBF24>(on research)</color>" : ""), 28, U.Txt, TextAnchor.UpperLeft, FontStyle.Bold);
                var r = U.Row(ec, 8);
                if (e.dept == 0) { U.Small(r, K.Dom[bd] + " " + e.dom[bd].ToString("0") + " · " + Game.Money(e.salary) + "/mo"); U.Btn(r, "Train", () => Act(Game.Train(ee, bd)), U.Panel2, 24, 64); U.LE(r.GetChild(1), -1, 150, 0); }
                else U.Small(r, Game.Money(e.salary) + "/mo");
                U.Btn(r, "Fire", () => Dialogs.Confirm("Fire " + ee.name + "? (costs 1 month salary)", () => Game.Fire(ee)), U.Panel2, 24, 64); U.LE(r.GetChild(r.childCount - 1), -1, 130, 0);
            }
        }

        static void Facilities(RectTransform c)
        {
            var S = Game.S;
            var lc = U.Card(c); U.H(lc, "Research lab level " + S.labLevel + "/5"); U.Small(lc, "+0.15 research capability per level. Level 2 unlocks lab prototyping.");
            U.Btn(lc, S.labLevel >= 5 ? "Max level" : "Upgrade " + Game.Money(Game.LabCost()), () => Act(Game.UpgradeLab()), U.Accent, 28, 80, S.labLevel < 5);
            var oc = U.Card(c); U.H(oc, "Office level " + S.officeLevel + "/5"); U.Small(oc, "Staff capacity " + Game.StaffCap + ". Upkeep $8k/month per level.");
            U.Btn(oc, S.officeLevel >= 5 ? "Max level" : "Upgrade " + Game.Money(Game.OfficeCost()), () => Act(Game.UpgradeOffice()), U.Accent, 28, 80, S.officeLevel < 5);
            var fc = U.Card(c); U.H(fc, "Factory capacity " + N(Game.Capacity));
            float used = S.products.Where(p => p.state == (int)PState.OnMarket && p.cat != (int)Cat.OS && !p.outsource).Sum(p => (p.auto ? Mathf.Max(p.lastSold, 0) : p.target) * Defs.C[p.cat].capCost);
            U.Bar(fc, Mathf.Clamp01(used / Mathf.Max(1, Game.Capacity)), used > Game.Capacity ? U.Bad : U.Good, "~" + N(used) + " capacity units/mo in use");
            U.Small(fc, "Smartphone x3, Laptop x6, GPU x2 capacity per unit. Outsourcing costs +30% but has no limit." + (S.capacityQueued > 0 ? "\nConstruction: +" + S.capacityQueued + " in " + S.capacityMonths + " mo" : ""));
            U.Btn(fc, "Expand +3000 (" + Game.Money(250000) + ", 2 months)", () => Act(Game.BuyCapacity()), U.Accent, 26, 80, S.capacityQueued <= 0);
            var mc = U.Card(c); U.H(mc, "Marketing");
            U.SliderRow(mc, "Monthly budget", 0, 2000000, 25000, S.marketing, v => Game.Money(v), v => S.marketing = v);
            U.Small(mc, "Raises brand awareness, which decides how much of the market can even see your products.");
        }

        static void SystemTab(RectTransform c)
        {
            var sc = U.Card(c); U.H(sc, "Game");
            U.Btn(sc, "Save now", () => { Game.Save(); UIM.Toast("Saved"); }, U.Accent, 30, 90);
            U.Btn(sc, "Load last save", () => { if (Game.Load()) { UIM.ResetFlags(); UIM.UpdateHud(); Showcase.Rebuild(); UIM.Refresh(); UIM.Toast("Loaded"); } else UIM.Toast("No save found"); }, U.Panel2, 30, 90);
            U.Btn(sc, "New company", () => Dialogs.Confirm("Start a new company? Current progress is lost unless saved.", () => Dialogs.NewGame()), U.Warn, 30, 90);
            U.Small(sc, "The game autosaves every month. Save file: " + Game.SavePath);
            var ab = U.Card(c); U.H(ab, "About"); U.Small(ab, "Silicon Frontier: Tech Empire\n\"Technology should be created by the player's decisions, not merely unlocked from a predefined list.\"");
        }
    }
}
