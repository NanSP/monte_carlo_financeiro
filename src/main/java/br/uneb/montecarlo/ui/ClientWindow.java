package br.uneb.montecarlo.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Color;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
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
import javax.swing.JSplitPane;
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
    private final JLabel inputFeedback = new JLabel(" ");
    private ClientRequest submittedRequest;
    private BigDecimal submittedBrlPerUsd;
    private UUID activeJob;
    private JobSnapshot lastShown;
    private long submissionVersion;

    public ClientWindow() {
        super("Monte Carlo financeiro • Cliente");
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(700, 500));
        setLayout(new BorderLayout(12, 12));

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createTitledBorder("Dados que serão simulados"));
        int row = 0;
        addSection(form, row++, "Conexão");
        addField(form, row++, "Servidor", host);
        addField(form, row++, "Porta RMI", port);
        addField(form, row++, "Modo de cálculo", mode);
        addSection(form, row++, "Parâmetros da opção");
        addField(form, row++, "Preço inicial em BRL (S0)", initialPrice);
        addField(form, row++, "Preço de exercício em BRL (K)", strikePrice);
        addField(form, row++, "Taxa anual livre de risco", rate);
        addField(form, row++, "Volatilidade anual", volatility);
        addField(form, row++, "Prazo em anos", years);
        addField(form, row++, "Trajetórias", trajectories);
        addField(form, row++, "Semente", seed);
        addSection(form, row++, "Conversão do resultado");
        addField(form, row++, "Cotação (R$ por 1 USD)", brlPerUsd);
        inputFeedback.setForeground(new Color(150, 35, 35));
        GridBagConstraints feedback = constraints(0, row);
        feedback.gridwidth = 2;
        form.add(inputFeedback, feedback);
        JScrollPane formScroll = new JScrollPane(form);
        formScroll.setBorder(null);
        formScroll.getVerticalScrollBar().setUnitIncrement(16);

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
        events.setWrapStyleWord(true);
        events.getAccessibleContext().setAccessibleName("Eventos da simulação");
        output.add(new JScrollPane(events), log);
        JScrollPane resultScroll = new JScrollPane(output);
        resultScroll.setBorder(null);
        resultScroll.getVerticalScrollBar().setUnitIncrement(16);
        JSplitPane panels = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                formScroll, resultScroll);
        panels.setBorder(null);
        panels.setContinuousLayout(true);
        panels.setResizeWeight(0.4);
        add(panels, BorderLayout.CENTER);
        addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent event) {
                int orientation = UiLayout.clientOrientation(getWidth());
                if (panels.getOrientation() != orientation) {
                    panels.setOrientation(orientation);
                    panels.setDividerLocation(orientation == JSplitPane.VERTICAL_SPLIT ? 0.48 : 0.4);
                }
            }
        });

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
        getRootPane().setDefaultButton(submit);
        rate.setToolTipText("Fração anual: 0.05 representa 5% ao ano. Use ponto decimal.");
        volatility.setToolTipText("Fração anual: 0.20 representa 20% ao ano. Use ponto decimal.");
        brlPerUsd.setToolTipText("Cotação manual: reais por 1 dólar, por exemplo 5,20.");
        progress.getAccessibleContext().setAccessibleName("Progresso da simulação");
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
        JLabel caption = new JLabel(label);
        caption.setLabelFor(value);
        panel.add(caption, constraints(0, row));
        GridBagConstraints c = constraints(1, row);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        panel.add(value, c);
    }

    private static void addSection(JPanel panel, int row, String title) {
        JLabel section = new JLabel(title);
        section.setFont(section.getFont().deriveFont(java.awt.Font.BOLD));
        GridBagConstraints c = constraints(0, row);
        c.gridwidth = 2;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(14, 8, 4, 8);
        panel.add(section, c);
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
            inputFeedback.setText("Revise os dados: " + UiErrors.message(invalid));
            return;
        }
        inputFeedback.setText(" ");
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
        status.setText(UiStatus.label(snapshot.status()));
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
            events.append("Final: " + UiStatus.label(snapshot.status())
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
        JOptionPane.showMessageDialog(this, UiErrors.message(failure),
                "Erro", JOptionPane.ERROR_MESSAGE);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ClientWindow().setVisible(true));
    }
}
