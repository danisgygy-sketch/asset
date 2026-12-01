using System;
using System.Collections.Generic;
using UnityEngine;

namespace SF
{
    public class ResResult
    {
        public int outcome;                       // 0 breakthrough, 1 success, 2 partial, 3 failure
        public float score, know; public float[] fx = new float[6]; public bool lawsuit; public string note = "";
        public static readonly string[] Name = { "Breakthrough", "Success", "Partial result", "Failure" };
    }

    public class ResEval
    {
        public float cap, diff, fund, time, margin, reqBudget, reqMonths, costMul, speed, varMul, gainMul, knowMul, serendip;
        public string error; public List<string> notes = new List<string>();
    }

    public static class Research
    {
        static readonly int[] Conflict = { (int)P.Eff, (int)P.Perf, (int)P.Rel, (int)P.Eff, (int)P.Dens, (int)P.Perf };
        public static bool Has(int mask, Approach a) { return (mask & (1 << (int)a)) != 0; }
        public static float Gauss(System.Random r) { return Mathf.Sqrt(-2f * Mathf.Log(Mathf.Max(1e-6f, (float)r.NextDouble()))) * Mathf.Cos(6.2831853f * (float)r.NextDouble()); }

        public static float Frontier(GameState s, int dom, int p)
        {
            float m = 0; foreach (var t in s.techs) if (t.domain == dom) m = Mathf.Max(m, t.fx[p]); return m;
        }
        public static float MarketFrontier(GameState s, int dom, int p)
        {
            float m = 0; foreach (var c in s.comps) if (c.status == 0) m = Mathf.Max(m, c.lvl[dom] * c.bias[p]); return m;
        }
        public static Technology BestIn(GameState s, int dom)
        {
            Technology b = null; float bs = -99;
            foreach (var t in s.techs) if (t.domain == dom) { float v = 0; foreach (var f in t.fx) v += f; if (v > bs) { bs = v; b = t; } }
            return b;
        }
        public static float[] StartFx(GameState s, ResearchProject pr, Technology a, Technology b)
        {
            var fx = new float[6];
            if (b != null && a != null) { for (int i = 0; i < 6; i++) { fx[i] = .55f * (a.fx[i] + b.fx[i]); if (a.fx[i] > .1f && b.fx[i] > .1f) fx[i] += .15f * Mathf.Min(a.fx[i], b.fx[i]); } }
            else if (a != null) Array.Copy(a.fx, fx, 6);
            else for (int i = 0; i < 6; i++) fx[i] = .6f * Mathf.Max(0, Frontier(s, pr.domain, i));   // fresh branch builds on domain knowledge
            return fx;
        }

        public static ResEval Evaluate(GameState s, ResearchProject pr)
        {
            var e = new ResEval { costMul = 1, speed = 1, varMul = 1, gainMul = 1, knowMul = 1 };
            float capB = 0;
            if (Has(pr.approaches, Approach.Theory)) { e.costMul *= .6f; e.speed *= .75f; e.varMul *= .6f; e.gainMul *= .8f; e.knowMul *= 1.8f; capB += .1f; }
            if (Has(pr.approaches, Approach.Prototype)) { e.costMul *= 1.5f; e.speed *= 1.1f; e.gainMul *= 1.25f; if (s.labLevel < 2) e.error = "Lab prototyping needs Lab level 2+"; }
            if (Has(pr.approaches, Approach.Reverse)) { e.costMul *= .6f; e.speed *= 1.2f; e.varMul *= .6f; if (pr.reverseComp < 0 || pr.reverseComp >= s.comps.Count) e.error = "Pick a rival to reverse engineer"; else if (s.comps[pr.reverseComp].status != 0) e.error = "That company no longer exists"; }
            if (Has(pr.approaches, Approach.Academic)) { e.costMul *= 1.35f; e.speed *= .85f; e.varMul *= .9f; e.knowMul *= 1.5f; capB += .25f; }
            if (Has(pr.approaches, Approach.Refine)) { e.costMul *= .7f; e.speed *= 1.2f; e.varMul *= .5f; e.gainMul *= .85f; if (pr.baseTech < 0) e.error = "Iterative refinement needs a base technology"; }
            if (Has(pr.approaches, Approach.AiSim)) { e.costMul *= 1.2f; e.speed *= 1.35f; e.varMul *= 1.2f; e.serendip += .15f; e.knowMul *= 1.1f; capB += .3f * Mathf.Log(1f + s.knowledge[(int)Domain.Software] / 50f); if (s.knowledge[(int)Domain.Software] < 20) e.error = "AI simulation needs Software knowledge 20+"; }
            if (Has(pr.approaches, Approach.Theory) && Has(pr.approaches, Approach.Prototype)) { e.gainMul *= 1.12f; e.notes.Add("Theory-guided experiments: +12% gains"); }
            if (Has(pr.approaches, Approach.Academic) && Has(pr.approaches, Approach.Theory)) { e.knowMul *= 1.1f; }
            if (Has(pr.approaches, Approach.Reverse) && Has(pr.approaches, Approach.Prototype)) { e.varMul *= 1.3f; e.notes.Add("Reverse + prototyping clash: more variance"); }
            if (Has(pr.approaches, Approach.Reverse) && Has(pr.approaches, Approach.Refine)) e.notes.Add("Copying a rival then refining: cheap but capped by their tech");
            foreach (var pa in s.partners) if (pa.domain == pr.domain) { e.costMul *= .92f; break; }
            if (s.focus == 0) e.costMul *= .8f;

            var team = pr.team.ConvertAll(id => s.staff.Find(x => x.id == id)); team.RemoveAll(x => x == null);
            int n = team.Count; float sk = 0;
            foreach (var t in team) sk += (t.dom[pr.domain] * .7f + t.skill * .3f) / 100f;
            sk = n > 0 ? sk / n : 0;
            float know = Mathf.Log(1f + s.knowledge[pr.domain] / 50f);
            e.cap = Mathf.Sqrt(n) * sk + .6f * know + .15f * s.labLevel + capB + s.insight[pr.domain];

            float D = 0; int cnt = 0, sac = 0; float sacW = 0;
            for (int p = 0; p < 6; p++)
            {
                float w = pr.w[p];
                if (w > .001f) { D += w * (.6f + .35f * Frontier(s, pr.domain, p)); cnt++; }
                else if (w < -.001f) { sac++; sacW += -w; }
            }
            if (cnt == 0 && e.error == null) e.error = "Set at least one parameter to improve";
            D += .25f * Mathf.Max(0, cnt - 1);
            if (Has(pr.approaches, Approach.Refine)) D *= .8f;
            if (pr.comboTech >= 0) D *= .9f;
            D *= 1f - .15f * Mathf.Min(sacW, 2f);
            D = Mathf.Max(.05f, D); e.diff = D;
            e.reqBudget = 60000f * (1f + 3f * D) * e.costMul;
            e.reqMonths = (3f + 4f * D) / e.speed;
            e.fund = pr.budget / e.reqBudget; e.time = pr.months / e.reqMonths;
            float timeF = e.time < 1 ? .7f + .3f * e.time : 1f + .05f * Mathf.Min(e.time - 1f, 1f);
            float capEff = e.cap * (.6f + .4f * Mathf.Min(e.fund, 1.5f)) * timeF;
            e.margin = capEff - .8f * D * (1f + .15f * pr.risk);
            if (n == 0 && e.error == null) e.error = "Assign at least one researcher";
            if (e.fund < .6f) e.notes.Add("Underfunded: results suffer");
            if (e.time < .8f) e.notes.Add("Rushed schedule: capability penalised");
            e.serendip += .05f + (Has(pr.approaches, Approach.Theory) ? .04f : 0);
            return e;
        }

