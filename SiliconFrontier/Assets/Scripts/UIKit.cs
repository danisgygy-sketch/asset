using System;
using UnityEngine;
using UnityEngine.Events;
using UnityEngine.UI;

namespace SF
{
    // Tiny code-built uGUI toolkit: everything is created at runtime, no scene wiring, touch-first sizes (1080x1920 reference).
    public static class U
    {
        public static Color Hex(string h) { Color c; ColorUtility.TryParseHtmlString("#" + h, out c); return c; }
        // Calm frosted-light theme: translucent white panels over the 3D world, dark ink text, muted accents and no glow.
        // Hierarchy: Txt (primary) > Dim (secondary) > Faint (hints); colour only carries meaning (state, category), never decoration.
        public static readonly Color Bg = Hex("EEF2F6"), Panel = Hex("F7F9FC"), Panel2 = Hex("E6ECF3"), Accent = Hex("1B8499"), Good = Hex("2F8F5B"), Bad = Hex("C4514B"), Warn = Hex("C98A1B"), Txt = Hex("1C2A39"), Dim = Hex("5E6E7F"), Faint = Hex("8A98A8"), OnAccent = Color.white;
        public static Color Ghost(float a) { return new Color(.11f, .2f, .3f, a * .75f); }   // translucent ink: the light-theme replacement for translucent white fills
        public static Color TextOn(Color bg) { float lum = bg.r * .3f + bg.g * .6f + bg.b * .1f; lum = Mathf.Lerp(.95f, lum, bg.a); return lum > .55f ? Txt : Color.white; }
        static Font font; public static Font F { get { if (font == null) font = Resources.GetBuiltinResource<Font>("LegacyRuntime.ttf"); return font; } }
        static Sprite round;
        public static Sprite Round
        {
            get
            {
                if (round != null) return round;
                int n = 64, rad = 22; var t = new Texture2D(n, n, TextureFormat.RGBA32, false); t.filterMode = FilterMode.Bilinear;
                for (int y = 0; y < n; y++) for (int x = 0; x < n; x++)
                    {
                        float dx = Mathf.Max(0, Mathf.Max(rad - x, x - (n - 1 - rad))), dy = Mathf.Max(0, Mathf.Max(rad - y, y - (n - 1 - rad)));
                        float d = Mathf.Sqrt(dx * dx + dy * dy); t.SetPixel(x, y, new Color(1, 1, 1, Mathf.Clamp01(rad - d + .5f)));
                    }
                t.Apply(); round = Sprite.Create(t, new Rect(0, 0, n, n), new Vector2(.5f, .5f), 100, 0, SpriteMeshType.FullRect, new Vector4(rad, rad, rad, rad)); return round;
            }
        }

        public static RectTransform Obj(string n, Transform p) { var g = new GameObject(n, typeof(RectTransform)); var r = (RectTransform)g.transform; r.SetParent(p, false); return r; }
        public static void Fill(RectTransform r) { r.anchorMin = Vector2.zero; r.anchorMax = Vector2.one; r.offsetMin = r.offsetMax = Vector2.zero; }
        public static LayoutElement LE(Component c, float prefH = -1, float prefW = -1, float flexW = -1, float minH = -1)
        {
            var l = c.GetComponent<LayoutElement>() ?? c.gameObject.AddComponent<LayoutElement>();
            if (prefH >= 0) l.preferredHeight = prefH; if (minH >= 0) l.minHeight = minH; if (prefW >= 0) l.preferredWidth = prefW; if (flexW >= 0) l.flexibleWidth = flexW; return l;
        }
        public static Image Img(Transform p, Color c, bool rounded = true) { var r = Obj("Img", p); var i = r.gameObject.AddComponent<Image>(); i.color = c; if (rounded) { i.sprite = Round; i.type = Image.Type.Sliced; } return i; }

        public static Text T(Transform p, string s, int size = 32, Color? c = null, TextAnchor a = TextAnchor.UpperLeft, FontStyle st = FontStyle.Normal)
        {
            var r = Obj("T", p); var t = r.gameObject.AddComponent<Text>(); t.font = F; t.text = s; t.fontSize = size; t.color = c ?? Txt; t.alignment = a; t.fontStyle = st;
            t.horizontalOverflow = HorizontalWrapMode.Wrap; t.verticalOverflow = VerticalWrapMode.Overflow; t.raycastTarget = false; t.supportRichText = true; return t;
        }

