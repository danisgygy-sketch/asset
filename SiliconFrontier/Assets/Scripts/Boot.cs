using System;
using System.Collections;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.InputSystem;
using UnityEngine.InputSystem.UI;
using UnityEngine.UI;

namespace SF
{
    public class Boot : MonoBehaviour
    {
        public static Boot Host; float acc; bool smoke;

        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
        static void Init() { if (FindFirstObjectByType<Boot>() == null) new GameObject("SiliconFrontier").AddComponent<Boot>(); }

        void Awake()
        {
            Host = this;
            DontDestroyOnLoad(gameObject);
            Application.targetFrameRate = 60; QualitySettings.vSyncCount = 0; Screen.sleepTimeout = SleepTimeout.NeverSleep;
            Screen.autorotateToPortrait = Screen.autorotateToPortraitUpsideDown = false; Screen.autorotateToLandscapeLeft = Screen.autorotateToLandscapeRight = true; Screen.orientation = ScreenOrientation.AutoRotation;
            var cv = new GameObject("Canvas"); var canvas = cv.AddComponent<Canvas>(); canvas.renderMode = RenderMode.ScreenSpaceOverlay;
            var sc = cv.AddComponent<CanvasScaler>(); sc.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize; sc.referenceResolution = new Vector2(1920, 1080); sc.screenMatchMode = CanvasScaler.ScreenMatchMode.MatchWidthOrHeight; sc.matchWidthOrHeight = .5f;
            cv.AddComponent<GraphicRaycaster>();
            var es = new GameObject("EventSystem"); es.AddComponent<EventSystem>(); es.AddComponent<InputSystemUIInputModule>().AssignDefaultActions();
            if (Array.IndexOf(Environment.GetCommandLineArgs(), "-sfgallery") >= 0) { Application.runInBackground = true; StartCoroutine(Gallery()); return; }
            Campus.Init(); Showcase.Init(); UIM.Build(canvas); Game.Victory = Designers.Victory;
            smoke = Array.IndexOf(Environment.GetCommandLineArgs(), "-sfsmoke") >= 0; Sfx.Init(gameObject, !smoke);
            if (smoke) { Application.runInBackground = true; Debug.Log("SMOKE boot ok"); StartCoroutine(Smoke()); } else Designers.TitleScreen();
        }

        void Update()
        {
            UIM.Tick(Time.unscaledDeltaTime); Sfx.Tick(Time.unscaledDeltaTime);
            if (Keyboard.current != null && Keyboard.current.escapeKey.wasPressedThisFrame) UIM.Close();
            if (Game.S == null || UIM.ModalOpen || UIM.Speed == 0 || smoke) return;
            acc += Time.unscaledDeltaTime * UIM.SpeedMul[UIM.Speed];
            int n = 0; while (acc >= .5f && n++ < 8) { acc -= .5f; Game.AdvanceDay(); UIM.UpdateHud(); }
            if (n > 0) UIM.CheckPending();
        }

        void OnApplicationPause(bool p) { if (p && Game.S != null && !Game.S.gameOver) Game.Save(); }
        void OnApplicationQuit() { if (Game.S != null && !smoke && !Game.S.gameOver) Game.Save(); }

