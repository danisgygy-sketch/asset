using System;
using System.Collections.Generic;
using System.IO;
using UnityEngine;

namespace SF
{
    public static class Game
    {
        public static GameState S;
        public static event Action Changed;
        public static event Action<string> Toast; public static event Action<string, string> Moment;   // celebration card
        public static void Celebrate(string head, string text) { if (Moment != null) Moment(head, text); }
        static int counter;
        public static string SavePath { get { return Path.Combine(Application.persistentDataPath, "save.json"); } }

        public static System.Random Rng() { return new System.Random(S.seed ^ (S.day * 7919) ^ (counter++ * 104729)); }
        public static void Notify() { if (Changed != null) Changed(); }
        public static int Month { get { return S.day / 30; } }
        static readonly string[] Mon = { "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec" };
        public static string DateStr() { return Mon[Month % 12] + " " + (2026 + Month / 12) + " · d" + (S.day % 30 + 1); }
        public static string MonthStr(int m) { return Mon[m % 12] + " " + (2026 + m / 12); }
        public static void Say(string m) { Sfx.Play("notify"); S.log.Insert(0, "[" + Mon[Month % 12] + " " + (2026 + Month / 12) + "] " + m); if (S.log.Count > 60) S.log.RemoveAt(60); if (Toast != null) Toast(m); }
        public static string Money(float v)
        {
            float a = Mathf.Abs(v); string sg = v < 0 ? "-" : "";
            if (a >= 1e9f) return sg + "$" + (a / 1e9f).ToString("0.00") + "B";
            if (a >= 1e6f) return sg + "$" + (a / 1e6f).ToString("0.00") + "M";
            if (a >= 1e3f) return sg + "$" + (a / 1e3f).ToString("0.0") + "k";
            return sg + "$" + a.ToString("0");
        }
        public static int Count(Dept d) { return S.staff.FindAll(e => e.dept == (int)d).Count; }
        public static int Engineers { get { return Count(Dept.Engineering); } }
        public static float Capacity { get { return S.capacity + 250f * Count(Dept.Production); } }
        public static int StaffCap { get { return 8 + 12 * S.officeLevel; } }
        public static float InventoryValue() { float v = 0; foreach (var p in S.products) if (p.state == (int)PState.OnMarket) v += p.inventory * p.st.cost; return v; }
        public static float PlayerShare() { float me = 0, all = 0; foreach (var p in S.products) if (p.state == (int)PState.OnMarket) me += p.lastRevenue; all = me; foreach (var c in S.comps) if (Corp.Alive(c)) all += c.rev; return all > 0 ? me / all : 0; }
        public static Product Prod(int id) { return S.products.Find(p => p.id == id); }
        public static Technology Tech(int id) { return S.techs.Find(t => t.id == id); }

        // ---------------- setup ----------------
        static readonly string[] First = { "Ava", "Liam", "Mina", "Noah", "Sara", "Kenji", "Lara", "Omar", "Priya", "Tomas", "Yuki", "Zane", "Ines", "Raka", "Dewi", "Budi" };
        static readonly string[] Last = { "Chen", "Okoye", "Santoso", "Novak", "Rossi", "Tanaka", "Silva", "Haddad", "Kim", "Berg", "Putri", "Ito", "Lopez", "Wijaya" };
        static readonly string[] BaseName = { "90nm Process", "Classic Architecture", "Standard Memory", "Standard Panel", "Li-ion Cell", "Passive Cooling", "Standard Optics", "Standard Software Stack" };

        public static Employee MakeEmp(System.Random r, Dept d, float bonus)
        {
            var e = new Employee { id = S.nextId++, dept = (int)d, name = First[r.Next(First.Length)] + " " + Last[r.Next(Last.Length)] };
            e.skill = Mathf.Clamp(25 + 40f * (float)r.NextDouble() + bonus, 15, 95);
            for (int i = 0; i < 8; i++) e.dom[i] = Mathf.Clamp(10 + 30f * (float)r.NextDouble() + bonus * .5f, 5, 90);
            if (d == Dept.RnD) { e.dom[r.Next(8)] += 25; e.dom[r.Next(8)] += 15; for (int i = 0; i < 8; i++) e.dom[i] = Mathf.Min(100, e.dom[i]); }
            e.salary = Mathf.Round((3000 + e.skill * 50 + (d == Dept.RnD ? 1500 : 0)) * (S != null ? Calc.Mod(S, "salary") : 1f) / 50f) * 50f;
            return e;
        }

