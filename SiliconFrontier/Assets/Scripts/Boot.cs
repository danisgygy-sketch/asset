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
        float acc; bool smoke;

        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
        static void Init() { if (FindFirstObjectByType<Boot>() == null) new GameObject("SiliconFrontier").AddComponent<Boot>(); }

        void Awake()
        {
            DontDestroyOnLoad(gameObject);
            Application.targetFrameRate = 60; QualitySettings.vSyncCount = 0; Screen.sleepTimeout = SleepTimeout.NeverSleep;
            Screen.autorotateToPortrait = Screen.autorotateToPortraitUpsideDown = false; Screen.autorotateToLandscapeLeft = Screen.autorotateToLandscapeRight = true; Screen.orientation = ScreenOrientation.AutoRotation;
            var cv = new GameObject("Canvas"); var canvas = cv.AddComponent<Canvas>(); canvas.renderMode = RenderMode.ScreenSpaceOverlay;
            var sc = cv.AddComponent<CanvasScaler>(); sc.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize; sc.referenceResolution = new Vector2(1920, 1080); sc.screenMatchMode = CanvasScaler.ScreenMatchMode.MatchWidthOrHeight; sc.matchWidthOrHeight = .5f;
            cv.AddComponent<GraphicRaycaster>();
            var es = new GameObject("EventSystem"); es.AddComponent<EventSystem>(); es.AddComponent<InputSystemUIInputModule>().AssignDefaultActions();
            Showcase.Init(); UIM.Build(canvas);
            smoke = Array.IndexOf(Environment.GetCommandLineArgs(), "-sfsmoke") >= 0;
            if (smoke) { Application.runInBackground = true; Debug.Log("SMOKE boot ok"); StartCoroutine(Smoke()); } else Designers.TitleScreen();
        }

        void Update()
        {
            UIM.Tick(Time.unscaledDeltaTime);
            if (Keyboard.current != null && Keyboard.current.escapeKey.wasPressedThisFrame) UIM.Close();
            if (Game.S == null || UIM.ModalOpen || UIM.Speed == 0 || smoke) return;
            acc += Time.unscaledDeltaTime * UIM.SpeedMul[UIM.Speed];
            int n = 0; while (acc >= .5f && n++ < 8) { acc -= .5f; Game.AdvanceDay(); UIM.UpdateHud(); }
            if (n > 0) UIM.CheckPending();
        }

        void OnApplicationPause(bool p) { if (p && Game.S != null && !Game.S.gameOver) Game.Save(); }
        void OnApplicationQuit() { if (Game.S != null && !smoke && !Game.S.gameOver) Game.Save(); }

        // ---- headless smoke test: drives the real UI in a built player and takes screenshots ----
        IEnumerator Shot(string name)
        {
            yield return null; yield return null; yield return new WaitForEndOfFrame();
            string dir = Environment.GetEnvironmentVariable("SF_SHOTS"); if (string.IsNullOrEmpty(dir)) yield break;
            System.IO.Directory.CreateDirectory(dir); ScreenCapture.CaptureScreenshot(System.IO.Path.Combine(dir, name + ".png")); yield return null; yield return null;
        }

        IEnumerator Smoke()
        {
            int errors = 0; Application.logMessageReceived += (c, s, t) => { if (t == LogType.Error || t == LogType.Exception) { errors++; Debug.Log("SMOKE-ERR " + c + "\n" + s); } };
            yield return null; Designers.TitleScreen(); yield return Shot("00_title");
            Designers.NewGame(); yield return Shot("00_newgame");
            Designers.ClearOverlays(); Game.NewGame("Smoke Co", 0, 0, 1); UIM.ResetFlags(); UIM.SetHud(true); UIM.UpdateHud(); yield return Shot("01_hub");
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
            // simulate 3 years, launching products as they finish
            for (int day = 0; day < 1080; day++)
            {
                Game.AdvanceDay(); if (Game.S.pendingEvent >= 0) { Events.Choose(Game.S, Game.S.pendingEvent, 0); UIM.eventOpen = false; }
                foreach (var p in Game.S.products.ToArray()) if (p.state == (int)PState.Testing) { Designers.LaunchDialog(p); yield return Shot("06_launch_" + p.cat); Designers.ClearOverlays(); Game.Launch(p, Mathf.Round(Mathf.Max(p.st.cost * 1.3f, Calc.PriceRef(p.cat, 1) * Mathf.Pow(p.st.perf / Calc.PerfRef(1, Calc.Yrs(Game.S)), .8f) * .95f)), 1000, 50000); }
                if (day % 90 == 0) { Showcase.Rebuild(); UIM.UpdateHud(); yield return null; }
            }
            UIM.UpdateHud(); Showcase.Rebuild(); yield return Shot("07_hub_late");
            Sheets.Products(); yield return Shot("08_products_late"); UIM.Close();
            Sheets.Research(); for (int i = 0; i < 2; i++) { UIM.SetPage(UIM.Top, i); yield return Shot("08_research_late_p" + i); } UIM.Close();
            UIM.MarketCat = 0; Sheets.Market(); for (int i = 0; i < 4; i++) { UIM.SetPage(UIM.Top, i); yield return Shot("09_market_p" + i); } UIM.MarketCat = 6; UIM.SetPage(UIM.Top, 0); UIM.RebuildTop(); yield return Shot("09_market_phone"); UIM.Close();
            Sheets.Company(0); for (int i = 0; i < 4; i++) { UIM.SetPage(UIM.Top, i); yield return Shot("10_company_p" + i); } UIM.Close();
            Game.S.pendingEvent = 0; Designers.EventDialog(0); yield return Shot("11_event"); Designers.ClearOverlays(); Game.S.pendingEvent = -1;
            Designers.GameOver(); yield return Shot("12_gameover"); Designers.ClearOverlays();
            Game.Save(); Game.Load();
            Debug.Log("SMOKE done. errors=" + errors + " cash=" + Game.Money(Game.S.cash) + " products=" + Game.S.products.Count);
            Application.Quit(errors == 0 ? 0 : 3);
        }
    }
}
