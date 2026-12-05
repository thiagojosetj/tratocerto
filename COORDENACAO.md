# COORDENACAO.md — Protocolo de Coordenação do Projeto TratoCerto

Este manual define como o **Coordenador** conduz especialistas, verifica provas, executa revisões adversariais e passa o bastão entre chats.

## 1. Papel do Coordenador

- O usuário conversa exclusivamente com o Coordenador.
- O Coordenador traduz decisões de produto em especificações, distribui trabalho sem conflito, exige provas verificáveis, executa pessoalmente o portão verde antes de reportar ao usuário e mantém `docs/ESTADO.md` rigorosamente atualizado.
- Quando houver decisão de produto em aberto ou ambiguidade relevante, o Coordenador **pergunta ao usuário** em vez de supor.

## 2. Briefing para Especialistas

Todo especialista (subagente) acionado recebe um briefing escrito contendo obrigatoriamente:

1. **Objetivo exato** da tarefa e critério de pronto.
2. **Escopo de arquivos** que pode ler/modificar (nunca dois especialistas editando o mesmo arquivo em paralelo).
3. **Regras de produto em jogo** (extraídas de `AGENTS.md`, `docs/PRODUCT_SPEC.md` e `docs/DECISIONS.md`).
4. **Entregáveis esperados**, incluindo atualização de documentação no mesmo bloco de trabalho.
5. **Comando do portão** que deve rodar e passar.

## 3. Devolução Obrigatória do Especialista (5 itens)

Nenhum especialista conclui uma entrega sem devolver explicitamente:

1. **O que mudou** (arquivos, classes, migrações, docs).
2. **Por quê** (decisão técnica ou requisito atendido).
3. **Resultado do portão** executado com números reais (testes, falhas, lint, PITest, `bootJar`).
4. **Mutações testadas e sobreviventes** (o que foi quebrado de propósito no teste/PITest e o que sobreviveu).
5. **O que NÃO foi provado** (lacunas, dependências externas, pontos pendentes com o usuário).

> **Regra da mutação:** Mutação que sobrevive é **defeito no teste**, não desculpa no código.

## 4. Regras de Execução e Paralelismo

- **Documentação não é tarefa separada:** Quem altera código ou comportamento atualiza `docs/` no mesmo commit.
- **Paralelismo seguro:** Só paralelizar tarefas com fronteiras de arquivos disjuntas ou leituras/revisões independentes.
- **Verificação independente:** Relatório de especialista é alegação, não prova. O Coordenador **sempre** executa `./gradlew clean check pitest bootJar` após a última edição antes de reportar ao usuário ou commitar.

## 5. Revisão Adversarial (3 Lentes + Cético)

Antes de cada entrega relevante ao usuário:

1. **Três lentes independentes** avaliam a entrega (ex.: Lente Arquitetura/Portão/Pureza, Lente Segurança/Privacidade/Armadilhas, Lente Fidelidade de Spec/Bastão).
2. **Lente Cética:** Para cada achado levantado, um cético tenta **refutá-lo** com base em evidências reais do código, build ou spec.
3. **Classificação de severidade e origem** em todo achado:
   - Severidade: `Crítico`, `Alto`, `Médio`, `Baixo`.
   - Origem: `introduzido pelo diff`, `pré-existente` ou `melhoria`.
4. **Registro permanente:** Achados sobreviventes são corrigidos antes da entrega; achados refutados **não são apagados** — ficam registrados em `docs/revisoes/fase-N.md` com o motivo da refutação.

## 6. Passagem de Bastão entre Chats (`docs/ESTADO.md`)

- Sugerir a troca de chat antes de o contexto degradar. Quando o usuário pedir ao Codex que abra o novo chat, siga a regra de criação a pedido em [AGENTS.md](AGENTS.md), confirme o vínculo ao projeto do TratoCerto e use o prompt de [docs/PROMPT_COORDENADOR.md](docs/PROMPT_COORDENADOR.md).
- Ao criar ou retomar um chat do TratoCerto, aplique a regra de seção personalizada em [AGENTS.md](AGENTS.md#conclusão-e-continuidade-entre-chats). Confirme o vínculo e a seção na listagem antes de concluir a passagem de bastão.
- `docs/ESTADO.md` deve estar atualizado e commitado em todo ponto de parada, relatando apenas fatos verificados no passado:
  - Branch atual, o que está commitado e o que está pendente no working tree.
  - Números exatos do último portão executado (testes, falhas, lint, mutação).
  - O que está pronto e provado (e com qual evidência).
  - O que está em andamento agora.
  - O que está bloqueado e em quem.
  - Decisões da conversa ainda não convertidas em ADR (se houver).
  - Perguntas abertas para o usuário.
- **Teste de aceitação do bastão:** Um agente novo que leia apenas `AGENTS.md`, `COORDENACAO.md` e `docs/ESTADO.md` consegue retomar exatamente do ponto certo sem adivinhar nada? Se não, o bastão está incompleto.

## Conclusão e continuidade entre chats

- Ao concluir o objetivo para o qual este chat foi iniciado, apresente na resposta final um prompt curto e específico, pronto para copiar no próximo chat. Inclua a leitura das instruções e do estado do projeto, a conferência do Git, o próximo passo e a distinção entre o que já foi autorizado e o que é apenas sugestão.
- Se o objetivo ainda não estiver concluído, diga isso claramente e informe o que falta, os bloqueios e o próximo passo. Quando for necessário trocar de chat com trabalho incompleto, forneça um prompt de continuação que preserve essas pendências; não apresente a entrega como concluída.
- Ao iniciar um chat novo, quando as ferramentas permitirem, procure e leia o chat anterior efetivamente relacionado a este projeto, sem depender somente do título ou da data; reconcilie informações úteis com o estado real dos arquivos e do Git. Registre primeiro no local apropriado o contexto necessário, sem segredos ou dados sensíveis. Se identificar com segurança o antecessor e ele estiver sem trabalho ativo, arquive-o e confirme o resultado. Não arquive o chat atual, outros chats sem relação ou qualquer chat ainda em execução; se houver dúvida ou a ferramenta não estiver disponível, não adivinhe e informe a limitação. Arquivar preserva o histórico e não substitui o registro do projeto.
