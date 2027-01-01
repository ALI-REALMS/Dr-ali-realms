package Glaxium.Crowd.client.ui;

import Glaxium.Crowd.forms.CrowdForm;
import Glaxium.Crowd.forms.CrowdLookAt;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UISection;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UICirculate;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.factories.UIAnchorKeyframeFactory;
import mchorse.bbs_mod.ui.utils.UI;

import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The "Look At" section, shared by the replay settings panel and the form editor panel.
 * Fills the section it is given; the mode button cycles Normal, Replay Actor, Camera, Player, Random.
 */
public class UICrowdLookAt
{
    public final UICirculate mode;
    public UIButton target;
    public final UIToggle head;
    public final UIToggle body;
    public final UITrackpad randomHead;
    public final UITrackpad randomBody;

    private UIElement randomRow;
    private final UISection section;
    private int shownMode = -1;

    public UICrowdLookAt(UISection section, Supplier<CrowdForm> form, Consumer<Consumer<CrowdForm>> edit, Supplier<Map<String, IEntity>> entities)
    {
        this.section = section;

        this.mode = new UICirculate((b) -> edit.accept((f) ->
        {
            CrowdLookAt value = new CrowdLookAt(b.getValue(), f.lookAt.get().replay);

            f.lookAt.set(value);
        }));
        this.mode.addLabel(IKey.constant("Normal"));
        this.mode.addLabel(IKey.constant("Replay Actor"));
        this.mode.addLabel(IKey.constant("Camera"));
        this.mode.addLabel(IKey.constant("Player"));
        this.mode.addLabel(IKey.constant("Random"));
        this.mode.valueBinding(() ->
        {
            CrowdForm f = form.get();

            if (f == null)
            {
                return;
            }

            int value = f.lookAt.get().mode;

            if (this.mode.getValue() != value)
            {
                this.mode.setValue(value);
            }

            if (this.shownMode != value)
            {
                this.shownMode = value;
                this.target.setVisible(value == CrowdLookAt.REPLAY);
                this.randomRow.setVisible(value == CrowdLookAt.RANDOM);

                UIElement parent = this.section.getParent();

                if (parent != null)
                {
                    parent.resize();
                }
            }
        });

        this.target = new UIButton(IKey.constant("Select Target"), (b) ->
        {
            CrowdForm f = form.get();
            Map<String, IEntity> actors = entities.get();

            if (f == null || actors == null)
            {
                return;
            }

            UIAnchorKeyframeFactory.displayActors(b.getContext(), actors, f.lookAt.get().replay, (id) -> edit.accept((crowd) ->
            {
                crowd.lookAt.set(new CrowdLookAt(crowd.lookAt.get().mode, id));
            }));
        });
        this.target.setVisible(false);

        this.head = new UIToggle(IKey.constant("Head"), (b) -> edit.accept((f) -> f.lookHead.set(b.getValue() ? 1F : 0F)));
        this.head.valueBinding(() ->
        {
            CrowdForm f = form.get();

            if (f != null && this.head.getValue() != f.lookHead.get() > 0.5F)
            {
                this.head.setValue(f.lookHead.get() > 0.5F);
            }
        });

        this.body = new UIToggle(IKey.constant("Body"), (b) -> edit.accept((f) -> f.lookBody.set(b.getValue() ? 1F : 0F)));
        this.body.valueBinding(() ->
        {
            CrowdForm f = form.get();

            if (f != null && this.body.getValue() != f.lookBody.get() > 0.5F)
            {
                this.body.setValue(f.lookBody.get() > 0.5F);
            }
        });

        this.randomHead = new UITrackpad((v) -> edit.accept((f) -> f.randomHeadLimit.set(v.floatValue()))).limit(0, 180);
        this.randomHead.valueBinding(() ->
        {
            CrowdForm f = form.get();

            if (f != null && Math.abs(this.randomHead.getValue() - f.randomHeadLimit.get()) > 0.0001)
            {
                this.randomHead.setValue(f.randomHeadLimit.get());
            }
        });

        this.randomBody = new UITrackpad((v) -> edit.accept((f) -> f.randomBodyLimit.set(v.floatValue()))).limit(0, 180);
        this.randomBody.valueBinding(() ->
        {
            CrowdForm f = form.get();

            if (f != null && Math.abs(this.randomBody.getValue() - f.randomBodyLimit.get()) > 0.0001)
            {
                this.randomBody.setValue(f.randomBodyLimit.get());
            }
        });

        this.randomRow = UI.labelRow(IKey.constant("Random Limit (Head / Body)"), UI.row(this.randomHead, this.randomBody));
        this.randomRow.setVisible(false);

        section.fields.add(
            UI.labelRow(IKey.constant("Look At"), this.mode),
            this.target,
            this.head,
            this.body,
            this.randomRow
        );
    }
}
