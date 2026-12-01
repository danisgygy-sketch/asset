using System.Collections.Generic;
using UnityEngine;

namespace SF
{
    // Lightweight low-poly diorama + product models built from primitives (no imported/paid assets).
    public class Showcase : MonoBehaviour
    {
        public static RenderTexture ModelRT; public static int CatIdx; public static Camera MainCam;
        static readonly Dictionary<string, Transform> anchors = new Dictionary<string, Transform>(); float prevYaw = 20, sway;
        public static Transform Anchor(string k) { Transform t; return anchors.TryGetValue(k, out t) ? t : null; }
        public static void Spin(float dx) { if (I != null) I.prevYaw += dx * .5f; }
        static Showcase I; static Material baseMat; static Texture2D winTex, winMask;
        Transform dio, homeStand, prevStand; Camera modelCam; GameObject homeModel, prevModel; int builtStage = -1, builtCap = -1; float t;
        readonly List<Transform> vans = new List<Transform>(); readonly List<Transform> spinners = new List<Transform>(); Transform radar;

        static readonly Color Navy = new Color(.05f, .09f, .16f), Slate = new Color(.12f, .17f, .27f), Cyan = new Color(.21f, .82f, .91f), Steel = new Color(.7f, .75f, .82f), Green = new Color(.1f, .35f, .3f);

        public static void Init()
        {
            if (I != null) return; var g = new GameObject("SFWorld"); g.transform.position = new Vector3(1000, 0, 0); I = g.AddComponent<Showcase>(); I.Setup();
        }
        public static void Rebuild() { if (I != null) { I.BuildDiorama(true); } }
        public static void Show(int cat) { CatIdx = cat; if (I != null) I.SetModel(ref I.homeModel, I.homeStand, cat, 1.7f); }
        public static void Preview(int cat) { if (I != null) I.SetModel(ref I.prevModel, I.prevStand, cat, 2.0f); }

        static Material Mat(Color c, float metal = 0f, float smooth = .35f, float emit = 0f)
        {
            if (baseMat == null)
            {
                baseMat = Resources.Load<Material>("SF_Lit");
                if (baseMat == null) { var sh = Shader.Find("Universal Render Pipeline/Lit") ?? Shader.Find("Standard"); baseMat = new Material(sh); }
            }
            var m = new Material(baseMat); m.SetColor("_BaseColor", c); m.SetColor("_Color", c); m.SetFloat("_Metallic", metal); m.SetFloat("_Smoothness", smooth);
            m.SetColor("_EmissionColor", c * emit); if (emit > 0) m.EnableKeyword("_EMISSION"); return m;
        }
        static GameObject P(PrimitiveType t, Transform parent, Vector3 pos, Vector3 scale, Material m, Vector3 rot = default(Vector3))
        {
            var g = GameObject.CreatePrimitive(t); var col = g.GetComponent<Collider>(); if (col) Destroy(col);
            g.transform.SetParent(parent, false); g.transform.localPosition = pos; g.transform.localScale = scale; g.transform.localEulerAngles = rot;
            var r = g.GetComponent<Renderer>(); r.sharedMaterial = m; r.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off; r.receiveShadows = false; return g;
        }
        static Transform Grp(string n, Transform parent, Vector3 pos) { var g = new GameObject(n).transform; g.SetParent(parent, false); g.localPosition = pos; return g; }

