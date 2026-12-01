# ESTADO.md — Estado Atual e Passagem de Bastão

> Atualizado apenas com fatos verificados no passado. Um chat novo deve conseguir continuar só lendo `AGENTS.md`, `COORDENACAO.md` e este arquivo.

## 1. Branch e Git

- **Branch atual:** `fase-1/dominio-matematico` (ramificada de `fase-0/fundacao` `369ce77`)
- **Estado do repositório:** Renomeação `Cocho` → `TratoCerto` (`com.tratocerto.*`, `TRATOCERTO_DB_*`) e formalização dos ADRs 007–010 prontas para o commit inicial da branch antes do início da implementação matemática da Fase 1.
- **Remoto / Push / PR:** Nenhum remoto configurado; nada enviado para `main` nem PR aberto.

## 2. Último Portão Verde Executado

Comando executado (pós-renomeação): `.\gradlew.bat spotlessApply clean check pitest bootJar` — **código de saída 0** (`BUILD SUCCESSFUL`, 7 testes `domain`, 3 testes `app`, 0 achados Spotless/Checkstyle, PITest `17/17` mortas — 100%, `bootJar` gerado).

## 3. O que Está Pronto e Provado

- Fase 0 concluída em `fase-0/fundacao` (`369ce77`), auditada em `docs/revisoes/fase-0.md`.
- Renomeação estrutural para **TratoCerto** (`settings.gradle.kts`, `build.gradle.kts`, `domain`, `app`, `application.properties`, `status.html`) preservando `TRATOCERTO_DB_PASSWORD` via variável de ambiente.
- Definições de produto fechadas pelo usuário e registradas em `docs/PRODUCT_SPEC.md` (§7) e `docs/DECISIONS.md` (ADR-007 a ADR-010).

## 4. Em Andamento Agora

- Validação do portão verde pós-renomeação e commit de abertura da branch `fase-1/dominio-matematico`, seguida da implementação da **Fase 1 (A matemática em Java puro)** no módulo `domain`.

## 5. Bloqueado (e em Quem)

- **Nenhum bloqueio para a Fase 1.**
- Calibração numérica de prazo típico de entrega da loja e folga de segurança fica para alinhamento com o parceiro do usuário antes de operação real (não bloqueia a Fase 1 nem a Fase 2, pois são dados configuráveis).

## 6. Decisões da Conversa Incorporadas

- Nome definitivo: **`TratoCerto`** (ADR-007).
- Escopo: portfólio com validação prática em **uma única loja** (*single-store*) e isolamento HTTP 404 entre produtores (ADR-007).
- Exibição exata de embalagens por divisão euclidiana em gramas inteiros (ADR-008).
- Entrada dupla (vendedor + produtor) com autoria explícita, áreas separadas por papel e consentimento LGPD revogável (ADR-009).
- Implantação futura preparada para VPS Linux com Docker e proxy HTTPS (ADR-010).
- Métricas de consumo por peso configuráveis na loja com **sobrescrita por cliente/lote** (ADR-006 atualizado).