        public static void RefreshCandidates()
        {
            var r = Rng(); S.candidates.Clear(); float b = S.stage * 6f;
            Dept[] d = { Dept.RnD, Dept.RnD, Dept.Engineering, Dept.Engineering, Dept.Production, Dept.Marketing };
            foreach (var x in d) S.candidates.Add(MakeEmp(r, x, b));
        }

        public static int FixedSeed;   // tests: deterministic runs
        public static Action Victory;
        public static void NewGame(string name, int focus, int specialty, int difficulty, int mode = 0)
        {
            counter = 0; S = new GameState { seed = FixedSeed > 0 ? FixedSeed : Environment.TickCount, company = name, focus = focus };
            S.mode = mode; S.cash = mode == 1 ? 5e7f : new[] { 4e6f, 3e6f, 2e6f }[Mathf.Clamp(difficulty, 0, 2)];
            for (int i = 0; i < 9; i++) S.trend[i] = 1f;
            for (int i = 0; i < 8; i++) S.techs.Add(new Technology { id = S.nextId++, name = BaseName[i], domain = i, baseline = true, origin = "Starting technology", goal = "Industry standard" });
            S.knowledge[specialty] = 30;
            if (focus == 1) S.capacity *= 1.5f;
            var r = Rng();
            S.staff.Add(MakeEmp(r, Dept.RnD, 8)); S.staff.Add(MakeEmp(r, Dept.RnD, 4));
            for (int i = 0; i < 3; i++) S.staff.Add(MakeEmp(r, Dept.Engineering, 6));
            S.staff.Add(MakeEmp(r, Dept.Production, 0)); S.staff.Add(MakeEmp(r, Dept.Production, 0)); S.staff.Add(MakeEmp(r, Dept.Marketing, 0));
            S.staff[0].dom[specialty] = Mathf.Min(100, S.staff[0].dom[specialty] + 25);
            Market.CreateComps(S, r);
            RefreshCandidates();
            Recompute(); Say("Welcome to " + name + ". Design your first product or start a research project.");
        }

        // ---------------- research ----------------
        public static ResearchProject NewDraft(int domain)
        {
            var p = new ResearchProject { id = S.nextId, domain = domain, name = "Project " + new[] { "Aurora", "Basalt", "Cobalt", "Drift", "Ember", "Flux", "Helix", "Ion", "Jade", "Kilo" }[S.nextId % 10], goal = "", months = 8, risk = .3f, budget = 150000, seed = UnityEngine.Random.Range(1, 99999) };
            p.w[(int)P.Perf] = .5f; return p;
        }

        public static string StartResearch(ResearchProject pr)
        {
            var e = Research.Evaluate(S, pr); if (e.error != null) return e.error;
            float first = pr.budget / pr.months; if (S.cash < first) return "Not enough cash for the first month";
            foreach (int id in pr.team) { var em = S.staff.Find(x => x.id == id); if (em == null || em.busy >= 0) return "A selected researcher is busy"; }
            pr.id = S.nextId++; foreach (int id in pr.team) S.staff.Find(x => x.id == id).busy = pr.id;
            S.projects.Add(pr); Say("Research started: " + pr.name); Notify(); return null;
        }

        public static void CancelResearch(ResearchProject pr)
        {
            foreach (var e in S.staff) if (e.busy == pr.id) e.busy = -1;
            S.projects.Remove(pr); Say("Research cancelled: " + pr.name + " (" + Money(pr.spent) + " lost)"); Notify();
        }

        static readonly int[][] Related = { new[] { 1, 5 }, new[] { 0, 7 }, new[] { 0, 1 }, new[] { 6, 4 }, new[] { 5, 3 }, new[] { 4, 0 }, new[] { 3, 7 }, new[] { 1, 6 } };

