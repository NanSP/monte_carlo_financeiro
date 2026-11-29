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
tempo. A rodada de um milhão é uma demonstração local, não substitui a
entrada maior de 100 milhões nem ensaios em máquinas distintas.
