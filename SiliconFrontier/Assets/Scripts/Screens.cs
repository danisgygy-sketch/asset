using System;
using System.Collections.Generic;
using UnityEngine;
using UnityEngine.UI;

namespace SF
{
    public class SheetPage { public string icon, label; public Action<RectTransform> build; }

    public class Sheet
    {
        public RectTransform root, left, content, tabRow, dots; public List<SheetPage> pages; public int page; public Action confirm; public Action<RectTransform> buildLeft;
        public bool live; public string title, icon; public ScrollRect sr; public Color accent;
    }

    // Game UI: top bar + bottom navigation stay on screen; the 3D campus is the main view; sheets open between the bars.
    public static class UIM
    {
        public static RectTransform Root, Hud; static RectTransform topBar, navBar, ticker, toastBox, starsRow; static Text txtName, txtStage, txtCash, txtRev, txtExp, txtDate, txtTicker, toastText;
        static readonly Button[] spd = new Button[4]; static readonly Image[] navInd = new Image[6]; static readonly Image[] navIco = new Image[6]; static readonly Text[] navTxt = new Text[6];
        static readonly List<Sheet> stack = new List<Sheet>(); static float toastT; public static int ActiveNav;
        public static int Speed = 1; public static readonly float[] SpeedMul = { 0, 1, 2, 4 }; public static int MarketCat, CompanySub;
        static bool flagOver; public static bool eventOpen; public static void ResetFlags() { flagOver = false; eventOpen = false; }
        public static bool ModalOpen { get { return stack.Count > 0; } }
        public const float TopH = 100, NavH = 108;
        static readonly string[] NavName = { "Overview", "Research", "Products", "Manufacturing", "Market", "Company" }; static readonly string[] NavIcon = { "star", "flask", "chip", "factory", "chart", "people" };
        public static readonly Color[] NavCol = { U.Hex("5E6E7F"), U.Hex("8B6FE0"), U.Hex("5B8DEF"), U.Hex("F2A15A"), U.Hex("42C6D5"), U.Hex("62C48C") };

