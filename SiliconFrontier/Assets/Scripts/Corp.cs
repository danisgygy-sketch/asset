using System;
using System.Linq;
using UnityEngine;

namespace SF
{
    // Rival companies as real corporations: P&L, debt, capacity, R&D funded from revenue, adaptive pricing,
    // personality-driven product bets (some are mistakes), partnerships, M&A, talent moves, bankruptcy, new entrants.
    // Deterministic given the game seed; no bailouts: a company that cannot pay its bills dies.
    public static class Corp
    {
        static void Say(string m) { Game.Say(m); Pulse.News(m); }
        //                          Cost Leader  Premium  Aggr.Innov  Res.Pioneer  Fast Follower
        static readonly float[] Rd = { .05f, .09f, .15f, .20f, .03f }, Mk = { .04f, .12f, .08f, .03f, .05f }, Risk = { .10f, .12f, .30f, .22f, .08f }, Markup = { 1.15f, 1.5f, 1.3f, 1.25f, 1.18f };
        static float Opex(Competitor c) { return 150000f + 80000f * c.products.Count + 1.2f * c.cap; }
        public static bool Alive(Competitor c) { return c.status == 0; }
        public static int AliveCount(GameState s) { return s.comps.Count(Alive); }

        public static void InitFinance(Competitor c, float cash) { c.cash = cash; c.debt = 0; c.rdMul = 1; c.cap = 0; c.status = 0; c.partner = -1; }

        // personality-specific long-term objective, evaluated live: (text, progress 0..1)
        public static string Objective(GameState s, Competitor c, out float prog)
        {
            var live = s.comps.Where(Alive).ToList(); prog = 0;
            switch (c.arch)
            {
                case 0: prog = c.rev / Mathf.Max(1, live.Max(x => x.rev)); return "Become the largest company by revenue";
                case 1: { float a = c.products.Count == 0 ? 0 : c.products.Average(p => p.st.cost > 0 ? p.price / p.st.cost : 0); prog = Mathf.Clamp01((a - 1.1f) / .6f); return "Sustain 60% gross margins on every flagship"; }
                case 2: { int n = 0; for (int d = 0; d < 8; d++) if (live.All(x => x.lvl[d] <= c.lvl[d] + .001f)) n++; prog = n / 4f; return "Lead the industry in 4 technology fields"; }
                case 3: if (c.mega) { int lead = 0; for (int cat = 0; cat < 9; cat++) if (c.products.Any(p => p.cat == cat) && s.comps.Where(Alive).All(x => x == c || x.products.Where(p => p.cat == cat).Sum(p => p.lastSold) <= c.products.Where(p => p.cat == cat).Sum(p => p.lastSold))) lead++; prog = lead / 9f; return "Lead the market in every sector"; } prog = Mathf.Clamp01(c.lvl.Sum() / 20f); return "Reach total technology level 20";
                default: { float b = 0, m = 0; for (int d = 0; d < 8; d++) { b += live.Max(x => x.lvl[d]); m += c.lvl[d]; } prog = b > 0 ? m / b : 0; return "Match the technology leaders"; }
            }
        }

