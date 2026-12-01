using System;
using System.Collections.Generic;
using System.Text;
using UnityEngine;
using SF;

namespace SF.Tools
{
    // Headless balance/regression check: a simple bot plays 5 years and we assert core invariants.
    public static class SimCheck
    {
        public static void Run()
        {
            try { Play(); } catch (Exception e) { Debug.LogError("SIMCHECK EXCEPTION " + e); UnityEditor.EditorApplication.Exit(2); return; }
            UnityEditor.EditorApplication.Exit(0);
        }

        // Rival corporations: 10 simulated years, several seeds. Checks invariants, determinism and that the industry actually churns.
        public static void RunCorps()
        {
            try { CorpsCheck(); } catch (Exception e) { Debug.LogError("SIMCHECK EXCEPTION " + e); UnityEditor.EditorApplication.Exit(2); return; }
            UnityEditor.EditorApplication.Exit(0);
        }

        static string SimYears(int seed, int years, out int dead, out int entrants, out int alive)
        {
            Game.FixedSeed = seed; Game.NewGame("T", 0, 0, 1); var S = Game.S; S.cash = 1e12f; var sb = new StringBuilder(); int start = S.comps.Count;
            for (int d = 0; d < 360 * years; d++)
            {
                Game.AdvanceDay(); if (S.pendingEvent >= 0) Events.Choose(S, S.pendingEvent, 0);
                if (d % 30 == 0) foreach (var c in S.comps) if (c.status == 0) { if (float.IsNaN(c.cash) || float.IsInfinity(c.cash) || float.IsNaN(c.rev) || c.cap < 0) throw new Exception("bad corp state " + c.name + " cash " + c.cash); if (c.share < 0 || c.share > 1.001f) throw new Exception("bad share " + c.share); }
            }
            dead = 0; alive = 0; entrants = S.comps.Count - start;
            foreach (var c in S.comps) { if (c.status != 0) dead++; else alive++; sb.AppendLine(string.Format("  {0,-18} {1,-20} {2,-8} cash {3,9} debt {4,8} rev/mo {5,9} profit {6,9} share {7,5:0.0}% prods {8} rd x{9:0.00}", c.name, K.Arch[c.arch], c.status == 0 ? "active" : c.status == 1 ? "BANKRUPT" : "ACQUIRED", Game.Money(c.cash), Game.Money(c.debt), Game.Money(c.rev), Game.Money(c.profit), c.share * 100, c.products.Count, c.rdMul)); }
            return sb.ToString();
        }

        static void CorpsCheck()
        {
            int tdead = 0, tent = 0;
            foreach (int seed in new[] { 11, 22, 33, 44 })
            {
                int dead, ent, alive; var rep = SimYears(seed, 10, out dead, out ent, out alive); tdead += dead; tent += ent; Debug.Log("CORPS seed " + seed + ": alive " + alive + ", exited " + dead + ", entrants " + ent + "\n" + rep);
                if (alive == 0) throw new Exception("industry collapsed completely for seed " + seed);
            }
            int a, b, c; var r1 = SimYears(7, 6, out a, out b, out c); var r2 = SimYears(7, 6, out a, out b, out c); if (r1 != r2) throw new Exception("simulation is not deterministic");
            Debug.Log("CORPS summary: exited " + tdead + ", entrants " + tent); if (tdead + tent == 0) throw new Exception("no corporate churn at all in 40 simulated years");
            Debug.Log("SIMCHECK CORPS PASSED"); Game.FixedSeed = 0;
        }