        public static ResResult Resolve(GameState s, ResearchProject pr, ResEval e, System.Random r)
        {
            var res = new ResResult();
            float luck = Gauss(r) * (.35f + .5f * pr.risk) * e.varMul;
            float score = e.margin + luck - (e.fund < .6f ? .3f : 0f);
            res.score = score;
            res.outcome = score > 1f ? 0 : score > 0f ? 1 : score > -.5f ? 2 : 3;
            float outF = new[] { 1.3f, 1f, .8f, .6f }[res.outcome];
            res.know = (6f * e.diff + 3f) * e.knowMul * outF;
            float q = Mathf.Clamp((score + .6f) / 1.2f, .3f, 1.6f); if (res.outcome == 2) q *= .5f;
            float gm = e.gainMul * (s.focus == 0 ? 1.1f : 1f) * (.85f + .5f * pr.risk);
            if (res.outcome < 3)
            {
                int top = 0; for (int p = 1; p < 6; p++) if (pr.w[p] > pr.w[top]) top = p;
                for (int p = 0; p < 6; p++)
                {
                    float w = pr.w[p];
                    if (w > .001f && (res.outcome != 2 || p == top)) res.fx[p] += .35f * w * q * gm;
                    else if (w < -.001f) res.fx[p] += -.5f * .35f * -w * gm;
                }
                for (int p = 0; p < 6; p++)
                    if (res.fx[p] > .05f && pr.w[p] > 0 && r.NextDouble() < .15f + .5f * pr.risk)
                    {
                        int c = Conflict[p]; float loss = res.fx[p] * (.3f + .4f * pr.risk);
                        res.fx[c] -= loss; res.note += "Side effect: " + K.Par[c] + " -" + loss.ToString("0.00") + ". ";
                    }
            }
            if (r.NextDouble() < e.serendip)
            {
                var cand = new List<int>(); for (int p = 0; p < 6; p++) if (pr.w[p] <= .001f) cand.Add(p);
                if (cand.Count > 0) { int p = cand[r.Next(cand.Count)]; float b = .1f + .15f * (float)r.NextDouble(); res.fx[p] += b; res.note += "Unexpected discovery: " + K.Par[p] + " +" + b.ToString("0.00") + ". "; }
            }
            if (Has(pr.approaches, Approach.Reverse) && pr.reverseComp >= 0 && r.NextDouble() < .12f) res.lawsuit = true;
            return res;
        }

        public static float[] Odds(GameState s, ResearchProject pr, ResEval e, int n = 300)
        {
            var r = new System.Random(pr.seed + 17); var o = new float[4];
            for (int i = 0; i < n; i++) o[Resolve(s, pr, e, r).outcome]++;
            for (int i = 0; i < 4; i++) o[i] /= n; return o;
        }
    }
}
