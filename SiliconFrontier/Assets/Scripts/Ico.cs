using System;
using System.Collections.Generic;
using UnityEngine;

namespace SF
{
    // Procedural white icons (signed-distance shapes baked to 96px sprites). Tint with Image.color. No external assets.
    public static class Ico
    {
        const int S = 96;
        static readonly Dictionary<string, Sprite> cache = new Dictionary<string, Sprite>();
        delegate float Sdf(float x, float y);

        static float Box(float x, float y, float cx, float cy, float hw, float hh, float r = 0)
        {
            float dx = Mathf.Abs(x - cx) - hw + r, dy = Mathf.Abs(y - cy) - hh + r;
            return Mathf.Sqrt(Mathf.Max(dx, 0) * Mathf.Max(dx, 0) + Mathf.Max(dy, 0) * Mathf.Max(dy, 0)) + Mathf.Min(Mathf.Max(dx, dy), 0) - r;
        }
        static float Circ(float x, float y, float cx, float cy, float r) { return Mathf.Sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy)) - r; }
        static float Ring(float x, float y, float cx, float cy, float r, float t) { return Mathf.Abs(Circ(x, y, cx, cy, r)) - t / 2f; }
        static float Seg(float x, float y, float ax, float ay, float bx, float by, float th)
        {
            float px = x - ax, py = y - ay, bxx = bx - ax, byy = by - ay; float h = Mathf.Clamp01((px * bxx + py * byy) / (bxx * bxx + byy * byy));
            float dx = px - bxx * h, dy = py - byy * h; return Mathf.Sqrt(dx * dx + dy * dy) - th / 2f;
        }
        static float Poly(float x, float y, params float[] p)   // convex polygon, any winding
        {
            int n = p.Length / 2; float area = 0;
            for (int i = 0; i < n; i++) { int j = (i + 1) % n; area += p[i * 2] * p[j * 2 + 1] - p[j * 2] * p[i * 2 + 1]; }
            float sg = area >= 0 ? 1f : -1f, d = -1e9f;
            for (int i = 0; i < n; i++)
            {
                float ax = p[i * 2], ay = p[i * 2 + 1], bx = p[((i + 1) % n) * 2], by = p[((i + 1) % n) * 2 + 1];
                float ex = bx - ax, ey = by - ay, len = Mathf.Sqrt(ex * ex + ey * ey); float nx = ey / len * sg, ny = -ex / len * sg;
                d = Mathf.Max(d, (x - ax) * nx + (y - ay) * ny);
            }
            return d;
        }
        static float Ell(float x, float y, float deg)
        {
            float a = deg * Mathf.Deg2Rad, c = Mathf.Cos(a), s = Mathf.Sin(a), u = (x - .5f) * c + (y - .5f) * s, v = -(x - .5f) * s + (y - .5f) * c;
            return Mathf.Abs((Mathf.Sqrt((u / .42f) * (u / .42f) + (v / .16f) * (v / .16f)) - 1f) * .16f) - .03f;
        }
        static float U(float a, float b) { return Mathf.Min(a, b); }
        static float Sub(float a, float b) { return Mathf.Max(a, -b); }

        static float Star(float x, float y)
        {
            float d = 1e9f; float cx = .5f, cy = .5f;
            for (int i = 0; i < 5; i++)
            {
                float a0 = Mathf.PI / 2 + i * 2 * Mathf.PI / 5, a1 = a0 + Mathf.PI / 5, a2 = a0 - Mathf.PI / 5;
                float ox = cx + Mathf.Cos(a0) * .46f, oy = cy + Mathf.Sin(a0) * .46f, i1x = cx + Mathf.Cos(a1) * .2f, i1y = cy + Mathf.Sin(a1) * .2f, i2x = cx + Mathf.Cos(a2) * .2f, i2y = cy + Mathf.Sin(a2) * .2f;
                d = U(d, Poly(x, y, ox, oy, i2x, i2y, i1x, i1y)); d = U(d, Poly(x, y, cx, cy, i2x, i2y, i1x, i1y));
            }
            return d;
        }

        static Sdf Shape(string n)
        {
            switch (n)
            {
                case "flask": return (x, y) => U(U(Poly(x, y, .36f, .62f, .64f, .62f, .86f, .16f, .14f, .16f), Box(x, y, .5f, .78f, .1f, .16f)), Box(x, y, .5f, .92f, .17f, .04f, .02f));
                case "chip":
                    return (x, y) =>
                    {
                        float d = Sub(Box(x, y, .5f, .5f, .27f, .27f, .04f), Box(x, y, .5f, .5f, .17f, .17f, .02f)); d = U(d, Box(x, y, .5f, .5f, .09f, .09f, .02f));
                        for (int i = 0; i < 4; i++) { float p = .3f + i * .13f; d = U(d, Box(x, y, p + .02f, .86f, .035f, .09f)); d = U(d, Box(x, y, p + .02f, .14f, .035f, .09f)); d = U(d, Box(x, y, .14f, p + .02f, .09f, .035f)); d = U(d, Box(x, y, .86f, p + .02f, .09f, .035f)); }
                        return d;
                    };
                case "chart": return (x, y) => U(U(U(Box(x, y, .22f, .3f, .1f, .2f, .02f), Box(x, y, .5f, .42f, .1f, .32f, .02f)), Box(x, y, .78f, .55f, .1f, .45f, .02f)), Box(x, y, .5f, .06f, .44f, .03f));
                case "people": return (x, y) => U(Circ(x, y, .5f, .68f, .17f), Sub(Box(x, y, .5f, .26f, .3f, .22f, .14f), Box(x, y, .5f, -.1f, 1f, .2f)));
                case "coin": return (x, y) => U(Ring(x, y, .5f, .5f, .38f, .12f), Box(x, y, .5f, .5f, .06f, .22f, .02f));
                case "gear":
                    return (x, y) =>
                    {
                        float d = Ring(x, y, .5f, .5f, .26f, .16f);
                        for (int i = 0; i < 8; i++) { float a = i * Mathf.PI / 4; d = U(d, Seg(x, y, .5f + Mathf.Cos(a) * .3f, .5f + Mathf.Sin(a) * .3f, .5f + Mathf.Cos(a) * .42f, .5f + Mathf.Sin(a) * .42f, .14f)); }
                        return d;
                    };
                case "check": return (x, y) => U(Seg(x, y, .18f, .5f, .4f, .26f, .14f), Seg(x, y, .4f, .26f, .84f, .74f, .14f));
                case "close": return (x, y) => U(Seg(x, y, .24f, .24f, .76f, .76f, .13f), Seg(x, y, .24f, .76f, .76f, .24f, .13f));
                case "left": return (x, y) => Poly(x, y, .68f, .2f, .68f, .8f, .26f, .5f);
                case "right": return (x, y) => Poly(x, y, .32f, .8f, .32f, .2f, .74f, .5f);
                case "play": return (x, y) => Poly(x, y, .3f, .2f, .78f, .5f, .3f, .8f);
                case "pause": return (x, y) => U(Box(x, y, .34f, .5f, .1f, .28f, .02f), Box(x, y, .66f, .5f, .1f, .28f, .02f));
                case "ff": return (x, y) => U(Poly(x, y, .16f, .24f, .5f, .5f, .16f, .76f), Poly(x, y, .5f, .24f, .84f, .5f, .5f, .76f));
                case "fff": return (x, y) => U(U(Poly(x, y, .08f, .26f, .34f, .5f, .08f, .74f), Poly(x, y, .36f, .26f, .62f, .5f, .36f, .74f)), Poly(x, y, .64f, .26f, .9f, .5f, .64f, .74f));
                case "factory": return (x, y) => U(U(Box(x, y, .46f, .32f, .38f, .2f), U(Poly(x, y, .08f, .52f, .3f, .52f, .3f, .74f), Poly(x, y, .34f, .52f, .56f, .52f, .56f, .74f))), Box(x, y, .76f, .62f, .07f, .3f));
                case "building": return (x, y) => Sub(Box(x, y, .5f, .5f, .26f, .42f, .03f), U(U(Box(x, y, .4f, .7f, .05f, .05f), Box(x, y, .6f, .7f, .05f, .05f)), U(U(Box(x, y, .4f, .52f, .05f, .05f), Box(x, y, .6f, .52f, .05f, .05f)), Box(x, y, .5f, .2f, .07f, .1f))));
                case "phone": return (x, y) => Sub(Box(x, y, .5f, .5f, .22f, .4f, .06f), Box(x, y, .5f, .52f, .16f, .3f, .02f));
                case "laptop": return (x, y) => U(Sub(Box(x, y, .5f, .6f, .34f, .24f, .03f), Box(x, y, .5f, .6f, .28f, .18f)), Box(x, y, .5f, .26f, .46f, .05f, .03f));
                case "gpu": return (x, y) => U(Sub(Box(x, y, .5f, .5f, .44f, .25f, .03f), Mathf.Min(Circ(x, y, .32f, .5f, .15f), Circ(x, y, .68f, .5f, .15f))), Mathf.Min(Circ(x, y, .32f, .5f, .06f), Circ(x, y, .68f, .5f, .06f)));
                case "ram": return (x, y) => U(Sub(Box(x, y, .5f, .54f, .44f, .22f, .02f), Mathf.Min(Mathf.Min(Box(x, y, .26f, .56f, .07f, .09f), Box(x, y, .5f, .56f, .07f, .09f)), Box(x, y, .74f, .56f, .07f, .09f))), Box(x, y, .5f, .22f, .4f, .03f));
                case "ssd": return (x, y) => Sub(Box(x, y, .5f, .5f, .42f, .22f, .03f), U(Circ(x, y, .84f, .5f, .05f), Box(x, y, .45f, .5f, .22f, .1f)));
                case "battery": return (x, y) => U(Sub(Box(x, y, .46f, .5f, .38f, .26f, .04f), Box(x, y, .46f, .5f, .31f, .19f)), U(Box(x, y, .88f, .5f, .05f, .1f), Poly(x, y, .5f, .28f, .6f, .28f, .46f, .72f, .36f, .72f)));
                case "board": return (x, y) => U(Sub(Box(x, y, .5f, .5f, .4f, .4f, .03f), Box(x, y, .5f, .5f, .34f, .34f)), U(Box(x, y, .42f, .56f, .13f, .13f), Box(x, y, .74f, .36f, .05f, .12f)));
                case "os": return (x, y) => U(Ring(x, y, .5f, .5f, .36f, .09f), U(U(Box(x, y, .4f, .6f, .07f, .07f), Box(x, y, .6f, .6f, .07f, .07f)), U(Box(x, y, .4f, .42f, .07f, .07f), Box(x, y, .6f, .42f, .07f, .07f))));
                case "star": return (x, y) => Star(x, y);
                case "warn": return (x, y) => Sub(Poly(x, y, .06f, .14f, .94f, .14f, .5f, .88f), U(Box(x, y, .5f, .5f, .04f, .16f, .02f), Circ(x, y, .5f, .27f, .05f)));
                case "disk": return (x, y) => Sub(Box(x, y, .5f, .5f, .38f, .38f, .04f), U(Box(x, y, .5f, .76f, .2f, .1f), Box(x, y, .5f, .3f, .22f, .13f)));
                case "truck": return (x, y) => U(U(Box(x, y, .36f, .55f, .3f, .22f), Poly(x, y, .68f, .33f, .92f, .33f, .92f, .56f, .8f, .72f, .68f, .72f)), U(Circ(x, y, .3f, .28f, .1f), Circ(x, y, .78f, .28f, .1f)));
                case "link": return (x, y) => U(Ring(x, y, .36f, .5f, .22f, .1f), Ring(x, y, .64f, .5f, .22f, .1f));
                case "bulb": return (x, y) => U(U(Circ(x, y, .5f, .6f, .27f), Box(x, y, .5f, .26f, .12f, .05f, .02f)), Box(x, y, .5f, .15f, .08f, .03f, .015f));
                case "plus": return (x, y) => U(Box(x, y, .5f, .5f, .38f, .08f, .03f), Box(x, y, .5f, .5f, .08f, .38f, .03f));
                case "minus": return (x, y) => Box(x, y, .5f, .5f, .38f, .08f, .03f);
                case "trash": return (x, y) => U(Sub(Box(x, y, .5f, .42f, .26f, .3f, .03f), Box(x, y, .5f, .42f, .0f, .0f)), U(Box(x, y, .5f, .78f, .36f, .05f), Box(x, y, .5f, .88f, .1f, .04f)));
                case "cog": return Shape("gear");
                case "atom": return (x, y) => U(Circ(x, y, .5f, .5f, .09f), Mathf.Min(Mathf.Min(Ell(x, y, 0f), Ell(x, y, 60f)), Ell(x, y, 120f)));
                default: return (x, y) => Circ(x, y, .5f, .5f, .3f);
            }
        }

        public static Sprite Get(string name)
        {
            Sprite s; if (cache.TryGetValue(name, out s)) return s;
            var f = Shape(name); var t = new Texture2D(S, S, TextureFormat.RGBA32, false) { filterMode = FilterMode.Bilinear, wrapMode = TextureWrapMode.Clamp };
            var px = new Color32[S * S];
            for (int j = 0; j < S; j++) for (int i = 0; i < S; i++)
                {
                    float d = f((i + .5f) / S, (j + .5f) / S); float a = Mathf.Clamp01(.5f - d * S);
                    px[j * S + i] = new Color32(255, 255, 255, (byte)(a * 255));
                }
            t.SetPixels32(px); t.Apply(); s = Sprite.Create(t, new Rect(0, 0, S, S), new Vector2(.5f, .5f), 100); cache[name] = s; return s;
        }

        public static readonly string[] Cat = { "chip", "gpu", "ram", "ssd", "battery", "board", "phone", "laptop", "os" };
        public static readonly string[] Dom = { "chip", "atom", "ram", "phone", "battery", "gear", "bulb", "os" };
    }
}
