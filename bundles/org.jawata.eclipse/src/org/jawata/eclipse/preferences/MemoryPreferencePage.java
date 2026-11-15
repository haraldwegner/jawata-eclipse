package org.jawata.eclipse.preferences;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.preferences.DefaultScope;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.jawata.mcp.engine.SettingKey;
import org.jawata.mcp.engine.SettingKeys;
import org.osgi.service.prefs.BackingStoreException;

/**
 * The memory settings on a page of their own (Sprint 28k, Amendment 3, Stage 25k; ux report section 5), in this order: the folders memory is
 * loaded from, the store, the two numbers of copies kept, the story export folder, and whether the discussion is kept. Each is labelled in words
 * with its dotted key in the mouseover, and stored as the plug-in's Eclipse preference the engine reads.
 */
public final class MemoryPreferencePage extends PreferencePage implements IWorkbenchPreferencePage {

    private static final String PLUGIN_ID = "org.jawata.eclipse";
    private static final String SHARED = "shared, one store for your whole user (default)";
    private static final String WORKSPACE = "workspace, one store per workspace";

    /**
     * The memory settings in the ux report's order. The set is the engine's ({@link SettingKey.Audience#MEMORY_SCREEN}); the order is this
     * page's, and a test holds the two equal, so a memory setting the engine gains cannot be left off the page.
     */
    public static final List<SettingKey> ORDER = List.of(SettingKeys.MEMORY_ROOTS, SettingKeys.EXPERIENCE_STORE, SettingKeys.BACKUPS_DEPTH,
        SettingKeys.BACKUPS_SCHEDULED_DEPTH, SettingKeys.STORIES_DIR, SettingKeys.TRANSCRIPT_ENABLED);

    private final Map<String, SettingField> fields = new LinkedHashMap<>();

    @Override
    public void init(IWorkbench workbench) {
        setDescription("Where your agents' memory is loaded from and where what they learn is kept.");
    }

    private static String standing(SettingKey key) {
        return DefaultScope.INSTANCE.getNode(PLUGIN_ID).get(key.name(), key.fallback());
    }

    private static String mouseover(SettingKey key, String more) {
        return JawataPreferencePage.mouseoverOf(key, JawataPreferencePage.explanationOf(key, standing(key),
            org.jawata.eclipse.host.EclipseSettings.MACHINE_WIDE.contains(key.name()), System.getProperty(key.name())) + more);
    }

    /** The engine's words for a setting; the store is just "Store" here, because this page's heading already says it is memory's. */
    private static String words(SettingKey key) {
        return key == SettingKeys.EXPERIENCE_STORE ? "Store" : SettingKeys.labelOf(key);
    }

    private static Label label(Composite form, SettingKey key, String tip) {
        Label name = new Label(form, SWT.NONE);
        name.setText(words(key));
        name.setToolTipText(tip);
        name.setLayoutData(new GridData(SWT.BEGINNING, SWT.TOP, false, false));
        return name;
    }

    @Override
    protected Control createContents(Composite parent) {
        Composite form = new Composite(parent, SWT.NONE);
        form.setLayout(new GridLayout(2, false));
        form.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        fields.put(SettingKeys.MEMORY_ROOTS.name(), folders(form));
        fields.put(SettingKeys.EXPERIENCE_STORE.name(), store(form));
        for (SettingKey key : List.of(SettingKeys.BACKUPS_DEPTH, SettingKeys.BACKUPS_SCHEDULED_DEPTH, SettingKeys.STORIES_DIR)) {
            String tip = mouseover(key, "");
            label(form, key, tip);
            fields.put(key.name(), SettingField.text(form, tip));
        }
        SettingKey transcript = SettingKeys.TRANSCRIPT_ENABLED;
        fields.put(transcript.name(), SettingField.check(form, words(transcript), mouseover(transcript, ""),
            standing(transcript)));
        fields.forEach((key, field) -> field.show(PluginSettings.read(key)));
        return form;
    }

