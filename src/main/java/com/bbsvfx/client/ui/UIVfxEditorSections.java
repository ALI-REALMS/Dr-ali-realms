package com.bbsvfx.client.ui;

import com.bbsvfx.vfx.loader.VfxAssetManager;
import com.bbsvfx.vfx.model.VfxEffectDef;
import com.bbsvfx.vfx.model.VfxEmitterDef;
import com.bbsvfx.vfx.model.VfxMaterialDef;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UIScrollView;
import mchorse.bbs_mod.ui.framework.elements.UISection;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.ui.utils.icons.Icons;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Builds the 4 modular, collapsible Shuriken + Shader inspector tabs inside {@link UIVfxEditorPanel}:
 * <b>Groups &amp; Easy Edit</b>, <b>Motion</b>, <b>Particles</b>, and <b>Shaders</b>.
 */
public final class UIVfxEditorSections
{
    private static final Map<String, Boolean> SECTION_FOLDS = new HashMap<>();

    private UIVfxEditorSections()
    {}

    private static UISection section(String key, String title, boolean defaultExpanded)
    {
        UISection sec = new UISection(IKey.constant(title)).remember(SECTION_FOLDS, key, defaultExpanded);
        sec.marginTop(4);
        return sec;
    }

    private static void finishView(UIScrollView view, double savedScroll)
    {
        view.resize();
        view.resize();
        view.scroll.setScroll(savedScroll);
    }

