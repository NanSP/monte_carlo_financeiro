# Monte Carlo financeiro

Projeto da AV3 de Sistemas Distribuídos para estimar o preço de uma opção europeia de compra por simulação de Monte Carlo.

## Como o sistema funciona hoje

O cliente envia um pedido ao servidor por Java RMI. O pedido contém preço inicial, preço de exercício, taxa de juros, volatilidade, prazo, número de trajetórias e semente. O servidor devolve um UUID, coloca a tarefa em uma fila limitada e a executa quando há uma vaga. O cliente recebe estados e estimativas parciais por socket TCP; por RMI, pode consultar o resultado, cancelar a tarefa e liberar seu registro.

Cada trajetória simula o preço da opção no vencimento. A média dos pagamentos descontados produz o preço estimado; o sistema também calcula um intervalo de confiança de 95%. A versão sequencial é a referência. Duas versões com threads usam os mesmos índices de trajetória: STATIC reparte faixas fixas e DYNAMIC distribui blocos livres conforme as threads terminam. O resultado final é combinado na ordem dos blocos para permanecer reproduzível. Consulte docs/algorithm.md e docs/network.md.

O cliente de linha de comando aceita todos os parâmetros da opção e preserva a forma curta com valores padrão. A API RMI recebe os mesmos parâmetros. O CSV em lote é lido no cliente em fluxo; cada linha segue por RMI, sem enviar o arquivo inteiro ao servidor. O socket TCP acompanha o andamento das tarefas, conforme a alternativa prevista no requisito.

## Interfaces de desktop

O cliente Swing recebe os parâmetros da opção, envia a tarefa por RMI e mostra o progresso recebido por TCP, a estimativa parcial e o resultado. O painel do servidor inicia os serviços e mostra os parâmetros, o modo, o avanço das tarefas e os valores em BRL e USD quando a cotação foi enviada. Instruções e limites estão em docs/interface.md.

Abra em dois terminais PowerShell:

    .\scripts\run-desktop.ps1 -Role servidor

    .\scripts\run-desktop.ps1 -Role cliente

Execute os comandos na pasta do projeto. O script também procura o Maven instalado pelo Maven Wrapper quando ele não está no PATH.

## Planilhas CSV e relatórios

Na janela do cliente, escolha **Importar CSV em lote**, selecione uma planilha CSV e informe um nome novo para o arquivo de resultados. Cada linha válida vira uma tarefa; o limite de simulações simultâneas controla quantas são enviadas ao mesmo tempo. O cliente mostra o andamento e mantém a planilha original intacta. A cotação de reais por dólar é informada manualmente. O cálculo permanece em BRL; o resultado também apresenta os valores convertidos em USD.

Ao concluir uma importação, são criados dois arquivos na mesma pasta:

| Arquivo | Conteúdo |
| --- | --- |
| `lote-resultados.csv` | Uma linha por entrada, com estado, preço, intervalo de confiança, erro e valores em BRL e USD. |
| `lote-resultados-relatorio.csv` | Resumo daquela execução: total de linhas, sucessos, falhas, cancelamentos, tempo, vazão, taxa de sucesso e cotação usada. |

Os botões **Abrir resultados** e **Abrir relatório** ficam disponíveis ao término do lote. Arquivos existentes não são sobrescritos. Um lote cancelado também gera seu relatório, com os cancelamentos contabilizados. O exemplo `examples/parametros-lote-1000-com-erros.csv` contém 980 entradas válidas e 20 inválidas; as inválidas aparecem no resultado e contam como falhas no relatório. Há exemplos de 2, 100, 500, 1.000, 5.000, 10.000, 20.000 e 30.000 linhas. Formato, colunas e limitações estão em [docs/interface.md](docs/interface.md).

Para comparar **o mesmo CSV nos modos SEQUENTIAL, STATIC, DYNAMIC e OPENCL**, use o benchmark descrito em [docs/benchmark.md](docs/benchmark.md). Ele gera um relatório próprio para cada execução e um `relatorio-modos.csv` com tempo, vazão, speedup, eficiência nominal e divergências. O [relatório local dos sete exemplos menores](results/csv-exemplos-local-20261207.csv) contém 28 medições: nenhuma divergência; o exemplo com erros teve 98% de aproveitamento e os demais, 100%. Os tempos são de uma rodada local e não representam desempenho garantido em outras máquinas. Os CSVs de 20.000 e 30.000 linhas estão disponíveis para novas medições.

## Atendimento aos requisitos gerais

