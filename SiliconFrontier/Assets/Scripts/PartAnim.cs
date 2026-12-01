using System.Collections.Generic;
using UnityEngine;

namespace SF
{
    // Animates Blender sub-objects by name prefix: fan_ spin, arm_ sweep, piston_ stroke, belt_ scroll, screen_ scroll, led_ blink.
    public class PartAnim : MonoBehaviour
    {
        public float run = 1f;            // 0 = idle, 1 = fully active (set by the owner from game state)
        class Item { public Transform t; public Renderer r; public Quaternion rot; public Vector3 pos; public int kind; public float ph; }
        readonly List<Item> items = new List<Item>(); MaterialPropertyBlock mpb;
        static readonly int ST = Shader.PropertyToID("_BaseMap_ST"), EM = Shader.PropertyToID("_EmissionColor");
        float belt, scr;

        void Awake()
        {
            mpb = new MaterialPropertyBlock();
            foreach (var t in GetComponentsInChildren<Transform>())
            {
                string n = t.name; int k = n.StartsWith("fan_") ? 0 : n.StartsWith("arm_") ? 1 : n.StartsWith("piston_") ? 2 : n.StartsWith("belt_") ? 3 : n.StartsWith("screen_") ? 4 : n.StartsWith("led_") ? 5 : -1;
                if (k < 0 || t == transform) continue; items.Add(new Item { t = t, r = t.GetComponent<Renderer>(), rot = t.rotation, pos = t.position, kind = k, ph = Random.value * 6.28f });
            }
        }

        void Update()
        {
            float T = Time.time, dt = Time.deltaTime; belt += dt * .6f * run; scr += dt * .12f;
            foreach (var it in items)
            {
                switch (it.kind)
                {
                    case 0: it.t.Rotate(Vector3.up, 540f * run * dt, Space.World); break;
                    case 1:
                        if (it.t.name == "arm_printer") it.t.position = it.pos + Vector3.right * Mathf.Sin(T * 1.7f + it.ph) * .28f * run;
                        else it.t.rotation = Quaternion.AngleAxis(Mathf.Sin(T * 1.1f + it.ph) * 38f * run, Vector3.up) * it.rot; break;
                    case 2: it.t.position = it.pos + Vector3.down * (.5f + .5f * Mathf.Sin(T * 3f + it.ph)) * .26f * run; break;
                    case 3: it.r.GetPropertyBlock(mpb); mpb.SetVector(ST, new Vector4(1, 1, -belt, 0)); it.r.SetPropertyBlock(mpb); break;
                    case 4: it.r.GetPropertyBlock(mpb); mpb.SetVector(ST, new Vector4(1, 1, 0, scr + it.ph)); mpb.SetColor(EM, Color.white * (.55f + .25f * Mathf.Sin(T * 2f + it.ph))); it.r.SetPropertyBlock(mpb); break;
                    case 5: bool slow = it.t.name.EndsWith("g"); float b = slow ? (Mathf.Sin(T * 2.2f) > -.2f ? 1f : .15f) : (Mathf.Sin(T * 5.5f) > 0 ? 1f : .1f); it.r.GetPropertyBlock(mpb); mpb.SetColor(EM, Color.white * b * (run > .05f ? 1f : .3f)); it.r.SetPropertyBlock(mpb); break;
                }
            }
        }
    }
}
