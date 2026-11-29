# Evolução do projeto

Esta lista segue a proposta do Tema 6 da AV3. Cada etapa deve terminar com uma demonstração reproduzível e uma verificação automática.

1. [x] **Referência de cálculo.** Simulação sequencial de opção europeia, geração por semente e índice, intervalo de confiança e comparação com Black–Scholes.
2. [x] **Paralelismo local.** Divisão estática e dinâmica entre threads, com a mesma sequência de trajetórias e resultado final igual ao sequencial.
3. [x] **Medição inicial.** Benchmark em CSV com tempo mediano, speedup e eficiência; verificações de fronteira e esteira para pull requests.
4. [x] **Ciclo de vida das tarefas.** UUID, fila limitada, limite de execuções, progresso, resultado, falha, cancelamento e liberação do registro após consulta.
5. [x] **Cliente e servidor.** Submissão por Java RMI; acompanhamento do progresso por socket TCP; resultado final e cancelamento acessíveis ao cliente. Testar múltiplos clientes simultâneos.
6. [ ] **MPJ Express.** Distribuir trajetórias por processo, enviar parâmetros com Bcast, combinar resultados com Reduce e validar contra a referência. Se a equipe tiver cinco integrantes, executar também em duas máquinas do laboratório.
7. [ ] **OpenCL.** Implementar o núcleo por trajetória, executá-lo com PoCL na CPU e, se disponível, em GPU. Integrar a versão ao coordenador quando exigido e comparar os resultados com tolerância numérica declarada.
8. [ ] **Validação e apresentação.** Rodar a entrada grande sugerida, verificar resultados e intervalos de confiança, registrar tabela de tempos/speedup/eficiência e preparar scripts de demonstração e instruções de execução.

## Próxima etapa

Implementar a distribuição de trajetórias com MPJ Express. A versão deve produzir uma estimativa compatível com a referência sequencial e incluir um comando reproduzível de execução.