        public static void Month(GameState s, System.Random r)
        {
            float playerRev = s.history.Count > 0 ? s.history[s.history.Count - 1].revenue : 0, tot = playerRev;
            foreach (var c in s.comps) if (Alive(c)) foreach (var p in c.products) tot += p.lastSold * p.price;
            foreach (var c in s.comps.ToList())
            {
                if (!Alive(c)) continue; int a = Mathf.Clamp(c.arch, 0, 4); float rev = 0, cogs = 0, need = 0;
                foreach (var p in c.products) { rev += p.lastSold * p.price; cogs += p.lastSold * p.st.cost; need += p.lastSold * Defs.C[p.cat].capCost; }
                float lic = 0; if (a == 3) for (int d = 0; d < 8; d++) { float avg = s.comps.Where(Alive).Average(x => x.lvl[d]); lic += Mathf.Max(0, c.lvl[d] - avg); } lic *= 1.5e6f;   // research pioneers license their lead to others
                if (c.cap <= 0) c.cap = need * 1.3f + 1000f; float util = need > 0 ? Mathf.Min(1f, c.cap / need) : 1f; rev = rev * util + lic; cogs *= util;   // capacity shortfall = lost sales
                float fee = 0, ads = 0;   // the multinational earns ads income and a platform fee; everyone else pays the fee on phones and laptops
                if (c.mega) { ads = Mega.Ads(s, c); rev += ads; cogs += ads * .3f; }
                else { float pl = 0; foreach (var p in c.products) if (p.cat == 6 || p.cat == 7) pl += p.lastSold * p.price * util; if (c.osLicense) { fee = pl * .03f; Mega.PayPlayer(s, fee); } else { fee = Mega.Fee(s, pl, c.products.Any(p => p.cat == 8 && p.lastSold > 0)); Mega.Receive(s, fee); } }
                float rd = Rd[a] * c.rdMul * Mathf.Max(rev, 600000f), mk = Mk[a] * c.ai.mkMul * rev, opex = Opex(c) + .06f * rev, interest = c.debt * .01f;
                float profit = rev - cogs - opex - rd - mk - interest - fee; c.cash += profit; c.rev = rev; c.profit = profit; c.rdSpend = rd; c.share = tot > 0 ? (rev - ads) / tot : 0; if (c.mega) Mega.Regulate(s, c, rev * 12f);
                // R&D: funded research moves technology; Fast Followers close the gap to the leaders (rivals and the player) instead
                float k = .018f * rd / (rd + 250000f) * (a == 3 ? 1.5f : a == 4 ? .3f : 1f) * (1f - .5f * Mathf.Min(1f, Ai.ShareOf(s, c))) * (c.mega ? .55f : 1f);   // AI programmes crowd out other R&D
                for (int i = 0; i < 2; i++) { int d = PickDomain(c, a, r); c.lvl[d] += k * (.5f + (float)r.NextDouble()) / (1f + .12f * c.lvl[d]); }
                if (a == 4) for (int d = 0; d < 8; d++) { float best = Mathf.Max(Research.Frontier(s, d, (int)P.Perf), s.comps.Where(x => Alive(x) && x != c).Select(x => x.lvl[d]).DefaultIfEmpty(0).Max()); if (best > c.lvl[d]) c.lvl[d] += .03f * (best * .95f - c.lvl[d]); }
                if (c.partner >= 0) { var o = s.comps.Find(x => x.id == c.partner); if (o != null && Alive(o)) for (int d = 0; d < 8; d++) c.lvl[d] += .02f * (o.lvl[d] - c.lvl[d]); else c.partner = -1; }
                // reach follows marketing and results
                c.reach = Mathf.Clamp(c.reach + (profit > 0 ? .0002f + Mk[a] * .004f : -.0008f), .01f, .2f);
                // pricing: react to own sales and to the player's price war
                foreach (var p in c.products)
                {
                    p.price *= 1f + (c.ai.priceMul - 1f) * .08f;   // the CEO's pricing stance (rules or Gemini); the clamps below still apply
                    float floor = p.st.cost * 1.10f; if (p.prevSold > 0) { if (p.lastSold < p.prevSold * .85f) p.price *= .97f; else if (p.lastSold > p.prevSold * 1.1f && util > .9f) p.price *= 1.015f; }
                    var mine = s.products.Find(x => x.cat == p.cat && x.state == (int)PState.OnMarket && x.lastSold > p.lastSold * 1.3f && x.price < p.price); if (mine != null && (a == 0 || a == 2)) p.price *= .96f;
                    if (profit < 0 && c.loss >= 2) p.price *= 1.03f; float fair = Calc.PriceRef(p.cat, 1) * Mathf.Pow(p.st.perf / Calc.PerfRef(1, Calc.Yrs(s)), .8f); p.price = Mathf.Round(Mathf.Clamp(p.price, floor, Mathf.Max(floor * 1.2f, fair * 1.5f))); p.prevSold = p.lastSold;
                }
                // strategy adaptation: cut R&D when bleeding, expand when capacity-bound and cash rich
                if (profit < -.02f * rev) { c.loss++; if (c.loss >= 3) c.rdMul = Mathf.Max(.4f, c.rdMul * .85f); if (c.loss >= 4 && c.products.Count > 3) { var w = c.products.OrderBy(x => x.lastSold * x.price).First(); c.products.Remove(w); c.loss = 2; Say(c.name + " restructured and discontinued " + w.name + "."); } } else { c.loss = 0; c.rdMul = Mathf.Min(1.2f, c.rdMul * 1.02f); }
                if (need > c.cap * .85f && c.cash > 6 * Opex(c)) { float add = c.cap * .12f; c.cash -= add * 25f; c.cap += add; }
                // new products: refresh stale lines if affordable; the risky personalities sometimes misjudge the market
                foreach (int cat in Market.CoveredBy(c))
                {
                    var cur = c.products.Find(x => x.cat == cat); int life = new[] { 24, 16, 14, 20, 22 }[a];
                    if (cur != null && Game.Month - cur.launchMonth >= life - 4) Net.Leak(s, c, cur, r);
                    if (cur != null && Game.Month - cur.launchMonth <= life + r.Next(-3, 4)) continue; float dev = Defs.C[cat].devCost * .35f; if (c.cash < dev * 2) continue;
                    c.cash -= dev; bool flop = r.NextDouble() < Risk[a]; var np = Market.Design(s, c, cat, r, flop ? (r.NextDouble() < .5 ? -.28f : .28f) : 0f, flop ? .14f : .03f); c.products.Remove(cur); c.products.Add(np);
                    if (flop && Game.Month > 3) { Say(c.name + " launched " + np.name + " with a questionable strategy."); Net.Shock(s, c.id, -.2f); }
                }
                // balance sheet: borrow against revenue; no bailouts, three months underwater means bankruptcy
                if (c.cash < 0) { float line = Mathf.Max(0, 2.5f * rev + 500000f - c.debt), b = Mathf.Clamp(-c.cash + 200000f, 0, line); c.cash += b; c.debt += b; }
                else if (c.debt > 0 && c.cash > 4 * Opex(c)) { float pay = Mathf.Min(c.debt, c.cash - 3 * Opex(c)); c.cash -= pay; c.debt -= pay; }
                c.neg = c.cash < 0 ? c.neg + 1 : 0; if (c.neg >= 3) Bankrupt(s, c, r);
            }
        }

