using System;
using System.Collections.Generic;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.InputSystem;

namespace SF
{
    public class PickTag : MonoBehaviour { public string key; }

    // The 3D technology campus: layout, fixed-angle isometric camera (pan / pinch-zoom / bounds), selection, living props.
    public class Campus : MonoBehaviour
    {
        public static Campus I; public static Camera Cam; public static string Selected = ""; public static event Action<string> OnSelect;
        public static Vector3 P(double px, double py, double h = 0) { return new Vector3((float)-px, (float)h, (float)-py); }   // plan (east, north) -> Unity (Blender->Unity maps x,y to -x,-z)

        Transform root; readonly Dictionary<string, Bounds> bounds = new Dictionary<string, Bounds>(); readonly Dictionary<string, PartAnim> anims = new Dictionary<string, PartAnim>();
        float size = 20f, yaw = 135f, pitch = 31f; Vector3 focus = new Vector3(2f, 0, .5f); bool auto; Vector3 tFocus; float tSize = 20f; const float OverviewSize = 20f; int builtStage = -1, builtProducts = -1, builtRivals = -1; float builtStaff = -1; readonly List<Transform> items = new List<Transform>(); float itemT;
        Transform ring; Material ringMat; float ringT; readonly List<Transform> spinners = new List<Transform>();
        class Agent { public int mode = -1; public float yaw; public Transform t, aL, aR, lL, lR; public Quaternion iaL, iaR, ilL, ilR; public List<Vector3> pts; public int next; public float speed, ph; public Vector3 pos; public float pause; public int emote; public bool breaks; }
        readonly List<Agent> agents = new List<Agent>(); class Van { public Transform t; public float dir, lane, x, speed; public Quaternion baseRot; } readonly List<Van> vans = new List<Van>();

        // input
        Vector2 dragLast; bool dragging, startedOnUI; float pressT; Vector2 pressPos; float pinchLast;

        public static void Init()
        {
            if (I != null) return; var g = new GameObject("Campus"); I = g.AddComponent<Campus>(); I.Setup();
        }

        void Setup()
        {
            var cg = new GameObject("MainCamera"); cg.tag = "MainCamera"; Cam = cg.AddComponent<Camera>(); Cam.orthographic = true; Cam.orthographicSize = size; Cam.nearClipPlane = .5f; Cam.farClipPlane = 220f;
            Cam.clearFlags = CameraClearFlags.SolidColor; Cam.backgroundColor = U.Hex("CFDDEA"); cg.transform.SetParent(transform, false);
            var lg = new GameObject("Sun"); lg.transform.SetParent(transform, false); lg.transform.rotation = Quaternion.Euler(52, 80, 0);
            var l = lg.AddComponent<Light>(); l.type = LightType.Directional; l.intensity = 1.25f; l.color = new Color(1f, .96f, .9f); l.shadows = LightShadows.Soft; l.shadowStrength = .86f; l.shadowBias = .04f; l.shadowNormalBias = .4f;
            RenderSettings.fog = false; Lighting.Init(l, Cam); Build(); ApplyCam();
        }

        // ---------------- layout ----------------
        int districtRows;
        // the AI district south of the campus: one 32x32 cell per datacenter you own, scaled by capacity and fed by its own power plant and chillers; rivals' halls stand beside their towers
        void BuildAiDistrict(GameState S)
        {
            districtRows = 0; if (S == null) return;
            for (int i = 0; i < S.sites.Count; i++)
            {
                var st = S.sites[i]; double cx = -16 + 32 * (i % 2), cy = -36 - 32 * (i / 2); districtRows = Mathf.Max(districtRows, i / 2 + 1);
                foreach (var d in new[] { new Vector2(-8, -8), new Vector2(8, -8), new Vector2(-8, 8), new Vector2(8, 8) }) Put("plot_plaza", cx + d.x, cy + d.y, 0);
                double sc = st.buildLeft > 0 ? .35 : 1.0; string dc = st.mw < 8 ? "dc_small" : st.mw < 60 ? "datacenter" : "dc_large";
                Put(dc, cx, cy + 6, 0, 0, null, sc);
                string plant = st.source == 1 ? "gas_plant" : st.source == 2 ? "solar_array" : st.source == 3 ? "smr_plant" : "substation"; Put(plant, cx + 2, cy - 9, 0, 0, null, st.buildLeft > 0 ? .35 : 1.0);
                if (st.cooling > 0) Put("chiller_plant", cx - 12, cy - 9, 0, 0, null, st.buildLeft > 0 ? .35 : 1.0);
                if (st.buildLeft > 0) { Put("pallet_crates", cx - 5, cy + 2); Put("pallet_crates", cx + 6, cy + 1, 0, 90); }
            }
            int ri = 0; foreach (var cp in S.comps)
            {
                if (!Corp.Alive(cp) || ri >= 7) continue; if (cp.ai.sites.Count > 0) { double mw = 0; foreach (var x in cp.ai.sites) mw += x.mw; Put("dc_small", -42.5, -21 + ri * 7.2, 0, 0, null, .55 + Mathf.Min(.5f, (float)mw / 200f)); } ri++;
            }
        }