        void Setup()
        {
            var lg = new GameObject("Sun"); lg.transform.SetParent(transform, false); lg.transform.rotation = Quaternion.Euler(48, -32, 0);
            var l = lg.AddComponent<Light>(); l.type = LightType.Directional; l.intensity = 1.35f; l.color = new Color(1f, .96f, .9f); l.shadows = LightShadows.None;
            RenderSettings.ambientMode = UnityEngine.Rendering.AmbientMode.Flat; RenderSettings.ambientLight = new Color(.38f, .44f, .58f);
            ModelRT = new RenderTexture(768, 560, 16);
            MainCam = MakeCam("MainCam", null, 32); MainCam.gameObject.tag = "MainCamera"; MainCam.transform.localPosition = new Vector3(7.6f, 7.4f, -10.2f); MainCam.transform.LookAt(transform.position + new Vector3(.2f, 1.2f, .3f));
            modelCam = MakeCam("ModelCam", ModelRT, 30); modelCam.transform.localPosition = new Vector3(500, 1.3f, -5.4f); modelCam.transform.LookAt(transform.position + new Vector3(500, .55f, 0));
            prevStand = Grp("PrevStand", transform, new Vector3(500, 0, 0)); P(PrimitiveType.Cylinder, prevStand, new Vector3(0, -.05f, 0), new Vector3(3.2f, .1f, 3.2f), Mat(Slate, .3f, .6f));
            P(PrimitiveType.Cylinder, prevStand, new Vector3(0, .01f, 0), new Vector3(3.3f, .02f, 3.3f), Mat(Cyan, 0, .5f, 1.2f));
            BuildDiorama(true); Show(0); Preview(0);
        }
        Camera MakeCam(string n, RenderTexture rt, float fov)
        {
            var g = new GameObject(n); g.transform.SetParent(transform, false); var c = g.AddComponent<Camera>(); if (rt != null) c.targetTexture = rt; c.fieldOfView = fov; c.clearFlags = CameraClearFlags.SolidColor;
            c.backgroundColor = Navy; c.nearClipPlane = .1f; c.farClipPlane = 80; return c;
        }

        void SetModel(ref GameObject slot, Transform stand, int cat, float size)
        {
            if (slot != null) Destroy(slot);
            var holder = new GameObject("Holder").transform; holder.SetParent(stand, false); holder.localPosition = new Vector3(0, 1.0f, 0);
            var model = Model(cat, holder); var rs = model.GetComponentsInChildren<Renderer>();
            var b = new Bounds(rs[0].bounds.center, Vector3.zero); foreach (var r in rs) b.Encapsulate(r.bounds);
            float ext = Mathf.Max(b.size.x, Mathf.Max(b.size.y, b.size.z)); model.transform.localScale = Vector3.one * size / Mathf.Max(.1f, ext);
            b = new Bounds(rs[0].bounds.center, Vector3.zero); foreach (var r in rs) b.Encapsulate(r.bounds);
            model.transform.position += holder.position - b.center;   // pivot the spin around the visual centre
            slot = holder.gameObject;
        }

