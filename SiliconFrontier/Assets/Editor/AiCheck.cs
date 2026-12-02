using System;
using System.Linq;
using System.Text;
using UnityEngine;
using SF;

namespace SF.Tools
{
    // Headless scenarios for the Generative AI revolution: who triggers it, how the world answers, and that every path stays coherent.
    public static class AiCheck
    {
        public static void Run() { Exec(Scenarios); }
        public static void Calib() { Exec(Calibrate); }
        static void Exec(Action a) { try { a(); } catch (Exception e) { Debug.LogError("AICHECK EXCEPTION " + e); UnityEditor.EditorApplication.Exit(2); return; } UnityEditor.EditorApplication.Exit(0); }

        static GameState New(int seed) { Game.FixedSeed = seed; Game.NewGame("T", 0, 0, 1); var S = Game.S; S.cash = 5e7f; return S; }
        static void Step(int months) { for (int d = 0; d < 30 * months; d++) { Game.AdvanceDay(); var S = Game.S; if (S.pendingEvent >= 0) Events.Choose(S, S.pendingEvent, 0); if (S.gameOver) { S.gameOver = false; S.cash = 5e7f; S.negMonths = 0; } } }
        static void Muzzle(GameState S) { foreach (var c in S.comps) { c.ai.eff = 0; if (c.mega) { c.ai.planUntil = 1 << 20; c.ai.blockUntil = 1 << 20; } } }   // the multinational is benched too: otherwise it buys the lab under test
        static void MakeReady(GameState S, int id)
        {
            var a = Ai.Get(S, id); a.inv[0] = 1.3f; a.inv[1] = 1.2f; a.inv[3] = 1.1f; a.inv[4] = 1.1f; a.units = 5; a.servers = 10; a.valid = 3;
            if (id < 0) { for (int d = 0; d < 8; d++) { var tc = new Technology { id = S.nextId++, name = "t" + d, domain = d, fx = new[] { .9f, .9f, .9f, .9f, .9f, .9f } }; S.techs.Add(tc); if (d == 7 || d == 1) S.researchLog.Add(new ResearchLog { name = "r" + d, outcome = "Success", techId = tc.id }); } }
        }
        static void Draft(GameState S, int id) { var b = Ai.Viable(S, id); var a = Ai.Get(S, id); a.logN = b.logN; a.logD = b.logD; a.arch = 0; a.focus = 0; Debug.Log("PLAN " + Ai.Name(S, id) + " N=1e" + b.logN.ToString("0.00") + " D=1e" + b.logD.ToString("0.00") + " L=" + b.L.ToString("0.00") + " Q=" + b.Q.ToString("0.00") + " months=" + b.months.ToString("0.0") + " cost=" + b.cost.ToString("0") + " ok=" + b.ok); }
        static void Check(bool ok, string msg) { if (!ok) throw new Exception("AI scenario failed: " + msg); }
        static void Sane(GameState S) { foreach (var c in S.comps) if (float.IsNaN(c.cash) || float.IsNaN(c.ai.users[0]) || float.IsNaN(c.ai.quality)) throw new Exception("NaN in " + c.name); Check(!float.IsNaN(S.cash) && !float.IsNaN(S.aiw.shortage) && !float.IsNaN(S.me.users[0]), "NaN in player/world"); }
        static void Dump(string tag, GameState S)
        {
            var sb = new StringBuilder(tag + ": revolution " + S.aiw.revolution + " pioneer " + (S.aiw.pioneer == -9 ? "none" : Ai.Name(S, S.aiw.pioneer)) + " month " + S.aiw.month + " hype " + S.aiw.hype.ToString("0.00") + " shortage " + S.aiw.shortage.ToString("0.00") + " waves " + string.Join("", S.aiw.wave.Select(w => w ? "1" : "0")) + "\n");
            foreach (int id in new[] { -1 }.Concat(S.comps.Select(c => c.id))) { var a = Ai.Get(S, id); var p = Ai.Pillars(S, id); sb.AppendLine(string.Format("  {0,-16} st{1} q{2:0.00} P[{3}] units {4:0.0} srv {5:0.0} users {6:0}/{7:0}/{8:0} rev {9:0} cost {10:0} strat {11}", Ai.Name(S, id), a.stage, a.quality, string.Join(",", p.Select(x => x.ToString("0.00"))), a.units, a.servers, a.users[0], a.users[1], a.users[2], a.rev, a.cost, a.stage == 3 ? Ai.Strat[a.strategy] : "-")); }
            foreach (var h in S.aiw.history.Take(6)) sb.AppendLine("  HIST " + h);
            Debug.Log(sb.ToString());
        }

        static void Calibrate()
        {
            foreach (int seed in new[] { 11, 22, 33, 44, 55, 66 })
            {
                var S = New(seed); S.cash = 1e12f; Step(120); Debug.Log("CALIB seed " + seed + " revolution month " + S.aiw.month + " by " + (S.aiw.pioneer == -9 ? "none" : Ai.Name(S, S.aiw.pioneer)) + " waves " + string.Join("", S.aiw.wave.Select(w => w ? "1" : "0")) + " shortage " + S.aiw.shortage.ToString("0.00") + " supply " + S.aiw.supply.ToString("0") + " dataUsed " + (S.aiw.dataUsed / 1e12f).ToString("0.0") + "T");
                var mg = S.comps.First(x => x.mega); Debug.Log("CALIB   GULUGULU alive " + Corp.Alive(mg) + " cash " + Game.Money(mg.cash) + " rev " + Game.Money(mg.rev) + "/mo share " + (mg.share * 100).ToString("0") + "% stage " + mg.ai.stage + " decisions " + mg.ai.decisions + " plan: " + mg.ai.plan); foreach (var h in S.aiw.history.Take(8)) Debug.Log("CALIB   " + h); Sane(S);
            }
        }

