# MPJ Express e OpenCL

As duas versões usam os mesmos parâmetros e índices de trajetória da referência sequencial. A versão MPJ reúne estados de blocos no rank 0, em ordem de índice, e exige igualdade exata com o resultado Java sequencial. A versão OpenCL calcula pagamentos no dispositivo e reduz blocos no host; o verificador aceita diferença absoluta de até 0,0001 em preço, limites do intervalo e erro padrão.

## Dependências

- MPJ Express 0.44: baixe o pacote oficial em https://mpjexpress.sourceforge.net/download.php e defina MPJ_HOME para a pasta extraída. O POM resolve org.mpjexpress:mpj:0.44 pelo repositório Invesdwin OSS. O pacote oficial fornece o launcher e os daemons usados na execução.
- JOCL 2.0.6: o Maven baixa a dependência declarada no pom.xml. O programa precisa também de um runtime OpenCL. A CI instala PoCL na CPU; uma GPU com suporte a FP64 também funciona. Consulte https://github.com/gpu/JOCL e https://portablecl.org/docs/html/install.html.

No Windows, com MPJ_HOME definido:

    mvn verify

## Verificar MPJ

O comando abaixo usa Bcast para os parâmetros, Send/Recv para os estados dos blocos e compara a estimativa final com a referência sequencial:

    mpjrun.bat -np 3 -dev multicore -cp target/classes br.uneb.montecarlo.simulation.mpj.MpjPricingMain 100 100 0.05 0.2 1 8193 42 --verify

Para testar processos separados em cluster, configure o arquivo machines e os daemons conforme o guia oficial do MPJ Express; execute o mesmo programa com -dev niodev. A execução multicore testa a comunicação MPI, mas não comprova a implantação entre processos ou máquinas. O teste local com niodev e três processos separados passou; a CI foi configurada para repeti-lo em Linux. A validação entre duas máquinas permanece pendente.

## Verificar OpenCL

A CI instala PoCL/CPU e executa OpenClUnitCheck, OpenClRegressionCheck e NetworkCheck. No ambiente local, confirme um dispositivo OpenCL com FP64 e execute as mesmas classes com JOCL e as classes do projeto no classpath. O modo OPENCL também pode ser enviado ao servidor por RMI.

O kernel está em src/main/resources/opencl/monte_carlo.cl. O host processa lotes de 65536 trajetórias para limitar a memória; por enquanto a redução final é feita em Java. O tempo de transferência e redução deve entrar na comparação de desempenho futura.