        // ---------- diorama ----------
        void BuildDiorama(bool force)
        {
            var S = Game.S; int stage = S != null ? S.stage : 0; int cap = S != null ? Mathf.Clamp(1 + (int)(Game.Capacity / 6000f), 1, 4) : 1;
            if (!force && stage == builtStage && cap == builtCap) return; builtStage = stage; builtCap = cap;
            if (dio != null) Destroy(dio.gameObject); vans.Clear(); spinners.Clear(); anchors.Clear();
            dio = Grp("Diorama", transform, Vector3.zero);
            P(PrimitiveType.Cylinder, dio, new Vector3(0, -.12f, 0), new Vector3(15.5f, .24f, 15.5f), Mat(Slate, 0, .5f));
            P(PrimitiveType.Cylinder, dio, new Vector3(0, .01f, 0), new Vector3(12.6f, .02f, 12.6f), Mat(new Color(.07f, .1f, .17f), 0, .2f));
            P(PrimitiveType.Cylinder, dio, new Vector3(0, .02f, 0), new Vector3(12.2f, .02f, 12.2f), Mat(Slate, 0, .5f));
            if (winTex == null) MakeWindowTex();
            int floors = 4 + stage * 2;
            Tower(dio, new Vector3(-2.2f, 0, .8f), 2.3f, floors, true); anchors["hq"] = Grp("A_hq", dio, new Vector3(-2.2f, floors * .62f + 1.0f, .8f));
            if (stage >= 2) Tower(dio, new Vector3(-4.6f, 0, -.8f), 1.7f, Mathf.Max(3, floors - 4), false);
            if (stage >= 3) Tower(dio, new Vector3(-.4f, 0, 2.9f), 1.6f, Mathf.Max(3, floors - 3), false);
            Lab(dio, new Vector3(2.9f, 0, 1.8f), 1 + (S != null ? S.labLevel : 1) / 3); anchors["lab"] = Grp("A_lab", dio, new Vector3(2.9f, 2.3f, 1.8f));
            for (int i = 0; i < cap; i++) Shed(dio, new Vector3(-2.6f + i * 2.4f, 0, -3.4f)); anchors["factory"] = Grp("A_factory", dio, new Vector3(-2.6f + (cap - 1) * 1.2f, 2.5f, -3.4f));
            Billboard(dio, new Vector3(-5.2f, 0, -1.6f)); anchors["market"] = Grp("A_market", dio, new Vector3(-5.2f, 3.3f, -1.6f));
            homeStand = Grp("HomeStand", dio, new Vector3(3.0f, 0, -1.6f));
            P(PrimitiveType.Cylinder, homeStand, new Vector3(0, .12f, 0), new Vector3(2.4f, .24f, 2.4f), Mat(Slate, .3f, .7f));
            P(PrimitiveType.Cylinder, homeStand, new Vector3(0, .26f, 0), new Vector3(2.5f, .03f, 2.5f), Mat(Cyan, 0, .5f, 1.4f)); anchors["stand"] = Grp("A_stand", homeStand, new Vector3(0, 2.9f, 0));
            // decor
            for (int i = 0; i < 9; i++) { float a = i * 0.9f + .3f; Tree(dio, new Vector3(Mathf.Cos(a) * 5.5f, 0, Mathf.Sin(a) * 5.5f)); }
            var racks = Grp("Racks", dio, new Vector3(5f, 0, -.2f)); for (int i = 0; i < 3; i++) P(PrimitiveType.Cube, racks, new Vector3(0, .6f, i * .55f), new Vector3(.6f, 1.2f, .45f), Mat(new Color(.08f, .1f, .14f), .5f, .5f));
            for (int i = 0; i < 3; i++) P(PrimitiveType.Cube, racks, new Vector3(-.31f, .9f, i * .55f), new Vector3(.02f, .08f, .3f), Mat(Cyan, 0, .5f, 2f));
            var solar = Grp("Solar", dio, new Vector3(-5.2f, 0, 2.6f)); for (int i = 0; i < 3; i++) P(PrimitiveType.Cube, solar, new Vector3(i * 1.0f, .5f, 0), new Vector3(.9f, .05f, 1.2f), Mat(new Color(.1f, .22f, .5f), .7f, .85f), new Vector3(-30, 0, 0));
            var ring = Grp("Holo", dio, new Vector3(0, 3.6f, -1.6f)); P(PrimitiveType.Cylinder, ring, Vector3.zero, new Vector3(1.6f, .02f, 1.6f), Mat(Cyan, 0, .5f, 1.6f)); P(PrimitiveType.Sphere, ring, Vector3.zero, Vector3.one * .45f, Mat(Cyan, 0, .8f, .9f)); spinners.Add(ring);
            for (int i = 0; i < 3; i++) { var v = Grp("Van", dio, Vector3.zero); P(PrimitiveType.Cube, v, new Vector3(0, .22f, 0), new Vector3(.8f, .35f, .4f), Mat(i == 0 ? Cyan : new Color(.9f, .9f, .95f), .3f, .6f)); P(PrimitiveType.Cube, v, new Vector3(.25f, .45f, 0), new Vector3(.3f, .2f, .36f), Mat(Navy, .5f, .8f)); vans.Add(v); v.localEulerAngles = new Vector3(0, 0, 0); v.name = "Van" + i; }
            Show(CatIdx);
        }

        static void MakeWindowTex()
        {
            int w = 8, h = 16; winTex = new Texture2D(w, h, TextureFormat.RGBA32, false) { filterMode = FilterMode.Point, wrapMode = TextureWrapMode.Repeat }; winMask = new Texture2D(w, h, TextureFormat.RGBA32, false) { filterMode = FilterMode.Point, wrapMode = TextureWrapMode.Repeat };
            var rnd = new System.Random(7);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
                {
                    bool win = (x % 2 == 1) && (y % 2 == 1) && x > 0; bool lit = win && rnd.NextDouble() < .65;
                    winTex.SetPixel(x, y, win ? (lit ? new Color(.65f, .85f, 1f) : new Color(.12f, .2f, .32f)) : new Color(.16f, .22f, .34f));
                    winMask.SetPixel(x, y, lit ? new Color(.5f, .8f, 1f) : Color.black);
                }
            winTex.Apply(); winMask.Apply();
        }

