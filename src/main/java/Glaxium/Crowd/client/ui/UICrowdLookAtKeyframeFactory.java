package Glaxium.Crowd.client.ui;

import Glaxium.Crowd.forms.CrowdLookAt;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UICirculate;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.UIKeyframes;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.factories.UIAnchorKeyframeFactory;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.factories.UIKeyframeFactory;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.utils.keyframes.Keyframe;

/** Editor of one look-at keyframe: the mode, and the replay when the mode is Replay Actor. */
public class UICrowdLookAtKeyframeFactory extends UIKeyframeFactory<CrowdLookAt>
{
    private UICirculate mode;
    private UIButton target;

    public UICrowdLookAtKeyframeFactory(Keyframe<CrowdLookAt> keyframe, UIKeyframes editor)
    {
        super(keyframe, editor);

        this.mode = new UICirculate((b) ->
        {
            CrowdLookAt value = new CrowdLookAt(b.getValue(), this.keyframe.getValue().replay);

            this.setValue(value);
            this.target.setVisible(value.mode == CrowdLookAt.REPLAY);
            this.scroll.resize();
        });
        this.mode.addLabel(IKey.constant("Normal"));
        this.mode.addLabel(IKey.constant("Replay Actor"));
        this.mode.addLabel(IKey.constant("Camera"));
        this.mode.addLabel(IKey.constant("Player"));
        this.mode.addLabel(IKey.constant("Random"));
        this.mode.setValue(keyframe.getValue().mode);

        this.target = new UIButton(IKey.constant("Select Target"), (b) ->
        {
            UIFilmPanel panel = this.getParent(UIFilmPanel.class);

            if (panel != null)
            {
                UIAnchorKeyframeFactory.displayActors(this.getContext(), panel.getController().getEntities(), this.keyframe.getValue().replay, (id) ->
                {
                    this.setValue(new CrowdLookAt(this.keyframe.getValue().mode, id));
                });
            }
        });
        this.target.setVisible(keyframe.getValue().mode == CrowdLookAt.REPLAY);

        this.scroll.add(UI.labelRow(IKey.constant("Look At"), this.mode), this.target);
    }
}
