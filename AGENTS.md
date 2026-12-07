# AGENTS.md — Constituição do Projeto TratoCerto

Este documento define as regras inegociáveis do repositório **TratoCerto** (nome de trabalho inicial: *Cocho*). Todo agente (Coordenador ou especialista) deve ler e cumprir estas regras antes de propor ou editar qualquer arquivo.

## 1. Propósito e Limites do Produto

- **Objetivo único:** Calcular quanto tempo o estoque de suplemento/ração comprado pelo produtor rural vai durar e avisar vendedor e produtor com antecedência suficiente para reabastecer antes de zerar.
- **O que o TratoCerto NÃO é** (proibido implementar sem pedido explícito e ADR):
  - Não é sistema de nota fiscal, financeiro, boleto ou cobrança.
  - Não é formulador de dieta nutricional (projeta o consumo informado/configurado, não prescreve dieta).
  - Não é rastreabilidade individual de rebanho, controle sanitário/vacina ou pesagem individual.
  - Não é marketplace.

## 2. Honestidade dos Números (Requisito de Produto)

1. **Projeção é sempre rotulada como projeção**, nunca como fato (em tela, relatório e aviso).
2. **Nenhum número aparece sem sua base.** Sempre mostrar ou deixar a um toque de distância o tamanho do lote, taxa/regra aplicada, origem do dado e data da última conferência física.
3. **Nunca inventar taxa de consumo.** Se não houver taxa declarada pelo cliente ou configurada pelo vendedor, perguntar. Quando houver valor padrão/de tabela, identificá-lo explicitamente como estimativa padrão/tabela.
   - **Métricas configuráveis pelo vendedor:** O sistema oferece valores padrão editáveis para cada variável da curva de consumo por peso, permitindo ao vendedor aceitá-los ou alterá-los explicitamente (nunca aplicados em silêncio sem confirmação quando nada foi declarado/configurado). Toda projeção exibe a origem exata (`Medido`, `Declarado no lote`, `Métrica do vendedor`, `Padrão de referência (aceito)`) e a versão aplicada.
4. **Conferência física sempre vence projeção**, e a correção é mostrada ao usuário (nunca aplicada em silêncio).
5. **Nada é descartado em silêncio.** Conferência que aponta estoque maior que o projetado sem compra registrada gera inconsistência visível para resolução humana.
6. **Histórico é imutável (append-only).** Compras, conferências, eventos de rebanho e alterações de métricas de consumo geram novos eventos/versões; nunca usar `UPDATE` destrutivo que apague o estado histórico.
7. **Produto de consumo livre (ad libitum) não tem número único:** exibe sempre uma **faixa** (`mínimo–máximo`) em cálculo, tela, relatório e aviso.

## 3. Regras Matemáticas e de Entrada

- **Projeção integrada dia a dia:** Para animais em crescimento, nunca usar `estoque ÷ consumo_inicial`. Simular dia a dia (`peso_dia = peso_inicial + GMD * dias_decorridos`, `consumo_dia = f(peso_dia, métricas_ativas)`).
- **Ponto de reposição:** O aviso dispara quando `dias_restantes <= prazo_entrega + folga_seguranca`, com prazos configuráveis como dados (nunca constantes fixas no código).
- **Massa em gramas inteiros (`long`):** Proibido usar `double` ou `float` para massa. Converter na borda (saco, big bag, tonelada) mantendo gramas inteiros internamente.
- **Entrada quase zero:** É **proibido** criar telas ou fluxos que exijam registro diário de trato. As entradas naturais são venda/entrega, declaração inicial/eventos raros de rebanho, parâmetros do vendedor e conferência física eventual.

## 4. Decisões Arquiteturais Fixas (Não alterar sem ADR)

- **Java 21 (LTS) sem recursos de preview** (`--enable-preview` é proibido). Nunca Kotlin nem Scala no código de produção/teste.
- **Dois módulos Gradle (Kotlin DSL):**
  - `domain`: **Java puro, zero frameworks**. Sem Spring, JPA, Jackson ou bibliotecas externas. Toda matemática de projeção vive aqui.
  - `app`: Spring Boot, web, persistência e migrações. Orquestra o `domain`; nunca duplica regra de negócio dele.
- **PostgreSQL + Flyway:** Migrações versionadas e não destrutivas. `spring.jpa.hibernate.ddl-auto` deve permanecer em `validate` (ou `none`), nunca `update` ou `create-drop`. Toda alteração de esquema requer teste contra PostgreSQL real via Testcontainers.
- **Interface HTML no servidor (Thymeleaf):** JavaScript mínimo apenas quando necessário. Proibido SPA, React ou pipeline de build front-end.
- **Zero dependências novas sem ADR** (incluindo libs de gráfico, PDF ou e-mail).
- **Idioma e Git:** Documentação em português (PT-BR); mensagens de commit em inglês com corpo explicando o **porquê**. Commits pequenos e frequentes; nunca dar push na `main` e nunca abrir PR sem pedido explícito. Documentação atualizada no **mesmo commit** do código.

## 5. Portão Verde Obrigatório

Antes de **cada commit**, o comando abaixo deve executar do início ao fim com código de saída 0:

```bash
./gradlew clean check pitest bootJar
```

No Windows PowerShell:

```powershell
.\gradlew.bat clean check pitest bootJar
```