        public static RectTransform Card(Transform p, Color? bg = null, int pad = 24, float spacing = 10)
        {
            var i = Img(p, bg ?? Panel); var r = i.rectTransform; var v = r.gameObject.AddComponent<VerticalLayoutGroup>();
            v.padding = new RectOffset(pad, pad, pad, pad); v.spacing = spacing; v.childControlWidth = v.childControlHeight = true; v.childForceExpandWidth = true; v.childForceExpandHeight = false; return r;
        }
        public static RectTransform Row(Transform p, float spacing = 12, TextAnchor al = TextAnchor.MiddleLeft)
        {
            var r = Obj("Row", p); var h = r.gameObject.AddComponent<HorizontalLayoutGroup>(); h.spacing = spacing; h.childAlignment = al;
            h.childControlWidth = h.childControlHeight = true; h.childForceExpandWidth = false; h.childForceExpandHeight = false; return r;
        }
        public static void Clear(Transform t) { for (int i = t.childCount - 1; i >= 0; i--) { var g = t.GetChild(i).gameObject; g.SetActive(false); UnityEngine.Object.Destroy(g); } }
        public static void Space(Transform p, float h) { var r = Obj("Space", p); LE(r, h); }

        public static Text H(Transform p, string s) { return T(p, s, 40, Accent, TextAnchor.UpperLeft, FontStyle.Bold); }
        public static Text Small(Transform p, string s, Color? c = null) { return T(p, s, 27, c ?? Dim); }

        public static Button Btn(Transform p, string label, UnityAction on, Color? col = null, int size = 32, float h = 92, bool enabled = true)
        {
            Color c = col ?? Accent; var i = Img(p, enabled ? c : Ghost(.12f)); var r = i.rectTransform; LE(r, h, -1, 1);
            var b = r.gameObject.AddComponent<Button>(); b.targetGraphic = i; b.onClick.AddListener(Sfx.Click); b.interactable = enabled; if (on != null) b.onClick.AddListener(on);
            var cb = b.colors; cb.pressedColor = new Color(.7f, .7f, .7f); cb.highlightedColor = Color.white; cb.selectedColor = Color.white; b.colors = cb;
            var t = T(r, label, size, enabled ? TextOn(c) : Dim, TextAnchor.MiddleCenter, FontStyle.Bold); Fill(t.rectTransform); t.rectTransform.offsetMin = new Vector2(8, 0); t.rectTransform.offsetMax = new Vector2(-8, 0);
            return b;
        }

        public static void Bar(Transform p, float v, Color c, string label = null, float h = 34)
        {
            var bg = Img(p, Panel2); LE(bg.rectTransform, h); var f = Img(bg.transform, c); var fr = f.rectTransform; fr.anchorMin = Vector2.zero; fr.anchorMax = new Vector2(Mathf.Clamp01(v), 1); fr.offsetMin = fr.offsetMax = Vector2.zero;
            if (label != null) { var t = T(bg.transform, label, 24, Txt, TextAnchor.MiddleCenter); Fill(t.rectTransform); }
        }

        // stepped slider; returns value label
        public static Text SliderRow(Transform p, string label, float min, float max, float step, float val, Func<float, string> fmt, Action<float> on)
        {
            var card = Obj("SR", p); var v = card.gameObject.AddComponent<VerticalLayoutGroup>(); v.spacing = 0; v.childControlWidth = v.childControlHeight = true; v.childForceExpandWidth = true; v.childForceExpandHeight = false;
            var head = T(card, label + ": <color=#35D0E8>" + fmt(val) + "</color>", 30);
            var r = Obj("Sld", card); LE(r, 72);
            var bg = Img(r, Panel2); var br = bg.rectTransform; br.anchorMin = new Vector2(0, .5f); br.anchorMax = new Vector2(1, .5f); br.sizeDelta = new Vector2(0, 16); br.anchoredPosition = Vector2.zero;
            var fa = Obj("Fill Area", r); fa.anchorMin = new Vector2(0, .5f); fa.anchorMax = new Vector2(1, .5f); fa.offsetMin = new Vector2(0, -8); fa.offsetMax = new Vector2(0, 8);
            var fill = Img(fa, Accent); fill.rectTransform.anchorMin = Vector2.zero; fill.rectTransform.anchorMax = Vector2.one; fill.rectTransform.offsetMin = fill.rectTransform.offsetMax = Vector2.zero; var ha = Obj("Handle Slide Area", r); ha.anchorMin = new Vector2(0, .5f); ha.anchorMax = new Vector2(1, .5f); ha.offsetMin = new Vector2(26, -26); ha.offsetMax = new Vector2(-26, 26);
            var hd = Img(ha, Txt); hd.rectTransform.sizeDelta = new Vector2(52, 0);
            var s = r.gameObject.AddComponent<Slider>(); s.fillRect = fill.rectTransform; s.handleRect = hd.rectTransform; s.targetGraphic = hd; s.wholeNumbers = true;
            int steps = Mathf.Max(1, Mathf.RoundToInt((max - min) / step)); s.minValue = 0; s.maxValue = steps; s.value = Mathf.Clamp(Mathf.Round((val - min) / step), 0, steps);
            s.onValueChanged.AddListener(i => { float x = Mathf.Clamp(min + i * step, min, max); head.text = label + ": <color=#35D0E8>" + fmt(x) + "</color>"; on(x); });
            return head;
        }

