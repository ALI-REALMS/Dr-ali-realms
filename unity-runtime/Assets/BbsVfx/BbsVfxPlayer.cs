using System;
using System.Collections.Generic;
using System.IO;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using UnityEngine;
using UnityEngine.Rendering;
using UnityEngine.Rendering.Universal;

namespace BbsVfx
{
    internal sealed class BbsVfxPlayer : MonoBehaviour
    {
        private const int Layer = 31;
        private const float Matte = 0.35f;
        private const int MaxRequestBytes = 65536;
        private static readonly Matrix4x4 Handedness = Matrix4x4.Scale(new Vector3(1, 1, -1));
        private static readonly byte[] DisplayLookup = BuildDisplayLookup();

        [Serializable]
        private sealed class Request
        {
            public int width;
            public int height;
            public float[] view;
            public float[] projection;
            public float[] root;
            public string bundle;
            public string asset;
            public float seconds;
            public int seed;
            public float intensity;
            public float[] tint;
            public bool depth;
            public int scene;
            public double[] cameraOrigin;
            public ClipSample[] clips;
        }

        [Serializable]
        private sealed class ClipSample
        {
            public int id;
            public float[] root;
            public string bundle;
            public string asset;
            public float seconds;
            public int seed;
            public float intensity;
            public float[] tint;
        }

        private readonly Dictionary<string, AssetBundle> bundles = new Dictionary<string, AssetBundle>();
        private readonly object queue = new object();
        private readonly AutoResetEvent rendered = new AutoResetEvent(false);
        private TcpClient connection;
        private Thread worker;
        private string pending;
        private byte[] reply;
        private volatile bool stopping;
        private Camera effectCamera;
        private RenderTexture target;
        private Texture2D readback;
        private RenderTexture depthTarget;
        private Texture2D depthReadback;
        private Material depthMaterial;
        private CommandBuffer depthCommands;
        private readonly MaterialPropertyBlock depthProperties = new MaterialPropertyBlock();
        private static readonly string[] MainTextures = { "_MainTex", "_BaseMap", "_ZapTexture", "_ParticleTexture", "_Texture" };
        private static readonly string[] TintProperties = { "_BaseColor", "_TintColor", "_Color" };
        private readonly Dictionary<int, ActiveClip> active = new Dictionary<int, ActiveClip>();
        private readonly HashSet<int> submitted = new HashSet<int>();
        private readonly List<int> expired = new List<int>();
        private readonly MaterialPropertyBlock tintProperties = new MaterialPropertyBlock();
        private double[] sceneOrigin;
        private int sceneId;

        private sealed class ActiveClip
        {
            public GameObject instance;
            public string bundle;
            public string asset;
            public ParticleSystem[] emitters;
            public ParticleSystem[] roots;
            public bool[] autoSeeds;
            public Animator[] animators;
            public Vector3 scale;
            public Quaternion rotation;
            public float time = -1f;
            public int seed;
            public readonly List<DepthGeometry> geometry = new List<DepthGeometry>();
        }

        private sealed class DepthGeometry
        {
            public Renderer renderer;
            public Mesh mesh;
            public Texture texture;
            public Vector4 uvTransform;
            public float alphaCutoff;
            public bool baked;
            public int tintId;
            public Color authoredTint;
        }

        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
        private static void StartHost()
        {
            string[] args = Environment.GetCommandLineArgs();
            int index = Array.IndexOf(args, "-bbsPort");
            if (index < 0 || index + 1 >= args.Length || !int.TryParse(args[index + 1], out int port))
            {
                return;
            }
            int auth = Array.IndexOf(args, "-bbsToken");
            if (auth < 0 || auth + 1 >= args.Length)
            {
                Application.Quit(2);
                return;
            }
            var host = new GameObject("BBS VFX Player").AddComponent<BbsVfxPlayer>();
            host.Initialize(port, args[auth + 1]);
        }

