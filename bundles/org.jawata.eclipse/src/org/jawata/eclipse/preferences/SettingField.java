package org.jawata.eclipse.preferences;

import java.util.Set;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Text;

/**
 * One setting on a jawata preference page (Sprint 28k, Amendment 3, Stage 25k): a text field, or a checkbox for a setting that is on or off.
 * What Apply stores is said in the engine's own terms: empty text for a setting left to its default, so the engine's default keeps applying.
 */
public abstract class SettingField {

    private static final Set<String> ON = Set.of("true", "on", "yes", "1");

    /** The value Apply stores; empty for a setting left to its default. */
    public abstract String stored();

    /**
     * Shows a stored value, as the page does when it opens or a test types one.
     *
     * @param value the value, empty for none
     */
    public abstract void show(String value);

    /** The widget the person changes. */
    public abstract Control control();

    /**
     * A text field spanning the page's second column.
     *
     * @param parent      the page's form
     * @param explanation its mouseover
     * @return the field
     */
    public static SettingField text(Composite parent, String explanation) {
        Text field = new Text(parent, SWT.BORDER);
        field.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        field.setToolTipText(explanation);
        return new SettingField() {
            @Override
            public String stored() {
                return field.getText().trim();
            }

            @Override
            public void show(String value) {
                field.setText(value == null ? "" : value);
            }

            @Override
            public Control control() {
                return field;
            }
        };
    }

    /**
     * A checkbox: ticked means on. Left as the default says, it stores nothing, so the engine's default keeps applying.
     *
     * @param parent       the page's form
     * @param words        its label
     * @param explanation  its mouseover
     * @param defaultValue the engine's default, such as {@code false} or {@code on}
     * @return the field
     */
    public static SettingField check(Composite parent, String words, String explanation, String defaultValue) {
        Button box = new Button(parent, SWT.CHECK);
        box.setText(words);
        box.setToolTipText(explanation);
        box.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
        boolean onByDefault = ON.contains(defaultValue.strip().toLowerCase(java.util.Locale.ROOT));
        return new SettingField() {
            @Override
            public String stored() {
                return box.getSelection() == onByDefault ? "" : String.valueOf(box.getSelection());
            }

            @Override
            public void show(String value) {
                box.setSelection(value == null || value.isBlank() ? onByDefault : ON.contains(value.strip().toLowerCase(java.util.Locale.ROOT)));
            }

            @Override
            public Control control() {
                return box;
            }
        };
    }
}
