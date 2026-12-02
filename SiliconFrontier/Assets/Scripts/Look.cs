using System;
using UnityEngine;

namespace SF
{
    // The physical design of a smartphone. Every field is a real choice: it changes the 3D preview (the body is built from geometry,
    // not stretched), the unit cost and how much each customer segment likes the product.
    [Serializable] public class Look
    {
        public float len = .5f, wid = .5f, thick = .4f, corner = .5f;   // 0..1 sliders
        public int cam = 2, mat, col, notch, fold;                       // lenses 1-4, finish 0 glass/1 metal/2 matte, colour, cut-out 0 punch/1 notch/2 none, fold 0/1
        public static readonly string[] MatName = { "Glass back", "Brushed metal", "Matte plastic" }, NotchName = { "Punch hole", "Notch", "Under-display" };
        public static readonly string[] ColName = { "Midnight", "Silver", "Ocean", "Forest", "Sunset", "Rose", "Lemon", "Violet" };
        public static readonly Color[] Col = { new Color(.09f, .12f, .2f), new Color(.82f, .85f, .88f), new Color(.2f, .5f, .75f), new Color(.2f, .5f, .38f), new Color(.93f, .5f, .3f), new Color(.93f, .62f, .7f), new Color(.95f, .82f, .3f), new Color(.5f, .4f, .8f) };

        public void Clamp() { len = Mathf.Clamp01(Fin(len)); wid = Mathf.Clamp01(Fin(wid)); thick = Mathf.Clamp01(Fin(thick)); corner = Mathf.Clamp01(Fin(corner)); cam = Mathf.Clamp(cam, 1, 4); mat = Mathf.Clamp(mat, 0, 2); col = Mathf.Clamp(col, 0, 7); notch = Mathf.Clamp(notch, 0, 2); fold = Mathf.Clamp(fold, 0, 1); }
        static float Fin(float v) { return float.IsNaN(v) || float.IsInfinity(v) ? .5f : v; }
        public float Inches { get { return 5.0f + 2.8f * Mathf.Clamp01(len) * (fold == 1 ? 1.15f : 1f); } }
        public float Mm { get { return 6.5f + 4.5f * Mathf.Clamp01(thick) + (fold == 1 ? 3f : 0f); } }

        // what the choices cost to build: size, lenses, finish and a folding screen all add up
        public float CostMul() { Clamp(); return Mathf.Clamp(1f + .45f * (len - .5f) + .1f * (wid - .5f) + .06f * (cam - 2) + new[] { .07f, .05f, 0f }[mat] + (notch == 2 ? .06f : 0f) + (fold == 1 ? .45f : 0f) - .1f * (thick - .4f), .75f, 1.9f); }
        // how each segment (0 budget .. 3 enthusiast) reacts to the design, as an additive utility like the other appeal terms
        public float Appeal(int seg)
        {
            Clamp(); float big = len - .5f, premium = new[] { .1f, .06f, -.05f }[mat] + (notch == 2 ? .08f : notch == 0 ? .03f : -.03f) + (fold == 1 ? .12f : 0f) + .05f * (corner - .5f);
            switch (seg)
            {
                case 0: return -.35f * (CostMul() - 1f) + .05f * (wid - .5f);                  // budget buyers want a plain, cheap phone
                case 1: return .12f * big - .08f * Mathf.Abs(big) + .04f * (cam - 2) + .5f * premium;
                case 2: return .14f * big + .06f * (cam - 2) + premium - .15f * (thick - .4f);   // premium buyers like big, thin and fancy
                default: return .18f * big + .09f * (cam - 2) + premium + (fold == 1 ? .08f : 0f);
            }
        }
    }

    public static class PhoneModel
    {
        static GameObject Prim(PrimitiveType t, Transform parent, Vector3 pos, Vector3 scale, Material m, Quaternion? rot = null)
        {
            var g = GameObject.CreatePrimitive(t); UnityEngine.Object.Destroy(g.GetComponent<Collider>()); g.transform.SetParent(parent, false); g.transform.localPosition = pos; g.transform.localScale = scale; if (rot.HasValue) g.transform.localRotation = rot.Value;
            var r = g.GetComponent<Renderer>(); r.sharedMaterial = m; r.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.On; return g;
        }
        static Material Mat(Color c, float metal, float smooth, bool screen = false)
        {
            var lib = CampusLibrary.I; var m = new Material(screen ? lib.screen : lib.atlas);
            if (!screen) { m.SetTexture("_BaseMap", Texture2D.whiteTexture); m.SetTexture("_MetallicGlossMap", null); m.SetColor("_BaseColor", c); m.SetFloat("_Metallic", metal); m.SetFloat("_Smoothness", smooth); }
            return m;
        }
        // a rounded slab: a cross of two boxes plus four cylinders in the corners (thickness along Z, length along Y)
        static void Slab(Transform p, Vector3 c, float w, float l, float t, float r, Material m)
        {
            r = Mathf.Min(r, Mathf.Min(w, l) * .45f); Prim(PrimitiveType.Cube, p, c, new Vector3(w - 2 * r, l, t), m); Prim(PrimitiveType.Cube, p, c, new Vector3(w, l - 2 * r, t), m);
            foreach (int sx in new[] { -1, 1 }) foreach (int sy in new[] { -1, 1 }) Prim(PrimitiveType.Cylinder, p, c + new Vector3(sx * (w / 2 - r), sy * (l / 2 - r), 0), new Vector3(2 * r, t / 2, 2 * r), m, Quaternion.Euler(90, 0, 0));
        }

