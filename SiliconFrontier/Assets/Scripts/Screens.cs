using System;
using System.Collections.Generic;
using UnityEngine;
using UnityEngine.UI;

namespace SF
{
    public class ModalView { public RectTransform root, content; public ScrollRect sr; public Action<RectTransform> build; public string title; public Text titleText; }

    public static class UIM
    {
        public static RectTransform Root;
        static RectTransform area, navRow, toastBox; static Text txtCompany, txtDate, txtCash, txtProfit, toastText; static Button[] navBtns = new Button[5], spdBtns = new Button[4];
        static RectTransform content; static ScrollRect scroll; static int tab;
        static readonly List<ModalView> stack = new List<ModalView>(); static float toastT;
        public static int Speed = 1; public static readonly float[] SpeedMul = { 0, 1, 2, 4 };
        public static int MarketCat, CompanySub; static readonly string[] Tabs = { "Home", "Research", "Products", "Market", "Company" };

        public static void Build(Canvas canvas)
        {
            Root = (RectTransform)canvas.transform;
            var bg = U.Img(Root, U.Bg, false); U.Fill(bg.rectTransform);
            // top bar
            var top = U.Img(Root, U.Panel, false).rectTransform; top.anchorMin = new Vector2(0, 1); top.anchorMax = new Vector2(1, 1); top.pivot = new Vector2(.5f, 1); top.sizeDelta = new Vector2(0, 190);
            txtCompany = U.T(top, "", 30, U.Dim); Place(txtCompany.rectTransform, 24, -14, 600, 40);
            txtDate = U.T(top, "", 28, U.Dim, TextAnchor.UpperRight); Place(txtDate.rectTransform, 0, -14, 520, 40, true);
            txtCash = U.T(top, "", 46, U.Txt, TextAnchor.UpperLeft, FontStyle.Bold); Place(txtCash.rectTransform, 24, -52, 600, 60);
            txtProfit = U.T(top, "", 27, U.Dim); Place(txtProfit.rectTransform, 24, -114, 600, 40);
            string[] sl = { "||", ">", ">>", ">>>" };
            for (int i = 0; i < 4; i++)
            {
                int k = i; var b = U.Btn(top, sl[i], () => SetSpeed(k), U.Panel2, 30, 84);
                var r = (RectTransform)b.transform; r.anchorMin = r.anchorMax = new Vector2(1, 0); r.pivot = new Vector2(1, 0); r.sizeDelta = new Vector2(104, 74); r.anchoredPosition = new Vector2(-24 - (3 - i) * 112, 18);
                var le = r.GetComponent<LayoutElement>(); if (le != null) UnityEngine.Object.Destroy(le); spdBtns[i] = b;
            }
            // nav
            var nav = U.Img(Root, U.Panel, false).rectTransform; nav.anchorMin = new Vector2(0, 0); nav.anchorMax = new Vector2(1, 0); nav.pivot = new Vector2(.5f, 0); nav.sizeDelta = new Vector2(0, 140); navRow = nav;
            var h = nav.gameObject.AddComponent<HorizontalLayoutGroup>(); h.padding = new RectOffset(10, 10, 10, 10); h.spacing = 8; h.childControlWidth = h.childControlHeight = true; h.childForceExpandWidth = h.childForceExpandHeight = true;
            for (int i = 0; i < 5; i++) { int k = i; navBtns[i] = U.Btn(nav, Tabs[i], () => ShowTab(k), U.Panel2, 28, 100); }
            // content area
            area = U.Obj("Area", Root); area.anchorMin = Vector2.zero; area.anchorMax = Vector2.one; area.offsetMin = new Vector2(0, 140); area.offsetMax = new Vector2(0, -190);
            // toast
            toastBox = U.Img(Root, new Color(.05f, .1f, .18f, .96f)).rectTransform; toastBox.anchorMin = new Vector2(.04f, 1); toastBox.anchorMax = new Vector2(.96f, 1); toastBox.pivot = new Vector2(.5f, 1); toastBox.sizeDelta = new Vector2(0, 110); toastBox.anchoredPosition = new Vector2(0, -200);
            toastText = U.T(toastBox, "", 28, U.Txt, TextAnchor.MiddleCenter); U.Fill(toastText.rectTransform); toastText.rectTransform.offsetMin = new Vector2(20, 0); toastText.rectTransform.offsetMax = new Vector2(-20, 0); toastBox.gameObject.SetActive(false);
            Game.Changed += OnChanged; Game.Toast += Toast;
            SetSpeed(1);
        }

        static void Place(RectTransform r, float x, float y, float w, float h, bool right = false)
        {
            if (right) { r.anchorMin = r.anchorMax = new Vector2(1, 1); r.pivot = new Vector2(1, 1); r.anchoredPosition = new Vector2(-24, y); }
            else { r.anchorMin = r.anchorMax = new Vector2(0, 1); r.pivot = new Vector2(0, 1); r.anchoredPosition = new Vector2(x, y); }
            r.sizeDelta = new Vector2(w, h);
        }

        public static void SetSpeed(int s) { Speed = s; for (int i = 0; i < 4; i++) if (spdBtns[i] != null) spdBtns[i].GetComponent<Image>().color = i == s ? U.Accent : U.Panel2; }
        public static bool ModalOpen { get { return stack.Count > 0; } }

