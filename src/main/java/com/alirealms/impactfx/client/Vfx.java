package com.alirealms.impactfx.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Plays the ten "Free Game VFX" particle prefabs (converted from Unity to json by a script: every particle system with
 * its start values, emission, shape, over-lifetime curves, texture sheet and material). The simulation is a pure
 * function of time, so scrubbing the film timeline and recording always give the same picture.
 */
final class Vfx
{
    static final String[] NAMES = {"fx_fireball", "fx_green_hit", "fx_greenlight_shrink", "fx_lightpillar", "fx_lootdrop_blue", "fx_magic_door_gold", "fx_orange_slash_1", "fx_pinkcross_up", "fx_purple_hit_02", "fx_weapon_effect", "fx_seen_vortex", "explosion_01", "explosion_02", "magic_circle_01", "magic_hit_01", "magic_slash_01"};
    static final String[] LABELS = {"Fireball", "Green hit", "Green light shrink", "Light pillar", "Loot drop (blue)", "Magic door (gold)", "Orange slash", "Pink cross up", "Purple hit", "Weapon effect", "Seen (blue vortex)", "RPG explosion 1", "RPG explosion 2", "RPG magic circle", "RPG magic hit", "RPG magic slash"};

    private static final Map<String, Vfx> CACHE = new HashMap<>();
    private static final Set<Identifier> FILTERED = new HashSet<>();
    private static Map<String, float[][]> meshes;

    final List<Layer> layers = new ArrayList<>();

    /* ---- current frame state (set by render) ---- */
    private static float ox, oy, oz, yc = 1F, ys, sc = 1F, gain = 1F, time;
    private static final float[] cr = new float[3], cu = new float[3];

    static Vfx get(int index)
    {
        if (index < 0 || index >= NAMES.length)
        {
            return null;
        }

        String n = NAMES[index];

        if (!CACHE.containsKey(n))
        {
            Vfx v = null;

            try
            {
                v = load(n);
            }
            catch (Throwable t)
            {
                t.printStackTrace();
            }

            CACHE.put(n, v);
        }

        return CACHE.get(n);
    }