        // city life that mirrors the player's real choices: facilities, supply chain, the app store, protests and the courts
        readonly List<Transform> drones = new List<Transform>();
        void BuildLife(GameState S)
        {
            drones.Clear(); if (S == null) return; int b = LifeSig(S);
            if ((b & 1) != 0) { Put("cafe", -14, 20.5); Put("gym", 14, 20.5); Put("billboard", -27, 21.5, 0, 0); Put("billboard", 27, 21.5, 0, 0); }
            if ((b & 4) != 0) Put("wafer_fab", 31.5, 3, 0, 270);
            if ((b & 2) != 0) Put("port_crane", 31.5, -14, 0, 270);
            if ((b & 8) != 0) Put("app_store", 31.5, 14, 0, 270);
            if ((b & 16) != 0) Put("court", -32.5, 20.5);
            if ((b & 32) != 0) Put("protest_crowd", 0, -9.4);
            if ((b & 2) != 0) { var mu = Put("museum", 0, 21.8); if (mu != null) Pickable("museum", mu, .5); balloon = Put("hot_air_balloon", 0, 0, 14); }
            if ((b & 1) != 0) Put("food_truck", 7.4, -8.0, 0, 90);
            if ((b & 128) != 0) { Put("wind_turbine", -34, 24); Put("wind_turbine", 34, -24); }
            if ((b & 256) != 0) Put("ground_station", -33, -24);
            if ((b & 512) != 0) Put("quantum_lab", 31.5, 22, 0, 270);
            if ((b & 1024) != 0) Put("statue", -7.2, -9.8);
            // cause and effect you can see: customers queue when a product sells, parts pile up when the factory cannot keep up, milestones add buildings
            if ((b & 2048) != 0) { Put("shopper_queue", 20, 4.6, 0, 0, null, (b & 4096) != 0 ? 1.0 : .7); if ((b & 4096) != 0) Put("shopper_queue", 25.5, 5.6, 0, 0, null, .9); }
            if ((b & 8192) != 0) { Put("pallet_crates", 14.2, -3.4); Put("pallet_crates", 15.6, -3.9, 0, 40); Put("pallet_crates", 16.4, -3.0, 0, 15); Put("pallet_crates", 13.4, -4.4, 0, 70); }
            if ((b & 2) != 0) Put("university", -17, -22.5);
            if ((b & 8) != 0) Put("cell_tower", 25, -21.5);
            if ((b & 32768) != 0) { Put("parking_garage", 0, -22.5); Put("ev_charger", -6.5, -20); Put("ev_charger", 6.5, -20); }
            if ((b & 16384) != 0) Put("stock_exchange", 17, -22.5);
            if ((b & 1) != 0) for (int i = 0; i < 2; i++) { var d = Put("drone", 20, -10, 6); if (d != null) { d.name = "drone" + i; drones.Add(d.transform); } }
        }
        // weather: some stretches of days it rains (particles that follow the camera, a rain bed in the soundtrack)
        public static bool ForceRain;   // smoke test hook
        ParticleSystem rain; bool raining;
        void MakeRain()
        {
            var lib = CampusLibrary.I; if (lib == null) return; var go = new GameObject("Rain"); go.transform.SetParent(transform, false); go.transform.rotation = Quaternion.Euler(90, 0, 0); rain = go.AddComponent<ParticleSystem>();
            var m = rain.main; m.loop = true; m.startLifetime = .7f; m.startSpeed = 24f; m.startSize = .09f; m.maxParticles = 1500; m.simulationSpace = ParticleSystemSimulationSpace.World; m.startColor = new Color(.42f, .58f, .85f, .8f);
            var sh = rain.shape; sh.shapeType = ParticleSystemShapeType.Box; sh.scale = new Vector3(46, 34, 1); var em = rain.emission; em.rateOverTime = 0;
            var r = go.GetComponent<ParticleSystemRenderer>(); r.renderMode = ParticleSystemRenderMode.Stretch; r.lengthScale = 2.5f; r.velocityScale = .02f; var t = new Texture2D(2, 2); t.SetPixels(new[] { Color.white, Color.white, Color.white, Color.white }); t.Apply();
            var mat = new Material(lib.shadow); mat.SetTexture("_BaseMap", t); mat.SetColor("_BaseColor", Color.white); mat.renderQueue = 3200; r.sharedMaterial = mat; r.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off;
        }
        void UpdateWeather()
        {
            var S = Game.S; bool want = ForceRain || (S != null && ((S.day / 9 + Game.Month * 3) % 6 == 0)); if (want != raining) { raining = want; Sfx.Raining = want; }
            if (rain != null) { rain.transform.position = focus + new Vector3(0, 13f, 0); var em = rain.emission; em.rateOverTime = raining ? 520f : 0f; }
        }

        GameObject balloon;
        void UpdateDrones()
        {
            if (balloon != null) { float ba = Time.time * .04f; balloon.transform.position = P(Mathf.Cos(ba) * 20, Mathf.Sin(ba) * 12, 14f + Mathf.Sin(Time.time * .5f) * .6f); balloon.transform.rotation = Quaternion.Euler(0, Time.time * 6f, 0); }
            for (int i = 0; i < drones.Count; i++) if (drones[i] != null) { float a = Time.time * .5f + i * Mathf.PI, r = 7f + i * 2f; drones[i].position = P(20 + Mathf.Cos(a) * r, -10 + Mathf.Sin(a) * r * .6f, 6.5f + Mathf.Sin(Time.time + i) * .4f); drones[i].rotation = Quaternion.Euler(0, -a * Mathf.Rad2Deg, 0); }
        }