        static void FinishResearch(ResearchProject pr, System.Random r)
        {
            Sfx.Play("research");
            var e = Research.Evaluate(S, pr);
            var res = Research.Resolve(S, pr, e, r);
            Technology a = pr.baseTech >= 0 ? Tech(pr.baseTech) : null, b = pr.comboTech >= 0 ? Tech(pr.comboTech) : null;
            if (b != null && a == null) a = Research.BestIn(S, pr.domain);
            var start = Research.StartFx(S, pr, a, b); var fx = new float[6];
            bool side = false;
            for (int i = 0; i < 6; i++)
            {
                fx[i] = start[i] + res.fx[i];
                if (Research.Has(pr.approaches, Approach.Reverse) && pr.reverseComp >= 0)
                    fx[i] = Mathf.Min(fx[i], Mathf.Max(start[i], Research.MarketFrontier(S, pr.domain, i)));
                fx[i] = Mathf.Clamp(fx[i], -1f, 6f);
            }
            if (res.outcome == 3) { for (int i = 0; i < 6; i++) if (res.fx[i] > .04f) side = true; }
            Technology t = null;
            if (res.outcome < 3 || side)
            {
                int gen = 1; string origin = "Researched in-house";
                if (a != null && (Research.Has(pr.approaches, Approach.Refine) || b != null)) gen = Mathf.Max(a.gen, b != null ? b.gen : 0) + 1;
                string nm = pr.name;
                if (Research.Has(pr.approaches, Approach.Refine) && a != null) { nm = a.name.Split(new[] { " Mk" }, StringSplitOptions.None)[0] + " Mk" + gen; origin = "Refined from " + a.name; }
                else if (b != null) origin = "Combined " + (a != null ? a.name : "?") + " + " + b.name;
                else if (Research.Has(pr.approaches, Approach.Reverse)) origin = "Reverse engineered from " + S.comps[Mathf.Clamp(pr.reverseComp, 0, S.comps.Count - 1)].name;
                if (res.outcome == 3) nm = pr.name + " (side find)";
                t = new Technology { id = S.nextId++, name = nm, goal = pr.goal, domain = pr.domain, gen = gen, fx = fx, month = Month, origin = origin };
                S.techs.Add(t);
            }
            float dk = res.know; S.knowledge[pr.domain] += dk; foreach (int rd in Related[pr.domain]) S.knowledge[rd] += dk * .25f;
            if (res.outcome == 3) S.insight[pr.domain] = Mathf.Min(.5f, S.insight[pr.domain] + .05f);
            float lf = new[] { 2f, 1.5f, 1f, .6f }[res.outcome];
            foreach (var em in S.staff) if (em.busy == pr.id) { em.busy = -1; em.dom[pr.domain] = Mathf.Min(100, em.dom[pr.domain] + lf); em.skill = Mathf.Min(100, em.skill + .4f); }
            string note = res.note; if (res.outcome == 3) note = "No usable technology, but +" + dk.ToString("0") + " knowledge. " + note;
            S.researchLog.Insert(0, new ResearchLog { month = Month, name = pr.name, outcome = ResResult.Name[res.outcome], note = note, techId = t != null ? t.id : -1, score = res.score });
            if (S.researchLog.Count > 30) S.researchLog.RemoveAt(30);
            Say("Research " + ResResult.Name[res.outcome].ToLower() + ": " + pr.name);
            if (res.lawsuit) S.pendingEvent = Events.Lawsuit;
            S.projects.Remove(pr);
        }

        // ---------------- products ----------------
        public static Product NewProduct(int cat)
        {
            var d = Defs.C[cat]; var p = new Product { id = -1, cat = cat, name = d.name + " " + (S.products.FindAll(x => x.cat == cat).Count + 1) };
            p.spec = new float[d.fields.Length]; for (int i = 0; i < p.spec.Length; i++) p.spec[i] = d.fields[i].def;
            p.techIds = new int[d.domains.Length];
            for (int i = 0; i < p.techIds.Length; i++) { var bt = Research.BestIn(S, (int)d.domains[i]); p.techIds[i] = bt != null ? bt.id : -1; }
            p.parts = new PartRef[d.parts.Length]; for (int i = 0; i < p.parts.Length; i++) p.parts[i] = new PartRef { pid = (d.parts[i] == Cat.CPU || cat != (int)Cat.Laptop || d.parts[i] != Cat.GPU) ? -1 : -2, tier = .5f };
            if (cat == (int)Cat.Laptop) p.parts[1].pid = -2;
            Refresh(p); return p;
        }

        public static void Refresh(Product p)
        {
            p.fx = Calc.SlotFx(S, p.cat, p.techIds); Calc.Compute(S, p);
            Calc.DevPlan(S, p, Engineers);
            if (p.price <= 0) p.price = Mathf.Round(p.st.cost * 1.5f);
        }

