using System.Collections.Generic;
using UnityEngine;
using UnityEngine.Rendering;
using UnityEngine.Rendering.Universal;

namespace SF
{
    // Mood lighting: warm key light with cool fill, a slow day cycle (morning, golden hour, dusk, night), light pools under lamps,
    // window / lamp glow at night, light colour grading. Quality levels keep it cheap on mid-range Android.
    public class Lighting : MonoBehaviour
    {
        public static Lighting I; public static int Mode;           // 0 auto cycle, 1 day, 2 golden hour, 3 dusk, 4 night
        public static int Quality = 2;                               // 0 low (no post), 1 medium (grading), 2 high (grading + bloom)
        public static readonly string[] ModeName = { "AUTO", "DAY", "GOLDEN HOUR", "DUSK", "NIGHT" }, QualityName = { "LOW", "MEDIUM", "HIGH" };
        static readonly float[] FixedT = { 0f, .42f, .64f, .78f, .93f };
        public float T = .42f; public float Night { get; private set; }

        struct Key { public float t, elev, azim, inten, emis, lamps, expo; public Color sun, sky, eq, gnd, bg, filter; }
        Key[] keys; Light sun; Camera cam; Volume vol; Bloom bloom; ColorAdjustments ca; Vignette vig; ShadowsMidtonesHighlights smh; Tonemapping tm;
        readonly List<Transform> pools = new List<Transform>(); Material poolMat; const float Cycle = 480f; static readonly int EM = Shader.PropertyToID("_EmissionColor");

        static Key K(float t, float elev, float azim, float inten, Color sun, Color sky, Color eq, Color gnd, Color bg, Color filter, float emis, float lamps, float expo)
        { return new Key { t = t, elev = elev, azim = azim, inten = inten, sun = sun, sky = sky, eq = eq, gnd = gnd, bg = bg, filter = filter, emis = emis, lamps = lamps, expo = expo }; }
        static Color C(float r, float g, float b) { return new Color(r, g, b); }

        public static void Init(Light sunLight, Camera camera)
        {
            if (I != null) return; var go = new GameObject("Lighting"); I = go.AddComponent<Lighting>(); I.sun = sunLight; I.cam = camera; I.Setup();
        }

        void Setup()
        {
            keys = new[] {
                K(0.00f, 14, 70, .95f, C(1f, .76f, .62f), C(.56f, .6f, .85f), C(.84f, .72f, .8f), C(.36f, .38f, .56f), C(.80f, .72f, .80f), C(1f, .95f, .96f), .7f, .6f, 0f),
                K(0.18f, 36, 78, 1.4f, C(1f, .92f, .78f), C(.62f, .78f, 1f), C(.8f, .85f, .92f), C(.45f, .5f, .62f), C(.74f, .86f, .96f), C(1f, .98f, .94f), .3f, .1f, .05f),
                K(0.42f, 44, 84, 1.55f, C(1f, .93f, .8f), C(.58f, .74f, 1f), C(.8f, .84f, .9f), C(.46f, .5f, .64f), C(.78f, .88f, .96f), C(1f, .96f, .9f), .22f, 0f, .1f),
                K(0.64f, 24, 98, 1.5f, C(1f, .72f, .44f), C(.6f, .66f, .92f), C(.94f, .76f, .66f), C(.42f, .38f, .5f), C(.97f, .8f, .6f), C(1f, .92f, .82f), .6f, .35f, .1f),
                K(0.78f, 8, 106, .85f, C(.95f, .48f, .36f), C(.34f, .38f, .7f), C(.64f, .44f, .54f), C(.22f, .24f, .42f), C(.46f, .38f, .58f), C(1f, .9f, .9f), 1.2f, .85f, .0f),
                K(0.90f, 42, 255, .6f, C(.5f, .62f, 1f), C(.16f, .22f, .44f), C(.24f, .3f, .5f), C(.1f, .12f, .24f), C(.1f, .15f, .28f), C(.9f, .95f, 1.05f), 1.8f, 1f, .15f),
                K(1.00f, 14, 70, .95f, C(1f, .76f, .62f), C(.56f, .6f, .85f), C(.84f, .72f, .8f), C(.36f, .38f, .56f), C(.80f, .72f, .80f), C(1f, .95f, .96f), .7f, .6f, 0f) };
            // post-processing volume
            var prof = ScriptableObject.CreateInstance<VolumeProfile>();
            tm = prof.Add<Tonemapping>(true); tm.mode.Override(TonemappingMode.Neutral);
            bloom = prof.Add<Bloom>(true); bloom.threshold.Override(1.05f); bloom.intensity.Override(.18f); bloom.scatter.Override(.55f);
            ca = prof.Add<ColorAdjustments>(true); ca.contrast.Override(12f); ca.saturation.Override(14f); ca.postExposure.Override(.1f); ca.colorFilter.Override(Color.white);
            vig = prof.Add<Vignette>(true); vig.intensity.Override(.24f); vig.smoothness.Override(.5f); vig.color.Override(C(.05f, .08f, .15f));
            smh = prof.Add<ShadowsMidtonesHighlights>(true); smh.shadows.Override(new Vector4(.88f, .95f, 1.1f, 0f)); smh.highlights.Override(new Vector4(1.08f, 1.0f, .9f, 0f));
            var vg = new GameObject("PostVolume"); vg.transform.SetParent(transform, false); vol = vg.AddComponent<Volume>(); vol.isGlobal = true; vol.priority = 5; vol.profile = prof;
            // light-pool material (soft radial glow under lamps)
            int n = 64; var tex = new Texture2D(n, n, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Clamp };
            for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) { float d = Vector2.Distance(new Vector2(x, y), new Vector2(n / 2f, n / 2f)) / (n / 2f); tex.SetPixel(x, y, new Color(1, 1, 1, Mathf.Pow(Mathf.Clamp01(1f - d), 1.8f))); }
            tex.Apply(); poolMat = new Material(CampusLibrary.I.shadow); poolMat.SetTexture("_BaseMap", tex); poolMat.renderQueue = 3050;
            var ad = cam.GetUniversalAdditionalCameraData(); ad.renderPostProcessing = true; ad.antialiasing = AntialiasingMode.None;
            SetQuality(Quality); Apply(.42f);
        }