        void Tower(Transform p, Vector3 pos, float w, int floors, bool main)
        {
            float h = floors * .62f; var m = Mat(Color.white, .1f, .5f, 1f); m.SetTexture("_BaseMap", winTex); m.SetTexture("_MainTex", winTex); m.EnableKeyword("_EMISSION"); m.SetTexture("_EmissionMap", winMask); m.SetColor("_EmissionColor", Color.white * 1.2f);
            m.SetTextureScale("_BaseMap", new Vector2(1f, floors * .62f)); m.SetTextureScale("_EmissionMap", new Vector2(1f, floors * .62f)); m.mainTextureScale = new Vector2(1f, floors * .62f);
            var g = Grp("Tower", p, pos); P(PrimitiveType.Cube, g, new Vector3(0, h / 2f, 0), new Vector3(w, h, w), m);
            P(PrimitiveType.Cube, g, new Vector3(0, h + .08f, 0), new Vector3(w + .1f, .16f, w + .1f), Mat(Steel, .6f, .6f));
            if (main) { P(PrimitiveType.Cube, g, new Vector3(0, h + .5f, 0), new Vector3(w * .55f, .5f, .15f), Mat(Cyan, 0, .5f, 1.8f)); P(PrimitiveType.Cylinder, g, new Vector3(.6f, h + .9f, .4f), new Vector3(.05f, .8f, .05f), Mat(Steel, .8f, .7f)); }
            else P(PrimitiveType.Cube, g, new Vector3(0, h + .3f, 0), new Vector3(w * .5f, .3f, w * .5f), Mat(Steel, .5f, .5f));
            P(PrimitiveType.Cube, g, new Vector3(0, .12f, w * .5f + .25f), new Vector3(w * .8f, .24f, .5f), Mat(Slate, .2f, .5f));
        }

        void Billboard(Transform p, Vector3 pos)
        {
            var g = Grp("Billboard", p, pos); P(PrimitiveType.Cylinder, g, new Vector3(-.9f, 1f, 0), new Vector3(.12f, 1f, .12f), Mat(Steel, .8f, .6f)); P(PrimitiveType.Cylinder, g, new Vector3(.9f, 1f, 0), new Vector3(.12f, 1f, .12f), Mat(Steel, .8f, .6f));
            P(PrimitiveType.Cube, g, new Vector3(0, 2.1f, 0), new Vector3(2.4f, 1.2f, .12f), Mat(new Color(.05f, .08f, .15f), .3f, .6f));
            for (int i = 0; i < 5; i++) P(PrimitiveType.Cube, g, new Vector3(-.85f + i * .42f, 1.7f + i * .09f, -.08f), new Vector3(.26f, .3f + i * .18f, .04f), Mat(Cyan, 0, .5f, 1.6f));
        }

        void Lab(Transform p, Vector3 pos, int tier)
        {
            var g = Grp("Lab", p, pos); P(PrimitiveType.Cube, g, new Vector3(0, .5f, 0), new Vector3(2.4f, 1f, 2f), Mat(new Color(.82f, .87f, .95f), .2f, .6f));
            P(PrimitiveType.Cube, g, new Vector3(0, .5f, 1.01f), new Vector3(2f, .5f, .04f), Mat(Cyan, 0, .8f, 1.3f));
            P(PrimitiveType.Sphere, g, new Vector3(0, 1f, 0), new Vector3(1.5f, 1.1f, 1.5f), Mat(new Color(.4f, .8f, .95f), .4f, .9f, .35f));
            var dish = Grp("Radar", g, new Vector3(.8f, 1.1f, -.5f)); P(PrimitiveType.Cylinder, dish, new Vector3(0, .15f, 0), new Vector3(.08f, .3f, .08f), Mat(Steel, .8f, .6f));
            P(PrimitiveType.Sphere, dish, new Vector3(0, .4f, 0), new Vector3(.7f, .18f, .7f), Mat(Steel, .8f, .7f), new Vector3(25, 0, 0)); spinners.Add(dish);
            for (int i = 0; i < tier; i++) P(PrimitiveType.Cube, g, new Vector3(-1.5f - i * .5f, .3f, .6f), new Vector3(.4f, .6f, .4f), Mat(Steel, .5f, .5f));
        }

