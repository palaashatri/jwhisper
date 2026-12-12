package com.jwhisper.ui;

import com.jwhisper.audio.AudioPlayer;
import com.jwhisper.transcribe.TranscriptionSegment;

import javax.sound.sampled.LineUnavailableException;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/** Segment list with playback: click a segment to hear it; the current one stays highlighted. */
final class ReviewPanel extends JPanel {
    private final DefaultListModel<TranscriptionSegment> model = new DefaultListModel<>();
    private final JList<TranscriptionSegment> list = new JList<>(model);
    private final JScrollPane scroll = new JScrollPane(list);
    private final JButton playButton = new JButton("Play");
    private final JLabel timeLabel = new JLabel(" ");
    private final Timer ticker = new Timer(100, event -> tick());
    private final Consumer<String> report;
    private UiTheme theme;
    private AudioPlayer player;
    private Path source;
    private int request;

    ReviewPanel(UiTheme theme, Consumer<String> report) {
        super(new BorderLayout(0, 8));
        this.report = report;
        setOpaque(false);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new SegmentRenderer());
        list.getAccessibleContext().setAccessibleName("Transcript segments");
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                playSelected();
            }
        });
        list.getInputMap().put(javax.swing.KeyStroke.getKeyStroke("ENTER"), "playSegment");
        list.getActionMap().put("playSegment", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                playSelected();
            }
        });
        JPanel bar = new JPanel(new BorderLayout(10, 0));
        bar.setOpaque(false);
        bar.add(playButton, BorderLayout.WEST);
        bar.add(timeLabel, BorderLayout.CENTER);
        add(scroll, BorderLayout.CENTER);
        add(bar, BorderLayout.SOUTH);
        playButton.addActionListener(event -> toggle());
        setTheme(theme);
    }

    void setTheme(UiTheme theme) {
        this.theme = theme;
        ThemedControls.styleScrollPane(scroll, theme);
        list.setBackground(theme.field());
        list.setForeground(theme.text());
        timeLabel.setForeground(theme.muted());
        theme.styleButton(playButton, UiTheme.ButtonRole.NORMAL);
        repaint();
    }

    /** Shows the segments and prepares the audio in the background. */
    void show(Path media, List<TranscriptionSegment> segments) {
        model.clear();
        segments.forEach(model::addElement);
        if (media.equals(source)) {
            // Ready, or still being prepared: either way another decode would only repeat the work.
            return;
        }
        release();
        source = media;
        int current = ++request;
        playButton.setEnabled(false);
        timeLabel.setText("Preparing audio...");
        new SwingWorker<AudioPlayer, Void>() {
            @Override
            protected AudioPlayer doInBackground() throws Exception {
                return AudioPlayer.open(media);
            }

            @Override
            protected void done() {
                try {
                    AudioPlayer opened = get();
                    if (current != request) {
                        opened.close();
                        return;
                    }
                    player = opened;
                    playButton.setEnabled(true);
                    ticker.start();
                    tick();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    if (current == request) {
                        source = null; // allow a retry instead of treating the failed preparation as pending
                        timeLabel.setText("Audio unavailable.");
                        report.accept(e.getCause().getMessage());
                    }
                }
            }
        }.execute();
    }

    int segmentCount() {
        return model.size();
    }

    /** Stops playback and drops the temporary audio. */
    void release() {
        request++;
        ticker.stop();
        if (player != null) {
            player.close();
            player = null;
        }
        source = null;
        playButton.setText("Play");
    }

    private void playSelected() {
        TranscriptionSegment segment = list.getSelectedValue();
        if (player == null || segment == null) {
            return;
        }
        player.seek(segment.startSeconds());
        start();
    }

    private void toggle() {
        if (player == null) {
            return;
        }
        if (player.isPlaying()) {
            player.pause();
            tick();
        } else {
            start();
        }
    }

    private void start() {
        try {
            player.play();
        } catch (LineUnavailableException e) {
            report.accept("Could not play audio: " + e.getMessage());
        }
        tick();
    }

    private void tick() {
        if (player == null) {
            return;
        }
        playButton.setText(player.isPlaying() ? "Pause" : "Play");
        double position = player.positionSeconds();
        timeLabel.setText(clock(position) + " / " + clock(player.durationSeconds()));
        if (player.isPlaying()) {
            int index = segmentAt(position);
            if (index < 0) {
                list.clearSelection();
            } else if (index != list.getSelectedIndex()) {
                list.setSelectedIndex(index);
                list.ensureIndexIsVisible(index);
            }
        }
    }

    private int segmentAt(double seconds) {
        for (int i = model.size() - 1; i >= 0; i--) {
            TranscriptionSegment segment = model.get(i);
            if (segment.startSeconds() <= seconds + 0.05 && seconds < segment.endSeconds() + 0.05) {
                return i;
            }
        }
        return -1;
    }

    static String clock(double seconds) {
        int whole = (int) Math.max(0, seconds);
        return whole >= 3600
                ? String.format(Locale.ROOT, "%d:%02d:%02d", whole / 3600, whole / 60 % 60, whole % 60)
                : String.format(Locale.ROOT, "%02d:%02d", whole / 60, whole % 60);
    }

    private final class SegmentRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(
                JList<?> target, Object value, int index, boolean selected, boolean focused) {
            super.getListCellRendererComponent(target, value, index, selected, focused);
            if (value instanceof TranscriptionSegment segment) {
                setText(clock(segment.startSeconds()) + "   " + segment.text());
            }
            setBackground(selected ? theme.accent() : theme.field());
            setForeground(selected ? theme.accentText() : theme.text());
            setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
            return this;
        }
    }
}