        // ---- model gallery: renders Blender models large, isometric, for visual QA ----
        IEnumerator Gallery()
        {
            var names = (Environment.GetEnvironmentVariable("SF_GALLERY") ?? "cpu,gpu,laptop,phone").Split(','); float size = float.Parse(Environment.GetEnvironmentVariable("SF_ORTHO") ?? "3.2"), gap = float.Parse(Environment.GetEnvironmentVariable("SF_GAP") ?? "3.2");
            var cg = new GameObject("GCam"); cg.tag = "MainCamera"; var cam = cg.AddComponent<Camera>(); cam.orthographic = true; cam.orthographicSize = size; cam.clearFlags = CameraClearFlags.SolidColor; cam.backgroundColor = U.Hex("DCE5EE");
            var lg = new GameObject("Sun"); var l = lg.AddComponent<Light>(); l.type = LightType.Directional; l.intensity = 1.25f; l.color = new Color(1f, .97f, .92f); l.shadows = LightShadows.Soft; lg.transform.rotation = Quaternion.Euler(50, -35, 0);
            RenderSettings.ambientMode = UnityEngine.Rendering.AmbientMode.Trilight; RenderSettings.ambientSkyColor = U.Hex("F2F4F6"); RenderSettings.ambientEquatorColor = U.Hex("C5D2E0"); RenderSettings.ambientGroundColor = U.Hex("8C9BAD");
            var gnd = GameObject.CreatePrimitive(PrimitiveType.Cube); gnd.transform.localScale = new Vector3(60, .2f, 60); gnd.transform.position = new Vector3(0, -.1f, 0); gnd.GetComponent<Renderer>().sharedMaterial = CampusLibrary.I.atlas; Destroy(gnd.GetComponent<Collider>());
            var uvs = gnd.GetComponent<MeshFilter>().mesh; var uv = new Vector2[uvs.vertexCount]; for (int i = 0; i < uv.Length; i++) uv[i] = new Vector2(.5f / 8f * 1f + 0 * 0, 1f - (.5f + 0) / 7f); uvs.uv = uv;
            float x = 0; var objs = new System.Collections.Generic.List<GameObject>();
            foreach (var n in names) { var go = CampusLibrary.Make(n); if (go == null) { Debug.Log("GALLERY missing " + n); continue; } go.transform.position = new Vector3(x, 0, 0); objs.Add(go); x += gap; }
            float cx = (x - gap) / 2f; var fwd = Quaternion.Euler(Environment.GetEnvironmentVariable("SF_PITCH") != null ? float.Parse(Environment.GetEnvironmentVariable("SF_PITCH")) : 35f, 45, 0) * Vector3.forward;
            cg.transform.position = new Vector3(cx, size * .5f, 0) - fwd * 40; cg.transform.rotation = Quaternion.LookRotation(fwd);
            yield return Shot("gallery"); Debug.Log("GALLERY done " + objs.Count); Application.Quit(0);
        }

        // ---- headless smoke test: drives the real UI in a built player and takes screenshots ----
        IEnumerator Shot(string name)
        {
            yield return null; yield return null; yield return new WaitForEndOfFrame();
            string dir = Environment.GetEnvironmentVariable("SF_SHOTS"); if (string.IsNullOrEmpty(dir)) yield break;
            System.IO.Directory.CreateDirectory(dir); ScreenCapture.CaptureScreenshot(System.IO.Path.Combine(dir, name + ".png")); yield return null; yield return null;
        }

