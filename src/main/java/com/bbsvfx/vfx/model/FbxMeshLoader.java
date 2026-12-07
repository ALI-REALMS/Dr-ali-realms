package com.bbsvfx.vfx.model;

import com.bbsvfx.BBSVfxAddon;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.Inflater;

/**
 * Lightweight parser for binary Kaydara FBX ({@code .fbx}) and Wavefront ({@code .obj}) mesh files
 * used by Unity {@code ParticleSystemRenderer} MESH emitters.
 */
public final class FbxMeshLoader
{
    private FbxMeshLoader()
    {}

    public static VfxMeshLibrary.MeshData load(Path file, String group)
    {
        if (file == null || !Files.isRegularFile(file))
        {
            return null;
        }

        String name = file.getFileName().toString().toLowerCase();
        try
        {
            if (name.endsWith(".obj"))
            {
                return loadObj(file, group);
            }
            if (name.endsWith(".fbx"))
            {
                byte[] data = Files.readAllBytes(file);
                if (isBinaryFbx(data))
                {
                    return loadBinaryFbx(data, file);
                }
            }
        }
        catch (Exception e)
        {
            BBSVfxAddon.LOGGER.warn("Failed loading Unity mesh {}: {}", file.getFileName(), e.getMessage());
        }

        return null;
    }

    private static boolean isBinaryFbx(byte[] data)
    {
        if (data.length < 27)
        {
            return false;
        }
        String magic = new String(data, 0, 18, StandardCharsets.US_ASCII);
        return "Kaydara FBX Binary".equals(magic);
    }

    private static VfxMeshLibrary.MeshData loadBinaryFbx(byte[] data, Path file) throws Exception
    {
        ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int version = buf.getInt(23);
        int headerSize = version >= 7500 ? 25 : 13;

        FbxParseState state = new FbxParseState();
        state.unitScale = 0.01F; /* Default FBX cm -> Unity meters */

        parseNodeList(buf, 27, data.length, version, headerSize, state, 0);

        if (state.vertices == null || state.vertices.length < 9 || state.polyIndices == null || state.polyIndices.length < 3)
        {
            BBSVfxAddon.LOGGER.warn("FBX {} had no extractable Geometry vertices", file.getFileName());
            return null;
        }

        /* Convert FBX cm (usually UnitScaleFactor=1.0 -> *0.01 = meters) and apply root Model scale if present */
        float scale = state.unitScale;
        /* Heuristic sanity check: if UnitScaleFactor was already 100 (meters) or mesh radius < 0.05 after *0.01, adapt */
        double maxAbsRaw = 0D;
        for (double v : state.vertices)
        {
            maxAbsRaw = Math.max(maxAbsRaw, Math.abs(v));
        }
        if (maxAbsRaw * scale < 0.05D && maxAbsRaw > 0.05D)
        {
            scale = 1.0F;
        }

        /* Fan-triangulate polygons and resolve UVs (supports Direct & IndexToDirect, ByPolygonVertex & ByVertice) */
        List<Float> vertList = new ArrayList<>();
        List<Integer> triList = new ArrayList<>();
        List<Integer> currentPoly = new ArrayList<>();
        List<Integer> currentPolyUvSlots = new ArrayList<>();

        int polyVertCursor = 0;
        for (int i = 0; i < state.polyIndices.length; i++)
        {
            int rawIdx = state.polyIndices[i];
            boolean endOfPoly = rawIdx < 0;
            int vertIdx = endOfPoly ? ~rawIdx : rawIdx;

            currentPoly.add(vertIdx);
            currentPolyUvSlots.add(polyVertCursor);
            polyVertCursor++;

            if (endOfPoly)
            {
                if (currentPoly.size() >= 3)
                {
                    int v0Idx = emitFbxVertex(vertList, state, currentPoly.get(0), currentPolyUvSlots.get(0), scale);
                    for (int k = 1; k + 1 < currentPoly.size(); k++)
                    {
                        int v1Idx = emitFbxVertex(vertList, state, currentPoly.get(k), currentPolyUvSlots.get(k), scale);
                        int v2Idx = emitFbxVertex(vertList, state, currentPoly.get(k + 1), currentPolyUvSlots.get(k + 1), scale);
                        /* Flip Z in emitFbxVertex -> reverse winding (v0, v2, v1) to keep front faces outward */
                        triList.add(v0Idx);
                        triList.add(v2Idx);
                        triList.add(v1Idx);
                    }
                }
                currentPoly.clear();
                currentPolyUvSlots.clear();
            }
        }

        if (triList.isEmpty())
        {
            return null;
        }

        float[] verts = new float[vertList.size()];
        for (int i = 0; i < verts.length; i++) verts[i] = vertList.get(i);
        int[] tris = new int[triList.size()];
        for (int i = 0; i < tris.length; i++) tris[i] = triList.get(i);

        return new VfxMeshLibrary.MeshData(verts, tris);
    }

