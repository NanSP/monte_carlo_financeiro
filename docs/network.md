# Cliente e servidor

O controle usa Java RMI e o progresso usa TCP. O servidor mantém uma fila limitada e
usa UUID para identificar cada tarefa. O RMI expõe `submit`, `snapshot`, `cancel`,
`forget` e `progressPort`. Os modos disponíveis são SEQUENTIAL, STATIC, DYNAMIC e OPENCL. O modo OPENCL
requer um dispositivo com suporte a FP64. A submissão rejeita tarefas quando a fila está cheia.
O cliente desktop usa a sobrecarga submit com a cotação manual BRL por USD.
A cotação acompanha a tarefa como metadado para exibição no servidor;
o cálculo permanece em BRL. A forma antiga de submit continua disponível.

## Executar

Compile com JDK 17 ou superior. O POM baixa as dependências; para executar MPJ, veja docs/distributed.md:

```powershell
mvn verify
```

Em um terminal, inicie o servidor (portas RMI 1099, objeto remoto 1100 e TCP 1101):

```powershell
java -cp target/classes br.uneb.montecarlo.server.ServerMain
```

Em outro terminal, submeta uma tarefa com 1 milhão de trajetórias e semente 42:

```powershell
java -cp target/classes br.uneb.montecarlo.client.ClientMain 127.0.0.1 1099 submit DYNAMIC 1000000 42
```

O cliente imprime o UUID, os estados e as estimativas parciais até o resultado final.
Para consultar ou cancelar uma tarefa de outro terminal, use `status UUID` ou
`cancel UUID` nos três últimos argumentos. Use `forget UUID` após consumir o
resultado para liberar o registro. `submit` espera o estado final; `cancel` pode
ser chamado de outro processo enquanto ele espera.

As portas e limites do servidor podem ser definidos com
`ServerMain rmiPort tcpPort servicePort concurrentJobs queueCapacity`.
Para acesso de outra máquina, defina `-Djava.rmi.server.hostname=IP_DO_SERVIDOR`
antes de `-cp`, libere as três portas no firewall e use o IP do servidor no cliente.

## Protocolo TCP

O cliente abre uma conexão e envia uma linha ASCII `WATCH UUID` seguida de `\n`.
O servidor responde com objetos Java serializados do tipo `JobSnapshot`, um por
mudança de estado ou progresso, com uma confirmação a cada 30 segundos se não houver novidades.
O primeiro objeto é o estado atual; o último tem
estado `SUCCEEDED`, `FAILED` ou `CANCELLED`. A conexão é fechada depois do estado
terminal. Uma assinatura iniciada após a conclusão recebe esse estado imediatamente.
O servidor usa espera por notificação entre atualizações e encerra conexões abertas
no desligamento.

A serialização Java exige que cliente e servidor usem a mesma versão do projeto.
O protocolo foi pensado para execução em ambiente de laboratório confiável.

## Verificação

`NetworkCheck` usa o registro RMI e sockets reais. Ele verifica oito clientes
simultâneos, progresso parcial, resultado, cancelamento e liberação de tarefas.
A esteira de pull requests executa esse teste após a compilação. ClientMainUnitCheck valida a entrada, e ClientMainRegressionCheck exercita as formas curta e completa com RMI e TCP reais.

## Parâmetros completos pelo cliente

A forma curta continua disponível e usa S0=100, K=100, taxa=0,05,
volatilidade=0,20 e prazo=1 ano. Para informar toda a opção, use esta ordem:
modo, preço inicial, preço de exercício, taxa anual livre de risco,
volatilidade anual, prazo em anos, trajetórias e semente.

    java -cp target/classes br.uneb.montecarlo.client.ClientMain 127.0.0.1 1099 submit DYNAMIC 120 110 0.04 0.35 2 1000000 123

Números decimais usam ponto. Os modos de submissão são SEQUENTIAL, STATIC,
DYNAMIC e OPENCL. Valores inválidos são rejeitados antes de abrir a conexão
RMI. O modo OPENCL requer dispositivo compatível com FP64.

## Resiliência verificada

NetworkResilienceCheck acompanha uma tarefa com 16 assinantes TCP
simultâneos, envia uma requisição inválida e desconecta outro assinante
após receber o primeiro estado. Os clientes restantes recebem o resultado.
Em cenário separado, fecha o servidor TCP durante uma assinatura: o
cliente observa erro de I/O, e o encerramento do coordenador cancela a
tarefa ativa. O teste não simula perda da rede física entre máquinas.