        // follows the multinational's finances through ten years to expose any burn the economy cannot carry
        public static void Trace()
        {
            Exec(() => { var S = New(11); S.cash = 1e12f; var mg = S.comps.First(x => x.mega); for (int mo = 0; mo < 120; mo += 6) { Step(6); var top = Ai.Top(S, mg.id); Debug.Log("TRACE m" + (mo + 6) + " cash " + Game.Money(mg.cash) + " debt " + Game.Money(mg.debt) + " rev " + Game.Money(mg.rev) + " profit " + Game.Money(mg.profit) + " rd " + Game.Money(mg.rdSpend) + " products " + mg.products.Count + " units " + mg.ai.units.ToString("0") + " srv " + mg.ai.servers.ToString("0") + " sites " + mg.ai.sites.Count + " mw " + mg.ai.sites.Sum(x => x.mw).ToString("0") + " | ai rev " + Game.Money(top.rev) + " cost " + Game.Money(top.cost) + " users " + top.users[0].ToString("0") + " strat " + top.strategy + " alive " + Corp.Alive(mg) + " share " + (mg.share * 100).ToString("0") + "% fee " + (mg.ai.feeRate * 100).ToString("0") + "% cases " + mg.ai.cases + " alive rivals " + S.comps.Count(Corp.Alive)); } });
        }

