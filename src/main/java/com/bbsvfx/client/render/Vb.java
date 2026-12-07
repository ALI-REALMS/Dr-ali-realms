package com.bbsvfx.client.render;

import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexFormat;
import org.joml.Matrix4f;

/** 1.21 buffer holder: a BufferBuilder only exists between Tessellator.begin and end, so this keeps the old begin / vertex / end flow. */
public final class Vb
{
    private BufferBuilder cur;

    public void begin(VertexFormat.DrawMode mode, VertexFormat format)
    {
        this.cur = Tessellator.getInstance().begin(mode, format);
    }

    public VertexConsumer vertex(Matrix4f matrix, float x, float y, float z)
    {
        return this.cur.vertex(matrix, x, y, z);
    }

    /** @return the finished buffer, or null when nothing was drawn */
    public BuiltBuffer end()
    {
        BuiltBuffer buffer = this.cur == null ? null : this.cur.endNullable();

        this.cur = null;

        return buffer;
    }
}