        static int PickDomain(Competitor c, int a, System.Random r)
        {
            if (a == 2 && r.NextDouble() < .6) { int b = 0; for (int d = 1; d < 8; d++) if (c.lvl[d] > c.lvl[b]) b = d; return b; }      // innovators deepen their strength
            if (r.NextDouble() < .5) { int w = 0; for (int d = 1; d < 8; d++) if (c.lvl[d] < c.lvl[w]) w = d; return w; }                      // others fix weaknesses
            return r.Next(8);
        }

        static void Bankrupt(GameState s, Competitor c, System.Random r)
        {
            c.status = 1; c.endMonth = Game.Month; c.products.Clear(); c.partner = -1; float price = 2e6f + 3f * c.rev;
            var buyer = s.comps.Where(x => Alive(x) && x.cash > price * 2f).OrderByDescending(x => x.cash).FirstOrDefault();
            if (buyer != null) { Acquire(s, buyer, c, price); Say(buyer.name + " acquired the assets of bankrupt " + c.name + " for " + Game.Money(price) + "."); }
            else Say(c.name + " went bankrupt and was liquidated.");
        }

        // an acquisition ordered by a CEO (rules or Gemini): same economics as the yearly M&A, validated here
        public static string Takeover(GameState s, Competitor buyer, int targetId)
        {
            if (Mega.Blocked(s, buyer)) return "Blocked by regulators";
            if (targetId < 0 || targetId >= s.comps.Count) return "No such company"; var t = s.comps[targetId]; if (t == buyer || t.mega || !Alive(t) || !Alive(buyer)) return "Not a valid target";
            float price = 5f * Mathf.Max(t.rev, 1e6f); if (buyer.cash < price * 2f) return "Not enough cash"; Acquire(s, buyer, t, price); t.status = 2; t.endMonth = Game.Month; t.products.Clear(); Say(buyer.name + " acquired " + t.name + " for " + Game.Money(price) + "."); return null;
        }
        // an out-of-cycle product push into one sector
        public static bool Push(GameState s, Competitor c, int cat, System.Random r)
        {
            if (cat < 0 || cat > 8 || !Alive(c)) return false; float dev = Defs.C[cat].devCost * .5f; if (c.cash < dev * 3f) return false; var cur = c.products.Find(x => x.cat == cat); c.cash -= dev;
            var np = Market.Design(s, c, cat, r, .15f, .02f); np.launchMonth = Game.Month; c.products.Remove(cur); c.products.Add(np); Say(c.name + " launched " + np.name + " in a push into " + Defs.C[cat].name + "."); return true;
        }