        public static string StartDev(Product p)
        {
            if (Engineers < 1) return "You need at least one engineer";
            Refresh(p); if (S.cash < p.devCost / p.devMonths) return "Not enough cash for the first month";
            p.id = S.nextId++; p.state = (int)PState.Developing; p.progress = 0; p.bornMonth = Month; p.target = 0;
            S.products.Add(p); Say("Development started: " + p.name); Notify(); return null;
        }

        public static void Launch(Product p, float price, float target, float campaign)
        {
            Sfx.Play("launch"); p.price = price; p.target = target; p.state = (int)PState.OnMarket; p.launchMonth = Month; p.hype = .15f + .4f * campaign / (campaign + 200000f);
            S.cash -= campaign; S.brand = Mathf.Min(100, S.brand + 8f * campaign / (campaign + 400000f));
            foreach (int id in p.techIds) { var t = Tech(id); if (t != null) t.uses++; }
            Say("Launched " + p.name); Celebrate("LAUNCH DAY", p.name); Ai.Announce(S, p); Notify();
        }

        public static void Retire(Product p) { p.state = (int)PState.Retired; p.target = 0; Say("Retired " + p.name + (p.inventory > 0 ? " (" + p.inventory.ToString("0") + " units written off)" : "")); p.inventory = 0; Notify(); }

        public static float QaCost(Product p) { return .1f * p.devCost; }
        public static string RunQA(Product p)
        {
            if (p.qaRounds >= 3) return "Max QA rounds reached"; if (S.cash < QaCost(p)) return "Not enough cash";
            S.cash -= QaCost(p); p.defects *= .45f; p.qaRounds++; Notify(); return null;
        }

        // ---------------- finance & facilities ----------------
        public static float LoanTotal() { float t = 0; foreach (var l in S.loans) t += l.amount; return t; }
        public static float CreditLimit() { return 1.5e6f + .15f * S.valuation; }
        public static string Borrow(float amt)
        {
            if (LoanTotal() + amt > CreditLimit()) return "Over your credit limit (" + Money(CreditLimit()) + ")";
            S.loans.Add(new Loan { amount = amt, rate = .012f, monthsLeft = 18 }); S.cash += amt; Say("Took a loan of " + Money(amt)); Notify(); return null;
        }
        public static float LabCost() { return 400000f * Mathf.Pow(S.labLevel, 1.5f); }
        public static float OfficeCost() { return 300000f * Mathf.Pow(S.officeLevel, 1.4f); }
        public static string UpgradeLab() { if (S.labLevel >= 5) return "Max level"; if (S.cash < LabCost()) return "Not enough cash"; S.cash -= LabCost(); S.labLevel++; Notify(); return null; }
        public static string UpgradeOffice() { if (S.officeLevel >= 5) return "Max level"; if (S.cash < OfficeCost()) return "Not enough cash"; S.cash -= OfficeCost(); S.officeLevel++; Notify(); return null; }
        public static string BuyCapacity() { if (S.capacityQueued > 0) return "Construction already underway"; if (S.cash < 250000) return "Not enough cash"; S.cash -= 250000; S.capacityQueued = 3000; S.capacityMonths = 2; Notify(); return null; }

        public static string Hire(Employee e)
        {
            if (S.staff.Count >= StaffCap) return "Office is full - upgrade it"; if (S.cash < e.salary) return "Not enough cash";
            S.cash -= e.salary; S.candidates.Remove(e); S.staff.Add(e); Notify(); return null;
        }
        public static void Fire(Employee e)
        {
            S.cash -= e.salary; S.staff.Remove(e);
            foreach (var p in S.projects) p.team.Remove(e.id); Notify();
        }
        public static string Train(Employee e, int dom)
        {
            if (S.cash < 15000) return "Not enough cash"; S.cash -= 15000; e.dom[dom] = Mathf.Min(100, e.dom[dom] + 6); e.skill = Mathf.Min(100, e.skill + 1.5f); Notify(); return null;
        }
        public static string StartPartnership(int dom)
        {
            if (S.partners.Exists(p => p.domain == dom)) return "Already partnered"; S.partners.Add(new Partnership { domain = dom, fee = 25000, monthsLeft = 12 }); Say("University partnership in " + K.Dom[dom]); Notify(); return null;
        }

