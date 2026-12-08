# Evolução do projeto

Esta lista segue a proposta do Tema 6 da AV3. Cada etapa deve terminar com uma demonstração reproduzível e uma verificação automática.

1. [x] **Referência de cálculo.** Simulação sequencial de opção europeia, geração por semente e índice, intervalo de confiança e comparação com Black–Scholes.
2. [x] **Paralelismo local.** Divisão estática e dinâmica entre threads, com a mesma sequência de trajetórias e resultado final igual ao sequencial.
3. [x] **Medição inicial.** Benchmark em CSV com tempo mediano, speedup e eficiência; verificações de fronteira e esteira para pull requests.
4. [x] **Ciclo de vida das tarefas.** UUID, fila limitada, limite de execuções, progresso, resultado, falha, cancelamento e liberação do registro após consulta.
5. [x] **Cliente e servidor.** Submissão por Java RMI; acompanhamento do progresso por socket TCP; resultado final e cancelamento acessíveis ao cliente. Testar múltiplos clientes simultâneos.
6. [x] **MPJ Express.** Distribui blocos por rank, usa Bcast e Send/Recv e faz redução ordenada no rank 0. A comparação exata passou nos dispositivos multicore e niodev, com três processos separados na mesma máquina. Se a equipe tiver cinco integrantes, executar também em duas máquinas do laboratório.
7. [x] **OpenCL.** O núcleo OpenCL C e a integração Java/JOCL foram implementados e testados em GPU AMD. A CI está configurada para PoCL/CPU; execução confirmada no GitHub com PoCL/CPU.
8. [x] **Validação e apresentação local.** Rodada de 100 milhões de trajetórias verificada nas quatro famílias, CSV e tabela ampliados em docs/benchmark.md e roteiro em docs/demo.md.
9. [x] **Interfaces de desktop.** Cliente Swing coleta dados, envia por RMI e mostra progresso TCP; servidor Swing exibe parâmetros e avanço das tarefas. Consulte docs/interface.md.

10. [x] **CSV em lote.** Importação do Excel com leitura em fluxo, concorrência limitada, progresso, cancelamento e resultados por linha. Testes unitário e de regressão estão na CI; consulte docs/interface.md.

11. [x] **Moedas nos resultados.** Preços e intervalos em BRL e USD, com cotação BRL por USD informada no cliente e registrada na saída CSV. O cálculo original permanece em BRL.

## Pendências condicionais

Executar MPJ entre duas máquinas do laboratório caso a equipe tenha cinco integrantes. Ensaios prolongados e falhas físicas de rede exigem o ambiente de laboratório. A validação local de 100 milhões e o roteiro de demonstração estão concluídos.
