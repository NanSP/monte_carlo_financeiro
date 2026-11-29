# Evolução do projeto

Esta lista segue a proposta do Tema 6 da AV3. Cada etapa deve terminar com uma demonstração reproduzível e uma verificação automática.

1. [x] **Referência de cálculo.** Simulação sequencial de opção europeia, geração por semente e índice, intervalo de confiança e comparação com Black–Scholes.
2. [x] **Paralelismo local.** Divisão estática e dinâmica entre threads, com a mesma sequência de trajetórias e resultado final igual ao sequencial.
3. [x] **Medição inicial.** Benchmark em CSV com tempo mediano, speedup e eficiência; verificações de fronteira e esteira para pull requests.
4. [x] **Ciclo de vida das tarefas.** UUID, fila limitada, limite de execuções, progresso, resultado, falha, cancelamento e liberação do registro após consulta.
5. [x] **Cliente e servidor.** Submissão por Java RMI; acompanhamento do progresso por socket TCP; resultado final e cancelamento acessíveis ao cliente. Testar múltiplos clientes simultâneos.
6. [x] **MPJ Express.** Distribui blocos por rank, usa Bcast e Send/Recv e faz redução ordenada no rank 0. A comparação exata passou nos dispositivos multicore e niodev, com três processos separados na mesma máquina. Se a equipe tiver cinco integrantes, executar também em duas máquinas do laboratório.
7. [x] **OpenCL.** O núcleo OpenCL C e a integração Java/JOCL foram implementados e testados em GPU AMD. A CI está configurada para PoCL/CPU; execução confirmada no GitHub com PoCL/CPU.
8. [ ] **Validação e apresentação.** Rodar a entrada grande sugerida, verificar resultados e intervalos de confiança, ampliar a tabela de tempos/speedup/eficiência e preparar scripts de demonstração e instruções de execução.

## Próxima etapa

A esteira PoCL/CPU e niodev foi confirmada no GitHub. A tabela local das quatro famílias, o CSV e o script de reprodução estão em docs/benchmark.md. O cliente de linha de comando já aceita todos os parâmetros. Os checks de carga, desconexão TCP, cancelamento e encerramento já estão na esteira. Próximo passo: medir a entrada grande, ampliar a tabela e executar MPJ entre máquinas, se necessário.