        void Shed(Transform p, Vector3 pos)
        {
            var g = Grp("Shed", p, pos); P(PrimitiveType.Cube, g, new Vector3(0, .5f, 0), new Vector3(2.2f, 1f, 1.8f), Mat(new Color(.55f, .6f, .7f), .3f, .5f));
            for (int i = 0; i < 3; i++) P(PrimitiveType.Cube, g, new Vector3(-.7f + i * .7f, 1.12f, 0), new Vector3(.62f, .28f, 1.8f), Mat(new Color(.3f, .35f, .45f), .4f, .5f), new Vector3(0, 0, 14));
            P(PrimitiveType.Cylinder, g, new Vector3(.8f, 1.5f, -.5f), new Vector3(.28f, .9f, .28f), Mat(new Color(.45f, .45f, .5f), .3f, .4f));
            P(PrimitiveType.Cube, g, new Vector3(0, .28f, .91f), new Vector3(.9f, .55f, .04f), Mat(Cyan, 0, .5f, .8f));
        }

        void Tree(Transform p, Vector3 pos)
        {
            var g = Grp("Tree", p, pos); P(PrimitiveType.Cylinder, g, new Vector3(0, .25f, 0), new Vector3(.12f, .25f, .12f), Mat(new Color(.3f, .22f, .16f), 0, .2f));
            P(PrimitiveType.Sphere, g, new Vector3(0, .8f, 0), new Vector3(.8f, .9f, .8f), Mat(new Color(.16f, .5f, .35f), 0, .2f));
        }

