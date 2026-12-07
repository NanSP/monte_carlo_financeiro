package br.uneb.montecarlo.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.List;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.ExecutionException;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;

import br.uneb.montecarlo.api.EngineMode;
import br.uneb.montecarlo.coordinator.JobSnapshot;

/** Desktop client for RMI submission and TCP progress. */
public final class ClientWindow extends JFrame {
    private final JTextField host = new JTextField("127.0.0.1", 14);
    private final JTextField port = new JTextField("1099", 8);
    private final JComboBox<EngineMode> mode = new JComboBox<>(EngineMode.values());
    private final JTextField initialPrice = new JTextField("100", 10);
    private final JTextField strikePrice = new JTextField("100", 10);
    private final JTextField rate = new JTextField("0.05", 10);
    private final JTextField volatility = new JTextField("0.20", 10);
    private final JTextField years = new JTextField("1", 10);
    private final JTextField trajectories = new JTextField("1000000", 10);
    private final JTextField seed = new JTextField("42", 10);
    private final JTextField brlPerUsd = new JTextField("", 10);
    private final JButton submit = new JButton("Enviar simulação");
    private final JButton cancel = new JButton("Cancelar");
    private final JButton forget = new JButton("Liberar registro");
    private final JButton importCsv = new JButton("Importar CSV em lote");
    private final JProgressBar progress = new JProgressBar(0, 100);
    private final JLabel status = new JLabel("Aguardando envio");
    private final JLabel jobId = new JLabel("—");
    private final JLabel partial = new JLabel("—");
    private final JLabel result = new JLabel("—");
    private final JLabel interval = new JLabel("—");
    private final JTextArea events = new JTextArea(5, 45);
    private ClientRequest submittedRequest;
    private BigDecimal submittedBrlPerUsd;
    private UUID activeJob;
    private JobSnapshot lastShown;
    private long submissionVersion;

