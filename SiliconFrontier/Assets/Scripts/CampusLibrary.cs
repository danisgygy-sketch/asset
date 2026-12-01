using System.Collections.Generic;
using UnityEngine;

namespace SF
{
    // Runtime registry of Blender-made models and the shared materials (referenced here so builds include them).
    public class CampusLibrary : ScriptableObject
    {
        public string[] names; public GameObject[] models; public Material atlas, led, screen, belt, shadow;
        static CampusLibrary inst; static Dictionary<string, GameObject> map;
        public static CampusLibrary I { get { if (inst == null) { inst = Resources.Load<CampusLibrary>("CampusLibrary"); map = new Dictionary<string, GameObject>(); if (inst != null) for (int i = 0; i < inst.names.Length; i++) map[inst.names[i]] = inst.models[i]; } return inst; } }
        public static bool Has(string n) { return I != null && map.ContainsKey(n); }

        // Instantiate a model and assign the shared materials by part-name convention (belt_/screen_/led_ get animated materials).
        public static GameObject Make(string n, Transform parent = null)
        {
            if (!Has(n)) return null; var go = Instantiate(map[n], parent); go.name = n;
            foreach (var r in go.GetComponentsInChildren<Renderer>())
            {
                string rn = r.name; r.sharedMaterial = rn.StartsWith("belt") ? inst.belt : rn.StartsWith("screen") ? inst.screen : rn.StartsWith("led") ? inst.led : inst.atlas;
                r.shadowCastingMode = rn.StartsWith("screen") || rn.StartsWith("led") ? UnityEngine.Rendering.ShadowCastingMode.Off : UnityEngine.Rendering.ShadowCastingMode.On; r.receiveShadows = true;
            }
            go.AddComponent<PartAnim>(); return go;
        }
    }
}
