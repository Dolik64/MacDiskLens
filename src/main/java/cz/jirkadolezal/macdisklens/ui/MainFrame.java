package cz.jirkadolezal.macdisklens.ui;

import cz.jirkadolezal.macdisklens.model.DiskStats;
import cz.jirkadolezal.macdisklens.model.FullDiskAccessCheck;
import cz.jirkadolezal.macdisklens.model.LargeFile;
import cz.jirkadolezal.macdisklens.model.ScanNode;
import cz.jirkadolezal.macdisklens.model.ScanResult;
import cz.jirkadolezal.macdisklens.service.DuScanner;
import cz.jirkadolezal.macdisklens.service.MacSystemService;
import cz.jirkadolezal.macdisklens.util.ByteFormat;
import cz.jirkadolezal.macdisklens.util.ReportExporter;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.event.ListSelectionEvent;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;

public final class MainFrame extends JFrame {
    private final DuScanner scanner;
    private final MacSystemService systemService;

    private final JTextField pathField =
            new JTextField("/System/Volumes/Data", 42);
    private final JSpinner depthSpinner =
            new JSpinner(new SpinnerNumberModel(2, 1, 6, 1));

    private final JCheckBox adminMode =
            new JCheckBox("Skenovat jako správce", true);
    private final JCheckBox requireFullDiskAccess =
            new JCheckBox("Vyžadovat Full Disk Access", true);

    private final JButton scanButton = new JButton("Spustit scan");
    private final JButton cancelButton = new JButton("Zrušit");
    private final JButton browseButton = new JButton("Vybrat…");
    private final JButton finderButton = new JButton("Ukázat ve Finderu");
    private final JButton exportButton = new JButton("Export CSV");
    private final JButton fullDiskAccessButton = new JButton("Ověřit FDA");
    private final JButton rescanSelectedButton =
            new JButton("Proskenovat vybranou složku");

    private final JLabel fullDiskAccessStatus =
            new JLabel("FDA: neověřeno");

    private final JLabel totalValue = summaryValue();
    private final JLabel usedValue = summaryValue();
    private final JLabel scannedValue = summaryValue();
    private final JLabel differenceValue = summaryValue();
    private final JLabel completenessLabel =
            new JLabel("Zatím neproběhl scan");
    private final JLabel statusLabel = new JLabel("Připraveno");
    private final JProgressBar progressBar = new JProgressBar();

    private final FolderTableModel tableModel = new FolderTableModel();
    private final JTable table = new JTable(tableModel);
    private final TreemapPanel treemap = new TreemapPanel();
    private final JTree tree =
            new JTree(new DefaultMutableTreeNode("Bez výsledků"));
    private final LargeFileTableModel largeFileModel =
            new LargeFileTableModel();
    private final JTable largeFileTable = new JTable(largeFileModel);
    private final JLabel largeFileInfo = new JLabel(
            "Po scanu se zde zobrazí největší jednotlivé soubory."
    );
    private final JButton largeFileFinderButton =
            new JButton("Ukázat soubor ve Finderu");
    private final JTextArea permissionArea = textArea();
    private final JTextArea snapshotArea = textArea();

    private final Map<ScanNode, DefaultMutableTreeNode> treeNodes =
            new HashMap<>();

    private ScanResult currentResult;
    private DiskStats currentStats = DiskStats.unavailable();
    private ScanNode selectedNode;
    private SwingWorker<ScanBundle, Void> worker;
    private Timer scanTimer;

    public MainFrame(
            DuScanner scanner,
            MacSystemService systemService
    ) {
        super("MacDiskLens");

        this.scanner = scanner;
        this.systemService = systemService;

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(980, 680));
        setSize(1280, 820);
        setLocationRelativeTo(null);
        setContentPane(buildContent());

        wireActions();
        updateActionState(false);