        public static void Chooser(Transform p, string label, string[] opts, int idx, Action<int> on, string sub = null)
        {
            var box = Obj("Chooser", p); var v = box.gameObject.AddComponent<VerticalLayoutGroup>(); v.spacing = 4; v.childControlWidth = v.childControlHeight = true; v.childForceExpandWidth = true; v.childForceExpandHeight = false;
            if (label != null) Small(box, label);
            var row = Row(box, 8); int n = opts.Length; idx = Mathf.Clamp(idx, 0, Mathf.Max(0, n - 1));
            var l = Btn(row, "<", () => on((idx - 1 + n) % n), Panel2, 40, 88, n > 1); LE(l.transform, -1, 110, 0);
            var mid = Img(row, Panel2); LE(mid.rectTransform, 88, -1, 1); var t = T(mid.transform, n > 0 ? opts[idx] : "-", 30, Txt, TextAnchor.MiddleCenter); Fill(t.rectTransform); t.rectTransform.offsetMin = new Vector2(10, 0); t.rectTransform.offsetMax = new Vector2(-10, 0);
            var rb = Btn(row, ">", () => on((idx + 1) % n), Panel2, 40, 88, n > 1); LE(rb.transform, -1, 110, 0);
            if (sub != null) Small(box, sub);
        }

        public static InputField Input(Transform p, string val, Action<string> on, int size = 32)
        {
            var i = Img(p, Panel2); var r = i.rectTransform; LE(r, 88); var f = r.gameObject.AddComponent<InputField>();
            var t = T(r, val, size, Txt, TextAnchor.MiddleLeft); Fill(t.rectTransform); t.rectTransform.offsetMin = new Vector2(24, 0); t.rectTransform.offsetMax = new Vector2(-24, 0); t.raycastTarget = false;
            f.targetGraphic = i; f.textComponent = t; f.text = val; f.lineType = InputField.LineType.SingleLine; f.onValueChanged.AddListener(s => on(s)); return f;
        }

        public static ScrollRect Scroll(Transform p, out RectTransform content)
        {
            var r = Obj("Scroll", p); Fill(r); var sr = r.gameObject.AddComponent<ScrollRect>(); sr.horizontal = false; sr.movementType = ScrollRect.MovementType.Elastic; sr.scrollSensitivity = 60; sr.decelerationRate = .1f;
            var vp = Obj("VP", r); Fill(vp); vp.gameObject.AddComponent<RectMask2D>(); var im = vp.gameObject.AddComponent<Image>(); im.color = new Color(0, 0, 0, 0);
            content = Obj("Content", vp); content.anchorMin = new Vector2(0, 1); content.anchorMax = new Vector2(1, 1); content.pivot = new Vector2(.5f, 1); content.offsetMin = new Vector2(0, 0); content.offsetMax = new Vector2(0, 0);
            var v = content.gameObject.AddComponent<VerticalLayoutGroup>(); v.padding = new RectOffset(24, 24, 24, 160); v.spacing = 18; v.childControlWidth = v.childControlHeight = true; v.childForceExpandWidth = true; v.childForceExpandHeight = false;
            content.gameObject.AddComponent<ContentSizeFitter>().verticalFit = ContentSizeFitter.FitMode.PreferredSize;
            sr.viewport = vp; sr.content = content; return sr;
        }

        public static string Fx(float[] fx)
        {
            var sb = new System.Text.StringBuilder();
            for (int i = 0; i < 6; i++) if (Mathf.Abs(fx[i]) > .005f) sb.Append("<color=" + (fx[i] > 0 ? "#4ADE80" : "#F87171") + ">" + K.Par[i].Substring(0, 4) + " " + (fx[i] > 0 ? "+" : "") + fx[i].ToString("0.00") + "</color>  ");
            return sb.Length == 0 ? "<color=#8FA0BF>no bonuses</color>" : sb.ToString();
        }
    }
}