    private static int emitFbxVertex(List<Float> outVerts, FbxParseState state, int vertIdx, int polyVertIdx, float scale)
    {
        int outIndex = outVerts.size() / 5;
        int base = vertIdx * 3;
        float x = (base + 2 < state.vertices.length) ? (float) (state.vertices[base] * scale) : 0F;
        float y = (base + 2 < state.vertices.length) ? (float) (state.vertices[base + 1] * scale) : 0F;
        float z = (base + 2 < state.vertices.length) ? (float) (-state.vertices[base + 2] * scale) : 0F;

        float u = 0F;
        float v = 0F;
        if (state.uv != null && state.uv.length >= 2)
        {
            int uvElementIdx = state.uvByVertice ? vertIdx : polyVertIdx;
            int resolvedUvIdx = uvElementIdx;
            if (state.uvIndex != null && uvElementIdx >= 0 && uvElementIdx < state.uvIndex.length)
            {
                resolvedUvIdx = state.uvIndex[uvElementIdx];
            }
            int uOff = resolvedUvIdx * 2;
            if (uOff >= 0 && uOff + 1 < state.uv.length)
            {
                u = (float) state.uv[uOff];
                v = (float) state.uv[uOff + 1];
            }
        }

        outVerts.add(x);
        outVerts.add(y);
        outVerts.add(z);
        outVerts.add(u);
        outVerts.add(v);
        return outIndex;
    }

    private static void parseNodeList(
        ByteBuffer buf, int start, int limit, int version, int headerSize,
        FbxParseState state, int depth
    ) throws Exception
    {
        int pos = start;
        while (pos + headerSize <= limit)
        {
            long endOff;
            long numProps;
            long propListLen;
            int nameLen;
            int propStart;

            if (version >= 7500)
            {
                endOff = buf.getLong(pos);
                numProps = buf.getLong(pos + 8);
                propListLen = buf.getLong(pos + 16);
                nameLen = buf.get(pos + 24) & 0xFF;
                propStart = pos + 25 + nameLen;
            }
            else
            {
                endOff = Integer.toUnsignedLong(buf.getInt(pos));
                numProps = Integer.toUnsignedLong(buf.getInt(pos + 4));
                propListLen = Integer.toUnsignedLong(buf.getInt(pos + 8));
                nameLen = buf.get(pos + 12) & 0xFF;
                propStart = pos + 13 + nameLen;
            }

            if (endOff == 0L || endOff > limit || propStart > (int) endOff)
            {
                break;
            }

            byte[] nameBytes = new byte[nameLen];
            buf.position(propStart - nameLen);
            buf.get(nameBytes);
            String nodeName = new String(nameBytes, StandardCharsets.US_ASCII);

            int childrenStart = propStart + (int) propListLen;

            if ("P".equals(nodeName) && numProps >= 5)
            {
                readFbxPropertyP(buf, propStart, (int) numProps, state);
            }
            else if ("Vertices".equals(nodeName) && numProps >= 1 && state.vertices == null)
            {
                state.vertices = readDoubleArrayProp(buf, propStart);
            }
            else if ("PolygonVertexIndex".equals(nodeName) && numProps >= 1 && state.polyIndices == null)
            {
                state.polyIndices = readIntArrayProp(buf, propStart);
            }
            else if ("MappingInformationType".equals(nodeName) && numProps >= 1 && state.inLayerElementUv)
            {
                String mType = readStringProp(buf, propStart);
                if ("ByVertice".equalsIgnoreCase(mType))
                {
                    state.uvByVertice = true;
                }
            }
            else if ("UV".equals(nodeName) && numProps >= 1 && state.inLayerElementUv && state.uv == null)
            {
                state.uv = readDoubleArrayProp(buf, propStart);
            }
            else if ("UVIndex".equals(nodeName) && numProps >= 1 && state.inLayerElementUv && state.uvIndex == null)
            {
                state.uvIndex = readIntArrayProp(buf, propStart);
            }

            boolean wasUv = state.inLayerElementUv;
            if ("LayerElementUV".equals(nodeName))
            {
                state.inLayerElementUv = true;
            }

            if (childrenStart < (int) endOff && depth < 12)
            {
                parseNodeList(buf, childrenStart, (int) endOff, version, headerSize, state, depth + 1);
            }

            state.inLayerElementUv = wasUv;
            pos = (int) endOff;
        }
    }