        // ---------------- deals ----------------
        public static float YearRevenue(GameState s) { float t = 0; for (int i = Mathf.Max(0, s.history.Count - 12); i < s.history.Count; i++) t += s.history[i].revenue; return t; }
        public static void AcceptDeal(Deal d) { Sfx.Play("coin"); d.active = true; d.dueMonth = Month + (d.kind == 4 ? 12 : 6); S.cash += d.advance; Say("Accepted contract: " + d.qty + " " + Defs.C[d.cat].name + " for " + d.client); Notify(); }
        public static string Deliver(Deal d, Product p)
        {
            if (p.st.perf < d.minPerf) return "Product performance is below the contract minimum";
            float u = Mathf.Min(d.qty - d.delivered, p.inventory); if (u < 1) return "No inventory to deliver";
            p.inventory -= u; d.delivered += (int)u; S.cash += u * d.price; p.totalSold += u; p.totalProfit += u * (d.price - p.st.cost);
            if (d.delivered >= d.qty)
            {
                S.deals.Remove(d); S.rep = Mathf.Min(100, S.rep + (d.kind == 1 ? 6 : 2)); S.brand = Mathf.Min(100, S.brand + (d.kind == 2 ? 4 : 1));
                float bonus = d.dueMonth - Month >= 3 ? .08f * d.qty * d.price : 0; S.cash += bonus; Say("Contract completed for " + d.client + (bonus > 0 ? " (early bonus " + Money(bonus) + ")" : "")); Pulse.News(d.client + " praises " + S.company + " for delivering on time.");
            }
            Notify(); return null;
        }
        public static void AcceptLicense(LicenseDeal l)
        {
            var c = S.comps[l.comp];
            if (!Corp.Alive(c)) { Say(c.name + " is no longer in business."); S.licenses.Remove(l); Notify(); return; }
            if (l.kind == 0)
            {
                if (S.cash < l.fee) { Say("Not enough cash for the license"); return; }
                S.cash -= l.fee; S.techs.Add(new Technology { id = S.nextId++, name = l.name, domain = l.domain, fx = (float[])l.fx.Clone(), month = Month, origin = "Licensed from " + c.name, goal = "Licensed technology" });
                S.licenses.Remove(l); Say("Licensed " + l.name);
            }
            else if (l.kind == 1)
            {
                c.lvl[l.domain] += .12f; l.kind = 2; l.monthsLeft = 18; Say("Licensed out " + l.name + " to " + c.name + " (" + Money(l.royalty) + "/mo)");
            }
            Notify();
        }

        // ---------------- time ----------------
        public static void AdvanceDay()
        {
            if (S == null || S.gameOver || S.pendingEvent >= 0) return;
            S.day++;
            if (S.day % 30 == 0) MonthStep();
            if (S.day % 15 == 0) Ai.Gulugulu(S);   // the CEO acts twice a month
        }