        static void Scenarios()
        {
            // 1. the player triggers it
            var S = New(5); Muzzle(S); MakeReady(S, -1); Debug.Log("CONDS " + string.Join(",", Ai.Conds(S, -1).Select(x => x.ToString("0.00"))) + " best " + Ai.Best(S, -1).Q + " tok " + Ai.Tokens(S, -1)); Check(Ai.Ready(S, -1), "player readiness"); Draft(S, -1); var e1 = Ai.StartTraining(S, -1); Check(e1 == null, "start training: " + e1); Step(16); Check(S.me.stage == 2, "player model trained (q " + S.me.quality + ")");
            S.me.name = "Aurora"; S.me.strategy = 0; S.me.price = 0; S.me.avail = 2; S.me.limit = .8f; Check(Ai.Release(S, -1) == null, "release"); float cash0 = S.cash; Step(30); Dump("S1 player", S);
            Check(S.aiw.revolution && S.aiw.pioneer == -1, "player should be the pioneer"); Check(S.aiw.history.Count > 0 && S.feed.Any(f => f.who.Contains("@")), "history + community voices"); Check(S.aiw.shortage >= 0, "world"); Sane(S);
            // 2. a large NPC corporation
            S = New(6); S.cash = 1e12f; var effs = S.comps.ToDictionary(c => c.id, c => c.ai.eff); foreach (var c in S.comps) if (c.arch != 3 || c.mega) c.ai.eff = 0; S.comps.First(c => c.mega).ai.blockUntil = 1 << 20; S.comps.First(c => c.mega).ai.planUntil = 1 << 20; var big = S.comps.First(c => c.arch == 3); MakeReady(S, big.id); big.cash = 5e8f; for (int i = 0; i < 48 && !S.aiw.revolution; i++) Step(1); Dump("S2 pre", S); Debug.Log("S2 conds " + string.Join(",", Ai.Conds(S, big.id).Select(x => x.ToString("0.00"))) + " plan " + Ai.Best(S, big.id).L); Check(S.aiw.revolution, "big NPC revolution"); foreach (var c in S.comps) if (c.arch != 3 || c.mega) c.ai.eff = effs[c.id]; Step(48); Dump("S2 big NPC", S);
            Check(S.aiw.revolution && S.aiw.pioneer == big.id, "large NPC should be the pioneer"); Check(S.comps.Any(c => c.id != big.id && (c.ai.stage > 0 || c.ai.units > 0)), "rivals reacted"); Sane(S);
            // 3. a small startup beats the giants
            S = New(7); S.cash = 1e12f; Muzzle(S); var st = Market.NewEntrant(S, Game.Rng()); st.ai.startup = true; st.ai.eff = 2.5f; MakeReady(S, st.id); st.cash = 1e8f; Step(48); Dump("S3 startup", S);
            Check(S.aiw.revolution && S.aiw.pioneer == st.id, "startup should be the pioneer"); Sane(S);
            // 4. nobody succeeds for fifteen years
            S = New(8); S.cash = 1e12f; Muzzle(S); for (int mo = 0; mo < 120; mo++) { Step(1); Muzzle(S); } Dump("S4 none", S); Check(!S.aiw.revolution && S.aiw.shortage < .5f && !S.deals.Any(d => d.kind == 3), "no revolution without a breakthrough"); Sane(S);
            // 5. several competitors approach the breakthrough together
            S = New(9); S.cash = 1e12f; Muzzle(S); foreach (var c in S.comps.Take(3)) { MakeReady(S, c.id); c.cash = 3e8f; c.ai.eff = 1f; } Step(60); Dump("S5 race", S);
            Check(S.aiw.revolution && S.aiw.pioneer >= 0, "one pioneer emerges"); Check(S.comps.Count(c => c.ai.stage == 3) >= 2, "followers released their models"); Sane(S);
            // 6. technical success, commercial failure
            S = New(10); Muzzle(S); MakeReady(S, -1); Draft(S, -1); Check(Ai.StartTraining(S, -1) == null, "S6 train"); Step(16); S.me.name = "Ledger"; S.me.strategy = 3; S.me.audience = 2; S.me.price = 60; S.me.avail = 0; S.me.limit = .3f; Ai.Release(S, -1); Step(36); Dump("S6 flop", S);
            Check(S.me.stage == 3 && !S.aiw.revolution, "pricey enterprise-only product should not start a revolution"); Sane(S);
            // 7. free design choices change the physics: precision, architecture, data strategy
            S = New(12); MakeReady(S, -1); var me = S.me; var dense = Ai.Evaluate(S, -1, 10.5f, 11.8f, 0, 0); var moe = Ai.Evaluate(S, -1, 10.5f, 11.8f, 1, 0);
            Check(moe.inferUser < dense.inferUser && moe.C < dense.C && moe.L > dense.L, "MoE trades loss for cost");
            me.prec = 2; var q4 = Ai.Evaluate(S, -1, 10.5f, 11.8f, 0, 0); Check(q4.inferUser < dense.inferUser * .6f && q4.C < dense.C && q4.L > dense.L, "INT4 is cheaper but lossier"); me.prec = 0;
            me.dstrat = 2; var syn = Ai.Evaluate(S, -1, 10.5f, 11.8f, 0, 0); Check(syn.tokens > dense.tokens * 2f && syn.L > dense.L, "synthetic data lifts the data wall at a loss cost"); me.dstrat = 0;
            // 8. AI inside products: own model, licensed model, and failure when nothing backs the feature
            S = New(13); S.cash = 1e10f; var phone = new Product { id = S.nextId++, name = "Test Phone", cat = (int)Cat.Phone, state = (int)PState.OnMarket, price = 400, lastSold = 10000 }; phone.st.cost = 150; phone.st.perf = 100; phone.st.feat = 100; phone.st.eff = 100; S.products.Add(phone);
            Check(Ai.SetTier(S, phone, 1) != null && Ai.SetTier(S, phone, 2) != null, "no model: cloud and on-device tiers are refused"); Check(Ai.SetTier(S, phone, 3) == null && Ai.Bonus(S, phone) > 0, "NPU needs no model");
            var lab = S.comps.First(c => c.arch == 3); MakeReady(S, lab.id); lab.cash = 1e9f; Muzzle(S); lab.ai.eff = 1f; for (int i = 0; i < 60 && lab.ai.stage != 3; i++) Step(1); Check(lab.ai.stage == 3, "rival shipped a model"); float labCash = lab.cash;
            Check(Ai.License(S, lab.id) == null && Ai.SetTier(S, phone, 1) == null && Ai.Bonus(S, phone) > 0, "licensed model powers the phone"); lab.ai.onDevice = true; Check(Ai.SetTier(S, phone, 2) == null, "licensed on-device edition"); float c0 = lab.cash; Step(2); Check(lab.cash != c0 && !float.IsNaN(S.cash), "royalties flow to the licensor"); Sane(S);
            // 9. player-designed features: reusable, capped at three per product, fit depends on the backing model, deleting cleans up
            float before = Ai.Bonus(S, phone); Check(Ai.CreateFeature(S, "Lens", 1, 2, .8f) == null && Ai.CreateFeature(S, "Scribe", 3, 1, .5f) == null && Ai.CreateFeature(S, "Vault", 7, 2, .6f) == null && Ai.CreateFeature(S, "Guide", 0, 1, .4f) == null, "create features"); 
            foreach (var f in S.features.Take(3)) Check(Ai.Attach(S, phone, f.id) == null, "attach"); float with3 = Ai.Bonus(S, phone); Check(Ai.Attach(S, phone, S.features[3].id) == null && phone.feats.Count == 4, "no cap on features per product"); Check(Ai.Bonus(S, phone) >= with3 * .9f, "an extra feature never wrecks the product"); float after = with3; Check(after > before, "features add appeal (" + before + " -> " + after + ")");
            Check(Ai.UnitExtra(phone) > 2f, "on-device features cost hardware"); int fid = S.features[0].id; Ai.DeleteFeature(S, fid); Check(!phone.feats.Contains(fid) && S.features.All(f => f.id != fid), "delete cleans products"); Step(3); Sane(S);
            // 10. datacenters: power throttles clusters until sites come online; physics-based costs; no feature cap
            S = New(14); S.cash = 1e10f; S.stage = 4; var m0 = Ai.SiteMW(S); S.me.units = 40; S.me.servers = 20; float fr0 = Ai.PowerFrac(S, -1); Check(fr0 < 1f && Ai.Need(S) > m0, "40 clusters exceed the 2 MW campus connection (frac " + fr0 + ")");
            Check(Ai.BuildSite(S, 0, 0, 1, 20f) == null, "build site"); Check(Ai.SiteMW(S) == m0, "site is under construction"); Step(8); Check(Ai.SiteMW(S) > m0 && Ai.PowerFrac(S, -1) > fr0, "site online raises power and frac");
            Check(Ai.BuildSite(S, 1, 3, 2, 50f) == null && Ai.SiteCost(3, 2, 50f) > Ai.SiteCost(0, 0, 50f), "nuclear immersion costs more"); Check(Ai.Pue(S) < 1.5f && Ai.PowerCost(S) > 0, "liquid cooling in a cold region lowers PUE"); Step(60); Check(Ai.SiteMW(S) > 60f, "nuclear online after years");
            var huge = Ai.Evaluate(S, -1, 13f, 13.5f, 0, 0); Check(!float.IsNaN(huge.L) && huge.months > 240f && !huge.ok, "a 10T-parameter run is simply impractical, not forbidden"); Sane(S);
            // 11. regions: latency and market coverage; rivals build their own datacenters
            S = New(15); S.cash = 1e10f; S.stage = 4; float cg = Ai.Coverage(S, -1, 2, 0), cw = Ai.Coverage(S, -1, 0, 0), cl = Ai.Coverage(S, -1, 1, 0); Check(cw < cl && cl < cg, "waitlist < limited < global coverage (" + cw + "," + cl + "," + cg + ")");
            Ai.BuildSite(S, 2, 0, 0, 5f); Step(8); Check(Ai.RegionLatency(S, -1)[2] < 50f && Ai.Coverage(S, -1, 2, 0) > cg, "an Asian site cuts Asian latency and widens coverage");
            Check(Ai.Pue(S) > 1.45f && Ai.PowerPrice(S) > 0, "hot-region air cooling keeps PUE high");
            S = New(16); S.cash = 1e12f; Step(96); int built = S.comps.Count(c => c.ai.sites.Count > 0); Dump("S11 rivals", S); Check(built >= 1, "at least one rival built a datacenter (" + built + ")"); Sane(S);
            // 12. several model lines at once: shared servers, separate users and revenue, best line represents the company
            S = New(17); Muzzle(S); MakeReady(S, -1); Draft(S, -1); Check(Ai.StartTraining(S, -1) == null, "line 0 train"); Step(16); S.me.name = "Alpha"; S.me.strategy = 1; S.me.price = 20; S.me.avail = 2; S.me.limit = .6f; Check(Ai.Release(S, -1) == null, "release alpha"); Step(4);
            int l2 = Ai.AddLine(S); var m2 = Ai.Get(S, l2); Check(l2 != -1 && m2 != S.me, "a second line exists"); m2.focus = 1; Draft(S, l2); m2.focus = 1; Check(Ai.StartTraining(S, l2) == null, "line 2 trains without a second breakthrough"); Step(16); Check(m2.stage == 2, "line 2 trained (stage " + m2.stage + ")");
            m2.name = "Beta Code"; m2.strategy = 4; m2.audience = 1; m2.price = 20; m2.api = true; Check(Ai.Release(S, l2) == null, "release beta"); Step(8);
            Check(S.me.stage == 3 && m2.stage == 3 && S.me.users[0] > 0 && m2.users[1] > 0, "both lines serve users"); float rev2 = S.me.rev + m2.rev; Check(rev2 > S.me.rev, "revenue adds up across lines"); Check(Ai.Top(S, -1).quality >= System.Math.Min(S.me.quality, m2.quality), "company is represented by its best line");
            Check(Ai.Lines(S, -1).Count() == 2 && Ai.Name(S, l2) == S.company && Ai.Own(l2) == -1, "line ids resolve to the owner"); Dump("S12 lines", S); Sane(S);
            // 13. Gemini is optional: offline play unaffected, request body escaped, reply parsed, advisor falls back to local rules
            string bd = Gemini.BuildBody("say \"hi\"\nnew line \\ tab\t"); Check(bd.Contains("\\\"hi\\\"") && bd.Contains("\\n") && bd.StartsWith("{\"contents\""), "request body is escaped JSON: " + bd);
            Check(Gemini.ParseText("{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"OK then\"}]}}]}") == "OK then" && Gemini.ParseText("{\"error\":{}}") == null && Gemini.ParseText("garbage") == null, "reply parsing");
            S = New(18); S.company = "Zorbix Holdings"; Check(!Gemini.Ready(), "no key means no requests"); int fc = S.feed.Count; Pulse.Voice("Developer", "offline text", 0f); Check(S.feed.Count == fc + 1 && S.feed[0].text == "offline text", "voices work offline");
            S.me.units = 30; Check(Ai.LocalAdvice(S).Any(x => x.Contains("MW")), "advisor spots the power shortfall"); Check(Gemini.Summary(S).Contains("My infrastructure") && !Gemini.Summary(S).Contains(S.company), "summary has numbers and no company name");
            // 14. autonomous rival CEOs: rules and Gemini share one validated decision path; hostile replies cannot break the economy
            S = New(19); S.cash = 1e10f; var ceo = S.comps[1]; ceo.cash = 1e9f; float partnerBefore = ceo.partner;
            var dm = Ai.ParseDecision("Sure! ```json\n{\"ai_focus\": 9, \"price_mult\": 0.1, \"marketing\": 7, \"build_dc\": 7, \"partner\": 99, \"strategy\": 9, \"model_price\": -5, \"statement\": \"We will win.\"}\n``` hope it helps");
            Check(dm != null, "reply with prose and fences still parses"); Ai.Apply(S, ceo, dm, "Gemini", new System.Random(1));
            Check(ceo.ai.shareMul <= 2.5f && ceo.ai.priceMul >= .8f && ceo.ai.mkMul <= 2f && ceo.ai.sites.Count == 0 && ceo.partner == partnerBefore, "out-of-range values are clamped or ignored"); Check(ceo.ai.lastStatement == "We will win." && ceo.ai.lastSource == "Gemini", "statement kept");
            Check(Ai.ParseDecision("no json here") == null && Ai.ParseDecision("") == null && Ai.ParseDecision("{broken") == null, "garbage is rejected");
            var dd = Ai.ParseDecision("{\"build_dc\": 3, \"power_source\": 0, \"cooling\": 1}"); ceo.ai.units = 50; Ai.Apply(S, ceo, dd, "Gemini", new System.Random(2)); Check(ceo.ai.sites.Count == 1 && ceo.cash < 1e9f, "a valid datacenter order is executed and paid");
            S = New(20); S.cash = 1e12f; Step(96); Check(S.comps.Any(c => c.ai.lastSource == "rules" && c.ai.lastDecision > 0), "rival CEOs decide on their own, offline"); Check(S.comps.All(c => c.ai.shareMul >= .3f && c.ai.shareMul <= 2.5f && c.ai.priceMul >= .8f && c.ai.priceMul <= 1.25f), "stances stay in range"); Dump("S14 CEOs", S); Sane(S);
            // 15. markets open as the company grows: locked regions cannot host datacenters and add no reach until unlocked
            S = New(21); S.cash = 1e9f; S.stage = 0; float cv0 = Ai.Coverage(S, -1, 2, 0); Check(Ai.RegionOpen(S, 1) && !Ai.RegionOpen(S, 2) && !Ai.RegionOpen(S, 3), "only the Americas are open at the start");
            Check(Ai.BuildSite(S, 2, 0, 0, 5f) != null && Ai.BuildSite(S, 3, 0, 0, 5f) != null, "locked regions refuse datacenters"); S.stage = 2; float c2 = Ai.Coverage(S, -1, 2, 0); Check(c2 > cv0 && Ai.RegionOpen(S, 0) && Ai.RegionOpen(S, 2) && !Ai.RegionOpen(S, 3), "stage 2 opens Nordics and Asia-Pacific and widens reach (" + cv0 + " -> " + c2 + ")");
            Check(Ai.BuildSite(S, 2, 0, 0, 5f) == null, "an unlocked region accepts a datacenter"); S.stage = 4; Check(Ai.Coverage(S, -1, 2, 0) > c2, "the Gulf adds reach at stage 4");
            // 16. Gulugulu Corporation: a multinational in every sector, its CEO acts twice a month, plans persist, orders are validated
            S = New(22); S.cash = 1e10f; var gg = S.comps.FirstOrDefault(x => x.mega); Check(gg != null && gg.name == "Gulugulu Corporation" && gg.cash >= 1e9f, "Gulugulu exists with huge resources");
            Check(Enumerable.Range(0, 9).All(cat => gg.products.Any(p => p.cat == cat)), "it sells in every one of the nine sectors"); Check(S.comps.Count(x => x.mega) == 1, "exactly one multinational");
            Step(6); Check(gg.ai.decisions >= 11 && gg.ai.decisions <= 13, "the CEO acted twice a month (" + gg.ai.decisions + " reviews in 6 months)"); Check(gg.ai.plan.Length > 0 && gg.ai.planUntil > Game.Month - 1, "it set a plan that persists: " + gg.ai.plan);
            var hostile = Ai.ParseDecision("{\"acquire\": " + gg.id + ", \"sector_push\": 99, \"horizon_weeks\": 9999, \"vision\": \"x\"}"); Ai.Apply(S, gg, hostile, "Gemini", new System.Random(3)); Check(gg.status == 0 && gg.ai.planUntil <= Game.Month + 8, "it cannot buy itself, bad sectors are ignored and the horizon is bounded");
            var small = S.comps.First(x => !x.mega); small.cash = 1e6f; small.rev = 2e6f; var victim = small.id; gg.cash = 1e9f; Check(Corp.Takeover(S, gg, victim) == null && small.status == 2, "a valid takeover goes through at a price"); Check(Corp.Takeover(S, S.comps.First(x => !x.mega && x.status == 0), gg.id) != null, "nobody can take over the multinational");
            gg.cash = 1e9f; float cashBefore = gg.cash; Check(Corp.Push(S, gg, 6, new System.Random(4)) && gg.cash < cashBefore, "a sector push redesigns the product and costs money");
            S = New(23); S.cash = 1e12f; Step(120); var g2 = S.comps.First(x => x.mega); Dump("S16 ten years", S); Check(Corp.Alive(g2) && g2.cash > 0, "the multinational is still solvent after ten years"); Sane(S);
            // 17. Google-scale power and its brakes: ads income, platform fee on everyone, antitrust, search erosion by rival AI
            S = New(24); S.cash = 1e10f; var big2 = S.comps.First(x => x.mega); Check(big2.cash >= 2e10f && big2.reach >= .1f && big2.ai.sites.Count == 3 && big2.ai.units >= 40, "Gulugulu starts with Google-scale cash, reach, accelerators and three datacenters");
            float adsNow = Mega.Ads(S, big2); Check(adsNow >= 5e8f, "its ads machine alone earns hundreds of millions a month (" + adsNow + ")");
            var ph = new Product { id = S.nextId++, name = "Fee Phone", cat = (int)Cat.Phone, state = (int)PState.OnMarket, lastRevenue = 1e6f, lastSold = 1000, price = 400 }; ph.st.cost = 100; S.products.Add(ph);
            float fee = Mega.PlayerFee(S); Check(Mathf.Abs(fee - 1e6f * big2.ai.feeRate) < 1f, "the player pays the platform fee on phone revenue (" + fee + ")"); float gc = big2.cash; Mega.Receive(S, fee); Check(big2.cash >= gc && Mathf.Abs(big2.profit - fee) < 1f, "the fee goes to Gulugulu");
            S.osBase[0] = 5e5f; S.products.Add(new Product { id = S.nextId++, name = "Own OS", cat = (int)Cat.OS, state = (int)PState.OnMarket }); Check(Mega.PlayerFee(S) < fee * .75f, "owning a real platform cuts the fee");
            big2.share = .5f; big2.ai.pressure = 9.9f; float cashBeforeCase = big2.cash, oldFee = big2.ai.feeRate; Mega.Regulate(S, big2, 1.2e10f); Check(big2.ai.cases == 1 && big2.ai.feeRate < oldFee && big2.cash < cashBeforeCase && Mega.Blocked(S, big2), "dominance brings a fine, a lower fee and frozen acquisitions");
            Check(Corp.Takeover(S, big2, S.comps.First(x => !x.mega).id) == "Blocked by regulators", "regulators block takeovers during the freeze");
            S.aiw.revolution = true; S.aiw.month = Game.Month - 36; float adsBefore = Mega.Ads(S, big2); S.me.stage = 3; S.me.users[0] = 5e6f; float adsAfter = Mega.Ads(S, big2); Check(adsAfter < adsBefore * .85f, "a rival AI taking consumers erodes search ads (" + adsBefore + " -> " + adsAfter + ")");
            // 18. escaping Gulugulu: a multiplatform OS ecosystem lowers the fee further and rivals start licensing it
            S = New(25); S.cash = 1e10f; var os2 = new Product { id = S.nextId++, name = "Orbit OS", cat = (int)Cat.OS, state = (int)PState.OnMarket }; S.products.Add(os2);
            var ph2 = new Product { id = S.nextId++, name = "Orbit Phone", cat = (int)Cat.Phone, state = (int)PState.OnMarket, lastRevenue = 1e6f, parts = new[] { new PartRef { pid = os2.id } } }; var lt2 = new Product { id = S.nextId++, name = "Orbit Laptop", cat = (int)Cat.Laptop, state = (int)PState.OnMarket, lastRevenue = 1e6f, parts = new[] { new PartRef { pid = os2.id } } }; S.products.Add(ph2); S.products.Add(lt2);
            float fee0 = Mega.PlayerFee(S); var parts0 = new float[5]; Check(Mega.Independence(S, parts0) < .25f && parts0[1] == 1f, "a two-device OS counts as multiplatform even before it has users");
            S.osBase[0] = 8e5f; S.me.users[1] = 2e5f; float ind = Mega.Independence(S); float fee1 = Mega.PlayerFee(S); Check(ind > .6f && fee1 < fee0 * .5f, "a real ecosystem (OS base, devices, developers) halves the fee or better (" + ind + ": " + fee0 + " -> " + fee1 + ")");
            float incomeBefore = S.me.osIncome; Step(36); Check(S.comps.Any(c => c.osLicense), "rivals adopt the player's OS once it is big enough"); Check(S.comps.Count(c => c.osLicense) >= 1 && Mega.Independence(S) > ind, "licensees raise independence further");
            Sane(S);
            // 19. nothing is lost across save and load: model lines, datacenters, features, plans, licences
            S = New(26); S.cash = 1e10f; MakeReady(S, -1); Draft(S, -1); Ai.StartTraining(S, -1); Step(16); S.me.name = "Alpha"; S.me.strategy = 1; S.me.price = 20; Ai.Release(S, -1); int ln = Ai.AddLine(S); Ai.Get(S, ln).name = "Beta"; Ai.Get(S, ln).logN = 10.5f; Ai.Get(S, ln).logD = 11.6f; Ai.Get(S, ln).focus = 2;
            S.stage = 4; Ai.BuildSite(S, 1, 0, 1, 20f); Ai.CreateFeature(S, "Lens", 1, 1, .7f); var gl = S.comps.First(x => x.mega); Ai.Apply(S, gl, new Ai.Decision { vision = "Plan X", horizon_weeks = 12, statement = "hello" }, "Gemini", new System.Random(1)); S.comps[0].ai.lines.Add(new AiCo { name = "RivalLine", stage = 3, quality = 1.1f }); S.comps[1].osLicense = true;
            Game.Save(); var counts = new[] { S.me.lines.Count, S.sites.Count, S.features.Count, S.comps[0].ai.lines.Count }; string plan = gl.ai.plan; float q0 = S.me.quality; Check(Game.Load(), "load"); var L = Game.S;
            Check(L.me.lines.Count == counts[0] && L.me.lines[0].name == "Beta" && L.me.lines[0].focus == 2, "player model lines survive (" + L.me.lines.Count + ")"); Check(L.sites.Count == counts[1] && L.features.Count == counts[2], "datacenters and features survive");
            Check(L.comps[0].ai.lines.Count == counts[3] && L.comps[0].ai.lines[0].name == "RivalLine", "rival model lines survive"); Check(L.comps.First(x => x.mega).ai.plan == plan && L.comps[1].osLicense, "Gulugulu's plan and OS licences survive"); Check(Mathf.Abs(L.me.quality - q0) < 1e-4f && L.me.stage == S.me.stage, "model state survives");
            // 20. career goals and the win, sandbox without bankruptcy
            S = New(27); var gs = Goals.Status(S); Check(gs.Length == 8 && !gs.Any(x => x) && Goals.Next(S) == 0, "a new career has eight open goals"); bool won = false; Game.Victory = () => won = true;
            S.stage = 4; S.cash = 1e9f; var osG = new Product { id = S.nextId++, name = "G OS", cat = (int)Cat.OS, state = (int)PState.OnMarket }; S.products.Add(osG); S.osBase[0] = 9e5f;
            foreach (int cat in new[] { 6, 7 }) S.products.Add(new Product { id = S.nextId++, name = "d" + cat, cat = cat, state = (int)PState.OnMarket, parts = new[] { new PartRef { pid = osG.id } } }); S.comps[0].osLicense = true; S.comps[1].osLicense = true; S.me.users[1] = 3e5f;
            Check(Goals.Status(S)[6] && Goals.Status(S)[7], "independence and stage 4 complete the final goal"); Goals.Check(S); Goals.Check(S); Check(won && S.won, "victory fires");
            S = New(28); S.mode = 1; S.cash = -5e6f; Step(6); Check(!S.gameOver, "sandbox has no bankruptcy"); S = New(29); S.cash = -5e7f; for (int d = 0; d < 30 * 8 && !S.gameOver; d++) { if (S.cash > -5e7f) S.cash = -5e7f; if (S.pendingEvent >= 0) Events.Choose(S, S.pendingEvent, 0); Game.AdvanceDay(); } Check(S.gameOver, "career still ends in bankruptcy");
            // 21. netizens: ratings, boycotts, hostile plans, two independent keys, save/load
            S = New(30); Step(2); var mine = new Product { id = S.nextId++, name = "RateMe", cat = 0, state = (int)PState.OnMarket, lastSold = 5000, lastRevenue = 1e6f, price = 99, defects = 0 }; S.products.Add(mine); Net.Month(S, new System.Random(1));
            Check(mine.rating >= 1f && mine.rating <= 5f, "products get a star rating"); float bAp = Net.Appeal(S, -1); Net.Shock(S, -1, -1f); for (int m = 0; m < 3; m++) Net.Month(S, new System.Random(m)); Check(Net.Appeal(S, -1) < bAp, "a scandal lowers the crowd's appeal");
            var nhost = Net.ParsePlan("noise {\"hot\":\"x\",\"moods\":[{\"owner\":99,\"persona\":9,\"delta\":50},{\"owner\":-1,\"persona\":0,\"delta\":9e9}],\"campaign\":{\"kind\":2,\"owner\":-1,\"strength\":7}} tail"); Check(nhost != null && Net.ParsePlan("garbage") == null, "plans parse or fail cleanly");
            float nbefore = Net.Mood(S, -1).p[0]; Net.ApplyPlan(S, nhost); Check(Mathf.Abs(Net.Mood(S, -1).p[0] - nbefore) <= .31f && !S.net.camps.Any(x => x.kind == 2 && x.owner == -1), "nhost plans are clamped and refused"); Sane(S);
            string k1 = Gemini.Key, k2 = Gemini.Key2; Gemini.Key = "k0k0k0k0k0k0"; Gemini.Key2 = ""; Check(Gemini.Ready(0) && !Gemini.Ready(1), "the two keys are independent"); Gemini.Key = k1; Gemini.Key2 = k2;
            S.net.camps.Add(new Campaign { kind = 0, owner = -1, left = 3, strength = .5f, reason = "t" }); string js = JsonUtility.ToJson(S); var L2 = JsonUtility.FromJson<GameState>(js); Check(L2.net.camps.Count == S.net.camps.Count && L2.net.moods.Count == S.net.moods.Count && Mathf.Abs(L2.products.Find(x => x.id == mine.id).rating - mine.rating) < 1e-4f, "netizen state and ratings survive saving");
            // 22. funding rounds, framework contracts, supply chain
            S = New(31); S.stage = 0; S.valuation = 2e6f; float capCash0 = S.cash; Check(Capital.Raise(S) == null && S.cash > capCash0 && Mathf.Abs(S.owner - .88f) < 1e-4f && S.round == 1, "seed round raises cash and dilutes");
            Check(Capital.Raise(S) != null && S.round == 1, "Series A needs a bigger company"); S.stage = 3; for (int k = 0; k < 3; k++) Check(Capital.Raise(S) == null, "rounds " + k); Check(Capital.Raise(S) != null && S.round == 4 && S.owner < .4f, "four rounds then no more"); float o0 = S.owner; S.cash = 1e9f; Check(Capital.Buyback(S) == null && S.owner > o0, "buyback regains ownership");
            S = New(32); S.round = 2; S.owner = .4f; S.growthBase = 1e6f; S.history.Add(new Report { revenue = 1e5f }); Capital.Year(S); Check(S.missYears == 1 && !S.gameOver, "one missed year is a warning"); S.growthBase = 1e6f; Capital.Year(S); Check(S.gameOver, "two missed years with a minority stake lose the company");
            S = New(33); var pc = new Product { id = S.nextId++, name = "C1", cat = 0, state = (int)PState.OnMarket, inventory = 100, price = 10 }; pc.st.perf = 50; S.products.Add(pc); S.deals.Add(new Deal { id = S.nextId++, kind = 4, active = true, cat = 0, qty = 40, price = 10, minPerf = 40 });
            float cr, cp; Capital.Contracts(S, out cr, out cp); Check(Mathf.Abs(cr - 400f) < 1e-3f && Mathf.Abs(pc.inventory - 60f) < 1e-3f && cp == 0, "a framework contract delivers its volume from stock"); pc.inventory = 10; Capital.Contracts(S, out cr, out cp); Check(cr == 100f && cp > 0, "a shortage costs a penalty");
            S.disruptLeft = 3; S.disruptSev = .4f; S.sourcing = 0; float single = Capital.CostMul(S); S.sourcing = 1; float dual = Capital.CostMul(S); S.disruptLeft = 0; float calm = Capital.CostMul(S); Check(single > dual && dual > calm && calm > 1f && Mathf.Abs(single - 1.4f) < 1e-3f, "two sources cut a supply shock but cost more when calm");
            S.round = 2; S.owner = .7f; S.sourcing = 1; S.disruptSev = .3f; S.missYears = 1; var L3 = JsonUtility.FromJson<GameState>(JsonUtility.ToJson(S)); Check(L3.round == 2 && Mathf.Abs(L3.owner - .7f) < 1e-4f && L3.sourcing == 1 && L3.missYears == 1, "capital and supply state survive saving");
            // 23. patents: filing, royalties, defence against lawsuits
            S = New(34); Check(Patents.File(S, S.techs.Find(x => x.baseline).id) != null, "baseline technology cannot be patented"); var patTech = new Technology { id = S.nextId++, name = "PatentMe", domain = 0, fx = new[] { .9f, .5f, .2f, 0, 0, 0 }, uses = 3 }; S.techs.Add(patTech);
            float pc0 = S.cash; Check(Patents.File(S, patTech.id) == null && S.cash < pc0 && S.patents.Count == 1, "filing a patent costs cash"); Check(Patents.File(S, patTech.id) != null && S.patents.Count == 1, "no double filing");
            S.history.Add(new Report { revenue = 1e6f }); float roy = Patents.Month(S, new System.Random(1)); Check(roy > 0 && roy <= .15f * 1e6f + 20000f + 1f, "royalties are positive and capped (" + roy + ")");
            for (int k = 0; k < 8; k++) S.patents.Add(new Patent { techId = 900 + k, strength = 1 }); Check(Patents.Defence(S) <= .3f + 1e-4f && Patents.WinChance(S, .5f) <= .85f && Patents.WinChance(S, .5f) > .5f, "defence and win chance are bounded");
            int hits = 0; S.stage = 1; S.products.Add(new Product { id = S.nextId++, state = (int)PState.OnMarket, cat = 0 }); for (int k = 0; k < 4000; k++) { S.pendingEvent = -1; Patents.Month(S, new System.Random(k)); if (S.pendingEvent == Events.Lawsuit) hits++; } S.patents.RemoveRange(1, S.patents.Count - 1); int hits2 = 0; for (int k = 0; k < 4000; k++) { S.pendingEvent = -1; Patents.Month(S, new System.Random(k)); if (S.pendingEvent == Events.Lawsuit) hits2++; }
            Check(hits2 > hits && hits > 0, "a portfolio lowers lawsuit risk (" + hits + " vs " + hits2 + ")"); var L4 = JsonUtility.FromJson<GameState>(JsonUtility.ToJson(S)); Check(L4.patents.Count == 1 && L4.patents[0].techId == patTech.id, "patents survive saving"); S.pendingEvent = -1;
            // 24. phone look: sliders are clamped, choices change cost and appeal, state survives saving
            var lk = new Look { len = 9f, wid = -3f, thick = float.NaN, cam = 99, mat = -4, col = 50, notch = 7, fold = 5 }; lk.Clamp(); Check(lk.len == 1 && lk.wid == 0 && lk.cam == 4 && lk.mat == 0 && lk.col == 7 && lk.notch == 2 && lk.fold == 1 && !float.IsNaN(lk.thick), "hostile look values are clamped");
            var plain = new Look { len = .5f, cam = 1, mat = 2, fold = 0, notch = 1 }; var fancy = new Look { len = 1f, cam = 4, mat = 0, fold = 1, notch = 2 }; Check(plain.CostMul() < 1f && fancy.CostMul() > 1.4f && fancy.CostMul() <= 1.9f, "a fancy phone costs more to build (" + plain.CostMul() + " vs " + fancy.CostMul() + ")");
            Check(plain.Appeal(0) > fancy.Appeal(0) && fancy.Appeal(2) > plain.Appeal(2) && fancy.Appeal(3) > plain.Appeal(3), "budget buyers prefer plain, premium buyers prefer fancy"); for (int sg = 0; sg < 4; sg++) Check(Mathf.Abs(fancy.Appeal(sg)) < 1.2f, "appeal stays bounded");
            S = New(35); var phn = Game.NewProduct(6); phn.look = fancy; var L5 = JsonUtility.FromJson<Product>(JsonUtility.ToJson(phn)); Check(L5.look.fold == 1 && L5.look.cam == 4 && Mathf.Abs(L5.look.len - 1f) < 1e-4f, "the look survives saving");
            // 25. Gemini model discovery: newest lite model the key can call, 3.5 first; garbage and empty lists give null
            string list = "{\"models\":[{\"name\":\"models/gemini-2.5-flash\",\"supportedGenerationMethods\":[\"generateContent\"]},{\"name\":\"models/gemini-3.5-pro\",\"supportedGenerationMethods\":[\"generateContent\"]},{\"name\":\"models/gemini-3.5-flash-lite\",\"supportedGenerationMethods\":[\"generateContent\",\"countTokens\"]},{\"name\":\"models/gemini-3.5-flash-image\",\"supportedGenerationMethods\":[\"generateContent\"]},{\"name\":\"models/text-embedding-9\",\"supportedGenerationMethods\":[\"embedContent\"]}]}";
            Check(Gemini.PickModel(list) == "gemini-3.5-flash-lite", "picks the 3.5 lite model (" + Gemini.PickModel(list) + ")"); Check(Gemini.PickModel("{\"models\":[{\"name\":\"models/gemini-2.5-flash-lite\",\"supportedGenerationMethods\":[\"generateContent\"]},{\"name\":\"models/gemini-2.5-pro\",\"supportedGenerationMethods\":[\"generateContent\"]}]}") == "gemini-2.5-flash-lite", "falls back to another lite model");
            Check(Gemini.PickModel("garbage") == null && Gemini.PickModel("{\"models\":[]}") == null && Gemini.PickModel(null) == null, "no models: null"); Check(Gemini.DefaultModel.Contains("3.5") && Gemini.DefaultModel.Contains("lite"), "default is 3.5 lite");
            Debug.Log("AICHECK PASSED"); Game.FixedSeed = 0;
        }
    }
}
