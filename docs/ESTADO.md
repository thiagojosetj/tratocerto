# ESTADO.md — Estado Atual e Passagem de Bastão

> Atualizado apenas com fatos verificados no passado. Um chat novo deve conseguir continuar só lendo `AGENTS.md`, `COORDENACAO.md` e este arquivo.

## 1. Branch e Git

- **Branch atual:** `fase-0/fundacao`
- **Estado do repositório:** Entrega integral da Fase 0 versionada no commit inicial da branch `fase-0/fundacao`, com árvore de trabalho limpa após o commit.
- **Remoto / Push / PR:** Nenhum remoto configurado; nada enviado para `main` nem PR aberto.

## 2. Último Portão Verde Executado

Comando executado: `.\gradlew.bat clean check pitest bootJar` — **código de saída 0** (`BUILD SUCCESSFUL`).

| Verificação | Resultado Verificado |
|---|---|
| `domain` — Testes unitários (`BusinessTimeTest`, `PreconditionsTest`) | **7 testes**, 0 falhas, 0 erros, 0 ignorados |
| `domain` — Pureza (`checkDomainPurity`) | **Passou** (0 dependências em `compileClasspath`, `runtimeClasspath`, `annotationProcessor` e `testAnnotationProcessor`; apenas JUnit 5 nos classpaths de teste) |
| `app` — Integração PostgreSQL real via Testcontainers (`PostgresMigrationIntegrationTest`, `postgres:17-alpine`) | **3 testes**, 0 falhas, 0 erros, 0 ignorados (Flyway `V1__init_foundation.sql` aplicada + `GET /` HTTP 200 com `America/Sao_Paulo` + bean `Clock` em `America/Sao_Paulo`) |
| Spotless (`palantirJavaFormat`) | **0 achados** (`spotlessCheck` passou em `:domain` e `:app`) |
| Checkstyle (`main` + `test` em `:domain` e `:app`) | **0 erros e 0 avisos** |
| PITest (`:domain:pitest`, mutadores `STRONGER`) | **17 mutações geradas, 17 mortas (100%)**, 0 sobreviventes, 0 sem cobertura, *test strength* **100%**, cobertura de linha 15/17 (88%, apenas construtores privados utilitários), piso mínimo configurado (`mutationThreshold`) **90%** |
| Empacotamento (`:app:bootJar`) | **Gerado** (`app/build/libs/app-0.1.0-SNAPSHOT.jar`, verificado após o build final) |

## 3. O que Está Pronto e Provado

- Estrutura Gradle Kotlin DSL (`9.7.1`) com dois módulos estritos (`domain` e `app`), Java `21.0.10` LTS sem `--enable-preview` e `-Xlint:all -Werror`.
- Módulo `domain` puro (`BusinessTime` com fuso canônico `America/Sao_Paulo` e `Preconditions`), sem nenhuma regra de negócio (respeitando escopo da Fase 0).
- Módulo `app` com Spring Boot `4.0.10`, Thymeleaf SSR (`StatusController` + `status.html`), Flyway (`V1__init_foundation.sql`), `spring.jpa.hibernate.ddl-auto=validate`, `hibernate.jdbc.time_zone=America/Sao_Paulo`, `@Bean Clock businessClock()` em `America/Sao_Paulo` e zero segredos versionados (`COCHO_DB_PASSWORD` via variável de ambiente).
- Governança completa criada: `AGENTS.md`, `COORDENACAO.md`, `docs/PRODUCT_SPEC.md`, `docs/ROADMAP.md`, `docs/DECISIONS.md` (ADR-001 a ADR-006), `docs/PROMPT_COORDENADOR.md` e registro da revisão adversarial em `docs/revisoes/fase-0.md` (14 achados analisados: 11 corrigidos, 3 refutados pelo cético).

## 4. Em Andamento Agora

- Nenhum trabalho de código em andamento; Fase 0 concluída e aguardando respostas do usuário para destravar a Fase 1.

## 5. Bloqueado (e em Quem)

- **Fase 1 (A matemática em Java puro)** está **bloqueada aguardando respostas do usuário** às 8 perguntas de abertura + pergunta complementar sobre escopo das métricas do vendedor (§7 de `docs/PRODUCT_SPEC.md`).

## 6. Decisões da Conversa Incorporadas

- **Ressalva do usuário:** O vendedor deve poder definir/alterar quanto o animal consome de acordo com o peso, com valores padrão editáveis para cada variável (exigindo aceite explícito, nunca aplicados em silêncio) e cálculo baseado nessas métricas quando aplicável. Registrada em `AGENTS.md`, `docs/PRODUCT_SPEC.md` (§3.3), `docs/ROADMAP.md` e formalizada no **ADR-006** (`docs/DECISIONS.md`).

## 7. Perguntas Abertas para o Usuário

1. Isto é para uma **loja de ração real** (com cliente e prazo), ou é **projeto de portfólio**?
2. **Uma loja ou várias?**
3. **Quem digita:** o vendedor, o produtor, ou os dois?
4. **O produtor terá acesso**, ou só o vendedor vê?
5. **Que produtos** entram: só sal mineral e proteico, ou também ração, concentrado, silagem, núcleo?
6. **Qual o prazo de entrega típico** da loja, e a folga de segurança que o vendedor usa na prática?
7. **Onde vai rodar**, e quanto pode custar por mês?
8. **O nome:** `Cocho` é provisório — deseja manter ou trocar?
9. *(Sobre a ressalva do vendedor)* As métricas configuráveis de consumo por peso do vendedor devem valer por **produto/categoria** na loja inteira, ou também permitir **sobrescrita por cliente/lote**?