        static void MonthStep()
        {
            var r = Rng(); var rep = new Report { month = Month };
            // research
            foreach (var pr in new List<ResearchProject>(S.projects))
            {
                float c = pr.budget / pr.months;
                if (S.cash >= c) { S.cash -= c; pr.spent += c; rep.rd += c; pr.progress += 1f / pr.months; } else Say("Research stalled (no cash): " + pr.name);
                if (pr.progress >= .999f) FinishResearch(pr, r);
            }
            // development
            foreach (var p in S.products)
            {
                if (p.state != (int)PState.Developing) continue;
                float c = p.devCost / p.devMonths;
                if (S.cash >= c) { S.cash -= c; rep.rd += c; p.progress += 1f / p.devMonths; }
                if (p.progress >= .999f) { p.state = (int)PState.Testing; Say("Development complete: " + p.name + " - run QA, then launch"); }
            }
            // production
            float capLeft = Capacity; float invVal = 0;
            foreach (var p in S.products)
            {
                if (p.state != (int)PState.OnMarket || p.cat == (int)Cat.OS) continue;
                p.shortfall = 0;
                float want = p.auto ? Mathf.Max(0, Market.Forecast(S, p) * 1.1f - p.inventory) : p.target; if (want <= 0) continue;
                float unit = (p.st.cost + Ai.UnitExtra(p)) * (p.outsource ? 1.3f : 1f) * Capital.CostMul(S) * (p.cat == (int)Cat.Phone ? p.look.CostMul() : 1f); float cc = Defs.C[p.cat].capCost;
                float units = want; if (!p.outsource) units = Mathf.Min(units, capLeft / Mathf.Max(.01f, cc));
                units = Mathf.Min(units, Mathf.Max(0, S.cash) / unit); units = Mathf.Floor(units); p.shortfall = Mathf.Max(0, want - units);
                if (!p.outsource) capLeft -= units * cc;
                S.cash -= units * unit; p.inventory += units;
            }
            foreach (var p in S.products) if (p.state == (int)PState.OnMarket) invVal += p.inventory * p.st.cost;
            // sales
            float revenue, cogs; Market.SellMonth(S, out revenue, out cogs); S.cash += revenue; rep.revenue = revenue; rep.cogs = cogs;
            float cRev, cPen; Capital.Contracts(S, out cRev, out cPen); S.cash += cRev; rep.revenue += cRev; rep.upkeep += cPen;   // framework contracts are paid first; a shortage is paid as upkeep below
            // recalls
            float recall = 0;
            foreach (var p in S.products)
                if (p.state == (int)PState.OnMarket && Month - p.launchMonth < 6 && p.defects > .05f && r.NextDouble() < p.defects * 1.2f)
                {
                    float cost = p.inventory * p.st.cost * .3f + .1f * p.devCost; S.cash -= cost; recall += cost; S.rep = Mathf.Max(0, S.rep - 8); p.defects = 0; Pulse.Recall(p); Say("RECALL: " + p.name + " had defects. Cost " + Money(cost) + ", reputation -8");
                }
            Pulse.Month(S, r); Gemini.NewMonth(); Net.Month(S, r);
            float aiRev, aiCost; Ai.Month(S, r, out aiRev, out aiCost); S.cash += aiRev; rep.revenue += aiRev;
            // costs
            foreach (var e in S.staff) rep.salaries += e.salary;
            rep.upkeep += 15000f * S.labLevel + 8000f * S.officeLevel + 5f * S.capacity + .01f * invVal;
            Mega.Step(S, r); float osInc = S.me.osIncome; S.me.osIncome = 0; S.cash += osInc; rep.revenue += osInc;
            float plat = Mega.PlayerFee(S); Mega.Receive(S, plat); rep.platform = plat; rep.upkeep += aiCost + plat; rep.marketing = S.marketing;
            float interest = 0; foreach (var l in new List<Loan>(S.loans)) { float pr = l.amount / l.monthsLeft; interest += l.amount * l.rate; S.cash -= pr; l.amount -= pr; if (--l.monthsLeft <= 0) S.loans.Remove(l); }
            rep.interest = interest;
            foreach (var pa in S.partners) { S.cash -= pa.fee; rep.rd += pa.fee; S.knowledge[pa.domain] += 4f; pa.monthsLeft--; }
            S.partners.RemoveAll(p => p.monthsLeft <= 0);
            float roy = 0; foreach (var l in S.licenses) if (l.kind == 2) { roy += l.royalty; l.monthsLeft--; } else l.monthsLeft--;
            S.licenses.RemoveAll(l => l.monthsLeft <= 0); roy += Patents.Month(S, new System.Random(Month * 104729 + 7)); rep.revenue += roy;
            S.cash += roy - rep.salaries - rep.upkeep - rep.marketing - interest;   // R&D, recalls and loan principal were paid above
            float profit = rep.revenue - rep.cogs - rep.salaries - rep.rd - rep.marketing - rep.upkeep - interest - recall;
            if (profit > 0) { rep.tax = profit * (.15f + S.investorShare + (1f - S.owner) * .3f); S.cash -= rep.tax; }
            rep.profit = profit - rep.tax;
            // brand & reputation
            float mkStaff = Count(Dept.Marketing); float bonus = (1f + .12f * Mathf.Sqrt(mkStaff)) * (S.focus == 2 ? 1.5f : 1f);
            S.brand = Mathf.Clamp(S.brand * .98f + 4f * S.marketing / (S.marketing + 250000f) * bonus * (1f - S.brand / 100f), 0, 100);
            float qs = 0; int qn = 0; foreach (var p in S.products) if (p.state == (int)PState.OnMarket && p.lastSold > 0) { qs += p.lastQ; qn++; }
            if (qn > 0) { float target = Mathf.Clamp(50f + 30f * qs / qn, 10, 95); S.rep += .15f * (target - S.rep); }
            foreach (var p in S.products) p.hype *= .8f;
            // factory construction
            if (S.capacityQueued > 0 && --S.capacityMonths <= 0) { S.capacity += S.capacityQueued; S.capacityQueued = 0; Say("New factory capacity online"); }
            // modifiers
            foreach (var m in S.mods) m.monthsLeft--; S.mods.RemoveAll(m => m.monthsLeft <= 0);
            // deals expiry
            foreach (var d in new List<Deal>(S.deals))
                if (d.dueMonth <= Month)
                {
                    S.deals.Remove(d);
                    if (d.kind == 4 && d.active) { S.rep = Mathf.Min(100, S.rep + 2); Say("Framework contract with " + d.client + " completed (" + d.delivered + " units)"); continue; }
                    if (d.active) { float pen = d.penalty + d.advance; S.cash -= pen; S.rep = Mathf.Max(0, S.rep - 5); Say("Contract failed for " + d.client + ": penalty " + Money(pen)); Pulse.News(d.client + " publicly criticises " + S.company + " for missing a delivery."); S.sentiment = Mathf.Max(-1f, S.sentiment - .15f); }
                }
            // world
            Market.StepWorld(S, r); RefreshCandidates(); GenOffers(r); var cr0 = new System.Random(Month * 7919 + 13); Capital.Offer(S, cr0); Capital.Supply(S, cr0);   // own RNG: the main sequence keeps its seeded outcomes if (Month % 12 == 11) { Capital.Year(S); Guide.YearReview(S); }
            Recompute(); rep.cash = S.cash; rep.cashFlow = S.cash - (S.history.Count > 0 ? S.history[S.history.Count - 1].cash : S.cash); S.history.Add(rep); if (S.history.Count > 36) S.history.RemoveAt(0);
            if (S.cash < -100000) { if (++S.negMonths >= 3 && S.mode == 0) { S.gameOver = true; Say("Bankruptcy. Your company ran out of money."); } } else S.negMonths = 0;
            if (r.NextDouble() < .35 && S.pendingEvent < 0) S.pendingEvent = Events.Pick(S, r);
            Goals.Check(S); Save();
            Notify();
        }

