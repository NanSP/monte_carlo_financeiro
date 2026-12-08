package br.uneb.montecarlo.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.math.BigDecimal;
import java.util.List;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutionException;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.TableRowSorter;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.WindowConstants;

import br.uneb.montecarlo.coordinator.JobDetails;
import br.uneb.montecarlo.coordinator.JobStatus;
import br.uneb.montecarlo.model.PriceEstimate;

/** Desktop control panel and live view for the RMI/TCP server. */
public final class ServerWindow extends JFrame {
    private final JTextField rmiPort = new JTextField("1099");
    private final JTextField tcpPort = new JTextField("1101");
    private final JTextField servicePort = new JTextField("1100");
    private final JTextField concurrent = new JTextField("4");
    private final JTextField queue = new JTextField("32");
    private final JButton start = new JButton("Iniciar servidor");
    private final JButton stop = new JButton("Parar servidor");
    private final JLabel status = new JLabel("Servidor parado");
    private final JLabel totals = new JLabel("Nenhuma tarefa no painel");
    private final ServerTable.Model model = new ServerTable.Model(
            "ID", "Estado", "Progresso", "Modo", "S0 (BRL)", "K (BRL)", "Taxa", "Volatilidade",
            "Prazo", "Trajetórias", "Semente", "Estimativa parcial (BRL)", "Preço final (BRL)",
            "Cotação (BRL/USD)", "Estimativa parcial (USD)", "Preço final (USD)"
    );
    private final Timer refresh = new Timer(500, ignored -> refreshJobs());
    private final JTable table = new JTable(model);
    private final JTextField search = new JTextField(24);
    private final TableRowSorter<ServerTable.Model> sorter = new TableRowSorter<>(model);
    private ServerController controller;
    private boolean closing;
    private boolean refreshing;

    private record DisplayRows(List<Object[]> rows, int queued, int running, int completed) { }

    public ServerWindow() {
        super("Monte Carlo financeiro • Servidor");
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(800, 500));
        setLayout(new BorderLayout(10, 10));

        JPanel config = new JPanel(new GridLayout(2, 5, 8, 4));
        config.setBorder(BorderFactory.createTitledBorder("Configuração do servidor"));
        config.add(label("Porta RMI", rmiPort));
        config.add(label("Porta TCP", tcpPort));
        config.add(label("Porta do serviço", servicePort));
        config.add(label("Tarefas simultâneas", concurrent));
        config.add(label("Capacidade da fila", queue));
        config.add(rmiPort);
        config.add(tcpPort);
        config.add(servicePort);
        config.add(concurrent);
        config.add(queue);

