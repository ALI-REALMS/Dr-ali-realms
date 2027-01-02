package Glaxium.Crowd.client.renderers;

import Glaxium.Crowd.client.CrowdLookAtSolver;
import Glaxium.Crowd.client.CrowdSimDriver;
import Glaxium.Crowd.sim.CrowdSim;
import Glaxium.Crowd.sim.SimScene;
import Glaxium.Crowd.forms.CrowdForm;
import Glaxium.Crowd.generator.CrowdAgent;
import Glaxium.Crowd.generator.CrowdGenerator;
import com.mojang.blaze3d.systems.RenderSystem;
import mchorse.bbs_mod.forms.FormUtilsClient;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.forms.entities.StubEntity;
import mchorse.bbs_mod.forms.forms.BodyPart;
import mchorse.bbs_mod.forms.forms.Form;
import mchorse.bbs_mod.forms.renderers.FormRenderType;
import mchorse.bbs_mod.forms.renderers.FormRenderer;
import mchorse.bbs_mod.forms.renderers.FormRenderingContext;
import mchorse.bbs_mod.forms.renderers.ModelFormRenderer;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import mchorse.bbs_mod.utils.MatrixStackUtils;
import mchorse.bbs_mod.utils.colors.Colors;
import mchorse.bbs_mod.utils.joml.Vectors;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CrowdFormRenderer extends FormRenderer<CrowdForm>
{
    private IEntity entity = new StubEntity();
    private final CrowdLookAtSolver solver = new CrowdLookAtSolver();
    /** One entity per member while looking at something, so each head can turn on its own. */
    private final Map<Integer, StubEntity> agentEntities = new HashMap<>();
    /** The game tick each member's animation has been run up to. */
    private final Map<Integer, Integer> lastTicks = new HashMap<>();
    private final CrowdSimDriver driver = new CrowdSimDriver();

    public CrowdFormRenderer(CrowdForm form)
    {
        super(form);
    }

    @Override
    public void renderBodyParts(FormRenderingContext context)
    {
        List<BodyPart> parts = this.form.parts.getList();
        boolean isPreview = context.ui || context.type == FormRenderType.PREVIEW;
        MatrixStack stack = context.stack;
        IEntity parentEntity = context.entity;
        int mode = this.form.simMode.get();
        boolean sim = mode != CrowdForm.MODE_STATIC;
        double time = CrowdSimDriver.timeOf(parentEntity, context.transition);

        /* Walking crowds don't need the layout; a battle starts from it. */
        List<CrowdAgent> agents = mode == CrowdForm.MODE_WANDER || mode == CrowdForm.MODE_ROUTES
            ? new ArrayList<>()
            : CrowdGenerator.generate(this.form, parentEntity, isPreview);

        if (sim)
        {
            agents = this.driver.run(this.form, agents, parentEntity, isPreview, time);

            if (this.form.showGuides.get() && this.driver.scene() != null)
            {
                this.drawGuides(stack, this.driver.scene());
            }
        }
        else
        {
            this.lastTicks.clear();
        }

        boolean looking = this.solver.begin(this.form, context, isPreview, agents.size());

        if (!looking && !sim)
        {
            this.agentEntities.clear();
        }
        else
        {
            final int agentCount = agents.size();
            this.agentEntities.keySet().removeIf((index) -> index >= agentCount);
        }

        String[] lines = this.form.showLines.get() ? this.speechLines() : new String[0];

        for (int i = 0; i < agents.size(); i++)
        {
            CrowdAgent agent = agents.get(i);
            Form partForm = parts.isEmpty() ? null : parts.get(agent.modelIndex % parts.size()).getForm();
            CrowdLookAtSolver.AgentLook look = looking && partForm != null ? this.solver.solve(i, agent, partForm) : null;
            float yaw = agent.yaw + (look == null ? 0F : look.bodyYaw);

            stack.push();
            if (context.world != null)
            {
                context.world.push();
            }

            stack.translate(agent.x, agent.y, agent.z);
            stack.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(yaw));

            if (context.world != null)
            {
                context.world.translate(agent.x, agent.y, agent.z);
                context.world.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(yaw));
            }

            if (agent.lunge != 0F)
            {
                stack.translate(0D, 0D, 0.45D * agent.lunge);

                if (context.world != null)
                {
                    context.world.translate(0D, 0D, 0.45D * agent.lunge);
                }
            }

            if (agent.fall != 0F)
            {
                stack.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-agent.fall));

                if (context.world != null)
                {
                    context.world.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-agent.fall));
                }
            }

            if (partForm != null)
            {
                if ((look != null || sim) && parentEntity != null)
                {
                    StubEntity agentEntity = this.agentEntities.computeIfAbsent(i, (k) -> new StubEntity());

                    if (sim)
                    {
                        agentEntity = this.advance(i, agentEntity, agent, time);
                    }

                    agentEntity.copy(parentEntity);
                    agentEntity.setWorld(parentEntity.getWorld());
                    agentEntity.setAge(parentEntity.getAge());

                    float headYaw = look != null ? look.headYaw : 0F;
                    float pitch = look != null ? look.pitch : 0F;

                    if (look == null && agent.gaze)
                    {
                        float toTarget = (float) Math.toDegrees(Math.atan2(agent.gazeX - agent.x, agent.gazeZ - agent.z));

                        headYaw = -Math.max(-70F, Math.min(70F, CrowdLookAtSolver.wrap(toTarget - agent.yaw)));
                    }

                    /* Body turning is done by the matrices above; the entity only carries the head, and
                     * previous values match current ones so nothing is interpolated between frames. */
                    agentEntity.setYaw(0F);
                    agentEntity.setPrevYaw(0F);
                    agentEntity.setBodyYaw(0F);
                    agentEntity.setPrevBodyYaw(0F);
                    agentEntity.setPrevPrevBodyYaw(0F);
                    agentEntity.setHeadYaw(headYaw);
                    agentEntity.setPrevHeadYaw(headYaw);
                    agentEntity.setPitch(pitch);
                    agentEntity.setPrevPitch(pitch);

                    if (sim)
                    {
                        agentEntity.setSprinting(agent.state == CrowdSim.RUN);
                        agentEntity.setOnGround(true);
                    }

                    context.entity = agentEntity;
                }

                FormUtilsClient.render(partForm, context);
                context.entity = parentEntity;

                if (agent.speaking && lines.length > 0 && context.world != null && agent.fall == 0F)
                {
                    float height = Math.max(1F, partForm.hitboxHeight.get()) + 0.35F;

                    this.drawText(stack, height, lines[Math.floorMod(agent.line, lines.length)]);
                }
            }

            if (context.world != null)
            {
                context.world.pop();
            }
            stack.pop();
        }
    }

    /** Runs the member's leg and arm animation one game tick at a time, so it follows the film time. */
    private StubEntity advance(int index, StubEntity entity, CrowdAgent agent, double time)
    {
        int tick = (int) Math.floor(time);
        Integer last = this.lastTicks.get(index);

        if (last == null || tick < last || tick - last > 6)
        {
            entity = new StubEntity();
            this.agentEntities.put(index, entity);
            last = tick - 1;
        }

        for (int k = last + 1; k <= tick; k++)
        {
            entity.setPrevX(0D);
            entity.setPrevZ(0D);
            entity.setPosition(0D, 0D, agent.speed);

            if (agent.swingEvery > 0 && (k + index) % agent.swingEvery == 0)
            {
                entity.swingArm();
            }

            entity.update();
        }

        this.lastTicks.put(index, tick);

        return entity;
    }

    private String[] speechLines()
    {
        List<String> out = new ArrayList<>();

        for (String line : this.form.lines.get().split("\n"))
        {
            if (!line.trim().isEmpty())
            {
                out.add(line.trim());
            }
        }

        return out.toArray(new String[0]);
    }

    /** A line of text above the member, turned to face the camera. */
    private void drawText(MatrixStack stack, float height, String text)
    {
        try
        {
            MinecraftClient mc = MinecraftClient.getInstance();
            TextRenderer font = mc.textRenderer;
            Quaternionf rotation = new Quaternionf();

            stack.push();
            stack.translate(0F, height, 0F);
            stack.peek().getPositionMatrix().getNormalizedRotation(rotation);
            rotation.conjugate().mul(mc.gameRenderer.getCamera().getRotation());
            stack.multiply(rotation);
            stack.scale(-0.025F, -0.025F, 0.025F);

            VertexConsumerProvider.Immediate buffers = mc.getBufferBuilders().getEntityVertexConsumers();
            float width = font.getWidth(text);

            font.draw(text, -width / 2F, 0F, 0xFFFFFFFF, false, stack.peek().getPositionMatrix(), buffers, TextRenderer.TextLayerType.SEE_THROUGH, 0x80000000, LightmapTextureManager.MAX_LIGHT_COORDINATE);
            buffers.draw();
            stack.pop();
        }
        catch (Throwable ignored)
        {
        }
    }

    /** Routes, bounds and areas as coloured lines, so the scene can be seen while it is edited. */
    private void drawGuides(MatrixStack stack, SimScene scene)
    {
        try
        {
            Matrix4f m = stack.peek().getPositionMatrix();
            float y = 0.06F;

            RenderSystem.setShader(GameRenderer::getPositionColorProgram);
            RenderSystem.disableDepthTest();
            RenderSystem.lineWidth(2F);

            if (scene.boundsEnabled)
            {
                float hx = scene.boundsX / 2F;
                float hz = scene.boundsZ / 2F;

                if (scene.boundsCircle)
                {
                    this.circle(m, 0D, 0D, hx, hz, y, 1F, 0.9F, 0.2F);
                }
                else
                {
                    this.line(m, new double[][] {{-hx, -hz}, {hx, -hz}, {hx, hz}, {-hx, hz}, {-hx, -hz}}, y, 1F, 0.9F, 0.2F);
                }
            }

            for (SimScene.Route route : scene.routes)
            {
                List<double[]> curve = CrowdSim.guide(route);

                if (curve.size() < 2)
                {
                    continue;
                }

                double[][] centre = curve.toArray(new double[0][]);
                int n = centre.length;
                double[][] left = new double[n][2];
                double[][] right = new double[n][2];
                double half = route.width / 2D;

                for (int k = 0; k < n; k++)
                {
                    double[] a = centre[Math.max(0, k - 1)];
                    double[] b = centre[Math.min(n - 1, k + 1)];
                    double dx = b[0] - a[0];
                    double dz = b[1] - a[1];
                    double l = Math.hypot(dx, dz);
                    double nx = l < 1e-6 ? 0D : dz / l;
                    double nz = l < 1e-6 ? 0D : -dx / l;

                    left[k][0] = centre[k][0] + nx * half;
                    left[k][1] = centre[k][1] + nz * half;
                    right[k][0] = centre[k][0] - nx * half;
                    right[k][1] = centre[k][1] - nz * half;
                }

                this.line(m, centre, y, 0.2F, 0.85F, 1F);
                this.line(m, left, y, 0.1F, 0.4F, 0.6F);
                this.line(m, right, y, 0.1F, 0.4F, 0.6F);

                for (double[] point : route.points)
                {
                    this.cross(m, point[0], point[1], y, 0.2F, 0.85F, 1F);
                }
            }

            for (SimScene.Area area : scene.areas)
            {
                float[] c = AREA_COLORS[Math.max(0, Math.min(AREA_COLORS.length - 1, area.type))];

                if (area.type == SimScene.A_FORBID_BOX)
                {
                    double hx = area.sizeX / 2D;
                    double hz = area.sizeZ / 2D;

                    this.line(m, new double[][] {{area.x - hx, area.z - hz}, {area.x + hx, area.z - hz}, {area.x + hx, area.z + hz}, {area.x - hx, area.z + hz}, {area.x - hx, area.z - hz}}, y, c[0], c[1], c[2]);
                }
                else
                {
                    this.circle(m, area.x, area.z, area.radius, area.radius, y, c[0], c[1], c[2]);
                }

                this.cross(m, area.x, area.z, y, c[0], c[1], c[2]);
            }

            RenderSystem.lineWidth(1F);
            RenderSystem.enableDepthTest();
        }
        catch (Throwable ignored)
        {
            RenderSystem.enableDepthTest();
        }
    }

    private static final float[][] AREA_COLORS = {
        {0.3F, 1F, 0.3F},   /* attention */
        {0.3F, 0.5F, 1F},   /* gather */
        {1F, 0.25F, 0.25F}, /* forbidden circle */
        {1F, 0.25F, 0.25F}, /* forbidden box */
        {0.8F, 0.4F, 1F},   /* sound */
        {1F, 0.6F, 0.1F}    /* danger */
    };

    private void cross(Matrix4f m, double x, double z, float y, float r, float g, float b)
    {
        this.line(m, new double[][] {{x - 0.4D, z}, {x + 0.4D, z}}, y, r, g, b);
        this.line(m, new double[][] {{x, z - 0.4D}, {x, z + 0.4D}}, y, r, g, b);
    }

    private void circle(Matrix4f m, double cx, double cz, double rx, double rz, float y, float r, float g, float b)
    {
        int n = 48;
        double[][] pts = new double[n + 1][2];

        for (int i = 0; i <= n; i++)
        {
            double a = i / (double) n * Math.PI * 2D;

            pts[i][0] = cx + Math.cos(a) * rx;
            pts[i][1] = cz + Math.sin(a) * rz;
        }

        this.line(m, pts, y, r, g, b);
    }

    private void line(Matrix4f m, double[][] pts, float y, float r, float g, float b)
    {
        if (pts.length < 2)
        {
            return;
        }

        BufferBuilder buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.DEBUG_LINE_STRIP, VertexFormats.POSITION_COLOR);

        for (double[] p : pts)
        {
            buffer.vertex(m, (float) p[0], y, (float) p[1]).color(r, g, b, 1F);
        }

        BufferRenderer.drawWithGlobalProgram(buffer.end());
    }

    @Override
    protected void renderInUI(UIContext context, int x1, int y1, int x2, int y2)
    {
        int size = Math.min(x2 - x1, y2 - y1) - 8;

        if (size <= 40)
        {
            if (size <= 0) size = 24;
            float x = (x1 + x2 - size) / 2F;
            float y = (y1 + y2 - size) / 2F;
            context.batcher.scaledIcon(Icons.USER, Colors.WHITE, x, y, size);
        }
        else
        {
            MatrixStack stack = context.batcher.getContext().getMatrices();
            Matrix4f uiMatrix = ModelFormRenderer.getUIMatrix(context, x1, y1, x2, y2);

            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            stack.push();

            this.applyTransforms(uiMatrix, context.getTransition());
            MatrixStackUtils.multiply(stack, uiMatrix);
            stack.multiply(RotationAxis.NEGATIVE_Y.rotationDegrees(180F));
            stack.peek().getNormalMatrix().getScale(Vectors.EMPTY_3F);
            stack.peek().getNormalMatrix().scale(1F / Vectors.EMPTY_3F.x, -1F / Vectors.EMPTY_3F.y, 1F / Vectors.EMPTY_3F.z);

            this.renderBodyParts(new FormRenderingContext()
                .set(FormRenderType.ENTITY, this.entity, stack, LightmapTextureManager.pack(15, 15), OverlayTexture.DEFAULT_UV, context.getTransition())
                .inUI());

            stack.pop();
            RenderSystem.depthFunc(GL11.GL_ALWAYS);
        }
    }
}