        static void GenOffers(System.Random r)
        {
            if (S.aiw.revolution && S.deals.FindAll(d => d.kind == 3 && !d.active).Count < 2 && r.NextDouble() < .35 + .3 * S.aiw.hype)
            {
                // AI labs buying hardware: priced off the simulated compute shortage, sized for the player's stage
                int cat = new[] { 1, 1, 2, 3, 0 }[r.Next(5)]; float y = Calc.Yrs(S), mp = Calc.PerfRef(1, y) * (.8f + .5f * (float)r.NextDouble());
                float price = Defs.C[cat].priceRef * (1f + .35f * Mathf.Clamp(S.aiw.shortage, 0, 2)) * (1f + (mp / Calc.PerfRef(1, y) - 1f) * .5f); int qty = (int)(Mathf.Round((1500 + r.Next(5000)) * (1f + S.stage) / 100f) * 100f);
                var labs = S.comps.FindAll(c => Corp.Alive(c) && c.ai.stage >= 1); string client = labs.Count > 0 ? labs[r.Next(labs.Count)].name + " AI Lab" : "Frontier AI Lab";
                S.deals.Add(new Deal { id = S.nextId++, kind = 3, client = client, cat = cat, qty = qty, minPerf = Mathf.Round(mp), price = Mathf.Round(price), penalty = Mathf.Round(qty * price * .1f), dueMonth = Month + 3 });
            }
            int open = S.deals.FindAll(d => !d.active).Count;
            if (open < 3 && r.NextDouble() < (S.focus == 3 ? .7 : .4))
            {
                int cat = r.Next(8); float y = Calc.Yrs(S);
                float scale = 1f + S.stage * 1.5f; float mp = Calc.PerfRef(1, y) * (.7f + .7f * (float)r.NextDouble());
                float price = Defs.C[cat].priceRef * (.75f + .25f * (float)r.NextDouble()) * (1f + (mp / Calc.PerfRef(1, y) - 1f) * .5f) * (S.focus == 3 ? 1.25f : 1f);
                int qty = (int)(Mathf.Round((2000 + r.Next(8000)) * scale / 100f) * 100f * (cat >= 6 ? .4f : 1f));
                int kind = r.NextDouble() < .25 ? 1 : r.NextDouble() < .35 ? 2 : 0;
                if (kind == 1) { qty = (int)(qty * 1.5f); price *= .88f; }
                string client = kind == 1 ? new[] { "Ministry of Education", "National Health Service", "City Transit Authority" }[r.Next(3)] : kind == 2 ? new[] { "MegaMart Retail", "Voltage Outlet", "ShopHub" }[r.Next(3)] : K.CompNames[r.Next(K.CompNames.Length)] + " OEM";
                if (kind == 2) mp *= .8f;
                S.deals.Add(new Deal { id = S.nextId++, kind = kind, client = client, cat = cat, qty = qty, minPerf = Mathf.Round(mp), price = Mathf.Round(price), advance = kind == 2 ? Mathf.Round(.25f * qty * price) : 0, penalty = Mathf.Round(qty * price * (kind == 1 ? .18f : .12f)), dueMonth = Month + 3 });
            }
            S.licenses.RemoveAll(l => l.kind != 2 && l.monthsLeft <= 0);
            if (S.licenses.FindAll(l => l.kind == 0).Count < 2 && r.NextDouble() < .3)
            {
                int ci = r.Next(S.comps.Count), d = r.Next(8); var c = S.comps[ci]; float myF = 0, theirF = Corp.Alive(c) ? c.lvl[d] : 0;
                for (int p = 0; p < 6; p++) myF += Research.Frontier(S, d, p);
                if (theirF * 6f > myF * .9f)
                {
                    var l = new LicenseDeal { id = S.nextId++, kind = 0, comp = ci, domain = d, monthsLeft = 3, name = c.name.Split(' ')[0] + " " + K.Dom[d] + " license", fee = Mathf.Round(40000 + 250000 * c.lvl[d]) };
                    for (int p = 0; p < 6; p++) l.fx[p] = c.lvl[d] * c.bias[p] * .85f; S.licenses.Add(l);
                }
            }
            if (S.licenses.FindAll(l => l.kind == 1).Count < 2 && r.NextDouble() < .25)
            {
                var best = new List<Technology>(); foreach (var t in S.techs) if (!t.baseline) best.Add(t);
                if (best.Count > 0)
                {
                    var t = best[r.Next(best.Count)]; int ci = r.Next(S.comps.Count); float sum = 0; foreach (var f in t.fx) sum += Mathf.Max(0, f);
                    if (Corp.Alive(S.comps[ci]) && S.comps[ci].lvl[t.domain] * 3f < sum)
                        S.licenses.Add(new LicenseDeal { id = S.nextId++, kind = 1, comp = ci, domain = t.domain, techId = t.id, monthsLeft = 3, name = t.name, royalty = Mathf.Round(6000 + 9000 * sum) });
                }
            }
        }