        GameObject Put(string model, double px, double py, double h = 0, double yawDeg = 0, Transform parent = null, double scale = 1.0)
        {
            var go = CampusLibrary.Make(model, parent != null ? parent : root); if (go == null) { Debug.LogWarning("missing model " + model); return null; }
            go.transform.position = P(px, py, h); go.transform.rotation = Quaternion.Euler(0, (float)yawDeg, 0) * go.transform.rotation; go.transform.localScale = go.transform.localScale * (float)scale; return go;
        }

        void Pickable(string key, GameObject go, double padd = 0)
        {
            var rs = go.GetComponentsInChildren<Renderer>(); var b = rs[0].bounds; foreach (var r in rs) b.Encapsulate(r.bounds); float pad = (float)padd; b.Expand(new Vector3(pad, 0, pad)); bounds[key] = b;
            var c = new GameObject("Pick_" + key); c.transform.SetParent(go.transform.parent, true); c.transform.position = b.center; var bc = c.AddComponent<BoxCollider>(); bc.size = b.size; c.AddComponent<PickTag>().key = key;
        }

        public void Build()
        {
            if (root != null) Destroy(root.gameObject); bounds.Clear(); anims.Clear(); spinners.Clear(); agents.Clear(); vans.Clear();
            if (Lighting.I != null) Lighting.I.ClearPools(); root = new GameObject("World").transform; root.SetParent(transform, false); var S = Game.S; int stage = S != null ? S.stage : 0; builtStage = stage; builtStaff = S != null ? S.staff.Count : 0; builtProducts = S != null ? S.products.Count : 0; builtRivals = RivalSig();
            // island base + plots
            Put("base_island", 0, 0, 0);
            string[] pk = { "lab", "hq", "studio", "park", "sign", "factory" }; float[,] pp = { { -20, 10 }, { 0, 10 }, { 20, 10 }, { -20, -10 }, { 0, -10 }, { 20, -10 } };
            for (int i = 0; i < 6; i++) Put(pk[i] == "park" ? "plot_grass" : "plot_plaza", pp[i, 0], pp[i, 1], 0);
            for (int x = -30; x <= 30; x += 4) Put(Mathf.Abs(x) == 10 ? "road_cross" : "road_straight", x, 0);
            foreach (int sx in new[] { -10, 10 }) for (int y = -20; y <= 20; y += 4) if (y != 0) Put("road_straight", sx, y, 0, 90);
            // buildings
            var hq = Put(stage >= 3 ? "hq_l3" : stage >= 2 ? "hq_l2" : "hq_l1", 0, 10); Pickable("hq", hq, .5); anims["hq"] = hq.GetComponent<PartAnim>();
            var lab = Put("lab", -20, 10); Pickable("lab", lab, .5); anims["lab"] = lab.GetComponent<PartAnim>();
            var studio = Put("studio", 20, 10); Pickable("studio", studio, .5); anims["studio"] = studio.GetComponent<PartAnim>();
            var fac = Put("factory", 20, -10); Pickable("factory", fac, .5); anims["factory"] = fac.GetComponent<PartAnim>();
            FillPedestals(studio);
            // rival skyline: one tower per living competitor, taller with market share; a bankrupt rival disappears
            int ri = 0; if (S != null) foreach (var cp in S.comps) { if (!Corp.Alive(cp) || ri >= 7) continue; Put(cp.mega ? "gulugulu_tower" : "rival_tower_" + Mathf.Clamp(cp.arch, 0, 4), -32.5, -21 + ri * 7.2, 0, 0, null, cp.mega ? .7 + Mathf.Min(.5f, cp.share * 1.2f) : .75 + Mathf.Min(.5f, cp.share * 1.4f)); ri++; }
            BuildAiDistrict(S); BuildLife(S);
            var sign = Put("sign_company", 0, -6.4); Pickable("sign", sign, 1.2);
            // park
            Put("pond", -20, -10); foreach (var q in new[] { new Vector2(-25, -5), new Vector2(-15, -5), new Vector2(-25, -15), new Vector2(-15, -15), new Vector2(-27, -10), new Vector2(-13, -10) }) Put(q.x < -20 ? "tree_a" : "tree_b", q.x, q.y);
            Put("bench", -20, -5.2, 0, 0); Put("bench", -20, -14.8, 0, 180); Put("bench", -24.6, -10, 0, 90); Put("bench", -15.4, -10, 0, 270); foreach (var q in new[] { new Vector2(-24, -7), new Vector2(-16, -13), new Vector2(-24, -13) }) Put("bush", q.x, q.y);
            // sign plaza + hq plaza
            if (S != null && S.me.units > 0 && S.sites.Count == 0) Put("datacenter", 0, -14.5, 0, 0, null, .85); else { Put("bench", -4.5, -12.5, 0, 0); Put("bench", 4.5, -12.5, 0, 0); }   // your AI clusters get a real building
            Put("planter", -3.4, -6.4, 0, 0); Put("planter", 3.4, -6.4, 0, 0); Put("tree_a", -7, -16.5); Put("tree_a", 7, -16.5); Put("tree_b", -7, -4); Put("tree_b", 7, -4);
            Put("planter", -3.6, 4.2); Put("planter", 3.6, 4.2); Put("tree_a", -7, 16.5); Put("tree_a", 7, 16.5); Put("tree_b", -7.2, 4); Put("tree_b", 7.2, 4);
            Put("tree_a", -27, 16.5); Put("tree_b", -27, 3.5); Put("tree_a", 27, 16.5); Put("tree_b", 12.8, 4); Put("tree_b", 27, -16.5); Put("tree_a", 12.8, -16.5);
            for (int x = -24; x <= 24; x += 8) { Lamp(x, 2.6, 180); Lamp(x + 4, -2.6, 0); }
            Lamp(-9.4, 7, 0); Lamp(9.4, 7, 0); Lamp(-9.4, -7, 180); Lamp(9.4, -7, 180);
            // outdoor life: fountain, cafe, bus stop, flower beds, parked cars
            Put("flower_bed", -4.2, -9.4); Put("flower_bed", 4.2, -9.4);
            if (!(S != null && S.me.units > 0 && S.sites.Count == 0)) { Put("fountain", 0, -12.4); Put("kiosk", -2.6, -16.3); Put("umbrella_table", 1.8, -16.0); Put("umbrella_table", -6.0, -13.6); Put("bike_rack", 6.4, -15.8, 0, 90); }   // the datacenter takes the plaza
            Put("bus_stop", -4.5, 3.4); Put("flower_bed", -24, 3.7); Put("flower_bed", -16, 3.7); Put("flower_bed", 14.5, 3.7); Put("flower_bed", 25.5, 3.7); Put("tree_c", -27.2, 3.8); Put("tree_c", 27.2, -3.8); Put("tree_c", -13.2, -16.8);
            Put("car_blue", -6.8, -3.4); Put("car_red", 5.0, -3.4); Put("car_white", 7.4, 3.4); Put("car_blue", 18.5, 3.4, 0, 180);
            // life: staff at their desks, walkers, traffic, conveyor goods
            SpawnSeats(); SpawnAgents(); SpawnVans(); SpawnItems();
            // selection ring
            if (rain == null) MakeRain(); if (ring == null) MakeRing(); if (ring != null) ring.gameObject.SetActive(false); if (!string.IsNullOrEmpty(Selected)) Select(Selected, false);
        }

