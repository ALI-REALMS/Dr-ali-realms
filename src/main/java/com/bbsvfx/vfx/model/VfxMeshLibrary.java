package com.bbsvfx.vfx.model;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Supplies Unity built-in 3D primitive meshes ({@code quad}, {@code sphere}, {@code cube},
 * {@code cylinder}, {@code capsule}, {@code plane}, {@code ring}) and loads external
 * {@code .fbx}/{@code .obj} mesh assets for {@link VfxEmitterDef.RenderMode#MESH}.
 */
public final class VfxMeshLibrary
{
    public static final class MeshData
    {
        /** Interleaved vertex attributes: [x, y, z, u, v] per vertex */
        public final float[] verts;
        /** Triangle index triplets */
        public final int[] tris;

        public MeshData(float[] verts, int[] tris)
        {
            this.verts = verts;
            this.tris = tris;
        }
    }

    private static final Map<String, MeshData> MESHES = new HashMap<>();
    private static boolean initialized = false;

    private static final MeshData QUAD_FALLBACK = new MeshData(
        new float[] {
            -0.5F, -0.5F, 0F, 0F, 0F,
             0.5F, -0.5F, 0F, 1F, 0F,
             0.5F,  0.5F, 0F, 1F, 1F,
            -0.5F,  0.5F, 0F, 0F, 1F
        },
        new int[] {0, 1, 2, 0, 2, 3}
    );

    private VfxMeshLibrary()
    {}

    public static synchronized void ensureLoaded()
    {
        if (initialized)
        {
            return;
        }

        initialized = true;
        MESHES.put("quad", QUAD_FALLBACK);
        MESHES.put("plane", buildPlaneMesh(10F));
        MESHES.put("ring", buildRingMesh(24, 0.36F, 0.5F));
        MESHES.put("sphere", buildSphereMesh(16, 12, 0.5F));
        MESHES.put("cube", buildCubeMesh(0.5F));
        MESHES.put("cylinder", buildCylinderMesh(20, 0.5F, 1.0F));
        MESHES.put("capsule", buildSphereMesh(16, 14, 0.5F));
    }

    public static synchronized MeshData get(String name)
    {
        ensureLoaded();

        if (name != null && !name.isEmpty())
        {
            MeshData found = MESHES.get(name);
            if (found != null)
            {
                return found;
            }

            if (MESHES.containsKey(name))
            {
                return QUAD_FALLBACK;
            }

            int groupStart = name.indexOf('|');
            Path p = Path.of(groupStart < 0 ? name : name.substring(0, groupStart));
            String group = groupStart < 0 ? null : name.substring(groupStart + 1);
            if (Files.isRegularFile(p))
            {
                MeshData loaded = FbxMeshLoader.load(p, group);
                MESHES.put(name, loaded);
                return loaded != null ? loaded : QUAD_FALLBACK;
            }
        }

        return QUAD_FALLBACK;
    }

    public static MeshData getParticleMesh(VfxEmitterDef emitter, int meshIndex)
    {
        return get(meshIndex == 0 ? emitter.meshName : emitter.meshVariants.get(meshIndex - 1));
    }

    private static MeshData buildPlaneMesh(float size)
    {
        float h = size * 0.5F;
        return new MeshData(
            new float[] {
                -h, 0F, -h, 0F, 0F,
                 h, 0F, -h, 1F, 0F,
                 h, 0F,  h, 1F, 1F,
                -h, 0F,  h, 0F, 1F
            },
            new int[] {0, 2, 1, 0, 3, 2}
        );
    }

    private static MeshData buildSphereMesh(int slices, int stacks, float radius)
    {
        float[] verts = new float[(stacks + 1) * (slices + 1) * 5];
        int[] tris = new int[stacks * slices * 6];
        int vi = 0;

        for (int y = 0; y <= stacks; y++)
        {
            float v = (float) y / stacks;
            double phi = v * Math.PI;
            float cosP = (float) Math.cos(phi);
            float sinP = (float) Math.sin(phi);

            for (int x = 0; x <= slices; x++)
            {
                float u = (float) x / slices;
                double theta = u * Math.PI * 2D;
                float px = (float) (Math.cos(theta) * sinP) * radius;
                float py = cosP * radius;
                float pz = (float) (Math.sin(theta) * sinP) * radius;

                verts[vi++] = px;
                verts[vi++] = py;
                verts[vi++] = pz;
                verts[vi++] = u;
                verts[vi++] = 1F - v;
            }
        }

        int ti = 0;
        int stride = slices + 1;
        for (int y = 0; y < stacks; y++)
        {
            for (int x = 0; x < slices; x++)
            {
                int a = y * stride + x;
                int b = a + 1;
                int c = a + stride;
                int d = c + 1;
                /* CCW outward winding so _Cull: 2 shows exterior sphere surface */
                tris[ti++] = a;
                tris[ti++] = b;
                tris[ti++] = c;
                tris[ti++] = b;
                tris[ti++] = d;
                tris[ti++] = c;
            }
        }

        return new MeshData(verts, tris);
    }

    private static MeshData buildCubeMesh(float h)
    {
        float[] verts = {
            /* +Z front */
            -h, -h,  h, 0F, 0F,  h, -h,  h, 1F, 0F,  h,  h,  h, 1F, 1F, -h,  h,  h, 0F, 1F,
            /* -Z back */
             h, -h, -h, 0F, 0F, -h, -h, -h, 1F, 0F, -h,  h, -h, 1F, 1F,  h,  h, -h, 0F, 1F,
            /* +X right */
             h, -h,  h, 0F, 0F,  h, -h, -h, 1F, 0F,  h,  h, -h, 1F, 1F,  h,  h,  h, 0F, 1F,
            /* -X left */
            -h, -h, -h, 0F, 0F, -h, -h,  h, 1F, 0F, -h,  h,  h, 1F, 1F, -h,  h, -h, 0F, 1F,
            /* +Y top */
            -h,  h,  h, 0F, 0F,  h,  h,  h, 1F, 0F,  h,  h, -h, 1F, 1F, -h,  h, -h, 0F, 1F,
            /* -Y bottom */
            -h, -h, -h, 0F, 0F,  h, -h, -h, 1F, 0F,  h, -h,  h, 1F, 1F, -h, -h,  h, 0F, 1F
        };
        int[] tris = new int[36];
        for (int f = 0; f < 6; f++)
        {
            int b = f * 4;
            int t = f * 6;
            tris[t] = b; tris[t + 1] = b + 1; tris[t + 2] = b + 2;
            tris[t + 3] = b; tris[t + 4] = b + 2; tris[t + 5] = b + 3;
        }
        return new MeshData(verts, tris);
    }

    private static MeshData buildCylinderMesh(int segs, float r, float halfH)
    {
        float[] verts = new float[(segs + 1) * 2 * 5];
        int[] tris = new int[segs * 6];
        int vi = 0;
        for (int i = 0; i <= segs; i++)
        {
            float u = (float) i / segs;
            double ang = u * Math.PI * 2D;
            float x = (float) Math.cos(ang) * r;
            float z = (float) Math.sin(ang) * r;

            verts[vi++] = x; verts[vi++] = -halfH; verts[vi++] = z; verts[vi++] = u; verts[vi++] = 0F;
            verts[vi++] = x; verts[vi++] =  halfH; verts[vi++] = z; verts[vi++] = u; verts[vi++] = 1F;
        }
        int ti = 0;
        for (int i = 0; i < segs; i++)
        {
            int a = i * 2;
            int b = a + 1;
            int c = a + 2;
            int d = a + 3;
            /* CCW outward winding for cylinder wall */
            tris[ti++] = a; tris[ti++] = b; tris[ti++] = c;
            tris[ti++] = b; tris[ti++] = d; tris[ti++] = c;
        }
        return new MeshData(verts, tris);
    }

    private static MeshData buildRingMesh(int segs, float innerR, float outerR)
    {
        float[] verts = new float[(segs + 1) * 2 * 5];
        int[] tris = new int[segs * 6];

        for (int i = 0; i <= segs; i++)
        {
            float t = (float) i / segs;
            float angle = (float) (t * Math.PI * 2D);
            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle);

            int base0 = i * 10;
            verts[base0] = cos * innerR;
            verts[base0 + 1] = 0F;
            verts[base0 + 2] = sin * innerR;
            verts[base0 + 3] = t;
            verts[base0 + 4] = 0F;

            verts[base0 + 5] = cos * outerR;
            verts[base0 + 6] = 0F;
            verts[base0 + 7] = sin * outerR;
            verts[base0 + 8] = t;
            verts[base0 + 9] = 1F;

            if (i < segs)
            {
                int ti = i * 6;
                int v0 = i * 2;
                int v1 = v0 + 1;
                int v2 = v0 + 2;
                int v3 = v0 + 3;

                /* CCW upward (+Y) winding for ring disc */
                tris[ti] = v0;
                tris[ti + 1] = v3;
                tris[ti + 2] = v1;
                tris[ti + 3] = v0;
                tris[ti + 4] = v2;
                tris[ti + 5] = v3;
            }
        }

        return new MeshData(verts, tris);
    }
}