    private static void readFbxPropertyP(ByteBuffer buf, int propStart, int numProps, FbxParseState state)
    {
        try
        {
            buf.position(propStart);
            String propName = readNextPropAsString(buf);
            if (!"UnitScaleFactor".equals(propName))
            {
                return;
            }
            /* Skip type strings: type (1), label (2), flags (3) -> read 5th property value */
            for (int i = 1; i < 4; i++)
            {
                skipProp(buf);
            }
            byte code = buf.get();
            if (code == 'D')
            {
                double v = buf.getDouble();
                if (v > 0D && v < 10000D) state.unitScale = (float) (v * 0.01D);
            }
            else if (code == 'F')
            {
                float v = buf.getFloat();
                if (v > 0F && v < 10000F) state.unitScale = v * 0.01F;
            }
        }
        catch (Exception ignored)
        {}
    }

    private static String readStringProp(ByteBuffer buf, int pos)
    {
        buf.position(pos);
        return readNextPropAsString(buf);
    }

    private static String readNextPropAsString(ByteBuffer buf)
    {
        byte code = buf.get();
        if (code == 'S' || code == 'R')
        {
            int len = buf.getInt();
            if (len <= 0 || len > 100000) return "";
            byte[] b = new byte[len];
            buf.get(b);
            return new String(b, StandardCharsets.UTF_8);
        }
        return "";
    }

    private static void skipProp(ByteBuffer buf)
    {
        byte code = buf.get();
        switch (code)
        {
            case 'Y' -> buf.position(buf.position() + 2);
            case 'C' -> buf.position(buf.position() + 1);
            case 'I', 'F' -> buf.position(buf.position() + 4);
            case 'L', 'D' -> buf.position(buf.position() + 8);
            case 'S', 'R' -> {
                int len = buf.getInt();
                if (len > 0) buf.position(buf.position() + len);
            }
            default -> {}
        }
    }

    private static double[] readDoubleArrayProp(ByteBuffer buf, int pos) throws Exception
    {
        buf.position(pos);
        byte code = buf.get();
        if (code != 'd' && code != 'f')
        {
            return null;
        }
        int arrLen = buf.getInt();
        int encoding = buf.getInt();
        int compLen = buf.getInt();
        byte[] raw = readArrayPayload(buf, arrLen, encoding, compLen, code == 'd' ? 8 : 4);
        ByteBuffer ab = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        double[] out = new double[arrLen];
        if (code == 'd')
        {
            for (int i = 0; i < arrLen; i++) out[i] = ab.getDouble();
        }
        else
        {
            for (int i = 0; i < arrLen; i++) out[i] = ab.getFloat();
        }
        return out;
    }

    private static int[] readIntArrayProp(ByteBuffer buf, int pos) throws Exception
    {
        buf.position(pos);
        byte code = buf.get();
        if (code != 'i')
        {
            return null;
        }
        int arrLen = buf.getInt();
        int encoding = buf.getInt();
        int compLen = buf.getInt();
        byte[] raw = readArrayPayload(buf, arrLen, encoding, compLen, 4);
        ByteBuffer ab = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        int[] out = new int[arrLen];
        for (int i = 0; i < arrLen; i++) out[i] = ab.getInt();
        return out;
    }