        void Lamp(double x, double y, double yawDeg) { Put("lamp", x, y, 0, yawDeg); if (Lighting.I != null) Lighting.I.AddPool(P(x + (yawDeg == 180 ? -.5 : .5), y), 2.8f); }

        void MakeRing()
        {
            int n = 128; var t = new Texture2D(n, n, TextureFormat.RGBA32, false) { wrapMode = TextureWrapMode.Clamp };
            for (int y = 0; y < n; y++) for (int x = 0; x < n; x++)
                {
                    float dx = Mathf.Max(0, Mathf.Abs(x - n / 2f + .5f) - (n / 2f - 14)), dy = Mathf.Max(0, Mathf.Abs(y - n / 2f + .5f) - (n / 2f - 14)); float d = Mathf.Sqrt(dx * dx + dy * dy);
                    float a = Mathf.Clamp01(1f - Mathf.Abs(d - 11f) / 3.2f); a = Mathf.Max(a, .1f * Mathf.Clamp01((12f - d) / 4f) * (Mathf.Abs(x - n / 2f) < n / 2f - 2 ? 1 : 0));
                    t.SetPixel(x, y, new Color(.26f, .78f, .84f, a * .95f));
                }
            t.Apply(); var lib = CampusLibrary.I; ringMat = new Material(lib.shadow); ringMat.SetTexture("_BaseMap", t); ringMat.SetColor("_BaseColor", Color.white); ringMat.renderQueue = 3100;
            var go = GameObject.CreatePrimitive(PrimitiveType.Quad); Destroy(go.GetComponent<Collider>()); go.GetComponent<Renderer>().sharedMaterial = ringMat; go.GetComponent<Renderer>().shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off;
            go.transform.SetParent(transform, false); go.transform.rotation = Quaternion.Euler(90, 0, 0); ring = go.transform;
        }