        private void Initialize(int port, string token)
        {
            Application.runInBackground = true;
            Application.targetFrameRate = 120;
            QualitySettings.vSyncCount = 0;
            effectCamera = new GameObject("BBS VFX Camera").AddComponent<Camera>();
            effectCamera.enabled = false;
            effectCamera.clearFlags = CameraClearFlags.SolidColor;
            effectCamera.cullingMask = 1 << Layer;
            effectCamera.allowHDR = true;
            effectCamera.allowMSAA = false;
            effectCamera.nearClipPlane = 0.05f;
            effectCamera.farClipPlane = 4096f;
            var data = effectCamera.GetUniversalAdditionalCameraData();
            data.renderPostProcessing = true;
            data.volumeLayerMask = 1 << Layer;
            var profile = ScriptableObject.CreateInstance<VolumeProfile>();
            var bloom = profile.Add<Bloom>(true);
            bloom.threshold.Override(0.9f);
            bloom.intensity.Override(0.45f);
            bloom.scatter.Override(0.7f);
            var volumeObject = new GameObject("BBS VFX Bloom") { layer = Layer };
            var volume = volumeObject.AddComponent<Volume>();
            volume.isGlobal = true;
            volume.sharedProfile = profile;
            Shader depthShader = Resources.Load<Shader>("BbsVfxDepth");
            if (depthShader != null)
            {
                depthMaterial = new Material(depthShader);
                depthMaterial.SetInt("_BbsZTest", (int)(SystemInfo.usesReversedZBuffer ? CompareFunction.GreaterEqual : CompareFunction.LessEqual));
                depthCommands = new CommandBuffer { name = "BBS VFX depth" };
            }
            worker = new Thread(() => Serve(port, token)) { IsBackground = true, Name = "BBS VFX transport" };
            worker.Start();
        }

        private void Serve(int port, string token)
        {
            try
            {
                using var client = new TcpClient("127.0.0.1", port) { NoDelay = true };
                connection = client;
                using NetworkStream stream = client.GetStream();
                WriteInt(stream, 0x42425331);
                WriteInt(stream, token.Length);
                stream.Write(Encoding.ASCII.GetBytes(token), 0, token.Length);
                while (!stopping)
                {
                    int size = ReadInt(stream);
                    if (size <= 0 || size > MaxRequestBytes)
                    {
                        break;
                    }
                    var json = new byte[size];
                    ReadFully(stream, json);
                    lock (queue)
                    {
                        pending = Encoding.UTF8.GetString(json);
                    }
                    rendered.WaitOne();
                    if (stopping) break;
                    byte[] frame = reply;
                    WriteInt(stream, frame == null ? 0 : frame.Length);
                    if (frame != null) stream.Write(frame, 0, frame.Length);
                }
            }
            catch (IOException)
            {}
            catch (SocketException)
            {}
            finally
            {
                stopping = true;
            }
        }

        private void Update()
        {
            if (stopping)
            {
                Application.Quit();
                return;
            }
            string json;
            lock (queue)
            {
                json = pending;
                pending = null;
            }
            if (json == null) return;

            try
            {
                reply = Draw(JsonUtility.FromJson<Request>(json));
            }
            catch (Exception error)
            {
                Debug.LogException(error);
                reply = null;
            }
            finally
            {
                rendered.Set();
            }
        }