    private static byte[] readArrayPayload(ByteBuffer buf, int arrLen, int encoding, int compLen, int elemBytes) throws Exception
    {
        if (encoding == 0)
        {
            byte[] out = new byte[arrLen * elemBytes];
            buf.get(out);
            return out;
        }

        byte[] compressed = new byte[compLen];
        buf.get(compressed);
        Inflater inflater = new Inflater();
        inflater.setInput(compressed);
        ByteArrayOutputStream baos = new ByteArrayOutputStream(arrLen * elemBytes);
        byte[] tmp = new byte[4096];
        while (!inflater.finished())
        {
            int n = inflater.inflate(tmp);
            if (n == 0 && inflater.needsInput())
            {
                break;
            }
            baos.write(tmp, 0, n);
        }
        inflater.end();
        return baos.toByteArray();
    }

    private static VfxMeshLibrary.MeshData loadObj(Path file, String group) throws IOException
    {
        List<float[]> pos = new ArrayList<>();
        List<float[]> uvs = new ArrayList<>();
        List<Float> vertList = new ArrayList<>();
        List<Integer> triList = new ArrayList<>();

        boolean inGroup = group == null;
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8))
        {
            String t = line.trim();
            if (t.startsWith("v "))
            {
                String[] p = t.split("\\s+");
                if (p.length >= 4)
                {
                    pos.add(new float[] {
                        Float.parseFloat(p[1]),
                        Float.parseFloat(p[2]),
                        -Float.parseFloat(p[3])
                    });
                }
            }
            else if (t.startsWith("vt "))
            {
                String[] p = t.split("\\s+");
                if (p.length >= 3)
                {
                    uvs.add(new float[] {Float.parseFloat(p[1]), Float.parseFloat(p[2])});
                }
            }
            else if (group != null && (t.startsWith("g ") || t.startsWith("o ")))
            {
                inGroup = t.substring(2).trim().equals(group);
            }
            else if (inGroup && t.startsWith("f "))
            {
                String[] p = t.split("\\s+");
                if (p.length < 4) continue;
                int[] faceIdx = new int[p.length - 1];
                for (int i = 1; i < p.length; i++)
                {
                    String[] parts = p[i].split("/");
                    int vi = Integer.parseInt(parts[0]);
                    vi = vi < 0 ? pos.size() + vi : vi - 1;
                    int ti = -1;
                    if (parts.length > 1 && !parts[1].isEmpty())
                    {
                        ti = Integer.parseInt(parts[1]);
                        ti = ti < 0 ? uvs.size() + ti : ti - 1;
                    }
                    float[] xyz = (vi >= 0 && vi < pos.size()) ? pos.get(vi) : new float[] {0F, 0F, 0F};
                    float[] uv = (ti >= 0 && ti < uvs.size()) ? uvs.get(ti) : new float[] {0F, 0F};
                    faceIdx[i - 1] = vertList.size() / 5;
                    vertList.addAll(Arrays.asList(xyz[0], xyz[1], xyz[2], uv[0], uv[1]));
                }
                for (int k = 1; k + 1 < faceIdx.length; k++)
                {
                    triList.add(faceIdx[0]);
                    triList.add(faceIdx[k + 1]);
                    triList.add(faceIdx[k]);
                }
            }
        }

        if (triList.isEmpty())
        {
            return null;
        }
        float[] verts = new float[vertList.size()];
        for (int i = 0; i < verts.length; i++) verts[i] = vertList.get(i);
        int[] tris = new int[triList.size()];
        for (int i = 0; i < tris.length; i++) tris[i] = triList.get(i);
        return new VfxMeshLibrary.MeshData(verts, tris);
    }

    private static final class FbxParseState
    {
        float unitScale = 0.01F;
        double[] vertices;
        int[] polyIndices;
        boolean inLayerElementUv = false;
        boolean uvByVertice = false;
        double[] uv;
        int[] uvIndex;
    }
}
