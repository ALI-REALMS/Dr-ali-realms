package Glaxium.Crowd.client.renderers;

import Glaxium.Crowd.client.CrowdLookAtSolver;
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
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CrowdFormRenderer extends FormRenderer<CrowdForm>
{
    private IEntity entity = new StubEntity();
    private final CrowdLookAtSolver solver = new CrowdLookAtSolver();
    /** One entity per member while looking at something, so each head can turn on its own. */
    private final Map<Integer, StubEntity> agentEntities = new HashMap<>();

    public CrowdFormRenderer(CrowdForm form)
    {
        super(form);
    }

    @Override
    public void renderBodyParts(FormRenderingContext context)
    {
        List<BodyPart> parts = this.form.parts.getList();
        boolean isPreview = context.ui || context.type == FormRenderType.PREVIEW;
        List<CrowdAgent> agents = CrowdGenerator.generate(this.form, context.entity, isPreview);

        MatrixStack stack = context.stack;
        IEntity parentEntity = context.entity;
        boolean looking = this.solver.begin(this.form, context, isPreview, agents.size());

        if (!looking)
        {
            this.agentEntities.clear();
        }
        else
        {
            this.agentEntities.keySet().removeIf((index) -> index >= agents.size());
        }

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

            if (partForm != null)
            {
                if (look != null && parentEntity != null)
                {
                    StubEntity agentEntity = this.agentEntities.computeIfAbsent(i, (k) -> new StubEntity());

                    agentEntity.copy(parentEntity);
                    agentEntity.setWorld(parentEntity.getWorld());
                    agentEntity.setAge(parentEntity.getAge());

                    /* Body turning is done by the matrices above; the entity only carries the head, and
                     * previous values match current ones so nothing is interpolated between frames. */
                    agentEntity.setYaw(0F);
                    agentEntity.setPrevYaw(0F);
                    agentEntity.setBodyYaw(0F);
                    agentEntity.setPrevBodyYaw(0F);
                    agentEntity.setPrevPrevBodyYaw(0F);
                    agentEntity.setHeadYaw(look.headYaw);
                    agentEntity.setPrevHeadYaw(look.headYaw);
                    agentEntity.setPitch(look.pitch);
                    agentEntity.setPrevPitch(look.pitch);

                    context.entity = agentEntity;
                }

                FormUtilsClient.render(partForm, context);
                context.entity = parentEntity;
            }

            if (context.world != null)
            {
                context.world.pop();
            }
            stack.pop();
        }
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