    private static JsonObject json(String path) throws Exception
    {
        try (InputStream in = MinecraftClient.getInstance().getResourceManager().getResource(new Identifier("impactfx", path)).get().getInputStream())
        {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static Vfx load(String name) throws Exception
    {
        if (meshes == null)
        {
            meshes = new HashMap<>();

            JsonObject mo = json("vfx/meshes.json");

            for (Map.Entry<String, JsonElement> e : mo.entrySet())
            {
                JsonObject m = e.getValue().getAsJsonObject();
                JsonArray v = m.getAsJsonArray("v"), t = m.getAsJsonArray("t");
                float[] verts = new float[v.size()], tris = new float[t.size()];

                for (int i = 0; i < verts.length; i++)
                {
                    verts[i] = v.get(i).getAsFloat();
                }

                for (int i = 0; i < tris.length; i++)
                {
                    tris[i] = t.get(i).getAsInt();
                }

                meshes.put(e.getKey(), new float[][] {verts, tris});
            }

            meshes.put("quad", new float[][] {{-0.5F, -0.5F, 0, 0, 0, 0.5F, -0.5F, 0, 1, 0, 0.5F, 0.5F, 0, 1, 1, -0.5F, 0.5F, 0, 0, 1}, {0, 1, 2, 0, 2, 3}});
        }

        JsonObject o = json("vfx/" + name + ".json");
        Vfx v = new Vfx();

        for (JsonElement e : o.getAsJsonArray("layers"))
        {
            Layer l = new Layer(e.getAsJsonObject());

            if (l.tex != null)
            {
                v.layers.add(l);
            }
        }

        v.layers.sort((a, b) -> a.order != b.order ? Integer.compare(a.order, b.order) : Integer.compare(a.prio, b.prio));

        return v;
    }

    /* ================= data ================= */

    static final class MM
    {
        final float[] a, b;

        MM(JsonElement e)
        {
            JsonArray x = e.getAsJsonArray();

            this.a = arr(x.get(0));
            this.b = arr(x.get(1));
        }

        MM(float c)
        {
            this.a = this.b = new float[] {c};
        }

        float at(float f, float r)
        {
            float x = s(this.a, f);

            return this.a == this.b ? x : x + (s(this.b, f) - x) * r;
        }

        static float s(float[] c, float f)
        {
            if (c.length == 1)
            {
                return c[0];
            }

            float x = Math.max(0F, Math.min(1F, f)) * (c.length - 1);
            int i = (int) x;

            return i >= c.length - 1 ? c[c.length - 1] : c[i] + (c[i + 1] - c[i]) * (x - i);
        }
    }

    static float[] arr(JsonElement e)
    {
        JsonArray x = e.getAsJsonArray();
        float[] r = new float[x.size()];

        for (int i = 0; i < r.length; i++)
        {
            r[i] = x.get(i).getAsFloat();
        }

        return r;
    }

    static final class Grad
    {
        final float[] a, b;
        final boolean rnd;

        Grad(JsonObject o)
        {
            this.a = arr(o.get("a"));
            this.b = arr(o.get("b"));
            this.rnd = o.has("rnd");
        }

        private static void s(float[] g, float f, float[] out, int off)
        {
            if (g.length == 4)
            {
                for (int i = 0; i < 4; i++)
                {
                    out[off + i] = g[i];
                }

                return;
            }

            int n = g.length / 4;
            float x = Math.max(0F, Math.min(1F, f)) * (n - 1);
            int i = Math.min((int) x, n - 2);
            float u = x - i;

            for (int k = 0; k < 4; k++)
            {
                out[off + k] = g[i * 4 + k] + (g[i * 4 + 4 + k] - g[i * 4 + k]) * u;
            }
        }

        void at(float f, float r, float[] out)
        {
            if (this.rnd)
            {
                s(this.a, r, out, 0);

                return;
            }

            float[] t = new float[8];

            s(this.a, f, t, 0);

            if (this.a == this.b || java.util.Arrays.equals(this.a, this.b))
            {
                System.arraycopy(t, 0, out, 0, 4);

                return;
            }

            s(this.b, f, t, 4);

            for (int i = 0; i < 4; i++)
            {
                out[i] = t[i] + (t[4 + i] - t[i]) * r;
            }
        }
    }

    /* ================= one particle system ================= */

    static final class Layer
    {
        final String name;
        final float[] pos, rot, scale;
        final float dur, speedMul;
        final boolean loop, prewarm;
        final int maxp, order, prio, mode, align, seedBase;
        final MM delay, life, speed, size, sizeY, sizeZ, rotZ, rotX, rotY, grav, rate;
        final boolean size3d, rot3d;
        final Grad color, col;
        final List<float[]> bursts = new ArrayList<>();
        final List<MM> burstN = new ArrayList<>();
        final JsonObject shape;
        final MM[] sol, rol, force, vel;
        final MM velRad, velMod;
        final float len, velScale;
        final JsonObject uv;
        final MM uvFrame, uvStart;

        final String tex;
        final Identifier texId;
        final float[] ts = {1, 1}, to = {0, 0}, flow = {0, 0}, tint = {1, 1, 1, 1};
        final float bright;
        final boolean add;
        final float[][] mesh;

        final float[] M = new float[9], Rm = new float[9];
        final float avgScale;

        private float[] births;

        Layer(JsonObject o)
        {
            this.name = o.get("name").getAsString();
            this.pos = arr(o.get("pos"));
            this.rot = arr(o.get("rot"));
            this.scale = arr(o.get("scale"));
            this.dur = Math.max(0.01F, o.get("dur").getAsFloat());
            this.speedMul = o.get("speedMul").getAsFloat();
            this.loop = o.get("loop").getAsInt() != 0;
            this.prewarm = o.get("prewarm").getAsInt() != 0;
            this.maxp = Math.min(3000, o.get("maxp").getAsInt());
            this.delay = new MM(o.get("delay"));
            this.life = new MM(o.get("life"));
            this.speed = new MM(o.get("speed"));
            this.size = new MM(o.get("size"));
            this.sizeY = new MM(o.get("sizeY"));
            this.sizeZ = new MM(o.get("sizeZ"));
            this.size3d = o.get("size3d").getAsInt() != 0;
            this.rot3d = o.get("rot3d").getAsInt() != 0;
            this.rotZ = new MM(o.get("rotZ"));
            this.rotX = new MM(o.get("rotX"));
            this.rotY = new MM(o.get("rotY"));
            this.grav = new MM(o.get("grav"));
            this.rate = new MM(o.get("rate"));
            this.color = new Grad(o.getAsJsonObject("color"));
            this.col = o.has("col") ? new Grad(o.getAsJsonObject("col")) : null;
            this.shape = o.has("shape") ? o.getAsJsonObject("shape") : null;

            for (JsonElement e : o.getAsJsonArray("bursts"))
            {
                JsonObject b = e.getAsJsonObject();

                this.bursts.add(new float[] {b.get("t").getAsFloat(), b.get("cycles").getAsFloat(), b.get("int").getAsFloat()});
                this.burstN.add(new MM(b.get("n")));
            }

            if (o.has("sol"))
            {
                JsonObject s = o.getAsJsonObject("sol");
                this.sol = new MM[] {new MM(s.get("x")), new MM(s.get("y")), new MM(s.get("z")), new MM(s.get("sep").getAsInt())};
            }
            else
            {
                this.sol = null;
            }

            if (o.has("rol"))
            {
                JsonObject s = o.getAsJsonObject("rol");
                this.rol = new MM[] {new MM(s.get("z"))};
            }
            else
            {
                this.rol = null;
            }

            if (o.has("vel"))
            {
                JsonObject s = o.getAsJsonObject("vel");
                this.vel = new MM[] {new MM(s.get("x")), new MM(s.get("y")), new MM(s.get("z"))};
                this.velRad = new MM(s.get("rad"));
                this.velMod = new MM(s.get("mod"));
            }
            else
            {
                this.vel = null;
                this.velRad = null;
                this.velMod = null;
            }

            if (o.has("force"))
            {
                JsonObject s = o.getAsJsonObject("force");
                this.force = new MM[] {new MM(s.get("x")), new MM(s.get("y")), new MM(s.get("z"))};
            }
            else
            {
                this.force = null;
            }

            if (o.has("uv"))
            {
                this.uv = o.getAsJsonObject("uv");
                this.uvFrame = new MM(this.uv.get("frame"));
                this.uvStart = new MM(this.uv.get("start"));
            }
            else
            {
                this.uv = null;
                this.uvFrame = null;
                this.uvStart = null;
            }

            JsonObject r = o.getAsJsonObject("rend");

            this.mode = r.get("mode").getAsInt();
            this.align = r.get("align").getAsInt();
            this.len = r.get("len").getAsFloat();
            this.velScale = r.get("vel").getAsFloat();
            this.order = r.get("order").getAsInt();
            this.prio = r.get("prio").getAsInt();
            this.seedBase = this.name.hashCode();
            this.mesh = this.mode == 4 ? meshes.get(r.has("mesh") && !r.get("mesh").isJsonNull() ? r.get("mesh").getAsString() : "quad") : null;

            JsonElement me = o.get("mat");

            if (me != null && me.isJsonObject() && me.getAsJsonObject().get("tex") != null && !me.getAsJsonObject().get("tex").isJsonNull() && me.getAsJsonObject().get("std").getAsInt() == 0)
            {
                JsonObject m = me.getAsJsonObject();

                this.tex = m.get("tex").getAsString();
                this.texId = new Identifier("impactfx", "textures/vfx/" + this.tex + ".png");
                this.ts[0] = m.getAsJsonArray("ts").get(0).getAsFloat();
                this.ts[1] = m.getAsJsonArray("ts").get(1).getAsFloat();
                this.to[0] = m.getAsJsonArray("to").get(0).getAsFloat();
                this.to[1] = m.getAsJsonArray("to").get(1).getAsFloat();
                this.flow[0] = m.getAsJsonArray("flow").get(0).getAsFloat();
                this.flow[1] = m.getAsJsonArray("flow").get(1).getAsFloat();

                float[] t = arr(m.get("tint"));

                System.arraycopy(t, 0, this.tint, 0, 4);

                this.bright = m.get("bright").getAsFloat();
                this.add = m.get("add").getAsInt() != 0;
            }
            else
            {
                this.tex = null;
                this.texId = null;
                this.bright = 1F;
                this.add = true;
            }

            float x = this.rot[0], y = this.rot[1], z = this.rot[2], w = this.rot[3];

            this.Rm[0] = 1 - 2 * (y * y + z * z); this.Rm[1] = 2 * (x * y - z * w); this.Rm[2] = 2 * (x * z + y * w);
            this.Rm[3] = 2 * (x * y + z * w); this.Rm[4] = 1 - 2 * (x * x + z * z); this.Rm[5] = 2 * (y * z - x * w);
            this.Rm[6] = 2 * (x * z - y * w); this.Rm[7] = 2 * (y * z + x * w); this.Rm[8] = 1 - 2 * (x * x + y * y);

            for (int i = 0; i < 3; i++)
            {
                for (int j = 0; j < 3; j++)
                {
                    this.M[i * 3 + j] = this.Rm[i * 3 + j] * this.scale[j];
                }
            }

            this.avgScale = (Math.abs(this.scale[0]) + Math.abs(this.scale[1]) + Math.abs(this.scale[2])) / 3F;
        }

        /* ---- emission schedule of one cycle ---- */
        private float[] births()
        {
            if (this.births != null)
            {
                return this.births;
            }

            List<Float> l = new ArrayList<>();
            int steps = 400;
            float acc = 0F, dt = this.dur / steps;

            for (int i = 0; i < steps; i++)
            {
                float r = this.rate.at((i + 0.5F) / steps, 0.5F);

                acc += r * dt;

                while (acc >= 1F && l.size() < 1500)
                {
                    acc -= 1F;
                    l.add(i * dt);
                }
            }

            for (int k = 0; k < this.bursts.size(); k++)
            {
                float[] b = this.bursts.get(k);
                int n = Math.round(this.burstN.get(k).at(0F, 0.5F));
                int cycles = Math.max(1, (int) b[1]);

                for (int c = 0; c < cycles; c++)
                {
                    float tt = b[0] + c * Math.max(0.01F, b[2]);

                    for (int i = 0; i < n && l.size() < 1500; i++)
                    {
                        l.add(tt);
                    }
                }
            }

            float[] r = new float[l.size()];

            for (int i = 0; i < r.length; i++)
            {
                r[i] = Math.min(l.get(i), this.dur - 0.0001F);
            }

            java.util.Arrays.sort(r);
            this.births = r;

            return r;
        }
    }

    /* ================= helpers ================= */

    private static float rnd(int id, int salt, int seed)
    {
        int h = id * 0x9E3779B1 ^ salt * 0x85EBCA6B ^ seed * 0x27D4EB2F;

        h ^= h >>> 16;
        h *= 0x7feb352d;
        h ^= h >>> 15;
        h *= 0x846ca68b;
        h ^= h >>> 16;

        return (h >>> 8) / 16777216F;
    }

    /** Unity euler (degrees, applied Z then X then Y) to a 3x3 matrix */
    private static float[] euler(float ex, float ey, float ez)
    {
        float a = (float) Math.toRadians(ex), b = (float) Math.toRadians(ey), c = (float) Math.toRadians(ez);
        float sa = (float) Math.sin(a), ca = (float) Math.cos(a), sb = (float) Math.sin(b), cb = (float) Math.cos(b), sc = (float) Math.sin(c), cc = (float) Math.cos(c);

        return new float[] {
            cb * cc + sb * sa * sc, -cb * sc + sb * sa * cc, sb * ca,
            ca * sc, ca * cc, -sa,
            -sb * cc + cb * sa * sc, sb * sc + cb * sa * cc, cb * ca};
    }

    private static void mul(float[] m, float x, float y, float z, float[] out)
    {
        out[0] = m[0] * x + m[1] * y + m[2] * z;
        out[1] = m[3] * x + m[4] * y + m[5] * z;
        out[2] = m[6] * x + m[7] * y + m[8] * z;
    }

    /** layer space (Unity) to camera-relative Minecraft space; w = 1 for points, 0 for directions */
    private static void world(Layer l, float x, float y, float z, boolean point, boolean scaled, float[] out)
    {
        float[] t = new float[3];

        mul(scaled ? l.M : l.Rm, x, y, z, t);

        if (point)
        {
            t[0] += l.pos[0];
            t[1] += l.pos[1];
            t[2] += l.pos[2];
        }

        float ux = t[0], uy = t[1], uz = -t[2];

        if (point)
        {
            ux *= sc; uy *= sc; uz *= sc;
        }

        out[0] = ux * yc + uz * ys + (point ? ox : 0F);
        out[1] = uy + (point ? oy : 0F);
        out[2] = -ux * ys + uz * yc + (point ? oz : 0F);
    }

    private static void unit(int id, int salt, int seed, float[] d)
    {
        float z = rnd(id, salt, seed) * 2F - 1F, a = rnd(id, salt + 1, seed) * 6.2831853F, r = (float) Math.sqrt(Math.max(0F, 1F - z * z));

        d[0] = r * (float) Math.cos(a);
        d[1] = r * (float) Math.sin(a);
        d[2] = z;
    }

    private static void norm(float[] d)
    {
        float l = (float) Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);

        if (l < 1e-6F)
        {
            d[0] = 0; d[1] = 0; d[2] = 1;
        }
        else
        {
            d[0] /= l; d[1] /= l; d[2] /= l;
        }
    }

    /** start position and direction in the layer's space */
    private static void shape(Layer l, int id, float[] p, float[] d)
    {
        JsonObject s = l.shape;
        int sd = l.seedBase;

        if (s == null)
        {
            p[0] = p[1] = p[2] = 0F;
            d[0] = 0; d[1] = 0; d[2] = 1;

            return;
        }

        int type = s.get("type").getAsInt();
        float R = Math.max(0.00001F, s.get("radius").getAsFloat()), th = s.get("thick").getAsFloat(), arc = (float) Math.toRadians(s.get("arc").getAsFloat());
        float u = rnd(id, 11, sd), an = rnd(id, 12, sd) * arc;

        if (type == 0 || type == 1 || type == 2 || type == 3)
        {
            unit(id, 13, sd, d);

            if (type >= 2 && d[2] < 0F)
            {
                d[2] = -d[2];
            }

            float in = R * (type == 1 || type == 3 ? 1F : 1F - th), rr = (float) Math.cbrt(in * in * in + (R * R * R - in * in * in) * u);

            if (type == 1 || type == 3)
            {
                rr = R;
            }

            p[0] = d[0] * rr; p[1] = d[1] * rr; p[2] = d[2] * rr;
        }
        else if (type == 10 || type == 11)
        {
            float rr = type == 11 ? R : R * (float) Math.sqrt((1F - th) * (1F - th) + (1F - (1F - th) * (1F - th)) * u);

            d[0] = (float) Math.cos(an); d[1] = (float) Math.sin(an); d[2] = 0F;
            p[0] = d[0] * rr; p[1] = d[1] * rr; p[2] = 0F;
        }
        else
        {
            float rr = R * (float) Math.sqrt((1F - th) * (1F - th) + (1F - (1F - th) * (1F - th)) * u);
            float ca = (float) Math.cos(an), sa = (float) Math.sin(an), ang = (float) Math.toRadians(s.get("angle").getAsFloat()), f = rr / R, sn = (float) Math.sin(ang);

            p[0] = ca * rr; p[1] = sa * rr; p[2] = 0F;
            d[0] = ca * f * sn; d[1] = sa * f * sn; d[2] = (float) Math.cos(ang);
        }

        float[] sc3 = arr(s.get("scale")), sp = arr(s.get("pos")), sr = arr(s.get("rot"));
        float[] pre = {p[0], p[1], p[2]};

        p[0] *= sc3[0]; p[1] *= sc3[1]; p[2] *= sc3[2];

        float[] m = euler(sr[0], sr[1], sr[2]), t = new float[3];

        mul(m, p[0], p[1], p[2], t);
        p[0] = t[0] + sp[0]; p[1] = t[1] + sp[1]; p[2] = t[2] + sp[2];

        float ra = s.get("rnd").getAsFloat(), sph = s.get("sph").getAsFloat();

        if (ra > 0F || sph > 0F)
        {
            float[] rv = new float[3], pn = {pre[0], pre[1], pre[2]};

            unit(id, 17, sd, rv);
            norm(pn);

            for (int i = 0; i < 3; i++)
            {
                d[i] = d[i] + (rv[i] - d[i]) * ra;
                d[i] = d[i] + (pn[i] - d[i]) * sph;
            }

            norm(d);
        }

        mul(m, d[0], d[1], d[2], t);
        d[0] = t[0]; d[1] = t[1]; d[2] = t[2];
    }

    /* ================= draw ================= */

    private static final class P
    {
        float x, y, z, sx, sy, sz, rz, rx, ry, vx, vy, vz, dist;
        final float[] c = new float[4];
        float u0, v0, u1, v1;
    }

    static void render(Matrix4f base, Vfx fx, float ox_, float oy_, float oz_, float yaw, float scale, float t, float alphaGain, float[] camRight, float[] camUp)
    {
        ox = ox_; oy = oy_; oz = oz_;
        yc = (float) Math.cos(yaw); ys = (float) Math.sin(yaw);
        sc = scale;
        gain = alphaGain;
        time = t;
        System.arraycopy(camRight, 0, cr, 0, 3);
        System.arraycopy(camUp, 0, cu, 0, 3);

        for (Layer l : fx.layers)
        {
            try
            {
                drawLayer(base, l, t);
            }
            catch (RuntimeException e)
            {
                /* never break the film render */
            }
        }

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.defaultBlendFunc();
    }

    /** length of one play of the effect (longest particle life): one-shot sprite effects are repeated over the clip */
    float period()
    {
        float p = 0F;

        for (Layer l : this.layers)
        {
            for (float v : l.life.b)
            {
                p = Math.max(p, v);
            }
        }

        return p + 0.1F;
    }

    private static void drawLayer(Matrix4f base, Layer l, float t)
    {
        float tt = t * l.speedMul;
        float[] bt = l.births();

        if (bt.length == 0)
        {
            return;
        }

        float delay = l.delay.at(0F, 0.5F);
        float lifeMax = 0.01F;

        for (float v : l.life.b)
        {
            lifeMax = Math.max(lifeMax, v);
        }

        for (float v : l.life.a)
        {
            lifeMax = Math.max(lifeMax, v);
        }

        int c0, c1;

        if (l.loop)
        {
            c0 = (int) Math.floor((tt - delay - lifeMax) / l.dur);
            c1 = (int) Math.floor((tt - delay) / l.dur);

            if (!l.prewarm)
            {
                c0 = Math.max(0, c0);
            }

            c0 = Math.max(c0, c1 - 80);
        }
        else
        {
            c0 = c1 = 0;
        }

        List<P> list = new ArrayList<>();
        float[] sp = new float[3], sd = new float[3], tmp = new float[3], tmp2 = new float[3], gc = new float[4], cc = new float[4];
        int sdd = l.seedBase;

        for (int c = c0; c <= c1 && list.size() < l.maxp; c++)
        {
            for (int i = 0; i < bt.length && list.size() < l.maxp; i++)
            {
                float te = delay + c * l.dur + bt[i];
                float age = tt - te;

                if (age < 0F)
                {
                    continue;
                }

                int id = c * 7919 + i;
                float ef = bt[i] / l.dur, life = Math.max(0.001F, l.life.at(ef, rnd(id, 1, sdd)));

                if (age >= life)
                {
                    continue;
                }

                float f = age / life;
                P p = new P();

                shape(l, id, sp, sd);

                float spd = l.speed.at(ef, rnd(id, 2, sdd));

                /* position: numeric integral of the velocity so over-lifetime curves work */
                float px = sp[0], py = sp[1], pz = sp[2];
                int steps = l.vel != null ? 8 : 1;
                float dt = age / steps;

                for (int k = 0; k < steps; k++)
                {
                    float u = (k + 0.5F) / steps * f;
                    float vm = l.velMod != null ? l.velMod.at(u, rnd(id, 3, sdd)) : 1F;
                    float vx = sd[0] * spd, vy = sd[1] * spd, vz = sd[2] * spd;

                    if (l.vel != null)
                    {
                        vx += l.vel[0].at(u, rnd(id, 4, sdd));
                        vy += l.vel[1].at(u, rnd(id, 5, sdd));
                        vz += l.vel[2].at(u, rnd(id, 6, sdd));

                        float rad = l.velRad.at(u, 0.5F);

                        if (rad != 0F)
                        {
                            float[] n = {px, py, pz};

                            norm(n);
                            vx += n[0] * rad; vy += n[1] * rad; vz += n[2] * rad;
                        }
                    }

                    px += vx * vm * dt; py += vy * vm * dt; pz += vz * vm * dt;
                }

                float ax = 0F, ay = 0F, az = 0F;

                if (l.force != null)
                {
                    ax = l.force[0].at(f, 0.5F); ay = l.force[1].at(f, 0.5F); az = l.force[2].at(f, 0.5F);
                }

                px += 0.5F * ax * age * age; py += 0.5F * ay * age * age; pz += 0.5F * az * age * age;

                world(l, px, py, pz, true, true, tmp);

                float gm = l.grav.at(ef, rnd(id, 7, sdd));

                p.x = tmp[0]; p.y = tmp[1] - 0.5F * 9.81F * gm * age * age * sc; p.z = tmp[2];

                /* velocity for stretched billboards */
                float da = 0.03F;
                float qx = px + sd[0] * spd * da, qy = py + sd[1] * spd * da, qz = pz + sd[2] * spd * da;

                world(l, qx, qy, qz, true, true, tmp2);
                p.vx = (tmp2[0] - tmp[0]) / da; p.vy = (tmp2[1] - tmp[1]) / da - 9.81F * gm * age * sc; p.vz = (tmp2[2] - tmp[2]) / da;

                /* size */
                float s0 = l.size.at(ef, rnd(id, 8, sdd)), s1 = l.size3d ? l.sizeY.at(ef, rnd(id, 8, sdd)) : s0, s2 = l.size3d ? l.sizeZ.at(ef, rnd(id, 8, sdd)) : s0;

                if (l.sol != null)
                {
                    float a = l.sol[0].at(f, rnd(id, 9, sdd));
                    float b = l.sol[3].a[0] != 0F ? l.sol[1].at(f, rnd(id, 9, sdd)) : a, d = l.sol[3].a[0] != 0F ? l.sol[2].at(f, rnd(id, 9, sdd)) : a;

                    s0 *= a; s1 *= b; s2 *= d;
                }

                float k = l.avgScale * sc;

                p.sx = s0 * k; p.sy = s1 * k; p.sz = s2 * k;

                /* rotation */
                p.rz = l.rotZ.at(ef, rnd(id, 10, sdd));
                p.rx = l.rot3d ? l.rotX.at(ef, rnd(id, 20, sdd)) : 0F;
                p.ry = l.rot3d ? l.rotY.at(ef, rnd(id, 21, sdd)) : 0F;

                if (l.rol != null)
                {
                    float w = 0F;

                    for (int q = 0; q < 6; q++)
                    {
                        w += l.rol[0].at((q + 0.5F) / 6F * f, rnd(id, 22, sdd)) * age / 6F;
                    }

                    p.rz += w;
                }

                /* colour */
                l.color.at(ef, rnd(id, 30, sdd), gc);

                if (l.col != null)
                {
                    l.col.at(f, rnd(id, 31, sdd), cc);

                    for (int q = 0; q < 4; q++)
                    {
                        gc[q] *= cc[q];
                    }
                }

                System.arraycopy(gc, 0, p.c, 0, 4);

                /* texture sheet */
                float u0 = 0F, v0 = 0F, u1 = 1F, v1 = 1F;

                if (l.uv != null)
                {
                    int tx = Math.max(1, l.uv.get("tx").getAsInt()), ty = Math.max(1, l.uv.get("ty").getAsInt()), total = tx * ty;
                    float cyc = l.uv.get("cycles").getAsFloat();
                    float fr = l.uvStart.at(ef, rnd(id, 40, sdd)) + l.uvFrame.at(f, rnd(id, 41, sdd)) * cyc;
                    int type = l.uv.get("type").getAsInt(), frame;

                    if (type == 1)
                    {
                        int row = l.uv.get("row").getAsInt();
                        int idx = (int) Math.floor(fr * tx);

                        idx = Math.floorMod(idx, tx);
                        frame = row * tx + idx;
                    }
                    else
                    {
                        frame = Math.floorMod((int) Math.floor(fr * total), total);
                    }

                    int col = frame % tx, row = frame / tx;

                    u0 = (float) col / tx; u1 = (float) (col + 1) / tx;
                    v1 = 1F - (float) row / ty; v0 = 1F - (float) (row + 1) / ty;
                }

                p.u0 = u0; p.v0 = v0; p.u1 = u1; p.v1 = v1;

                float[] dv = {p.x, p.y, p.z};

                p.dist = dv[0] * dv[0] + dv[1] * dv[1] + dv[2] * dv[2];
                list.add(p);
            }
        }

        if (list.isEmpty())
        {
            return;
        }

        if (!l.add)
        {
            list.sort((a, b) -> Float.compare(b.dist, a.dist));
        }

        MinecraftClient mc = MinecraftClient.getInstance();

        if (FILTERED.add(l.texId))
        {
            try
            {
                mc.getTextureManager().getTexture(l.texId).setFilter(true, false);
            }
            catch (Throwable e)
            {
                /* keep the default filter */
            }
        }

        RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);
        RenderSystem.setShaderTexture(0, l.texId);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SrcFactor.SRC_ALPHA, l.add ? GlStateManager.DstFactor.ONE : GlStateManager.DstFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);