        public static void Build(Canvas canvas)
        {
            Root = (RectTransform)canvas.transform; Hud = U.Obj("HUD", Root); U.Fill(Hud);
            // ---- top bar ----
            topBar = U.Img(Hud, new Color(U.Panel.r, U.Panel.g, U.Panel.b, .9f), false).rectTransform; topBar.gameObject.AddComponent<Shadow>().effectDistance = new Vector2(0, -6); topBar.anchorMin = new Vector2(0, 1); topBar.anchorMax = new Vector2(1, 1); topBar.pivot = new Vector2(.5f, 1); topBar.sizeDelta = new Vector2(0, TopH);
            var ac = U.Img(topBar, U.Ghost(.18f), false).rectTransform; ac.anchorMin = new Vector2(0, 0); ac.anchorMax = new Vector2(1, 0); ac.sizeDelta = new Vector2(0, 3); ac.anchoredPosition = Vector2.zero;
            var logo = U.Img(topBar, U.Panel2); Anchor(logo.rectTransform, 0, 1, 22, -20, 60, 60); var li = W.Icon(logo.transform, "chip", U.Accent, 36); li.rectTransform.anchorMin = li.rectTransform.anchorMax = new Vector2(.5f, .5f); li.rectTransform.sizeDelta = new Vector2(38, 38); li.rectTransform.anchoredPosition = Vector2.zero;
            txtName = U.T(topBar, "", 34, W.White, TextAnchor.MiddleLeft, FontStyle.Bold); Anchor(txtName.rectTransform, 0, 1, 96, -10, 420, 44); txtName.horizontalOverflow = HorizontalWrapMode.Overflow;
            starsRow = U.Row(topBar, 3, TextAnchor.MiddleLeft); Anchor(starsRow, 0, 1, 96, -56, 170, 30); txtStage = U.T(topBar, "", 22, U.Dim, TextAnchor.MiddleLeft, FontStyle.Bold); Anchor(txtStage.rectTransform, 0, 1, 270, -56, 250, 30); txtStage.horizontalOverflow = HorizontalWrapMode.Overflow;
            txtCash = Kpi(topBar, 540, "CASH", "coin"); txtRev = Kpi(topBar, 800, "REVENUE / MO", "chart"); txtExp = Kpi(topBar, 1060, "EXPENSES / MO", "factory");
            txtDate = U.T(topBar, "", 26, W.White, TextAnchor.MiddleRight, FontStyle.Bold); Anchor(txtDate.rectTransform, 1, 1, -705, -28, 230, 44);
            string[] si = { "pause", "play", "ff", "fff" };
            for (int i = 0; i < 4; i++) { int k = i; var b = W.RoundBtn(topBar, si[i], U.Ghost(.1f), 64, () => SetSpeed(k)); Anchor((RectTransform)b.transform, 1, 1, -(88 + 72 * (4 - i)) - 4, -18, 64, 64); spd[i] = b; }
            var gear = W.RoundBtn(topBar, "gear", U.Ghost(.1f), 64, () => { NavTo(5); SetPage(Top, 5); }); Anchor((RectTransform)gear.transform, 1, 1, -84, -18, 64, 64);
            // ---- bottom navigation ----
            navBar = U.Img(Hud, new Color(U.Panel.r, U.Panel.g, U.Panel.b, .92f), false).rectTransform; navBar.gameObject.AddComponent<Shadow>().effectDistance = new Vector2(0, 6); navBar.anchorMin = new Vector2(0, 0); navBar.anchorMax = new Vector2(1, 0); navBar.pivot = new Vector2(.5f, 0); navBar.sizeDelta = new Vector2(0, NavH);
            var h = navBar.gameObject.AddComponent<HorizontalLayoutGroup>(); h.padding = new RectOffset(60, 60, 0, 0); h.spacing = 8; h.childControlWidth = h.childControlHeight = true; h.childForceExpandWidth = h.childForceExpandHeight = true;
            for (int i = 0; i < 6; i++)
            {
                int k = i; var bi = U.Img(navBar, U.Ghost(0f), false); var b = bi.gameObject.AddComponent<Button>(); b.targetGraphic = bi; b.onClick.AddListener(() => NavTo(k));
                var cb = b.colors; cb.highlightedColor = U.Ghost(.08f); cb.pressedColor = U.Ghost(.18f); b.colors = cb;
                var ic = U.Obj("I", bi.rectTransform); ic.anchorMin = ic.anchorMax = new Vector2(.5f, .5f); ic.sizeDelta = new Vector2(46, 46); ic.anchoredPosition = new Vector2(0, 12); navIco[i] = ic.gameObject.AddComponent<Image>(); navIco[i].sprite = Ico.Get(NavIcon[i]); navIco[i].raycastTarget = false;
                navTxt[i] = U.T(bi.transform, NavName[i].ToUpper(), 22, U.Dim, TextAnchor.LowerCenter, FontStyle.Bold); var tr = navTxt[i].rectTransform; tr.anchorMin = new Vector2(0, 0); tr.anchorMax = new Vector2(1, 0); tr.pivot = new Vector2(.5f, 0); tr.sizeDelta = new Vector2(0, 34); tr.anchoredPosition = new Vector2(0, 10);
                navInd[i] = U.Img(bi.transform, NavCol[i], false); var ir = navInd[i].rectTransform; ir.anchorMin = new Vector2(.12f, 1); ir.anchorMax = new Vector2(.88f, 1); ir.pivot = new Vector2(.5f, 1); ir.sizeDelta = new Vector2(0, 6); ir.anchoredPosition = Vector2.zero;
            }
            // ---- ticker + toast ----
            ticker = U.Img(Hud, new Color(U.Panel.r, U.Panel.g, U.Panel.b, .86f)).rectTransform; Anchor(ticker, 0, 0, 24, NavH + 70, 1000, 54); txtTicker = U.T(ticker, "", 24, W.White, TextAnchor.MiddleLeft, FontStyle.Normal); U.Fill(txtTicker.rectTransform); txtTicker.rectTransform.offsetMin = new Vector2(20, 0); txtTicker.rectTransform.offsetMax = new Vector2(-20, 0); txtTicker.horizontalOverflow = HorizontalWrapMode.Overflow;
            toastBox = U.Img(Root, new Color(U.Panel.r, U.Panel.g, U.Panel.b, .98f)).rectTransform; toastBox.anchorMin = toastBox.anchorMax = new Vector2(.5f, 1); toastBox.pivot = new Vector2(.5f, 1); toastBox.sizeDelta = new Vector2(1200, 80); toastBox.anchoredPosition = new Vector2(0, -(TopH + 14));
            var tl = toastBox.gameObject.AddComponent<Outline>(); tl.effectColor = U.Ghost(.2f); tl.effectDistance = new Vector2(2, -2);
            toastText = U.T(toastBox, "", 30, W.White, TextAnchor.MiddleCenter, FontStyle.Bold); U.Fill(toastText.rectTransform); toastBox.gameObject.SetActive(false);
            Ctx.Build(Hud); Campus.OnSelect += k => { if (stack.Count == 0) Ctx.Show(k); };
            Guide.Build(Root); Game.Changed += OnChanged; Game.Toast += Toast; Game.Moment += Guide.Show; SetSpeed(1); SetNavVisual(0); SetHud(false);
        }