Ele garante:
1. Testes unitários puros e rápidos no `domain` + verificação de pureza (`checkDomainPurity`).
2. Testes de integração do `app` em PostgreSQL real via Testcontainers executando Flyway.
3. Spotless + Checkstyle com **zero** achados (proibido desligar regras para passar).
4. PITest no `domain` com mutadores `STRONGER` respeitando o piso registrado em `docs/DECISIONS.md` e `docs/ESTADO.md` (o piso nunca pode ser reduzido).
5. Empacotamento executável via `bootJar`.

## 6. Segurança, Privacidade e Isolamento

1. **Isolamento entre clientes/donos de dados:** Toda consulta é escopada pelo dono/inquilino autorizado. Acesso cruzado deve retornar **HTTP 404**, nunca 403, e toda nova tela/endpoint que leia dado de cliente exige teste provando o 404.
2. **Zero segredos versionados:** Senhas, tokens e chaves só via variáveis de ambiente. Proibido senha real em `application.properties`.
3. **Sem PII em logs/erros/métricas:** Nome completo, CPF/CNPJ, telefone e endereço do produtor nunca aparecem em logs, stack traces, mensagens de erro ou métricas.
4. **LGPD:** Visibilidade de estoque pelo vendedor exige consentimento explícito e mecanismo de revogação pelo produtor (a detalhar em ADR específico antes da persistência/telas).
5. **SQL parametrizado sempre:** Concatenação de entrada do usuário em SQL é defeito crítico.
6. **Autenticação explícita:** Spring Security configurado conforme ADR de papéis e sessão (nunca improvisado).
7. **Mensagens externas (WhatsApp, SMS, e-mail) fora do escopo inicial:** Exigem ADR próprio aprovado pelo usuário.

## 7. Armadilhas Conhecidas (Checklist Permanente)

- Data de compra ≠ data de entrega ≠ início do estoque (estoque começa na entrega).
- Fuso horário explícito `America/Sao_Paulo` (`BusinessTime.ZONE_ID`), nunca o fuso padrão da JVM/servidor.
- Rebanho zerado não gera divisão por zero nem "infinitos dias"; retorna estado explícito sem projeção ("rebanho não declarado").
- Transição águas × seca ao longo do horizonte da projeção.
- Movimentação de animais entre lotes (transferir consumo sem dupla contagem).
- Estoques independentes por produto e lote/cocho.
- Proibição de ponto flutuante em massa.
- Arredondamento explícito e consistente de embalagens (ex.: `12 sacos e 12 kg`, conforme ADR futuro).
- Conferência maior que o estoque projetado sem compra intermediária gera inconsistência visível (nunca clamp silencioso).

## Conclusão e continuidade entre chats

- Ao concluir o objetivo para o qual este chat foi iniciado, apresente na resposta final um prompt curto e específico, pronto para copiar no próximo chat. Inclua a leitura das instruções e do estado do projeto, a conferência do Git, o próximo passo e a distinção entre o que já foi autorizado e o que é apenas sugestão.
- Se o objetivo ainda não estiver concluído, diga isso claramente e informe o que falta, os bloqueios e o próximo passo. Quando for necessário trocar de chat com trabalho incompleto, forneça um prompt de continuação que preserve essas pendências; não apresente a entrega como concluída.
- Ao iniciar um chat novo, quando as ferramentas permitirem, procure e leia o chat anterior efetivamente relacionado a este projeto, sem depender somente do título ou da data; reconcilie informações úteis com o estado real dos arquivos e do Git. Registre primeiro no local apropriado o contexto necessário, sem segredos ou dados sensíveis. Se identificar com segurança o antecessor e ele estiver sem trabalho ativo, arquive-o e confirme o resultado. Não arquive o chat atual, outros chats sem relação ou qualquer chat ainda em execução; se houver dúvida ou a ferramenta não estiver disponível, não adivinhe e informe a limitação. Arquivar preserva o histórico e não substitui o registro do projeto.
- **Criação de chat sucessor.** Em uma passagem útil, registre o estado e crie um único sucessor quando houver trabalho já autorizado e executável. Em `list_projects`, confirme o cadastro inequívoco pela raiz canônica de `Cocho` e seu host. Use `create_thread` com destino `project`, o `projectId` confirmado, ambiente `local` por padrão, `model = "gpt-6.1-terra"` e `thinking = "medium"`. Inclua um prompt curto que mande conferir o Git, executar e validar o próximo passo autorizado. Confirme projeto, host e seção em `list_threads` e use o mesmo chat se a confirmação estiver pendente. Se não houver cadastro inequívoco, entregue o prompt e indique como selecionar ou cadastrar a pasta do TratoCerto no Codex. Se a ferramenta estiver indisponível, entregue o prompt para retomada manual no projeto. Ofereça o acesso clicável quando estiver disponível.
- **Seção personalizada do TratoCerto.** Na criação e na retomada, confirme a raiz canônica de `Cocho`, o host e o `projectId` em `list_projects`. Em worktree, use o projeto do repositório de origem. Confira o vínculo do ID definitivo do chat em `list_threads`. Identifique na listagem a seção personalizada confirmada do projeto ou, na ausência dessa indicação, a seção de um antecessor inequivocamente vinculado ao mesmo projeto e host. Se nenhuma seção correspondente existir e o destino for inequívoco, crie uma única com o nome do projeto por `create_sidebar_section`. Se houver dúvida ou a ferramenta estiver indisponível, informe a limitação ou peça o destino. Aguarde a confirmação de criações pendentes para evitar duplicatas. Mova o chat identificado por `move_thread_to_sidebar_section` se necessário e confira seção, projeto e host em `list_threads`. Se o chat estiver no projeto errado, informe a divergência e entregue o prompt para retomada no projeto correto. Para arquivar a origem, siga as condições específicas deste documento.
