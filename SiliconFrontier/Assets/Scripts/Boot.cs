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
            Application.targetFrameRate = 60; QualitySettings.vSyncCount = 0; Screen.orientation = ScreenOrientation.Portrait; Screen.sleepTimeout = SleepTimeout.NeverSleep;
            var cg = new GameObject("Camera"); cg.tag = "MainCamera"; var cam = cg.AddComponent<Camera>(); cam.clearFlags = CameraClearFlags.SolidColor; cam.backgroundColor = U.Bg; cam.cullingMask = 0; cam.depth = -10;
            var cv = new GameObject("Canvas"); var canvas = cv.AddComponent<Canvas>(); canvas.renderMode = RenderMode.ScreenSpaceOverlay;
            var sc = cv.AddComponent<CanvasScaler>(); sc.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize; sc.referenceResolution = new Vector2(1080, 1920); sc.screenMatchMode = CanvasScaler.ScreenMatchMode.MatchWidthOrHeight; sc.matchWidthOrHeight = .5f;
            cv.AddComponent<GraphicRaycaster>();
            var es = new GameObject("EventSystem"); es.AddComponent<EventSystem>(); es.AddComponent<InputSystemUIInputModule>().AssignDefaultActions();
            Showcase.Init(); UIM.Build(canvas);
            smoke = Array.IndexOf(Environment.GetCommandLineArgs(), "-sfsmoke") >= 0; if (smoke) { Application.runInBackground = true; Debug.Log("SMOKE boot ok"); }
            if (smoke) StartCoroutine(Smoke()); else Dialogs.TitleScreen();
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

        IEnumerator Shot(string name)
        {
            yield return null; yield return new WaitForEndOfFrame();
            string dir = Environment.GetEnvironmentVariable("SF_SHOTS"); if (string.IsNullOrEmpty(dir)) yield break;
            System.IO.Directory.CreateDirectory(dir); ScreenCapture.CaptureScreenshot(System.IO.Path.Combine(dir, name + ".png")); yield return null; yield return null;
        }

        // ---- headless smoke test: drives the real UI code paths in a built player ----
        IEnumerator Smoke()
        {
            int errors = 0; Application.logMessageReceived += (c, s, t) => { if (t == LogType.Error || t == LogType.Exception) { errors++; Debug.Log("SMOKE-ERR " + c + "\n" + s); } };
            yield return null; Debug.Log("SMOKE coroutine running");
            Dialogs.NewGame(); yield return null; UIM.CloseAll_NoRefresh(); Game.NewGame("Smoke Co", 0, 0, 1); UIM.UpdateHud(); UIM.ShowTab(0); yield return null;
            for (int t = 0; t < 5; t++) { UIM.ShowTab(t); yield return Shot("01_tab" + t); }
            // research designer: tweak + start
            var d = Game.NewDraft(0); d.team.Add(Game.S.staff.Find(e => e.dept == 0).id); Dialogs.ResearchDesigner(d); yield return null;
            d.approaches = (1 << (int)Approach.Theory) | (1 << (int)Approach.AiSim) | (1 << (int)Approach.Reverse); UIM.RebuildTop(); yield return null;
            d.approaches = 1 << (int)Approach.Theory; UIM.RebuildTop(); yield return Shot("02_research_designer"); UIM.CloseAll(); yield return null;
            Debug.Log("SMOKE research start: " + (Game.StartResearch(d) ?? "ok"));
            // every product category through the designer
            for (int c = 0; c < 9; c++) { var p = Game.NewProduct(c); Dialogs.ProductDesigner(p, true); if (c == 0 || c == 1 || c == 6 || c == 7) yield return Shot("03_design_cat" + c); else yield return null; UIM.CloseAll(); yield return null; if (c == 0 || c == 2 || c == 6) Game.StartDev(p); }
            UIM.ShowTab(2); yield return null;
            // advance 3 years with UI rebuilds each month
            for (int day = 0; day < 1080; day++)
            {
                Game.AdvanceDay(); if (Game.S.pendingEvent >= 0) { Dialogs.EventDialog(Game.S.pendingEvent); yield return null; Events.Choose(Game.S, Game.S.pendingEvent, 0); UIM.eventOpen = false; Dialogs.ClearOverlays(); }
                foreach (var p in Game.S.products.ToArray()) if (p.state == (int)PState.Testing) { Dialogs.LaunchDialog(p); yield return Shot("04_launch_" + p.id); UIM.CloseAll(); Game.Launch(p, Mathf.Round(Mathf.Max(p.st.cost * 1.3f, Calc.PriceRef(p.cat, 1) * Mathf.Pow(p.st.perf / Calc.PerfRef(1, Calc.Yrs(Game.S)), .8f) * .95f)), 1000, 50000); }
                if (day % 30 == 0) { UIM.ShowTab((day / 30) % 5); Showcase.Rebuild(); if (day == 360 || day == 720) yield return Shot("05_day" + day + "_tab" + ((day / 30) % 5)); else yield return null; }
            }
            Dialogs.ClearOverlays(); for (int t = 0; t < 5; t++) { UIM.ShowTab(t); yield return Shot("07_late_tab" + t); }
            for (int sub = 1; sub < 4; sub++) { UIM.CompanySub = sub; UIM.ShowTab(4); yield return Shot("08_company_sub" + sub); }
            UIM.MarketCat = 6; UIM.ShowTab(3); yield return Shot("09_market_phone");
            Dialogs.GameOver(); yield return Shot("06_gameover"); Game.Save(); Game.Load(); UIM.ShowTab(4); yield return null;
            Debug.Log("SMOKE done. errors=" + errors + " cash=" + Game.Money(Game.S.cash) + " products=" + Game.S.products.Count);
            Application.Quit(errors == 0 ? 0 : 3);
        }
    }
}
