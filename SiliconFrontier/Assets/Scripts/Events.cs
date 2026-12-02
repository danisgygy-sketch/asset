using System;
using System.Collections.Generic;
using UnityEngine;

namespace SF
{
    public class EventChoice { public string Label, Desc; public Action<GameState, System.Random> Do; }
    public class EventDef { public string Title, Text; public EventChoice[] Choices; }

    public static class Events
    {
        public const int Lawsuit = 1;
        static EventChoice C(string l, string d, Action<GameState, System.Random> a) { return new EventChoice { Label = l, Desc = d, Do = a }; }
        static void Mod(GameState s, string k, float v, int m) { s.mods.Add(new Modifier { key = k, value = v, monthsLeft = m }); }

        public static readonly EventDef[] All = {
            new EventDef { Title = "Chip shortage", Text = "A fab outage is squeezing the supply chain. Component costs are spiking.", Choices = new[] {
                C("Sign a long-term supply deal", "-$150k, costs stay normal", (s, r) => { s.cash -= 150000; }),
                C("Ride it out", "Chip +25% and memory +15% costs for 6 months", (s, r) => { Mod(s, "fab", 1.25f, 6); Mod(s, "mem", 1.15f, 6); }),
                C("Pass the cost on", "Raise all prices 8%, reputation -3", (s, r) => { foreach (var p in s.products) if (p.state == (int)PState.OnMarket) p.price = Mathf.Round(p.price * 1.08f); s.rep = Mathf.Max(0, s.rep - 3); }) } },
            new EventDef { Title = "Patent lawsuit", Text = "A rival claims your reverse-engineered design infringes their patents.", Choices = new[] {
                C("Settle out of court", "-$300k", (s, r) => { s.cash -= 300000; }),
                C("Counter-sue with your patents", "Needs patents: win chance rises with each one. Win +$250k and +5 reputation, lose -$700k", (s, r) => { if (s.patents.Count > 0 && r.NextDouble() < Patents.WinChance(s, .3f)) { s.cash += 250000; s.rep = Mathf.Min(100, s.rep + 5); } else { s.cash -= 700000; s.rep = Mathf.Max(0, s.rep - 5); } }),
                C("Fight in court", "50%+: win (+5 reputation); each patent adds 8%. Lose -$900k, -5 reputation", (s, r) => { if (r.NextDouble() < Patents.WinChance(s, .5f)) s.rep = Mathf.Min(100, s.rep + 5); else { s.cash -= 900000; s.rep = Mathf.Max(0, s.rep - 5); } }) } },
            new EventDef { Title = "Talent poached", Text = "A competitor is trying to hire away your best researcher.", Choices = new[] {
                C("Counteroffer", "Their salary +30% permanently", (s, r) => { var e = Best(s); if (e != null) e.salary = Mathf.Round(e.salary * 1.3f); }),
                C("Let them go", "Lose your top researcher", (s, r) => { var e = Best(s); if (e != null) { foreach (var p in s.projects) p.team.Remove(e.id); s.staff.Remove(e); } }) } },
            new EventDef { Title = "Viral review", Text = "A popular tech reviewer is raving about your latest product.", Choices = new[] {
                C("Embrace it", "Free: brand +6", (s, r) => { s.brand = Mathf.Min(100, s.brand + 6); }),
                C("Sponsor a review tour", "-$120k: brand +12, reputation +2", (s, r) => { s.cash -= 120000; s.brand = Mathf.Min(100, s.brand + 12); s.rep = Mathf.Min(100, s.rep + 2); }) } },
            new EventDef { Title = "Recession", Text = "Consumer spending is falling across the industry.", Choices = new[] {
                C("Hunker down", "Halve marketing spend, demand -15% for 8 months", (s, r) => { s.marketing *= .5f; Mod(s, "demand", .85f, 8); }),
                C("Invest through it", "-$150k: brand +3, rivals lose reach, demand -15% for 8 months", (s, r) => { s.cash -= 150000; s.brand = Mathf.Min(100, s.brand + 3); foreach (var c in s.comps) c.reach = Mathf.Max(.04f, c.reach - .01f); Mod(s, "demand", .85f, 8); }) } },
            new EventDef { Title = "Government R&D grant", Text = "A green-tech program offers funding if you publish part of your findings.", Choices = new[] {
                C("Accept the grant", "+$250k, but rivals gain a little tech", (s, r) => { s.cash += 250000; foreach (var c in s.comps) c.lvl[r.Next(8)] += .08f; }),
                C("Decline", "Keep your secrets, reputation +1", (s, r) => { s.rep = Mathf.Min(100, s.rep + 1); }) } },
            new EventDef { Title = "Factory fire", Text = "A fire damaged part of your production line.", Choices = new[] {
                C("Rebuild fast", "-$350k, no capacity lost", (s, r) => { s.cash -= 350000; }),
                C("Rebuild slowly", "-$120k, capacity -15% until you expand", (s, r) => { s.cash -= 120000; s.capacity *= .85f; }) } },
            new EventDef { Title = "Startup for sale", Text = "A small research startup is looking for a buyer.", Choices = new[] {
                C("Acquire it", "-$1.2M: +40 knowledge in a random field and 2 researchers", (s, r) => { if (s.cash < 1200000) { Game.Say("Not enough cash to acquire the startup"); return; } s.cash -= 1200000; s.knowledge[r.Next(8)] += 40; s.staff.Add(Game.MakeEmp(r, Dept.RnD, 12)); s.staff.Add(Game.MakeEmp(r, Dept.RnD, 12)); }),
                C("Pass", "Nothing happens", (s, r) => { }) } },
            new EventDef { Title = "Investor interest", Text = "A venture fund wants to back you.", Choices = new[] {
                C("Take $2M", "+$2M now, investors take 10% of profits forever", (s, r) => { s.cash += 2000000; s.investorShare = Mathf.Min(.3f, s.investorShare + .1f); }),
                C("Decline", "Stay independent", (s, r) => { }) } },
            new EventDef { Title = "Demand boom", Text = "Demand for {cat} is surging.", Choices = new[] {
                C("Push marketing", "-$100k: brand +4, demand +30% for 6 months", (s, r) => { s.cash -= 100000; s.brand = Mathf.Min(100, s.brand + 4); Mod(s, "demand" + s.eventArg, 1.3f, 6); }),
                C("Ride the wave", "Demand +30% for 6 months", (s, r) => { Mod(s, "demand" + s.eventArg, 1.3f, 6); }) } },
            new EventDef { Title = "Data breach", Text = "Hackers leaked data from your support systems.", Choices = new[] {
                C("Pay for a full audit", "-$200k, reputation -2", (s, r) => { s.cash -= 200000; s.rep = Mathf.Max(0, s.rep - 2); }),
                C("Cover it up", "Free now, but 50% it leaks: reputation -15", (s, r) => { if (r.NextDouble() < .5) s.rep = Mathf.Max(0, s.rep - 15); }) } },
            new EventDef { Title = "Tech expo", Text = "The biggest hardware expo of the year is open for booth bookings.", Choices = new[] {
                C("Rent a showcase booth", "-$250k: hype +0.25 on your live products, brand +6", (s, r) => { s.cash -= 250000; s.brand = Mathf.Min(100, s.brand + 6); foreach (var p in s.products) if (p.state == (int)PState.OnMarket) p.hype += .25f; }),
                C("Skip it", "Rivals soak up the attention: brand -1", (s, r) => { s.brand = Mathf.Max(0, s.brand - 1); }) } },
            new EventDef { Title = "AI boom", Text = "AI labs are buying every accelerator and memory module they can find.", Choices = new[] {
                C("Chase the AI market", "-$150k: GPU & RAM demand +35% for 6 months, brand +2", (s, r) => { s.cash -= 150000; s.brand = Mathf.Min(100, s.brand + 2); Mod(s, "demand1", 1.35f, 6); Mod(s, "demand2", 1.35f, 6); }),
                C("Stay the course", "GPU & RAM demand +35% for 6 months, memory cost +10%", (s, r) => { Mod(s, "demand1", 1.35f, 6); Mod(s, "demand2", 1.35f, 6); Mod(s, "mem", 1.1f, 6); }) } },
            new EventDef { Title = "Export controls", Text = "New trade rules restrict advanced fabrication equipment.", Choices = new[] {
                C("Lobby for an exemption", "-$180k: chip costs +10% for 6 months", (s, r) => { s.cash -= 180000; Mod(s, "fab", 1.1f, 6); }),
                C("Absorb it", "Chip costs +20% for 9 months", (s, r) => { Mod(s, "fab", 1.2f, 9); }) } },
            new EventDef { Title = "Open standard", Text = "Major vendors are backing a new open interconnect standard.", Choices = new[] {
                C("Join the consortium", "-$100k: reputation +3, memory & chip costs -10% for 12 months", (s, r) => { s.cash -= 100000; s.rep = Mathf.Min(100, s.rep + 3); Mod(s, "mem", .9f, 12); Mod(s, "fab", .9f, 12); }),
                C("Ignore it", "Industry-wide savings still trickle in: memory cost -5% for 12 months", (s, r) => { Mod(s, "mem", .95f, 12); }) } },
            new EventDef { Title = "Memory glut", Text = "Memory makers overproduced and prices are collapsing.", Choices = new[] {
                C("Lock in long contracts", "-$100k: memory cost -20% for 12 months", (s, r) => { s.cash -= 100000; Mod(s, "mem", .8f, 12); }),
                C("Buy on the spot market", "Memory cost -15% for 6 months", (s, r) => { Mod(s, "mem", .85f, 6); }) } },
        };

