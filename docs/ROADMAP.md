# ROADMAP.md — Fases do Projeto TratoCerto

As fases seguem exatamente a ordem definida no prompt inicial. Nenhuma fase é pulada antes que seu critério de saída e o portão verde estejam provados.

| Fase | Nome | Status | Critério de Saída Principal |
|---|---|---|---|
| **Fase 0** | Fundação | **Concluída** *(revisão em `docs/revisoes/fase-0.md`)* | Esqueleto `domain` + `app`, portão `./gradlew clean check pitest bootJar` verde, Postgres Testcontainers + Flyway validado, baseline PITest medido, governança e `PROMPT_COORDENADOR.md` publicados. Zero regra de negócio. |
| **Fase 1** | A matemática, em Java puro | **Concluída** *(revisão em `docs/revisoes/fase-1.md`)* | Todo o cálculo do §3 no `domain`: massa em `long` (gramas), embalagens (ADR-008), eventos append-only com autoria (ADR-009), lotes e transferências sem dupla contagem, métricas de consumo por peso configuráveis na loja e sobrescrevíveis por cliente/lote (ADR-006/007), integração dia a dia matando mutação que troca por divisão, faixa para consumo livre, ponto de reposição, conferência física e transição águas/seca. |
| **Fase 2** | Persistência | **Concluída** *(revisão em `docs/revisoes/fase-2.md`)* | Migrações Flyway reais no PostgreSQL (Testcontainers), histórico imutável com proteção contra `UPDATE`/`DELETE`/`TRUNCATE` (incluindo versões de métricas do vendedor e sobrescritas no cliente), `ddl-auto=validate`, ADR-011 de autenticação/papéis/LGPD e testes provando **HTTP 404** em acesso cruzado e revogação LGPD. |
| **Fase 3** | A tela do vendedor | **Concluída** *(revisão em `docs/revisoes/fase-3.md`)* | SSR Thymeleaf leve: fila de reposição ordenada por data, lançamento de compra/entrega, declaração/correção de rebanho, conferência física (com resolução explícita de `UNRESOLVED_INCONSISTENCY`) e tela de configuração/edição das métricas de consumo por peso (valores padrão aceitos + edição na loja + sobrescrita por cliente + proveniência visível). |
| **Fase 4** | A visão do produtor | Pendente | Interface mobile leve para 3G ruim: estoque atual, projeção com premissas explícitas à vista, botão rápido de conferência e gestão de consentimento LGPD. |
| **Fase 5** | Avisos | Pendente | Alertas internos no aplicativo no ponto de reposição (`dias_restantes <= entrega + folga`). Canais externos (WhatsApp/e-mail) apenas mediante ADR aprovado pelo usuário. |
| **Fase 6** | Histórico e relatório | Pendente | Comparação histórica entre consumo projetado (pelas métricas do vendedor/padrão), consumo declarado e consumo real medido por cliente e produto. |
| **Fase 7** | Endurecimento | Pendente | Backup e restauração **testados na prática**, revisão completa de LGPD e acessibilidade. |
