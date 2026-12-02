using System;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.UI;

namespace SF
{
    // Hold-to-repeat for steppers.
    public class Repeater : MonoBehaviour, IPointerDownHandler, IPointerUpHandler, IPointerExitHandler
    {
        public Action act; bool down; float t, next;
        public void OnPointerDown(PointerEventData e) { down = true; t = 0; next = .4f; if (act != null) act(); }
        public void OnPointerUp(PointerEventData e) { down = false; }
        public void OnPointerExit(PointerEventData e) { down = false; }
        void Update() { if (!down) return; t += Time.unscaledDeltaTime; if (t >= next) { if (act != null) act(); next = t + Mathf.Max(.035f, .16f - t * .04f); } }
    }

    // Game-style widgets: blueprint panels, round icon buttons, steppers, stat bars.
    public static class W
    {
        public static readonly Color Blue = U.Hex("1D3250"), BlueDark = U.Hex("142239"), Line = U.Hex("34567D"), Yellow = U.Hex("17788A") /* headings and accent values */, Glass = new Color(.97f, .98f, 1f, .84f), White = U.Hex("1C2A39") /* primary ink */;
        static Sprite grid;
        public static Sprite Grid
        {
            get
            {
                if (grid != null) return grid;
                int n = 64; var t = new Texture2D(n, n, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Repeat, filterMode = FilterMode.Bilinear };
                for (int y = 0; y < n; y++) for (int x = 0; x < n; x++)
                    {
                        bool major = x == 0 || y == 0, minor = x % 16 == 0 || y % 16 == 0;
                        float g = y / (float)n; Color b = Color.Lerp(Blue, BlueDark, .25f + .3f * g);
                        t.SetPixel(x, y, major ? Color.Lerp(b, Line, .85f) : minor ? Color.Lerp(b, Line, .38f) : b);
                    }
                t.Apply(); grid = Sprite.Create(t, new Rect(0, 0, n, n), new Vector2(.5f, .5f), 100, 0, SpriteMeshType.FullRect); return grid;
            }
        }

        public static Image Blueprint(Transform p)
        {
            var r = U.Obj("Panel", p); var i = r.gameObject.AddComponent<Image>(); i.sprite = U.Round; i.type = Image.Type.Sliced; i.color = new Color(.97f, .98f, 1f, .88f);   // frosted glass: translucent, soft shadow, hairline border
            var o = r.gameObject.AddComponent<Outline>(); o.effectColor = new Color(.1f, .2f, .3f, .14f); o.effectDistance = new Vector2(2, -2); var sh = r.gameObject.AddComponent<Shadow>(); sh.effectColor = new Color(0, 0, 0, .16f); sh.effectDistance = new Vector2(0, -8); return i;
        }

        public static Image Icon(Transform p, string name, Color c, float size)
        {
            var r = U.Obj("Icon", p); var i = r.gameObject.AddComponent<Image>(); i.sprite = Ico.Get(name); i.color = c; i.raycastTarget = false; U.LE(r, size, size, 0); return i;
        }

        public static Button RoundBtn(Transform p, string icon, Color bg, float size, Action on, Color? ic = null, bool enabled = true)
        {
            var img = U.Img(p, enabled ? bg : new Color(.2f, .25f, .33f, .8f)); var r = img.rectTransform; U.LE(r, size, size, 0);
            var b = r.gameObject.AddComponent<Button>(); b.targetGraphic = img; b.onClick.AddListener(Sfx.Click); b.interactable = enabled; if (on != null) b.onClick.AddListener(() => on());
            var cb = b.colors; cb.pressedColor = new Color(.7f, .7f, .7f); cb.highlightedColor = Color.white; cb.selectedColor = Color.white; b.colors = cb;
            var ico = U.Obj("I", r); U.Fill(ico); ico.offsetMin = new Vector2(size * .2f, size * .2f); ico.offsetMax = new Vector2(-size * .2f, -size * .2f);
            var ii = ico.gameObject.AddComponent<Image>(); ii.sprite = Ico.Get(icon); ii.color = ic ?? U.TextOn(bg); ii.raycastTarget = false; return b;
        }

        public static Button TextBtn(Transform p, string label, Color bg, float h, Action on, int size = 32, bool enabled = true, Color? tc = null)
        {
            var b = U.Btn(p, label, () => on(), bg, size, h, enabled); if (tc.HasValue) b.GetComponentInChildren<Text>().color = tc.Value; return b;
        }

        public static Text Label(Transform p, string s, int size = 30, Color? c = null, TextAnchor a = TextAnchor.MiddleLeft, FontStyle st = FontStyle.Bold)
        {
            var t = U.T(p, s, size, c ?? White, a, st); t.horizontalOverflow = HorizontalWrapMode.Overflow; return t;
        }

