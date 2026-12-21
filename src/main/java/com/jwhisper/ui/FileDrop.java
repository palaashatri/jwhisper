package com.jwhisper.ui;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.dnd.DnDConstants;
import java.awt.dnd.DropTarget;
import java.awt.dnd.DropTargetAdapter;
import java.awt.dnd.DropTargetDragEvent;
import java.awt.dnd.DropTargetDropEvent;
import java.io.File;
import java.net.URI;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Lets files be dropped onto a component (file-manager lists and Linux text/uri-list). */
final class FileDrop {
    private static final DataFlavor URI_LIST = uriList();

    private FileDrop() {
    }

    static void install(JComponent target, Consumer<List<Path>> onDrop) {
        target.setDropTarget(new DropTarget(target, DnDConstants.ACTION_COPY_OR_MOVE, new DropTargetAdapter() {
            @Override
            public void dragEnter(DropTargetDragEvent e) {
                check(e);
            }

            @Override
            public void dragOver(DropTargetDragEvent e) {
                check(e);
            }

            @Override
            public void drop(DropTargetDropEvent e) {
                if (!supported(e.getCurrentDataFlavorsAsList())) {
                    e.rejectDrop();
                    return;
                }
                e.acceptDrop(DnDConstants.ACTION_COPY);
                boolean ok = false;
                try {
                    List<Path> paths = paths(e.getTransferable());
                    ok = !paths.isEmpty();
                    if (ok) {
                        SwingUtilities.invokeLater(() -> onDrop.accept(paths));
                    }
                } catch (Exception ignored) {
                    // An unreadable drop is simply refused.
                } finally {
                    e.dropComplete(ok);
                }
            }

            private void check(DropTargetDragEvent e) {
                if (supported(e.getCurrentDataFlavorsAsList())) {
                    e.acceptDrag(DnDConstants.ACTION_COPY);
                } else {
                    e.rejectDrag();
                }
            }
        }, true));
    }

    private static boolean supported(List<DataFlavor> flavors) {
        return flavors.stream().anyMatch(f -> DataFlavor.javaFileListFlavor.equals(f) || f.equals(URI_LIST));
    }

    private static List<Path> paths(Transferable t) throws Exception {
        if (t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
            @SuppressWarnings("unchecked")
            List<File> files = (List<File>) t.getTransferData(DataFlavor.javaFileListFlavor);
            return files.stream().map(File::toPath).toList();
        }
        List<Path> paths = new ArrayList<>();
        if (URI_LIST != null && t.isDataFlavorSupported(URI_LIST)) {
            for (String line : ((String) t.getTransferData(URI_LIST)).split("\\R")) {
                String s = line.trim();
                if (!s.isEmpty() && !s.startsWith("#")) {
                    URI uri = URI.create(s);
                    if ("file".equalsIgnoreCase(uri.getScheme())) {
                        paths.add(Paths.get(uri));
                    }
                }
            }
        }
        return paths;
    }

    private static DataFlavor uriList() {
        try {
            return new DataFlavor("text/uri-list;class=java.lang.String");
        } catch (ClassNotFoundException e) {
            return null;
        }
    }
}