        static Employee Best(GameState s) { Employee b = null; foreach (var e in s.staff) if (e.dept == (int)Dept.RnD && (b == null || e.skill > b.skill)) b = e; return b; }

        public static int Pick(GameState s, System.Random r)
        {
            for (int tries = 0; tries < 20; tries++)
            {
                int i = r.Next(All.Length);
                if (i == Lawsuit || s.eventCooldown.Contains(i)) continue;
                if (i == 12 && !s.products.Exists(p => p.state == (int)PState.OnMarket)) continue; if (i == 2 && Best(s) == null) continue; if (i == 7 && s.stage < 1) continue;
                s.eventCooldown.Add(i); if (s.eventCooldown.Count > 6) s.eventCooldown.RemoveAt(0);
                if (i == 9) s.eventArg = r.Next(9);
                return i;
            }
            return -1;
        }

        public static string TextFor(GameState s, int i) { return All[i].Text.Replace("{cat}", Defs.C[Mathf.Clamp(s.eventArg, 0, 8)].name); }

        public static void Choose(GameState s, int idx, int choice)
        {
            All[idx].Choices[choice].Do(s, Game.Rng()); s.pendingEvent = -1; Pulse.News(All[idx].Title + ": " + All[idx].Choices[choice].Label + "."); Game.Recompute(); Game.Notify();
        }
    }
}