| Item | Situação | Evidência e adaptação necessária |
| --- | --- | --- |
| 1. Cliente RMI e TCP | Atende ao fluxo básico | PricingService recebe os parâmetros por RMI; ProgressTcpServer envia estados e estimativas por TCP. O cliente de linha de comando aceita todos os parâmetros; NetworkResilienceCheck cobre desconexão TCP e encerramento; faltam testes de longa duração e perda de rede física. |
| 2. Servidor coordenador | Atende ao fluxo básico | JobCoordinator usa pool e fila limitados, UUID, estados, cancelamento e operações protegidas contra acesso concorrente. CoordinatorCheck e NetworkCheck exercitam limite da fila e oito clientes simultâneos. CoordinatorStressCheck exercita 48 submissões concorrentes, cancelamento de fila e encerramento. Ensaios prolongados em outras máquinas ainda são necessários. |
| 3. Cálculo sequencial | Atende | SequentialPricingEngine fornece a referência de resultado e tempo, com semente reproduzível e comparação com Black–Scholes. |
| 4. Threads com duas divisões | Atende | ThreadedPricingEngine oferece divisão estática e dinâmica; FoundationCheck compara ambas com a sequencial em diferentes tamanhos e números de threads. |
| 5. MPI com MPJ Express | Implementado e testado localmente | MpjPricingMain distribui blocos entre ranks, usa Bcast para parâmetros e Send/Recv para estados por bloco. A comparação exata com a sequencial passou com um e três ranks no dispositivo multicore e com três processos separados via niodev, todos em uma máquina. A CI confirmou as verificações; a execução entre duas máquinas ainda não foi testada. |
| 6. OpenCL | Implementado, PoCL confirmado na CI | OpenClPricingEngine usa um kernel OpenCL C por trajetória, lotes limitados e redução ordenada. Testes locais passaram em dispositivo AMD OpenCL. A esteira instala PoCL/CPU e executa testes unitários e de regressão; a execução dessa esteira foi confirmada no GitHub. |
| 7. Verificador e comparação | Atende localmente | FoundationCheck e BenchmarkMain cobrem os modos locais CPU. MPJ verifica igualdade exata com a sequencial; os testes OpenCL comparam preço e intervalo com tolerância de 0,0001. A tabela das quatro famílias inclui 100 milhões de trajetórias em docs/benchmark.md; medições entre máquinas ainda estão pendentes. |

## Decisões do projeto

- Java 17 mantém cliente, servidor, simulação e versão MPJ no mesmo ecossistema. A comunicação RMI fica restrita ao controle da tarefa; o TCP transmite atualizações de progresso sem chamadas repetidas do cliente.
- A fila e o número de tarefas simultâneas são limitados para evitar que muitos clientes esgotem a máquina. Cada tarefa tem um UUID e estados explícitos, o que permite acompanhar, cancelar e recuperar o resultado.
- A semente junto ao índice de cada trajetória determina o número aleatório. Assim, a distribuição entre threads ou processos não muda quais trajetórias são calculadas. Blocos de 8192 trajetórias permitem comparar os resultados locais de forma exata.
- A divisão STATIC é simples e tem pouco custo de coordenação; a DYNAMIC redistribui blocos quando trabalhadores terminam em tempos diferentes. Medir as duas mostra se a flexibilidade compensa esse custo.
- O host OpenCL usa Java e o núcleo usa OpenCL C, linguagem própria dos kernels. PoCL permite executar o mesmo núcleo na CPU do laboratório; o teste local usou uma GPU AMD. Como funções matemáticas podem arredondar de forma diferente, a verificação OpenCL usa tolerância absoluta de 0,0001 para preço, limites do intervalo e erro padrão.
- A serialização Java do canal TCP exige cliente e servidor na mesma versão do projeto e é adequada ao protótipo em ambiente de laboratório confiável. Uma implantação para usuários externos exigiria protocolo e controles de acesso próprios.

## Compilar, testar e medir

Requer JDK 17 ou superior. O POM resolve MPJ e JOCL automaticamente; para executar MPJ, baixe o runtime oficial conforme docs/distributed.md. Com Maven instalado, execute:

    mvn verify

Os checks são classes executáveis chamadas separadamente pela [esteira de pull requests](.github/workflows/pr-checks.yml). Entre eles estão `BatchReportUnitCheck` (métricas e proteção contra sobrescrita), `CsvBatchRegressionCheck` (importação, relatório e cancelamento) e `CsvBatchBenchmarkUnitCheck`/`CsvBatchBenchmarkRegressionCheck` (comparação entre modos, incluindo OpenCL). A esteira também cobre cálculo, servidor, interface, RMI/TCP e MPJ com um e três ranks, inclusive com niodev em processos separados. `mvn verify` compila essas classes, mas não executa por si só os checks com método `main`; a CI os chama explicitamente. A política de testes para mudanças de código está em [AGENTS.md](AGENTS.md).

No Windows, para gerar CSV com tempo mediano, speedup e eficiência:

    .\scripts\benchmark.ps1 -Trajectories 1000000 -Workers 4 -Repetitions 5

Veja docs/interface.md para as janelas, docs/benchmark.md para a metodologia e a tabela de 100 milhões, docs/demo.md para o roteiro de apresentação e docs/distributed.md para MPJ e OpenCL. Para iniciar o servidor e usar o cliente, veja docs/network.md. O plano de evolução está em docs/evolucao.md.

## Próximas adaptações

1. Esteira PoCL/CPU e niodev confirmada no GitHub; repetir o MPJ em duas máquinas do laboratório se exigido pela equipe.
2. Tabela comparativa das quatro famílias concluída em docs/benchmark.md, com script e CSV local.
3. Cliente de linha de comando ampliado para receber todos os parâmetros, com testes unitário e de regressão.
4. Checks de carga, desconexão TCP, cancelamento e encerramento incluídos na CI. A medição local de 100 milhões e o roteiro de demonstração estão concluídos; ensaios prolongados e entre máquinas permanecem condicionais ao ambiente de laboratório.
5. Interfaces Swing de cliente e servidor adicionadas; os dados da opção são informados no formulário e os testes headless integram a CI.
