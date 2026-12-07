using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using BbsVfx;
using UnityEditor;
using UnityEditor.Build.Reporting;
using UnityEditor.SceneManagement;
using UnityEngine;
using UnityEngine.Rendering;

public static class BbsVfxBuild
{
    [Serializable]
    private sealed class Manifest
    {
        public int version = 1;
        public string bundle = "bbs-vfx-effects.bbsvfxbundle";
        public Entry[] effects;
    }

    [Serializable]
    private sealed class Entry
    {
        public string id;
        public string asset;
        public string name;
    }

    public static void BuildWindows()
    {
        string[] args = Environment.GetCommandLineArgs();
        int index = Array.IndexOf(args, "-bbsOutput");
        if (index < 0 || index + 1 >= args.Length) throw new ArgumentException("Missing -bbsOutput");
        string output = Path.GetFullPath(args[index + 1]);
        string player = Path.Combine(output, "vfx-runtime");
        string packs = Path.Combine(output, "vfx");
        Directory.CreateDirectory(player);
        Directory.CreateDirectory(packs);
        PlayerSettings.SetUseDefaultGraphicsAPIs(BuildTarget.StandaloneWindows64, false);
        PlayerSettings.SetGraphicsAPIs(BuildTarget.StandaloneWindows64, new[] { GraphicsDeviceType.Direct3D11 });

        string manifestPath = Path.Combine(packs, "bbs-vfx-effects.bbsvfx.json");
        Manifest manifest = Array.IndexOf(args, "-bbsReuseBundles") >= 0
            ? JsonUtility.FromJson<Manifest>(File.ReadAllText(manifestPath))
            : BuildEffects(packs, manifestPath);
        if (manifest == null || manifest.version != 1 || manifest.effects == null || manifest.effects.Length == 0
            || !File.Exists(Path.Combine(packs, manifest.bundle)))
        {
            throw new InvalidOperationException("Missing Unity VFX bundle. Run without -bbsReuseBundles.");
        }

        var scene = EditorSceneManager.NewScene(NewSceneSetup.EmptyScene, NewSceneMode.Single);
        const string scenePath = "Assets/BbsVfx/Player.unity";
        EditorSceneManager.SaveScene(scene, scenePath);
        PlayerSettings.productName = "BBS VFX Player";
        PlayerSettings.runInBackground = true;
        PlayerSettings.SetScriptingBackend(UnityEditor.Build.NamedBuildTarget.Standalone, ScriptingImplementation.Mono2x);
        BuildReport report = BuildPipeline.BuildPlayer(
            new[] { scenePath }, Path.Combine(player, "BbsVfxPlayer.exe"),
            BuildTarget.StandaloneWindows64, BuildOptions.StrictMode);
        if (report.summary.result != BuildResult.Succeeded)
        {
            throw new InvalidOperationException("Unity Player build failed: " + report.summary.result);
        }
        Debug.Log("BBS VFX Player and " + manifest.effects.Length + " native presets built to " + output);
    }

    private static Manifest BuildEffects(string packs, string manifestPath)
    {
        const string root = "Assets/VfxPacks";
        var effects = new List<Entry>();
        foreach (string guid in AssetDatabase.FindAssets("t:Prefab", new[] { root }))
        {
            string asset = AssetDatabase.GUIDToAssetPath(guid);
            var prefab = AssetDatabase.LoadAssetAtPath<GameObject>(asset);
            if (prefab == null || prefab.GetComponentInChildren<ParticleSystem>(true) == null) continue;
            string relative = asset.Substring(root.Length + 1, asset.Length - root.Length - 1 - ".prefab".Length);
            effects.Add(new Entry
            {
                id = "bbsvfx:unity/" + relative.ToLowerInvariant().Replace(' ', '_'),
                asset = asset,
                name = Path.GetFileNameWithoutExtension(asset)
            });
        }
        if (effects.Count == 0) throw new InvalidOperationException("No Unity particle prefabs found in Assets/VfxPacks");
        effects.Sort((a, b) => string.CompareOrdinal(a.id, b.id));
        var manifest = new Manifest { effects = effects.ToArray() };
        var bundles = BuildPipeline.BuildAssetBundles(packs,
            new[] { new AssetBundleBuild { assetBundleName = manifest.bundle, assetNames = effects.Select(x => x.asset).ToArray() } },
            BuildAssetBundleOptions.ChunkBasedCompression | BuildAssetBundleOptions.StrictMode, BuildTarget.StandaloneWindows64);
        if (bundles == null) throw new InvalidOperationException("Unity asset-bundle build failed");
        File.WriteAllText(manifestPath, JsonUtility.ToJson(manifest, true));
        return manifest;
    }
}