    public static void buildEmittersTab(
        UIScrollView view,
        VfxEffectDef effect,
        int selectedIdx,
        UIVfxEditorPanel host
    )
    {
        double savedScroll = view.scroll.getScroll();
        view.removeAll();
        if (effect == null || effect.emitters.isEmpty())
        {
            return;
        }
        int safeIdx = Math.max(0, Math.min(selectedIdx, effect.emitters.size() - 1));
        VfxEmitterDef em = effect.emitters.get(safeIdx);
        Runnable dirty = host::onModelEdited;
        Runnable rebuild = host::rebuildAllTabs;

        /* 1. Element Groups List (every group can be picked in 3D or here) */
        UISection listSec = section("vfx.emitters", "Element Groups (" + effect.emitters.size() + ")", true);
        for (int i = 0; i < effect.emitters.size(); i++)
        {
            final int idx = i;
            VfxEmitterDef cand = effect.emitters.get(i);
            boolean active = idx == safeIdx;
            int liveCount = host.getLiveParticleCount(idx);
            String tag = (active ? "> " : "  ") + "E" + (i + 1) + ": " + cand.name + " (" + liveCount + ")";

            UIButton pick = new UIButton(IKey.constant(tag), (b) -> host.selectEmitter(idx));
            pick.h(18);
            if (active) pick.color(0xFF284878);

            UIButton enBtn = new UIButton(IKey.constant(cand.enabled ? "ON" : "OFF"), (b) ->
            {
                cand.enabled = !cand.enabled;
                b.label = IKey.constant(cand.enabled ? "ON" : "OFF");
                b.color(cand.enabled ? 0 : 0xFF552222);
                dirty.run();
            });
            enBtn.w(32).h(18);
            if (!cand.enabled) enBtn.color(0xFF552222);

            listSec.fields.add(UI.row(3, 0, 18, pick, enBtn));
        }

        UIButton addEm = new UIButton(IKey.constant("+ Add Group"), (b) -> host.addEmitter());
        UIButton dupEm = new UIButton(IKey.constant("Copy"), (b) -> host.duplicateSelectedEmitter());
        UIButton delEm = new UIButton(IKey.constant("- Del"), (b) -> host.deleteSelectedEmitter());
        addEm.h(18);
        dupEm.h(18);
        delEm.h(18);
        listSec.fields.add(UI.row(4, 0, 18, addEm, dupEm, delEm).marginTop(4));
        view.add(listSec);

        /* 2. Easy Quick Controls for Selected Group */
        UISection quickSec = section("vfx.quick", "Quick Edit Group - " + em.name, true);
        quickSec.fields.add(VfxEditorWidgets.vec3Row("Group Position", em.localPos, -50D, 50D, 0.05D, dirty));
        quickSec.fields.add(VfxEditorWidgets.vec3Row("Group Scale", em.localScale, 0.01D, 50D, 0.05D, dirty));
        quickSec.fields.add(VfxEditorWidgets.enumPicker("Render Mode", em.renderMode, VfxEmitterDef.RenderMode.values(), (v) -> { em.renderMode = v; dirty.run(); rebuild.run(); }));
        quickSec.fields.add(VfxEditorWidgets.enumPicker("Blend Mode", em.material.blendMode, VfxMaterialDef.BlendMode.values(), (v) ->
        {
            em.material.blendMode = v;
            em.material.explicitBlend = true;
            dirty.run();
        }));
        quickSec.fields.add(VfxEditorWidgets.gradientEditor("Group Color", em.startColor, dirty, rebuild));
        quickSec.fields.add(VfxEditorWidgets.trackpadRow("HDR Brightness", em.material.hdrBrightness, 0D, 10D, 0.05D, (v) -> { em.material.hdrBrightness = v; dirty.run(); }));
        quickSec.fields.add(VfxEditorWidgets.trackpadRow("Bloom Glow", em.material.emissionStrength, 0D, 15D, 0.05D, (v) -> { em.material.emissionStrength = v; dirty.run(); }));
        quickSec.fields.add(VfxEditorWidgets.curveEditor("Start Size", em.startSize, 0.001D, 50D, 0.05D, dirty, rebuild));
        quickSec.fields.add(VfxEditorWidgets.curveEditor("Start Speed", em.startSpeed, -100D, 100D, 0.1D, dirty, rebuild));
        quickSec.fields.add(VfxEditorWidgets.curveEditor("Start Lifetime", em.startLifetime, 0.05D, 60D, 0.05D, dirty, rebuild));
        quickSec.fields.add(VfxEditorWidgets.curveEditor("Rate Over Time", em.rateOverTime, 0D, 1000D, 1D, dirty, rebuild));

        UITextbox qTexBox = VfxEditorWidgets.textbox(em.material.textureSource, (txt) -> { em.material.textureSource = txt; dirty.run(); });
        UIButton qPickTex = new UIButton(IKey.constant("Pick"), (b) -> openTextureMenu(b, (pickedTex) ->
        {
            em.material.textureSource = pickedTex;
            qTexBox.setText(pickedTex);
            dirty.run();
        }));
        qPickTex.w(42).h(18);
        quickSec.fields.add(UI.row(3, 0, 18, UI.label(IKey.constant("Texture"), 16).labelAnchor(0, 0.5F), qTexBox, qPickTex));
        view.add(quickSec);

        /* 3. Effect Metadata & Main Module Card */
        UISection mainSec = section("vfx.main", "Main Module & Transform", false);
        UITextbox fxNameBox = VfxEditorWidgets.textbox(effect.meta.displayName(), (txt) ->
        {
            if (txt != null && !txt.isBlank()) host.renameCurrentEffect(txt, null);
        });
        mainSec.fields.add(UI.row(4, 0, 18, UI.label(IKey.constant("Effect Name"), 16).labelAnchor(0, 0.5F), fxNameBox));

        UITextbox emNameBox = VfxEditorWidgets.textbox(em.name, (txt) -> { em.name = txt; host.refreshTitlesOnly(); });
        mainSec.fields.add(UI.row(4, 0, 18, UI.label(IKey.constant("Emitter Name"), 16).labelAnchor(0, 0.5F), emNameBox));
        mainSec.fields.add(VfxEditorWidgets.toggle("Enabled", em.enabled, (v) -> { em.enabled = v; dirty.run(); }));
        mainSec.fields.add(VfxEditorWidgets.toggle("Looping", em.looping, (v) -> { em.looping = v; dirty.run(); }));
        mainSec.fields.add(VfxEditorWidgets.toggle("Prewarm", em.prewarm, (v) -> { em.prewarm = v; dirty.run(); }));
        mainSec.fields.add(VfxEditorWidgets.toggle("Local Space", em.localSpace, (v) -> { em.localSpace = v; dirty.run(); }));
        mainSec.fields.add(VfxEditorWidgets.enumPicker("Scaling Mode", em.scalingMode, VfxEmitterDef.ScalingMode.values(), (v) -> { em.scalingMode = v; dirty.run(); }));
        mainSec.fields.add(VfxEditorWidgets.trackpadRow("Duration (s)", em.duration, 0.05D, 120D, 0.05D, (v) -> { em.duration = v; dirty.run(); }));
        mainSec.fields.add(VfxEditorWidgets.trackpadRow("Sim Speed", em.simulationSpeed, 0D, 10D, 0.05D, (v) -> { em.simulationSpeed = v; dirty.run(); }));
        mainSec.fields.add(VfxEditorWidgets.curveEditor("Start Delay", em.startDelay, 0D, 30D, 0.05D, dirty, rebuild));
        mainSec.fields.add(UI.row(4, 0, 18, UI.label(IKey.constant("Max Particles"), 16).labelAnchor(0, 0.5F),
            VfxEditorWidgets.intTrackpad(em.maxParticles, 1, 4000, (v) -> { em.maxParticles = v; dirty.run(); })));
        mainSec.fields.add(VfxEditorWidgets.vec3Row("Local Position", em.localPos, -50D, 50D, 0.05D, dirty));
        mainSec.fields.add(VfxEditorWidgets.vec3Row("Local Scale", em.localScale, 0.01D, 50D, 0.05D, dirty));
        view.add(mainSec);

        /* 4. Emission & Bursts Card */
        UISection emSec = section("vfx.emission", "Emission & Bursts (" + em.bursts.size() + ")", true);
        emSec.fields.add(VfxEditorWidgets.toggle("Emission Enabled", em.emissionEnabled, (v) -> { em.emissionEnabled = v; dirty.run(); }));
        emSec.fields.add(VfxEditorWidgets.curveEditor("Rate Over Distance", em.rateOverDistance, 0D, 500D, 0.5D, dirty, rebuild));

        for (int bi = 0; bi < em.bursts.size(); bi++)
        {
            final int burstIdx = bi;
            VfxEmitterDef.Burst burst = em.bursts.get(bi);
            UIElement bRow = UI.row(3, 0, 18,
                VfxEditorWidgets.trackpad(burst.time, 0D, 60D, 0.05D, (v) -> { burst.time = v; dirty.run(); }).tooltip(IKey.constant("Time (s)")),
                VfxEditorWidgets.trackpad(burst.count.scalar, 0D, 1000D, 1D, (v) -> { burst.count.scalar = v; burst.count.minScalar = v; dirty.run(); }).tooltip(IKey.constant("Count")),
                VfxEditorWidgets.intTrackpad(burst.cycleCount, 0, 999, (v) -> { burst.cycleCount = v; dirty.run(); }).tooltip(IKey.constant("Cycles (0=inf)")),
                VfxEditorWidgets.trackpad(burst.repeatInterval, 0.01D, 30D, 0.05D, (v) -> { burst.repeatInterval = Math.max(0.01F, v); dirty.run(); }).tooltip(IKey.constant("Interval (s)"))
            );
            UIButton rem = new UIButton(IKey.constant("x"), (b) ->
            {
                if (burstIdx >= 0 && burstIdx < em.bursts.size())
                {
                    em.bursts.remove(burstIdx);
                    dirty.run();
                    rebuild.run();
                }
            });
            rem.w(18).h(18);
            emSec.fields.add(UI.row(3, 0, 18, bRow, rem));
        }
        UIButton addBurst = new UIButton(IKey.constant("+ Add Burst"), (b) ->
        {
            VfxEmitterDef.Burst nb = new VfxEmitterDef.Burst();
            nb.count.scalar = 15F;
            nb.count.minScalar = 15F;
            em.bursts.add(nb);
            dirty.run();
            rebuild.run();
        });
        addBurst.h(18);
        emSec.fields.add(addBurst);
        view.add(emSec);

        finishView(view, savedScroll);
    }