        static void OnChanged() { if (Game.S == null) return; UpdateHud(); if (stack.Count == 0) Refresh(); CheckPending(); }

        public static void CheckPending()
        {
            var S = Game.S; if (S == null) return;
            if (S.gameOver && !flagOver) { flagOver = true; Dialogs.GameOver(); return; }
            if (S.pendingEvent >= 0 && !eventOpen) { eventOpen = true; Dialogs.EventDialog(S.pendingEvent); }
        }
        static bool flagOver; public static bool eventOpen; public static void ResetFlags() { flagOver = false; eventOpen = false; }

        public static void UpdateHud()
        {
            var S = Game.S; if (S == null || txtCash == null) return;
            txtCompany.text = S.company + " · " + K.Stage[S.stage]; txtDate.text = Game.DateStr();
            txtCash.text = Game.Money(S.cash); txtCash.color = S.cash < 0 ? U.Bad : S.cash < 300000 ? U.Warn : U.Txt;
            if (S.history.Count > 0) { var h = S.history[S.history.Count - 1]; txtProfit.text = "Last month: " + (h.profit >= 0 ? "<color=#4ADE80>+" : "<color=#F87171>") + Game.Money(h.profit) + "</color> · valuation " + Game.Money(S.valuation); }
            else txtProfit.text = "Valuation " + Game.Money(S.valuation);
        }

        public static void Toast(string m) { if (toastText == null) return; toastText.text = m; toastBox.gameObject.SetActive(true); toastBox.SetAsLastSibling(); toastT = 3.2f; }
        public static void Tick(float dt) { if (toastT > 0 && (toastT -= dt) <= 0 && toastBox != null) toastBox.gameObject.SetActive(false); }

        public static void ShowTab(int i) { tab = i; savedY = 0; for (int k = 0; k < 5; k++) navBtns[k].GetComponent<Image>().color = k == i ? U.Accent : U.Panel2; for (int k = 0; k < 5; k++) { var t = navBtns[k].GetComponentInChildren<Text>(); t.color = k == i ? U.Hex("0B1220") : U.Txt; } Refresh(); }
        static float savedY;
        public static void Refresh()
        {
            if (Game.S == null || area == null) return;
            if (scroll != null) savedY = content.anchoredPosition.y;
            U.Clear(area);
            scroll = U.Scroll(area, out content);
            switch (tab) { case 0: Tabs_.HomeTab(content); break; case 1: Tabs_.ResearchTab(content); break; case 2: Tabs_.ProductsTab(content); break; case 3: Tabs_.MarketTab(content); break; case 4: Tabs_.CompanyTab(content); break; }
            LayoutRebuilder.ForceRebuildLayoutImmediate(content); content.anchoredPosition = new Vector2(0, Mathf.Min(savedY, Mathf.Max(0, content.sizeDelta.y - area.rect.height)));
        }

        // ---------- modals ----------
        public static ModalView Open(string title, Action<RectTransform> build)
        {
            var m = new ModalView { title = title, build = build };
            var root = U.Img(Root, U.Bg, false).rectTransform; U.Fill(root); m.root = root;
            var head = U.Img(root, U.Panel, false).rectTransform; head.anchorMin = new Vector2(0, 1); head.anchorMax = new Vector2(1, 1); head.pivot = new Vector2(.5f, 1); head.sizeDelta = new Vector2(0, 130);
            m.titleText = U.T(head, title, 38, U.Accent, TextAnchor.MiddleLeft, FontStyle.Bold); U.Fill(m.titleText.rectTransform); m.titleText.rectTransform.offsetMin = new Vector2(28, 0); m.titleText.rectTransform.offsetMax = new Vector2(-190, 0);
            var x = U.Btn(head, "Close", () => Close(), U.Panel2, 30, 84); var xr = (RectTransform)x.transform; var le = xr.GetComponent<LayoutElement>(); if (le) UnityEngine.Object.Destroy(le);
            xr.anchorMin = xr.anchorMax = new Vector2(1, .5f); xr.pivot = new Vector2(1, .5f); xr.sizeDelta = new Vector2(160, 84); xr.anchoredPosition = new Vector2(-24, 0);
            var body = U.Obj("Body", root); U.Fill(body); body.offsetMax = new Vector2(0, -130);
            m.sr = U.Scroll(body, out m.content); stack.Add(m); Rebuild(m); return m;
        }
        public static void Rebuild(ModalView m)
        {
            float y = m.content.anchoredPosition.y;
            U.Clear(m.content);
            m.build(m.content); LayoutRebuilder.ForceRebuildLayoutImmediate(m.content); m.content.anchoredPosition = new Vector2(0, y);
        }
        public static void RebuildTop() { if (stack.Count > 0) Rebuild(stack[stack.Count - 1]); }
        public static void Close()
        {
            if (stack.Count == 0) return; var m = stack[stack.Count - 1]; stack.RemoveAt(stack.Count - 1); UnityEngine.Object.Destroy(m.root.gameObject);
            if (stack.Count == 0) { if (Game.S == null) Dialogs.TitleScreen(); else Refresh(); }
        }
        public static void CloseAll_NoRefresh() { while (stack.Count > 0) { var m = stack[stack.Count - 1]; stack.RemoveAt(stack.Count - 1); UnityEngine.Object.Destroy(m.root.gameObject); } }
        public static void CloseAll() { CloseAll_NoRefresh(); if (Game.S != null) Refresh(); }
    }
}