        // ---------- product models ----------
        GameObject Model(int cat, Transform stand)
        {
            var root = Grp("Model", stand, Vector3.zero); var gold = Mat(new Color(.9f, .7f, .25f), .9f, .7f); var blk = Mat(new Color(.07f, .08f, .1f), .3f, .6f); var sil = Mat(Steel, .85f, .75f);
            switch ((SF.Cat)cat)
            {
                case SF.Cat.CPU:
                    P(PrimitiveType.Cube, root, Vector3.zero, new Vector3(1.6f, .08f, 1.6f), Mat(Green, .2f, .5f)); P(PrimitiveType.Cube, root, new Vector3(0, .1f, 0), new Vector3(1.05f, .12f, 1.05f), sil);
                    P(PrimitiveType.Cube, root, new Vector3(0, .17f, 0), new Vector3(.55f, .02f, .55f), Mat(Cyan, 0, .5f, 1.6f));
                    for (int i = -3; i <= 3; i++) { P(PrimitiveType.Cube, root, new Vector3(i * .2f, -.05f, .84f), new Vector3(.1f, .03f, .1f), gold); P(PrimitiveType.Cube, root, new Vector3(i * .2f, -.05f, -.84f), new Vector3(.1f, .03f, .1f), gold); } break;
                case SF.Cat.GPU:
                    P(PrimitiveType.Cube, root, Vector3.zero, new Vector3(2.4f, .1f, 1.0f), Mat(new Color(.05f, .06f, .08f), .3f, .5f)); P(PrimitiveType.Cube, root, new Vector3(0, .17f, 0), new Vector3(2.3f, .24f, .95f), blk);
                    for (int i = -1; i <= 1; i += 2) { P(PrimitiveType.Cylinder, root, new Vector3(i * .6f, .3f, 0), new Vector3(.8f, .02f, .8f), Mat(new Color(.04f, .04f, .05f), .2f, .5f)); for (int b = 0; b < 5; b++) P(PrimitiveType.Cube, root, new Vector3(i * .6f, .32f, 0), new Vector3(.34f, .015f, .06f), Mat(new Color(.15f, .16f, .2f)), new Vector3(0, b * 36, 0)); P(PrimitiveType.Cylinder, root, new Vector3(i * .6f, .33f, 0), new Vector3(.14f, .02f, .14f), Mat(Cyan, 0, .5f, 1.5f)); }
                    P(PrimitiveType.Cube, root, new Vector3(0, .31f, .46f), new Vector3(2.3f, .02f, .03f), Mat(Cyan, 0, .5f, 2f)); P(PrimitiveType.Cube, root, new Vector3(-1.22f, .15f, 0), new Vector3(.05f, .7f, 1f), sil); P(PrimitiveType.Cube, root, new Vector3(.2f, -.08f, .5f), new Vector3(1.3f, .04f, .08f), gold); break;
                case SF.Cat.RAM:
                    P(PrimitiveType.Cube, root, Vector3.zero, new Vector3(2.4f, .55f, .06f), Mat(new Color(.08f, .1f, .12f), .3f, .5f)); P(PrimitiveType.Cube, root, new Vector3(0, .03f, .05f), new Vector3(2.3f, .42f, .08f), sil);
                    P(PrimitiveType.Cube, root, new Vector3(0, .22f, .1f), new Vector3(2.2f, .04f, .04f), Mat(new Color(.95f, .3f, .7f), 0, .5f, 2f)); P(PrimitiveType.Cube, root, new Vector3(0, -.3f, 0), new Vector3(2.2f, .06f, .05f), gold); break;
                case SF.Cat.Storage:
                    P(PrimitiveType.Cube, root, Vector3.zero, new Vector3(2.3f, .06f, .65f), Mat(new Color(.1f, .18f, .38f), .3f, .5f)); for (int i = 0; i < 3; i++) P(PrimitiveType.Cube, root, new Vector3(-.7f + i * .75f, .07f, 0), new Vector3(.5f, .07f, .42f), blk);
                    P(PrimitiveType.Cube, root, new Vector3(1.2f, .02f, 0), new Vector3(.12f, .05f, .55f), gold); P(PrimitiveType.Cube, root, new Vector3(0, .12f, 0), new Vector3(1.4f, .01f, .02f), Mat(Cyan, 0, .5f, 1.6f)); break;
                case SF.Cat.Battery:
                    P(PrimitiveType.Cube, root, Vector3.zero, new Vector3(1.8f, .22f, 1.1f), Mat(new Color(.9f, .75f, .2f), .4f, .5f)); P(PrimitiveType.Cube, root, new Vector3(0, .12f, 0), new Vector3(1.2f, .01f, .6f), Mat(Color.black));
                    P(PrimitiveType.Cube, root, new Vector3(0, .13f, 0), new Vector3(.8f, .01f, .1f), Mat(new Color(.3f, 1f, .5f), 0, .5f, 2f)); P(PrimitiveType.Cube, root, new Vector3(1.0f, 0, .3f), new Vector3(.2f, .05f, .18f), gold); P(PrimitiveType.Cube, root, new Vector3(1.0f, 0, -.3f), new Vector3(.2f, .05f, .18f), sil); break;
                case SF.Cat.Board:
                    P(PrimitiveType.Cube, root, Vector3.zero, new Vector3(2.0f, .06f, 2.0f), Mat(new Color(.07f, .09f, .13f), .3f, .5f)); P(PrimitiveType.Cube, root, new Vector3(-.2f, .08f, .1f), new Vector3(.55f, .08f, .55f), sil); P(PrimitiveType.Cube, root, new Vector3(-.2f, .13f, .1f), new Vector3(.4f, .02f, .4f), Mat(Cyan, 0, .5f, 1.2f));
                    for (int i = 0; i < 4; i++) P(PrimitiveType.Cube, root, new Vector3(.55f + i * .1f, .07f, .1f), new Vector3(.05f, .1f, 1.3f), Mat(new Color(.12f, .12f, .15f)));
                    P(PrimitiveType.Cube, root, new Vector3(-.2f, .07f, -.7f), new Vector3(1.5f, .06f, .1f), blk); P(PrimitiveType.Cube, root, new Vector3(-.85f, .12f, .1f), new Vector3(.2f, .16f, 1.0f), sil); P(PrimitiveType.Cube, root, new Vector3(.2f, .07f, .78f), new Vector3(1.4f, .04f, .08f), gold); break;
                case SF.Cat.Phone:
                    root.localEulerAngles = new Vector3(-12, 0, 0); P(PrimitiveType.Cube, root, Vector3.zero, new Vector3(.85f, 1.75f, .09f), Mat(new Color(.12f, .14f, .2f), .8f, .85f)); P(PrimitiveType.Cube, root, new Vector3(0, 0, -.05f), new Vector3(.78f, 1.66f, .01f), Mat(new Color(.2f, .55f, .95f), 0, .9f, 1.1f));
                    P(PrimitiveType.Cube, root, new Vector3(0, .5f, -.04f), new Vector3(.5f, .1f, .02f), Mat(Color.white, 0, .5f, .9f)); P(PrimitiveType.Cube, root, new Vector3(-.22f, .72f, .07f), new Vector3(.36f, .36f, .04f), blk);
                    for (int i = 0; i < 3; i++) P(PrimitiveType.Cylinder, root, new Vector3(-.3f + (i % 2) * .16f, .8f - (i / 2) * .16f - (i == 2 ? 0 : 0), .1f), new Vector3(.12f, .02f, .12f), Mat(new Color(.1f, .1f, .25f), 1, .95f), new Vector3(90, 0, 0)); break;
                case SF.Cat.Laptop:
                    P(PrimitiveType.Cube, root, new Vector3(0, -.3f, 0), new Vector3(2.2f, .08f, 1.5f), sil); P(PrimitiveType.Cube, root, new Vector3(0, -.25f, -.1f), new Vector3(1.9f, .02f, .7f), blk); P(PrimitiveType.Cube, root, new Vector3(0, -.25f, .5f), new Vector3(.7f, .02f, .35f), Mat(new Color(.2f, .22f, .27f)));
                    var lid = Grp("Lid", root, new Vector3(0, -.26f, -.75f)); lid.localEulerAngles = new Vector3(-20, 0, 0); P(PrimitiveType.Cube, lid, new Vector3(0, .7f, 0), new Vector3(2.2f, 1.4f, .06f), sil); P(PrimitiveType.Cube, lid, new Vector3(0, .7f, .035f), new Vector3(2.05f, 1.25f, .01f), Mat(new Color(.3f, .6f, 1f), 0, .9f, 1.2f)); break;
                default:   // OS: holo globe with orbiting app cubes
                    P(PrimitiveType.Sphere, root, Vector3.zero, Vector3.one * 1.0f, Mat(new Color(.1f, .3f, .5f), .3f, .9f, .5f)); P(PrimitiveType.Cylinder, root, Vector3.zero, new Vector3(1.8f, .02f, 1.8f), Mat(Cyan, 0, .5f, 1.5f));
                    for (int i = 0; i < 4; i++) { float a = i * 1.57f; P(PrimitiveType.Cube, root, new Vector3(Mathf.Cos(a) * .95f, Mathf.Sin(a * 2) * .3f, Mathf.Sin(a) * .95f), Vector3.one * .26f, Mat(new Color(.4f + i * .15f, .8f - i * .1f, .9f), .2f, .8f, .9f), new Vector3(30 * i, 40 * i, 0)); } break;
            }
            return root.gameObject;
        }