        static void Play()
        {
            Game.NewGame("Test Corp", 0, 0, 1); var S = Game.S;
            var sb = new StringBuilder(); int nres = 0;
            for (int day = 0; day < 360 * 5; day++)
            {
                Game.AdvanceDay();
                if (S.pendingEvent >= 0) Events.Choose(S, S.pendingEvent, 0);
                if (S.day % 30 != 1) continue;
                Bot(S, ref nres);
                int m = S.day / 30;
                if (m % 6 == 0 && S.history.Count > 0 || S.gameOver && m % 6 == 0)
                {
                    var h = S.history[S.history.Count - 1];
                    sb.AppendLine(string.Format("m{0,2} cash {1,10} rev {2,10} profit {3,10} brand {4,4:0.0} rep {5,3:0} val {6,10} techs {7} prods {8} stage {9} over {10}",
                        m, Game.Money(S.cash), Game.Money(h.revenue), Game.Money(h.profit), S.brand, S.rep, Game.Money(S.valuation), S.techs.Count, S.products.FindAll(p => p.state == 3).Count, S.stage, S.gameOver));
                }
            }
            Debug.Log("SIMCHECK\n" + sb + "day " + S.day + " over " + S.gameOver + "\n" + string.Join("\n", S.log.GetRange(0, Mathf.Min(25, S.log.Count))));
            foreach (var l in S.researchLog) Debug.Log("RES " + l.name + " -> " + l.outcome + " " + l.score.ToString("0.00") + " " + l.note);
            foreach (var t in S.techs) if (!t.baseline) Debug.Log("TECH " + t.name + " d" + t.domain + " fx " + string.Join(",", Array.ConvertAll(t.fx, f => f.ToString("0.00"))));
            foreach (var p in S.products) Debug.Log("PROD " + p.name + " state " + p.state + " perf " + p.st.perf.ToString("0") + " feat " + p.st.feat.ToString("0") + " eff " + p.st.eff.ToString("0") + " rel " + Calc.Rel(p).ToString("0") + " cost " + p.st.cost.ToString("0") + " price " + p.price + " sold/mo " + p.lastSold.ToString("0") + " total " + p.totalSold.ToString("0") + " inv " + p.inventory.ToString("0") + " | " + p.st.info);
            foreach (var c in S.comps) Debug.Log("COMP " + c.name + " reach " + c.reach.ToString("0.00") + " lvl " + string.Join(",", Array.ConvertAll(c.lvl, f => f.ToString("0.0"))));
            // invariants
            if (float.IsNaN(S.cash) || float.IsInfinity(S.cash)) throw new Exception("cash is NaN/Inf");
            foreach (var p in S.products) if (float.IsNaN(p.st.perf) || float.IsNaN(p.st.cost) || p.st.cost <= 0) throw new Exception("bad stats " + p.name);
            if (S.techs.FindAll(t => !t.baseline).Count == 0) throw new Exception("research produced no technology");
            if (S.feed.Count == 0 || float.IsNaN(S.sentiment) || Mathf.Abs(S.sentiment) > 1.001f) throw new Exception("TECHPULSE feed/sentiment invalid");
            Debug.Log("PULSE " + S.feed.Count + " posts, sentiment " + S.sentiment.ToString("0.00") + "\n" + string.Join("\n", S.feed.GetRange(0, Mathf.Min(8, S.feed.Count)).ConvertAll(f => f.who + ": " + f.text)));
            // save/load round trip
            Game.Save(); var cash = S.cash; var n = S.products.Count; if (!Game.Load()) throw new Exception("load failed");
            if (Mathf.Abs(Game.S.cash - cash) > 1 || Game.S.products.Count != n) throw new Exception("save/load mismatch");
            Debug.Log("SIMCHECK PASSED");
        }

        static void Bot(GameState S, ref int nres)
        {
            S.marketing = 60000;
            foreach (var p in S.products.ToArray())
            {
                if (p.state == (int)PState.Testing) { Game.RunQA(p); Game.Launch(p, Mathf.Round(Mathf.Max(p.st.cost * 1.25f, Calc.PriceRef(p.cat, 1) * Mathf.Pow(p.st.perf / Calc.PerfRef(1, Calc.Yrs(S)), .8f) * .95f)), 1500, 100000); }
                if (p.state == (int)PState.OnMarket && S.day / 30 - p.launchMonth > 20) Game.Retire(p);
            }
            int[] cats = { 0, 1, 6 };
            foreach (int c in cats)
            {
                bool has = S.products.Exists(p => p.cat == c && p.state != (int)PState.Retired);
                if (!has && c != 6) { var np = Game.NewProduct(c); Game.StartDev(np); }
            }
            if (S.projects.Count < 2)
            {
                var free = S.staff.FindAll(e => e.dept == (int)Dept.RnD && e.busy < 0); if (free.Count == 0) return;
                int dom = nres % 2 == 0 ? (int)Domain.Fabrication : (int)Domain.Architecture;
                var pr = Game.NewDraft(dom); pr.team.Add(free[0].id); pr.w[0] = .6f; pr.w[1] = .4f; pr.months = 8; pr.budget = 200000;
                var best = Research.BestIn(S, dom); if (best != null && !best.baseline) { pr.baseTech = best.id; pr.approaches = 1 << (int)Approach.Refine; } else pr.approaches = 1 << (int)Approach.Theory;
                var err = Game.StartResearch(pr); if (err == null) nres++;
            }
            if (S.staff.Count < 14 && S.cash > 1.5e6f) foreach (var c in S.candidates.ToArray()) if (c.dept == (int)Dept.RnD && Game.Count(Dept.RnD) < 5) { Game.Hire(c); break; }
        }
    }
}