        private byte[] Draw(Request frame)
        {
            if (frame.width < 16 || frame.width > 800 || frame.height < 16 || frame.height > 800)
            {
                return null;
            }
            ClipSample[] clips = frame.clips ?? new[] { new ClipSample
            {
                root = frame.root, bundle = frame.bundle, asset = frame.asset, seconds = frame.seconds,
                seed = frame.seed, intensity = frame.intensity, tint = frame.tint
            }};
            if (clips.Length == 0 || clips.Length > 8) return null;
            EnsureTargets(frame.width, frame.height);

            Vector3 cameraOffset = GetCameraOffset(frame);
            Matrix4x4 view = Matrix(frame.view) * Matrix4x4.Translate(-cameraOffset) * Handedness;
            Matrix4x4 inverseView = view.inverse;
            effectCamera.transform.SetPositionAndRotation(inverseView.GetColumn(3),
                Quaternion.LookRotation(inverseView.MultiplyVector(Vector3.back), inverseView.MultiplyVector(Vector3.up)));
            effectCamera.worldToCameraMatrix = view;
            effectCamera.projectionMatrix = Matrix(frame.projection);

            submitted.Clear();
            foreach (ClipSample sample in clips)
            {
                if (sample.seconds < 0 || sample.seconds > 3600 || !submitted.Add(sample.id)) return null;
                ActiveClip clip = Load(sample);
                if (clip == null) return null;
                Evaluate(clip, sample, cameraOffset, clips.Length > 1);
            }
            expired.Clear();
            foreach (var pair in active)
            {
                if (!submitted.Contains(pair.Key)) expired.Add(pair.Key);
            }
            foreach (int id in expired)
            {
                DisposeClip(active[id]);
                active.Remove(id);
            }

            Color[] dark = Capture(Color.clear);
            Color[] light = Capture(new Color(Matte, Matte, Matte, 1));
            int colorBytes = dark.Length * 4;
            bool includeDepth = frame.depth && depthMaterial != null;
            var rgba = new byte[colorBytes * (includeDepth ? 2 : 1)];
            float[] tint = clips.Length == 1 ? clips[0].tint : null;
            float intensity = clips.Length == 1 ? clips[0].intensity : 1f;
            float opacity = (tint == null ? 1f : tint[3]) * Mathf.Clamp01(intensity);
            float brightness = Mathf.Max(1, intensity);
            float matteValue = QualitySettings.activeColorSpace == ColorSpace.Linear
                ? Mathf.GammaToLinearSpace(Matte) : Matte;
            for (int i = 0; i < dark.Length; i++)
            {
                Color c = dark[i];
                Color delta = light[i] - c;
                float alpha = 1 - Mathf.Clamp01((delta.r + delta.g + delta.b) / (3 * matteValue));
                int at = i * 4;
                rgba[at] = (byte)Mathf.RoundToInt(Display(c.r * (tint == null ? 1 : tint[0]) * brightness) * opacity);
                rgba[at + 1] = (byte)Mathf.RoundToInt(Display(c.g * (tint == null ? 1 : tint[1]) * brightness) * opacity);
                rgba[at + 2] = (byte)Mathf.RoundToInt(Display(c.b * (tint == null ? 1 : tint[2]) * brightness) * opacity);
                rgba[at + 3] = (byte)Mathf.RoundToInt(Mathf.Clamp01(alpha * opacity) * 255);
            }
            if (includeDepth)
            {
                CaptureDepth(rgba, colorBytes);
            }
            return rgba;
        }

        private Vector3 GetCameraOffset(Request frame)
        {
            double[] origin = frame.cameraOrigin ?? new double[3];
            if (sceneId != frame.scene || sceneOrigin == null || Math.Abs(origin[0] - sceneOrigin[0]) > 4096
                || Math.Abs(origin[1] - sceneOrigin[1]) > 4096 || Math.Abs(origin[2] - sceneOrigin[2]) > 4096)
            {
                foreach (ActiveClip clip in active.Values) DisposeClip(clip);
                active.Clear();
                sceneId = frame.scene;
                sceneOrigin = origin;
            }
            return new Vector3((float)(origin[0] - sceneOrigin[0]), (float)(origin[1] - sceneOrigin[1]),
                (float)(origin[2] - sceneOrigin[2]));
        }