        void Update()
        {
            t += Time.deltaTime;
            if (Game.S != null && Time.frameCount % 30 == 0) BuildDiorama(false);
            if (homeModel != null) { homeModel.transform.localEulerAngles = new Vector3(0, t * 35f, 0); homeModel.transform.localPosition = new Vector3(0, 1.05f + Mathf.Sin(t * 1.6f) * .06f, 0); }
            if (prevModel != null) { prevYaw += 22f * Time.deltaTime; prevModel.transform.localEulerAngles = new Vector3(16, prevYaw, 0); prevModel.transform.localPosition = new Vector3(0, 1.0f, 0); }
            sway = Mathf.Sin(t * .25f) * 1.6f; if (MainCam != null) { MainCam.transform.localPosition = new Vector3(7.6f + sway * .25f, 7.4f, -10.2f); MainCam.transform.LookAt(transform.position + new Vector3(.2f, 1.2f, .3f)); }
            foreach (var s in spinners) if (s != null) s.localEulerAngles = new Vector3(0, t * 40f, 0);
            for (int i = 0; i < vans.Count; i++) { if (vans[i] == null) continue; float a = t * .35f + i * 2.1f; float r = 5.9f; vans[i].localPosition = new Vector3(Mathf.Cos(a) * r, 0, Mathf.Sin(a) * r); vans[i].localEulerAngles = new Vector3(0, -a * Mathf.Rad2Deg, 0); }
        }
    }
}