        // ---------------- agents and traffic ----------------
        void SpawnAgents()
        {
            // from stage 1 three more people use the cafe and the gym
            var S = Game.S; int count = Mathf.Clamp(S != null ? 3 + Game.Count(Dept.Marketing) * 2 + S.staff.Count / 6 : 5, 5, 12); int baseCount = count; if (S != null && S.stage >= 1) count += 3; string[] models = { "worker_cyan", "worker_green", "worker_cyan", "worker_green", "worker_blue" };
            Vector2[][] routes = {
                new[] { new Vector2(-6.5f, 3.6f), new Vector2(6.5f, 3.6f), new Vector2(6.5f, 4.4f), new Vector2(-6.5f, 4.4f) },
                new[] { new Vector2(-27f, 2.9f), new Vector2(27f, 2.9f), new Vector2(27f, -2.9f), new Vector2(-27f, -2.9f) },
                new[] { new Vector2(-27f, -2.9f), new Vector2(-12.5f, -2.9f), new Vector2(-12.5f, -17f), new Vector2(-27f, -17f) },
                new[] { new Vector2(-24f, -6f), new Vector2(-16f, -6f), new Vector2(-16f, -14f), new Vector2(-24f, -14f) },
                new[] { new Vector2(-6.5f, -3.5f), new Vector2(6.5f, -3.5f), new Vector2(6.5f, -16f), new Vector2(-6.5f, -16f) },
                new[] { new Vector2(-23.5f, 6.1f), new Vector2(-16.5f, 6.1f) }, new[] { new Vector2(15f, -14.6f), new Vector2(25f, -14.6f) },
                new[] { new Vector2(13f, 2.8f), new Vector2(13f, 16.5f), new Vector2(27f, 16.5f), new Vector2(27f, 2.8f) },
                new[] { new Vector2(-14f, 17.6f), new Vector2(-8f, 17.6f) }, new[] { new Vector2(14f, 17.6f), new Vector2(8f, 17.6f) }, new[] { new Vector2(-14f, 17.6f), new Vector2(14f, 17.6f) },
            };
            for (int i = 0; i < count; i++)
            {
                var route = routes[i < baseCount ? i % 8 : 8 + (i - baseCount) % 3]; var go = new GameObject("Agent"); go.transform.SetParent(root, false); var m = CampusLibrary.Make(i >= baseCount ? new[] { "worker_chef", "worker_courier", "worker_ceo" }[(i - baseCount) % 3] : models[i % models.Length], go.transform); if (m == null) { Destroy(go); continue; }
                m.GetComponent<PartAnim>().enabled = false; Func<string, Transform> F = n => { foreach (var t in m.GetComponentsInChildren<Transform>()) if (t.name == n) return t; return null; };
                var a = new Agent { t = go.transform, aL = F("arm_l"), aR = F("arm_r"), lL = F("leg_l"), lR = F("leg_r"), speed = 1.5f + (i % 3) * .25f, ph = i * .9f, pts = new List<Vector3>(), breaks = i >= baseCount };
                foreach (var r in route) a.pts.Add(P(r.x, r.y, .24f)); a.next = (i + 1) % a.pts.Count; a.pos = Vector3.Lerp(a.pts[i % a.pts.Count], a.pts[a.next], (i * .37f) % 1f); go.transform.position = a.pos;
                if (a.aL) a.iaL = a.aL.rotation; if (a.aR) a.iaR = a.aR.rotation; if (a.lL) a.ilL = a.lL.rotation; if (a.lR) a.ilR = a.lR.rotation; agents.Add(a);
            }
        }

        void SpawnVans()
        {
            var S0 = Game.S; int nv = S0 != null && S0.stage >= 2 ? 5 : 3;   // a bus and an EV join the traffic from stage 2
            for (int i = 0; i < nv; i++)
            {
                var go = CampusLibrary.Make(new[] { "van", "car_blue", "car_red", "bus", "ev_car" }[i], root); if (go == null) break; go.GetComponent<PartAnim>().enabled = false;
                vans.Add(new Van { t = go.transform, baseRot = go.transform.rotation, dir = i % 2 == 0 ? 1 : -1, lane = i % 2 == 0 ? -.85f : .85f, x = -28 + i * 13, speed = 3.0f + i * .4f });
            }
        }

        static int RivalSig() { var S = Game.S; if (S == null) return 0; int h = S.comps.Count * 131 + (S.me.units > 0 ? 7 : 0) + S.sites.Count * 17; foreach (var x in S.sites) h = h * 3 + (x.buildLeft > 0 ? 1 : 2) + x.source * 5; foreach (var c in S.comps) h = h * 31 + c.ai.sites.Count; foreach (var c in S.comps) h = h * 31 + c.status + 1; return h * 31 + LifeSig(S); }
        static int LifeSig(GameState S) { int b = 0; if (S.stage >= 1) b |= 1; if (S.stage >= 2) b |= 2; if (S.products.Exists(p => p.state == (int)PState.OnMarket && p.cat <= 1)) b |= 4; if (S.products.Exists(p => p.state == (int)PState.OnMarket && p.cat == (int)Cat.OS)) b |= 8; if (S.comps.Exists(c => c.ai.cases > 0)) b |= 16; if (S.net.camps.Exists(c => c.owner == -1 && c.kind == 0)) b |= 32; if (S.net.camps.Exists(c => c.owner == -1 && c.kind == 1)) b |= 64; if (S.sites.Count > 0) b |= 128; if (S.osBase[0] > 1e5f) b |= 256; if (S.stage >= 3) b |= 512; int gm = S.goalMask, gc = 0; while (gm != 0) { gc += gm & 1; gm >>= 1; } if (gc >= 4) b |= 1024;
            float sold = 0; bool short0 = false; foreach (var p in S.products) if (p.state == (int)PState.OnMarket) { sold += p.lastSold; if (p.lastSold > 0 && p.shortfall > p.lastSold * .3f) short0 = true; }
            if (sold > 0) b |= 2048; if (sold > 3000) b |= 4096; if (short0) b |= 8192; if (S.round >= 4) b |= 16384; if (S.staff.Count >= 12) b |= 32768; return b; }