        private void Evaluate(ActiveClip clip, ClipSample sample, Vector3 cameraOffset, bool applyTint)
        {
            Matrix4x4 root = Handedness * Matrix4x4.Translate(cameraOffset) * Matrix(sample.root) * Handedness;
            clip.instance.transform.SetPositionAndRotation(root.GetColumn(3), root.rotation * clip.rotation);
            clip.instance.transform.localScale = Vector3.Scale(root.lossyScale, clip.scale);
            float delta = sample.seconds - clip.time;
            bool reset = clip.time < 0 || delta < -0.0001f || delta > 0.26f || clip.seed != sample.seed;
            if (reset)
            {
                uint seed = unchecked((uint)sample.seed);
                for (int i = 0; i < clip.emitters.Length; i++)
                {
                    ParticleSystem emitter = clip.emitters[i];
                    emitter.Stop(false, ParticleSystemStopBehavior.StopEmittingAndClear);
                    if (clip.autoSeeds[i])
                    {
                        emitter.useAutoRandomSeed = false;
                        emitter.randomSeed = ++seed;
                    }
                }
            }
            if (reset || delta > 0.0001f)
            {
                foreach (Animator animator in clip.animators)
                {
                    if (animator.runtimeAnimatorController == null) continue;
                    animator.Rebind();
                    animator.Update(0);
                    animator.Update(sample.seconds);
                }
                foreach (ParticleSystem rootEmitter in clip.roots)
                    rootEmitter.Simulate(reset ? sample.seconds : delta, true, reset, true);
            }
            clip.time = sample.seconds;
            clip.seed = sample.seed;
            foreach (DepthGeometry geo in clip.geometry)
            {
                if (geo.tintId == 0) continue;
                geo.renderer.GetPropertyBlock(tintProperties);
                Color color = geo.authoredTint;
                if (applyTint)
                {
                    float gain = Mathf.Max(1, sample.intensity);
                    color.r *= sample.tint[0] * gain;
                    color.g *= sample.tint[1] * gain;
                    color.b *= sample.tint[2] * gain;
                    color.a *= sample.tint[3] * Mathf.Clamp01(sample.intensity);
                }
                tintProperties.SetColor(geo.tintId, color);
                geo.renderer.SetPropertyBlock(tintProperties);
            }
        }

        private ActiveClip Load(ClipSample sample)
        {
            if (active.TryGetValue(sample.id, out ActiveClip previous))
            {
                if (previous.bundle == sample.bundle && previous.asset == sample.asset) return previous;
                DisposeClip(previous);
                active.Remove(sample.id);
            }
            if (!bundles.TryGetValue(sample.bundle, out AssetBundle bundle))
            {
                bundle = AssetBundle.LoadFromFile(sample.bundle);
                if (bundle == null) return null;
                bundles.Add(sample.bundle, bundle);
            }
            var prefab = bundle.LoadAsset<GameObject>(sample.asset);
            if (prefab == null) return null;
            var instance = Instantiate(prefab);
            var clip = new ActiveClip { instance = instance, bundle = sample.bundle, asset = sample.asset,
                scale = instance.transform.localScale, rotation = instance.transform.localRotation };
            foreach (Transform child in instance.GetComponentsInChildren<Transform>(true)) child.gameObject.layer = Layer;
            clip.emitters = instance.GetComponentsInChildren<ParticleSystem>();
            clip.autoSeeds = Array.ConvertAll(clip.emitters, emitter => emitter.useAutoRandomSeed);
            var subEmitters = new HashSet<ParticleSystem>();
            foreach (ParticleSystem ps in clip.emitters)
            {
                var module = ps.subEmitters;
                for (int i = 0; i < module.subEmittersCount; i++) subEmitters.Add(module.GetSubEmitterSystem(i));
            }
            var topLevel = new List<ParticleSystem>();
            foreach (ParticleSystem ps in clip.emitters)
            {
                if (subEmitters.Contains(ps)) continue;
                bool child = false;
                for (Transform parent = ps.transform.parent; parent != null && parent.IsChildOf(instance.transform); parent = parent.parent)
                {
                    if (parent.TryGetComponent<ParticleSystem>(out _)) { child = true; break; }
                }
                if (!child) topLevel.Add(ps);
            }
            clip.roots = topLevel.ToArray();
            clip.animators = instance.GetComponentsInChildren<Animator>();
            foreach (Renderer renderer in instance.GetComponentsInChildren<Renderer>())
            {
                bool baked = renderer is ParticleSystemRenderer || renderer is SkinnedMeshRenderer;
                if (!baked && !renderer.TryGetComponent<MeshFilter>(out _)) continue;
                Material material = renderer.sharedMaterial;
                var geometry = new DepthGeometry
                {
                    renderer = renderer,
                    mesh = baked ? new Mesh() : renderer.GetComponent<MeshFilter>().sharedMesh,
                    texture = Texture2D.whiteTexture,
                    uvTransform = new Vector4(1, 1, 0, 0),
                    alphaCutoff = 0.03f,
                    baked = baked
                };
                if (material != null)
                {
                    foreach (string property in MainTextures)
                    {
                        if (!material.HasProperty(property) || material.GetTexture(property) == null) continue;
                        geometry.texture = material.GetTexture(property);
                        Vector2 uvScale = material.GetTextureScale(property);
                        Vector2 uvOffset = material.GetTextureOffset(property);
                        geometry.uvTransform = new Vector4(uvScale.x, uvScale.y, uvOffset.x, uvOffset.y);
                        break;
                    }
                    if (material.IsKeywordEnabled("_ALPHATEST_ON") && material.HasProperty("_Cutoff"))
                        geometry.alphaCutoff = Mathf.Max(0.03f, material.GetFloat("_Cutoff"));
                    foreach (string property in TintProperties)
                    {
                        if (!material.HasProperty(property)) continue;
                        geometry.tintId = Shader.PropertyToID(property);
                        geometry.authoredTint = material.GetColor(property);
                        break;
                    }
                }
                clip.geometry.Add(geometry);
            }
            active.Add(sample.id, clip);
            return clip;
        }