    public static void buildMotionTab(
        UIScrollView view,
        VfxEmitterDef em,
        UIVfxEditorPanel host
    )
    {
        double savedScroll = view.scroll.getScroll();
        view.removeAll();
        if (em == null) return;
        Runnable dirty = host::onModelEdited;
        Runnable rebuild = host::rebuildAllTabs;

        UISection shapeSec = section("vfx.motion.shape", "Spawn Shape", true);
        shapeSec.fields.add(VfxEditorWidgets.toggle("Shape Enabled", em.shapeEnabled, (v) -> { em.shapeEnabled = v; dirty.run(); }));
        shapeSec.fields.add(VfxEditorWidgets.enumPicker("Shape Type", em.shapeType, VfxEmitterDef.ShapeType.values(), (v) -> { em.shapeType = v; dirty.run(); rebuild.run(); }));
        shapeSec.fields.add(VfxEditorWidgets.trackpadRow("Radius", em.shapeRadius, 0D, 50D, 0.05D, (v) -> { em.shapeRadius = v; dirty.run(); }));
        shapeSec.fields.add(VfxEditorWidgets.trackpadRow("Radius Thickness", em.shapeRadiusThickness, 0D, 1D, 0.02D, (v) -> { em.shapeRadiusThickness = v; dirty.run(); }));
        shapeSec.fields.add(VfxEditorWidgets.trackpadRow("Angle (deg)", em.shapeAngleDeg, 0D, 90D, 0.5D, (v) -> { em.shapeAngleDeg = v; dirty.run(); }));
        shapeSec.fields.add(VfxEditorWidgets.trackpadRow("Length", em.shapeLength, 0D, 50D, 0.05D, (v) -> { em.shapeLength = v; dirty.run(); }));
        shapeSec.fields.add(VfxEditorWidgets.trackpadRow("Arc (deg)", em.shapeArcDeg, 0D, 360D, 1D, (v) -> { em.shapeArcDeg = v; dirty.run(); }));
        shapeSec.fields.add(VfxEditorWidgets.trackpadRow("Donut Radius", em.donutRadius, 0D, 10D, 0.02D, (v) -> { em.donutRadius = v; dirty.run(); }));
        shapeSec.fields.add(VfxEditorWidgets.toggle("Align To Direction", em.alignToDirection, (v) -> { em.alignToDirection = v; dirty.run(); }));
        shapeSec.fields.add(VfxEditorWidgets.trackpadRow("Random Dir", em.randomDirectionAmount, 0D, 1D, 0.02D, (v) -> { em.randomDirectionAmount = v; dirty.run(); }));
        shapeSec.fields.add(VfxEditorWidgets.trackpadRow("Spherical Dir", em.sphericalDirectionAmount, 0D, 1D, 0.02D, (v) -> { em.sphericalDirectionAmount = v; dirty.run(); }));
        shapeSec.fields.add(VfxEditorWidgets.vec3Row("Shape Position", em.shapePos, -50D, 50D, 0.05D, dirty));
        shapeSec.fields.add(VfxEditorWidgets.vec3Row("Shape Rotation", em.shapeRotDeg, -360D, 360D, 1D, dirty));
        shapeSec.fields.add(VfxEditorWidgets.vec3Row("Shape Scale", em.shapeScale, 0.01D, 50D, 0.05D, dirty));
        view.add(shapeSec);

        UISection velSec = section("vfx.motion.vel", "Velocity & Gravity", true);
        velSec.fields.add(VfxEditorWidgets.curveEditor("Start Speed", em.startSpeed, -100D, 100D, 0.1D, dirty, rebuild));
        velSec.fields.add(VfxEditorWidgets.curveEditor("Gravity Modifier", em.gravityModifier, -10D, 10D, 0.05D, dirty, rebuild));
        velSec.fields.add(VfxEditorWidgets.toggle("Velocity Over Lifetime", em.velocityOverLifetimeEnabled, (v) -> { em.velocityOverLifetimeEnabled = v; dirty.run(); }));
        velSec.fields.add(VfxEditorWidgets.toggle("In World Space", em.velocityInWorldSpace, (v) -> { em.velocityInWorldSpace = v; dirty.run(); }));
        velSec.fields.add(VfxEditorWidgets.curveEditor("Linear X", em.velX, -100D, 100D, 0.1D, dirty, rebuild));
        velSec.fields.add(VfxEditorWidgets.curveEditor("Linear Y", em.velY, -100D, 100D, 0.1D, dirty, rebuild));
        velSec.fields.add(VfxEditorWidgets.curveEditor("Linear Z", em.velZ, -100D, 100D, 0.1D, dirty, rebuild));
        velSec.fields.add(VfxEditorWidgets.curveEditor("Orbital Y", em.orbitalY, -100D, 100D, 0.1D, dirty, rebuild));
        velSec.fields.add(VfxEditorWidgets.curveEditor("Radial", em.radialVel, -100D, 100D, 0.1D, dirty, rebuild));
        velSec.fields.add(VfxEditorWidgets.curveEditor("Speed Modifier", em.velocitySpeedModifier, 0D, 10D, 0.05D, dirty, rebuild));
        view.add(velSec);

        UISection forceSec = section("vfx.motion.force", "Force, Speed Limit & External Forces", false);
        forceSec.fields.add(VfxEditorWidgets.toggle("Force Enabled", em.forceOverLifetimeEnabled, (v) -> { em.forceOverLifetimeEnabled = v; dirty.run(); }));
        forceSec.fields.add(VfxEditorWidgets.curveEditor("Force Y", em.forceY, -100D, 100D, 0.1D, dirty, rebuild));
        forceSec.fields.add(VfxEditorWidgets.toggle("Limit Velocity", em.clampVelocityEnabled, (v) -> { em.clampVelocityEnabled = v; dirty.run(); }));
        forceSec.fields.add(VfxEditorWidgets.curveEditor("Speed Limit", em.clampLimit, 0D, 200D, 0.1D, dirty, rebuild));
        forceSec.fields.add(VfxEditorWidgets.curveEditor("Drag", em.clampDrag, 0D, 50D, 0.05D, dirty, rebuild));
        forceSec.fields.add(VfxEditorWidgets.trackpadRow("Dampen", em.clampDampen, 0D, 1D, 0.02D, (v) -> { em.clampDampen = v; dirty.run(); }));
        forceSec.fields.add(VfxEditorWidgets.toggle("Inherit Velocity", em.inheritVelocityEnabled, (v) -> { em.inheritVelocityEnabled = v; dirty.run(); rebuild.run(); }));
        if (em.inheritVelocityEnabled)
        {
            forceSec.fields.add(VfxEditorWidgets.enumPicker("Inherit Mode", em.inheritVelocityMode, VfxEmitterDef.InheritVelocityMode.values(), (v) -> { em.inheritVelocityMode = v; dirty.run(); }));
            forceSec.fields.add(VfxEditorWidgets.curveEditor("Inherit Mult", em.inheritVelocityCurve, -5D, 5D, 0.05D, dirty, rebuild));
        }
        forceSec.fields.add(VfxEditorWidgets.toggle("External Forces", em.externalForcesEnabled, (v) -> { em.externalForcesEnabled = v; dirty.run(); rebuild.run(); }));
        if (em.externalForcesEnabled)
        {
            forceSec.fields.add(VfxEditorWidgets.trackpadRow("Ext Mult", em.externalForcesMultiplier, 0D, 10D, 0.05D, (v) -> { em.externalForcesMultiplier = v; dirty.run(); }));
        }
        forceSec.fields.add(VfxEditorWidgets.toggle("Emit Force Field", em.forceFieldEnabled, (v) -> { em.forceFieldEnabled = v; dirty.run(); rebuild.run(); }));
        if (em.forceFieldEnabled)
        {
            forceSec.fields.add(VfxEditorWidgets.vec3Row("Field Direction", em.forceFieldDirection, -50D, 50D, 0.1D, dirty));
            forceSec.fields.add(VfxEditorWidgets.trackpadRow("Field Radial", em.forceFieldRadial, -50D, 50D, 0.1D, (v) -> { em.forceFieldRadial = v; dirty.run(); }));
            forceSec.fields.add(VfxEditorWidgets.trackpadRow("Field Vortex", em.forceFieldVortex, -50D, 50D, 0.1D, (v) -> { em.forceFieldVortex = v; dirty.run(); }));
            forceSec.fields.add(VfxEditorWidgets.trackpadRow("Field Drag", em.forceFieldDrag, 0D, 20D, 0.05D, (v) -> { em.forceFieldDrag = v; dirty.run(); }));
            forceSec.fields.add(VfxEditorWidgets.trackpadRow("Field Range", em.forceFieldRange, 0.1D, 64D, 0.25D, (v) -> { em.forceFieldRange = v; dirty.run(); }));
        }
        view.add(forceSec);

        UISection noiseSec = section("vfx.motion.noise", "Noise Turbulence", false);
        noiseSec.fields.add(VfxEditorWidgets.toggle("Noise Enabled", em.noiseEnabled, (v) -> { em.noiseEnabled = v; dirty.run(); }));
        noiseSec.fields.add(VfxEditorWidgets.curveEditor("Strength", em.noiseStrength, 0D, 50D, 0.05D, dirty, rebuild));
        noiseSec.fields.add(VfxEditorWidgets.trackpadRow("Frequency", em.noiseFrequency, 0.05D, 20D, 0.05D, (v) -> { em.noiseFrequency = v; dirty.run(); }));
        noiseSec.fields.add(VfxEditorWidgets.curveEditor("Scroll Speed", em.noiseScrollSpeed, -20D, 20D, 0.05D, dirty, rebuild));
        noiseSec.fields.add(UI.row(4, 0, 18, UI.label(IKey.constant("Octaves"), 16).labelAnchor(0, 0.5F),
            VfxEditorWidgets.intTrackpad(em.noiseOctaves, 1, 4, (v) -> { em.noiseOctaves = v; dirty.run(); })));
        noiseSec.fields.add(VfxEditorWidgets.toggle("Damping", em.noiseDamping, (v) -> { em.noiseDamping = v; dirty.run(); }));
        view.add(noiseSec);

        UISection colSec = section("vfx.motion.collision", "World Collision", false);
        colSec.fields.add(VfxEditorWidgets.toggle("Collision Enabled", em.collisionEnabled, (v) -> { em.collisionEnabled = v; dirty.run(); }));
        colSec.fields.add(VfxEditorWidgets.curveEditor("Bounce", em.collisionBounce, 0D, 2D, 0.02D, dirty, rebuild));
        colSec.fields.add(VfxEditorWidgets.curveEditor("Dampen", em.collisionDampen, 0D, 1D, 0.02D, dirty, rebuild));
        colSec.fields.add(VfxEditorWidgets.curveEditor("Lifetime Loss", em.collisionLifetimeLoss, 0D, 1D, 0.02D, dirty, rebuild));
        colSec.fields.add(VfxEditorWidgets.trackpadRow("Radius Scale", em.collisionRadiusScale, 0D, 10D, 0.05D, (v) -> { em.collisionRadiusScale = v; dirty.run(); }));
        view.add(colSec);

        finishView(view, savedScroll);
    }

