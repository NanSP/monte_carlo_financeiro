package br.uneb.montecarlo.ui;

import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.Locale;
import java.util.concurrent.ExecutionException;

import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;
import javax.swing.filechooser.FileNameExtensionFilter;

import br.uneb.montecarlo.api.EngineMode;

/** Separate client window for streaming CSV batches. */
public final class BatchWindow extends JFrame {
    private final JTextField input = new JTextField(45);
    private final JTextField output = new JTextField(45);
    private final JTextField host;
    private final JTextField port;
    private final JTextField parallel = new JTextField("4", 4);
    private final JTextField brlPerUsd;
    private final JLabel state = new JLabel("Selecione um CSV com os parâmetros da simulação.");
    private final JProgressBar progress = new JProgressBar(0, 100);
    private final JLabel activeTask = new JLabel("Nenhuma simulação ativa.");
    private final JButton start = new JButton("Processar CSV");
    private final JButton cancel = new JButton("Cancelar lote");
    private final JButton openOutput = new JButton("Abrir resultados");
    private final JButton openReport = new JButton("Abrir relatório");
    private final EngineMode defaultMode;
    private BatchProcessor active;
    private Path lastOutput;
    private Path lastReport;

    public BatchWindow(String initialHost, String initialPort, EngineMode defaultMode,
            String initialBrlPerUsd) {
        super("Monte Carlo financeiro • Lote CSV");
        this.host = new JTextField(initialHost, 15);
        this.port = new JTextField(initialPort, 5);
        this.brlPerUsd = new JTextField(initialBrlPerUsd, 8);
        this.defaultMode = java.util.Objects.requireNonNull(defaultMode, "defaultMode");
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));

        JPanel fields = new JPanel(new GridLayout(0, 3, 8, 8));
        fields.setBorder(javax.swing.BorderFactory.createEmptyBorder(12, 12, 12, 12));
        JButton chooseInput = new JButton("Escolher...");
        JButton chooseOutput = new JButton("Salvar como...");
        fields.add(label("CSV de entrada", input));
        fields.add(input);
        fields.add(chooseInput);
        fields.add(label("CSV de resultados", output));
        fields.add(output);
        fields.add(chooseOutput);
        fields.add(label("Servidor", host));
        fields.add(host);
        fields.add(new JLabel());
        fields.add(label("Porta RMI", port));
        fields.add(port);
        fields.add(new JLabel());
        fields.add(label("Simulações simultâneas", parallel));
        fields.add(parallel);
        fields.add(new JLabel());
        fields.add(label("Cotação (R$ por 1 USD)", brlPerUsd));
        fields.add(brlPerUsd);
        fields.add(new JLabel("Ex.: 5,20"));
        fields.add(new JLabel("Modo padrão: " + defaultMode));
        fields.add(start);
        fields.add(cancel);
        fields.add(new JLabel());
        fields.add(openOutput);
        fields.add(openReport);
        add(new JScrollPane(fields), BorderLayout.CENTER);

        JPanel status = new JPanel(new BorderLayout());
        status.add(state, BorderLayout.NORTH);
        status.add(activeTask, BorderLayout.CENTER);
        progress.setStringPainted(true);
        status.add(progress, BorderLayout.SOUTH);
        status.setBorder(javax.swing.BorderFactory.createEmptyBorder(8, 12, 12, 12));
        add(status, BorderLayout.SOUTH);
        cancel.setEnabled(false);
        openOutput.setEnabled(false);
        openReport.setEnabled(false);
        getRootPane().setDefaultButton(start);
        progress.getAccessibleContext().setAccessibleName("Progresso do lote CSV");
        brlPerUsd.setToolTipText("Cotação manual: reais por 1 dólar, por exemplo 5,20.");

        chooseInput.addActionListener(ignored -> chooseInput());
        chooseOutput.addActionListener(ignored -> chooseOutput());
        start.addActionListener(ignored -> start());
        cancel.addActionListener(ignored -> cancel());
        openOutput.addActionListener(ignored -> openResults());
        openReport.addActionListener(ignored -> openFile(lastReport));
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                if (active != null) {
                    int choice = JOptionPane.showConfirmDialog(BatchWindow.this,
                            "Cancelar o lote e fechar a janela quando terminar?",
                            "Lote em andamento", JOptionPane.YES_NO_OPTION);
                    if (choice == JOptionPane.YES_OPTION) {
                        closeWhenDone = true;
                        cancel();
                        state.setText("Cancelando o lote antes de fechar...");
                    }
                } else {
                    dispose();
                }
            }
        });
        pack();
        setMinimumSize(new Dimension(600, 320));
        setSize(850, 420);
        setLocationRelativeTo(null);
    }

    private boolean closeWhenDone;

    private static JLabel label(String text, java.awt.Component component) {
        JLabel label = new JLabel(text);
        label.setLabelFor(component);
        return label;
    }

    private void chooseInput() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("CSV do Excel", "csv"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        Path selected = chooser.getSelectedFile().toPath();
        input.setText(selected.toString());
        output.setText(selected.resolveSibling(selected.getFileName().toString()
                .replaceFirst("(?i)\\.csv$", "") + "-resultados.csv").toString());
    }

    private void chooseOutput() {
        JFileChooser chooser = new JFileChooser();
        if (!output.getText().isBlank()) chooser.setSelectedFile(Path.of(output.getText()).toFile());
        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            output.setText(chooser.getSelectedFile().getPath());
        }
    }

    private void start() {
        Path source;
        Path destination;
        int rmiPort;
        int workers;
        BigDecimal exchange;
        try {
            exchange = MoneyFormatter.parseBrlPerUsd(brlPerUsd.getText());
            if (input.getText().isBlank() || output.getText().isBlank()) {
                throw new IllegalArgumentException("Escolha entrada e saída CSV.");
            }
            source = Path.of(input.getText().trim());
            destination = Path.of(output.getText().trim());
            BatchInput.validatePaths(source, destination);
            rmiPort = Integer.parseInt(port.getText().trim());
            workers = Integer.parseInt(parallel.getText().trim());
        } catch (RuntimeException invalid) {
            state.setText("Revise os dados: " + UiErrors.message(invalid));
            return;
        }
        BatchProcessor processor;
        BatchProcessor[] processorRef = new BatchProcessor[1];
        try {
            processor = new BatchProcessor(host.getText(), rmiPort, defaultMode, workers,
                    exchange,
                    update -> SwingUtilities.invokeLater(() -> showProgress(processorRef[0], update)),
                    snapshot -> SwingUtilities.invokeLater(() -> showTask(processorRef[0], snapshot)));
        } catch (RuntimeException invalid) {
            showError(invalid);
            return;
        }
        processorRef[0] = processor;
        active = processor;
        lastOutput = null;
        lastReport = null;
        openOutput.setEnabled(false);
        openReport.setEnabled(false);
        start.setEnabled(false);
        cancel.setEnabled(true);
        progress.setValue(0);
        state.setText("Lendo CSV e preparando lote...");
        activeTask.setText("Aguardando primeira tarefa...");
        new SwingWorker<BatchProcessor.Summary, Void>() {
            @Override
            protected BatchProcessor.Summary doInBackground() throws Exception {
                return processor.run(source, destination);
            }

            @Override
            protected void done() {
                if (active != processor) return;
                try {
                    BatchProcessor.Summary summary = get();
                    showProgress(processor, summary.progress());
                    lastOutput = summary.output();
                    lastReport = BatchReport.pathFor(summary.output());
                    openOutput.setEnabled(Desktop.isDesktopSupported());
                    openReport.setEnabled(Desktop.isDesktopSupported());
                    activeTask.setText("Lote concluído. Resultado: " + summary.output().getFileName()
                            + " | Relatório: " + lastReport.getFileName());
                    activeTask.setToolTipText(lastReport.toString());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    state.setText("Acompanhamento interrompido.");
                } catch (ExecutionException failure) {
                    state.setText("Falha no lote.");
                    activeTask.setText("Processamento interrompido.");
                    showError(failure.getCause());
                } finally {
                    active = null;
                    start.setEnabled(true);
                    cancel.setEnabled(false);
                    if (closeWhenDone) dispose();
                }
            }
        }.execute();
    }

    private void showProgress(BatchProcessor processor, BatchProcessor.Progress update) {
        if (active != processor) return;
        progress.setValue(update.total() == 0 ? 100
                : (int) Math.round(100.0 * update.finished() / update.total()));
        state.setText(String.format(Locale.forLanguageTag("pt-BR"),
                "Linhas %d/%d | Sucesso %d | Falhas %d | Canceladas %d | Ativas %d",
                update.finished(), update.total(), update.succeeded(), update.failed(),
                update.cancelled(), update.active()));
    }

    private void showTask(BatchProcessor processor,
            br.uneb.montecarlo.coordinator.JobSnapshot snapshot) {
        if (active != processor) return;
        activeTask.setText("Tarefa " + snapshot.id() + " • "
                + UiStatus.label(snapshot.status()) + " • "
                + String.format(Locale.forLanguageTag("pt-BR"), "%.1f%%",
                        100 * snapshot.progress()));
    }
    private void cancel() {
        BatchProcessor processor = active;
        if (processor == null) return;
        cancel.setEnabled(false);
        state.setText("Cancelando simulações...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                processor.cancel();
                return null;
            }
        }.execute();
    }

    private void showError(Throwable failure) {
        JOptionPane.showMessageDialog(this, UiErrors.message(failure), "Erro", JOptionPane.ERROR_MESSAGE);
    }

    private void openResults() {
        openFile(lastOutput);
    }

    private void openFile(Path selected) {
        if (selected == null || !Files.isRegularFile(selected)) return;
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                Desktop.getDesktop().open(selected.toFile());
                return null;
            }
            @Override protected void done() {
                try {
                    get();
                } catch (Exception failure) {
                    showError(failure);
                }
            }
        }.execute();
    }
}
