using System;
using System.Collections.Generic;
using System.Linq;
using UnityEngine;

namespace SF
{
    // Money from outside and risk from outside: funding rounds (equity you give away, growth you owe), framework contracts that
    // buy a steady volume every month, and a supply chain that can be disrupted unless you pay to have two sources.
    public static class Capital
    {
        public static readonly string[] RoundName = { "Seed", "Series A", "Series B", "IPO" };
        static readonly float[] Pct = { .12f, .15f, .15f, .25f }, Floor = { 4e5f, 3e6f, 1.5e7f, 8e7f }, Growth = { .15f, .2f, .25f, .1f };
        static readonly string[] Clients = { "Northwind Devices", "Helio Mobile", "Orbit Systems", "Kestrel Retail", "Blue Harbor OEM", "Maple Computing" };
        static readonly string[] Parts = { "a fire at the main supplier", "a port strike", "an export ban on rare materials", "a flood at the chip packaging plant" };

        public static bool RoundOpen(GameState s) { return s.round < 4 && s.stage >= s.round; }   // seed any time, A at stage 1, B at 2, IPO at 3
        public static float Proceeds(GameState s) { return s.round < 4 ? Mathf.Max(s.valuation * Pct[s.round] * .9f, Floor[s.round]) : 0f; }
        public static string Raise(GameState s)
        {
            if (s.round >= 4) return "Every round is done"; if (!RoundOpen(s)) return "Investors want a bigger company first (stage " + s.round + ")";
            float cash = Proceeds(s), pct = Pct[s.round]; s.cash += cash; s.owner = Mathf.Max(.05f, s.owner - pct); Game.Say(RoundName[s.round] + ": raised " + Game.Money(cash) + " for " + Mathf.Round(pct * 100) + "% of the company");
            s.round++; s.missYears = 0; s.growthBase = Game.YearRevenue(s); if (s.round == 4) Game.Celebrate("IPO", s.company + " goes public"); else Game.Celebrate(RoundName[s.round - 1].ToUpper(), "Raised " + Game.Money(cash));
            Net.Shock(s, -1, .2f); Game.Notify(); return null;
        }
        public static float BuybackCost(GameState s) { return s.valuation * .05f * 1.15f; }
        public static string Buyback(GameState s)
        {
            if (s.owner >= .99f) return "You already own everything"; float c = BuybackCost(s); if (s.cash < c) return "Not enough cash (" + Game.Money(c) + ")";
            s.cash -= c; s.owner = Mathf.Min(1f, s.owner + .05f); Game.Say("Bought back 5% of the company for " + Game.Money(c)); Game.Notify(); return null;
        }
        // every December the investors check the year's growth against the promise made at the last round
        public static void Year(GameState s)
        {
            if (s.round == 0 || s.mode != 0) return; float now = Game.YearRevenue(s), target = Growth[Mathf.Clamp(s.round - 1, 0, 3)];
            if (s.growthBase > 1f && now < s.growthBase * (1f + target)) { s.missYears++; s.rep = Mathf.Max(0, s.rep - 4); Net.Shock(s, -1, -.3f); Game.Say("Investors are unhappy: growth was below " + Mathf.Round(target * 100) + "% (" + s.missYears + " year(s) in a row)"); }
            else { s.missYears = 0; if (s.growthBase > 1f) Game.Say("Investors are pleased with this year's growth"); }
            s.growthBase = now;
            if (s.missYears >= 2 && s.owner < .5f) { s.gameOver = true; Game.Say("The board replaced you. Investors own the majority and lost patience."); }
        }

        // ---- framework contracts: a fixed volume every month for twelve months (Deal kind 4) ----
        public static void Offer(GameState s, System.Random r)
        {
            if (s.stage < 1 || s.rep < 50 || s.deals.Any(d => d.kind == 4) || r.NextDouble() > .22) return;
            var live = s.products.Where(p => p.state == (int)PState.OnMarket && p.cat != (int)Cat.OS && p.lastSold > 20).ToList(); if (live.Count == 0) return; var p0 = live[r.Next(live.Count)];
            int qty = Mathf.Max(20, Mathf.RoundToInt(p0.lastSold * .35f)); float price = Mathf.Round(p0.price * .92f);
            s.deals.Add(new Deal { id = s.nextId++, kind = 4, client = Clients[r.Next(Clients.Length)], cat = p0.cat, qty = qty, minPerf = Mathf.Round(p0.st.perf * .8f), price = price, penalty = Mathf.Round(qty * price * 1.5f), dueMonth = Game.Month + 3 });
        }
        // deliver from stock before the open market sees it; returns revenue and the shortage penalty
        public static void Contracts(GameState s, out float revenue, out float penalty)
        {
            revenue = penalty = 0;
            foreach (var d in s.deals.Where(x => x.kind == 4 && x.active).ToList())
            {
                var p = s.products.Where(x => x.cat == d.cat && x.state == (int)PState.OnMarket && x.st.perf >= d.minPerf).OrderByDescending(x => x.inventory).FirstOrDefault();
                float n = p == null ? 0 : Mathf.Min(d.qty, Mathf.Floor(p.inventory)); if (p != null) p.inventory -= n; d.delivered += (int)n; revenue += n * d.price;
                if (n < d.qty) { penalty += (d.qty - n) * d.price * .5f; s.rep = Mathf.Max(0, s.rep - 1); }
            }
        }

        // ---- supply chain ----
        public static float CostMul(GameState s) { return (s.sourcing == 1 ? 1.06f : 1f) * (1f + (s.disruptLeft > 0 ? s.disruptSev * (s.sourcing == 1 ? .3f : 1f) : 0f)); }
        public static void Supply(GameState s, System.Random r)
        {
            if (s.disruptLeft > 0) { if (--s.disruptLeft == 0) Game.Say("Supply has recovered"); return; }
            if (s.stage >= 1 && r.NextDouble() < .05) { s.disruptLeft = 2 + r.Next(4); s.disruptSev = .25f + (float)r.NextDouble() * .35f; s.disruptName = Parts[r.Next(Parts.Length)]; Game.Say("Supply shock: " + s.disruptName + ". Parts cost +" + Mathf.Round(s.disruptSev * (s.sourcing == 1 ? .3f : 1f) * 100) + "% for " + s.disruptLeft + " months"); Pulse.News("Chip makers hit by " + s.disruptName); }
        }
    }
}