        IEnumerator AiBlock()
        {
            { var A = Game.S; A.cash += 5e7f; for (int dd = 0; dd < 8; dd++) { var tc = new Technology { id = A.nextId++, name = "t" + dd, domain = dd, fx = new[] { .9f, .9f, .9f, .9f, .9f, .9f } }; A.techs.Add(tc); if (dd == 7 || dd == 1) A.researchLog.Add(new ResearchLog { name = "r" + dd, outcome = "Success", techId = tc.id }); }
              A.me.inv[0] = 1.3f; A.me.inv[1] = 1.2f; A.me.inv[3] = 1.1f; A.me.inv[4] = 1.1f; A.me.units = 5; A.me.servers = 10; foreach (var c in A.comps) c.ai.eff = 0;
              UIM.MarketCat = 0; Sheets.Market(); UIM.SetPage(UIM.Top, 5); yield return Shot("13_ai_lab_ready"); UIM.Close();
              var bp = Ai.Best(A, -1); A.me.logN = bp.logN; A.me.logD = bp.logD; Designers.AiTrain(); yield return Shot("13_ai_train"); Designers.ClearOverlays(); Debug.Log("SMOKE train: " + (Ai.StartTraining(A, -1) ?? "ok")); for (int day = 0; day < 390; day++) { Game.AdvanceDay(); if (A.pendingEvent >= 0) { Events.Choose(A, A.pendingEvent, 0); UIM.eventOpen = false; } }
              A.me.name = "Aurora"; A.me.strategy = 1; A.me.price = 20; A.me.avail = 2; A.me.limit = .6f; Designers.AiRelease(); yield return Shot("13_ai_release"); Designers.ClearOverlays(); Ai.Release(A, -1);
              for (int day = 0; day < 540; day++) { Game.AdvanceDay(); if (A.pendingEvent >= 0) { Events.Choose(A, A.pendingEvent, 0); UIM.eventOpen = false; } }
              Sheets.Market(); UIM.SetPage(UIM.Top, 5); yield return Shot("13_ai_lab_live"); { var ph = new Product { id = A.nextId++, name = "Aurora Phone", cat = (int)Cat.Phone, state = (int)PState.OnMarket, price = 400 }; ph.st.cost = 150; ph.st.perf = 100; ph.st.eff = 100; A.products.Add(ph); Ai.Distill(A); A.me.distillLeft = 0; A.me.distilled = true; A.me.onDevice = true; Ai.SetTier(A, ph, 2); Ai.CreateFeature(A, "Aurora Lens", 1, 2, .8f); Ai.CreateFeature(A, "Scribe", 3, 1, .5f); Ai.Attach(A, ph, A.features[0].id); Designers.AiFeature(); yield return Shot("13_ai_feature"); Designers.ClearOverlays(); Ai.BuildSite(A, 0, 0, 1, 20f); Ai.BuildSite(A, 3, 3, 2, 60f); Designers.AiSite(); yield return Shot("13_ai_site"); Designers.ClearOverlays(); UIM.RebuildTop(); yield return Shot("13_ai_products0"); UIM.Top.sr.verticalNormalizedPosition = 0f; yield return null; yield return Shot("13_ai_products"); } UIM.SetPage(UIM.Top, 6); yield return Shot("13_ai_race"); UIM.SetPage(UIM.Top, 4); yield return Shot("13_pulse_ai"); UIM.Close();
              Designers.ClearOverlays(); if (Campus.I != null) { Campus.I.Build(); Campus.I.Select("sign"); yield return new WaitForSeconds(1.2f); } yield return Shot("13_datacenter");
              A.cash = 1e11f; A.stage = 4; A.sites.Clear(); Ai.BuildSite(A, 0, 0, 1, 20f); Ai.BuildSite(A, 3, 3, 2, 80f); Ai.BuildSite(A, 2, 1, 0, 6f); Ai.BuildSite(A, 1, 2, 1, 30f); A.sites[0].buildLeft = 0; A.sites[1].buildLeft = 0; A.sites[3].buildLeft = 0; A.comps[0].ai.sites.Add(new AiSite { id = A.nextId++, mw = 30, buildLeft = 0 }); A.comps[1].ai.sites.Add(new AiSite { id = A.nextId++, mw = 120, buildLeft = 0 });
              Campus.I.Select(""); Campus.I.Build(); Campus.I.Look(Campus.P(0, -44), 24f); yield return new WaitForSeconds(1.2f); yield return Shot("13_district"); Campus.I.Look(Campus.P(-36, -8), 14f); yield return new WaitForSeconds(.6f); yield return Shot("13_rival_dc"); Campus.I.Look(Campus.P(2, 0), 20f);
              A.comps[1].ai.lastStatement = "Doubling down on AI while margins are strong"; A.comps[1].ai.lastSource = "Gemini"; A.comps[1].ai.lastDecision = Game.Month; A.stage = 1; Designers.AiSite(); yield return Shot("13_ai_site_lock"); Designers.ClearOverlays(); A.stage = 4;
              { var mg = A.comps.Find(x => x.mega); mg.rev = 1e9f; mg.profit = 1.2e8f; mg.share = .24f; mg.ai.plan = "Ship the flagship Gulugulu model and own the AI platform"; mg.ai.planUntil = Game.Month + 3; mg.ai.lastStatement = "Gulugulu plan: ship the flagship model, then push into storage and phones"; mg.ai.lastSource = "Gemini"; mg.ai.lastDecision = Game.Month; mg.ai.decisions = 42; }
              UIM.MarketCat = 0; Sheets.Market(); UIM.SetPage(UIM.Top, 1); yield return Shot("13_rivals_ceo"); UIM.Close(); Sheets.Company(0); UIM.SetPage(UIM.Top, 1); yield return Shot("13_goals"); UIM.SetPage(UIM.Top, 4); yield return Shot("13_ecosystem"); UIM.SetPage(UIM.Top, 5); yield return Shot("13_system"); UIM.Close();
              { var A2 = Game.S; var pr = new Product { id = A2.nextId++, name = "Aurora Phone", cat = 0, state = (int)PState.OnMarket, lastSold = 4000, lastRevenue = 9e5f }; A2.products.Add(pr); Net.Month(A2, new System.Random(3)); Net.Shock(A2, -1, -1f); Net.Month(A2, new System.Random(4)); UIM.Close(); UIM.MarketCat = 0; Sheets.Market(); UIM.SetPage(UIM.Top, 4); yield return Shot("14_pulse"); UIM.Close(); Sheets.Company(0); UIM.SetPage(UIM.Top, 5); yield return Shot("14_system"); UIM.Close(); }
              { var A3 = Game.S; A3.stage = 2; A3.products.Add(new Product { id = A3.nextId++, name = "Core X", cat = 0, state = (int)PState.OnMarket, lastSold = 900, lastRevenue = 5e5f, rating = 4.2f }); A3.products.Add(new Product { id = A3.nextId++, name = "Aurora OS", cat = (int)Cat.OS, state = (int)PState.OnMarket }); A3.comps[0].ai.cases = 1; A3.net.camps.Add(new Campaign { kind = 0, owner = -1, left = 4, strength = .5f, reason = "test" });
                Campus.I.Build(); UIM.CloseAll(); UIM.SetHud(true); UIM.UpdateHud();
                Campus.I.Look(Campus.P(0, 12), 26f); yield return new WaitForSeconds(1f); yield return Shot("15_campus_north"); Campus.I.Look(Campus.P(27, 2), 22f); yield return new WaitForSeconds(1f); yield return Shot("15_campus_east");
                Campus.I.Look(Campus.P(-26, 14), 22f); yield return new WaitForSeconds(1f); yield return Shot("15_campus_west"); Campus.I.Look(Campus.P(0, -8), 14f); yield return new WaitForSeconds(1f); yield return Shot("15_protest");
                Game.Celebrate("LAUNCH DAY", "Core X"); Debug.Log("MOMENT0 " + Guide.State()); yield return new WaitForSeconds(.9f); Debug.Log("MOMENT1 " + Guide.State()); yield return Shot("15_moment"); }
              { var A4 = Game.S; A4.valuation = 8e6f; A4.stage = 1; A4.round = 1; A4.owner = .88f; A4.disruptLeft = 3; A4.disruptSev = .4f; A4.disruptName = "a port strike"; A4.deals.Add(new Deal { id = A4.nextId++, kind = 4, client = "Orbit Systems", cat = 0, qty = 120, price = 140, minPerf = 40, penalty = 20000, dueMonth = Game.Month + 3 });
                UIM.CloseAll(); Sheets.Company(0); UIM.SetPage(UIM.Top, 0); yield return Shot("16_finance"); UIM.Close(); UIM.MarketCat = 0; Sheets.Market(); UIM.SetPage(UIM.Top, 2); yield return Shot("16_orders"); UIM.Close(); }
              { var A5 = Game.S; A5.stage = 3; A5.sites.Count.ToString(); A5.osBase[0] = 2e5f; A5.goalMask = 15; A5.day = ((6 - (Game.Month * 3) % 6) % 6) * 9; A5.products.Add(new Product { id = A5.nextId++, name = "Nova Phone", cat = 6, state = (int)PState.OnMarket, totalSold = 52000, rating = 4.6f }); Campus.I.Build(); UIM.CloseAll(); UIM.SetHud(true);
                Campus.ForceRain = true; Campus.I.Look(Campus.P(0, 14), 24f); yield return new WaitForSeconds(2.5f); yield return Shot("17_rain_north"); Campus.I.Select("museum"); yield return new WaitForSeconds(1.2f); yield return Shot("17_museum");
                Campus.I.Select(""); Campus.I.Look(Campus.P(30, 8), 26f); yield return new WaitForSeconds(1.5f); yield return Shot("17_east"); }
              { UIM.CloseAll(); var ph = Game.NewProduct(6); ph.look.len = 1f; ph.look.cam = 4; ph.look.col = 2; ph.look.corner = .8f; Designers.ProductDesigner(ph, true); UIM.SetPage(UIM.Top, 1); yield return new WaitForSeconds(1.2f); yield return Shot("18_phone_long");
                ph.look.len = .3f; ph.look.fold = 1; ph.look.col = 4; ph.look.cam = 3; ph.look.mat = 1; Showcase.Preview(6, ph); UIM.RebuildTop(); yield return new WaitForSeconds(1.2f); yield return Shot("18_phone_fold"); UIM.CloseAll(); }
              { var A6 = Game.S; A6.round = 4; A6.stage = 2; foreach (var pp in A6.products) if (pp.state == (int)PState.OnMarket) { pp.lastSold = 5000; pp.shortfall = 4000; } for (int sx = 0; sx < 14; sx++) A6.staff.Add(new Employee { id = A6.nextId++, name = "Extra " + sx, dept = sx % 4, skill = 3, salary = 4000 }); Campus.I.Build(); UIM.CloseAll(); UIM.SetHud(true);
                Campus.ForceRain = false; Campus.I.Look(Campus.P(8, -2), 22f); yield return new WaitForSeconds(2f); yield return Shot("19_queue_shortage"); Campus.I.Look(Campus.P(0, -21), 26f); yield return new WaitForSeconds(1.5f); yield return Shot("19_south_milestones"); Campus.I.Select("hq"); yield return new WaitForSeconds(1f); yield return Shot("19_hq_unlocks"); Campus.I.Select(""); }
              A.pendingEvent = 0; Designers.EventDialog(0); yield return Shot("13_event"); Designers.ClearOverlays(); A.pendingEvent = -1;
              if (A.history.Count > 0) { A.history[A.history.Count - 1].platform = 360000f; Sheets.Company(0); UIM.SetPage(UIM.Top, 0); yield return Shot("13_finance_fee"); UIM.Close(); } }
        }