        JPanel header = new JPanel(new BorderLayout());
        JPanel searchBar = new JPanel();
        searchBar.add(label("Buscar tarefa", search));
        searchBar.add(search);
        header.add(searchBar, BorderLayout.NORTH);
        header.add(config, BorderLayout.CENTER);
        JPanel actions = new JPanel();
        actions.add(start);
        actions.add(stop);
        stop.setEnabled(false);
        header.add(actions, BorderLayout.SOUTH);
        add(header, BorderLayout.NORTH);

        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.setRowHeight(24);
        table.setFillsViewportHeight(true);
        table.setRowSorter(sorter);
        search.setToolTipText("Busca por ID, estado, modo ou parâmetro visível.");
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { updateFilter(); }
            @Override public void removeUpdate(DocumentEvent event) { updateFilter(); }
            @Override public void changedUpdate(DocumentEvent event) { updateFilter(); }
        });
        table.getColumnModel().getColumn(0).setPreferredWidth(270);
        table.getColumnModel().getColumn(1).setPreferredWidth(95);
        table.getColumnModel().getColumn(2).setPreferredWidth(90);
        for (int i = 3; i < table.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(100);
        }
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createTitledBorder("Dados recebidos e avanço da simulação"));
        add(scroll, BorderLayout.CENTER);

        JPanel footer = new JPanel(new GridLayout(2, 1));
        footer.add(status);
        footer.add(totals);
        add(footer, BorderLayout.SOUTH);
        start.addActionListener(ignored -> startServer());
        stop.addActionListener(ignored -> stopServer());
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                if (closing) return;
                closing = true;
                refresh.stop();
                ServerController active = controller;
                controller = null;
                if (active == null) {
                    dispose();
                } else {
                    status.setText("Encerrando servidor...");
                    start.setEnabled(false);
                    stop.setEnabled(false);
                    new SwingWorker<Void, Void>() {
                        @Override protected Void doInBackground() {
                            active.close();
                            return null;
                        }
                        @Override protected void done() { dispose(); }
                    }.execute();
                }
            }
        });
        pack();
        setLocationRelativeTo(null);
    }

    private static JLabel label(String text, java.awt.Component component) {
        JLabel label = new JLabel(text);
        label.setLabelFor(component);
        return label;
    }

    private void updateFilter() {
        sorter.setRowFilter(ServerTable.filter(search.getText()));
    }

    private void startServer() {
        int rmi;
        int tcp;
        int service;
        int running;
        int queued;
        try {
            rmi = Integer.parseInt(rmiPort.getText().trim());
            tcp = Integer.parseInt(tcpPort.getText().trim());
            service = Integer.parseInt(servicePort.getText().trim());
            running = Integer.parseInt(concurrent.getText().trim());
            queued = Integer.parseInt(queue.getText().trim());
        } catch (NumberFormatException invalid) {
            showError(new IllegalArgumentException("Use números inteiros válidos nas portas e limites."));
            return;
        }
        start.setEnabled(false);
        status.setText("Iniciando...");
        new SwingWorker<ServerController, Void>() {
            @Override
            protected ServerController doInBackground() throws Exception {
                return ServerController.start(rmi, tcp, service, running, queued,
                        Math.max(1, Runtime.getRuntime().availableProcessors()));
            }

            @Override
            protected void done() {
                try {
                    ServerController started = get();
                    if (closing) {
                        new SwingWorker<Void, Void>() {
                            @Override protected Void doInBackground() {
                                started.close();
                                return null;
                            }
                        }.execute();
                        return;
                    }
                    controller = started;
                    status.setText("Servidor ativo • RMI " + started.rmiPort()
                            + " • TCP " + started.progressPort());
                    stop.setEnabled(true);
                    refresh.start();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    status.setText("Inicialização interrompida");
                    start.setEnabled(true);
                } catch (ExecutionException failure) {
                    status.setText("Falha ao iniciar");
                    start.setEnabled(true);
                    showError(failure.getCause());
                }
            }
        }.execute();
    }

    private void stopServer() {
        ServerController active = controller;
        if (active == null) return;
        controller = null;
        refresh.stop();
        stop.setEnabled(false);
        model.replace(List.of());
        totals.setText("Nenhuma tarefa no painel");
        status.setText("Parando...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                active.close();
                return null;
            }

            @Override
            protected void done() {
                status.setText("Servidor parado");
                if (!closing) start.setEnabled(true);
            }
        }.execute();
    }

    private void refreshJobs() {
        ServerController active = controller;
        if (active == null || refreshing) return;
        refreshing = true;
        new SwingWorker<DisplayRows, Void>() {
            @Override protected DisplayRows doInBackground() {
                return buildRows(active.monitorJobs());
            }

            @Override protected void done() {
                refreshing = false;
                if (closing || controller != active) return;
                try {
                    renderRows(get());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException failed) {
                    status.setText("Falha ao atualizar tarefas");
                }
            }
        }.execute();
    }

    private static DisplayRows buildRows(List<JobDetails> jobs) {
        List<Object[]> rows = new ArrayList<>(jobs.size());
        int queued = 0;
        int running = 0;
        int completed = 0;
        for (JobDetails job : jobs) {
            var p = job.parameters();
            var snapshot = job.snapshot();
            if (snapshot.status() == JobStatus.QUEUED) queued++;
            else if (snapshot.status() == JobStatus.RUNNING) running++;
            else completed++;
            rows.add(new Object[] {
                    snapshot.id(), UiStatus.label(snapshot.status()),
                    String.format(Locale.ROOT, "%.1f%%", 100 * snapshot.progress()),
                    job.mode() == null ? "—" : job.mode(),
                    MoneyFormatter.brl(p.initialPrice()), MoneyFormatter.brl(p.strikePrice()),
                    p.annualRiskFreeRate(),
                    p.annualVolatility(), p.maturityYears(), p.trajectories(), p.seed(),
                    price(snapshot.partialEstimate()), price(snapshot.result()),
                    job.brlPerUsd() == null ? "—" : MoneyFormatter.rateForCsv(job.brlPerUsd()),
                    priceUsd(snapshot.partialEstimate(), job.brlPerUsd()),
                    priceUsd(snapshot.result(), job.brlPerUsd())
            });
        }
        return new DisplayRows(rows, queued, running, completed);
    }

    private void renderRows(DisplayRows display) {
        ServerTable.applyKeepingSelection(table, display.rows());
        totals.setText("No painel: " + display.rows().size() + "  •  Na fila: "
                + display.queued() + "  •  Executando: " + display.running()
                + "  •  Finalizadas: " + display.completed());
    }

    private static String price(PriceEstimate estimate) {
        return estimate == null ? "—" : MoneyFormatter.brl(estimate.price());
    }

    private static String priceUsd(PriceEstimate estimate, BigDecimal brlPerUsd) {
        return estimate == null || brlPerUsd == null ? "—"
                : MoneyFormatter.usd(estimate.price(), brlPerUsd);
    }
    private void showError(Throwable failure) {
        JOptionPane.showMessageDialog(this, UiErrors.message(failure),
                "Erro", JOptionPane.ERROR_MESSAGE);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ServerWindow().setVisible(true));
    }
}