        static Text Kpi(RectTransform p, float x, string label, string icon)
        {
            var card = U.Img(p, U.Panel2); Anchor(card.rectTransform, 0, 1, x, -14, 244, 72);
            var ic = W.Icon(card.transform, icon, U.Accent, 38).rectTransform; ic.anchorMin = ic.anchorMax = new Vector2(0, .5f); ic.pivot = new Vector2(.5f, .5f); ic.sizeDelta = new Vector2(36, 36); ic.anchoredPosition = new Vector2(32, 0);
            var l = U.T(card.transform, label, 19, U.Dim, TextAnchor.UpperLeft, FontStyle.Bold); Anchor(l.rectTransform, 0, 1, 64, -8, 170, 24);
            var v = U.T(card.transform, "", 32, W.White, TextAnchor.MiddleLeft, FontStyle.Bold); Anchor(v.rectTransform, 0, 1, 64, -28, 176, 42); v.horizontalOverflow = HorizontalWrapMode.Overflow; return v;
        }

        static void Anchor(RectTransform r, float ax, float ay, float x, float y, float w, float h)
        {
            r.anchorMin = r.anchorMax = new Vector2(ax, ay); r.pivot = new Vector2(0, 1); r.sizeDelta = new Vector2(w, h); r.anchoredPosition = new Vector2(x, y);
            var le = r.GetComponent<LayoutElement>(); if (le != null) UnityEngine.Object.Destroy(le);
        }

        // ---------------- navigation ----------------
        public static void NavTo(int i)
        {
            CloseAll_NoRefresh(); Ctx.Hide(); Campus.Deselect(); SetNavVisual(i); SetHud(true);
            switch (i) { case 1: Sheets.Research(); break; case 2: Sheets.Products(); break; case 3: Sheets.Manufacturing(); break; case 4: Sheets.Market(); break; case 5: Sheets.Company(0); break; }
        }
        static void SetNavVisual(int i) { ActiveNav = i; for (int k = 0; k < 6; k++) { bool on = k == i; navInd[k].gameObject.SetActive(on); navIco[k].color = on ? NavCol[k] : U.Dim; navTxt[k].color = on ? W.White : U.Dim; } }
        public static void SetHud(bool on) { if (Hud != null) { ticker.gameObject.SetActive(on && stack.Count == 0); Hud.gameObject.SetActive(Game.S != null); } }
        public static void SetSpeed(int s) { Speed = s; for (int i = 0; i < 4; i++) if (spd[i] != null) { spd[i].GetComponent<Image>().color = i == s ? U.Accent : U.Ghost(.1f); spd[i].transform.GetChild(0).GetComponent<Image>().color = i == s ? Color.white : U.Txt; } }

        static void OnChanged()
        {
            if (Game.S == null) return; UpdateHud();
            var top = stack.Count > 0 ? stack[stack.Count - 1] : null; if (top != null && top.live) Rebuild(top, true); else Ctx.Refresh();
            CheckPending();
        }

        public static void CheckPending()
        {
            var S = Game.S; if (S == null) return;
            if (S.gameOver && !flagOver) { flagOver = true; Designers.GameOver(); return; }
            if (S.pendingEvent >= 0 && !eventOpen) { eventOpen = true; Designers.EventDialog(S.pendingEvent); }
        }