        IEnumerator Smoke()
        {
            if (UnityEngine.Object.FindFirstObjectByType<AudioListener>() == null) Debug.LogError("SMOKE no AudioListener: the game would be silent"); else Debug.Log("SMOKE audio listener present");
            int errors = 0; Application.logMessageReceived += (c, s, t) => { if (t == LogType.Error || t == LogType.Exception) { errors++; Debug.Log("SMOKE-ERR " + c + "\n" + s); } };
            yield return null; Designers.TitleScreen(); yield return Shot("00_title");
            Designers.NewGame(); yield return Shot("00_newgame");
            Designers.ClearOverlays(); Game.NewGame("Smoke Co", 0, 0, 1); UIM.ResetFlags(); UIM.SetHud(true); UIM.UpdateHud(); yield return Shot("01_hub");
            if (Environment.GetEnvironmentVariable("SF_AIONLY") != null) { yield return AiBlock(); Debug.Log("SMOKE done. errors=" + errors); Application.Quit(errors == 0 ? 0 : 3); yield break; }
            foreach (var k in new[] { "lab", "factory", "studio", "hq", "sign" }) { Campus.I.Select(k); yield return new WaitForSeconds(.7f); yield return Shot("01_sel_" + k); }
            Campus.I.Select(""); yield return new WaitForSeconds(1.2f); yield return Shot("01_hub_b");
            foreach (var lm in new[] { 2, 3, 4, 1 }) { Lighting.SetMode(lm); yield return new WaitForSeconds(.6f); yield return Shot("02_light_" + lm); }
            Lighting.SetMode(4); Campus.I.Select("lab"); yield return new WaitForSeconds(1.0f); yield return Shot("02_night_lab"); Campus.I.Select("factory"); yield return new WaitForSeconds(1.0f); yield return Shot("02_night_factory");
            Lighting.SetMode(1); Campus.I.Select("studio"); yield return new WaitForSeconds(1.0f); Campus.I.Select(""); yield return new WaitForSeconds(.6f);
            // lists
            Sheets.Research(); for (int i = 0; i < 2; i++) { UIM.SetPage(UIM.Top, i); yield return Shot("02_research_p" + i); } UIM.Close();
            Sheets.Products(); yield return Shot("03_products_empty"); UIM.Close();
            // research designer, every page
            var d = Game.NewDraft(0); d.team.Add(Game.S.staff.Find(e => e.dept == 0).id); d.w[(int)P.Eff] = .3f; Designers.ResearchDesigner(d); yield return Shot("04_rd_p0");
            for (int i = 1; i < 5; i++) { UIM.SetPage(UIM.Top, i); yield return Shot("04_rd_p" + i); }
            d.approaches = (1 << (int)Approach.Theory) | (1 << (int)Approach.AiSim); UIM.SetPage(UIM.Top, 2); yield return Shot("04_rd_approach");
            Debug.Log("SMOKE research start: " + (Game.StartResearch(d) ?? "ok")); UIM.CloseAll_NoRefresh(); UIM.SetHud(true); yield return null;
            // product designer, every category (page 0) + all pages for CPU and phone
            for (int c = 0; c < 9; c++)
            {
                var p = Game.NewProduct(c); Designers.ProductDesigner(p, true); yield return Shot("05_pd_cat" + c);
                if (c == 0 || c == 6 || c == 7) for (int i = 1; i < 4; i++) { UIM.SetPage(UIM.Top, i); yield return Shot("05_pd_cat" + c + "_p" + i); }
                UIM.CloseAll_NoRefresh(); UIM.SetHud(true); if (c == 0 || c == 2 || c == 6) Game.StartDev(p); yield return null;
            }
            if (Environment.GetEnvironmentVariable("SF_UITOUR") != null) { yield return AiBlock(); Debug.Log("SMOKE done. errors=" + errors); Application.Quit(errors == 0 ? 0 : 3); yield break; }
            // simulate 3 years, launching products as they finish
            for (int day = 0; day < 1080; day++)
            {
                Game.AdvanceDay(); if (Game.S.pendingEvent >= 0) { Events.Choose(Game.S, Game.S.pendingEvent, 0); UIM.eventOpen = false; }
                foreach (var p in Game.S.products.ToArray()) if (p.state == (int)PState.Testing) { Designers.LaunchDialog(p); yield return Shot("06_launch_" + p.cat); Designers.ClearOverlays(); Game.Launch(p, Mathf.Round(Mathf.Max(p.st.cost * 1.3f, Calc.PriceRef(p.cat, 1) * Mathf.Pow(p.st.perf / Calc.PerfRef(1, Calc.Yrs(Game.S)), .8f) * .95f)), 1000, 50000); }
                if (day % 90 == 0) { if (Campus.I != null) Campus.I.Build(); UIM.UpdateHud(); yield return null; }
            }
            UIM.UpdateHud(); if (Campus.I != null) Campus.I.Build(); yield return Shot("07_hub_late");
            Sheets.Products(); yield return Shot("08_products_late"); UIM.Close(); Sheets.Manufacturing(); yield return Shot("08_manufacturing_p0"); UIM.SetPage(UIM.Top, 1); yield return Shot("08_manufacturing_p1"); UIM.Close();
            Sheets.Research(); for (int i = 0; i < 2; i++) { UIM.SetPage(UIM.Top, i); yield return Shot("08_research_late_p" + i); } UIM.Close();
            UIM.MarketCat = 0; Sheets.Market(); for (int i = 0; i < 7; i++) { UIM.SetPage(UIM.Top, i); yield return Shot("09_market_p" + i); } UIM.MarketCat = 6; UIM.SetPage(UIM.Top, 0); UIM.RebuildTop(); yield return Shot("09_market_phone"); UIM.Close();
            Sheets.Company(0); for (int i = 0; i < 4; i++) { UIM.SetPage(UIM.Top, i); yield return Shot("10_company_p" + i); } UIM.Close();
            yield return AiBlock();
            Game.S.pendingEvent = 0; Designers.EventDialog(0); yield return Shot("11_event"); Designers.ClearOverlays(); Game.S.pendingEvent = -1;
            Designers.GameOver(); yield return Shot("12_gameover"); Designers.ClearOverlays();
            Game.Save(); Game.Load();
            Debug.Log("SMOKE done. errors=" + errors + " cash=" + Game.Money(Game.S.cash) + " products=" + Game.S.products.Count);
            Application.Quit(errors == 0 ? 0 : 3);
        }
    }
}
