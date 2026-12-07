package com.bbsvfx.client.ui;

import com.bbsvfx.vfx.model.UnityCurve;
import com.bbsvfx.vfx.model.UnityGradient;
import mchorse.bbs_mod.BBSSettings;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.UIColor;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.ui.utils.UIConstants;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import mchorse.bbs_mod.utils.colors.Color;
import mchorse.bbs_mod.utils.colors.Colors;

import java.util.List;
import java.util.function.Consumer;

/**
 * Reusable BBS-styled control builders for editing Shuriken curves, gradients, vectors,
 * shaders, and emitter modules inside the standalone VFX Editor.
 */
public final class VfxEditorWidgets
{
    private VfxEditorWidgets()
    {}

    public static UIElement header(String title)
    {
        UILabel label = UI.label(IKey.constant(title), 14).labelAnchor(0, 0.5F);
        label.color(Colors.A100 | BBSSettings.primaryColor.get(), true);
        label.marginTop(UIConstants.SECTION_GAP);
        return label;
    }

    public static UIToggle toggle(String label, boolean initial, Consumer<Boolean> setter)
    {
        UIToggle t = new UIToggle(IKey.constant(label), initial, (b) -> setter.accept(b.getValue()));
        t.h(16);
        return t;
    }

    public static UIElement trackpadRow(String label, double value, double min, double max, double inc, Consumer<Float> setter)
    {
        UILabel lbl = UI.label(IKey.constant(label), 16).labelAnchor(0, 0.5F);
        UITrackpad tp = trackpad(value, min, max, inc, setter);
        return UI.row(4, 0, 18, lbl, tp);
    }

    public static UITrackpad trackpad(double value, double min, double max, double inc, Consumer<Float> setter)
    {
        UITrackpad tp = new UITrackpad((v) -> setter.accept(v.floatValue()));
        tp.limit(min, max).increment(inc).setValue(value);
        tp.h(18);
        return tp;
    }

    public static UITrackpad intTrackpad(int value, int min, int max, Consumer<Integer> setter)
    {
        UITrackpad tp = new UITrackpad((v) -> setter.accept((int) Math.round(v)));
        tp.integer().limit(min, max).increment(1D).setValue(value);
        tp.h(18);
        return tp;
    }

    public static UIElement vec3Row(String label, float[] xyz, double min, double max, double inc, Runnable onDirty)
    {
        UITrackpad x = trackpad(xyz[0], min, max, inc, (v) -> { xyz[0] = v; onDirty.run(); });
        UITrackpad y = trackpad(xyz[1], min, max, inc, (v) -> { xyz[1] = v; onDirty.run(); });
        UITrackpad z = trackpad(xyz[2], min, max, inc, (v) -> { xyz[2] = v; onDirty.run(); });
        return UI.column(2,
            UI.label(IKey.constant(label), 12).labelAnchor(0, 0.5F),
            UI.row(3, 0, 18, x, y, z)
        );
    }

    public static UIElement vec2Row(String label, float xVal, float yVal, double min, double max, double inc,
                                    Consumer<Float> setX, Consumer<Float> setY)
    {
        UITrackpad x = trackpad(xVal, min, max, inc, setX);
        UITrackpad y = trackpad(yVal, min, max, inc, setY);
        return UI.column(2,
            UI.label(IKey.constant(label), 12).labelAnchor(0, 0.5F),
            UI.row(4, 0, 18, x, y)
        );
    }

    public static <E extends Enum<E>> UIElement enumPicker(String label, E current, E[] values, Consumer<E> onPick)
    {
        UIButton btn = new UIButton(IKey.constant(current.name()), (b) ->
        {
            UIContext ctx = b.getContext();
            if (ctx == null) return;
            ctx.replaceContextMenu((menu) ->
            {
                for (E val : values)
                {
                    menu.action(Icons.MORE, IKey.constant(val.name()), () ->
                    {
                        b.label = IKey.constant(val.name());
                        onPick.accept(val);
                    });
                }
            });
        });
        btn.h(18);
        return UI.row(4, 0, 18, UI.label(IKey.constant(label), 16).labelAnchor(0, 0.5F), btn);
    }