    /** The folders memory is loaded from, as a list with Add... and a remove button; stored joined by the path separator. */
    private SettingField folders(Composite form) {
        SettingKey key = SettingKeys.MEMORY_ROOTS;
        String tip = mouseover(key, "");
        label(form, key, tip);
        Composite box = new Composite(form, SWT.NONE);
        box.setLayout(new GridLayout(2, false));
        box.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false));
        org.eclipse.swt.widgets.List list = new org.eclipse.swt.widgets.List(box, SWT.BORDER | SWT.SINGLE | SWT.V_SCROLL);
        GridData tall = new GridData(SWT.FILL, SWT.FILL, true, false, 1, 2);
        tall.heightHint = 80;
        list.setLayoutData(tall);
        list.setToolTipText(tip);
        Button add = new Button(box, SWT.PUSH);
        add.setText("Add...");
        add.setToolTipText("Adds a folder to load memory from.");
        add.setLayoutData(new GridData(SWT.FILL, SWT.TOP, false, false));
        Button remove = new Button(box, SWT.PUSH);
        remove.setText("✕");
        remove.setToolTipText("Removes the selected folder from the list.");
        remove.setLayoutData(new GridData(SWT.FILL, SWT.TOP, false, false));
        add.addListener(SWT.Selection, event -> {
            String chosen = new DirectoryDialog(form.getShell()).open();
            if (chosen != null && !Arrays.asList(list.getItems()).contains(chosen)) {
                list.add(chosen);
            }
        });
        remove.addListener(SWT.Selection, event -> {
            if (list.getSelectionIndex() >= 0) {
                list.remove(list.getSelectionIndex());
            }
        });
        return new SettingField() {
            @Override
            public String stored() {
                return String.join(File.pathSeparator, list.getItems());
            }

            @Override
            public void show(String value) {
                list.removeAll();
                if (value != null && !value.isBlank()) {
                    Arrays.stream(value.split(java.util.regex.Pattern.quote(File.pathSeparator))).filter(each -> !each.isBlank()).forEach(list::add);
                }
            }

            @Override
            public Control control() {
                return list;
            }
        };
    }

    /** The store, as a choice of the two a person picks; any other stored value (an in-memory store, a folder) is shown as it is and kept. */
    private SettingField store(Composite form) {
        SettingKey key = SettingKeys.EXPERIENCE_STORE;
        String tip = mouseover(key, " A change takes effect when Eclipse restarts.");
        label(form, key, tip);
        Combo choice = new Combo(form, SWT.READ_ONLY);
        GridData fills = new GridData(SWT.FILL, SWT.CENTER, true, false);
        // without a width to start from the choice asks for its longest item, which pushed the page 12 points past what Preferences shows it
        fills.widthHint = 260;
        choice.setLayoutData(fills);
        choice.setToolTipText(tip);
        List<String> values = new ArrayList<>(List.of("", "workspace"));
        return new SettingField() {
            @Override
            public String stored() {
                return choice.getSelectionIndex() < 0 ? "" : values.get(choice.getSelectionIndex());
            }

            @Override
            public void show(String value) {
                String shown = value == null || value.isBlank() || "shared".equals(value.strip()) ? "" : value.strip();
                choice.setItems(SHARED, WORKSPACE);
                values.subList(2, values.size()).clear();
                if (!values.contains(shown)) {
                    values.add(shown);
                    choice.add(shown);
                }
                choice.select(values.indexOf(shown));
            }

            @Override
            public Control control() {
                return choice;
            }
        };
    }

    /** The settings the page shows, by name, in the order they are shown. */
    public List<String> shownSettings() {
        return List.copyOf(fields.keySet());
    }

    /** The field a setting is set in; the page must have been created. */
    public SettingField fieldFor(String key) {
        return fields.get(key);
    }

    @Override
    protected void performDefaults() {
        fields.values().forEach(field -> field.show(""));
        super.performDefaults();
    }

    @Override
    public boolean performOk() {
        Map<String, String> values = new LinkedHashMap<>();
        fields.forEach((key, field) -> values.put(key, field.stored()));
        try {
            PluginSettings.write(values);
        } catch (BackingStoreException e) {
            setErrorMessage("The settings could not be saved: " + e.getMessage());
            return false;
        }
        return true;
    }
}
