using System;
using System.Linq;
using UnityEngine;

namespace SF
{
    // Career mode: eight milestones that read from the real simulation. The last one is the win: build a Global Tech Empire that no longer
    // depends on Gulugulu. Sandbox mode has no goals and no bankruptcy.
    public static class Goals
    {
        public static readonly string[] Name = { "Ship your first product", "Become a Rising Company", "Invent three technologies", "Launch your own operating system", "Release a generative AI model", "Be the pioneer of the AI revolution", "Reach 50% independence from Gulugulu", "Global Tech Empire, free of Gulugulu" };
        public static readonly string[] Hint = {
            "Design a product in Products, build it and launch it.", "Grow your valuation: sell, license and invest.", "Use Research to create technologies that are yours, not a list's.", "Make an OS product, put it in your phones and laptops and reach 100,000 users.",
            "Train and release a model in Market > AI Lab.", "Be the first company whose public AI reaches mass adoption.", "Build a multiplatform ecosystem: OS, developers, AI services and OS licensees (Company > Ecosystem).", "Reach the top company stage with at least half your platform independent." };
        public static bool[] Status(GameState s)
        {
            float ind = Mega.Independence(s); bool os = s.osBase[0] >= 1e5f && s.products.Any(p => p.cat == (int)Cat.OS && p.state == (int)PState.OnMarket);
            return new[] { s.products.Any(p => p.state == (int)PState.OnMarket), s.stage >= 2, s.techs.Count(t => !t.baseline) >= 3, os, Ai.Lines(s, -1).Any(l => Ai.Get(s, l).stage == 3), s.aiw.pioneer == -1, ind >= .5f, s.stage >= 4 && ind >= .5f && s.cash > 0 };
        }
        public static int Next(GameState s) { var st = Status(s); for (int i = 0; i < st.Length; i++) if (!st[i]) return i; return -1; }
        public static void Check(GameState s)
        {
            var st = Status(s); for (int i = 0; i < st.Length - 1; i++) if (st[i] && (s.goalMask & (1 << i)) == 0) { s.goalMask |= 1 << i; if (Game.Month > 0) Game.Celebrate("GOAL REACHED", Name[i]); }
            if (s.mode != 0 || s.won || !st[7]) return; s.won = true; Game.Say("You built a Global Tech Empire that stands on its own platform. You win."); Pulse.News(s.company + " is now a Global Tech Empire with an ecosystem independent of Gulugulu.");
            if (Game.Victory != null) Game.Victory();
        }
    }
}