        void FillPedestals(GameObject studio)
        {
            var S = Game.S; var slots = new List<Transform>(); foreach (var t in studio.GetComponentsInChildren<Transform>()) if (t.name.StartsWith("slot_")) slots.Add(t);
            slots.Sort((a, b) => a.position.x.CompareTo(b.position.x)); string[] cm = { "cpu", "gpu", "ram", "ssd", "battery", "board", "phone", "laptop", "os_panel" }; var picks = new List<string>();
            if (S != null) for (int i = S.products.Count - 1; i >= 0 && picks.Count < 4; i--) { var p = S.products[i]; if (p.state == (int)PState.Retired) continue; if (!picks.Contains(cm[p.cat])) picks.Add(cm[p.cat]); }
            foreach (var d in new[] { "cpu", "gpu", "laptop", "phone" }) if (picks.Count < 4 && !picks.Contains(d)) picks.Add(d);
            for (int i = 0; i < slots.Count && i < picks.Count; i++)
            {
                var pm = CampusLibrary.Make(picks[i], root); if (pm == null) continue; var rs = pm.GetComponentsInChildren<Renderer>(); var b = rs[0].bounds; foreach (var r in rs) b.Encapsulate(r.bounds);
                pm.transform.localScale = pm.transform.localScale * (1.05f / Mathf.Max(.1f, Mathf.Max(b.size.x, Mathf.Max(b.size.y, b.size.z)))); pm.transform.position = slots[i].position; spinners.Add(pm.transform);
            }
        }

        void SpawnSeats()
        {
            var S = Game.S; if (S == null) return;
            // x, y (building-local plan), mode (1 sit, 0 stand), yaw (180 = face +Y plan)
            var lab = new[] { new Vector4(3.4f, .15f, 1, 180), new Vector4(3.4f, -2.05f, 1, 180), new Vector4(-1.4f, -.85f, 0, 180), new Vector4(.9f, -1.1f, 0, 0), new Vector4(-.4f, -3.25f, 0, 180) };
            var studio = new[] { new Vector4(-2.9f, 1.85f, 1, 180), new Vector4(0, 1.85f, 1, 180), new Vector4(2.9f, 1.85f, 1, 180), new Vector4(.9f, -1.75f, 0, 180) };
            var factory = new[] { new Vector4(-4.9f, -4.05f, 1, 180), new Vector4(-4.2f, -1.75f, 0, 180), new Vector4(-.8f, -1.75f, 0, 180), new Vector4(2.6f, -1.75f, 0, 180), new Vector4(4.0f, -3.75f, 0, 180) };
            Seats(lab, -20, 10, Game.Count(Dept.RnD), "worker_lab"); Seats(studio, 20, 10, Game.Engineers, "worker_blue"); Seats(factory, 20, -10, Game.Count(Dept.Production), "worker_hardhat");
        }

        void Seats(Vector4[] seats, double ox, double oy, int count, string model)
        {
            for (int i = 0; i < Mathf.Min(count, seats.Length); i++)
            {
                var s = seats[i]; var go = new GameObject("Worker"); go.transform.SetParent(root, false); var m = CampusLibrary.Make(model, go.transform); if (m == null) { Destroy(go); continue; }
                m.GetComponent<PartAnim>().enabled = false; Func<string, Transform> F = n => { foreach (var t in m.GetComponentsInChildren<Transform>()) if (t.name == n) return t; return null; };
                var a = new Agent { t = go.transform, aL = F("arm_l"), aR = F("arm_r"), lL = F("leg_l"), lR = F("leg_r"), mode = (int)s.z, yaw = s.w, ph = i * 1.7f };
                go.transform.position = P(ox + s.x, oy + s.y, s.z > .5f ? .2f : .28f); go.transform.rotation = Quaternion.Euler(0, s.w, 0); a.pos = go.transform.position;
                if (a.aL) a.iaL = Quaternion.Inverse(go.transform.rotation) * a.aL.rotation; if (a.aR) a.iaR = Quaternion.Inverse(go.transform.rotation) * a.aR.rotation; if (a.lL) a.ilL = Quaternion.Inverse(go.transform.rotation) * a.lL.rotation; if (a.lR) a.ilR = Quaternion.Inverse(go.transform.rotation) * a.lR.rotation;
                agents.Add(a);
            }
        }

        void SpawnItems()
        {
            for (int i = 0; i < 7; i++) { var go = CampusLibrary.Make(i % 3 == 2 ? "item_chip" : "item_box", root); if (go == null) break; go.GetComponent<PartAnim>().enabled = false; items.Add(go.transform); }
        }

        // ---------------- selection ----------------
        public void Select(string key, bool notify = true)
        {
            Selected = key ?? ""; Bounds b;
            if (ring != null) { bool ok = !string.IsNullOrEmpty(Selected) && bounds.TryGetValue(Selected, out b); ring.gameObject.SetActive(ok); if (ok) { b = bounds[Selected]; ring.position = new Vector3(b.center.x, .42f, b.center.z); ring.localScale = new Vector3(b.size.x + 1.2f, b.size.z + 1.2f, 1); ring.rotation = Quaternion.Euler(90, 0, 0); } }
            if (ok2(Selected)) { var bb = bounds[Selected]; var right = Quaternion.Euler(0, yaw, 0) * Vector3.right; tSize = 13.5f; tFocus = new Vector3(bb.center.x, 0, bb.center.z) + right * (tSize * Cam.aspect * .30f); auto = true; }
            else { tSize = OverviewSize; tFocus = new Vector3(2f, 0, .5f); auto = true; }
            if (notify && OnSelect != null) OnSelect(Selected);
        }
        bool ok2(string k) { return !string.IsNullOrEmpty(k) && bounds.ContainsKey(k); }
        public static void Deselect() { if (I != null) I.Select("", true); }
        public void Look(Vector3 p, float sz) { auto = true; tFocus = p; tSize = sz; }
        public void FocusOn(string key) { Bounds b; if (bounds.TryGetValue(key, out b)) focus = new Vector3(b.center.x, 0, b.center.z); ClampFocus(); ApplyCam(); }