        public static void UpdateHud()
        {
            var S = Game.S; if (S == null || txtCash == null) return;
            txtName.text = S.company.ToUpper(); txtStage.text = K.Stage[S.stage].ToUpper();
            txtCash.text = Game.Money(S.cash); txtCash.color = S.cash < 0 ? U.Bad : S.cash < 300000 ? U.Warn : W.White;
            if (S.history.Count > 0)
            {
                var h = S.history[S.history.Count - 1]; float ex = h.cogs + h.salaries + h.rd + h.marketing + h.upkeep + h.interest + h.tax;
                txtRev.text = Game.Money(h.revenue); txtRev.color = U.Good; txtExp.text = Game.Money(ex); txtExp.color = ex > h.revenue ? U.Bad : W.White;
            }
            else { txtRev.text = "-"; txtExp.text = "-"; txtRev.color = txtExp.color = U.Dim; }
            txtDate.text = Game.DateStr().ToUpper(); string hint = Guide.Next(S); txtTicker.text = hint.Length > 0 ? "NEXT  " + hint : (S.log.Count > 0 ? S.log[0] : "");
            U.Clear(starsRow); for (int i = 0; i < 5; i++) W.Icon(starsRow, "star", i <= S.stage ? W.Yellow : U.Ghost(.2f), 28);
        }

        public static void Toast(string m) { if (toastText == null) return; toastText.text = m; toastBox.gameObject.SetActive(true); toastBox.SetAsLastSibling(); toastT = 3.6f; }
        public static void Tick(float dt) { if (toastT > 0 && (toastT -= dt) <= 0 && toastBox != null) toastBox.gameObject.SetActive(false); Ctx.Tick(dt); Guide.Tick(dt); }

        // ---------------- sheets ----------------
        static Color AccentFor(string title)
        {
            switch (title.ToLower()) { case "research": case "custom research": return NavCol[1]; case "products": case "design": return NavCol[2]; case "manufacturing": return NavCol[3]; case "market": return NavCol[4]; case "company": return NavCol[5]; }
            return U.Accent;
        }

        public static Sheet OpenSheet(string title, string icon, Action<RectTransform> buildLeft, List<SheetPage> pages, Action confirm = null, bool live = false)
        {
            var s = new Sheet { title = title, icon = icon, buildLeft = buildLeft, pages = pages, confirm = confirm, live = live, accent = AccentFor(title) };
            Ctx.Hide(); var root = U.Img(Root, new Color(.9f, .94f, .98f, .5f), false); s.root = root.rectTransform; s.root.anchorMin = Vector2.zero; s.root.anchorMax = Vector2.one; s.root.offsetMin = new Vector2(0, NavH); s.root.offsetMax = new Vector2(0, -TopH); root.raycastTarget = true;
            var panel = U.Obj("Panel", s.root); panel.anchorMin = Vector2.zero; panel.anchorMax = Vector2.one; panel.offsetMin = new Vector2(28, 18); panel.offsetMax = new Vector2(-28, -18);
            var left = U.Img(panel, W.Glass); var lr = left.rectTransform; lr.anchorMin = Vector2.zero; lr.anchorMax = new Vector2(0, 1); lr.pivot = new Vector2(0, .5f); lr.offsetMin = Vector2.zero; lr.offsetMax = new Vector2(600, 0);
            var head = U.Row(lr, 14, TextAnchor.MiddleLeft); head.anchorMin = new Vector2(0, 1); head.anchorMax = new Vector2(1, 1); head.pivot = new Vector2(.5f, 1); head.offsetMin = new Vector2(24, -100); head.offsetMax = new Vector2(-24, -14);
            W.Icon(head, icon, s.accent, 58); var tt = W.Label(head, title, 40, W.White); U.LE(tt, -1, -1, 1);
            var body = U.Obj("LeftBody", lr); body.anchorMin = Vector2.zero; body.anchorMax = Vector2.one; body.offsetMin = new Vector2(24, 20); body.offsetMax = new Vector2(-24, -112); s.left = body;
            var vl = body.gameObject.AddComponent<VerticalLayoutGroup>(); vl.spacing = 10; vl.childControlWidth = vl.childControlHeight = true; vl.childForceExpandWidth = true; vl.childForceExpandHeight = false;
            var right = W.Blueprint(panel); var rr = right.rectTransform; rr.anchorMin = Vector2.zero; rr.anchorMax = Vector2.one; rr.offsetMin = new Vector2(616, 0); rr.offsetMax = Vector2.zero;
            var sc = U.Obj("ScrollHolder", rr); sc.anchorMin = Vector2.zero; sc.anchorMax = Vector2.one; sc.offsetMin = new Vector2(16, pages.Count > 1 || confirm != null ? 160 : 16); sc.offsetMax = new Vector2(-16, -86);
            s.sr = U.Scroll(sc, out s.content); var cv = s.content.GetComponent<VerticalLayoutGroup>(); cv.padding = new RectOffset(14, 14, 8, 24); cv.spacing = 14;
            s.tabRow = U.Row(rr, 12, TextAnchor.MiddleCenter); s.tabRow.anchorMin = new Vector2(0, 0); s.tabRow.anchorMax = new Vector2(1, 0); s.tabRow.pivot = new Vector2(.5f, 0); s.tabRow.offsetMin = new Vector2(20, 14); s.tabRow.offsetMax = new Vector2(-190, 148);
            s.dots = U.Row(rr, 10, TextAnchor.MiddleRight); s.dots.anchorMin = new Vector2(.5f, 1); s.dots.anchorMax = new Vector2(1, 1); s.dots.pivot = new Vector2(1, 1); s.dots.offsetMin = new Vector2(0, -78); s.dots.offsetMax = new Vector2(-100, -24);
            var close = W.RoundBtn(rr, "close", U.Ghost(.16f), 66, () => Close()); Anchor((RectTransform)close.transform, 1, 1, -84, -14, 66, 66);
            if (confirm != null) { var ck = W.RoundBtn(rr, "check", U.Good, 118, () => s.confirm(), Color.white); Anchor((RectTransform)ck.transform, 1, 0, -148, 142, 118, 118); }
            stack.Add(s); ticker.gameObject.SetActive(false); Rebuild(s, false); return s;
        }

