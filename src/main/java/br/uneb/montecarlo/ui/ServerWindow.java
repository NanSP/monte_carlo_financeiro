package br.uneb.montecarlo.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.math.BigDecimal;
import java.util.List;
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
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import javax.swing.table.DefaultTableModel;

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
    private final JLabel totals = new JLabel("Nenhuma tarefa recebida");
    private final DefaultTableModel model = new DefaultTableModel(new Object[] {
            "ID", "Estado", "Progresso", "Modo", "S0 (BRL)", "K (BRL)", "Taxa", "Volatilidade",
            "Prazo", "Trajetórias", "Semente", "Estimativa parcial (BRL)", "Preço final (BRL)",
            "Cotação (BRL/USD)", "Estimativa parcial (USD)", "Preço final (USD)"
    }, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final Timer refresh = new Timer(500, ignored -> refreshJobs());
    private ServerController controller;
    private boolean closing;

    public ServerWindow() {
        super("Monte Carlo financeiro • Servidor");
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(1050, 580));
        setLayout(new BorderLayout(10, 10));

        JPanel config = new JPanel(new GridLayout(2, 5, 8, 4));
        config.setBorder(BorderFactory.createTitledBorder("Configuração do servidor"));
        config.add(new JLabel("Porta RMI"));
        config.add(new JLabel("Porta TCP"));
        config.add(new JLabel("Porta do serviço"));
        config.add(new JLabel("Tarefas simultâneas"));
        config.add(new JLabel("Capacidade da fila"));
        config.add(rmiPort);
        config.add(tcpPort);
        config.add(servicePort);
        config.add(concurrent);
        config.add(queue);

        JPanel header = new JPanel(new BorderLayout());
        header.add(config, BorderLayout.CENTER);
        JPanel actions = new JPanel();
        actions.add(start);
        actions.add(stop);
        stop.setEnabled(false);
        header.add(actions, BorderLayout.SOUTH);
        add(header, BorderLayout.NORTH);

        JTable table = new JTable(model);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.setRowHeight(24);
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
                closing = true;
                refresh.stop();
                if (controller != null) controller.close();
                dispose();
            }
        });
        pack();
        setLocationRelativeTo(null);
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
                        started.close();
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
        model.setRowCount(0);
        totals.setText("Nenhuma tarefa recebida");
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
        if (active == null) return;
        List<JobDetails> jobs = active.jobs();
        model.setRowCount(0);
        int queued = 0;
        int running = 0;
        int completed = 0;
        for (JobDetails job : jobs) {
            var p = job.parameters();
            var snapshot = job.snapshot();
            if (snapshot.status() == JobStatus.QUEUED) queued++;
            else if (snapshot.status() == JobStatus.RUNNING) running++;
            else completed++;
            model.addRow(new Object[] {
                    snapshot.id(), snapshot.status(),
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
        totals.setText("Recebidas: " + jobs.size() + "  •  Na fila: " + queued
                + "  •  Executando: " + running + "  •  Finalizadas: " + completed);
    }

    private static String price(PriceEstimate estimate) {
        return estimate == null ? "—" : MoneyFormatter.brl(estimate.price());
    }

    private static String priceUsd(PriceEstimate estimate, BigDecimal brlPerUsd) {
        return estimate == null || brlPerUsd == null ? "—"
                : MoneyFormatter.usd(estimate.price(), brlPerUsd);
    }
    private void showError(Throwable failure) {
        JOptionPane.showMessageDialog(this, failure.getMessage(),
                "Erro", JOptionPane.ERROR_MESSAGE);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ServerWindow().setVisible(true));
    }
}
