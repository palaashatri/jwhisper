package com.jwhisper.ui;

import com.jwhisper.audio.AudioInputAgent;
import com.jwhisper.deps.DependencyAgent;
import com.jwhisper.deps.DependencyReport;
import com.jwhisper.model.ModelCatalog;
import com.jwhisper.model.ModelDescriptor;
import com.jwhisper.model.ModelDownloadService;
import com.jwhisper.model.ModelManagerAgent;
import com.jwhisper.platform.PlatformAgent;
import com.jwhisper.transcribe.TranscriptionAgent;
import com.jwhisper.whisper.UnavailableWhisperEngine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.event.KeyEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class MainWindowInteractionTest {
    @TempDir
    Path tempDir;

    @Test
    void formatMenuSwitchesEditorAndSaveActionsLive() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        SwingUtilities.invokeAndWait(() -> {
            MainWindow window = newWindow(tempDir.resolve("models"));
            try {
                JMenu view = window.getJMenuBar().getMenu(2);
                ((JMenuItem) view.getMenuComponent(1)).doClick();

                ThemedControls.TogglePillButton timestamps = findAll(window, ThemedControls.TogglePillButton.class).get(0);
                assertTrue(timestamps.isSelected(), "SRT requires timestamps");
                assertFalse(timestamps.isEnabled(), "Timestamps are locked for subtitle formats");
                assertTrue(buttonLabels(window).stream().anyMatch(label -> label.startsWith("Save .srt")),
                        "Save action must follow the selected format: " + buttonLabels(window));
                PlaceholderTextArea area = findAll(window, PlaceholderTextArea.class).get(0);
                assertFalse(area.getLineWrap(), "Subtitle formats use unwrapped monospaced text");

                ((JMenuItem) view.getMenuComponent(0)).doClick();

                assertTrue(timestamps.isEnabled(), "Timestamps become editable again for TXT");
                assertTrue(buttonLabels(window).stream().anyMatch(label -> label.startsWith("Save .txt")),
                        "Save action must return to TXT: " + buttonLabels(window));
                assertTrue(area.getLineWrap(), "Plain text wraps");
            } finally {
                window.dispose();
            }
        });
    }

    @Test
    void englishOnlyModelLocksLanguageAndTaskControls() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        Path models = tempDir.resolve("models");
        installTinyEnglishModel(models);
        SwingUtilities.invokeAndWait(() -> {
            MainWindow window = newWindow(models);
            try {
                JComboBox<?> languageCombo = findAll(window, JComboBox.class).stream()
                        .filter(combo -> combo.getItemCount() > 0
                                && String.valueOf(combo.getItemAt(0)).contains("Auto-detect"))
                        .findFirst()
                        .orElseThrow(() -> new AssertionError("Language selector not found"));
                assertFalse(languageCombo.isEnabled(),
                        "English-only models must lock the language selector");
                assertTrue(String.valueOf(languageCombo.getSelectedItem()).contains("English"),
                        "English-only models must force English: " + languageCombo.getSelectedItem());

                ThemedControls.SegmentedPillGroup<?> taskGroup = findAll(
                        window, ThemedControls.SegmentedPillGroup.class).get(0);
                assertFalse(taskGroup.isEnabled(), "English-only models must disable translation");
            } finally {
                window.dispose();
            }
        });
    }

    @Test
    void keyboardNavigationExposesMnemonicsAcceleratorsAndBindings() throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        SwingUtilities.invokeAndWait(() -> {
            MainWindow window = newWindow(tempDir.resolve("models"));
            try {
                JMenuBar bar = window.getJMenuBar();
                for (int i = 0; i < bar.getMenuCount(); i++) {
                    assertTrue(bar.getMenu(i).getMnemonic() != 0, "Every menu needs a mnemonic");
                }
                JMenu view = bar.getMenu(2);
                for (int i = 0; i < 4; i++) {
                    assertNotNull(((JMenuItem) view.getMenuComponent(i)).getAccelerator(),
                            "Format shortcuts must be bound");
                }
                assertNotNull(((JMenuItem) view.getMenuComponent(5)).getAccelerator(),
                        "Theme toggle shortcut must be bound");

                assertNotNull(window.getRootPane()
                                .getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                                .get(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0)),
                        "Escape must cancel active work");

                DropZonePanel dropZone = findAll(window, DropZonePanel.class).get(0);
                for (int key : new int[]{KeyEvent.VK_ENTER, KeyEvent.VK_SPACE}) {
                    assertNotNull(dropZone.getInputMap(JComponent.WHEN_FOCUSED)
                                    .get(KeyStroke.getKeyStroke(key, 0)),
                            "Drop zone must be activatable from the keyboard");
                }

                ThemedControls.TogglePillButton timestamps = findAll(window, ThemedControls.TogglePillButton.class).get(0);
                for (int key : new int[]{KeyEvent.VK_ENTER, KeyEvent.VK_SPACE}) {
                    assertNotNull(timestamps.getInputMap(JComponent.WHEN_FOCUSED)
                                    .get(KeyStroke.getKeyStroke(key, 0)),
                            "Toggle pills must be activatable from the keyboard");
                }
            } finally {
                window.dispose();
            }
        });
    }

    private MainWindow newWindow(Path modelsDirectory) {
        PlatformAgent platform = new PlatformAgent();
        DependencyReport report = new DependencyReport();
        ModelManagerAgent manager = new ModelManagerAgent(modelsDirectory, new DependencyAgent(platform));
        ModelDownloadService downloads = new ModelDownloadService(manager);
        TranscriptionAgent agent = new TranscriptionAgent(manager, report, new UnavailableWhisperEngine());
        return new MainWindow(manager, downloads, new AudioInputAgent(), agent, report);
    }

    private void installTinyEnglishModel(Path modelsDirectory) throws Exception {
        ModelDescriptor tiny = ModelCatalog.find("tiny.en").orElseThrow();
        Path root = modelsDirectory.resolve(tiny.id());
        for (var file : tiny.files()) {
            Path target = root.resolve(file.relativePath());
            Files.createDirectories(target.getParent());
            Files.write(target, new byte[0]);
        }
        Files.writeString(modelsDirectory.resolve("models.json"), """
                {
                  "defaultModelId": "tiny.en",
                  "installed": [
                    {
                      "id": "tiny.en",
                      "installedAt": "2026-12-07T00:00:00Z",
                      "repository": "%s",
                      "revision": "%s"
                    }
                  ]
                }
                """.formatted(tiny.repository(), tiny.revision()));
    }

    private static List<String> buttonLabels(Container root) {
        List<String> labels = new ArrayList<>();
        for (JButton button : findAll(root, JButton.class)) {
            if (button.getText() != null) {
                labels.add(button.getText());
            }
        }
        return labels;
    }

    private static <T> List<T> findAll(Container root, Class<T> type) {
        List<T> found = new ArrayList<>();
        collect(root, type, found);
        return found;
    }

    private static <T> void collect(Component component, Class<T> type, List<T> found) {
        if (type.isInstance(component)) {
            found.add(type.cast(component));
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                collect(child, type, found);
            }
        }
    }
}
