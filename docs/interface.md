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

O formulário coleta preço inicial e preço de exercício em BRL, taxa anual,
volatilidade anual, prazo, número de trajetórias e semente. Também permite
informar host, porta RMI e modo: SEQUENTIAL, STATIC, DYNAMIC ou OPENCL.
Os parâmetros da opção usam ponto decimal.

Antes de enviar, informe a cotação em reais por 1 USD (por exemplo, 5,20);
nesse campo são aceitos ponto ou vírgula. A janela mostra UUID, estado,
progresso, estimativa parcial, preço final e intervalo de 95% em BRL e USD.
A cotação fica fixa para aquela simulação. Cancelar e Liberar registro
usam RMI. As chamadas de rede ocorrem fora da thread da janela.

## Servidor

A janela configura portas, limite de tarefas simultâneas e capacidade da
fila. Ao iniciar, mostra cada tarefa recebida com modo, parâmetros de
entrada, progresso, estimativa parcial e resultado em BRL. Quando o cliente
informa a cotação, ela segue com a tarefa por RMI e o painel também mostra
estimativas em USD. Clientes antigos que não enviam cotação aparecem sem USD.
A conversão não altera o cálculo do servidor.
A tabela é atualizada a cada meio segundo a partir de visões imutáveis
do coordenador. Ao liberar uma tarefa, o registro operacional é removido,
mas seu último resultado continua no histórico local do monitor. O
histórico guarda até 10.000 tarefas por execução do servidor, descartando
as mais antigas quando atinge esse limite. Ao parar o servidor, tarefas
em andamento são canceladas e o histórico local é encerrado.

O modo MPJ permanece como execução distribuída separada, descrita em
docs/distributed.md; a API RMI atual não o oferece como modo de tarefa.
O cliente recebe dados pelo formulário ou por CSV local. Cotações externas
não são consultadas automaticamente.

## Verificação

DesktopInputUnitCheck valida os campos e limites; ServerOverviewUnitCheck
confere parâmetros e estados exibidos pelo servidor; DesktopFlowRegressionCheck
executa submissão, progresso, resultado, cancelamento e liberação com RMI
e TCP reais. A CI roda esses checks sem abrir janelas.

## Planilhas CSV em lote

Na janela do cliente, clique em Importar CSV em lote. Escolha o arquivo
exportado pelo Excel, um caminho novo para os resultados e o número de
simulações simultâneas (1 a 32; padrão 4). Informe a cotação manual em
reais por 1 USD para o lote. Ela fica registrada em cada linha do resultado.
O arquivo de entrada permanece no cliente. Cada linha válida é enviada
como uma tarefa RMI independente; o progresso das tarefas usa TCP.
A fila e o limite de simultaneidade do servidor continuam valendo.

Exemplo em formato CSV do Excel em português, também disponível em
examples/parametros-lote.csv:

    S0;K;taxa;volatilidade;prazo;trajetorias;semente;modo
    120;110;0,04;0,35;2;8193;123;DYNAMIC
    100;100;0,05;0,20;1;1000000;42;SEQUENTIAL

Há arquivos válidos de 100, 500, 1.000, 5.000 e 10.000 linhas em
`examples/parametros-lote-N.csv`. O número no nome é a quantidade de
simulações, além do cabeçalho. Eles variam preços, taxa, volatilidade,
prazo, trajetórias e semente; alternam os modos SEQUENTIAL, STATIC e
DYNAMIC. O arquivo `examples/parametros-lote-1000-com-erros.csv` contém
1.000 linhas: 980 válidas e 20 inválidas. As falhas incluem volatilidade
não numérica, preço de exercício ausente, modo desconhecido e número de
trajetórias negativo. O CSV de resultados deve marcar essas linhas como
INVALID e explicar o erro sem impedir as outras simulações.

As colunas podem usar os nomes Java initialPrice, strikePrice,
annualRiskFreeRate, annualVolatility, maturityYears, trajectories,
seed, mode, ou os nomes portugueses do exemplo. A coluna modo é
opcional; nesse caso vale o modo selecionado na janela principal. CSV com
vírgulas e números decimais com ponto também é aceito. Arquivos UTF-8 com
marcador BOM e a linha sep=; do Excel são aceitos. Não use separador de
milhar nem campos com quebras de linha.

O cliente conta as linhas em uma primeira leitura, processa o arquivo em
fluxo e mantém no máximo o número escolhido de tarefas em andamento.
A janela mostra o avanço das linhas e o progresso TCP de uma tarefa ativa.
O resultado é gravado à medida que cada tarefa termina, sem guardar a
planilha inteira na memória. O CSV de saída usa ponto e vírgula e informa
linha original, UUID, estado, preço e intervalo numéricos em BRL, erro,
cotação e versões monetárias formatadas em BRL e USD. A ordem de conclusão
pode diferir da ordem de entrada; use a coluna linha para associar
resultados. Linhas inválidas são registradas como INVALID.

A conversão divide cada valor em BRL pela cotação informada. Valores
monetários são exibidos com duas casas decimais; as colunas numéricas
originais preservam a precisão da simulação. A cotação não é buscada
automaticamente. A saída precisa ter um nome novo: um arquivo existente
não é sobrescrito. Cancelar o lote interrompe as tarefas ativas e marca
as linhas válidas ainda não enviadas como CANCELLED; linhas inválidas
permanecem INVALID.

Cada execução CSV concluída gera também um relatório próprio ao lado do
resultado. Por exemplo, `lote-resultados.csv` gera
`lote-resultados-relatorio.csv`. O relatório tem uma linha com total de
linhas, sucessos, falhas, cancelamentos, tempo total, vazão em linhas por
segundo, taxa de sucesso e cotação usada. A vazão considera todas as linhas
concluídas, inclusive inválidas e canceladas. Os arquivos existentes não são
sobrescritos; escolha outro nome de saída se o relatório já existir.

## Melhorias de uso

O formulário individual apresenta erros de entrada junto aos campos e
traduz os estados das tarefas para português. Falhas comuns de conexão
indicam o que conferir. Fechar a janela principal não encerra uma janela
de lote que ainda esteja aberta.
Em janelas estreitas, entrada e resultado ficam um acima do outro; em
janelas largas, ficam lado a lado. Os dois painéis aceitam rolagem.

No lote, os caminhos de entrada e saída são verificados antes de iniciar.
Ao terminar, o botão **Abrir resultados** abre o CSV gerado quando o sistema
oferece essa função; **Abrir relatório** abre o resumo da execução. Ao fechar
um lote em execução, o cliente oferece
cancelá-lo e fecha a janela após a conclusão do cancelamento.

O monitor do servidor consulta as tarefas fora da thread Swing e atualiza
as linhas sem apagar toda a tabela, preservando a tarefa selecionada.
O campo de busca filtra as tarefas visíveis por texto, sem alterar a fila.
**No painel** conta tarefas em andamento e resultados recentes ainda
presentes no histórico limitado. O CSV de saída continua sendo o registro
completo do lote.

DesktopUiUnitCheck e DesktopUiRegressionCheck cobrem mensagens de estado,
erros de conexão, validação de caminhos e atualização da tabela na CI.