        public static GameObject Build(Look k)
        {
            k.Clamp(); var root = new GameObject("PhoneModel").transform; float L = 1.9f + 1.5f * k.len, W = (.95f + .4f * k.wid) * (k.fold == 1 ? 2f : 1f), T = (.07f + .1f * k.thick) * (k.fold == 1 ? .8f : 1f), R = .05f + .17f * k.corner;
            float[] metal = { .15f, .85f, 0f }, smooth = { .92f, .62f, .22f }; var body = Mat(Look.Col[k.col], metal[k.mat], smooth[k.mat]); var frame = Mat(k.mat == 1 ? Look.Col[k.col] * .85f : new Color(.78f, .8f, .83f), .9f, .65f); var black = Mat(new Color(.04f, .05f, .07f), .1f, .8f); var scr = Mat(Color.white, 0, 0, true);
            Slab(root, Vector3.zero, W, L, T, R, frame); Slab(root, new Vector3(0, 0, T * .12f), W - .03f, L - .03f, T * .8f, R, body);                       // frame + back (back faces +Z)
            float bz = -T / 2 - .004f; float bz2 = bz;
            Slab(root, new Vector3(0, 0, bz2 + .002f), W - .1f, L - .1f, .012f, R * .8f, black); Slab(root, new Vector3(0, 0, bz2 - .004f), W - .1f, L - .1f, .006f, R * .7f, scr);   // display on the -Z face
            float top = L / 2 - .09f;
            if (k.notch == 0) Prim(PrimitiveType.Cylinder, root, new Vector3(0, top, bz2 - .012f), new Vector3(.07f, .006f, .07f), black, Quaternion.Euler(90, 0, 0));
            else if (k.notch == 1) Prim(PrimitiveType.Cube, root, new Vector3(0, top + .02f, bz2 - .012f), new Vector3(.34f, .08f, .008f), black);
            if (k.fold == 1) { Prim(PrimitiveType.Cube, root, new Vector3(0, 0, bz2 - .01f), new Vector3(.025f, L - .1f, .008f), Mat(new Color(.02f, .02f, .03f), 0, .3f)); Prim(PrimitiveType.Cylinder, root, new Vector3(0, 0, 0), new Vector3(.05f, L / 2 - .06f, .05f), frame); }
            // rear camera island on the +Z face, lenses 1-4
            float mx = -W / 2 + (k.fold == 1 ? W / 4 : W / 2) - (k.fold == 1 ? W / 4 : 0f) + (k.fold == 1 ? .0f : 0f); float cx = k.fold == 1 ? -W / 4 : -W / 2 + .3f, cy = L / 2 - .34f, cz = T / 2 + .012f; int n = k.cam;
            Slab(root, new Vector3(cx + (n >= 3 ? .06f : .0f), cy - (n >= 3 ? .09f : n == 2 ? .1f : 0f), cz), n >= 3 ? .5f : .3f, n == 1 ? .3f : n == 2 ? .5f : .52f, .022f, .07f, black);
            Vector2[] pos = n == 1 ? new[] { new Vector2(0, 0) } : n == 2 ? new[] { new Vector2(0, .1f), new Vector2(0, -.1f) } : n == 3 ? new[] { new Vector2(-.08f, .13f), new Vector2(-.08f, -.12f), new Vector2(.1f, 0) } : new[] { new Vector2(-.08f, .13f), new Vector2(.1f, .13f), new Vector2(-.08f, -.1f), new Vector2(.1f, -.1f) };
            foreach (var q in pos) { float x = cx + (n >= 3 ? .06f : 0f) + q.x, y = cy - (n >= 3 ? .09f : n == 2 ? .1f : 0f) + q.y; Prim(PrimitiveType.Cylinder, root, new Vector3(x, y, cz + .012f), new Vector3(.17f, .012f, .17f), Mat(new Color(.55f, .57f, .6f), .9f, .7f), Quaternion.Euler(90, 0, 0)); Prim(PrimitiveType.Cylinder, root, new Vector3(x, y, cz + .026f), new Vector3(.11f, .01f, .11f), Mat(new Color(.03f, .04f, .08f), .1f, .95f), Quaternion.Euler(90, 0, 0)); }
            Prim(PrimitiveType.Cube, root, new Vector3(W / 2 + .004f, L * .12f, 0), new Vector3(.012f, .3f, T * .5f), frame); Prim(PrimitiveType.Cube, root, new Vector3(W / 2 + .004f, -L * .02f, 0), new Vector3(.012f, .2f, T * .5f), frame);   // buttons
            root.localRotation = Quaternion.identity; return root.gameObject;
        }
    }
}
