package com.jwhisper.ui;

import com.jwhisper.audio.AudioInputAgent;
import com.jwhisper.audio.AudioJob;
import com.jwhisper.audio.FfmpegLocator;
import com.jwhisper.audio.MicrophoneRecorder;
import com.jwhisper.deps.DependencyReport;
import com.jwhisper.export.OutputFormat;
import com.jwhisper.model.ModelCatalog;
import com.jwhisper.model.ModelDescriptor;
import com.jwhisper.model.ModelDownloadListener;
import com.jwhisper.model.ModelDownloadService;
import com.jwhisper.model.ModelDownloadState;
import com.jwhisper.model.ModelDownloadStatus;
import com.jwhisper.model.ModelManagerAgent;
import com.jwhisper.transcribe.TranscriptionAgent;
import com.jwhisper.transcribe.TranscriptionListener;
import com.jwhisper.transcribe.TranscriptionOptions;
import com.jwhisper.transcribe.TranscriptionResult;
import com.jwhisper.transcribe.TranscriptionTask;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.ButtonGroup;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.JToolBar;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;

public final class MainWindow extends JFrame {
    private static final String CUSTOM_LANGUAGE_SENTINEL = "__custom__";
    private static final Set<String> WHISPER_LANGUAGE_CODES = Set.of(
            "af", "am", "ar", "as", "az", "ba", "be", "bg", "bn", "bo",
            "br", "bs", "ca", "cs", "cy", "da", "de", "el", "en", "es",
            "et", "eu", "fa", "fi", "fo", "fr", "gl", "gu", "ha", "haw",
            "he", "hi", "hr", "ht", "hu", "hy", "id", "is", "it", "ja",
            "jw", "ka", "kk", "km", "kn", "ko", "la", "lb", "ln", "lo",
            "lt", "lv", "mg", "mi", "mk", "ml", "mn", "mr", "ms", "mt",
            "my", "ne", "nl", "nn", "no", "oc", "pa", "pl", "ps", "pt",
            "ro", "ru", "sa", "sd", "si", "sk", "sl", "sn", "so", "sq",
            "sr", "su", "sv", "sw", "ta", "te", "tg", "th", "tk", "tl",
            "tr", "tt", "uk", "ur", "uz", "vi", "yi", "yo", "yue", "zh"
    );

    private final ModelManagerAgent modelManagerAgent;
    private final ModelDownloadService downloadService;
    private final AudioInputAgent audioInputAgent;
    private final TranscriptionAgent transcriptionAgent;
    private final DependencyReport dependencyReport;
    private final Set<String> preloadStarted = new HashSet<>();
    private final ModelDownloadListener downloadListener = state -> SwingUtilities.invokeLater(() -> {
        refreshModels();
        handleDownloadState(state);
    });

    // Menu bar & items
    private JMenuItem menuOpenItem;
    private JMenuItem menuModelsItem;
    private JMenuItem menuSaveItem;
    private JMenuItem menuSaveBatchItem;
    private JMenuItem menuCopyItem;
    private JMenuItem menuClearItem;
    private final List<JMenuItem> menuFormatItems = new ArrayList<>();

    // Toolbar
    private final JButton openButton = new JButton("Open");
    private final JButton recordButton = new JButton("Record");
    private final JButton cancelButton = new JButton("Cancel");
    private final JComboBox<ModelComboItem> modelCombo = new JComboBox<>();
    private final JButton copyButton = new JButton("Copy");
    private final JButton saveButton = new JButton("Save .txt...");
    private final JButton saveAllButton = new JButton("Save each .txt...");
    private final JButton clearButton = new JButton("Clear");

    // Options
    private final JLabel taskLabel = new JLabel("Task");
    private final JComboBox<TranscriptionTask> taskCombo = new JComboBox<>(TranscriptionTask.values());
    private final JLabel languageLabel = new JLabel("Language");
    private final JComboBox<LanguageOption> languageCombo = new JComboBox<>();
    private final DefaultComboBoxModel<LanguageOption> languageComboModel = new DefaultComboBoxModel<>();
    private final JComboBox<BeamOption> beamCombo = new JComboBox<>(new BeamOption[]{
            new BeamOption(1, "Greedy (1×)"),
            new BeamOption(2, "Beam 2"),
            new BeamOption(3, "Beam 3"),
            new BeamOption(5, "Beam 5")
    });
    private final JCheckBox timestampsCheck = new JCheckBox("Timestamps", true);
    private final JCheckBox skipSilenceCheck = new JCheckBox("Skip silence");
    private final JLabel englishOnlyLabel =
            new JLabel("English only. Choose a multilingual model for other languages or translation.");
    private final JTextField promptField = new JTextField();
    private final JComboBox<OutputFormat> formatCombo = new JComboBox<>(OutputFormat.values());
    private final JPanel batchSelectorWrap = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
    private final JComboBox<BatchViewItem> batchViewCombo = new JComboBox<>();
    private final JButton reviewButton = new JButton("Review audio");

    // Transcript, review (segments + playback) and microphone
    private static final String EDITOR_CARD = "editor";
    private static final String REVIEW_CARD = "review";
    private final CardLayout transcriptViews = new CardLayout();
    private final JPanel transcriptStack = new JPanel(transcriptViews);
    private ReviewPanel reviewPanel;
    private boolean reviewing;
    private final MicrophoneRecorder recorder = new MicrophoneRecorder(
            Path.of(System.getProperty("user.home"), ".jwhisper", "recordings"));
    private JScrollPane transcriptScroll;
    private final PlaceholderTextArea transcriptArea = new PlaceholderTextArea(
            "Drop an audio or video file here, or press Open. Switch between TXT, SRT, VTT, and JSON anytime."
    );

    // Status bar
    private final JLabel statusLabel = new JLabel("Ready.");
    private final JLabel runtimeLabel;
    private final JProgressBar progressBar = new JProgressBar(0, 100);
    private StatusTone currentStatusTone = StatusTone.SUCCESS;

    // Active batch & result state (EDT-confined)
    private final BatchSession batch = new BatchSession();
    private long activeRunGeneration;
    private boolean transcribing;
    private boolean scanning;
    private boolean disposed;
    private boolean finishingRecording;
    /** A save chooser is open; scan results wait so the batch being saved cannot change under it. */
    private boolean saveDialogOpen;
    private Runnable deferredScan;
    private boolean userTimestampsPreference = true;
    private boolean hasUnsavedManualEdits;
    private boolean programmaticTextUpdate;
    private boolean suppressBatchComboEvent;
    private boolean suppressLanguagePrompt;
    private boolean languageLockedByEnglishModel;
    private LanguageOption previousLanguageSelection;

    public MainWindow(
            ModelManagerAgent modelManagerAgent,
            ModelDownloadService downloadService,
            AudioInputAgent audioInputAgent,
            TranscriptionAgent transcriptionAgent,
            DependencyReport dependencyReport
    ) {
        super("JWhisper");
        this.modelManagerAgent = modelManagerAgent;
        this.downloadService = downloadService;
        this.audioInputAgent = audioInputAgent;
        this.transcriptionAgent = transcriptionAgent;
        this.dependencyReport = dependencyReport;
        this.runtimeLabel = new JLabel(StatusText.runtimeBadge(transcriptionAgent.activeProviderDisplayName()));

        AppIcons.applyToWindow(this);
        populateLanguageOptions();

        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setContentPane(buildContent());
        setJMenuBar(buildMenuBar());

        modelCombo.setRenderer(new ModelComboRenderer());

        modelCombo.addActionListener(event -> handleModelSelection());
        languageCombo.addActionListener(event -> handleLanguageSelection());
        batchViewCombo.addActionListener(event -> {
            if (!suppressBatchComboEvent) {
                renderCompletedOutput();
            }
        });

        installTranscriptDocumentListener();
        installRootKeyBindings();

        downloadService.addListener(downloadListener);
        refreshModels();
        wireActions();
        setWorking(false);
        setMinimumSize(new Dimension(920, 520));
        setSize(new Dimension(980, 700));
        setLocationRelativeTo(null);
    }