        if (!systemService.isMac()) {
            statusLabel.setText(
                    "Vývojový režim: aplikace je určena pro macOS."
            );
            adminMode.setEnabled(false);
            requireFullDiskAccess.setSelected(false);
            requireFullDiskAccess.setEnabled(false);
            fullDiskAccessButton.setEnabled(false);
            fullDiskAccessStatus.setText("FDA: pouze macOS");
        } else {
            SwingUtilities.invokeLater(
                    () -> verifyFullDiskAccess(false)
            );
        }
    }

    private JPanel buildContent() {
        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(
                BorderFactory.createEmptyBorder(10, 10, 10, 10)
        );
        root.add(buildToolbar(), BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Přehled disku", buildOverview());
        tabs.addTab("Největší soubory", buildLargeFiles());
        tabs.addTab(
                "Oprávnění a snapshoty",
                buildDiagnostics()
        );

        root.add(tabs, BorderLayout.CENTER);
        root.add(buildStatusBar(), BorderLayout.SOUTH);
        return root;
    }

    private JPanel buildToolbar() {
        JPanel toolbar = new JPanel(new BorderLayout(8, 8));

        JPanel first =
                new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 0));
        first.add(new JLabel("Složka:"));
        first.add(pathField);
        first.add(browseButton);
        first.add(new JLabel("Hloubka:"));
        first.add(depthSpinner);
        first.add(adminMode);
        first.add(scanButton);

        JPanel second =
                new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 0));

        requireFullDiskAccess.setToolTipText(
                "Před každým skenem skutečně otestuje přístup "
                        + "k datům chráněným macOS."
        );

        second.add(requireFullDiskAccess);
        second.add(fullDiskAccessStatus);
        second.add(fullDiskAccessButton);
        second.add(finderButton);
        second.add(exportButton);
        second.add(rescanSelectedButton);
        second.add(completenessLabel);

        toolbar.add(first, BorderLayout.NORTH);
        toolbar.add(second, BorderLayout.SOUTH);
        return toolbar;
    }

    private JPanel buildOverview() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));

        JPanel cards = new JPanel(new GridLayout(1, 4, 8, 0));
        cards.add(summaryCard("Kapacita svazku", totalValue));
        cards.add(summaryCard("Využito na svazku", usedValue));
        cards.add(summaryCard("Nalezeno skenem", scannedValue));
        cards.add(summaryCard(
                "Rozdíl (orientační)",
                differenceValue
        ));
        panel.add(cards, BorderLayout.NORTH);

        tree.setRootVisible(true);
        tree.setShowsRootHandles(true);
        tree.setCellRenderer(new ScanTreeRenderer());

        JScrollPane treeScroll = new JScrollPane(tree);
        treeScroll.setPreferredSize(new Dimension(300, 400));

        table.setFillsViewportHeight(true);
        table.setAutoCreateRowSorter(true);
        table.setRowHeight(25);
        table.getColumnModel()
                .getColumn(1)
                .setCellRenderer(new ByteSizeRenderer());
        table.getColumnModel()
                .getColumn(2)
                .setCellRenderer(new SizeBarRenderer());
        table.getColumnModel()
                .getColumn(0)
                .setPreferredWidth(300);

        JSplitPane visualAndTable = new JSplitPane(
                JSplitPane.VERTICAL_SPLIT,
                treemap,
                new JScrollPane(table)
        );
        visualAndTable.setResizeWeight(0.58);
        visualAndTable.setDividerLocation(330);

        JSplitPane mainSplit = new JSplitPane(
                JSplitPane.HORIZONTAL_SPLIT,
                treeScroll,
                visualAndTable
        );
        mainSplit.setResizeWeight(0.23);
        mainSplit.setDividerLocation(300);

        panel.add(mainSplit, BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildLargeFiles() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));

        largeFileTable.setFillsViewportHeight(true);
        largeFileTable.setAutoCreateRowSorter(true);
        largeFileTable.setRowHeight(25);
        largeFileTable.getColumnModel()
                .getColumn(0)
                .setPreferredWidth(300);
        largeFileTable.getColumnModel()
                .getColumn(1)
                .setCellRenderer(new ByteSizeRenderer());
        largeFileTable.getColumnModel()
                .getColumn(3)
                .setPreferredWidth(600);

        largeFileFinderButton.setEnabled(false);

        JPanel controls = new JPanel(new BorderLayout(8, 0));
        controls.add(largeFileInfo, BorderLayout.CENTER);
        controls.add(largeFileFinderButton, BorderLayout.EAST);

        panel.add(controls, BorderLayout.NORTH);
        panel.add(
                new JScrollPane(largeFileTable),
                BorderLayout.CENTER
        );
        return panel;
    }

    private JPanel buildDiagnostics() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));

        permissionArea.setText(
                "Po scanu se zde zobrazí všechny nepřístupné "
                        + "cesty a další chyby."
        );
        snapshotArea.setText("Klikni na Obnovit snapshoty.");

        JSplitPane split = new JSplitPane(
                JSplitPane.HORIZONTAL_SPLIT,
                titledScroll(
                        "Chyby oprávnění a skenu",
                        permissionArea
                ),
                titledScroll(
                        "APFS / Time Machine snapshoty",
                        snapshotArea
                )
        );
        split.setResizeWeight(0.5);
        panel.add(split, BorderLayout.CENTER);

        JButton refresh = new JButton("Obnovit snapshoty");
        refresh.addActionListener(event -> refreshSnapshots());

        JPanel controls =
                new JPanel(new FlowLayout(FlowLayout.RIGHT));
        controls.add(refresh);
        panel.add(controls, BorderLayout.SOUTH);

        return panel;
    }

    private JPanel buildStatusBar() {
        JPanel panel = new JPanel(new BorderLayout(8, 0));

        progressBar.setIndeterminate(false);
        progressBar.setPreferredSize(new Dimension(150, 16));
        cancelButton.setEnabled(false);

        JPanel right =
                new JPanel(new FlowLayout(FlowLayout.RIGHT, 7, 0));
        right.add(progressBar);
        right.add(cancelButton);

        panel.add(statusLabel, BorderLayout.CENTER);
        panel.add(right, BorderLayout.EAST);
        return panel;
    }

    private void wireActions() {
        scanButton.addActionListener(
                event -> startScanFromField()
        );
        pathField.addActionListener(
                event -> startScanFromField()
        );
        cancelButton.addActionListener(
                event -> cancelScan()
        );
        browseButton.addActionListener(
                event -> chooseFolder()
        );
        fullDiskAccessButton.addActionListener(
                event -> verifyFullDiskAccess(true)
        );

        requireFullDiskAccess.addActionListener(event -> {
            if (requireFullDiskAccess.isSelected()) {
                verifyFullDiskAccess(false);
            } else {
                fullDiskAccessStatus.setText(
                        "FDA: kontrola vypnutá"
                );
                fullDiskAccessStatus.setForeground(
                        new Color(110, 115, 125)
                );
            }
        });

        finderButton.addActionListener(
                event -> openSelectedInFinder()
        );
        exportButton.addActionListener(
                event -> exportCsv()
        );
        rescanSelectedButton.addActionListener(
                event -> rescanSelected()
        );

        tree.addTreeSelectionListener(event -> {
            Object component =
                    event.getPath().getLastPathComponent();

            if (component instanceof DefaultMutableTreeNode mutable
                    && mutable.getUserObject()
                    instanceof ScanNode node) {
                selectNode(node, false);
            }
        });

        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() >= 2) {
                    rescanSelected();
                }
            }
        });

        table.getSelectionModel().addListSelectionListener(
                this::tableSelectionChanged
        );

        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() >= 2) {
                    rescanSelected();
                }
            }
        });

        largeFileTable.getSelectionModel()
                .addListSelectionListener(event ->
                        largeFileFinderButton.setEnabled(
                                largeFileTable.getSelectedRow() >= 0
                        )
                );

        largeFileTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2) {
                    openLargeFileInFinder();
                }
            }
        });

        largeFileFinderButton.addActionListener(
                event -> openLargeFileInFinder()
        );

        treemap.setSelectionListener(
                node -> selectNode(node, true)
        );

        treemap.setOpenListener(node -> {
            selectedNode = node;
            rescanSelected();
        });
    }

    private void startScanFromField() {
        String value = pathField.getText().trim();

        if (value.isEmpty()) {
            showError(
                    "Chybí cesta",
                    "Zadej složku, kterou chceš proskenovat."
            );
            return;
        }

        try {
            startScanChecked(Path.of(value));
        } catch (RuntimeException exception) {
            showError(
                    "Neplatná cesta",
                    exception.getMessage()
            );
        }
    }

    private void startScanChecked(Path path) {
        if (requireFullDiskAccess.isSelected()
                && !verifyFullDiskAccess(false)) {
            return;
        }

        startScan(path);
    }

    private void startScan(Path path) {
        if (worker != null && !worker.isDone()) {
            return;
        }

        int depth = (Integer) depthSpinner.getValue();
        boolean asAdmin = adminMode.isSelected();

        pathField.setText(
                path.toAbsolutePath().normalize().toString()
        );

        setScanning(
                true,
                asAdmin
                        ? "Čekám na administrátorské ověření…"
                        : null
        );

        if (!asAdmin) {
            showScanProgress("Skenuji disk…");
        }

        worker = new SwingWorker<>() {
            @Override
            protected ScanBundle doInBackground()
                    throws Exception {
                ScanResult result = scanner.scan(
                        path,
                        depth,
                        asAdmin,
                        this::isCancelled,
                        () -> SwingUtilities.invokeLater(() -> {
                            if (!isDone()) {
                                showScanProgress(
                                        "✓ Ověření proběhlo úspěšně, "
                                                + "skenuji disk…"
                                );
                            }
                        })
                );
                DiskStats stats =
                        systemService.readDiskStats(path);
                return new ScanBundle(result, stats);
            }

            @Override
            protected void done() {
                stopScanProgress();
                try {
                    ScanBundle bundle = get();
                    showResult(
                            bundle.result(),
                            bundle.stats()
                    );
                } catch (CancellationException cancelled) {
                    statusLabel.setText(
                            "Scan byl zrušen."
                    );
                } catch (Exception exception) {
                    Throwable cause =
                            exception.getCause() == null
                                    ? exception
                                    : exception.getCause();

                    showError(
                            "Scan se nepodařil",
                            cause.getMessage()
                    );
                    statusLabel.setText("Scan selhal.");
                } finally {
                    setScanning(
                            false,
                            statusLabel.getText()
                    );
                }
            }
        };

        worker.execute();
    }

    private void showScanProgress(String message) {
        stopScanProgress();

        long startedAt = System.nanoTime();
        Runnable update = () -> statusLabel.setText(
                message
                        + " ("
                        + formatDuration(Duration.ofNanos(
                        System.nanoTime() - startedAt
                ))
                        + ")"
        );

        update.run();
        scanTimer = new Timer(1000, event -> update.run());
        scanTimer.start();
    }

    private void stopScanProgress() {
        if (scanTimer != null) {
            scanTimer.stop();
            scanTimer = null;
        }
    }

    private void showResult(
            ScanResult result,
            DiskStats stats
    ) {
        currentResult = result;
        currentStats = stats;
        treeNodes.clear();

        DefaultMutableTreeNode swingRoot =
                buildSwingTree(result.root());

        tree.setModel(new DefaultTreeModel(swingRoot));
        tree.expandRow(0);
        selectNode(result.root(), false);

        permissionArea.setText(
                result.issues().isEmpty()
                        ? "Scan neohlásil žádné "
                        + "nepřístupné cesty."
                        : String.join(
                        "\n",
                        result.issues()
                )
        );
        permissionArea.setCaretPosition(0);

        showLargeFiles(result);
        updateSummary(result, stats);

        String mode = result.administratorMode()
                ? "správce"
                : "běžný uživatel";

        statusLabel.setText(
                "Hotovo za "
                        + formatDuration(result.duration())
                        + " – režim: "
                        + mode
                        + ", nalezeno "
                        + ByteFormat.human(
                        result.root().sizeBytes()
                )
                        + "."
        );

        completenessLabel.setText(
                result.complete()
                        ? "✓ Scan bez hlášených chyb"
                        : "⚠ Neúplné: "
                        + result.issues().size()
                        + " hlášených problémů"
        );

        completenessLabel.setForeground(
                result.complete()
                        ? new Color(20, 125, 65)
                        : new Color(180, 80, 20)
        );

        updateActionState(true);
    }

    private void showLargeFiles(ScanResult result) {
        int count = result.largeFiles().size();
        String minimum = ByteFormat.human(
                DuScanner.LARGE_FILE_MIN_BYTES
        );

        largeFileModel.setFiles(result.largeFiles());

        String info;
        if (count == 0) {
            info = "Ve složce nebyl nalezen žádný soubor od "
                    + minimum + ".";
        } else {
            long total = result.largeFiles().stream()
                    .mapToLong(LargeFile::sizeBytes)
                    .sum();
            info = "Zobrazené soubory od " + minimum + ": " + count
                    + (count == DuScanner.LARGE_FILE_LIMIT
                    ? " (jen největší)" : "")
                    + ", dohromady " + ByteFormat.human(total) + ".";
        }

        largeFileInfo.setText(
                result.complete()
                        ? info
                        : info + " ⚠ Nepřístupné složky mohou chybět."
        );
    }

    private void updateSummary(
            ScanResult result,
            DiskStats stats
    ) {
        totalValue.setText(
                ByteFormat.human(stats.totalBytes())
        );
        usedValue.setText(
                ByteFormat.human(stats.usedBytes())
        );
        scannedValue.setText(
                ByteFormat.human(
                        result.root().sizeBytes()
                )
        );

        if (stats.available()) {
            long difference = Math.max(
                    0,
                    stats.usedBytes()
                            - result.root().sizeBytes()
            );

            differenceValue.setText(
                    ByteFormat.human(difference)
            );
            differenceValue.setToolTipText(
                    "Orientační rozdíl zahrnuje snapshoty, "
                            + "APFS režii, klony a nepřístupná data."
            );
        } else {
            differenceValue.setText("—");
        }
    }

    private void selectNode(
            ScanNode node,
            boolean syncTree
    ) {
        selectedNode = node;
        tableModel.setParentNode(node);
        treemap.setParentNode(node);

        if (syncTree) {
            DefaultMutableTreeNode swingNode =
                    treeNodes.get(node);

            if (swingNode != null) {
                TreePath path =
                        new TreePath(swingNode.getPath());

                tree.setSelectionPath(path);
                tree.scrollPathToVisible(path);
            }
        }

        updateActionState(currentResult != null);
    }

    private void tableSelectionChanged(
            ListSelectionEvent event
    ) {
        if (event.getValueIsAdjusting()) {
            return;
        }

        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            return;
        }

        int modelRow =
                table.convertRowIndexToModel(viewRow);
        ScanNode node = tableModel.nodeAt(modelRow);

        selectedNode = node;
        treemap.setSelectedNode(node);
        updateActionState(currentResult != null);
    }

    private DefaultMutableTreeNode buildSwingTree(
            ScanNode node
    ) {
        DefaultMutableTreeNode mutable =
                new DefaultMutableTreeNode(node);

        treeNodes.put(node, mutable);

        for (ScanNode child : node.children()) {
            mutable.add(buildSwingTree(child));
        }

        return mutable;
    }

    private void chooseFolder() {
        JFileChooser chooser =
                new JFileChooser(pathField.getText());

        chooser.setFileSelectionMode(
                JFileChooser.DIRECTORIES_ONLY
        );
        chooser.setDialogTitle(
                "Vyber složku ke skenování"
        );

        if (chooser.showOpenDialog(this)
                == JFileChooser.APPROVE_OPTION) {
            pathField.setText(
                    chooser.getSelectedFile()
                            .getAbsolutePath()
            );
        }
    }

    private void rescanSelected() {
        if (selectedNode == null
                || selectedNode.virtual()) {
            return;
        }

        pathField.setText(
                selectedNode.path().toString()
        );
        startScanChecked(selectedNode.path());
    }

    private void openSelectedInFinder() {
        if (selectedNode == null) {
            return;
        }

        try {
            systemService.openInFinder(
                    selectedNode.path()
            );
        } catch (Exception exception) {
            showError(
                    "Finder",
                    exception.getMessage()
            );
        }
    }

    private void openLargeFileInFinder() {
        int viewRow = largeFileTable.getSelectedRow();
        if (viewRow < 0) {
            return;
        }

        Path path = largeFileModel.fileAt(
                largeFileTable.convertRowIndexToModel(viewRow)
        ).path();

        if (Files.notExists(path)) {
            showError(
                    "Finder",
                    "Soubor už na disku není:\n" + path
            );
            return;
        }

        try {
            systemService.openInFinder(path);
        } catch (Exception exception) {
            showError(
                    "Finder",
                    exception.getMessage()
            );
        }
    }

    private boolean verifyFullDiskAccess(
            boolean showSuccess
    ) {
        FullDiskAccessCheck check =
                systemService.checkFullDiskAccess();

        if (check.granted()) {
            fullDiskAccessStatus.setText(
                    "FDA: ✓ ověřeno"
            );
            fullDiskAccessStatus.setForeground(
                    new Color(20, 125, 65)
            );

            if (showSuccess) {
                JOptionPane.showMessageDialog(
                        this,
                        "Full Disk Access byl ověřen "
                                + "skutečným přístupem "
                                + "k chráněným datům.",
                        "Full Disk Access",
                        JOptionPane.INFORMATION_MESSAGE
                );
            }

            return true;
        }

        fullDiskAccessStatus.setText(
                "FDA: ✕ neověřeno"
        );
        fullDiskAccessStatus.setForeground(
                new Color(185, 65, 35)
        );

        showFullDiskAccessRequired(check);
        return false;
    }

    private void showFullDiskAccessRequired(
            FullDiskAccessCheck check
    ) {
        String details = check.failures()
                .stream()
                .limit(3)
                .map(value -> "• " + value)
                .collect(
                        java.util.stream.Collectors
                                .joining("\n")
                );

        String message =
                "MacDiskLens nedokázal ověřit "
                        + "Full Disk Access. "
                        + "Dokud je kontrola zapnutá, "
                        + "scan se nespustí.\n\n"
                        + "Povol v nastavení Full Disk Access pro:\n"
                        + "• IntelliJ IDEA, pokud aplikaci "
                        + "spouštíš z IntelliJ,\n"
                        + "• Terminál, pokud ji spouštíš "
                        + "přes run-macos.command, nebo\n"
                        + "• MacDiskLens, pokud používáš "
                        + "zabalenou .app verzi.\n\n"
                        + "Potom danou aplikaci úplně ukonči "
                        + "a znovu spusť.\n\n"
                        + "Výsledek kontroly:\n"
                        + details;

        Object[] options = {
                "Otevřít nastavení",
                "Zavřít"
        };

        int choice = JOptionPane.showOptionDialog(
                this,
                message,
                "Chybí Full Disk Access",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.WARNING_MESSAGE,
                null,
                options,
                options[0]
        );

        if (choice == 0) {
            try {
                systemService
                        .openFullDiskAccessSettings();
            } catch (Exception exception) {
                showError(
                        "Full Disk Access",
                        exception.getMessage()
                );
            }
        }
    }

    private void exportCsv() {
        if (currentResult == null) {
            return;
        }

        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(
                new File("macdisklens-report.csv")
        );

        if (chooser.showSaveDialog(this)
                != JFileChooser.APPROVE_OPTION) {
            return;
        }

        try {
            ReportExporter.exportCsv(
                    currentResult,
                    chooser.getSelectedFile().toPath()
            );

            statusLabel.setText(
                    "Report uložen: "
                            + chooser.getSelectedFile()
            );
        } catch (Exception exception) {
            showError(
                    "Export selhal",
                    exception.getMessage()
            );
        }
    }

    private void refreshSnapshots() {
        snapshotArea.setText("Načítám…");

        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() {
                return systemService
                        .readSnapshotReport();
            }

            @Override
            protected void done() {
                try {
                    snapshotArea.setText(get());
                    snapshotArea.setCaretPosition(0);
                } catch (Exception exception) {
                    snapshotArea.setText(
                            "Nelze načíst snapshoty: "
                                    + exception.getMessage()
                    );
                }
            }
        }.execute();
    }

    private void cancelScan() {
        if (worker != null && !worker.isDone()) {
            worker.cancel(true);
            scanner.cancel();
        }
    }

    private void setScanning(
            boolean scanning,
            String status
    ) {
        scanButton.setEnabled(!scanning);
        browseButton.setEnabled(!scanning);
        pathField.setEnabled(!scanning);
        depthSpinner.setEnabled(!scanning);

        adminMode.setEnabled(
                !scanning && systemService.isMac()
        );
        requireFullDiskAccess.setEnabled(
                !scanning && systemService.isMac()
        );
        fullDiskAccessButton.setEnabled(
                !scanning && systemService.isMac()
        );

        cancelButton.setEnabled(scanning);
        progressBar.setIndeterminate(scanning);

        if (status != null && !status.isBlank()) {
            statusLabel.setText(status);
        }

        updateActionState(
                currentResult != null && !scanning
        );
    }

    private void updateActionState(boolean hasResult) {
        boolean validSelection =
                hasResult && selectedNode != null;

        finderButton.setEnabled(validSelection);
        rescanSelectedButton.setEnabled(
                validSelection && !selectedNode.virtual()
        );
        exportButton.setEnabled(hasResult);
    }

    private void showError(
            String title,
            String message
    ) {
        JOptionPane.showMessageDialog(
                this,
                message == null || message.isBlank()
                        ? "Neznámá chyba."
                        : message,
                title,
                JOptionPane.ERROR_MESSAGE
        );
    }

    private String formatDuration(Duration duration) {
        long seconds = duration.toSeconds();

        if (seconds < 60) {
            return seconds + " s";
        }

        return (seconds / 60)
                + " min "
                + (seconds % 60)
                + " s";
    }

    private static JPanel summaryCard(
            String title,
            JLabel value
    ) {
        JPanel card =
                new JPanel(new BorderLayout(4, 4));

        card.setBorder(
                BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(
                                new Color(215, 218, 224)
                        ),
                        BorderFactory.createEmptyBorder(
                                10,
                                12,
                                10,
                                12
                        )
                )
        );

        JLabel titleLabel = new JLabel(title);
        titleLabel.setForeground(
                new Color(90, 95, 105)
        );

        card.add(titleLabel, BorderLayout.NORTH);
        card.add(value, BorderLayout.CENTER);
        return card;
    }

    private static JLabel summaryValue() {
        JLabel label =
                new JLabel("—", SwingConstants.LEFT);

        label.setFont(
                label.getFont().deriveFont(
                        Font.BOLD,
                        20f
                )
        );

        return label;
    }

    private static JTextArea textArea() {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setLineWrap(false);
        area.setFont(
                new Font(
                        Font.MONOSPACED,
                        Font.PLAIN,
                        12
                )
        );
        area.setBorder(
                BorderFactory.createEmptyBorder(
                        6,
                        6,
                        6,
                        6
                )
        );
        return area;
    }

    private static JScrollPane titledScroll(
            String title,
            JTextArea area
    ) {
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(
                BorderFactory.createTitledBorder(title)
        );
        return scroll;
    }

    private record ScanBundle(
            ScanResult result,
            DiskStats stats
    ) {
    }

    private static final class ScanTreeRenderer
            extends DefaultTreeCellRenderer {
        @Override
        public java.awt.Component getTreeCellRendererComponent(
                JTree tree,
                Object value,
                boolean selected,
                boolean expanded,
                boolean leaf,
                int row,
                boolean hasFocus
        ) {
            super.getTreeCellRendererComponent(
                    tree,
                    value,
                    selected,
                    expanded,
                    leaf,
                    row,
                    hasFocus
            );

            if (value instanceof DefaultMutableTreeNode mutable
                    && mutable.getUserObject()
                    instanceof ScanNode node) {
                setText(
                        node.displayName()
                                + "  —  "
                                + ByteFormat.human(
                                node.sizeBytes()
                        )
                                + (node.incomplete()
                                ? "  ⚠"
                                : "")
                );
            }

            return this;
        }
    }
}