        private static void DisposeClip(ActiveClip clip)
        {
            clip.instance.SetActive(false);
            Destroy(clip.instance);
            foreach (DepthGeometry geo in clip.geometry)
                if (geo.baked) Destroy(geo.mesh);
        }

        private Color[] Capture(Color background)
        {
            effectCamera.backgroundColor = background;
            var request = new UniversalRenderPipeline.SingleCameraRequest { destination = target };
            RenderPipeline.SubmitRenderRequest(effectCamera, request);
            RenderTexture previous = RenderTexture.active;
            try
            {
                RenderTexture.active = target;
                readback.ReadPixels(new Rect(0, 0, target.width, target.height), 0, 0, false);
                return readback.GetPixels();
            }
            finally
            {
                RenderTexture.active = previous;
            }
        }

        private void EnsureTargets(int width, int height)
        {
            if (target != null && target.width == width && target.height == height) return;
            if (target != null) Destroy(target);
            if (readback != null) Destroy(readback);
            if (depthTarget != null) Destroy(depthTarget);
            if (depthReadback != null) Destroy(depthReadback);
            depthTarget = null;
            depthReadback = null;
            target = new RenderTexture(width, height, 24, RenderTextureFormat.ARGBHalf, RenderTextureReadWrite.Linear);
            target.Create();
            readback = new Texture2D(width, height, TextureFormat.RGBAHalf, false, true);
        }