        public static void SetMode(int m) { Mode = m % ModeName.Length; if (I != null && Mode != 0) I.Apply(FixedT[Mode]); }
        public static void SetQuality(int q) { Quality = Mathf.Clamp(q, 0, 2); if (I != null) I.ApplyQuality(); }
        void ApplyQuality()
        {
            var ad = cam.GetUniversalAdditionalCameraData(); ad.renderPostProcessing = Quality > 0; vol.enabled = Quality > 0; bloom.active = Quality > 1;
            sun.shadows = Quality == 0 ? LightShadows.Hard : LightShadows.Soft;
        }

        public void ClearPools() { foreach (var p in pools) if (p != null) Destroy(p.gameObject); pools.Clear(); }
        public void AddPool(Vector3 pos, float radius)
        {
            var q = GameObject.CreatePrimitive(PrimitiveType.Quad); Destroy(q.GetComponent<Collider>()); var r = q.GetComponent<Renderer>(); r.sharedMaterial = poolMat; r.shadowCastingMode = ShadowCastingMode.Off; r.receiveShadows = false;
            q.transform.SetParent(transform, false); q.transform.position = new Vector3(pos.x, .27f, pos.z); q.transform.rotation = Quaternion.Euler(90, 0, 0); q.transform.localScale = new Vector3(radius * 2f, radius * 2f, 1f); pools.Add(q.transform);
        }

        void Update()
        {
            if (Mode == 0) { T = (T + Time.deltaTime / Cycle) % 1f; Apply(T); }
        }

        void Apply(float t)
        {
            T = t; int i = 0; while (i < keys.Length - 2 && t > keys[i + 1].t) i++; var a = keys[i]; var b = keys[i + 1]; float k = Mathf.SmoothStep(0, 1, Mathf.InverseLerp(a.t, b.t, t));
            sun.transform.rotation = Quaternion.Euler(Mathf.Lerp(a.elev, b.elev, k), Mathf.LerpAngle(a.azim, b.azim, k), 0); sun.color = Color.Lerp(a.sun, b.sun, k); sun.intensity = Mathf.Lerp(a.inten, b.inten, k); sun.shadowStrength = .86f;
            RenderSettings.ambientMode = AmbientMode.Trilight; RenderSettings.ambientSkyColor = Color.Lerp(a.sky, b.sky, k); RenderSettings.ambientEquatorColor = Color.Lerp(a.eq, b.eq, k); RenderSettings.ambientGroundColor = Color.Lerp(a.gnd, b.gnd, k);
            cam.backgroundColor = Color.Lerp(a.bg, b.bg, k); float emis = Mathf.Lerp(a.emis, b.emis, k), lamps = Mathf.Lerp(a.lamps, b.lamps, k); Night = lamps;
            var lib = CampusLibrary.I; if (lib != null && lib.atlas != null) lib.atlas.SetColor(EM, Color.white * emis);
            ca.colorFilter.Override(Color.Lerp(a.filter, b.filter, k)); ca.postExposure.Override(Mathf.Lerp(a.expo, b.expo, k) + .1f); bloom.intensity.Override(.14f + .3f * lamps);
            poolMat.SetColor("_BaseColor", new Color(1f, .82f, .5f, .55f * lamps)); foreach (var p in pools) if (p != null) p.gameObject.SetActive(lamps > .02f);
        }
    }
}
