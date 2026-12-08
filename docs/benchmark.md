# Comparação de desempenho

O comando mede três motores com os mesmos parâmetros: preço inicial 100,
exercício 100, taxa anual 5%, volatilidade anual 20%, prazo de um ano e
semente 42 por padrão. A entrada sugerida na AV3 é de 100 milhões de
trajetórias; comece com um milhão para conferir a execução.

No Windows, com JDK 17 ou superior:

```powershell
.\scripts\benchmark.ps1 -Trajectories 1000000 -Workers 4 -Repetitions 5
```

Para a medição maior, altere `-Trajectories` para `100000000`. A saída é CSV;
ela pode ser redirecionada para um arquivo para compor a tabela do relatório.
O programa aquece os três motores com até 100 mil trajetórias, alterna a
ordem de execução entre repetições e usa a mediana dos tempos. Ele interrompe
a comparação se qualquer resultado diferir da referência sequencial.

`speedup = tempo_sequencial / tempo_paralelo`.
`efficiency = speedup / número_de_trabalhadores_ativos`.
O tempo inclui a criação e o encerramento do pool de threads e a redução
dos resultados. A mediana reduz o efeito de pausas ocasionais, mas não
elimina variação de JIT, coleta de lixo ou carga de outras aplicações.
Use a mesma máquina, JDK e número de repetições nas comparações apresentadas.

## Comparação das quatro famílias

Execute no Windows, com JDK 17+, Maven, MPJ Express (MPJ_HOME) e um
dispositivo OpenCL com FP64:

    .\scripts\compare-all.ps1 -Trajectories 1000000 -Workers 4 -Ranks 3 -Repetitions 3 -Seed 42 -OpenClDeviceLabel 'AMD Radeon(TM) Graphics'

O script compila o projeto, executa o benchmark sequencial e as divisões STATIC
e DYNAMIC, roda o MPJ com três ranks e --verify, e mede OpenCL com
comparação à referência sequencial. A saída é results/comparison.csv por
padrão. Use -Output para preservar diferentes rodadas. Para
-MpjDevice niodev, prepare antes o arquivo de máquinas e os daemons MPJ;
o script não inicia daemons remotos.

Medição local em 29/11/2026: Windows, AMD Ryzen 7 5700U (16 processadores
lógicos), GPU AMD Radeon(TM) Graphics, Java 21, MPJ Express 0.44,
1.000.000 de trajetórias, semente 42, três repetições. Parâmetros da opção:
S0=100, K=100, r=0,05, volatilidade=0,20 e prazo=1 ano.
Os dados brutos estão em [comparison-local.csv](../results/comparison-local.csv).

| Modo | Trabalhadores | Mediana (ms) | Speedup | Eficiência | Verificação |
| --- | ---: | ---: | ---: | ---: | --- |
| Sequencial | 1 | 59,046 | 1,0000 | 1,0000 | exata |
| Threads STATIC | 4 | 19,063 | 3,0973 | 0,7743 | exata |
| Threads DYNAMIC | 4 | 16,440 | 3,5916 | 0,8979 | exata |
| MPJ multicore | 3 ranks | 71,383 | 0,8272 | 0,2757 | exata |
| OpenCL (GPU AMD) | N/A | 119,321 | 0,4949 | N/A | tolerância 0,0001 |

Todas as versões produziram preço 10,4531448859 e intervalo de 95% de
10,4242614831 a 10,4820282886 nesta execução. O speedup divide a mediana
sequencial pela mediana de cada modo; a eficiência divide o speedup pelo
número de threads ou ranks. Ela não é definida para GPU, pois uma unidade de
execução OpenCL não equivale a uma thread Java ou rank MPI.

A medição sequencial e a das threads inclui a chamada completa do motor.
No MPJ, o cronômetro começa após a barreira entre ranks e termina quando
o rank 0 conclui a redução; não inclui a inicialização dos processos.
No OpenCL, inclui criação do contexto, compilação do kernel, transferência e
redução no host. As fronteiras diferentes limitam comparações absolutas de
tempo. A rodada de um milhão é uma demonstração inicial; a entrada maior está registrada abaixo. Ensaios em máquinas distintas continuam separados desta comparação.