    public static void buildParticlesTab(
        UIScrollView view,
        VfxEmitterDef em,
        UIVfxEditorPanel host
    )
    {
        double savedScroll = view.scroll.getScroll();
        view.removeAll();
        if (em == null) return;
        Runnable dirty = host::onModelEdited;
        Runnable rebuild = host::rebuildAllTabs;

        UISection startSec = section("vfx.parts.start", "Lifetime, Size & Color", true);
        startSec.fields.add(VfxEditorWidgets.curveEditor("Start Lifetime", em.startLifetime, 0.05D, 60D, 0.05D, dirty, rebuild));
        startSec.fields.add(VfxEditorWidgets.toggle("3D Start Size", em.startSize3D, (v) -> { em.startSize3D = v; dirty.run(); rebuild.run(); }));
        startSec.fields.add(VfxEditorWidgets.curveEditor("Start Size" + (em.startSize3D ? " X" : ""), em.startSize, 0.001D, 50D, 0.05D, dirty, rebuild));
        if (em.startSize3D)
        {
            startSec.fields.add(VfxEditorWidgets.curveEditor("Start Size Y", em.startSizeY, 0.001D, 50D, 0.05D, dirty, rebuild));
            startSec.fields.add(VfxEditorWidgets.curveEditor("Start Size Z", em.startSizeZ, 0.001D, 50D, 0.05D, dirty, rebuild));
        }
        startSec.fields.add(VfxEditorWidgets.gradientEditor("Start Color", em.startColor, dirty, rebuild));
        view.add(startSec);

        UISection overLifeSec = section("vfx.parts.overlife", "Color & Size Over Lifetime", true);
        overLifeSec.fields.add(VfxEditorWidgets.toggle("Color Over Lifetime", em.colorOverLifetimeEnabled, (v) -> { em.colorOverLifetimeEnabled = v; dirty.run(); rebuild.run(); }));
        if (em.colorOverLifetimeEnabled)
        {
            overLifeSec.fields.add(VfxEditorWidgets.gradientEditor("Color Gradient", em.colorOverLifetime, dirty, rebuild));
        }
        overLifeSec.fields.add(VfxEditorWidgets.toggle("Color By Speed", em.colorBySpeedEnabled, (v) -> { em.colorBySpeedEnabled = v; dirty.run(); rebuild.run(); }));
        if (em.colorBySpeedEnabled)
        {
            overLifeSec.fields.add(VfxEditorWidgets.trackpadRow("Speed Color Min", em.colorBySpeedRangeMin, 0D, 100D, 0.1D, (v) -> { em.colorBySpeedRangeMin = v; dirty.run(); }));
            overLifeSec.fields.add(VfxEditorWidgets.trackpadRow("Speed Color Max", em.colorBySpeedRangeMax, 0.01D, 200D, 0.1D, (v) -> { em.colorBySpeedRangeMax = v; dirty.run(); }));
            overLifeSec.fields.add(VfxEditorWidgets.gradientEditor("Speed Gradient", em.colorBySpeedGradient, dirty, rebuild));
        }
        overLifeSec.fields.add(VfxEditorWidgets.toggle("Lifetime By Speed", em.lifetimeByEmitterSpeedEnabled, (v) -> { em.lifetimeByEmitterSpeedEnabled = v; dirty.run(); rebuild.run(); }));
        if (em.lifetimeByEmitterSpeedEnabled)
        {
            overLifeSec.fields.add(VfxEditorWidgets.trackpadRow("Emitter Spd Min", em.lifetimeByEmitterSpeedMin, 0D, 100D, 0.1D, (v) -> { em.lifetimeByEmitterSpeedMin = v; dirty.run(); }));
            overLifeSec.fields.add(VfxEditorWidgets.trackpadRow("Emitter Spd Max", em.lifetimeByEmitterSpeedMax, 0.01D, 200D, 0.1D, (v) -> { em.lifetimeByEmitterSpeedMax = v; dirty.run(); }));
            overLifeSec.fields.add(VfxEditorWidgets.curveEditor("Life Mult Curve", em.lifetimeByEmitterSpeedCurve, 0.05D, 10D, 0.05D, dirty, rebuild));
        }
        overLifeSec.fields.add(VfxEditorWidgets.toggle("Size Over Lifetime", em.sizeOverLifetimeEnabled, (v) -> { em.sizeOverLifetimeEnabled = v; dirty.run(); rebuild.run(); }));
        if (em.sizeOverLifetimeEnabled)
        {
            overLifeSec.fields.add(VfxEditorWidgets.toggle("3D Size Curve", em.sizeOverLifetime3D, (v) -> { em.sizeOverLifetime3D = v; dirty.run(); rebuild.run(); }));
            overLifeSec.fields.add(VfxEditorWidgets.curveEditor("Size Curve" + (em.sizeOverLifetime3D ? " X" : ""), em.sizeOverLifetime, 0D, 20D, 0.05D, dirty, rebuild));
            if (em.sizeOverLifetime3D)
            {
                overLifeSec.fields.add(VfxEditorWidgets.curveEditor("Size Curve Y", em.sizeOverLifetimeY, 0D, 20D, 0.05D, dirty, rebuild));
                overLifeSec.fields.add(VfxEditorWidgets.curveEditor("Size Curve Z", em.sizeOverLifetimeZ, 0D, 20D, 0.05D, dirty, rebuild));
            }
        }
        view.add(overLifeSec);

        UISection rotSec = section("vfx.parts.rot", "Rotation (radians)", false);
        rotSec.fields.add(VfxEditorWidgets.toggle("3D Start Rotation", em.startRotation3D, (v) -> { em.startRotation3D = v; dirty.run(); rebuild.run(); }));
        rotSec.fields.add(VfxEditorWidgets.curveEditor("Start Rot Z", em.startRotationZ, -12.56D, 12.56D, 0.05D, dirty, rebuild));
        if (em.startRotation3D)
        {
            rotSec.fields.add(VfxEditorWidgets.curveEditor("Start Rot X", em.startRotationX, -12.56D, 12.56D, 0.05D, dirty, rebuild));
            rotSec.fields.add(VfxEditorWidgets.curveEditor("Start Rot Y", em.startRotationY, -12.56D, 12.56D, 0.05D, dirty, rebuild));
        }
        rotSec.fields.add(VfxEditorWidgets.toggle("Rot Over Lifetime", em.rotationOverLifetimeEnabled, (v) -> { em.rotationOverLifetimeEnabled = v; dirty.run(); rebuild.run(); }));
        if (em.rotationOverLifetimeEnabled)
        {
            rotSec.fields.add(VfxEditorWidgets.curveEditor("Angular Vel Z", em.rotationOverLifetimeZ, -50D, 50D, 0.1D, dirty, rebuild));
        }
        rotSec.fields.add(VfxEditorWidgets.trackpadRow("Flip Rotation Prob", em.flipRotation, 0D, 1D, 0.05D, (v) -> { em.flipRotation = v; dirty.run(); }));
        view.add(rotSec);

        UISection flipSec = section("vfx.parts.uv", "Texture Sheet Animation", false);
        flipSec.fields.add(VfxEditorWidgets.toggle("Flipbook Enabled", em.uvAnimEnabled, (v) -> { em.uvAnimEnabled = v; dirty.run(); rebuild.run(); }));
        if (em.uvAnimEnabled)
        {
            flipSec.fields.add(UI.row(4, 0, 18,
                UI.label(IKey.constant("Tiles X/Y"), 16).labelAnchor(0, 0.5F),
                VfxEditorWidgets.intTrackpad(em.tilesX, 1, 64, (v) -> { em.tilesX = v; dirty.run(); }),
                VfxEditorWidgets.intTrackpad(em.tilesY, 1, 64, (v) -> { em.tilesY = v; dirty.run(); })
            ));
            flipSec.fields.add(UI.row(4, 0, 18,
                UI.label(IKey.constant("Cycles"), 16).labelAnchor(0, 0.5F),
                VfxEditorWidgets.intTrackpad(em.uvCycles, 1, 100, (v) -> { em.uvCycles = v; dirty.run(); })
            ));
            flipSec.fields.add(VfxEditorWidgets.trackpadRow("FPS", em.uvFps, 0D, 120D, 1D, (v) -> { em.uvFps = v; dirty.run(); }));
            flipSec.fields.add(VfxEditorWidgets.toggle("Flip U", em.uvFlipU, (v) -> { em.uvFlipU = v; dirty.run(); }));
            flipSec.fields.add(VfxEditorWidgets.toggle("Flip V", em.uvFlipV, (v) -> { em.uvFlipV = v; dirty.run(); }));
        }
        view.add(flipSec);

        UISection trailSec = section("vfx.parts.trails", "Trails & CustomData Dissolve", false);
        trailSec.fields.add(VfxEditorWidgets.toggle("Trails Enabled", em.trailEnabled, (v) -> { em.trailEnabled = v; dirty.run(); rebuild.run(); }));
        if (em.trailEnabled)
        {
            trailSec.fields.add(VfxEditorWidgets.enumPicker("Trail Mode", em.trailMode, VfxEmitterDef.TrailMode.values(), (v) -> { em.trailMode = v; dirty.run(); rebuild.run(); }));
            if (em.trailMode == VfxEmitterDef.TrailMode.RIBBON)
            {
                trailSec.fields.add(UI.row(4, 0, 18, UI.label(IKey.constant("Ribbon Count"), 16).labelAnchor(0, 0.5F),
                    VfxEditorWidgets.intTrackpad(em.trailRibbonCount, 1, 32, (v) -> { em.trailRibbonCount = v; dirty.run(); })));
            }
            trailSec.fields.add(VfxEditorWidgets.trackpadRow("Trail Ratio", em.trailRatio, 0D, 1D, 0.05D, (v) -> { em.trailRatio = v; dirty.run(); }));
            trailSec.fields.add(VfxEditorWidgets.toggle("Inherit Particle Color", em.trailInheritParticleColor, (v) -> { em.trailInheritParticleColor = v; dirty.run(); }));
            trailSec.fields.add(VfxEditorWidgets.curveEditor("Trail Lifetime", em.trailLifetime, 0.02D, 10D, 0.02D, dirty, rebuild));
            trailSec.fields.add(VfxEditorWidgets.curveEditor("Trail Width", em.trailWidthOverTrail, 0D, 10D, 0.02D, dirty, rebuild));
            trailSec.fields.add(VfxEditorWidgets.trackpadRow("Min Vertex Dist", em.trailMinVertexDistance, 0.01D, 5D, 0.01D, (v) -> { em.trailMinVertexDistance = v; dirty.run(); }));
            trailSec.fields.add(VfxEditorWidgets.gradientEditor("Trail Color", em.trailColorOverLifetime, dirty, rebuild));
            trailSec.fields.add(VfxEditorWidgets.gradientEditor("Color Over Trail", em.trailColorOverTrail, dirty, rebuild));
        }
        trailSec.fields.add(VfxEditorWidgets.toggle("CustomData Erosion", em.customDataEnabled, (v) ->
        {
            em.customDataEnabled = v;
            if (v) em.customDataMode0 = 1;
            dirty.run();
            rebuild.run();
        }));
        if (em.customDataEnabled)
        {
            trailSec.fields.add(VfxEditorWidgets.curveEditor("Custom1.x Dissolve", em.customDataX, 0D, 2D, 0.02D, dirty, rebuild));
        }
        view.add(trailSec);

        finishView(view, savedScroll);
    }

