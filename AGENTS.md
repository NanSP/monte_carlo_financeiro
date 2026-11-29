# Instruções para agentes — monte_carlo_financeiro

Estas regras valem para toda alteração futura no código deste repositório.

## Testes obrigatórios por mudança de código

- Toda mudança em código de produção deve vir acompanhada de **ao menos um teste unitário novo ou atualizado** que exercite diretamente a regra alterada, inclusive um caso de erro ou limite quando aplicável.
- Toda mudança em código de produção deve vir acompanhada de **ao menos um teste de regressão novo ou atualizado** que proteja um comportamento existente potencialmente afetado. O teste de regressão deve usar um cenário distinto do teste unitário; não basta repetir a mesma asserção.
- Para código concorrente ou distribuído, a regressão deve cobrir a propriedade relevante: resultados reproduzíveis, disputa entre clientes, progresso, cancelamento, falha ou encerramento de recursos, conforme a mudança.
- Os testes devem ser automatizados, determinísticos e executáveis sem intervenção manual. Evite testes que apenas espelhem a implementação.
- Execute os dois tipos de teste e os checks existentes antes de considerar a mudança concluída. Inclua os novos testes na esteira de pull requests; criar testes que não são executados pela CI não satisfaz esta regra.
- Se um teste falhar, corrija a mudança ou registre claramente a limitação e mantenha a tarefa como incompleta. Não remova nem enfraqueça testes para obter aprovação.
- No resumo da entrega, informe quais testes unitários e de regressão foram adicionados ou atualizados e os comandos e resultados da execução.

## Projeto atual

O projeto usa Java 17 e Maven. Os checks automatizados atuais são classes executáveis em src/test/java: FoundationCheck, CoordinatorCheck e NetworkCheck. A esteira está em .github/workflows/pr-checks.yml. Testes futuros podem seguir esse formato ou usar uma estrutura de testes adotada explicitamente no projeto, desde que a CI os execute.