## Validação com 100 milhões de trajetórias

Executada em 29/11/2026 no mesmo equipamento descrito acima, com quatro
threads, três ranks MPJ multicore, GPU AMD, três repetições e semente 42.
O comando foi:

    .\scripts\compare-all.ps1 -Trajectories 100000000 -Workers 4 -Ranks 3 -Repetitions 3 -Seed 42 -OpenClDeviceLabel 'AMD Radeon(TM) Graphics' -Output 'results/comparison-100m-local.csv'

Os dados brutos estão em [comparison-100m-local.csv](../results/comparison-100m-local.csv).

| Modo | Trabalhadores | Mediana (ms) | Speedup | Eficiência | Verificação |
| --- | ---: | ---: | ---: | ---: | --- |
| Sequencial | 1 | 5.578,630 | 1,0000 | 1,0000 | referência |
| Threads STATIC | 4 | 1.484,503 | 3,7579 | 0,9395 | exata |
| Threads DYNAMIC | 4 | 1.488,052 | 3,7489 | 0,9372 | exata |
| MPJ multicore | 3 ranks | 2.266,238 | 2,4616 | 0,8205 | exata |
| OpenCL (GPU AMD) | N/A | 3.298,221 | 1,6914 | N/A | tolerância 0,0001 |

As cinco saídas registraram preço 10,4494862788 e intervalo de confiança
de 95% de 10,4466014554 a 10,4523711022. O valor analítico do programa,
10,4505756193, está dentro do intervalo. A verificação separada do CSV
confirmou cinco linhas, entrada e semente iguais, tempos positivos e
concordância com a referência. A equivalência de tempos ainda está limitada
pelas fronteiras de medição descritas acima. O MPJ foi medido em multicore
na mesma máquina; a rodada não demonstra desempenho entre máquinas.

## Benchmark de planilhas CSV

Os arquivos `examples/parametros-lote-20000.csv` e
`examples/parametros-lote-30000.csv` não fixam o modo. O benchmark envia
**cada um deles quatro vezes**, uma por modo disponível no serviço RMI:
SEQUENTIAL, STATIC, DYNAMIC e OPENCL. Assim, cada modo recebe os mesmos
parâmetros. O mesmo relatório também aceita os exemplos de 100, 500,
1.000, 5.000 e 10.000 linhas, além do exemplo introdutório de duas linhas
e do arquivo de 1.000 linhas com erros.
Nos CSVs com coluna `modo`, o benchmark usa o modo da rodada para cada
linha válida, sem alterar o arquivo original. Linhas inválidas continuam
inválidas e entram nas contagens de falhas. A importação normal continua
respeitando o modo indicado em cada linha. MPJ permanece no benchmark
distribuído separado.

No PowerShell, na pasta do projeto:

```powershell
.\scripts\run-desktop.ps1 -BuildOnly
$deps = (Get-Content target/runtime-classpath.txt -Raw).Trim()
$saida = 'results/csv-benchmark-' + (Get-Date -Format 'yyyyMMdd-HHmmss')
java -cp "target/classes;$deps" br.uneb.montecarlo.ui.CsvBatchBenchmark `
  examples/parametros-lote-20000.csv examples/parametros-lote-30000.csv `
  $saida 2 2 '5,20'
```

Para gerar métricas dos outros arquivos em uma única rodada, use a forma
`--files` e uma pasta de saída nova:

```powershell
$deps = (Get-Content target/runtime-classpath.txt -Raw).Trim()
$saida = 'results/csv-exemplos-' + (Get-Date -Format 'yyyyMMdd-HHmmss')
$arquivos = @(
  'examples/parametros-lote.csv',
  'examples/parametros-lote-100.csv',
  'examples/parametros-lote-500.csv',
  'examples/parametros-lote-1000.csv',
  'examples/parametros-lote-1000-com-erros.csv',
  'examples/parametros-lote-5000.csv',
  'examples/parametros-lote-10000.csv'
)
java -cp "target/classes;$deps" br.uneb.montecarlo.ui.CsvBatchBenchmark `
  --files $saida 2 2 '5,20' $arquivos
