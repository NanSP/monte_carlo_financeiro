# Interfaces de cliente e servidor

As duas interfaces usam Swing, incluído no JDK 17. O cliente mantém a
submissão por RMI e o acompanhamento por TCP; o servidor usa o mesmo
coordenador e os mesmos motores do programa de linha de comando. Nenhuma
biblioteca de interface foi adicionada.

## Abrir no Windows

Em dois terminais PowerShell, na pasta do projeto:

    .\scripts\run-desktop.ps1 -Role servidor

    .\scripts\run-desktop.ps1 -Role cliente

O script compila com Maven, monta o classpath e abre a janela escolhida.
Se Maven não estiver no PATH, o script procura a instalação em .m2/wrapper/dists.
Se necessário, informe o executável com -Maven. Use -BuildOnly para verificar
a compilação e o classpath sem abrir uma janela.
O painel do servidor inicia o serviço nas portas RMI 1099, TCP 1101 e
serviço RMI 1100 por padrão; não inicie ServerMain ao mesmo tempo nessas
portas. Para clientes em outra máquina, use -RmiHostname com o endereço
alcançável do servidor e configure as portas conforme docs/network.md.

## Cliente

O formulário coleta manualmente preço inicial, preço de exercício, taxa
anual, volatilidade anual, prazo, número de trajetórias e semente. Também
permite informar host, porta RMI e modo: SEQUENTIAL, STATIC, DYNAMIC ou
OPENCL. Os valores são validados antes da conexão; números decimais usam
ponto. Após o envio, a janela mostra UUID, estado, barra de progresso,
estimativa parcial, preço final e intervalo de confiança de 95%. Os botões
Cancelar e Liberar registro usam RMI. As chamadas de rede ocorrem fora da
thread da janela.

## Servidor

A janela configura portas, limite de tarefas simultâneas e capacidade da
fila. Ao iniciar, mostra cada tarefa recebida com modo, parâmetros de
entrada, progresso, estimativa parcial e resultado. A tabela é atualizada
a cada meio segundo a partir de visões imutáveis do coordenador. Uma
tarefa desaparece quando o cliente libera seu registro; ao parar o servidor,
tarefas em andamento são canceladas.

O modo MPJ permanece como execução distribuída separada, descrita em
docs/distributed.md; a API RMI atual não o oferece como modo de tarefa.
Esta interface recebe os dados pelo formulário. Importação de arquivos ou
cotações externas não faz parte do fluxo atual.

## Verificação

DesktopInputUnitCheck valida os campos e limites; ServerOverviewUnitCheck
confere parâmetros e estados exibidos pelo servidor; DesktopFlowRegressionCheck
executa submissão, progresso, resultado, cancelamento e liberação com RMI
e TCP reais. A CI roda esses checks sem abrir janelas.