    public static UIColor colorButton(float[] rgba, Runnable onDirty)
    {
        UIColor col = new UIColor((argb) ->
        {
            Color c = Color.rgba(argb);
            rgba[0] = c.r;
            rgba[1] = c.g;
            rgba[2] = c.b;
            if (rgba.length > 3) rgba[3] = c.a;
            onDirty.run();
        }).withAlpha();
        col.setColor(toArgb(rgba));
        col.h(18);
        return col;
    }

    public static int toArgb(float[] rgba)
    {
        int a = rgba.length > 3 ? Math.round(Math.max(0F, Math.min(1F, rgba[3])) * 255F) : 255;
        int r = Math.round(Math.max(0F, Math.min(1F, rgba[0])) * 255F);
        int g = Math.round(Math.max(0F, Math.min(1F, rgba[1])) * 255F);
        int b = Math.round(Math.max(0F, Math.min(1F, rgba[2])) * 255F);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /**
     * Curve editor supporting Constant, Random Two-Constants, and Keyframe Curve (Start/Mid/End) modes.
     */
    public static UIElement curveEditor(String label, UnityCurve curve, double min, double max, double inc, Runnable onDirty, Runnable rebuildUi)
    {
        UIElement box = new UIElement();
        box.column(2).stretch().vertical();

        String modeTag = switch (curve.mode)
        {
            case UnityCurve.MODE_CURVE -> "Curve";
            case UnityCurve.MODE_TWO_CONSTANTS -> "Range";
            case UnityCurve.MODE_TWO_CURVES -> "2-Curve";
            default -> "Const";
        };

        UIButton modeBtn = new UIButton(IKey.constant(modeTag), (b) ->
        {
            if (curve.mode == UnityCurve.MODE_CONSTANT)
            {
                curve.mode = UnityCurve.MODE_TWO_CONSTANTS;
                curve.minScalar = Math.min(curve.minScalar, curve.scalar);
            }
            else if (curve.mode == UnityCurve.MODE_TWO_CONSTANTS)
            {
                curve.mode = UnityCurve.MODE_CURVE;
                ensureCurveKeys(curve);
            }
            else
            {
                curve.mode = UnityCurve.MODE_CONSTANT;
            }
            onDirty.run();
            if (rebuildUi != null) rebuildUi.run();
        });
        modeBtn.w(54).h(16);

        box.add(UI.row(4, 0, 16, UI.label(IKey.constant(label), 16).labelAnchor(0, 0.5F), modeBtn));

        if (curve.mode == UnityCurve.MODE_TWO_CONSTANTS)
        {
            UITrackpad mn = trackpad(curve.minScalar, min, max, inc, (v) -> { curve.minScalar = v; onDirty.run(); });
            UITrackpad mx = trackpad(curve.scalar, min, max, inc, (v) -> { curve.scalar = v; onDirty.run(); });
            box.add(UI.row(3, 0, 18, mn, mx));
        }
        else if (curve.mode == UnityCurve.MODE_CURVE || curve.mode == UnityCurve.MODE_TWO_CURVES)
        {
            ensureCurveKeys(curve);
            List<UnityCurve.Keyframe> keys = curve.maxCurve.keys;
            UnityCurve.Keyframe kStart = keys.get(0);
            UnityCurve.Keyframe kEnd = keys.get(keys.size() - 1);
            UITrackpad scl = trackpad(curve.scalar, -100D, 100D, inc, (v) -> { curve.scalar = v; onDirty.run(); });
            UITrackpad s0 = trackpad(kStart.value, -10D, 10D, 0.05D, (v) -> { kStart.value = v; onDirty.run(); });
            UITrackpad s1 = trackpad(kEnd.value, -10D, 10D, 0.05D, (v) -> { kEnd.value = v; onDirty.run(); });
            scl.tooltip(IKey.constant("Curve multiplier"));
            s0.tooltip(IKey.constant("Start value (t=0)"));
            s1.tooltip(IKey.constant("End value (t=1)"));
            box.add(UI.row(3, 0, 18, scl, s0, s1));
        }
        else
        {
            UITrackpad val = trackpad(curve.scalar, min, max, inc, (v) -> { curve.scalar = v; curve.minScalar = v; onDirty.run(); });
            box.add(val);
        }

        return box;
    }

    private static void ensureCurveKeys(UnityCurve curve)
    {
        if (curve.maxCurve.keys.isEmpty())
        {
            UnityCurve.Keyframe k0 = new UnityCurve.Keyframe();
            k0.time = 0F;
            k0.value = 1F;
            UnityCurve.Keyframe k1 = new UnityCurve.Keyframe();
            k1.time = 1F;
            k1.value = 0F;
            curve.maxCurve.keys.add(k0);
            curve.maxCurve.keys.add(k1);
        }
        else if (curve.maxCurve.keys.size() == 1)
        {
            UnityCurve.Keyframe k1 = new UnityCurve.Keyframe();
            k1.time = 1F;
            k1.value = curve.maxCurve.keys.get(0).value;
            curve.maxCurve.keys.add(k1);
        }
    }

    /**
     * Multi-mode gradient editor supporting solid colors, min-max random colors, and multi-stop gradients.
     */
    public static UIElement gradientEditor(String label, UnityGradient grad, Runnable onDirty, Runnable rebuildUi)
    {
        UIElement box = new UIElement();
        box.column(2).stretch().vertical();

        String modeTag = switch (grad.mode)
        {
            case UnityGradient.MODE_GRADIENT -> "Gradient";
            case UnityGradient.MODE_TWO_COLORS -> "2-Colors";
            case UnityGradient.MODE_TWO_GRADIENTS -> "2-Grads";
            case UnityGradient.MODE_RANDOM_COLOR -> "Random";
            default -> "Color";
        };

        UIButton modeBtn = new UIButton(IKey.constant(modeTag), (b) ->
        {
            if (grad.mode == UnityGradient.MODE_COLOR)
            {
                grad.mode = UnityGradient.MODE_TWO_COLORS;
            }
            else if (grad.mode == UnityGradient.MODE_TWO_COLORS)
            {
                grad.mode = UnityGradient.MODE_GRADIENT;
                ensureGradientStops(grad.maxGradient);
            }
            else
            {
                grad.mode = UnityGradient.MODE_COLOR;
            }
            onDirty.run();
            if (rebuildUi != null) rebuildUi.run();
        });
        modeBtn.w(64).h(16);
        box.add(UI.row(4, 0, 16, UI.label(IKey.constant(label), 16).labelAnchor(0, 0.5F), modeBtn));

        if (grad.mode == UnityGradient.MODE_TWO_COLORS)
        {
            box.add(UI.row(4, 0, 18, colorButton(grad.minColor, onDirty), colorButton(grad.maxColor, onDirty)));
        }
        else if (grad.mode == UnityGradient.MODE_GRADIENT || grad.mode == UnityGradient.MODE_RANDOM_COLOR || grad.mode == UnityGradient.MODE_TWO_GRADIENTS)
        {
            ensureGradientStops(grad.maxGradient);
            int stops = Math.max(grad.maxGradient.colorKeys.size(), grad.maxGradient.alphaKeys.size());
            for (int i = 0; i < stops; i++)
            {
                final int idx = i;
                UnityGradient.ColorKey ck = idx < grad.maxGradient.colorKeys.size()
                    ? grad.maxGradient.colorKeys.get(idx)
                    : grad.maxGradient.colorKeys.get(grad.maxGradient.colorKeys.size() - 1);
                UnityGradient.AlphaKey ak = idx < grad.maxGradient.alphaKeys.size()
                    ? grad.maxGradient.alphaKeys.get(idx)
                    : grad.maxGradient.alphaKeys.get(grad.maxGradient.alphaKeys.size() - 1);

                float[] stopRgba = {ck.r(), ck.g(), ck.b(), ak.a()};
                UITrackpad tBox = trackpad(ck.time(), 0D, 1D, 0.02D, (nt) ->
                {
                    if (idx < grad.maxGradient.colorKeys.size())
                    {
                        UnityGradient.ColorKey cur = grad.maxGradient.colorKeys.get(idx);
                        grad.maxGradient.colorKeys.set(idx, new UnityGradient.ColorKey(nt, cur.r(), cur.g(), cur.b()));
                    }
                    if (idx < grad.maxGradient.alphaKeys.size())
                    {
                        UnityGradient.AlphaKey cura = grad.maxGradient.alphaKeys.get(idx);
                        grad.maxGradient.alphaKeys.set(idx, new UnityGradient.AlphaKey(nt, cura.a()));
                    }
                    onDirty.run();
                });
                tBox.w(44);

                UIColor stopColor = colorButton(stopRgba, () ->
                {
                    if (idx < grad.maxGradient.colorKeys.size())
                    {
                        float time = grad.maxGradient.colorKeys.get(idx).time();
                        grad.maxGradient.colorKeys.set(idx, new UnityGradient.ColorKey(time, stopRgba[0], stopRgba[1], stopRgba[2]));
                    }
                    if (idx < grad.maxGradient.alphaKeys.size())
                    {
                        float time = grad.maxGradient.alphaKeys.get(idx).time();
                        grad.maxGradient.alphaKeys.set(idx, new UnityGradient.AlphaKey(time, stopRgba[3]));
                    }
                    onDirty.run();
                });

                if (stops > 2)
                {
                    UIButton del = new UIButton(IKey.constant("x"), (b) ->
                    {
                        if (idx < grad.maxGradient.colorKeys.size() && grad.maxGradient.colorKeys.size() > 1)
                        {
                            grad.maxGradient.colorKeys.remove(idx);
                        }
                        if (idx < grad.maxGradient.alphaKeys.size() && grad.maxGradient.alphaKeys.size() > 1)
                        {
                            grad.maxGradient.alphaKeys.remove(idx);
                        }
                        onDirty.run();
                        if (rebuildUi != null) rebuildUi.run();
                    });
                    del.w(18).h(18);
                    box.add(UI.row(3, 0, 18, tBox, stopColor, del));
                }
                else
                {
                    box.add(UI.row(3, 0, 18, tBox, stopColor));
                }
            }
            if (stops < 8)
            {
                UIButton addStop = new UIButton(IKey.constant("+ Add Stop"), (b) ->
                {
                    grad.maxGradient.colorKeys.add(new UnityGradient.ColorKey(0.5F, 1F, 1F, 1F));
                    grad.maxGradient.alphaKeys.add(new UnityGradient.AlphaKey(0.5F, 1F));
                    onDirty.run();
                    if (rebuildUi != null) rebuildUi.run();
                });
                addStop.h(16);
                box.add(addStop);
            }
        }
        else
        {
            box.add(colorButton(grad.maxColor, onDirty));
        }

        return box;
    }

    private static void ensureGradientStops(UnityGradient.Gradient g)
    {
        if (g.colorKeys.isEmpty())
        {
            g.colorKeys.add(new UnityGradient.ColorKey(0F, 1F, 1F, 1F));
            g.colorKeys.add(new UnityGradient.ColorKey(1F, 1F, 1F, 1F));
        }
        if (g.alphaKeys.isEmpty())
        {
            g.alphaKeys.add(new UnityGradient.AlphaKey(0F, 1F));
            g.alphaKeys.add(new UnityGradient.AlphaKey(1F, 0F));
        }
    }

    public static UITextbox textbox(String initial, Consumer<String> onChange)
    {
        UITextbox box = new UITextbox(512, onChange);
        box.setText(initial == null ? "" : initial);
        box.h(18);
        return box;
    }
}