    public static void buildShadersTab(
        UIScrollView view,
        VfxEmitterDef em,
        UIVfxEditorPanel host
    )
    {
        double savedScroll = view.scroll.getScroll();
        view.removeAll();
        if (em == null) return;
        Runnable dirty = host::onModelEdited;
        Runnable rebuild = host::rebuildAllTabs;
        VfxMaterialDef mat = em.material;

        UISection rendSec = section("vfx.shaders.rend", "Renderer Mode & 3D Mesh", true);
        rendSec.fields.add(VfxEditorWidgets.enumPicker("Render Mode", em.renderMode, VfxEmitterDef.RenderMode.values(), (v) -> { em.renderMode = v; dirty.run(); rebuild.run(); }));
        rendSec.fields.add(VfxEditorWidgets.enumPicker("Alignment", em.renderAlignment, VfxEmitterDef.RenderAlignment.values(), (v) -> { em.renderAlignment = v; dirty.run(); }));
        if (em.renderMode == VfxEmitterDef.RenderMode.STRETCHED_BILLBOARD)
        {
            rendSec.fields.add(VfxEditorWidgets.trackpadRow("Length Scale", em.lengthScale, -20D, 50D, 0.05D, (v) -> { em.lengthScale = v; dirty.run(); }));
            rendSec.fields.add(VfxEditorWidgets.trackpadRow("Velocity Scale", em.velocityScale, -20D, 50D, 0.05D, (v) -> { em.velocityScale = v; dirty.run(); }));
        }
        if (em.renderMode == VfxEmitterDef.RenderMode.MESH)
        {
            UITextbox meshBox = VfxEditorWidgets.textbox(em.meshName, (txt) -> { em.meshName = txt; dirty.run(); });
            UIButton pickMesh = new UIButton(IKey.constant("Pick"), (b) ->
            {
                UIContext ctx = b.getContext();
                if (ctx == null) return;
                ctx.replaceContextMenu((menu) ->
                {
                    for (String builtin : List.of("quad", "sphere", "cube", "cylinder", "plane", "ring", "capsule"))
                    {
                        menu.action(Icons.POSE, IKey.constant("Built-in: " + builtin), () ->
                        {
                            em.meshName = builtin;
                            meshBox.setText(builtin);
                            dirty.run();
                        });
                    }
                    for (String meshPath : VfxAssetManager.getDiscoveredMeshes())
                    {
                        String shortName = Path.of(meshPath).getFileName().toString();
                        menu.action(Icons.BLOCK, IKey.constant(shortName), () ->
                        {
                            em.meshName = meshPath;
                            meshBox.setText(meshPath);
                            dirty.run();
                        });
                    }
                });
            });
            pickMesh.w(42).h(18);
            rendSec.fields.add(UI.row(3, 0, 18, UI.label(IKey.constant("Mesh"), 16).labelAnchor(0, 0.5F), meshBox, pickMesh));
        }
        rendSec.fields.add(VfxEditorWidgets.trackpadRow("Min Size", em.minParticleSize, 0D, 10D, 0.02D, (v) -> { em.minParticleSize = v; dirty.run(); }));
        rendSec.fields.add(VfxEditorWidgets.trackpadRow("Max Size", em.maxParticleSize, 0.01D, 50D, 0.1D, (v) -> { em.maxParticleSize = v; dirty.run(); }));
        rendSec.fields.add(VfxEditorWidgets.enumPicker("Sort Mode", em.sortMode, VfxEmitterDef.SortMode.values(), (v) -> { em.sortMode = v; dirty.run(); }));
        rendSec.fields.add(VfxEditorWidgets.trackpadRow("Sorting Fudge", em.sortingFudge, -50D, 50D, 0.1D, (v) -> { em.sortingFudge = v; dirty.run(); }));
        rendSec.fields.add(UI.row(4, 0, 18, UI.label(IKey.constant("Sorting Order"), 16).labelAnchor(0, 0.5F),
            VfxEditorWidgets.intTrackpad(em.sortingOrder, -500, 500, (v) -> { em.sortingOrder = v; dirty.run(); })));
        rendSec.fields.add(VfxEditorWidgets.vec3Row("Pivot Offset", em.pivot, -10D, 10D, 0.02D, dirty));
        view.add(rendSec);

        UISection blendSec = section("vfx.shaders.blend", "Blend, Depth & Glow", true);
        blendSec.fields.add(VfxEditorWidgets.enumPicker("Blend Mode", mat.blendMode, VfxMaterialDef.BlendMode.values(), (v) ->
        {
            mat.blendMode = v;
            mat.explicitBlend = true;
            dirty.run();
        }));
        blendSec.fields.add(VfxEditorWidgets.toggle("Premultiplied Alpha", mat.premultipliedAlpha, (v) -> { mat.premultipliedAlpha = v; dirty.run(); }));
        blendSec.fields.add(VfxEditorWidgets.toggle("One-One Additive", mat.oneOneAdditive, (v) -> { mat.oneOneAdditive = v; dirty.run(); }));
        blendSec.fields.add(VfxEditorWidgets.toggle("Z-Write", mat.zWrite, (v) -> { mat.zWrite = v; dirty.run(); }));
        blendSec.fields.add(VfxEditorWidgets.toggle("Double Sided", mat.doubleSided, (v) -> { mat.doubleSided = v; dirty.run(); }));
        blendSec.fields.add(VfxEditorWidgets.trackpadRow("Alpha Cutoff", mat.alphaCutoff, 0D, 1D, 0.01D, (v) -> { mat.alphaCutoff = v; dirty.run(); }));
        blendSec.fields.add(UI.row(4, 0, 18, UI.label(IKey.constant("Shader Tint"), 16).labelAnchor(0, 0.5F),
            VfxEditorWidgets.colorButton(mat.tint, dirty)));
        blendSec.fields.add(VfxEditorWidgets.trackpadRow("HDR Brightness", mat.hdrBrightness, 0D, 10D, 0.05D, (v) -> { mat.hdrBrightness = v; dirty.run(); }));
        blendSec.fields.add(VfxEditorWidgets.trackpadRow("Bloom Emission", mat.emissionStrength, 0D, 15D, 0.05D, (v) -> { mat.emissionStrength = v; dirty.run(); }));
        blendSec.fields.add(VfxEditorWidgets.toggle("Soft Particles", mat.softParticlesEnabled, (v) -> { mat.softParticlesEnabled = v; dirty.run(); rebuild.run(); }));
        if (mat.softParticlesEnabled)
        {
            blendSec.fields.add(VfxEditorWidgets.trackpadRow("Soft Near Fade", mat.softParticlesNearFade, 0D, 10D, 0.05D, (v) -> { mat.softParticlesNearFade = v; dirty.run(); }));
            blendSec.fields.add(VfxEditorWidgets.trackpadRow("Soft Far Fade", mat.softParticlesFarFade, 0.05D, 25D, 0.05D, (v) -> { mat.softParticlesFarFade = v; dirty.run(); }));
        }
        blendSec.fields.add(VfxEditorWidgets.toggle("Camera Fading", mat.cameraFadingEnabled, (v) -> { mat.cameraFadingEnabled = v; dirty.run(); rebuild.run(); }));
        if (mat.cameraFadingEnabled)
        {
            blendSec.fields.add(VfxEditorWidgets.trackpadRow("Cam Near Fade", mat.cameraFadeNear, 0D, 10D, 0.05D, (v) -> { mat.cameraFadeNear = v; dirty.run(); }));
            blendSec.fields.add(VfxEditorWidgets.trackpadRow("Cam Far Fade", mat.cameraFadeFar, 0.1D, 200D, 0.25D, (v) -> { mat.cameraFadeFar = v; dirty.run(); }));
        }
        view.add(blendSec);

        UISection texSec = section("vfx.shaders.tex", "Textures, LUT & UV Flow", false);
        UITextbox texBox = VfxEditorWidgets.textbox(mat.textureSource, (txt) -> { mat.textureSource = txt; dirty.run(); });
        UIButton pickTex = new UIButton(IKey.constant("Pick"), (b) -> openTextureMenu(b, (picked) ->
        {
            mat.textureSource = picked;
            texBox.setText(picked);
            dirty.run();
        }));
        pickTex.w(42).h(18);
        texSec.fields.add(UI.row(3, 0, 18, texBox, pickTex));

        UITextbox lutBox = VfxEditorWidgets.textbox(mat.lutTextureSource, (txt) -> { mat.lutTextureSource = txt.isEmpty() ? null : txt; dirty.run(); });
        UIButton pickLut = new UIButton(IKey.constant("LUT"), (b) -> openTextureMenu(b, (picked) ->
        {
            mat.lutTextureSource = picked;
            lutBox.setText(picked);
            dirty.run();
        }));
        pickLut.w(42).h(18);
        texSec.fields.add(UI.row(3, 0, 18, lutBox, pickLut));
        texSec.fields.add(VfxEditorWidgets.toggle("Zap LUT Vertical", mat.zapLut, (v) -> { mat.zapLut = v; dirty.run(); }));
        texSec.fields.add(VfxEditorWidgets.trackpadRow("LUT Amplitude", mat.lutAmplitude, 0D, 10D, 0.05D, (v) -> { mat.lutAmplitude = v; dirty.run(); }));
        texSec.fields.add(VfxEditorWidgets.trackpadRow("LUT Offset", mat.lutOffset, -2D, 2D, 0.02D, (v) -> { mat.lutOffset = v; dirty.run(); }));
        texSec.fields.add(VfxEditorWidgets.vec2Row("UV Scale", mat.uvScaleX, mat.uvScaleY, -20D, 20D, 0.05D,
            (v) -> { mat.uvScaleX = v; dirty.run(); }, (v) -> { mat.uvScaleY = v; dirty.run(); }));
        texSec.fields.add(VfxEditorWidgets.vec2Row("UV Offset", mat.uvOffsetX, mat.uvOffsetY, -10D, 10D, 0.02D,
            (v) -> { mat.uvOffsetX = v; dirty.run(); }, (v) -> { mat.uvOffsetY = v; dirty.run(); }));
        texSec.fields.add(VfxEditorWidgets.vec2Row("UV Flow Speed", mat.uvFlowX, mat.uvFlowY, -20D, 20D, 0.05D,
            (v) -> { mat.uvFlowX = v; dirty.run(); }, (v) -> { mat.uvFlowY = v; dirty.run(); }));
        view.add(texSec);

        UISection erosionSec = section("vfx.shaders.erosion", "URP Erosion Dissolve", false);
        erosionSec.fields.add(VfxEditorWidgets.toggle("Erosion Enabled", mat.erosionEnabled, (v) -> { mat.erosionEnabled = v; dirty.run(); rebuild.run(); }));
        if (mat.erosionEnabled)
        {
            erosionSec.fields.add(VfxEditorWidgets.toggle("Zap Channel Mode", mat.zapErosion, (v) -> { mat.zapErosion = v; dirty.run(); }));
            erosionSec.fields.add(VfxEditorWidgets.trackpadRow("Erosion Smoothness", mat.erosionSmoothness, 0.001D, 2D, 0.01D, (v) -> { mat.erosionSmoothness = Math.max(0.001F, v); dirty.run(); }));
            erosionSec.fields.add(VfxEditorWidgets.trackpadRow("Texture Lerp", mat.textureLerp, 0D, 1D, 0.02D, (v) -> { mat.textureLerp = v; dirty.run(); }));
            erosionSec.fields.add(VfxEditorWidgets.trackpadRow("Texture Multiply", mat.textureMultiply, 0D, 1D, 0.02D, (v) -> { mat.textureMultiply = v; dirty.run(); }));
            erosionSec.fields.add(VfxEditorWidgets.trackpadRow("LUT Erosion", mat.lutErosion, 0D, 1D, 0.02D, (v) -> { mat.lutErosion = v; dirty.run(); }));
        }
        view.add(erosionSec);

        finishView(view, savedScroll);
    }

    private static void openTextureMenu(UIButton anchor, Consumer<String> onPick)
    {
        UIContext ctx = anchor.getContext();
        if (ctx == null) return;
        ctx.replaceContextMenu((menu) ->
        {
            for (String builtin : List.of(
                "bbsvfx:procedural/glow",
                "bbsvfx:procedural/ring",
                "bbsvfx:procedural/spark",
                "bbsvfx:vfx/textures/soft_glow.png"
            ))
            {
                menu.action(Icons.MATERIAL, IKey.constant(builtin), () -> onPick.accept(builtin));
            }
            List<String> diskTex = VfxAssetManager.getDiscoveredTextures();
            int limit = Math.min(40, diskTex.size());
            for (int i = 0; i < limit; i++)
            {
                String path = diskTex.get(i);
                String name = Path.of(path).getFileName().toString();
                menu.action(Icons.IMAGE, IKey.constant(name), () -> onPick.accept(path));
            }
        });
    }
}
