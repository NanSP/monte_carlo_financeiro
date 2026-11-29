# Ciclo de vida das tarefas

`JobCoordinator` limita simultaneamente as tarefas em execução e as tarefas
na fila. `submit(parâmetros, motor)` devolve um UUID; se a fila estiver cheia,
lança `RejectedExecutionException` sem registrar uma tarefa rejeitada.

Estados: `QUEUED → RUNNING → SUCCEEDED` ou `FAILED`. Uma tarefa em fila ou
execução também pode passar para `CANCELLED`. Estados finais não mudam.
`snapshot(id)` devolve uma visão imutável com progresso, estimativa parcial,
resultado ou erro. `await(id, prazo, unidade)` espera sem sondagem ativa;
`cancel(id)` interrompe a execução e libera imediatamente um lugar na fila
quando a tarefa ainda não começou. `forget(id)` libera o registro de uma
tarefa finalizada depois que o cliente coletar seus dados.

Os motores sequencial e com threads publicam progresso ao concluir blocos.
A estimativa parcial do motor com threads combina blocos na ordem em que
terminam; por isso ela pode variar nos últimos bits entre execuções. O
resultado final continua combinando blocos por índice e permanece igual ao
resultado sequencial.

O coordenador não abre portas de rede diretamente. A interface RMI e o canal TCP
já usam essa API; consulte docs/network.md.

## Verificação sob carga

CoordinatorStressCheck inicia 48 submissões concorrentes com os quatro
trabalhadores ocupados. Confere 16 tarefas aceitas, 32 rejeitadas, seis
cancelamentos ainda na fila, reposição dessas seis vagas e limite de
concorrência. Também fecha o coordenador com tarefas em execução e em fila,
verifica o estado CANCELLED, a saída dos trabalhadores interrompidos e a
rejeição de novas tarefas. A sincronização usa travas de contagem e prazos;
não depende de pausas fixas.