```

Os dois números depois da pasta são, respectivamente, o máximo de tarefas
simultâneas e o número de workers internos dos motores com threads. O comando
inicia um servidor local temporário, verifica se OpenCL funciona antes de
iniciar a carga e grava um CSV de resultados por arquivo e modo, além de
um relatório individual para cada execução e `relatorio-modos.csv` para a
comparação entre modos. Escolha uma pasta nova para cada execução. Com PoCL, OpenCL
usa a CPU; o relatório mede esse dispositivo, sem fingir que há uma GPU.
O motor OpenCL atual cria contexto e compila o kernel por tarefa; em 50.000
linhas esse custo pode dominar o tempo total e a execução pode ser longa.

`tempoTotalMs` inclui leitura do CSV, envio RMI, acompanhamento TCP, cálculo
e gravação da saída. `vazaoLinhasPorSegundo` conta resultados concluídos por
segundo. `taxaSucessoPercentual` é sucessos divididos por linhas; o
`aproveitamentoPercentual` desconta também resultados que divergem da
referência sequencial. O benchmark compara preços por número da linha,
independentemente da ordem de conclusão: tolerância 0,0001 para OpenCL e
1e-10 para os modos de CPU.
As colunas `linhasValidas` e `linhasInvalidas` distinguem entradas corretas
dos erros intencionais do exemplo misto. Nesse arquivo, 980 sucessos e 20
linhas inválidas correspondem a 98% de taxa de sucesso e aproveitamento,
desde que não haja falhas adicionais nem divergências.

`speedupVsSequencial` divide o tempo sequencial pelo tempo do modo para o
mesmo CSV. O sequencial usa uma tarefa de lote por vez; os demais usam o
paralelismo informado. `eficienciaCpuNominalPercentual` divide o speedup
pelo produto de tarefas simultâneas e workers internos configurados. Essa
é uma medida nominal: entradas pequenas podem ativar menos workers. Para
OPENCL a coluna fica vazia, pois threads Java não medem ocupação de GPU ou
PoCL. Cada modo é medido uma vez; repita o comando com pastas diferentes
para observar a variação de tempo.

A CI valida a estrutura de todos os exemplos, as fórmulas do relatório e
executa uma regressão pequena com modo explícito, linha inválida e os
quatro motores, incluindo OpenCL. As cargas completas são manuais para
não bloquear cada PR.

### Medição local dos exemplos

Uma rodada local em 07/12/2026 mediu os sete exemplos com duas tarefas
simultâneas, dois workers internos e cotação de R$ 5,20 por US$ 1. Os tempos
abaixo são do fluxo completo em milissegundos; o
[relatório CSV](../results/csv-exemplos-local-20261207.csv) registra também
vazão, speedup, eficiência nominal, falhas e divergências por modo.

| Arquivo | Sequencial | STATIC | DYNAMIC | OpenCL | Aproveitamento |
| --- | ---: | ---: | ---: | ---: | ---: |
| 2 linhas | 237,980 | 53,480 | 50,575 | 199,956 | 100% |
| 100 linhas | 311,426 | 165,400 | 165,518 | 5.992,928 | 100% |
| 500 linhas | 806,207 | 490,351 | 487,436 | 27.286,618 | 100% |
| 1.000 linhas | 1.306,713 | 790,473 | 771,497 | 53.112,919 | 100% |
| 1.000 linhas com erros | 864,940 | 583,607 | 554,862 | 51.921,450 | 98% |
| 5.000 linhas | 4.400,315 | 2.795,429 | 2.779,417 | 267.093,161 | 100% |
| 10.000 linhas | 8.617,109 | 5.659,110 | 6.503,812 | 535.051,518 | 100% |

As 28 execuções tiveram zero divergências. O arquivo com erros teve 980
sucessos e 20 linhas inválidas em cada modo, sem falhas adicionais. Cada modo
foi medido uma vez na mesma máquina; os tempos são observações locais, não
estimativas estáveis de desempenho. O custo de criar o contexto OpenCL e
compilar o kernel em cada tarefa domina estes lotes. A coluna
`arquivoResultados` do relatório aponta para as saídas locais em `target/`,
que não são versionadas.