        draw(base, l, list, 0);

        if (!l.add)
        {
            /* the Unity material is HDR: colour above 1 glows. Alpha-blended layers get that excess as a second, additive pass */
            boolean over = false;

            for (P p : list)
            {
                over |= l.bright * Math.max(l.tint[0] * p.c[0], Math.max(l.tint[1] * p.c[1], l.tint[2] * p.c[2])) > 1.02F;
            }

            if (over)
            {
                RenderSystem.blendFunc(GlStateManager.SrcFactor.SRC_ALPHA, GlStateManager.DstFactor.ONE);
                draw(base, l, list, 1);
            }
        }
    }

    /** shader packs: the quads are recorded here and drawn after the pack's final pass (see Gfx) */
    private static Gfx.TexBatch tb;

    private static void draw(Matrix4f base, Layer l, List<P> list, int pass)
    {
        boolean late = Gfx.isLate();
        BufferBuilder bb = late ? null : Tessellator.getInstance().getBuffer();

        if (late)
        {
            tb = Gfx.beginTex(l.texId, pass == 1 || l.add, l.mode == 4);
        }
        else
        {
            bb.begin(l.mode == 4 ? VertexFormat.DrawMode.TRIANGLES : VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
        }

        for (P p : list)
        {
            float r = l.bright * l.tint[0] * p.c[0], g = l.bright * l.tint[1] * p.c[1], b = l.bright * l.tint[2] * p.c[2];
            float a = Math.max(0F, Math.min(1F, l.tint[3] * p.c[3] * gain));
            int n = 1;

            if (pass == 1)
            {
                r = Math.max(0F, r - 1F); g = Math.max(0F, g - 1F); b = Math.max(0F, b - 1F);
            }
            else if (l.add)
            {
                float mx = Math.max(r, Math.max(g, b));

                if (mx > 1F)
                {
                    n = Math.min(5, (int) Math.ceil(mx));
                    r /= n; g /= n; b /= n;
                }
            }

            r = Math.min(1F, r); g = Math.min(1F, g); b = Math.min(1F, b);

            for (int k = 0; k < n; k++)
            {
                if (l.mode == 4)
                {
                    meshOut(bb, base, l, p, r, g, b, a);
                }
                else
                {
                    quadOut(bb, base, l, p, r, g, b, a);
                }
            }
        }

        if (late)
        {
            Gfx.endTex(tb);
            tb = null;

            return;
        }

        BufferRenderer.drawWithGlobalProgram(bb.end());
    }

    private static void vtx(BufferBuilder bb, Matrix4f m, Layer l, float x, float y, float z, float u, float v, float r, float g, float b, float a)
    {
        float uu = u * l.ts[0] + l.to[0] + l.flow[0] * time, vv = v * l.ts[1] + l.to[1] + l.flow[1] * time;

        if (tb != null)
        {
            tb.put(m, x, y, z, uu, 1F - vv, r, g, b, a);

            return;
        }

        bb.vertex(m, x, y, z).texture(uu, 1F - vv).color(r, g, b, a).next();
    }

    private static void quadOut(BufferBuilder bb, Matrix4f m, Layer l, P p, float r, float g, float b, float a)
    {
        float[] ex = new float[3], ey = new float[3];
        float cs = (float) Math.cos(p.rz), sn = (float) Math.sin(p.rz);
        float hx = p.sx * 0.5F, hy = p.sy * 0.5F;
        int al = l.align;

        if (l.mode == 1)
        {
            float vl = (float) Math.sqrt(p.vx * p.vx + p.vy * p.vy + p.vz * p.vz);
            float[] d = vl < 1e-4F ? new float[] {0F, 1F, 0F} : new float[] {p.vx / vl, p.vy / vl, p.vz / vl};
            float[] v = {p.x, p.y, p.z};
            float vn = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]) + 1e-5F;
            float rx = d[1] * v[2] / vn - d[2] * v[1] / vn, ry = d[2] * v[0] / vn - d[0] * v[2] / vn, rz = d[0] * v[1] / vn - d[1] * v[0] / vn;
            float rl = (float) Math.sqrt(rx * rx + ry * ry + rz * rz) + 1e-6F;
            float length = (p.sy * l.len + vl * l.velScale) * 0.5F;

            ex[0] = rx / rl * hx; ex[1] = ry / rl * hx; ex[2] = rz / rl * hx;
            ey[0] = d[0] * length; ey[1] = d[1] * length; ey[2] = d[2] * length;
        }
        else if (l.mode == 2)
        {
            ex[0] = cs * hx; ex[2] = sn * hx;
            ey[0] = -sn * hy; ey[2] = cs * hy;
        }
        else if (l.mode == 3)
        {
            float hl = (float) Math.sqrt(cr[0] * cr[0] + cr[2] * cr[2]) + 1e-6F;

            ex[0] = cr[0] / hl * hx; ex[2] = cr[2] / hl * hx;
            ey[1] = hy;
        }
        else if (al == 2 || al == 1)
        {
            float[] x0 = new float[3], y0 = new float[3];

            if (al == 2)
            {
                world(l, cs, sn, 0F, false, false, x0);
                world(l, -sn, cs, 0F, false, false, y0);
            }
            else
            {
                x0[0] = cs; x0[2] = 0F; x0[1] = sn;
                y0[0] = -sn; y0[1] = cs;
                world(l, 0F, 0F, 0F, false, false, new float[3]);
            }

            ex[0] = x0[0] * hx; ex[1] = x0[1] * hx; ex[2] = x0[2] * hx;
            ey[0] = y0[0] * hy; ey[1] = y0[1] * hy; ey[2] = y0[2] * hy;
        }
        else
        {
            for (int i = 0; i < 3; i++)
            {
                ex[i] = (cr[i] * cs + cu[i] * sn) * hx;
                ey[i] = (-cr[i] * sn + cu[i] * cs) * hy;
            }
        }

        float x = p.x, y = p.y, z = p.z;

        vtx(bb, m, l, x - ex[0] - ey[0], y - ex[1] - ey[1], z - ex[2] - ey[2], p.u0, p.v0, r, g, b, a);
        vtx(bb, m, l, x + ex[0] - ey[0], y + ex[1] - ey[1], z + ex[2] - ey[2], p.u1, p.v0, r, g, b, a);
        vtx(bb, m, l, x + ex[0] + ey[0], y + ex[1] + ey[1], z + ex[2] + ey[2], p.u1, p.v1, r, g, b, a);
        vtx(bb, m, l, x - ex[0] + ey[0], y - ex[1] + ey[1], z - ex[2] + ey[2], p.u0, p.v1, r, g, b, a);
    }

    private static void meshOut(BufferBuilder bb, Matrix4f m, Layer l, P p, float r, float g, float b, float a)
    {
        float[] verts = l.mesh[0], tris = l.mesh[1];
        float[] rot = euler(p.rx * 57.29578F, p.ry * 57.29578F, p.rz * 57.29578F), t = new float[3], w = new float[3];

        for (int i = 0; i < tris.length; i++)
        {
            int vi = (int) tris[i] * 5;

            mul(rot, verts[vi] * p.sx, verts[vi + 1] * p.sy, verts[vi + 2] * p.sz, t);
            world(l, t[0], t[1], t[2], false, false, w);

            float du = verts[vi + 3], dv = verts[vi + 4];
            float u = p.u0 + (p.u1 - p.u0) * du, v = p.v0 + (p.v1 - p.v0) * dv;

            vtx(bb, m, l, p.x + w[0], p.y + w[1], p.z + w[2], u, v, r, g, b, a);
        }
    }
}