        public static void Recompute()
        {
            float rev = 0, prof = 0; int n = Mathf.Max(0, S.history.Count - 12);
            for (int i = n; i < S.history.Count; i++) { rev += S.history[i].revenue; prof += S.history[i].profit; }
            float inv = 0, tv = 0; foreach (var p in S.products) if (p.state == (int)PState.OnMarket) inv += p.inventory * p.st.cost;
            foreach (var t in S.techs) if (!t.baseline) foreach (var f in t.fx) tv += Mathf.Max(0, f) * 60000f;
            S.valuation = Mathf.Max(0, S.cash + inv + 1.5f * rev + 4f * Mathf.Max(0, prof) + tv + S.brand * 25000f - LoanTotal());
            int st = 0; for (int i = 0; i < K.StageVal.Length; i++) if (S.valuation >= K.StageVal[i]) st = i;
            if (st > S.stage) Say("Your company is now a " + K.Stage[st] + "!"); S.stage = Mathf.Max(S.stage, st);
        }

        // ---------------- save / load ----------------
        public static void Save() { try { File.WriteAllText(SavePath, JsonUtility.ToJson(S)); } catch (Exception e) { Debug.LogWarning("Save failed: " + e.Message); } }
        public static bool HasSave() { return File.Exists(SavePath); }
        public static bool Load()
        {
            try { var g = JsonUtility.FromJson<GameState>(File.ReadAllText(SavePath)); if (g == null || g.techs.Count == 0) return false; S = g; counter = 0; foreach (var c in S.comps) if (c.cash == 0 && c.cap == 0 && c.status == 0) Corp.InitFinance(c, 20e6f); if (!S.comps.Exists(c => c.mega)) Market.AddMega(S, Rng()); return true; }
            catch (Exception e) { Debug.LogWarning("Load failed: " + e.Message); return false; }
        }
        public static void DeleteSave() { try { if (File.Exists(SavePath)) File.Delete(SavePath); } catch { } }
    }
}