        static void Acquire(GameState s, Competitor buyer, Competitor target, float price)
        {
            Ai.Absorb(buyer, target); buyer.cash -= price; for (int d = 0; d < 8; d++) buyer.lvl[d] = Mathf.Max(buyer.lvl[d], .85f * target.lvl[d]); buyer.reach = Mathf.Min(.5f, buyer.reach + target.reach * .35f); buyer.cap += target.cap * .3f;
        }

        // yearly industry developments
        public static void Year(GameState s, System.Random r)
        {
            var live = s.comps.Where(Alive).ToList(); string news = "";
            // partnerships form between different personalities and break up now and then
            foreach (var c in live) if (c.partner >= 0 && r.NextDouble() < .3) c.partner = -1;
            var free = live.Where(x => x.partner < 0).OrderBy(x => r.Next()).ToList(); for (int i = 0; i + 1 < free.Count; i += 2) if (free[i].arch != free[i + 1].arch && r.NextDouble() < .6) { free[i].partner = free[i + 1].id; free[i + 1].partner = free[i].id; Say(free[i].name + " and " + free[i + 1].name + " announced a technology partnership."); }
            // M&A: a cash-rich company buys a weak rival; talent poaching moves know-how
            if (live.Count > 3 && r.NextDouble() < .35)
            {
                var buyer = live.OrderByDescending(x => x.cash).First(); var target = live.Where(x => x != buyer && !x.mega && (x.profit < 0 || x.share < .02f)).OrderBy(x => x.share).FirstOrDefault(); float price = 4f * Mathf.Max(target != null ? target.rev : 0, 1e6f);
                if (target != null && !Mega.Blocked(s, buyer) && buyer.cash > price * 2f) { Acquire(s, buyer, target, price); target.status = 2; target.endMonth = Game.Month; target.products.Clear(); Say(buyer.name + " acquired " + target.name + " for " + Game.Money(price) + "."); }
            }
            live = s.comps.Where(Alive).ToList();
            if (live.Count > 1 && r.NextDouble() < .5) { var a = live.OrderByDescending(x => x.cash).First(); var b = live.Where(x => x != a).OrderBy(x => r.Next()).First(); int d = r.Next(8); a.lvl[d] += .08f; b.lvl[d] = Mathf.Max(0, b.lvl[d] - .08f); Say(a.name + " recruited senior engineers from " + b.name + "."); }
            // new entrants keep the ecosystem alive when the industry thins out
            if ((live.Count < 5 && r.NextDouble() < (live.Count <= 3 ? 1.0 : .6)) || (s.aiw.revolution && live.Count < 9 && r.NextDouble() < .5)) { var n = Market.NewEntrant(s, r); news = n.name + " entered the market."; }
            Ai.Year(s, r);
            var top = live.OrderByDescending(x => x.rev).FirstOrDefault(); int dead = s.comps.Count(x => x.status != 0);
            Say("Industry report " + (2026 + Game.Month / 12) + ": " + (top != null ? top.name + " leads" : "no leader") + ", " + live.Count + " active rivals, " + dead + " exited. " + news);
        }
    }
}