        public static void Rebuild(Sheet s, bool keepScroll)
        {
            float y = keepScroll ? s.content.anchoredPosition.y : 0;
            U.Clear(s.left); if (s.buildLeft != null) s.buildLeft(s.left);
            BuildTabs(s); PageContent(s); LayoutRebuilder.ForceRebuildLayoutImmediate(s.content); s.content.anchoredPosition = new Vector2(0, Mathf.Min(y, Mathf.Max(0, s.content.sizeDelta.y - 300)));
        }
        public static void RebuildTop() { if (stack.Count > 0) Rebuild(stack[stack.Count - 1], true); }
        public static Sheet Top { get { return stack.Count > 0 ? stack[stack.Count - 1] : null; } }

        static void BuildTabs(Sheet s)
        {
            U.Clear(s.tabRow); U.Clear(s.dots);
            if (s.pages.Count > 1)
                for (int i = 0; i < s.pages.Count; i++) { int k = i; W.Tile(s.tabRow, s.pages[i].icon, s.pages[i].label.ToUpper(), i == s.page, () => SetPage(s, k), 165, 130, null, s.accent); }
            if (s.pages.Count > 1)
                for (int i = 0; i < s.pages.Count; i++) { var c = U.Img(s.dots, i == s.page ? s.accent : U.Ghost(.22f)); U.LE(c.rectTransform, 42, 42, 0); var n = U.T(c.transform, (i + 1).ToString(), 24, i == s.page ? U.Panel : W.White, TextAnchor.MiddleCenter, FontStyle.Bold); U.Fill(n.rectTransform); }
        }

        static void PageContent(Sheet s) { U.Clear(s.content); if (s.pages.Count > 0) s.pages[Mathf.Clamp(s.page, 0, s.pages.Count - 1)].build(s.content); }
        public static void SetPage(Sheet s, int i) { if (s == null) return; s.page = i; s.sr.verticalNormalizedPosition = 1; BuildTabs(s); PageContent(s); LayoutRebuilder.ForceRebuildLayoutImmediate(s.content); s.content.anchoredPosition = Vector2.zero; }

        public static void Close()
        {
            Sfx.Play("back");
            if (stack.Count == 0) return; var s = stack[stack.Count - 1]; stack.RemoveAt(stack.Count - 1); UnityEngine.Object.Destroy(s.root.gameObject);
            if (stack.Count == 0) { if (Game.S == null) Designers.TitleScreen(); else { SetNavVisual(0); SetHud(true); UpdateHud(); } }
        }
        public static void CloseAll_NoRefresh() { while (stack.Count > 0) { var s = stack[stack.Count - 1]; stack.RemoveAt(stack.Count - 1); UnityEngine.Object.Destroy(s.root.gameObject); } }
        public static void CloseAll() { CloseAll_NoRefresh(); if (Game.S != null) { SetNavVisual(0); SetHud(true); UpdateHud(); } }
    }
}
