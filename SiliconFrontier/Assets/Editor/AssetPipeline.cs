using System.Collections.Generic;
using System.IO;
using UnityEditor;
using UnityEngine;
using SF;

namespace SF.Tools
{
    // Imports Blender FBX files, builds the shared URP materials and the CampusLibrary the game loads at runtime.
    public class SFImport : AssetPostprocessor
    {
        void OnPreprocessModel()
        {
            if (!assetPath.StartsWith("Assets/Models/")) return;
            var m = (ModelImporter)assetImporter; m.materialImportMode = ModelImporterMaterialImportMode.None; m.importCameras = false; m.importLights = false;
            m.importAnimation = false; m.useFileScale = true; m.globalScale = 1f; m.meshCompression = ModelImporterMeshCompression.Off; m.isReadable = false;
            m.importNormals = ModelImporterNormals.Import; m.optimizeMeshPolygons = true; m.optimizeMeshVertices = true;
        }
        void OnPreprocessTexture()
        {
            if (assetPath.StartsWith("Assets/Textures/SF_Belt") || assetPath.StartsWith("Assets/Textures/SF_Screen")) { var u = (TextureImporter)assetImporter; u.wrapMode = TextureWrapMode.Repeat; u.mipmapEnabled = false; u.filterMode = FilterMode.Bilinear; return; }
            if (!assetPath.StartsWith("Assets/Textures/SF_Atlas")) return;
            var t = (TextureImporter)assetImporter; t.filterMode = FilterMode.Point; t.mipmapEnabled = false; t.textureCompression = TextureImporterCompression.Uncompressed; t.npotScale = TextureImporterNPOTScale.None;
            if (assetPath.Contains("_Mask")) t.sRGBTexture = false;
        }
    }

    public static class Pipeline
    {
        static Material Lit(string name, Texture2D b, Texture2D mask, Texture2D emi, bool emission)
        {
            string path = "Assets/Materials/" + name + ".mat"; var m = AssetDatabase.LoadAssetAtPath<Material>(path);
            if (m == null) { m = new Material(Shader.Find("Universal Render Pipeline/Lit")); AssetDatabase.CreateAsset(m, path); }
            m.SetTexture("_BaseMap", b); m.SetColor("_BaseColor", Color.white);
            if (mask != null) { m.SetTexture("_MetallicGlossMap", mask); m.EnableKeyword("_METALLICSPECGLOSSMAP"); m.SetFloat("_Smoothness", 1f); m.SetFloat("_Metallic", 1f); }
            if (emission) { m.SetTexture("_EmissionMap", emi); m.SetColor("_EmissionColor", Color.white); m.EnableKeyword("_EMISSION"); m.globalIlluminationFlags = MaterialGlobalIlluminationFlags.None; }
            m.SetFloat("_Cull", 2); m.enableInstancing = true; EditorUtility.SetDirty(m); return m;
        }

        [MenuItem("SF/Build Library")]
        public static void BuildLibrary()
        {
            AssetDatabase.Refresh();
            var b = AssetDatabase.LoadAssetAtPath<Texture2D>("Assets/Textures/SF_Atlas_BaseColor.png"); var k = AssetDatabase.LoadAssetAtPath<Texture2D>("Assets/Textures/SF_Atlas_Mask.png"); var e = AssetDatabase.LoadAssetAtPath<Texture2D>("Assets/Textures/SF_Atlas_Emission.png");
            var lib = ScriptableObject.CreateInstance<CampusLibrary>();
            lib.atlas = Lit("SF_Atlas", b, k, e, true); lib.led = Lit("SF_Led", b, k, e, true); var bt = AssetDatabase.LoadAssetAtPath<Texture2D>("Assets/Textures/SF_Belt.png"); var st = AssetDatabase.LoadAssetAtPath<Texture2D>("Assets/Textures/SF_Screen.png");
            lib.screen = Lit("SF_Screen", st, null, st, true); lib.screen.SetFloat("_Smoothness", .8f); lib.screen.SetColor("_EmissionColor", new Color(.8f, .8f, .8f)); lib.belt = Lit("SF_Belt", bt, null, null, false); lib.belt.SetFloat("_Smoothness", .2f);
            lib.shadow = AssetDatabase.LoadAssetAtPath<Material>("Assets/Materials/SF_Shadow.mat");
            if (lib.shadow == null) { lib.shadow = new Material(Shader.Find("Universal Render Pipeline/Unlit")); AssetDatabase.CreateAsset(lib.shadow, "Assets/Materials/SF_Shadow.mat"); }
            lib.shadow.SetFloat("_Surface", 1); lib.shadow.SetFloat("_Blend", 0); lib.shadow.SetFloat("_ZWrite", 0); lib.shadow.SetOverrideTag("RenderType", "Transparent"); lib.shadow.renderQueue = 3000; lib.shadow.EnableKeyword("_SURFACE_TYPE_TRANSPARENT");
            lib.shadow.SetFloat("_SrcBlend", 5); lib.shadow.SetFloat("_DstBlend", 10); lib.shadow.SetShaderPassEnabled("ShadowCaster", false); lib.shadow.SetColor("_BaseColor", new Color(.1f, .16f, .26f, .35f)); EditorUtility.SetDirty(lib.shadow);
            var names = new List<string>(); var objs = new List<GameObject>();
            foreach (var g in AssetDatabase.FindAssets("t:Model", new[] { "Assets/Models" }))
            {
                var p = AssetDatabase.GUIDToAssetPath(g); var go = AssetDatabase.LoadAssetAtPath<GameObject>(p); if (go == null) continue;
                names.Add(Path.GetFileNameWithoutExtension(p)); objs.Add(go);
            }
            lib.names = names.ToArray(); lib.models = objs.ToArray();
            Directory.CreateDirectory("Assets/Resources"); AssetDatabase.DeleteAsset("Assets/Resources/CampusLibrary.asset"); AssetDatabase.CreateAsset(lib, "Assets/Resources/CampusLibrary.asset");
            AssetDatabase.SaveAssets(); Debug.Log("LIBRARY OK models=" + names.Count + " [" + string.Join(",", names.ToArray()) + "]");
        }
        public static void BuildLibraryAndExit() { BuildLibrary(); Inspect(); EditorApplication.Exit(0); }
        public static void Inspect()
        {
            foreach (var n in new[] { "lab", "hq_l1", "studio", "factory", "worker_blue", "gpu" })
            {
                var go = AssetDatabase.LoadAssetAtPath<GameObject>(AssetDatabase.FindAssets(n + " t:Model", new[] { "Assets/Models" }).Length > 0 ? AssetDatabase.GUIDToAssetPath(System.Array.Find(AssetDatabase.FindAssets(n + " t:Model", new[] { "Assets/Models" }), g => Path.GetFileNameWithoutExtension(AssetDatabase.GUIDToAssetPath(g)) == n)) : "");
                if (go == null) { Debug.Log("INSPECT missing " + n); continue; }
                var rs = go.GetComponentsInChildren<Renderer>(); var b = rs[0].bounds; foreach (var r in rs) b.Encapsulate(r.bounds);
                string extra = ""; foreach (var t in go.GetComponentsInChildren<Transform>()) if (t.name.StartsWith("slot_") || t.name.StartsWith("screen_c")) extra += " " + t.name + "@" + t.position.ToString("0.0");
                Debug.Log("INSPECT " + n + " size=" + b.size.ToString("0.0") + " center=" + b.center.ToString("0.0") + " rootRot=" + go.transform.rotation.eulerAngles + extra);
            }
        }
    }
}
