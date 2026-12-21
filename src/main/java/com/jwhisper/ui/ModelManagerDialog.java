package com.jwhisper.ui;

import com.jwhisper.model.ModelDescriptor;
import com.jwhisper.model.ModelDownloadListener;
import com.jwhisper.model.ModelDownloadService;
import com.jwhisper.model.ModelDownloadState;
import com.jwhisper.model.ModelDownloadStatus;
import com.jwhisper.model.ModelManagerAgent;

import javax.swing.Box;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JToolBar;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public final class ModelManagerDialog extends JDialog {
    private final ModelManagerAgent modelManagerAgent;
    private final ModelDownloadService downloadService;
    private final Runnable onModelsChanged;
    private final Consumer<ModelDescriptor> beforeDeleteModel;
    private final ModelDownloadListener downloadListener;

    private final DefaultListModel<ModelDescriptor> installedListModel = new DefaultListModel<>();
    private final JList<ModelDescriptor> installedList = new JList<>(installedListModel);
    private final JComboBox<ModelDescriptor> availableCombo = new JComboBox<>();

    private final JLabel statusLabel = new JLabel("Ready.");
    private final JProgressBar progressBar = new JProgressBar(0, 100);

    private final JButton downloadButton = new JButton("Download model");
    private final JButton cancelDownloadButton = new JButton("Cancel download");
    private final JButton defaultButton = new JButton("Set default");
    private final JButton deleteButton = new JButton("Delete");
    private final JButton closeButton = new JButton("Close");
    private String defaultModelId;
    private boolean statusStickyResult;
    private boolean deletingModel;

    public ModelManagerDialog(
            Frame owner,
            ModelManagerAgent modelManagerAgent,
            ModelDownloadService downloadService,
            Runnable onModelsChanged
    ) {
        this(owner, modelManagerAgent, downloadService, onModelsChanged, descriptor -> {});
    }

    public ModelManagerDialog(
            Frame owner,
            ModelManagerAgent modelManagerAgent,
            ModelDownloadService downloadService,
            Runnable onModelsChanged,
            Consumer<ModelDescriptor> beforeDeleteModel
    ) {
        super(owner, "Whisper Models — JWhisper", true);
        this.modelManagerAgent = modelManagerAgent;
        this.downloadService = downloadService;
        this.onModelsChanged = onModelsChanged;
        this.beforeDeleteModel = beforeDeleteModel == null ? (descriptor -> {}) : beforeDeleteModel;
        this.downloadListener = state -> SwingUtilities.invokeLater(() -> handleDownloadUpdate(state));

        AppIcons.applyToWindow(this);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setContentPane(buildContent());
        installKeyboardShortcuts();
        refreshModels();
        selectFirstUninstalledCatalogModel();
        updateDownloadProgress();
        updateButtons();

        pack();
        setMinimumSize(new Dimension(620, 380));
        setSize(new Dimension(760, 460));
        setLocationRelativeTo(owner);
        downloadService.addListener(downloadListener);
    }

    private JPanel buildContent() {
        installedList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        installedList.setCellRenderer(new InstalledModelRenderer());
        installedList.addListSelectionListener(event -> updateButtons());
        installedList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2) {
                    ModelDescriptor sel = installedList.getSelectedValue();
                    if (sel != null && !sel.id().equals(defaultModelId)) {
                        setDefaultModel();
                    }
                }
            }
        });

        DefaultComboBoxModel<ModelDescriptor> availableModel = new DefaultComboBoxModel<>();
        modelManagerAgent.availableModels().forEach(availableModel::addElement);
        availableCombo.setModel(availableModel);
        availableCombo.setRenderer(new CatalogComboRenderer());
        availableCombo.addActionListener(event -> updateButtons());
        cancelDownloadButton.setVisible(false);
        progressBar.setVisible(false);
        for (JButton button : List.of(downloadButton, cancelDownloadButton, defaultButton, deleteButton, closeButton)) {
            button.setFocusable(false);
        }

        JToolBar toolBar = new JToolBar();
        toolBar.setFloatable(false);
        toolBar.setBorder(new EmptyBorder(4, 6, 4, 6));
        toolBar.add(new JLabel("Installed models"));
        toolBar.add(Box.createHorizontalGlue());
        toolBar.add(defaultButton);
        toolBar.add(deleteButton);

        JScrollPane scrollPane = new JScrollPane(installedList);
        scrollPane.setBorder(BorderFactory.createMatteBorder(1, 0, 1, 0, new Color(128, 128, 128, 60)));

        JPanel download = new JPanel(new BorderLayout(8, 0));
        download.add(new JLabel("Download"), BorderLayout.WEST);
        download.add(availableCombo, BorderLayout.CENTER);
        JPanel downloadButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        downloadButtons.add(downloadButton);
        downloadButtons.add(cancelDownloadButton);
        download.add(downloadButtons, BorderLayout.EAST);
        download.setBorder(new EmptyBorder(8, 10, 8, 10));

        JPanel status = new JPanel(new BorderLayout(12, 0));
        status.setBorder(new EmptyBorder(5, 10, 5, 10));
        status.add(statusLabel, BorderLayout.CENTER);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        progressBar.setPreferredSize(new Dimension(160, progressBar.getPreferredSize().height));
        right.add(progressBar);
        right.add(closeButton);
        status.add(right, BorderLayout.EAST);

        JPanel south = new JPanel(new BorderLayout());
        south.add(download, BorderLayout.NORTH);
        south.add(status, BorderLayout.SOUTH);

        JPanel root = new JPanel(new BorderLayout());
        root.add(toolBar, BorderLayout.NORTH);
        root.add(scrollPane, BorderLayout.CENTER);
        root.add(south, BorderLayout.SOUTH);

        downloadButton.addActionListener(event -> downloadSelectedModel());
        cancelDownloadButton.addActionListener(event -> cancelActiveDownload());
        deleteButton.addActionListener(event -> deleteSelectedModel());
        defaultButton.addActionListener(event -> setDefaultModel());
        closeButton.addActionListener(event -> dispose());
        return root;
    }

    private void installKeyboardShortcuts() {
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeDialog");
        getRootPane().getActionMap().put("closeDialog", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                dispose();
            }
        });
    }

    private void handleDownloadUpdate(ModelDownloadState state) {
        if (state.status() == ModelDownloadStatus.SUCCEEDED) {
            statusStickyResult = true;
            setStatus("Installed " + state.descriptor().displayName() + ".", null);
            refreshModels();
            selectInstalledById(state.descriptor().id());
            selectFirstUninstalledCatalogModel();
        } else if (state.status() == ModelDownloadStatus.FAILED) {
            statusStickyResult = true;
            String err = state.errorMessage() == null ? "Download failed." : state.errorMessage();
            setStatus(state.descriptor().displayName() + ": " + err, ThemeSupport.warning());
            refreshModels();
        } else if (state.status() == ModelDownloadStatus.CANCELED) {
            statusStickyResult = true;
            setStatus("Canceled " + state.descriptor().displayName() + " download.", ThemeSupport.warning());
            refreshModels();
        } else {
            statusStickyResult = false;
            updateDownloadProgress();
            updateButtons();
            installedList.repaint();
            availableCombo.repaint();
        }
        onModelsChanged.run();
    }

    private void refreshModels() {
        String selectedId = installedList.getSelectedValue() == null ? null : installedList.getSelectedValue().id();
        defaultModelId = modelManagerAgent.defaultModelId().orElse(null);
        installedListModel.clear();
        List<ModelDescriptor> installed = modelManagerAgent.installedModels();
        installed.forEach(installedListModel::addElement);
        if (!installed.isEmpty()) {
            installedList.setSelectedIndex(selectedInstalledIndex(installed, selectedId));
        }
        if (installed.isEmpty() && downloadService.activeDownloads().isEmpty() && !statusStickyResult) {
            setStatus("No models installed yet — choose a model below to download.", ThemeSupport.warning());
        } else if (!installed.isEmpty() && downloadService.activeDownloads().isEmpty() && !statusStickyResult) {
            setStatus(installed.size() + (installed.size() == 1 ? " model installed · Ready." : " models installed · Ready."),
                    null);
        }
        updateDownloadProgress();
        updateButtons();
        availableCombo.repaint();
    }

    private void selectFirstUninstalledCatalogModel() {
        for (int i = 0; i < availableCombo.getItemCount(); i++) {
            ModelDescriptor candidate = availableCombo.getItemAt(i);
            if (candidate != null && !modelManagerAgent.isInstalled(candidate)) {
                availableCombo.setSelectedIndex(i);
                return;
            }
        }
    }

    private void selectInstalledById(String modelId) {
        for (int i = 0; i < installedListModel.size(); i++) {
            if (installedListModel.get(i).id().equals(modelId)) {
                installedList.setSelectedIndex(i);
                installedList.ensureIndexIsVisible(i);
                return;
            }
        }
    }

    private int selectedInstalledIndex(List<ModelDescriptor> installed, String selectedId) {
        if (selectedId != null) {
            for (int i = 0; i < installed.size(); i++) {
                if (installed.get(i).id().equals(selectedId)) {
                    return i;
                }
            }
        }
        if (defaultModelId != null) {
            for (int i = 0; i < installed.size(); i++) {
                if (installed.get(i).id().equals(defaultModelId)) {
                    return i;
                }
            }
        }
        return 0;
    }

    private void downloadSelectedModel() {
        ModelDescriptor descriptor = (ModelDescriptor) availableCombo.getSelectedItem();
        if (descriptor == null) {
            return;
        }
        if (modelManagerAgent.isInstalled(descriptor)) {
            statusStickyResult = true;
            setStatus(descriptor.displayName() + " is already installed.", null);
            return;
        }
        statusStickyResult = false;
        downloadService.startDownload(descriptor);
        updateDownloadProgress();
        updateButtons();
    }

    private void cancelActiveDownload() {
        List<ModelDownloadState> active = downloadService.activeDownloads();
        if (active.isEmpty()) {
            return;
        }
        for (ModelDownloadState state : active) {
            downloadService.cancelDownload(state.descriptor());
        }
        updateDownloadProgress();
        updateButtons();
    }

    private void deleteSelectedModel() {
        ModelDescriptor descriptor = installedList.getSelectedValue();
        if (descriptor == null) {
            return;
        }
        int choice = JOptionPane.showConfirmDialog(
                this,
                "Delete " + descriptor.displayName() + " (" + descriptor.formattedSize() + ") from disk?",
                "JWhisper",
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.WARNING_MESSAGE,
                AppIcons.hiDpiIcon(48)
        );
        if (choice != JOptionPane.OK_OPTION) {
            return;
        }
        deletingModel = true;
        updateButtons();
        setStatus("Removing " + descriptor.displayName() + "...", null);
        CompletableFuture.runAsync(() -> {
            beforeDeleteModel.accept(descriptor);
            try {
                modelManagerAgent.deleteModel(descriptor);
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }).whenComplete((ignored, throwable) -> SwingUtilities.invokeLater(() -> {
            deletingModel = false;
            if (throwable != null) {
                Throwable cause = throwable.getCause() != null ? throwable.getCause() : throwable;
                String msg = cause.getMessage() != null && !cause.getMessage().isBlank()
                        ? cause.getMessage()
                        : "Could not delete model. Try again.";
                statusStickyResult = true;
                setStatus(msg, ThemeSupport.warning());
                updateButtons();
                JOptionPane.showMessageDialog(this, msg, "JWhisper",
                        JOptionPane.ERROR_MESSAGE, AppIcons.hiDpiIcon(48));
                return;
            }
            statusStickyResult = true;
            setStatus("Deleted " + descriptor.displayName() + ".", null);
            refreshModels();
            selectFirstUninstalledCatalogModel();
            onModelsChanged.run();
        }));
    }

    private void setDefaultModel() {
        ModelDescriptor descriptor = installedList.getSelectedValue();
        if (descriptor == null || descriptor.id().equals(defaultModelId)) {
            return;
        }
        try {
            modelManagerAgent.setDefaultModel(descriptor);
            statusStickyResult = true;
            setStatus("Default model set to " + descriptor.displayName() + ".", null);
            refreshModels();
            onModelsChanged.run();
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Could not update default model. Try again.", "JWhisper",
                    JOptionPane.ERROR_MESSAGE, AppIcons.hiDpiIcon(48));
        }
    }

    private void updateDownloadProgress() {
        List<ModelDownloadState> active = downloadService.activeDownloads();
        if (active.isEmpty()) {
            progressBar.setVisible(false);
            cancelDownloadButton.setVisible(false);
            return;
        }
        ModelDownloadState state = active.get(0);
        progressBar.setVisible(true);
        progressBar.setValue(state.percent());
        cancelDownloadButton.setVisible(true);
        setStatus("Downloading " + state.descriptor().displayName() + " (" + state.percent() + "%)  ·  " + state.message(),
                null);
    }

    private void updateButtons() {
        ModelDescriptor selectedInstalledItem = installedList.getSelectedValue();
        boolean hasSelection = selectedInstalledItem != null;
        boolean isAlreadyDefault = hasSelection && selectedInstalledItem.id().equals(defaultModelId);

        ModelDescriptor selectedDownload = (ModelDescriptor) availableCombo.getSelectedItem();
        boolean selectedInstalled = selectedDownload != null && modelManagerAgent.isInstalled(selectedDownload);
        boolean selectedDownloading = selectedDownload != null && downloadService.isDownloading(selectedDownload);
        boolean anyDownloading = !downloadService.activeDownloads().isEmpty();

        downloadButton.setEnabled(selectedDownload != null && !selectedInstalled && !selectedDownloading);
        cancelDownloadButton.setVisible(anyDownloading);
        cancelDownloadButton.setEnabled(anyDownloading);
        availableCombo.setEnabled(true);
        deleteButton.setEnabled(hasSelection && !deletingModel);
        defaultButton.setEnabled(hasSelection && !isAlreadyDefault && !deletingModel);
    }

    private void setStatus(String text, Color color) {
        statusLabel.setText(text);
        statusLabel.setForeground(color != null ? color : UIManager.getColor("Label.foreground"));
    }

    @Override
    public void dispose() {
        downloadService.removeListener(downloadListener);
        super.dispose();
    }

    /** One line per installed model: name, size, scope and a default marker. */
    private final class InstalledModelRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(
                JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof ModelDescriptor descriptor) {
                String scope = descriptor.isMultilingual() ? "Multilingual" : "English-only";
                String marker = descriptor.id().equals(defaultModelId) ? "  (default)" : "";
                label.setText(descriptor.displayName() + marker + "  ·  " + descriptor.formattedSize()
                        + "  ·  " + scope + "  ·  " + descriptor.description());
                label.setToolTipText(descriptor.displayName() + " — " + descriptor.provenance());
            }
            label.setBorder(new EmptyBorder(4, 10, 4, 10));
            return label;
        }
    }

    /** Concise single-line renderer for the catalog combo box. */
    private final class CatalogComboRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(
                JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof ModelDescriptor descriptor) {
                String scope = descriptor.isMultilingual() ? "Multilingual" : "English";
                String stateSuffix = downloadService.stateFor(descriptor)
                        .filter(ModelDownloadState::isActive)
                        .map(s -> "  ·  Downloading " + s.percent() + "%")
                        .orElseGet(() -> modelManagerAgent.isInstalled(descriptor) ? "  ·  Installed" : "");
                label.setText(descriptor.displayName() + "  ·  " + scope + " (" + descriptor.formattedSize() + ")" + stateSuffix);
                label.setToolTipText(descriptor.displayName() + " — " + descriptor.description());
            }
            return label;
        }
    }
}