        // ---------------- camera ----------------
        void ClampFocus() { focus.x = Mathf.Clamp(focus.x, -28f, 28f); focus.z = Mathf.Clamp(focus.z, -20f, 20f + 32f * districtRows + (districtRows > 0 ? 8f : 0f)); size = Mathf.Clamp(size, 7f, 24f); }
        void ApplyCam()
        {
            ClampFocus(); var rot = Quaternion.Euler(pitch, yaw, 0); Cam.orthographicSize = size; Cam.transform.rotation = rot; Cam.transform.position = focus - rot * Vector3.forward * 70f;
        }

        void Update()
        {
            if (Game.S != null && (Game.S.stage != builtStage || Mathf.Abs(Game.S.staff.Count - builtStaff) >= 2 || Game.S.products.Count != builtProducts || RivalSig() != builtRivals)) Build();
            var S = Game.S; if (S != null)
            {
                float prod = 0; foreach (var p in S.products) if (p.state == (int)PState.OnMarket && p.lastSold > 0) prod = 1; PartAnim a;
                if (anims.TryGetValue("factory", out a) && a) a.run = Mathf.Lerp(a.run, prod > 0 ? 1f : .2f, Time.deltaTime * 2);
                if (anims.TryGetValue("lab", out a) && a) a.run = Mathf.Lerp(a.run, S.projects.Count > 0 ? 1f : .2f, Time.deltaTime * 2);
                if (anims.TryGetValue("studio", out a) && a) a.run = Mathf.Lerp(a.run, S.products.Exists(p => p.state == (int)PState.Developing) ? 1f : .3f, Time.deltaTime * 2);
                if (anims.TryGetValue("hq", out a) && a) a.run = 1f;
            }
            if (auto) { float k = 1f - Mathf.Exp(-Time.deltaTime * 5f); focus = Vector3.Lerp(focus, tFocus, k); size = Mathf.Lerp(size, tSize, k); ApplyCam(); if ((focus - tFocus).sqrMagnitude < .01f && Mathf.Abs(size - tSize) < .05f) auto = false; }
            foreach (var s in spinners) if (s != null) s.Rotate(Vector3.up, 24f * Time.deltaTime, Space.World);
            UpdateWeather(); UpdateDrones(); UpdateAgents(Time.deltaTime); UpdateVans(Time.deltaTime); UpdateItems(Time.deltaTime);
            if (ring != null && ring.gameObject.activeSelf) { ringT += Time.deltaTime; float k = .5f + .5f * Mathf.Sin(ringT * 3f); ringMat.SetColor("_BaseColor", new Color(1, 1, 1, .55f + .45f * k)); }
            HandleInput();
        }

        float celebrate; public void Celebrate() { celebrate = 3.4f; }
        void UpdateAgents(float dt)
        {
            if (celebrate > 0) celebrate -= dt;
            foreach (var a in agents)
            {
                if (a.t == null) continue;
                if (celebrate > 0)   // launch day: everybody cheers, walkers jump
                {
                    var cq = a.t.rotation; float up = -150f + Mathf.Sin(Time.time * 9f + a.ph) * 20f;
                    if (a.aL) a.aL.rotation = cq * Quaternion.AngleAxis(up, Vector3.right) * a.iaL; if (a.aR) a.aR.rotation = cq * Quaternion.AngleAxis(up, Vector3.right) * a.iaR;
                    if (a.mode < 0) { a.t.position = a.pos + Vector3.up * Mathf.Abs(Mathf.Sin(Time.time * 7f + a.ph)) * .24f; if (a.lL) a.lL.rotation = cq * a.ilL; if (a.lR) a.lR.rotation = cq * a.ilR; }
                    continue;
                }
                if (a.mode >= 0)
                {
                    var rq = a.t.rotation; float typ = Mathf.Sin(Time.time * 7f + a.ph) * 7f;
                    if (a.mode == 1) { if (a.lL) a.lL.rotation = rq * Quaternion.AngleAxis(-84, Vector3.right) * a.ilL; if (a.lR) a.lR.rotation = rq * Quaternion.AngleAxis(-84, Vector3.right) * a.ilR; if (a.aL) a.aL.rotation = rq * Quaternion.AngleAxis(-62 + typ, Vector3.right) * a.iaL; if (a.aR) a.aR.rotation = rq * Quaternion.AngleAxis(-62 - typ, Vector3.right) * a.iaR; }
                    else { if (a.aL) a.aL.rotation = rq * Quaternion.AngleAxis(-35 + typ * 1.4f, Vector3.right) * a.iaL; if (a.aR) a.aR.rotation = rq * Quaternion.AngleAxis(-30 - typ, Vector3.right) * a.iaR; }
                    continue;
                }
                if (a.pause > 0)   // coffee or gym break: stand, drink or wave
                {
                    a.pause -= dt; a.t.position = a.pos; var pq = a.t.rotation; if (a.lL) a.lL.rotation = pq * a.ilL; if (a.lR) a.lR.rotation = pq * a.ilR; if (a.aL) a.aL.rotation = pq * a.iaL;
                    if (a.aR) a.aR.rotation = pq * Quaternion.AngleAxis(a.emote == 1 ? -125f + Mathf.Sin(Time.time * 2f) * 6f : -150f + Mathf.Sin(Time.time * 8f) * 25f, Vector3.right) * a.iaR; continue;
                }
                var tgt = a.pts[a.next]; var d = tgt - a.pos; d.y = 0;
                if (d.magnitude < .15f) { a.next = (a.next + 1) % a.pts.Count; if (a.breaks) { a.pause = 2.2f + (a.ph % 1f) * 2f; a.emote = 1 + (int)(a.ph * 3f) % 2; } continue; }
                var dir = d.normalized; a.pos += dir * a.speed * dt; a.t.position = a.pos; a.t.rotation = Quaternion.Slerp(a.t.rotation, Quaternion.LookRotation(dir), dt * 8f);
                float sw = Mathf.Sin(Time.time * a.speed * 4.2f + a.ph) * 38f; var rt = a.t.rotation; var inv = Quaternion.Inverse(Quaternion.identity);
                if (a.lL) a.lL.rotation = rt * Quaternion.AngleAxis(sw, Vector3.right) * a.ilL; if (a.lR) a.lR.rotation = rt * Quaternion.AngleAxis(-sw, Vector3.right) * a.ilR;
                if (a.aL) a.aL.rotation = rt * Quaternion.AngleAxis(-sw * .8f, Vector3.right) * a.iaL; if (a.aR) a.aR.rotation = rt * Quaternion.AngleAxis(sw * .8f, Vector3.right) * a.iaR;
            }
        }

