# Roteiro de demonstração

Ambiente: JDK 17+, Maven, MPJ Express 0.44 em MPJ_HOME e dispositivo
OpenCL com FP64. A medição registrada em docs/benchmark.md usou Windows,
Java 21, MPJ multicore e GPU AMD. Configure as dependências como explicado
em docs/distributed.md.

## 1. Compilar e conferir a esteira

    mvn verify

Esse comando compila os checks executáveis. A esteira em
.github/workflows/pr-checks.yml executa cada check, inclusive RMI/TCP,
MPJ multicore/niodev e OpenCL no PoCL/CPU.

## 2. Reproduzir a comparação grande

    .\scripts\compare-all.ps1 -Trajectories 100000000 -Workers 4 -Ranks 3 -Repetitions 3 -Seed 42 -OpenClDeviceLabel 'AMD Radeon(TM) Graphics' -Output 'results/comparison-100m-local.csv'

O script exige que cada versão concorde com a sequencial e grava a tabela
CSV. A saída local de referência desta etapa está em
results/comparison-100m-local.csv. Os tempos variam conforme máquina e
carga; confira os valores e a metodologia em docs/benchmark.md. Para uma
demonstração rápida, use um milhão de trajetórias e outro nome de arquivo.

## 3. Mostrar submissão e progresso

Em um terminal:

    java -cp target/classes br.uneb.montecarlo.server.ServerMain

Em outro terminal:

    java -cp target/classes br.uneb.montecarlo.client.ClientMain 127.0.0.1 1099 submit DYNAMIC 120 110 0.04 0.35 2 1000000 123

O cliente imprime o UUID, as atualizações recebidas por TCP e o resultado.
Use o UUID com status, cancel ou forget para demonstrar as operações RMI.
Os parâmetros completos e as portas estão em docs/network.md.

## 4. Mostrar MPJ e OpenCL separadamente

O script comparativo usa MPJ multicore. Para verificar o modo niodev com
processos separados, execute a etapa correspondente da esteira ou siga
docs/distributed.md para configurar máquinas e daemons. O modo OPENCL do
cliente requer runtime OpenCL com FP64; a esteira usa PoCL/CPU.

## 5. Mostrar as interfaces

Abra dois terminais PowerShell. No primeiro, execute
.\scripts\run-desktop.ps1 -Role servidor e clique em Iniciar servidor.
No segundo, execute .\scripts\run-desktop.ps1 -Role cliente, confira os
parâmetros do formulário e clique em Enviar simulação. O cliente mostra o
progresso e o resultado; o servidor mostra os dados recebidos e o estado
atual da tarefa. Detalhes em docs/interface.md.
