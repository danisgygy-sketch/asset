using System.IO;
using UnityEditor;
using UnityEditor.Build.Reporting;
using UnityEditor.SceneManagement;
using UnityEngine;
using UnityEngine.Rendering.Universal;
using UnityEngine.SceneManagement;

namespace SF.Tools
{
    public static class BuildTools
    {
        const string Scene = "Assets/Scenes/Main.unity";

        // One-time project setup: shared material, bootstrap scene, Android settings. Safe to re-run.
        public static void Setup()
        {
            Directory.CreateDirectory("Assets/Resources");
            var sh = Shader.Find("Universal Render Pipeline/Lit");
            var m = AssetDatabase.LoadAssetAtPath<Material>("Assets/Resources/SF_Lit.mat");
            if (m == null) { m = new Material(sh); AssetDatabase.CreateAsset(m, "Assets/Resources/SF_Lit.mat"); }
            m.EnableKeyword("_EMISSION"); m.SetColor("_EmissionColor", Color.white); m.globalIlluminationFlags = MaterialGlobalIlluminationFlags.RealtimeEmissive; EditorUtility.SetDirty(m);

            var sc = EditorSceneManager.NewScene(NewSceneSetup.EmptyScene, NewSceneMode.Single);
            EditorSceneManager.SaveScene(sc, Scene);
            EditorBuildSettings.scenes = new[] { new EditorBuildSettingsScene(Scene, true) };
            if (File.Exists("Assets/Scenes/SampleScene.unity")) AssetDatabase.DeleteAsset("Assets/Scenes/SampleScene.unity");

            PlayerSettings.companyName = "Silicon Frontier Studio"; PlayerSettings.productName = "Silicon Frontier";
            PlayerSettings.SetApplicationIdentifier(UnityEditor.Build.NamedBuildTarget.Android, "com.siliconfrontier.techempire");
            PlayerSettings.bundleVersion = "0.1.0"; PlayerSettings.Android.bundleVersionCode = 1;
            PlayerSettings.defaultInterfaceOrientation = UIOrientation.LandscapeLeft; PlayerSettings.allowedAutorotateToPortrait = false; PlayerSettings.allowedAutorotateToPortraitUpsideDown = false; PlayerSettings.allowedAutorotateToLandscapeLeft = true; PlayerSettings.allowedAutorotateToLandscapeRight = true;
            PlayerSettings.Android.minSdkVersion = AndroidSdkVersions.AndroidApiLevel26; PlayerSettings.Android.forceInternetPermission = true;   // optional Gemini connection
            PlayerSettings.SetScriptingBackend(UnityEditor.Build.NamedBuildTarget.Android, ScriptingImplementation.IL2CPP);
            PlayerSettings.Android.targetArchitectures = AndroidArchitecture.ARM64;
            PlayerSettings.SetManagedStrippingLevel(UnityEditor.Build.NamedBuildTarget.Android, ManagedStrippingLevel.Low);
            PlayerSettings.SetUseDefaultGraphicsAPIs(BuildTarget.Android, true);
            AssetDatabase.SaveAssets(); Debug.Log("SETUP OK");
        }