        void UpdateItems(float dt)
        {
            if (items.Count == 0) return; PartAnim f; float run = anims.TryGetValue("factory", out f) && f ? f.run : 0; itemT += dt * .9f * run;
            for (int i = 0; i < items.Count; i++) { if (items[i] == null) continue; float u = Mathf.Repeat(itemT + i / (float)items.Count * 1f, 1f); items[i].position = P(20 + Mathf.Lerp(-6.0f, 4.4f, u), -9.8, .59); items[i].gameObject.SetActive(run > .3f); }
        }

        void UpdateVans(float dt)
        {
            foreach (var v in vans)
            {
                v.x += v.dir * v.speed * dt; if (v.x > 33) v.x = -33; if (v.x < -33) v.x = 33; v.t.position = P(v.x, v.lane, .12f);
                v.t.rotation = Quaternion.Euler(0, v.dir > 0 ? 0f : 180f, 0) * v.baseRot;   // keep the FBX root rotation: overwriting it is what tipped the cars over
            }
        }

        // ---------------- input: drag pan, pinch zoom, tap select ----------------
        bool OverUI(int id) { return EventSystem.current != null && (id < 0 ? EventSystem.current.IsPointerOverGameObject() : EventSystem.current.IsPointerOverGameObject(id)); }

        void HandleInput()
        {
            if (UIM.ModalOpen || Cam == null) return;
            var ts = Touchscreen.current; float upp = 2f * size / Screen.height;
            if (ts != null && ts.touches.Count > 0)
            {
                int n = 0; var active = new List<UnityEngine.InputSystem.Controls.TouchControl>(); foreach (var t in ts.touches) if (t.press.isPressed) { n++; active.Add(t); }
                if (n >= 2) { auto = false; float d = Vector2.Distance(active[0].position.ReadValue(), active[1].position.ReadValue()); if (pinchLast > 0) { size *= pinchLast / Mathf.Max(1f, d); ApplyCam(); } pinchLast = d; dragging = false; return; }
                pinchLast = 0;
                if (n == 1) { var t = active[0]; Vector2 pos = t.position.ReadValue(); if (t.press.wasPressedThisFrame) { Begin(pos, OverUI(t.touchId.ReadValue())); } else Move(pos, upp); }
                else if (dragging || pressT > 0) End();
                return;
            }
            var ms = Mouse.current; if (ms == null) return; Vector2 mp = ms.position.ReadValue();
            float sc = ms.scroll.ReadValue().y; if (Mathf.Abs(sc) > .1f && !OverUI(-1)) { auto = false; size *= sc > 0 ? .92f : 1.08f; ApplyCam(); }
            if (ms.leftButton.wasPressedThisFrame) Begin(mp, OverUI(-1)); else if (ms.leftButton.isPressed) Move(mp, upp); else if (ms.leftButton.wasReleasedThisFrame) End();
        }

        void Begin(Vector2 pos, bool ui) { if (!ui) auto = false; startedOnUI = ui; dragging = !ui; dragLast = pos; pressPos = pos; pressT = Time.unscaledTime; }
        void Move(Vector2 pos, float upp)
        {
            if (!dragging) return; var d = pos - dragLast; dragLast = pos; if (d.sqrMagnitude < .01f) return;
            var right = Quaternion.Euler(0, yaw, 0) * Vector3.right; var fwd = Quaternion.Euler(0, yaw, 0) * Vector3.forward; focus -= (right * d.x + fwd * d.y / Mathf.Sin(pitch * Mathf.Deg2Rad)) * upp; ApplyCam();
        }
        void End()
        {
            if (dragging && !startedOnUI && Vector2.Distance(pressPos, dragLast) < 18f && Time.unscaledTime - pressT < .45f) Tap(dragLast);
            dragging = false; pressT = 0; pinchLast = 0;
        }
        void Tap(Vector2 sp)
        {
            RaycastHit h; if (Physics.Raycast(Cam.ScreenPointToRay(sp), out h, 300f)) { var tag = h.collider.GetComponent<PickTag>(); if (tag != null) { Select(tag.key); return; } }
            Select("");
        }
    }
}