        // [LABEL] ......... < value >   with a slim progress bar underneath
        public static void Stepper(Transform p, string label, Func<string> val, Func<float> frac, Action dec, Action inc, Action changed = null, Color? col = null, float valW = 300)
        {
            Color c = col ?? Yellow;
            var box = U.Obj("Stepper", p); var v = box.gameObject.AddComponent<VerticalLayoutGroup>(); v.spacing = 4; v.childControlWidth = v.childControlHeight = true; v.childForceExpandWidth = true; v.childForceExpandHeight = false;
            var row = U.Row(box, 10, TextAnchor.MiddleCenter); U.LE(row, 76);
            var lt = Label(row, label, 26, White, TextAnchor.MiddleLeft, FontStyle.Normal); U.LE(lt, -1, -1, 1);
            var lb = RoundBtn(row, "left", U.Ghost(.16f), 72, null, White);
            var vt = Label(row, val(), 34, c, TextAnchor.MiddleCenter); U.LE(vt, -1, valW, 0);
            var rb = RoundBtn(row, "right", U.Ghost(.16f), 72, null, White);
            var bar = U.Img(box, U.Ghost(.18f)); U.LE(bar.rectTransform, 8); var fill = U.Img(bar.transform, c); var fr = fill.rectTransform; fr.anchorMin = Vector2.zero; fr.anchorMax = new Vector2(Mathf.Clamp01(frac()), 1); fr.offsetMin = fr.offsetMax = Vector2.zero;
            Action refresh = () => { vt.text = val(); fr.anchorMax = new Vector2(Mathf.Clamp01(frac()), 1); if (changed != null) changed(); };
            lb.gameObject.AddComponent<Repeater>().act = () => { dec(); refresh(); };
            rb.gameObject.AddComponent<Repeater>().act = () => { inc(); refresh(); };
        }

        public static void Stat(Transform p, string label, float v01, string val, Color? c = null)
        {
            var row = U.Row(p, 14, TextAnchor.MiddleCenter); U.LE(row, 52);
            var lt = Label(row, label, 25, U.Dim, TextAnchor.MiddleLeft, FontStyle.Normal); U.LE(lt, -1, Mathf.Min(380, label.Length * 15 + 24), 0);
            var bg = U.Img(row, U.Ghost(.2f)); U.LE(bg.rectTransform, 16, -1, 1);
            float f = Mathf.Clamp01(v01); Color cc = c ?? Grade(f);
            var fl = U.Img(bg.transform, cc); var fr = fl.rectTransform; fr.anchorMin = Vector2.zero; fr.anchorMax = new Vector2(f, 1); fr.offsetMin = fr.offsetMax = Vector2.zero;
            var vt = Label(row, val, 26, White, TextAnchor.MiddleRight); U.LE(vt, -1, Mathf.Max(60, val.Length * 15 + 14), 0);
        }

        // live-updatable stat bar: returns setter(value01, text)
        public static Action<float, string> StatLive(Transform p, string label, Color? c = null)
        {
            var row = U.Row(p, 14, TextAnchor.MiddleCenter); U.LE(row, 52);
            var lt = Label(row, label, 25, U.Dim, TextAnchor.MiddleLeft, FontStyle.Normal); U.LE(lt, -1, Mathf.Min(380, label.Length * 15 + 24), 0);
            var bg = U.Img(row, U.Ghost(.2f)); U.LE(bg.rectTransform, 16, -1, 1);
            var fl = U.Img(bg.transform, c ?? Yellow); var fr = fl.rectTransform; fr.anchorMin = Vector2.zero; fr.anchorMax = new Vector2(0, 1); fr.offsetMin = fr.offsetMax = Vector2.zero;
            var vt = Label(row, "", 26, White, TextAnchor.MiddleRight); U.LE(vt, -1, 150, 0);
            return (v, t) => { fr.anchorMax = new Vector2(Mathf.Clamp01(v), 1); vt.text = t; if (!c.HasValue) fl.color = Grade(v); };
        }

        public static Color Grade(float v) { v = Mathf.Clamp01(v * 1.6f); return v < .5f ? Color.Lerp(U.Bad, U.Warn, v * 2f) : Color.Lerp(U.Warn, U.Good, (v - .5f) * 2f); }

        public static Image Chip(Transform p, string text, Color c, int size = 24)
        {
            var i = U.Img(p, c); var t = U.T(i.transform, text, size, U.TextOn(c), TextAnchor.MiddleCenter, FontStyle.Bold); U.Fill(t.rectTransform); t.rectTransform.offsetMin = new Vector2(14, 0); t.rectTransform.offsetMax = new Vector2(-14, 0);
            t.horizontalOverflow = HorizontalWrapMode.Overflow; U.LE(i.rectTransform, size + 22, Mathf.Max(80, text.Length * size * .74f + 34), 0); return i;
        }

        public static Button Tile(Transform p, string icon, string label, bool on, Action cb, float w = 190, float h = 150, Color? tint = null, Color? acc = null)
        {
            var img = U.Img(p, on ? (acc ?? U.Accent) : U.Ghost(.1f)); U.LE(img.rectTransform, h, w, 0);
            var b = img.gameObject.AddComponent<Button>(); b.targetGraphic = img; b.onClick.AddListener(Sfx.Click); b.onClick.AddListener(() => cb());
            var ic = U.Obj("I", img.rectTransform); ic.anchorMin = new Vector2(.5f, 1); ic.anchorMax = new Vector2(.5f, 1); ic.pivot = new Vector2(.5f, 1); ic.sizeDelta = new Vector2(h * .52f, h * .52f); ic.anchoredPosition = new Vector2(0, -h * .1f);
            var ii = ic.gameObject.AddComponent<Image>(); ii.sprite = Ico.Get(icon); ii.color = on ? Color.white : (tint.HasValue ? Color.Lerp(tint.Value, U.Txt, .35f) : U.Txt); ii.raycastTarget = false;
            var t = U.T(img.transform, label, 22, on ? Color.white : White, TextAnchor.LowerCenter, FontStyle.Bold); U.Fill(t.rectTransform); t.rectTransform.offsetMin = new Vector2(6, 8); t.rectTransform.offsetMax = new Vector2(-6, 0); return b;
        }
    }
}
