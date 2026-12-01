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
        public bool live; public string title, icon; public ScrollRect sr;
    }

    // Landscape game UI: HUD over the 3D office, floating building markers, and blueprint "sheets".
    public static class UIM
    {
        public static RectTransform Root; static RectTransform hud, markerLayer, toastBox, newsPill, starsRow; static Text txtCash, txtProfit, txtDate, txtCompany, txtNews, toastText;
        static readonly Button[] spd = new Button[4]; static readonly List<Sheet> stack = new List<Sheet>(); static float toastT;
        static readonly Dictionary<string, RectTransform> markers = new Dictionary<string, RectTransform>(); static readonly Dictionary<string, GameObject> badges = new Dictionary<string, GameObject>();
        public static int Speed = 1; public static readonly float[] SpeedMul = { 0, 1, 2, 4 }; public static int MarketCat, CompanySub;
        static bool flagOver; public static bool eventOpen; public static void ResetFlags() { flagOver = false; eventOpen = false; }
        public static bool ModalOpen { get { return stack.Count > 0; } }

        public static void Build(Canvas canvas)
        {
            Root = (RectTransform)canvas.transform;
            markerLayer = U.Obj("Markers", Root); U.Fill(markerLayer);
            hud = U.Obj("HUD", Root); U.Fill(hud);
            var top = U.Img(hud, new Color(.03f, .06f, .12f, .82f), false).rectTransform; top.anchorMin = new Vector2(0, 1); top.anchorMax = new Vector2(1, 1); top.pivot = new Vector2(.5f, 1); top.sizeDelta = new Vector2(0, 100);
            var coin = W.Icon(top, "coin", W.Yellow, 62); Anchor(coin.rectTransform, 0, 1, 24, -19, 62, 62);
            txtCash = U.T(top, "", 50, W.White, TextAnchor.MiddleLeft, FontStyle.Bold); Anchor(txtCash.rectTransform, 0, 1, 100, -8, 420, 62);
            txtProfit = U.T(top, "", 26, U.Dim, TextAnchor.MiddleLeft, FontStyle.Bold); Anchor(txtProfit.rectTransform, 0, 1, 104, -62, 560, 34);
            txtCompany = U.T(top, "", 26, U.Dim, TextAnchor.MiddleCenter, FontStyle.Bold); Anchor(txtCompany.rectTransform, .5f, 1, -300, -64, 600, 34);
            starsRow = U.Row(top, 6, TextAnchor.MiddleCenter); Anchor(starsRow, .5f, 1, -200, -8, 400, 56);
            txtDate = U.T(top, "", 28, W.White, TextAnchor.MiddleRight, FontStyle.Bold); Anchor(txtDate.rectTransform, 1, 1, -820, -28, 290, 44);
            string[] si = { "pause", "play", "ff", "fff" };
            for (int i = 0; i < 4; i++) { int k = i; var b = W.RoundBtn(top, si[i], new Color(1, 1, 1, .14f), 68, () => SetSpeed(k)); Anchor((RectTransform)b.transform, 1, .5f, -(24 + 78 * (5 - i)) + 80 - 80, -34, 68, 68); spd[i] = b; }
            var gear = W.RoundBtn(top, "gear", new Color(1, 1, 1, .14f), 68, () => Sheets.Company(3)); Anchor((RectTransform)gear.transform, 1, .5f, -92, -34, 68, 68);
            // markers: floating game-style entry points over the 3D buildings
            AddMarker("lab", "flask", "RESEARCH", () => Sheets.Research()); AddMarker("hq", "building", "COMPANY", () => Sheets.Company(0));
            AddMarker("factory", "factory", "PRODUCTS", () => Sheets.Products()); AddMarker("market", "chart", "MARKET", () => Sheets.Market());
            AddMarker("stand", "chip", "DESIGN", () => Designers.ProductDesigner(Game.NewProduct(0), true));
            newsPill = U.Img(hud, new Color(.03f, .06f, .12f, .78f)).rectTransform; Anchor(newsPill, 0, 0, 24, 24, 1100, 60); txtNews = U.T(newsPill, "", 26, W.White, TextAnchor.MiddleLeft, FontStyle.Normal); U.Fill(txtNews.rectTransform); txtNews.rectTransform.offsetMin = new Vector2(22, 0); txtNews.rectTransform.offsetMax = new Vector2(-22, 0); txtNews.horizontalOverflow = HorizontalWrapMode.Overflow;
            toastBox = U.Img(Root, new Color(.02f, .05f, .1f, .96f)).rectTransform; toastBox.anchorMin = toastBox.anchorMax = new Vector2(.5f, 1); toastBox.pivot = new Vector2(.5f, 1); toastBox.sizeDelta = new Vector2(1100, 84); toastBox.anchoredPosition = new Vector2(0, -116);
            toastText = U.T(toastBox, "", 30, W.White, TextAnchor.MiddleCenter, FontStyle.Bold); U.Fill(toastText.rectTransform); toastBox.gameObject.SetActive(false);
            Game.Changed += OnChanged; Game.Toast += Toast; SetSpeed(1); SetHud(false);
        }

        static void Anchor(RectTransform r, float ax, float ay, float x, float y, float w, float h)
        {
            r.anchorMin = r.anchorMax = new Vector2(ax, ay); r.pivot = new Vector2(0, 1); r.sizeDelta = new Vector2(w, h); r.anchoredPosition = new Vector2(x, y);
            var le = r.GetComponent<LayoutElement>(); if (le != null) UnityEngine.Object.Destroy(le);
        }

        static void AddMarker(string key, string icon, string label, Action on)
        {
            var r = U.Obj("Marker", markerLayer); r.sizeDelta = new Vector2(150, 150); r.anchorMin = r.anchorMax = new Vector2(.5f, .5f);
            var bg = U.Img(r, new Color(.1f, .45f, .95f, .95f)); var br = bg.rectTransform; br.anchorMin = br.anchorMax = new Vector2(.5f, .5f); br.sizeDelta = new Vector2(112, 112);
            var o = bg.gameObject.AddComponent<Outline>(); o.effectColor = new Color(1, 1, 1, .9f); o.effectDistance = new Vector2(4, -4);
            var b = bg.gameObject.AddComponent<Button>(); b.targetGraphic = bg; b.onClick.AddListener(() => on());
            var ic = U.Obj("I", br); U.Fill(ic); ic.offsetMin = new Vector2(24, 24); ic.offsetMax = new Vector2(-24, -24); var ii = ic.gameObject.AddComponent<Image>(); ii.sprite = Ico.Get(icon); ii.raycastTarget = false;
            var t = U.T(r, label, 22, W.White, TextAnchor.UpperCenter, FontStyle.Bold); var tr = t.rectTransform; tr.anchorMin = tr.anchorMax = new Vector2(.5f, .5f); tr.sizeDelta = new Vector2(220, 30); tr.anchoredPosition = new Vector2(0, -78);
            var shadow = t.gameObject.AddComponent<Shadow>(); shadow.effectColor = new Color(0, 0, 0, .9f);
            var bd = U.Img(br, U.Bad); var bdr = bd.rectTransform; bdr.anchorMin = bdr.anchorMax = new Vector2(1, 1); bdr.sizeDelta = new Vector2(40, 40); bdr.anchoredPosition = new Vector2(-4, -4);
            var bt = U.T(bd.transform, "!", 28, Color.white, TextAnchor.MiddleCenter, FontStyle.Bold); U.Fill(bt.rectTransform); bd.gameObject.SetActive(false);
            markers[key] = r; badges[key] = bd.gameObject;
        }

        public static void SetHud(bool on) { hud.gameObject.SetActive(on); markerLayer.gameObject.SetActive(on); }
        public static void SetSpeed(int s) { Speed = s; for (int i = 0; i < 4; i++) if (spd[i] != null) spd[i].GetComponent<Image>().color = i == s ? W.Yellow : new Color(1, 1, 1, .14f); for (int i = 0; i < 4; i++) if (spd[i] != null) spd[i].transform.GetChild(0).GetComponent<Image>().color = i == s ? U.Hex("0B1220") : Color.white; }

        static void OnChanged()
        {
            if (Game.S == null) return; UpdateHud();
            var top = stack.Count > 0 ? stack[stack.Count - 1] : null; if (top != null && top.live) Rebuild(top, true);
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
            txtCash.text = Game.Money(S.cash); txtCash.color = S.cash < 0 ? U.Bad : S.cash < 300000 ? U.Warn : W.White;
            float lp = S.history.Count > 0 ? S.history[S.history.Count - 1].profit : 0;
            txtProfit.text = (lp >= 0 ? "<color=#4ADE80>+" : "<color=#F87171>") + Game.Money(lp) + "/mo</color>   <color=#8FA0BF>value " + Game.Money(S.valuation) + "</color>";
            txtCompany.text = S.company.ToUpper() + " · " + K.Stage[S.stage].ToUpper(); txtDate.text = Game.DateStr().ToUpper();
            U.Clear(starsRow); for (int i = 0; i < 5; i++) W.Icon(starsRow, "star", i <= S.stage ? W.Yellow : new Color(1, 1, 1, .18f), 50);
            txtNews.text = S.log.Count > 0 ? S.log[0] : "";
            bool idle = S.staff.Exists(e => e.dept == 0 && e.busy < 0) || S.projects.Count == 0;
            SetBadge("lab", idle); SetBadge("stand", S.products.Exists(p => p.state == (int)PState.Testing));
            SetBadge("factory", S.products.Exists(p => p.state == (int)PState.OnMarket && p.shortfall > 1)); SetBadge("market", S.deals.Exists(d => !d.active) || S.licenses.Exists(l => l.kind != 2));
            SetBadge("hq", S.cash < 0 || S.candidates.Count > 0 && S.staff.Count < 4);
        }
        static void SetBadge(string k, bool on) { if (badges.ContainsKey(k)) badges[k].SetActive(on); }

        public static void Toast(string m) { if (toastText == null) return; toastText.text = m; toastBox.gameObject.SetActive(true); toastBox.SetAsLastSibling(); toastT = 3.4f; }

        public static void Tick(float dt)
        {
            if (toastT > 0 && (toastT -= dt) <= 0 && toastBox != null) toastBox.gameObject.SetActive(false);
            if (Game.S != null && stack.Count == 0 && markerLayer != null && markerLayer.gameObject.activeSelf)
                foreach (var kv in markers)
                {
                    var p = Showcase.Anchor(kv.Key); if (p == null) continue; var cam = Showcase.MainCam; if (cam == null) continue;
                    Vector3 sp = cam.WorldToScreenPoint(p.position); Vector2 lp; RectTransformUtility.ScreenPointToLocalPointInRectangle(Root, sp, null, out lp);
                    kv.Value.anchoredPosition = lp + new Vector2(0, 30); kv.Value.gameObject.SetActive(sp.z > 0);
                }
        }

        // ---------- sheets ----------
        public static Sheet OpenSheet(string title, string icon, Action<RectTransform> buildLeft, List<SheetPage> pages, Action confirm = null, bool live = false)
        {
            var s = new Sheet { title = title, icon = icon, buildLeft = buildLeft, pages = pages, confirm = confirm, live = live };
            var root = U.Img(Root, new Color(0, 0, 0, .62f), false); s.root = root.rectTransform; U.Fill(s.root); root.raycastTarget = true;
            var panel = U.Obj("Panel", s.root); panel.anchorMin = Vector2.zero; panel.anchorMax = Vector2.one; panel.offsetMin = new Vector2(40, 34); panel.offsetMax = new Vector2(-40, -34);
            var left = U.Img(panel, W.Glass); var lr = left.rectTransform; lr.anchorMin = Vector2.zero; lr.anchorMax = new Vector2(0, 1); lr.pivot = new Vector2(0, .5f); lr.sizeDelta = new Vector2(640, 0); lr.offsetMin = Vector2.zero; lr.offsetMax = new Vector2(640, 0);
            var head = U.Row(lr, 14, TextAnchor.MiddleLeft); head.anchorMin = new Vector2(0, 1); head.anchorMax = new Vector2(1, 1); head.pivot = new Vector2(.5f, 1); head.offsetMin = new Vector2(26, -110); head.offsetMax = new Vector2(-26, -20);
            W.Icon(head, icon, W.Yellow, 64); var tt = W.Label(head, title.ToUpper(), 42, W.White); U.LE(tt, -1, -1, 1);
            var body = U.Obj("LeftBody", lr); body.anchorMin = Vector2.zero; body.anchorMax = Vector2.one; body.offsetMin = new Vector2(26, 26); body.offsetMax = new Vector2(-26, -126); s.left = body;
            var vl = body.gameObject.AddComponent<VerticalLayoutGroup>(); vl.spacing = 12; vl.childControlWidth = vl.childControlHeight = true; vl.childForceExpandWidth = true; vl.childForceExpandHeight = false;
            var right = W.Blueprint(panel); var rr = right.rectTransform; rr.anchorMin = Vector2.zero; rr.anchorMax = Vector2.one; rr.offsetMin = new Vector2(660, 0); rr.offsetMax = Vector2.zero;
            var sc = U.Obj("ScrollHolder", rr); sc.anchorMin = Vector2.zero; sc.anchorMax = Vector2.one; sc.offsetMin = new Vector2(20, 190); sc.offsetMax = new Vector2(-20, -100);
            s.sr = U.Scroll(sc, out s.content); var cv = s.content.GetComponent<VerticalLayoutGroup>(); cv.padding = new RectOffset(16, 16, 10, 30); cv.spacing = 14;
            s.tabRow = U.Row(rr, 14, TextAnchor.MiddleCenter); s.tabRow.anchorMin = new Vector2(0, 0); s.tabRow.anchorMax = new Vector2(1, 0); s.tabRow.pivot = new Vector2(.5f, 0); s.tabRow.offsetMin = new Vector2(30, 24); s.tabRow.offsetMax = new Vector2(-250, 190);
            s.dots = U.Row(rr, 12, TextAnchor.MiddleRight); s.dots.anchorMin = new Vector2(.5f, 1); s.dots.anchorMax = new Vector2(1, 1); s.dots.pivot = new Vector2(1, 1); s.dots.offsetMin = new Vector2(0, -90); s.dots.offsetMax = new Vector2(-110, -26);
            var close = W.RoundBtn(rr, "close", new Color(1, 1, 1, .2f), 72, () => Close()); var cr = (RectTransform)close.transform; Anchor(cr, 1, 1, -92, -18, 72, 72);
            if (confirm != null) { var ck = W.RoundBtn(rr, "check", U.Hex("22C55E"), 128, () => s.confirm()); Anchor((RectTransform)ck.transform, 1, 0, -158, 150, 128, 128); }
            stack.Add(s); SetHud(false); Rebuild(s, false); return s;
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
                for (int i = 0; i < s.pages.Count; i++) { int k = i; W.Tile(s.tabRow, s.pages[i].icon, s.pages[i].label.ToUpper(), i == s.page, () => SetPage(s, k), 170, 150); }
            if (s.pages.Count > 1) for (int i = 0; i < s.pages.Count; i++) { var d = W.Icon(s.dots, "plus", Color.clear, 0); UnityEngine.Object.Destroy(d.gameObject); var c = U.Img(s.dots, i == s.page ? Color.white : new Color(1, 1, 1, .3f)); U.LE(c.rectTransform, 44, 44, 0); var n = U.T(c.transform, (i + 1).ToString(), 26, i == s.page ? U.Hex("123E8C") : Color.white, TextAnchor.MiddleCenter, FontStyle.Bold); U.Fill(n.rectTransform); }
        }

        static void PageContent(Sheet s)
        {
            U.Clear(s.content); if (s.pages.Count > 0) s.pages[Mathf.Clamp(s.page, 0, s.pages.Count - 1)].build(s.content);
        }

        public static void SetPage(Sheet s, int i) { s.page = i; s.sr.verticalNormalizedPosition = 1; BuildTabs(s); PageContent(s); LayoutRebuilder.ForceRebuildLayoutImmediate(s.content); s.content.anchoredPosition = Vector2.zero; }

        public static void Close()
        {
            if (stack.Count == 0) return; var s = stack[stack.Count - 1]; stack.RemoveAt(stack.Count - 1); UnityEngine.Object.Destroy(s.root.gameObject);
            if (stack.Count == 0) { if (Game.S == null) Designers.TitleScreen(); else { SetHud(true); UpdateHud(); } }
        }
        public static void CloseAll_NoRefresh() { while (stack.Count > 0) { var s = stack[stack.Count - 1]; stack.RemoveAt(stack.Count - 1); UnityEngine.Object.Destroy(s.root.gameObject); } }
        public static void CloseAll() { CloseAll_NoRefresh(); if (Game.S != null) { SetHud(true); UpdateHud(); } }
    }
}
