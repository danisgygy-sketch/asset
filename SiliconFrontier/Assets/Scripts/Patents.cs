using System;
using System.Collections.Generic;
using System.Linq;
using UnityEngine;

namespace SF
{
    [Serializable] public class Patent { public int techId, month; public float strength; }

    // Intellectual property: file a patent on a technology you invented, collect royalties from every living rival,
    // and have a portfolio to fight (or counter-sue) when someone claims you infringe.
    public static class Patents
    {
        public static bool Filed(GameState s, int techId) { return s.patents.Exists(p => p.techId == techId); }
        public static float Strength(Technology t) { float f = 0; foreach (float x in t.fx) f += Mathf.Max(0, x); return f * (1f + .08f * Mathf.Min(10, t.uses)); }
        public static float Cost(GameState s, Technology t) { return (60000f + 40000f * Strength(t)) * (1f + .5f * s.stage); }
        public static List<Technology> Candidates(GameState s) { return s.techs.Where(t => !t.baseline && !Filed(s, t.id)).OrderByDescending(Strength).ToList(); }
        public static float Defence(GameState s) { return Mathf.Min(.3f, .06f * s.patents.Count); }   // lowers the chance of being sued
        public static float WinChance(GameState s, float basis) { return Mathf.Clamp(basis + .08f * s.patents.Count, .1f, .85f); }

        public static string File(GameState s, int techId)
        {
            var t = s.techs.Find(x => x.id == techId); if (t == null || t.baseline) return "Only technologies you invented can be patented"; if (Filed(s, techId)) return "Already patented";
            float c = Cost(s, t); if (s.cash < c) return "Not enough cash (" + Game.Money(c) + ")";
            s.cash -= c; s.patents.Add(new Patent { techId = techId, month = Game.Month, strength = Strength(t) }); Game.Say("Patent filed: " + t.name + " (" + Game.Money(c) + ")"); Pulse.News(s.company + " files a patent on " + t.name); Game.Notify(); return null;
        }
        // royalties from rivals who must license around the patent, plus a small monthly chance to be sued
        public static float Month(GameState s, System.Random r)
        {
            float rivals = s.comps.Count(Corp.Alive), inc = 0; foreach (var p in s.patents) inc += Mathf.Min(4f, p.strength) * 1500f * rivals;
            float last = s.history.Count > 0 ? s.history[s.history.Count - 1].revenue : 0f; inc = Mathf.Min(inc, .15f * last + 20000f);   // royalties never outgrow the business
            if (s.pendingEvent < 0 && s.stage >= 1 && s.products.Exists(p => p.state == (int)PState.OnMarket) && r.NextDouble() < .012 * (1f - Defence(s))) s.pendingEvent = Events.Lawsuit;
            return inc;
        }
    }
}
