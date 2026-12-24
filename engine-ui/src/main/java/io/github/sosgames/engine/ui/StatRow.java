package io.github.sosgames.engine.ui;

import io.github.sosgames.engine.ui.TextColours;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;

/**
 * One labelled stat row (OpenMW MWSkill / MWAttribute): a name
 * label and a value label. The value caption is the modified value
 * and its widget state is increased/decreased/normal against the
 * base value. Selecting the row recolours the name link-coloured.
 * Row ids and display names arrive from the caller (OpenMW resolves
 * names through the ESM store inside its setters); a null name shows
 * blank, as an unknown record does there. Value-state colours are
 * skin-state colours in OpenMW, so the integrator supplies them
 * through {@link #setStateColours} when it has them.
 */
public final class StatRow extends Table {

    /** Row activation (OpenMW eventClicked). */
    public interface Listener {
        void onClicked(StatRow row);
    }

    private final Label nameLabel;
    private final Label valueLabel;
    private String id = "";
    private String valueState = "normal";
    private boolean selected;
    private TextColours colours;
    private Color increasedColour;
    private Color decreasedColour;
    private Color normalColour;
    private Listener listener;

    public StatRow(Skin skin) {
        super(skin);
        nameLabel = new Label("", skin);
        valueLabel = new Label("", skin);
        add(nameLabel).align(Align.left).expandX();
        add(valueLabel).align(Align.right);
        addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (listener != null) {
                    listener.onClicked(StatRow.this);
                }
            }
        });
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** Supplies the font colours used for the selected-name pick. */
    public void setTextColours(TextColours colours) {
        this.colours = colours;
        applyNameColour();
    }

    /**
     * Supplies the value-state colours (the OpenMW increased /
     * decreased / normal widget states). Null leaves the skin
     * colour untouched. Applies to the current value at once.
     */
    public void setStateColours(Color increased, Color decreased, Color normal) {
        increasedColour = increased;
        decreasedColour = decreased;
        normalColour = normal;
        applyValueColour();
    }

    // OpenMW mwgui/widgets.cpp:36-40,116-120 @ f4bec41 (name resolved by caller here)
    public void setRowId(String rowId, String displayName) {
        id = rowId == null ? "" : rowId;
        nameLabel.setText(displayName == null ? "" : displayName);
    }

    public String getRowId() {
        return id;
    }

    public String getNameText() {
        return nameLabel.getText().toString();
    }

    // OpenMW mwgui/widgets.cpp:42-46 @ f4bec41
    public void setValue(int modified, int base) {
        valueLabel.setText(Integer.toString(modified));
        valueState = valueState(modified, base);
        applyValueColour();
    }

    // OpenMW mwgui/widgets.cpp:122-126,148-152 @ f4bec41 (floats compared, int captioned)
    public void setValue(float modified, float base) {
        valueLabel.setText(Integer.toString((int) modified));
        valueState = valueState(modified, base);
        applyValueColour();
    }

    public String getValueText() {
        return valueLabel.getText().toString();
    }

    /** Current widget state: "increased", "decreased", or "normal". */
    public String getValueState() {
        return valueState;
    }

    // OpenMW mwgui/widgets.cpp:62-67 (skill) and :153-158 (attribute) @ f4bec41
    /** Widget state for a modified/base pair, exactly the three OpenMW names. */
    public static String valueState(double modified, double base) {
        if (modified > base) {
            return "increased";
        }
        if (modified < base) {
            return "decreased";
        }
        return "normal";
    }

    public static String valueState(int modified, int base) {
        return valueState((double) modified, (double) base);
    }

    // OpenMW mwgui/widgets.cpp:71-75 (skill) and :162-166 (attribute) @ f4bec41
    /** Selected rows take the link colour for the name, others the normal colour. */
    public static TextColours.Colour nameColour(boolean selected, TextColours colours) {
        if (colours == null) {
            return TextColours.DEFAULT;
        }
        return selected ? colours.link : colours.normal;
    }

    // OpenMW mwgui/widgets.cpp:71-75 @ f4bec41
    public void setStateSelected(boolean selected) {
        this.selected = selected;
        applyNameColour();
    }

    public boolean isStateSelected() {
        return selected;
    }

    private void applyNameColour() {
        if (colours == null) {
            return;
        }
        TextColours.Colour c = nameColour(selected, colours);
        nameLabel.setColor(c.red(), c.green(), c.blue(), c.alpha());
    }

    private void applyValueColour() {
        Color colour;
        switch (valueState) {
            case "increased":
                colour = increasedColour;
                break;
            case "decreased":
                colour = decreasedColour;
                break;
            default:
                colour = normalColour;
                break;
        }
        if (colour != null) {
            valueLabel.setColor(colour);
        }
    }
}