    public ClientWindow() {
        super("Monte Carlo financeiro • Cliente");
        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(820, 650));
        setLayout(new BorderLayout(12, 12));

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createTitledBorder("Dados que serão simulados"));
        int row = 0;
        addField(form, row++, "Servidor", host);
        addField(form, row++, "Porta RMI", port);
        addField(form, row++, "Modo de cálculo", mode);
        addField(form, row++, "Preço inicial em BRL (S0)", initialPrice);
        addField(form, row++, "Preço de exercício em BRL (K)", strikePrice);
        addField(form, row++, "Taxa anual livre de risco", rate);
        addField(form, row++, "Volatilidade anual", volatility);
        addField(form, row++, "Prazo em anos", years);
        addField(form, row++, "Trajetórias", trajectories);
        addField(form, row++, "Semente", seed);
        addField(form, row++, "Cotação (R$ por 1 USD)", brlPerUsd);
        add(form, BorderLayout.WEST);

        JPanel output = new JPanel(new GridBagLayout());
        output.setBorder(BorderFactory.createTitledBorder("Acompanhamento e resultado"));
        addField(output, 0, "ID da tarefa", jobId);
        addField(output, 1, "Estado", status);
        addField(output, 2, "Estimativa parcial", partial);
        addField(output, 3, "Preço final (BRL / USD)", result);
        addField(output, 4, "Intervalo de 95% (BRL / USD)", interval);
        GridBagConstraints bar = constraints(0, 5);
        bar.gridwidth = 2;
        bar.fill = GridBagConstraints.HORIZONTAL;
        progress.setStringPainted(true);
        output.add(progress, bar);
        GridBagConstraints log = constraints(0, 6);
        log.gridwidth = 2;
        log.weightx = 1;
        log.weighty = 1;
        log.fill = GridBagConstraints.BOTH;
        events.setEditable(false);
        events.setLineWrap(true);
        output.add(new JScrollPane(events), log);
        add(output, BorderLayout.CENTER);

        JPanel actions = new JPanel();
        actions.add(submit);
        actions.add(cancel);
        actions.add(forget);
        actions.add(importCsv);
        cancel.setEnabled(false);
        forget.setEnabled(false);
        add(actions, BorderLayout.SOUTH);

        submit.addActionListener(ignored -> submit());
        cancel.addActionListener(ignored -> cancel());
        forget.addActionListener(ignored -> forget());
        importCsv.addActionListener(ignored -> new BatchWindow(host.getText(),
                port.getText(), (EngineMode) mode.getSelectedItem(),
                brlPerUsd.getText()).setVisible(true));
        mode.setSelectedItem(EngineMode.DYNAMIC);
        pack();
        setLocationRelativeTo(null);
    }

    private static GridBagConstraints constraints(int x, int y) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = x;
        c.gridy = y;
        c.insets = new Insets(6, 8, 6, 8);
        c.anchor = GridBagConstraints.WEST;
        return c;
    }

    private static void addField(JPanel panel, int row, String label, java.awt.Component value) {
        panel.add(new JLabel(label), constraints(0, row));
        GridBagConstraints c = constraints(1, row);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        panel.add(value, c);
    }

    private void submit() {
        ClientRequest request;
        BigDecimal exchange;
        try {
            exchange = MoneyFormatter.parseBrlPerUsd(brlPerUsd.getText());
            request = ClientRequest.parse(host.getText(), port.getText(),
                    ((EngineMode) mode.getSelectedItem()).name(), initialPrice.getText(),
                    strikePrice.getText(), rate.getText(), volatility.getText(),
                    years.getText(), trajectories.getText(), seed.getText());
        } catch (RuntimeException invalid) {
            showError(invalid);
            return;
        }
        submittedRequest = request;
        submittedBrlPerUsd = exchange;
        long version = ++submissionVersion;
        activeJob = null;
        lastShown = null;
        submit.setEnabled(false);
        cancel.setEnabled(false);
        forget.setEnabled(false);
        progress.setValue(0);
        jobId.setText("—");
        status.setText("Enviando por RMI...");
        partial.setText("—");
        result.setText("—");
        interval.setText("—");
        events.setText("Entrada: " + request.parameters() + System.lineSeparator()
                + "Cotação: 1 USD = R$ " + MoneyFormatter.rateForCsv(exchange)
                + System.lineSeparator());
        new SwingWorker<JobSnapshot, JobSnapshot>() {
            @Override
            protected JobSnapshot doInBackground() throws Exception {
                return ClientSession.submitAndWatch(request, exchange,
                        id -> SwingUtilities.invokeLater(() -> {
                            if (version != submissionVersion) return;
                            activeJob = id;
                            jobId.setText(id.toString());
                            cancel.setEnabled(true);
                            events.append("Tarefa aceita: " + id + System.lineSeparator());
                        }),
                        snapshot -> publish(snapshot));
            }

            @Override
            protected void process(List<JobSnapshot> updates) {
                if (version == submissionVersion) showSnapshot(updates.get(updates.size() - 1));
            }

            @Override
            protected void done() {
                if (version != submissionVersion) return;
                try {
                    showSnapshot(get());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    status.setText("Acompanhamento interrompido");
                } catch (ExecutionException failed) {
                    status.setText("Falha de comunicação");
                    showError(failed.getCause());
                } finally {
                    submit.setEnabled(true);
                }
            }
        }.execute();
    }

    private void showSnapshot(JobSnapshot snapshot) {
        if (snapshot.equals(lastShown)) return;
        lastShown = snapshot;
        progress.setValue((int) Math.round(100.0 * snapshot.progress()));
        status.setText(snapshot.status().name());
        if (snapshot.partialEstimate() != null) {
            partial.setText(MoneyFormatter.both(snapshot.partialEstimate().price(),
                    submittedBrlPerUsd));
        }
        if (snapshot.status().isTerminal()) {
            cancel.setEnabled(false);
            forget.setEnabled(activeJob != null);
            if (snapshot.result() != null) {
                result.setText(MoneyFormatter.both(snapshot.result().price(),
                        submittedBrlPerUsd));
                interval.setText(MoneyFormatter.interval(snapshot.result().lower95(),
                        snapshot.result().upper95(), submittedBrlPerUsd));
            }
            events.append("Final: " + snapshot.status()
                    + (snapshot.error() == null ? "" : " • " + snapshot.error())
                    + System.lineSeparator());
        }
    }

    private void cancel() {
        UUID id = activeJob;
        ClientRequest request = submittedRequest;
        if (id == null || request == null) return;
        cancel.setEnabled(false);
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() throws Exception {
                return ClientSession.cancel(request.host(), request.rmiPort(), id);
            }

            @Override
            protected void done() {
                if (!id.equals(activeJob)) return;
                try {
                    events.append(get() ? "Cancelamento solicitado." + System.lineSeparator()
                            : "A tarefa já terminou." + System.lineSeparator());
                } catch (Exception failed) {
                    showError(failed);
                }
            }
        }.execute();
    }

    private void forget() {
        UUID id = activeJob;
        ClientRequest request = submittedRequest;
        if (id == null || request == null) return;
        forget.setEnabled(false);
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() throws Exception {
                return ClientSession.forget(request.host(), request.rmiPort(), id);
            }

            @Override
            protected void done() {
                if (!id.equals(activeJob)) return;
                try {
                    if (get()) {
                        if (id.equals(activeJob)) {
                            events.append("Registro liberado." + System.lineSeparator());
                            activeJob = null;
                        }
                    } else {
                        events.append("Registro ainda não pode ser liberado." + System.lineSeparator());
                        forget.setEnabled(true);
                    }
                } catch (Exception failed) {
                    showError(failed);
                    forget.setEnabled(true);
                }
            }
        }.execute();
    }


    private void showError(Throwable failure) {
        JOptionPane.showMessageDialog(this, failure.getMessage(),
                "Erro", JOptionPane.ERROR_MESSAGE);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ClientWindow().setVisible(true));
    }
}