    public void showStartupMessages() {
        if (dependencyReport.hasIssues()) {
            setStatus(dependencyReport.firstUserMessage(), StatusTone.WARNING);
            boolean ffmpegMissing = dependencyReport.firstUserMessage().startsWith("ffmpeg");
            Object[] options = ffmpegMissing ? new Object[]{"Locate ffmpeg...", "Not now"} : new Object[]{"OK"};
            int choice = JOptionPane.showOptionDialog(
                    this, dependencyReport.firstUserMessage(), "JWhisper", JOptionPane.DEFAULT_OPTION,
                    JOptionPane.WARNING_MESSAGE, AppIcons.hiDpiIcon(48), options, options[0]);
            if (ffmpegMissing && choice == 0) {
                locateFfmpeg();
            }
        }
        if (modelCombo.getItemCount() == 0) {
            startInitialTinySetup();
        }
    }

    private void locateFfmpeg() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Locate the ffmpeg executable");
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path selected = chooser.getSelectedFile().toPath();
        if (!selected.getFileName().toString().toLowerCase(Locale.ROOT).startsWith("ffmpeg")
                || !Files.isExecutable(selected)) {
            setStatus("That is not an ffmpeg executable.", StatusTone.WARNING);
            return;
        }
        setStatus("Checking ffmpeg...", StatusTone.ACCENT);
        // Starting the program can take a moment, so the probe stays off the event thread.
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return FfmpegLocator.responds(selected);
            }

            @Override
            protected void done() {
                try {
                    if (!get()) {
                        setStatus("That file did not run as ffmpeg. The previous setting is unchanged.", StatusTone.WARNING);
                        return;
                    }
                    FfmpegLocator locator = new FfmpegLocator();
                    locator.save(selected);
                    Path effective = locator.find().orElse(null);
                    if (effective != null && !effective.toAbsolutePath().normalize()
                            .equals(selected.toAbsolutePath().normalize())) {
                        setStatus("Saved, but the JWHISPER_FFMPEG setting takes precedence and uses " + effective + ".",
                                StatusTone.WARNING);
                        return;
                    }
                    dependencyReport.resolveFfmpeg();
                    setStatus("Using ffmpeg at " + selected, StatusTone.SUCCESS);
                } catch (IOException e) {
                    setStatus("Could not save the ffmpeg location.", StatusTone.WARNING);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    setStatus("Could not check that file.", StatusTone.WARNING);
                }
            }
        }.execute();
    }

    public void openModelManagerDialog() {
        if (transcribing) {
            setStatus("Wait for or cancel the active transcription before managing models.", StatusTone.WARNING);
            return;
        }
        ModelManagerDialog dialog = new ModelManagerDialog(
                this,
                modelManagerAgent,
                downloadService,
                this::refreshModels,
                transcriptionAgent::unloadModelSync
        );
        dialog.setVisible(true);
        refreshModels();
        updateDownloadProgress();
    }

    private JMenuBar buildMenuBar() {
        int shortcut = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        JMenuBar bar = new JMenuBar();

        JMenu fileMenu = menu("File", KeyEvent.VK_F);
        menuOpenItem = item("Open Audio / Video...", KeyStroke.getKeyStroke(KeyEvent.VK_O, shortcut), () -> {
            if (!transcribing) {
                chooseMediaFiles();
            }
        });
        menuSaveItem = item("Save Transcript...", KeyStroke.getKeyStroke(KeyEvent.VK_S, shortcut), this::saveTranscript);
        menuSaveBatchItem = item("Save All Batch Files...",
                KeyStroke.getKeyStroke(KeyEvent.VK_S, shortcut | InputEvent.SHIFT_DOWN_MASK), this::saveBatchToDirectory);
        fileMenu.add(menuOpenItem);
        fileMenu.addSeparator();
        fileMenu.add(menuSaveItem);
        fileMenu.add(menuSaveBatchItem);
        bar.add(fileMenu);

        JMenu editMenu = menu("Edit", KeyEvent.VK_E);
        menuCopyItem = item("Copy Full Transcript",
                KeyStroke.getKeyStroke(KeyEvent.VK_C, shortcut | InputEvent.SHIFT_DOWN_MASK), this::copyTranscript);
        menuClearItem = item("Clear Transcript", KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, shortcut),
                this::clearTranscript);
        editMenu.add(menuCopyItem);
        editMenu.add(menuClearItem);
        bar.add(editMenu);

        JMenu viewMenu = menu("View", KeyEvent.VK_V);
        addFormatMenuItem(viewMenu, "Plain Text (TXT)", OutputFormat.TXT, KeyEvent.VK_1, shortcut);
        addFormatMenuItem(viewMenu, "SubRip Subtitles (SRT)", OutputFormat.SRT, KeyEvent.VK_2, shortcut);
        addFormatMenuItem(viewMenu, "WebVTT Subtitles (VTT)", OutputFormat.VTT, KeyEvent.VK_3, shortcut);
        addFormatMenuItem(viewMenu, "Structured JSON", OutputFormat.JSON, KeyEvent.VK_4, shortcut);
        viewMenu.addSeparator();
        JMenu theme = new JMenu("Theme");
        ButtonGroup themes = new ButtonGroup();
        for (ThemeSupport.Mode mode : ThemeSupport.Mode.values()) {
            String label = mode.name().charAt(0) + mode.name().substring(1).toLowerCase(Locale.ROOT);
            JRadioButtonMenuItem choice = new JRadioButtonMenuItem(label, ThemeSupport.saved() == mode);
            choice.addActionListener(e -> {
                ThemeSupport.save(mode);
                applyTheme(mode);
            });
            themes.add(choice);
            theme.add(choice);
        }
        viewMenu.add(theme);
        bar.add(viewMenu);

        JMenu modelsMenu = menu("Models", KeyEvent.VK_M);
        menuModelsItem = item("Manage Whisper Models...",
                KeyStroke.getKeyStroke(KeyEvent.VK_COMMA, shortcut), this::openModelManagerDialog);
        modelsMenu.add(menuModelsItem);
        modelsMenu.add(item("Locate ffmpeg...", null, this::locateFfmpeg));
        bar.add(modelsMenu);
        return bar;
    }

    private static JMenu menu(String title, int mnemonic) {
        JMenu menu = new JMenu(title);
        menu.setMnemonic(mnemonic);
        return menu;
    }

    private static JMenuItem item(String text, KeyStroke accelerator, Runnable action) {
        JMenuItem item = new JMenuItem(text);
        item.setAccelerator(accelerator);
        item.addActionListener(e -> action.run());
        return item;
    }

    private static void applyTheme(ThemeSupport.Mode mode) {
        if (mode != ThemeSupport.Mode.SYSTEM) {
            ThemeSupport.apply(mode);
            return;
        }
        // Asking the OS can take a moment, so it stays off the event thread.
        Thread thread = new Thread(() -> {
            boolean dark = ThemeSupport.isDark(mode);
            SwingUtilities.invokeLater(() -> {
                if (ThemeSupport.saved() == mode) {
                    ThemeSupport.install(dark);
                }
            });
        }, "ThemeDetection");
        thread.setDaemon(true);
        thread.start();
    }

    private void addFormatMenuItem(JMenu menu, String label, OutputFormat format, int keyCode, int mask) {
        JMenuItem item = item(label, KeyStroke.getKeyStroke(keyCode, mask), () -> {
            if (!transcribing && formatCombo.isEnabled()) {
                formatCombo.setSelectedItem(format);
            }
        });
        menuFormatItems.add(item);
        menu.add(item);
    }

    private void installRootKeyBindings() {
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancelActiveWork");
        getRootPane().getActionMap().put("cancelActiveWork", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (cancelButton.isVisible() && cancelButton.isEnabled()) {
                    cancelButton.doClick();
                }
            }
        });
    }

    private void installTranscriptDocumentListener() {
        transcriptArea.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                onTranscriptTextModified();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                onTranscriptTextModified();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                onTranscriptTextModified();
            }
        });
    }

    private void onTranscriptTextModified() {
        updateActionButtons();
        if (programmaticTextUpdate || transcribing) {
            return;
        }
        if (batch.isEmpty() || formatCombo == null) {
            hasUnsavedManualEdits = !transcriptArea.getText().isBlank();
            return;
        }
        batch.edit(selectedView(), selectedFormat(), transcriptArea.getText(), timestampsCheck.isSelected());
        recomputeUnsavedManualEdits();
    }

    private void recomputeUnsavedManualEdits() {
        hasUnsavedManualEdits = batch.isEmpty()
                ? !transcriptArea.getText().isBlank()
                : batch.hasUnsavedEdits();
    }

    /** The batch item shown in the editor, or {@link BatchSession#COMBINED}. */
    private int selectedView() {
        BatchViewItem item = (BatchViewItem) batchViewCombo.getSelectedItem();
        if (item != null) {
            return item.index();
        }
        return batch.completed().size() == 1 ? 0 : BatchSession.COMBINED;
    }

    private void setProgrammaticText(String text) {
        programmaticTextUpdate = true;
        try {
            transcriptArea.setText(text);
        } finally {
            programmaticTextUpdate = false;
        }
        UndoSupport.clear(transcriptArea);
        updateActionButtons();
    }

    private JPanel buildContent() {
        JPanel north = new JPanel(new BorderLayout());
        north.add(buildToolBar(), BorderLayout.NORTH);
        north.add(buildOptions(), BorderLayout.CENTER);

        JPanel content = new JPanel(new BorderLayout());
        content.add(north, BorderLayout.NORTH);
        content.add(buildTranscript(), BorderLayout.CENTER);
        content.add(buildStatusBar(), BorderLayout.SOUTH);
        return content;
    }

    private JToolBar buildToolBar() {
        openButton.setToolTipText("Open audio or video files, or drop them on the window");
        recordButton.setToolTipText("Record from the microphone, then transcribe the recording");
        cancelButton.setToolTipText("Stop the current work (Esc)");
        cancelButton.setVisible(false);
        saveAllButton.setVisible(false);
        modelCombo.setPreferredSize(new Dimension(300, modelCombo.getPreferredSize().height));
        modelCombo.setMaximumSize(new Dimension(340, modelCombo.getPreferredSize().height));
        for (JButton button : List.of(openButton, recordButton, cancelButton, copyButton, saveButton, saveAllButton, clearButton)) {
            button.setFocusable(false);
        }

        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        bar.setBorder(new EmptyBorder(4, 6, 4, 6));
        bar.add(openButton);
        bar.add(recordButton);
        bar.add(cancelButton);
        bar.addSeparator();
        bar.add(new JLabel("Model "));
        bar.add(modelCombo);
        bar.add(Box.createHorizontalGlue());
        bar.add(copyButton);
        bar.add(saveButton);
        bar.add(saveAllButton);
        bar.add(clearButton);
        return bar;
    }

    private JPanel buildOptions() {
        taskCombo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean selected, boolean focused) {
                String text = value == TranscriptionTask.TRANSLATE ? "Translate → EN" : "Transcribe";
                return super.getListCellRendererComponent(list, text, index, selected, focused);
            }
        });
        taskCombo.setToolTipText("Transcribe in the spoken language or translate speech into English");
        taskLabel.setLabelFor(taskCombo);
        languageCombo.setModel(languageComboModel);
        languageLabel.setLabelFor(languageCombo);
        previousLanguageSelection = (LanguageOption) languageCombo.getSelectedItem();
        timestampsCheck.setToolTipText("Generate segment timestamps (required for SRT and VTT subtitles)");
        timestampsCheck.addActionListener(event -> {
            userTimestampsPreference = timestampsCheck.isSelected();
            if (!batch.isEmpty()) {
                renderCompletedOutput();
            }
        });
        skipSilenceCheck.setToolTipText("Detect speech first and skip long silent stretches");
        englishOnlyLabel.setVisible(false);
        beamCombo.setToolTipText("Decoding: greedy is fastest, wider beams can be more accurate");
        promptField.putClientProperty("JTextField.placeholderText",
                "Optional prompt or vocabulary hints (speaker names, acronyms, punctuation style)");
        promptField.getAccessibleContext().setAccessibleName("Prompt");
        formatCombo.setToolTipText("Output format");
        formatCombo.addActionListener(event -> {
            if (formatCombo.getSelectedItem() != null) {
                handleFormatChanged(selectedFormat());
            }
        });
        reviewButton.setVisible(false);
        reviewButton.setFocusable(false);
        reviewButton.addActionListener(event -> setReviewing(!reviewing));
        batchSelectorWrap.add(batchViewCombo);
        batchSelectorWrap.setVisible(false);

        JPanel choices = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        choices.add(taskLabel);
        choices.add(taskCombo);
        choices.add(englishOnlyLabel);
        choices.add(languageLabel);
        choices.add(languageCombo);
        choices.add(new JLabel("Decoding"));
        choices.add(beamCombo);
        choices.add(timestampsCheck);
        choices.add(skipSilenceCheck);

        JPanel prompt = new JPanel(new BorderLayout(8, 0));
        prompt.add(new JLabel("Prompt"), BorderLayout.WEST);
        prompt.add(promptField, BorderLayout.CENTER);
        JPanel view = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        view.add(batchSelectorWrap);
        view.add(reviewButton);
        view.add(new JLabel("Format"));
        view.add(formatCombo);
        prompt.add(view, BorderLayout.EAST);

        JPanel options = new JPanel(new BorderLayout(0, 6));
        options.setBorder(new EmptyBorder(2, 6, 8, 6));
        options.add(choices, BorderLayout.NORTH);
        options.add(prompt, BorderLayout.SOUTH);
        return options;
    }

    private JPanel buildTranscript() {
        transcriptArea.setEditable(true);
        transcriptArea.setBorder(new EmptyBorder(8, 10, 8, 10));
        updateEditorPresentation(OutputFormat.TXT);

        Border edges = BorderFactory.createMatteBorder(1, 0, 1, 0, new Color(128, 128, 128, 60));
        transcriptScroll = new JScrollPane(transcriptArea);
        transcriptScroll.setBorder(edges);
        reviewPanel = new ReviewPanel(message -> setStatus(message, StatusTone.WARNING));
        reviewPanel.setBorder(edges);
        transcriptStack.add(transcriptScroll, EDITOR_CARD);
        transcriptStack.add(reviewPanel, REVIEW_CARD);

        JPanel center = new JPanel(new BorderLayout());
        center.add(transcriptStack, BorderLayout.CENTER);
        return center;
    }

    private JPanel buildStatusBar() {
        progressBar.setPreferredSize(new Dimension(160, progressBar.getPreferredSize().height));
        progressBar.setVisible(false);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        right.add(progressBar);
        right.add(runtimeLabel);
        JPanel bar = new JPanel(new BorderLayout(12, 0));
        bar.setBorder(new EmptyBorder(5, 10, 5, 10));
        bar.add(statusLabel, BorderLayout.CENTER);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private OutputFormat selectedFormat() {
        return (OutputFormat) formatCombo.getSelectedItem();
    }

    private void wireActions() {
        openButton.addActionListener(event -> {
            if (!transcribing) {
                chooseMediaFiles();
            }
        });
        FileDrop.install(getRootPane(), this::handleDroppedPaths);
        FileDrop.install(transcriptArea, this::handleDroppedPaths);
        copyButton.addActionListener(event -> copyTranscript());
        clearButton.addActionListener(event -> clearTranscript());
        saveButton.addActionListener(event -> saveTranscript());
        saveAllButton.addActionListener(event -> saveBatchToDirectory());
        cancelButton.addActionListener(event -> handleCancelAction());
        recordButton.addActionListener(event -> toggleRecording());
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                attemptCloseWindow();
            }

            @Override
            public void windowClosed(WindowEvent event) {
                disposed = true;
                deferredScan = null;
                reviewPanel.release();
                if (recorder.isRecording()) {
                    try {
                        recorder.stop();
                    } catch (IOException | InterruptedException e) {
                        setStatus("Recording could not be saved.", StatusTone.WARNING);
                    }
                }
                downloadService.removeListener(downloadListener);
                downloadService.close();
                transcriptionAgent.close();
            }
        });
    }

    private void handleCancelAction() {
        if (transcribing) {
            activeRunGeneration++;
            batch.cancelPending();
            transcriptionAgent.cancel();
            setWorking(false);
            if (!batch.isEmpty()) {
                populateBatchSelector();
                renderCompletedOutput();
                setStatus("Canceled  ·  " + batch.completed().size() + " completed file(s) retained.", StatusTone.WARNING);
            } else {
                setStatus("Canceled.", StatusTone.WARNING);
            }
        } else if (!downloadService.activeDownloads().isEmpty()) {
            downloadService.cancelAllActive();
            updateDownloadProgress();
            setStatus("Model download canceled.", StatusTone.WARNING);
        }
    }

    public boolean confirmQuitRequested() {
        boolean downloadsRunning = !downloadService.activeDownloads().isEmpty();
        if (transcribing || downloadsRunning || hasUnsavedManualEdits) {
            String message;
            if (transcribing) {
                message = "A transcription is currently running. Stop it and close JWhisper?";
            } else if (downloadsRunning) {
                message = "A model download is currently running. Cancel the download and close JWhisper?";
            } else {
                message = "You have unsaved transcript edits. Discard edits and close JWhisper?";
            }
            if (hasUnsavedManualEdits && (transcribing || downloadsRunning)) {
                message += "\nUnsaved transcript edits will also be discarded.";
            }
            int choice = JOptionPane.showConfirmDialog(
                    this,
                    message,
                    "JWhisper",
                    JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.WARNING_MESSAGE,
                    AppIcons.hiDpiIcon(48)
            );
            if (choice != JOptionPane.OK_OPTION) {
                return false;
            }
            activeRunGeneration++;
            batch.cancelPending();
            transcriptionAgent.cancel();
            downloadService.cancelAllActive();
            hasUnsavedManualEdits = false;
        }
        dispose();
        return true;
    }

    private void attemptCloseWindow() {
        confirmQuitRequested();
    }

    private void populateLanguageOptions() {
        List<LanguageOption> presets = List.of(
                new LanguageOption(null, "Auto-detect"),
                new LanguageOption("en", "English (en)"),
                new LanguageOption("es", "Spanish (es)"),
                new LanguageOption("fr", "French (fr)"),
                new LanguageOption("de", "German (de)"),
                new LanguageOption("hi", "Hindi (hi)"),
                new LanguageOption("ja", "Japanese (ja)"),
                new LanguageOption("zh", "Chinese (zh)"),
                new LanguageOption("pt", "Portuguese (pt)"),
                new LanguageOption("ru", "Russian (ru)"),
                new LanguageOption("ar", "Arabic (ar)"),
                new LanguageOption("it", "Italian (it)"),
                new LanguageOption("ko", "Korean (ko)"),
                new LanguageOption("nl", "Dutch (nl)"),
                new LanguageOption("tr", "Turkish (tr)"),
                new LanguageOption("pl", "Polish (pl)"),
                new LanguageOption("sv", "Swedish (sv)"),
                new LanguageOption("uk", "Ukrainian (uk)"),
                new LanguageOption("vi", "Vietnamese (vi)"),
                new LanguageOption("id", "Indonesian (id)"),
                new LanguageOption(CUSTOM_LANGUAGE_SENTINEL, "Custom ISO code...")
        );
        presets.forEach(languageComboModel::addElement);
        languageComboModel.setSelectedItem(presets.get(0));
    }

    private void handleLanguageSelection() {
        if (suppressLanguagePrompt) {
            return;
        }
        Object selected = languageCombo.getSelectedItem();
        if (!(selected instanceof LanguageOption option)) {
            return;
        }
        if (!CUSTOM_LANGUAGE_SENTINEL.equals(option.code())) {
            previousLanguageSelection = option;
            return;
        }

        String input = (String) JOptionPane.showInputDialog(
                this,
                "Enter a Whisper ISO language code (for example: ta, bn, th, cs, el, he, yue):",
                "Custom Language — JWhisper",
                JOptionPane.PLAIN_MESSAGE,
                AppIcons.hiDpiIcon(48),
                null,
                ""
        );
        suppressLanguagePrompt = true;
        try {
            if (input == null || input.isBlank()) {
                revertLanguageSelection();
                return;
            }
            String normalized = input.trim().toLowerCase(Locale.ROOT);
            if (!WHISPER_LANGUAGE_CODES.contains(normalized)) {
                revertLanguageSelection();
                setStatus("Unsupported Whisper language code: '" + normalized + "'.", StatusTone.WARNING);
                JOptionPane.showMessageDialog(
                        this,
                        "'" + normalized + "' is not a supported Whisper ISO language code.\n"
                                + "Examples of valid codes: ta, bn, th, cs, el, he, fa, ur, yue.",
                        "Unsupported Language — JWhisper",
                        JOptionPane.WARNING_MESSAGE,
                        AppIcons.hiDpiIcon(48)
                );
                return;
            }
            for (int i = 0; i < languageComboModel.getSize(); i++) {
                LanguageOption existing = languageComboModel.getElementAt(i);
                if (normalized.equals(existing.code())) {
                    languageCombo.setSelectedIndex(i);
                    previousLanguageSelection = existing;
                    return;
                }
            }
            LanguageOption custom = new LanguageOption(normalized, "Custom (" + normalized + ")");
            int insertIndex = Math.max(0, languageComboModel.getSize() - 1);
            languageComboModel.insertElementAt(custom, insertIndex);
            languageCombo.setSelectedItem(custom);
            previousLanguageSelection = custom;
        } finally {
            suppressLanguagePrompt = false;
        }
    }

    private void revertLanguageSelection() {
        languageCombo.setSelectedItem(previousLanguageSelection != null
                ? previousLanguageSelection
                : languageComboModel.getElementAt(0));
    }

    private void handleFormatChanged(OutputFormat format) {
        if (format == OutputFormat.SRT || format == OutputFormat.VTT) {
            timestampsCheck.setSelected(true);
            timestampsCheck.setEnabled(false);
        } else {
            timestampsCheck.setSelected(userTimestampsPreference);
            timestampsCheck.setEnabled(!transcribing);
        }
        updateEditorPresentation(format);
        updateSaveLabels();
        setReviewing(false);
        if (!batch.isEmpty()) {
            renderCompletedOutput();
        }
    }

    private void updateSaveLabels() {
        String extension = "." + selectedFormat().extension() + "...";
        boolean many = batch.completed().size() > 1;
        String scope = !many ? "" : selectedView() == BatchSession.COMBINED ? "combined " : "this ";
        saveButton.setText("Save " + scope + extension);
        saveAllButton.setText("Save each " + extension);
    }

    private void updateEditorPresentation(OutputFormat format) {
        if (format == OutputFormat.TXT) {
            transcriptArea.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
            transcriptArea.setLineWrap(true);
            transcriptArea.setWrapStyleWord(true);
        } else {
            transcriptArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            transcriptArea.setLineWrap(false);
            transcriptArea.setWrapStyleWord(false);
        }
    }

    private void refreshModels() {
        String selectedId = selectedModelItem() == null ? null : selectedModelItem().descriptor().id();
        DefaultComboBoxModel<ModelComboItem> comboModel = new DefaultComboBoxModel<>();
        Set<String> added = new HashSet<>();
        modelManagerAgent.installedModels().forEach(descriptor -> {
            comboModel.addElement(new ModelComboItem(descriptor, null, true));
            added.add(descriptor.id());
        });
        for (ModelDownloadState state : downloadService.states()) {
            if (!added.contains(state.descriptor().id())
                    && state.status() != ModelDownloadStatus.SUCCEEDED
                    && state.status() != ModelDownloadStatus.CANCELED) {
                comboModel.addElement(new ModelComboItem(state.descriptor(), state, false));
                added.add(state.descriptor().id());
            }
        }
        modelCombo.setModel(comboModel);
        selectModel(comboModel, selectedId);
        boolean hasModels = comboModel.getSize() > 0;
        modelCombo.setEnabled(!transcribing && hasModels);
        syncModelCapabilities();
        if (!hasModels && downloadService.activeDownloads().isEmpty()) {
            setStatus("No models installed  ·  Use Models > Manage Whisper Models to install one.", StatusTone.WARNING);
        } else if (!dependencyReport.hasIssues() && !transcribing && downloadService.activeDownloads().isEmpty()) {
            if (batch.isEmpty() && currentStatusTone != StatusTone.WARNING) {
                setStatus("Ready.", StatusTone.SUCCESS);
            }
        }
    }

    private void syncModelCapabilities() {
        ModelComboItem item = selectedModelItem();
        boolean englishOnly = item != null && item.descriptor().isEnglishOnly();
        if (englishOnly) {
            if (!languageLockedByEnglishModel && languageCombo.getSelectedItem() instanceof LanguageOption currentOpt
                    && !CUSTOM_LANGUAGE_SENTINEL.equals(currentOpt.code())) {
                previousLanguageSelection = currentOpt;
            }
            languageLockedByEnglishModel = true;
            taskCombo.setSelectedItem(TranscriptionTask.TRANSCRIBE);
            taskCombo.setEnabled(false);
            taskCombo.setToolTipText("English-only (.en) model selected. Install medium, large-v3, or large-v3-turbo for translation.");

            suppressLanguagePrompt = true;
            try {
                for (int i = 0; i < languageComboModel.getSize(); i++) {
                    LanguageOption opt = languageComboModel.getElementAt(i);
                    if ("en".equals(opt.code())) {
                        languageCombo.setSelectedIndex(i);
                        break;
                    }
                }
            } finally {
                suppressLanguagePrompt = false;
            }
            languageCombo.setEnabled(false);
            showEnglishOnlyHint(true);
            languageCombo.setToolTipText("English-only (.en) model selected. Install a multilingual model for other languages.");
        } else {
            if (languageLockedByEnglishModel) {
                languageLockedByEnglishModel = false;
                suppressLanguagePrompt = true;
                try {
                    revertLanguageSelection();
                } finally {
                    suppressLanguagePrompt = false;
                }
            }
            showEnglishOnlyHint(false);
            taskCombo.setEnabled(!transcribing);
            taskCombo.setToolTipText("Transcribe in the spoken language or translate speech into English");
            languageCombo.setEnabled(!transcribing);
            languageCombo.setToolTipText("Select spoken language or leave on Auto-detect");
        }
    }

    private void showEnglishOnlyHint(boolean englishOnly) {
        englishOnlyLabel.setVisible(englishOnly);
        taskCombo.setVisible(!englishOnly);
        languageLabel.setVisible(!englishOnly);
        languageCombo.setVisible(!englishOnly);
    }

    private void startInitialTinySetup() {
        ModelDescriptor tinyModel = ModelCatalog.find("tiny.en").orElse(null);
        if (tinyModel == null || modelManagerAgent.isInstalled(tinyModel)) {
            refreshModels();
            return;
        }

        setStatus("Setting up tiny.en...", StatusTone.ACCENT);
        downloadService.startDownload(tinyModel);
        updateDownloadProgress();
    }

    private void chooseMediaFiles() {
        if (transcribing) {
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Choose audio, video, or folder");
        chooser.setMultiSelectionEnabled(true);
        chooser.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
        String[] extensions = AudioInputAgent.supportedExtensionList().toArray(String[]::new);
        chooser.setFileFilter(new FileNameExtensionFilter(
                "Audio & video media (" + String.join(", ", extensions) + ")",
                extensions
        ));
        int choice = chooser.showOpenDialog(this);
        if (choice == JFileChooser.APPROVE_OPTION) {
            File[] selected = chooser.getSelectedFiles();
            if (selected != null && selected.length > 0) {
                List<Path> paths = new ArrayList<>(selected.length);
                for (File file : selected) {
                    paths.add(file.toPath());
                }
                handleDroppedPaths(paths);
            } else if (chooser.getSelectedFile() != null) {
                handleDroppedPaths(List.of(chooser.getSelectedFile().toPath()));
            }
        }
    }

    private void handleDroppedPaths(List<Path> paths) {
        if (transcribing || scanning || finishingRecording || recorder.isRecording()) {
            return;
        }
        scanning = true;
        openButton.setEnabled(false);
        setStatus("Scanning...", StatusTone.ACCENT);
        // Walking a large folder can take seconds, so it stays off the event thread.
        new SwingWorker<AudioInputAgent.BatchSelection, Void>() {
            @Override
            protected AudioInputAgent.BatchSelection doInBackground() {
                return audioInputAgent.collectMedia(paths);
            }

            @Override
            protected void done() {
                if (disposed) {
                    return;
                }
                scanning = false;
                openButton.setEnabled(!transcribing);
                Runnable apply = () -> {
                    try {
                        startSelection(get());
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } catch (ExecutionException e) {
                        setStatus("Could not read those files.", StatusTone.WARNING);
                    }
                };
                if (saveDialogOpen) {
                    deferredScan = apply;
                } else {
                    apply.run();
                }
            }
        }.execute();
    }

    private void startSelection(AudioInputAgent.BatchSelection selection) {
        if (!selection.hasJobs()) {
            String message = selection.skipped().isEmpty()
                    ? "Unsupported media file. Try an audio or video file."
                    : selection.skipped().get(0);
            setStatus(message, StatusTone.WARNING);
            JOptionPane.showMessageDialog(this, message, "JWhisper", JOptionPane.WARNING_MESSAGE, AppIcons.hiDpiIcon(48));
            return;
        }
        startBatchTranscription(selection.jobs(), selection.skipped());
    }

    private void toggleRecording() {
        if (!recorder.isRecording()) {
            if (transcribing || scanning) {
                return;
            }
            try {
                reviewPanel.release();
                recorder.start();
                recordButton.setText("Stop");
                openButton.setEnabled(false);
                setStatus("Recording... press Stop to transcribe.", StatusTone.ACCENT);
            } catch (Exception e) {
                setStatus("Could not record: " + e.getMessage(), StatusTone.WARNING);
            }
            return;
        }
        recordButton.setEnabled(false);
        finishingRecording = true; // no other media may start until this recording has been submitted
        setStatus("Finishing the recording...", StatusTone.ACCENT);
        // Closing the WAV can take a moment; do it off the event thread and only hand over a finished file.
        new SwingWorker<Path, Void>() {
            @Override
            protected Path doInBackground() throws Exception {
                return recorder.stop();
            }

            @Override
            protected void done() {
                finishingRecording = false;
                if (disposed) {
                    return;
                }
                recordButton.setText("Record");
                recordButton.setEnabled(true);
                openButton.setEnabled(true);
                try {
                    handleDroppedPaths(List.of(get()));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    setStatus("Recording was interrupted and not transcribed.", StatusTone.WARNING);
                } catch (ExecutionException e) {
                    setStatus("Recording could not be saved: " + unwrap(e).getMessage(), StatusTone.WARNING);
                }
            }
        }.execute();
    }

    private void startBatchTranscription(List<AudioJob> jobs, List<String> skippedWarnings) {
        ModelComboItem selectedItem = selectedModelItem();
        if (selectedItem == null) {
            int choice = JOptionPane.showOptionDialog(
                    this,
                    "No Whisper models are installed yet.",
                    "JWhisper",
                    JOptionPane.DEFAULT_OPTION,
                    JOptionPane.INFORMATION_MESSAGE,
                    AppIcons.hiDpiIcon(48),
                    new Object[]{"Download a model...", "Not now"},
                    "Download a model..."
            );
            if (choice == 0) {
                openModelManagerDialog();
            }
            return;
        }
        if (!selectedItem.ready()) {
            String message = selectedItem.state() != null && selectedItem.state().isActive()
                    ? selectedItem.descriptor().displayName() + " is still downloading."
                    : "That model is not ready yet.";
            setStatus(message, StatusTone.WARNING);
            JOptionPane.showMessageDialog(this, message, "JWhisper", JOptionPane.INFORMATION_MESSAGE, AppIcons.hiDpiIcon(48));
            updateDownloadProgress();
            return;
        }

        if (hasUnsavedManualEdits) {
            int choice = JOptionPane.showConfirmDialog(
                    this,
                    "You have unsaved transcript edits. Discard edits and transcribe the new file(s)?",
                    "JWhisper",
                    JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.WARNING_MESSAGE,
                    AppIcons.hiDpiIcon(48)
            );
            if (choice != JOptionPane.OK_OPTION) {
                return;
            }
        }

        activeRunGeneration++;
        long runGen = activeRunGeneration;

        setReviewing(false);
        reviewPanel.release();
        batch.start(jobs);
        hasUnsavedManualEdits = false;

        batchSelectorWrap.setVisible(false);
        saveAllButton.setVisible(false);
        setProgrammaticText("");

        if (!skippedWarnings.isEmpty()) {
            setStatus("Queued " + jobs.size() + " media file(s) (" + skippedWarnings.size() + " unsupported skipped).",
                    StatusTone.ACCENT);
        }
        setWorking(true);
        runNextBatchJob(selectedItem.descriptor(), buildCurrentTranscriptionOptions(), runGen);
    }

    private TranscriptionOptions buildCurrentTranscriptionOptions() {
        ModelComboItem modelItem = selectedModelItem();
        boolean englishOnly = modelItem != null && modelItem.descriptor().isEnglishOnly();

        LanguageOption langOption = (LanguageOption) languageCombo.getSelectedItem();
        String language = englishOnly ? "en" : (langOption == null ? null : langOption.code());
        if (CUSTOM_LANGUAGE_SENTINEL.equals(language)) {
            language = null;
        }

        TranscriptionTask task = englishOnly ? TranscriptionTask.TRANSCRIBE : ((TranscriptionTask) taskCombo.getSelectedItem());
        BeamOption beamOption = (BeamOption) beamCombo.getSelectedItem();
        int beamSize = beamOption == null ? 1 : beamOption.beamSize();

        OutputFormat format = selectedFormat();
        boolean timestamps = timestampsCheck.isSelected() || format == OutputFormat.SRT || format == OutputFormat.VTT;
        String prompt = promptField.getText();

        return TranscriptionOptions.defaults()
                .withLanguage(language)
                .withTask(task)
                .withBeamSize(beamSize)
                .withTimestamps(timestamps)
                .withInitialPrompt(prompt)
                .withSkipSilence(skipSilenceCheck.isSelected());
    }

    private void runNextBatchJob(ModelDescriptor model, TranscriptionOptions options, long runGen) {
        if (runGen != activeRunGeneration) {
            return;
        }
        AudioJob nextJob = batch.next().orElse(null);
        if (nextJob == null) {
            finishBatchRun();
            return;
        }
        setProgrammaticText("");

        String prefix = batch.total() > 1
                ? "[" + batch.position() + "/" + batch.total() + "] " + nextJob.file().getFileName() + "  ·  "
                : "";
        setStatus(prefix + "Preparing audio...", StatusTone.ACCENT);

        transcriptionAgent.transcribeResult(nextJob, model, options, new SwingTranscriptionListener(prefix, runGen))
                .whenComplete((result, throwable) -> SwingUtilities.invokeLater(() -> {
                    if (runGen != activeRunGeneration) {
                        return;
                    }
                    if (throwable == null) {
                        batch.complete(nextJob.file(), result, options.timestamps());
                    } else {
                        String message = unwrap(throwable).getMessage();
                        if (batch.total() == 1 || "Canceled.".equals(message)) {
                            batch.cancelPending();
                            setWorking(false);
                            if (!batch.isEmpty()) {
                                populateBatchSelector();
                                renderCompletedOutput();
                            }
                            handleTranscriptionError(throwable);
                            return;
                        }
                        // One bad file must not cost the rest of the batch.
                        batch.fail(nextJob.file(), message == null ? "Something went wrong." : message);
                    }
                    progressBar.setValue((int) Math.round(batch.position() * 100.0 / batch.total()));
                    runNextBatchJob(model, options, runGen);
                }));
    }

    private void finishBatchRun() {
        setWorking(false);
        List<BatchSession.Item> completed = batch.completed();
        if (!completed.isEmpty()) {
            String actualProvider = completed.get(completed.size() - 1).result().provider();
            runtimeLabel.setText(StatusText.runtimeBadge(actualProvider));
        }
        populateBatchSelector();
        renderCompletedOutput();
        if (!batch.failures().isEmpty()) {
            reportFailures();
        } else if (completed.size() == 1) {
            TranscriptionResult single = completed.get(0).result();
            if (single.text().isBlank()) {
                setStatus("No speech detected  ·  " + StatusText.metrics(single), StatusTone.MUTED);
            } else if (!warnIfTimedSubtitlesLackTimestamps()) {
                setStatus("Done  ·  " + StatusText.metrics(single), StatusTone.SUCCESS);
            }
        } else if (completed.size() > 1 && !warnIfTimedSubtitlesLackTimestamps()) {
            double audio = completed.stream().filter(item -> item.result().timings() != null)
                    .mapToDouble(item -> item.result().timings().audioSeconds()).sum();
            long millis = completed.stream().filter(item -> item.result().timings() != null)
                    .mapToLong(item -> item.result().timings().totalMillis()).sum();
            setStatus("Batch complete  ·  " + completed.size() + " files, " + StatusText.speed(audio, millis),
                    StatusTone.SUCCESS);
        }
    }

    private void reportFailures() {
        String summary = batch.completed().size() + " of " + batch.total() + " files transcribed, "
                + batch.failures().size() + " failed.";
        setStatus(summary, StatusTone.WARNING);
        StringBuilder details = new StringBuilder(summary);
        batch.failures().stream().limit(10).forEach(failure -> details.append('\n')
                .append(failure.source().getFileName()).append(": ").append(failure.message()));
        if (batch.failures().size() > 10) {
            details.append("\n...and ").append(batch.failures().size() - 10).append(" more.");
        }
        JOptionPane.showMessageDialog(this, details.toString(), "JWhisper",
                JOptionPane.WARNING_MESSAGE, AppIcons.hiDpiIcon(48));
    }

    private boolean warnIfTimedSubtitlesLackTimestamps() {
        OutputFormat format = selectedFormat();
        if (format != OutputFormat.SRT && format != OutputFormat.VTT) {
            return false;
        }
        boolean anyMissing = batch.completed().stream().anyMatch(item -> !item.timestampsCaptured());
        if (anyMissing) {
            setStatus("Timestamps were disabled during transcription — enable Timestamps and re-transcribe for timed cues.",
                    StatusTone.WARNING);
            return true;
        }
        return false;
    }

    private void populateBatchSelector() {
        suppressBatchComboEvent = true;
        try {
            DefaultComboBoxModel<BatchViewItem> model = new DefaultComboBoxModel<>();
            List<BatchSession.Item> completed = batch.completed();
            if (completed.size() > 1) {
                for (int i = 0; i < completed.size(); i++) {
                    Path file = completed.get(i).sourceFile();
                    model.addElement(new BatchViewItem(i, (i + 1) + ". " + file.getFileName()));
                }
                model.addElement(new BatchViewItem(BatchSession.COMBINED, "All files (" + completed.size() + " combined)"));
                batchViewCombo.setModel(model);
                batchViewCombo.setSelectedIndex(0);
                batchSelectorWrap.setVisible(true);
                saveAllButton.setVisible(true);
            } else {
                batchViewCombo.setModel(model);
                batchSelectorWrap.setVisible(false);
                saveAllButton.setVisible(false);
            }
        } finally {
            suppressBatchComboEvent = false;
        }
        updateSaveLabels();
    }

    private void renderCompletedOutput() {
        if (batch.isEmpty()) {
            updateActionButtons();
            return;
        }
        setProgrammaticText(batch.text(selectedView(), selectedFormat(), timestampsCheck.isSelected()));
        recomputeUnsavedManualEdits();
        transcriptArea.setCaretPosition(0);
        updateSaveLabels();
        if (reviewing) {
            showReview();
        }
        warnIfTimedSubtitlesLackTimestamps();
        updateActionButtons();
    }

    private void setReviewing(boolean review) {
        reviewing = review && !batch.isEmpty() && selectedView() != BatchSession.COMBINED;
        reviewButton.setText(reviewing ? "Back to text" : "Review audio");
        if (reviewing) {
            showReview();
        }
        if (!reviewing) {
            // Hiding the card must not leave audio playing or a decode running behind it.
            reviewPanel.release();
        }
        transcriptViews.show(transcriptStack, reviewing ? REVIEW_CARD : EDITOR_CARD);
    }

    private void showReview() {
        int view = selectedView();
        if (view == BatchSession.COMBINED) {
            setReviewing(false);
            return;
        }
        BatchSession.Item item = batch.completed().get(view);
        reviewPanel.show(item.sourceFile(), item.result().segments());
    }

    private void handleTranscriptionError(Throwable throwable) {
        Throwable cause = unwrap(throwable);
        String message = cause.getMessage();
        if ("Canceled.".equals(message)) {
            setStatus("Canceled.", StatusTone.WARNING);
            return;
        }
        if (message == null || message.isBlank()) {
            message = "Something went wrong. Try another file.";
        }
        setStatus(message.lines().findFirst().orElse("Something went wrong. Try another file."), StatusTone.WARNING);
        JOptionPane.showMessageDialog(this, message, "JWhisper", JOptionPane.ERROR_MESSAGE, AppIcons.hiDpiIcon(48));
    }

    private Throwable unwrap(Throwable throwable) {
        Throwable current = throwable;
        while (current instanceof CompletionException && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    private void setWorking(boolean working) {
        transcribing = working;
        setControlsBusy(working);
        progressBar.setVisible(working);
        cancelButton.setVisible(working);
        if (working) {
            progressBar.setValue(0);
        }
        updateActionButtons();
        if (!working) {
            updateDownloadProgress();
        }
    }

    private void updateActionButtons() {
        boolean hasText = !transcriptArea.getText().isBlank();
        boolean canCopy = !transcribing && hasText;
        boolean canClear = !transcribing && (hasText || !batch.isEmpty());
        boolean canSave = !transcribing && hasText;
        boolean canSaveBatch = !transcribing && batch.completed().size() > 1;
        reviewButton.setVisible(!transcribing && !batch.isEmpty() && selectedView() != BatchSession.COMBINED);

        copyButton.setEnabled(canCopy);
        clearButton.setEnabled(canClear);
        saveButton.setEnabled(canSave);
        saveAllButton.setEnabled(canSaveBatch);

        if (menuOpenItem != null) {
            menuOpenItem.setEnabled(!transcribing);
            menuModelsItem.setEnabled(!transcribing);
            menuSaveItem.setEnabled(canSave);
            menuSaveBatchItem.setEnabled(canSaveBatch);
            menuCopyItem.setEnabled(canCopy);
            menuClearItem.setEnabled(canClear);
            for (JMenuItem fmtItem : menuFormatItems) {
                fmtItem.setEnabled(!transcribing);
            }
        }
    }

    private void setControlsBusy(boolean busy) {
        openButton.setEnabled(!busy);
        modelCombo.setEnabled(!busy && modelCombo.getItemCount() > 0);
        beamCombo.setEnabled(!busy);
        promptField.setEnabled(!busy);
        OutputFormat format = selectedFormat();
        timestampsCheck.setEnabled(!busy && format != OutputFormat.SRT && format != OutputFormat.VTT);
        skipSilenceCheck.setEnabled(!busy);
        recordButton.setEnabled(!busy);
        formatCombo.setEnabled(!busy);
        transcriptArea.setEditable(!busy);
        batchViewCombo.setEnabled(!busy);
        syncModelCapabilities();
    }

    private void handleDownloadState(ModelDownloadState state) {
        if (state.status() == ModelDownloadStatus.SUCCEEDED) {
            setStatus(state.message(), StatusTone.SUCCESS);
            preloadIfUseful(state.descriptor());
        } else if (state.status() == ModelDownloadStatus.FAILED) {
            progressBar.setVisible(false);
            setStatus(state.descriptor().displayName() + ": " + state.errorMessage(), StatusTone.WARNING);
        } else if (state.status() == ModelDownloadStatus.CANCELED) {
            progressBar.setVisible(false);
            setStatus("Canceled " + state.descriptor().displayName() + " download.", StatusTone.WARNING);
        }
        updateDownloadProgress();
    }

    private void updateDownloadProgress() {
        if (transcribing) {
            return;
        }
        List<ModelDownloadState> active = downloadService.activeDownloads();
        if (active.isEmpty()) {
            progressBar.setVisible(false);
            cancelButton.setVisible(false);
            return;
        }
        ModelDownloadState state = active.get(0);
        progressBar.setVisible(true);
        progressBar.setValue(state.percent());
        cancelButton.setVisible(true);
        cancelButton.setEnabled(true);
        setStatus("Downloading " + state.descriptor().displayName() + " (" + state.percent() + "%)  ·  " + state.message(),
                StatusTone.ACCENT);
    }

    private void preloadIfUseful(ModelDescriptor descriptor) {
        if (preloadStarted.add(descriptor.id())) {
            transcriptionAgent.preload(descriptor);
        }
    }

    private void handleModelSelection() {
        syncModelCapabilities();
        ModelComboItem item = selectedModelItem();
        if (item != null && !item.ready()) {
            if (item.state() != null && item.state().isActive()) {
                setStatus(item.descriptor().displayName() + " is still downloading.", StatusTone.WARNING);
            } else if (item.state() != null && item.state().status() == ModelDownloadStatus.FAILED) {
                setStatus(item.descriptor().displayName() + ": " + item.state().errorMessage(), StatusTone.WARNING);
            }
        }
    }

    private ModelComboItem selectedModelItem() {
        Object selected = modelCombo.getSelectedItem();
        return selected instanceof ModelComboItem item ? item : null;
    }

    private void selectModel(DefaultComboBoxModel<ModelComboItem> comboModel, String preferredId) {
        String idToSelect = preferredId;
        if (idToSelect == null) {
            idToSelect = modelManagerAgent.defaultModel().map(ModelDescriptor::id).orElse(null);
        }
        if (idToSelect != null) {
            for (int i = 0; i < comboModel.getSize(); i++) {
                if (comboModel.getElementAt(i).descriptor().id().equals(idToSelect)) {
                    modelCombo.setSelectedIndex(i);
                    return;
                }
            }
        }
        if (comboModel.getSize() > 0) {
            modelCombo.setSelectedIndex(0);
        }
    }

    private void copyTranscript() {
        String text = transcriptArea.getText();
        if (text.isBlank()) {
            return;
        }
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
        setStatus("Copied " + selectedFormat().name() + " output to clipboard.", StatusTone.SUCCESS);
    }

    private void clearTranscript() {
        if (transcribing) {
            return;
        }
        activeRunGeneration++;
        setReviewing(false);
        reviewPanel.release();
        batch.clear();
        hasUnsavedManualEdits = false;
        batchSelectorWrap.setVisible(false);
        saveAllButton.setVisible(false);
        setProgrammaticText("");
        setStatus("Ready.", StatusTone.SUCCESS);
        updateActionButtons();
    }

    private void saveTranscript() {
        withSaveDialog(this::saveTranscriptNow);
    }

    private void saveBatchToDirectory() {
        withSaveDialog(this::saveBatchToDirectoryNow);
    }

    private void withSaveDialog(Runnable save) {
        saveDialogOpen = true;
        try {
            save.run();
        } finally {
            saveDialogOpen = false;
            Runnable pending = deferredScan;
            deferredScan = null;
            if (pending != null && !disposed) {
                SwingUtilities.invokeLater(pending);
            }
        }
    }

    private void saveTranscriptNow() {
        String text = transcriptArea.getText();
        if (text.isBlank() || transcribing) {
            return;
        }
        OutputFormat format = selectedFormat();
        File suggestedFile = suggestedSingleOutputFile(format);

        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Save " + format.name() + " transcript");
        if (suggestedFile.getParentFile() != null && suggestedFile.getParentFile().isDirectory()) {
            chooser.setCurrentDirectory(suggestedFile.getParentFile());
        }
        chooser.setSelectedFile(suggestedFile);
        chooser.setFileFilter(new FileNameExtensionFilter(
                format.name() + " (*." + format.extension() + ")",
                format.extension()
        ));

        int choice = chooser.showSaveDialog(this);
        if (choice != JFileChooser.APPROVE_OPTION || chooser.getSelectedFile() == null) {
            return;
        }
        Path target = TranscriptFiles.withExtension(chooser.getSelectedFile().toPath(), format);
        if (Files.exists(target)) {
            int overwrite = JOptionPane.showConfirmDialog(
                    this,
                    "Overwrite existing file " + target.getFileName() + "?",
                    "JWhisper",
                    JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.WARNING_MESSAGE,
                    AppIcons.hiDpiIcon(48)
            );
            if (overwrite != JOptionPane.OK_OPTION) {
                return;
            }
        }
        try {
            String outputContent = text.endsWith("\n") ? text : text + System.lineSeparator();
            Files.writeString(target, outputContent, StandardCharsets.UTF_8);
            if (!batch.isEmpty()) {
                batch.markSaved(selectedView(), format, text);
                recomputeUnsavedManualEdits();
            } else {
                hasUnsavedManualEdits = false;
            }
            setStatus("Saved to " + target.toAbsolutePath().normalize(), StatusTone.SUCCESS);
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Could not save file. Check folder permissions and try again.",
                    "JWhisper", JOptionPane.ERROR_MESSAGE, AppIcons.hiDpiIcon(48));
        }
    }

    private void saveBatchToDirectoryNow() {
        if (batch.isEmpty() || transcribing) {
            return;
        }
        OutputFormat format = selectedFormat();
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Choose folder for batch ." + format.extension() + " files");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        Path firstParent = batch.completed().get(0).sourceFile().getParent();
        if (firstParent != null && Files.isDirectory(firstParent)) {
            chooser.setCurrentDirectory(firstParent.toFile());
        }
        int choice = chooser.showSaveDialog(this);
        if (choice != JFileChooser.APPROVE_OPTION || chooser.getSelectedFile() == null) {
            return;
        }
        Path dir = chooser.getSelectedFile().toPath();
        try {
            Files.createDirectories(dir);
            List<BatchSession.Item> completed = batch.completed();
            for (int i = 0; i < completed.size(); i++) {
                String edited = batch.editedText(i, format).orElse(null);
                String rendered = edited == null
                        ? batch.export(i, format, timestampsCheck.isSelected())
                        : edited.endsWith("\n") ? edited : edited + System.lineSeparator();
                TranscriptFiles.writeNew(dir, TranscriptFiles.stem(completed.get(i).sourceFile()), format, rendered);
                if (edited != null) {
                    batch.markSaved(i, format, edited);
                }
            }
            recomputeUnsavedManualEdits();
            setStatus("Saved " + completed.size() + " ." + format.extension() + " files to " + dir.toAbsolutePath().normalize(),
                    StatusTone.SUCCESS);
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Could not write batch files. Check folder permissions.",
                    "JWhisper", JOptionPane.ERROR_MESSAGE, AppIcons.hiDpiIcon(48));
        }
    }

    private File suggestedSingleOutputFile(OutputFormat format) {
        if (batch.isEmpty()) {
            return new File("transcript." + format.extension());
        }
        int view = selectedView();
        boolean combined = view == BatchSession.COMBINED;
        Path source = batch.completed().get(combined ? 0 : view).sourceFile();
        String name = (combined ? "batch-transcripts" : TranscriptFiles.stem(source)) + "." + format.extension();
        Path parent = source.getParent();
        return parent == null ? new File(name) : parent.resolve(name).toFile();
    }

    private void setStatus(String message, StatusTone tone) {
        currentStatusTone = tone;
        statusLabel.setText(message);
        statusLabel.setToolTipText(message);
        statusLabel.setForeground(tone == StatusTone.WARNING
                ? ThemeSupport.warning()
                : UIManager.getColor("Label.foreground"));
    }

    private enum StatusTone {
        SUCCESS,
        ACCENT,
        WARNING,
        MUTED
    }

    private final class SwingTranscriptionListener implements TranscriptionListener {
        private final String prefix;
        private final long runGen;

        private SwingTranscriptionListener(String prefix, long runGen) {
            this.prefix = prefix;
            this.runGen = runGen;
        }

        @Override
        public void onStatus(String message) {
            SwingUtilities.invokeLater(() -> {
                if (runGen == activeRunGeneration) {
                    setStatus(prefix + message, StatusTone.ACCENT);
                }
            });
        }

        @Override
        public void onProgress(double fraction) {
            SwingUtilities.invokeLater(() -> {
                if (runGen != activeRunGeneration) {
                    return;
                }
                progressBar.setValue((int) Math.round(batch.overallProgress(fraction) * 100.0));
            });
        }

        @Override
        public void onTranscriptChunk(String text) {
            SwingUtilities.invokeLater(() -> {
                if (runGen != activeRunGeneration || text == null || text.isBlank()) {
                    return;
                }
                programmaticTextUpdate = true;
                try {
                    if (!transcriptArea.getText().isBlank()) {
                        transcriptArea.append(System.lineSeparator());
                    }
                    transcriptArea.append(text);
                } finally {
                    programmaticTextUpdate = false;
                }
            });
        }
    }

    private record LanguageOption(String code, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record BeamOption(int beamSize, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record BatchViewItem(int index, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record ModelComboItem(ModelDescriptor descriptor, ModelDownloadState state, boolean ready) {
        @Override
        public String toString() {
            String scope = descriptor.isMultilingual() ? "Multilingual" : "English";
            if (ready) {
                return descriptor.displayName() + "  ·  " + scope + " (" + descriptor.formattedSize() + ")";
            }
            if (state != null && state.isActive()) {
                return descriptor.displayName() + " (downloading " + state.percent() + "%)";
            }
            if (state != null && state.status() == ModelDownloadStatus.FAILED) {
                return descriptor.displayName() + " (download failed)";
            }
            return descriptor.displayName() + " (not ready)";
        }
    }

    private final class ModelComboRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(
                JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof ModelComboItem item && !item.ready() && !isSelected) {
                label.setForeground(UIManager.getColor("Label.disabledForeground"));
            }
            return label;
        }
    }
}
