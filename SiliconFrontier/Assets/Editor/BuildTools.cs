using System.IO;
using UnityEditor;
using UnityEditor.Build.Reporting;
using UnityEditor.SceneManagement;
using UnityEngine;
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
            PlayerSettings.defaultInterfaceOrientation = UIOrientation.Portrait;
            PlayerSettings.Android.minSdkVersion = AndroidSdkVersions.AndroidApiLevel26;
            PlayerSettings.SetScriptingBackend(UnityEditor.Build.NamedBuildTarget.Android, ScriptingImplementation.IL2CPP);
            PlayerSettings.Android.targetArchitectures = AndroidArchitecture.ARM64;
            PlayerSettings.SetManagedStrippingLevel(UnityEditor.Build.NamedBuildTarget.Android, ManagedStrippingLevel.Low);
            PlayerSettings.SetUseDefaultGraphicsAPIs(BuildTarget.Android, true);
            AssetDatabase.SaveAssets(); Debug.Log("SETUP OK");
        }

        public static void SetupAndExit() { Setup(); EditorApplication.Exit(0); }

        static void Build(BuildTarget t, BuildTargetGroup g, string path, BuildOptions opt)
        {
            Directory.CreateDirectory(Path.GetDirectoryName(path));
            var r = BuildPipeline.BuildPlayer(new BuildPlayerOptions { scenes = new[] { Scene }, locationPathName = path, target = t, targetGroup = g, options = opt });
            Debug.Log("BUILD " + t + " " + r.summary.result + " size=" + r.summary.totalSize + " errors=" + r.summary.totalErrors);
            EditorApplication.Exit(r.summary.result == BuildResult.Succeeded ? 0 : 1);
        }

        public static void BuildLinuxSmoke() { Build(BuildTarget.StandaloneLinux64, BuildTargetGroup.Standalone, "Build/linux/sf.x86_64", BuildOptions.None); }
        public static void BuildAndroid() { Build(BuildTarget.Android, BuildTargetGroup.Android, "Build/SiliconFrontier.apk", BuildOptions.None); }
    }
}