        private void CaptureDepth(byte[] frame, int offset)
        {
            if (depthTarget == null)
            {
                depthTarget = new RenderTexture(target.width, target.height, 24, RenderTextureFormat.RFloat, RenderTextureReadWrite.Linear);
                depthTarget.Create();
                depthReadback = new Texture2D(target.width, target.height, TextureFormat.RFloat, false, true);
            }
            depthCommands.Clear();
            depthCommands.SetRenderTarget(depthTarget);
            depthCommands.ClearRenderTarget(true, true, Color.white, SystemInfo.usesReversedZBuffer ? 0f : 1f);
            Matrix4x4 view = effectCamera.worldToCameraMatrix;
            Matrix4x4 projection = effectCamera.projectionMatrix;
            depthCommands.SetViewProjectionMatrices(view, GL.GetGPUProjectionMatrix(projection, true));
            foreach (ActiveClip clip in active.Values)
            foreach (DepthGeometry geometry in clip.geometry)
            {
                Renderer renderer = geometry.renderer;
                if (!renderer.enabled || !renderer.gameObject.activeInHierarchy || geometry.mesh == null) continue;
                if (renderer is ParticleSystemRenderer particle)
                {
                    var system = particle.GetComponent<ParticleSystem>();
                    if (system.particleCount == 0 || particle.renderMode == ParticleSystemRenderMode.None) continue;
                    particle.BakeMesh(geometry.mesh, effectCamera, ParticleSystemBakeMeshOptions.Default);
                }
                else if (renderer is SkinnedMeshRenderer skinned)
                {
                    skinned.BakeMesh(geometry.mesh);
                }
                if (geometry.mesh.vertexCount == 0) continue;
                depthProperties.SetTexture("_BbsMainTex", geometry.texture);
                depthProperties.SetVector("_BbsUvTransform", geometry.uvTransform);
                depthProperties.SetFloat("_BbsAlphaCutoff", geometry.alphaCutoff);
                depthProperties.SetMatrix("_BbsClipFromWorld", projection * view);
                for (int i = 0; i < geometry.mesh.subMeshCount; i++)
                    depthCommands.DrawMesh(geometry.mesh, renderer.localToWorldMatrix, depthMaterial, i, 0, depthProperties);
            }
            // Leave the global matrices in the same state as the beauty camera.
            Graphics.ExecuteCommandBuffer(depthCommands);
            RenderTexture previous = RenderTexture.active;
            try
            {
                RenderTexture.active = depthTarget;
                depthReadback.ReadPixels(new Rect(0, 0, depthTarget.width, depthTarget.height), 0, 0, false);
                var raw = depthReadback.GetRawTextureData<byte>();
                Unity.Collections.NativeArray<byte>.Copy(raw, 0, frame, offset, raw.Length);
            }
            finally
            {
                RenderTexture.active = previous;
            }
        }

        private static Matrix4x4 Matrix(float[] values) => new Matrix4x4(
            new Vector4(values[0], values[1], values[2], values[3]),
            new Vector4(values[4], values[5], values[6], values[7]),
            new Vector4(values[8], values[9], values[10], values[11]),
            new Vector4(values[12], values[13], values[14], values[15]));

        private static byte Display(float value) =>
            DisplayLookup[(int)(Mathf.Clamp01(value) * (DisplayLookup.Length - 1))];

        private static byte[] BuildDisplayLookup()
        {
            var result = new byte[4096];
            for (int i = 0; i < result.Length; i++)
            {
                result[i] = (byte)Mathf.RoundToInt(Mathf.LinearToGammaSpace(i / (float)(result.Length - 1)) * 255);
            }
            return result;
        }

        private static void ReadFully(Stream stream, byte[] bytes)
        {
            for (int offset = 0; offset < bytes.Length;)
            {
                int count = stream.Read(bytes, offset, bytes.Length - offset);
                if (count == 0) throw new EndOfStreamException();
                offset += count;
            }
        }

        private static int ReadInt(Stream stream)
        {
            var bytes = new byte[4];
            ReadFully(stream, bytes);
            return (bytes[0] << 24) | (bytes[1] << 16) | (bytes[2] << 8) | bytes[3];
        }

        private static void WriteInt(Stream stream, int value)
        {
            var bytes = new[] { (byte)(value >> 24), (byte)(value >> 16), (byte)(value >> 8), (byte)value };
            stream.Write(bytes, 0, bytes.Length);
        }

        private void OnDestroy()
        {
            depthCommands?.Release();
            stopping = true;
            rendered.Set();
            connection?.Close();
        }
    }
}
