using UnityEngine;

namespace SF
{
    // Product preview stage: a pedestal + camera rendering into a RenderTexture shown in the product designer.
    public class Showcase : MonoBehaviour
    {
        public static RenderTexture ModelRT; public static int CatIdx; static Showcase I; Camera cam; Transform stand; GameObject model; float yaw = 20;
        static readonly float[] Tilt = { 14, 14, 58, 14, 24, 20, 12, 14, 8 };
        static readonly string[] Names = { "cpu", "gpu", "ram", "ssd", "battery", "board", "phone", "laptop", "os_panel" };

        public static void Init() { if (I != null) return; var g = new GameObject("ProductStage"); g.transform.position = new Vector3(1500, 0, 0); I = g.AddComponent<Showcase>(); I.Setup(); }
        public static void Spin(float dx) { if (I != null) I.yaw += dx * .5f; }
        public static void Preview(int cat, Product p = null) { CatIdx = cat; if (I != null) I.Set(cat, p); }

        void Setup()
        {
            ModelRT = new RenderTexture(768, 560, 16);
            var cg = new GameObject("StageCam"); cg.transform.SetParent(transform, false); cam = cg.AddComponent<Camera>(); cam.targetTexture = ModelRT; cam.fieldOfView = 24; cam.clearFlags = CameraClearFlags.SolidColor; cam.backgroundColor = U.Hex("DCE5EE"); cam.nearClipPlane = .1f; cam.farClipPlane = 60;
            cg.transform.localPosition = new Vector3(0, 3.2f, -8.6f); cg.transform.LookAt(transform.position + new Vector3(0, .9f, 0));
            stand = new GameObject("Stand").transform; stand.SetParent(transform, false); var ped = CampusLibrary.Make("pedestal", stand); if (ped != null) ped.transform.localPosition = Vector3.zero;
            Set(0, null);
        }

        void Set(int cat, Product p = null)
        {
            if (model != null) Destroy(model); string n = cat >= 0 && cat < Names.Length ? Names[cat] : null; GameObject m = cat == 6 && p != null && CampusLibrary.I != null ? PhoneModel.Build(p.look) : n != null ? CampusLibrary.Make(n, stand) : null; var holder = new GameObject("Holder").transform; holder.SetParent(stand, false); holder.localPosition = new Vector3(0, .85f, 0);
            if (m == null) { m = GameObject.CreatePrimitive(PrimitiveType.Cube); Destroy(m.GetComponent<Collider>()); var mat = new Material(CampusLibrary.I.shadow); mat.SetColor("_BaseColor", UIM.NavCol[2]); m.GetComponent<Renderer>().sharedMaterial = mat; m.transform.localScale = new Vector3(1.4f, .5f, 1.0f); }
            m.transform.SetParent(holder, false); m.transform.localPosition = Vector3.zero;
            var rs = m.GetComponentsInChildren<Renderer>(); var b = new Bounds(rs[0].bounds.center, Vector3.zero); foreach (var r in rs) b.Encapsulate(r.bounds);
            float ext = Mathf.Max(b.size.x, Mathf.Max(b.size.y, b.size.z)); m.transform.localScale *= 2.1f / Mathf.Max(.1f, ext);
            b = new Bounds(rs[0].bounds.center, Vector3.zero); foreach (var r in rs) b.Encapsulate(r.bounds); m.transform.position += holder.position - b.center; model = holder.gameObject;
        }

        void Update() { if (model != null) { yaw += 18f * Time.deltaTime; model.transform.localEulerAngles = new Vector3(Tilt[Mathf.Clamp(CatIdx, 0, 8)], yaw, 0); } }
    }
}
