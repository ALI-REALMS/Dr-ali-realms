package Glaxium.Crowd.integration.mixin.bbs;

import Glaxium.Crowd.client.CrowdLookAtSolver;
import Glaxium.Crowd.client.ui.UICrowdReplayPanel;
import Glaxium.Crowd.forms.CrowdForm;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.film.replays.UIReplayList;
import mchorse.bbs_mod.ui.film.replays.UIReplayPropertiesPanel;
import mchorse.bbs_mod.ui.framework.elements.IUIElement;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UISection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

@Mixin(value = UIReplayPropertiesPanel.class, remap = false)
public abstract class UIReplayPropertiesPanelMixin
{
    @Shadow @Final private UIFilmPanel filmPanel;
    @Shadow public UIElement properties;
    @Shadow private UIReplayList list;
    @Shadow private Replay replay;

    @Shadow protected abstract void edit(Consumer<Replay> consumer);

    @Unique
    private UICrowdReplayPanel bbsCrowd$crowdPanel;

    @Inject(method = "setReplay", at = @At("TAIL"))
    private void bbsCrowd$handleCrowdReplaySettings(Replay replay, CallbackInfo ci)
    {
        boolean isCrowd = replay != null && replay.form.get() instanceof CrowdForm;

        if (isCrowd && this.filmPanel != null)
        {
            CrowdLookAtSolver.editorEntities = () -> this.filmPanel.getController().getEntities();
        }

        // Toggle shadow and other (miscellaneous) sections
        if (this.properties != null && this.properties.getChildren() != null)
        {
            for (IUIElement child : this.properties.getChildren())
            {
                if (child instanceof UISection section)
                {
                    if (this.bbsCrowd$crowdPanel == null || !this.bbsCrowd$isCrowdSection(section))
                    {
                        section.setVisible(!isCrowd);
                    }
                }
            }
        }

        if (isCrowd)
        {
            if (this.bbsCrowd$crowdPanel == null)
            {
                this.bbsCrowd$crowdPanel = new UICrowdReplayPanel(
                    () -> this.replay,
                    this::edit,
                    () ->
                    {
                        if (this.filmPanel != null && this.filmPanel.getController() != null)
                        {
                            this.filmPanel.getController().createEntities();
                        }
                    },
                    () -> this.filmPanel.getController().getEntities()
                );
                this.properties.add(
                    this.bbsCrowd$crowdPanel.sectionGeneral,
                    this.bbsCrowd$crowdPanel.sectionLine,
                    this.bbsCrowd$crowdPanel.sectionCircle,
                    this.bbsCrowd$crowdPanel.sectionStadium,
                    this.bbsCrowd$crowdPanel.sectionLookAt,
                    this.bbsCrowd$crowdPanel.sectionVariation
                );
                this.properties.add(this.bbsCrowd$crowdPanel.sim.sections.toArray(new UISection[0]));
            }

            this.bbsCrowd$setCrowdSectionsVisible(true);
            this.bbsCrowd$crowdPanel.updateTypeSections();
        }
        else
        {
            if (this.bbsCrowd$crowdPanel != null)
            {
                this.bbsCrowd$setCrowdSectionsVisible(false);
            }
        }

        if (this.properties != null)
        {
            this.properties.resize();
        }
    }

    @Unique
    private boolean bbsCrowd$isCrowdSection(UISection section)
    {
        if (this.bbsCrowd$crowdPanel == null) return false;
        return section == this.bbsCrowd$crowdPanel.sectionGeneral
            || section == this.bbsCrowd$crowdPanel.sectionLine
            || section == this.bbsCrowd$crowdPanel.sectionCircle
            || section == this.bbsCrowd$crowdPanel.sectionStadium
            || section == this.bbsCrowd$crowdPanel.sectionLookAt
            || section == this.bbsCrowd$crowdPanel.sectionVariation
            || this.bbsCrowd$crowdPanel.sim.owns(section);
    }

    @Unique
    private void bbsCrowd$setCrowdSectionsVisible(boolean visible)
    {
        if (this.bbsCrowd$crowdPanel != null)
        {
            this.bbsCrowd$crowdPanel.sectionGeneral.setVisible(visible);
            this.bbsCrowd$crowdPanel.sectionVariation.setVisible(visible);
            this.bbsCrowd$crowdPanel.sectionLookAt.setVisible(visible);
            this.bbsCrowd$crowdPanel.sim.setActive(visible);
            if (!visible)
            {
                this.bbsCrowd$crowdPanel.sectionLine.setVisible(false);
                this.bbsCrowd$crowdPanel.sectionCircle.setVisible(false);
                this.bbsCrowd$crowdPanel.sectionStadium.setVisible(false);
            }
        }
    }
}