        // Adds a light SSAO pass to both URP renderers (downsampled, few samples: cheap enough for mid-range phones).
        public static void AddSsao()
        {
            foreach (var path in new[] { "Assets/Settings/PC_Renderer.asset", "Assets/Settings/Mobile_Renderer.asset" })
            {
                var rd = AssetDatabase.LoadAssetAtPath<UniversalRendererData>(path); if (rd == null) { Debug.Log("SSAO: missing " + path); continue; }
                if (rd.rendererFeatures.Exists(f => f is ScreenSpaceAmbientOcclusion)) { Debug.Log("SSAO already in " + path); continue; }
                var ssao = ScriptableObject.CreateInstance<ScreenSpaceAmbientOcclusion>(); ssao.name = "ScreenSpaceAmbientOcclusion"; AssetDatabase.AddObjectToAsset(ssao, rd);
                var so = new SerializedObject(rd); var feats = so.FindProperty("m_RendererFeatures"); feats.arraySize++; feats.GetArrayElementAtIndex(feats.arraySize - 1).objectReferenceValue = ssao;
                string guid; long id; AssetDatabase.TryGetGUIDAndLocalFileIdentifier(ssao, out guid, out id); var map = so.FindProperty("m_RendererFeatureMap"); map.arraySize++; map.GetArrayElementAtIndex(map.arraySize - 1).longValue = id; so.ApplyModifiedPropertiesWithoutUndo();
                var sso = new SerializedObject(ssao); var st = sso.FindProperty("m_Settings"); string names = "";
                var it = st.Copy(); var end = st.GetEndProperty(); it.NextVisible(true); while (!SerializedProperty.EqualContents(it, end)) { names += it.name + ","; if (!it.NextVisible(false)) break; }
                Debug.Log("SSAO settings props: " + names);
                System.Action<string, float> setF = (n, v) => { var p = st.FindPropertyRelative(n); if (p != null && p.propertyType == SerializedPropertyType.Float) p.floatValue = v; };
                setF("Intensity", .75f); setF("Radius", .45f); setF("DirectLightingStrength", .3f); setF("Falloff", 80f);
                var ds = st.FindPropertyRelative("Downsample"); if (ds != null) ds.boolValue = true; var sm = st.FindPropertyRelative("Samples"); if (sm != null) sm.enumValueIndex = 2; var bq = st.FindPropertyRelative("BlurQuality"); if (bq != null) bq.enumValueIndex = 2;
                sso.ApplyModifiedPropertiesWithoutUndo(); EditorUtility.SetDirty(ssao); EditorUtility.SetDirty(rd);
            }
            AssetDatabase.SaveAssets(); Debug.Log("SSAO OK");
        }
        public static void AddSsaoAndExit() { AddSsao(); EditorApplication.Exit(0); }

        public static void SetupAndExit() { Setup(); EditorApplication.Exit(0); }

        static void Build(BuildTarget t, BuildTargetGroup g, string path, BuildOptions opt)
        {
            // a desktop build must not rewrite the mobile render pipeline asset (it comes out black); Android builds are allowed to
            // Android keeps the asset in its final v13 form (UberPost variants survive). A desktop build only renders with the older v12 form (kept in Tools/Unity),
            // so it swaps that in read-only for the build and puts v13 back afterwards.
            string rp = "Assets/Settings/Mobile_RPAsset.asset"; bool lockRp = System.Environment.GetEnvironmentVariable("SF_V12SWAP") != "0" && t == BuildTarget.StandaloneLinux64 && File.Exists(rp) && File.Exists("Tools/Unity/Mobile_RPAsset.desktop.asset"); byte[] rpKeep = null;
            if (lockRp) { rpKeep = File.ReadAllBytes(rp); File.SetAttributes(rp, FileAttributes.Normal); File.Copy("Tools/Unity/Mobile_RPAsset.desktop.asset", rp, true); AssetDatabase.ImportAsset(rp); File.SetAttributes(rp, FileAttributes.ReadOnly); }
            // re-import the render pipeline assets so the stripper sees exactly what is on disk (a stale import from an earlier desktop build left every Lit variant stripped: empty world)
            foreach (var rpa in new[] { "Assets/Settings/Mobile_RPAsset.asset", "Assets/Settings/PC_RPAsset.asset", "Assets/Settings/Mobile_Renderer.asset", "Assets/Settings/PC_Renderer.asset", "Assets/Settings/UniversalRenderPipelineGlobalSettings.asset" }) if (File.Exists(rpa)) AssetDatabase.ImportAsset(rpa, ImportAssetOptions.ForceUpdate);
            PlayerSettings.SetPreloadedAssets(new UnityEngine.Object[0]);   // a preloaded Input System asset breaks URP post-processing (black screen)
            Directory.CreateDirectory(Path.GetDirectoryName(path));
            var r = BuildPipeline.BuildPlayer(new BuildPlayerOptions { scenes = new[] { Scene }, locationPathName = path, target = t, targetGroup = g, options = opt });
            if (lockRp) { File.SetAttributes(rp, FileAttributes.Normal); File.WriteAllBytes(rp, rpKeep); }
            Debug.Log("BUILD " + t + " " + r.summary.result + " size=" + r.summary.totalSize + " errors=" + r.summary.totalErrors);
            EditorApplication.Exit(r.summary.result == BuildResult.Succeeded ? 0 : 1);
        }

        public static void BuildLinuxSmoke() { Build(BuildTarget.StandaloneLinux64, BuildTargetGroup.Standalone, "Build/linux/sf.x86_64", BuildOptions.None); }
        public static void BuildAndroid() { Build(BuildTarget.Android, BuildTargetGroup.Android, "Build/SiliconFrontier.apk", BuildOptions.None); }
    }
}
