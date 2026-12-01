# Revisão Adversarial — Fase 0 (Fundação)

Revisão executada com três lentes independentes (Lente 1: Build/Portão/Pureza; Lente 2: Segurança/Privacidade/Armadilhas; Lente 3: Bastão/Spec) seguidas de passagem cética para desafiar cada achado contra os arquivos reais do repositório.

- **Resumo consolidado:** 14 achados levantados → **11 sobreviventes (corrigidos)** | **3 refutados (registrados com evidência)**

---

## 1. Achados Sobreviventes (Corrigidos)

| ID | Lente | Severidade | Origem | Achado e Evidência | Correção Aplicada |
|---|---|---|---|---|---|
| `L1-1` | Lente 1 | **Médio** | `introduzido pelo diff` | `checkDomainPurity` em `domain/build.gradle.kts` não validava `annotationProcessor`, `testAnnotationProcessor`, `testCompileClasspath` nem `testRuntimeClasspath`. | Passou a exigir vazios `compileClasspath`, `runtimeClasspath`, `annotationProcessor` e `testAnnotationProcessor`, além de restringir os classpaths de teste apenas aos artefatos JUnit 5/opentest4j/apiguardian. |
| `L1-2` | Lente 1 | **Baixo** | `melhoria` | `checkDomainPurity` resolvia `configurations` imperativamente dentro de `doLast` sem declarar `inputs.files`. | Capturados os conjuntos como `files(...)` na configuração e declarados com `inputs.files(...)` na task. |
| `L1-3` | Lente 1 | **Baixo** | `introduzido pelo diff` | `config/checkstyle/checkstyle.xml` omitia `LITERAL_CATCH` em `EmptyBlock` e não incluía `EmptyCatchBlock`, permitindo `catch` vazio silencioso. | Adicionado `LITERAL_CATCH` em `EmptyBlock` e habilitado o módulo `<module name="EmptyCatchBlock"/>`. |
| `L2-1` | Lente 2 | **Médio** | `introduzido pelo diff` | `app` configurava `spring.jackson.time-zone=America/Sao_Paulo`, mas omitia `spring.jpa.properties.hibernate.jdbc.time_zone` e um `@Bean Clock` canônico. | Adicionado `spring.jpa.properties.hibernate.jdbc.time_zone=America/Sao_Paulo` em `application.properties`, `@Bean Clock businessClock()` em `CochoApplication.java` e teste correspondente em `PostgresMigrationIntegrationTest.java`. |
| `L2-3` | Lente 2 | **Baixo** | `melhoria` | `.gitignore` omitia `application-local.yaml`, certificados/chaves (`*.pem`, `*.key`, `*.p12`, `*.jks`) e dumps `hs_err_pid*`. | Incluídos os padrões adicionais no `.gitignore`. |
| `L2-4` | Lente 2 | **Baixo** | `melhoria` | `.gitattributes` não marcava explicitamente `*.jar binary` para `gradle-wrapper.jar`. | Adicionada a regra `*.jar binary` em `.gitattributes`. |
| `L3-1` | Lente 3 | **Médio** | `introduzido pelo diff` | `docs/ESTADO.md` não explicitava que a branch ainda possuía 0 commits e arquivos `untracked` antes do commit final. | Atualizado `docs/ESTADO.md` para refletir com exatidão o estado versionado da Fase 0 no commit único da entrega. |
| `L3-2` | Lente 3 | **Médio** | `introduzido pelo diff` | `docs/ROADMAP.md` rotulou a Fase 0 como `Concluída` antes da revisão adversarial em `docs/revisoes/fase-0.md` e do portão final. | Concluído apenas após este registro, correções e reexecução final do portão verde. |
| `L3-3` | Lente 3 | **Médio** | `introduzido pelo diff` | Ambiguidade entre "solicitar informação" (`AGENTS.md` §2.3) e valores padrão pré-preenchidos em `docs/PRODUCT_SPEC.md` / `ADR-006`. | Explicitado em `AGENTS.md`, `docs/PRODUCT_SPEC.md` (§3.3) e `ADR-006` que valores padrão nunca entram por fallback silencioso: exigem aceite ou edição explícita. |
| `L3-4` | Lente 3 | **Baixo** | `introduzido pelo diff` | Contexto do `ADR-003` falava no presente sobre acesso direto de produtores, antecipando Q3/Q4. | Reescrito de forma condicional (`Caso o acesso direto do produtor seja habilitado nas definições de produto (Q3/Q4)...`). |
| `L3-5` | Lente 3 | **Baixo** | `introduzido pelo diff` | `docs/ESTADO.md` registrava `spotlessApply` junto ao portão, em vez do comando canônico somente-leitura. | Executado e registrado o comando canônico puro `.\gradlew.bat clean check pitest bootJar`. |

---

## 2. Achados Refutados pelo Cético (Preservados para Auditoria)

| ID | Lente | Severidade | Origem | Achado Original | Motivo da Refutação (Evidência) |
|---|---|---|---|---|---|
| `L1-4` | Lente 1 | **Baixo** | `melhoria` | `targetTests` com padrão `com.cocho.domain.*Test` excluiria classes `@Nested` do PITest em fases futuras. | Com `junit5PluginVersion = 1.2.3`, o `JUnit5TestUnitFinder` passa a classe externa `*Test` via `DiscoverySelectors.selectClass`, descobrindo classes `@Nested` nativamente; adicionar padrão que case `OuterTest$Inner` gera descoberta duplicada, e na Fase 0 não há classes `@Nested`. |
| `L2-2` | Lente 2 | **Baixo** | `melhoria` | Fallback vazio `${COCHO_DB_PASSWORD:}` em `application.properties` deveria falhar na inicialização sem variável definida. | Remover o fallback vazio sem criar infraestrutura de perfis quebraria a resolução de placeholders de `PostgresMigrationIntegrationTest` quando `COCHO_DB_PASSWORD` não está exportada (mesmo usando `@ServiceConnection`). O endurecimento de produção pertence ao perfil de deploy após a resposta da Q7, e `AGENTS.md` §6.2 já está atendido (zero senha real). |
| `L3-6` | Lente 3 | **Baixo** | `melhoria` | Bloco copiável de `docs/PROMPT_COORDENADOR.md` tem 4 linhas (abaixo de 5) e `ESTADO.md` não resume ADRs 001–005 / critérios da Fase 1. | `PROMPT_COORDENADOR.md` tem 10 linhas no arquivo e seu bloco interno é intencionalmente curto para colagem; `docs/ESTADO.md` já referencia explicitamente `docs/ROADMAP.md`, `docs/DECISIONS.md` e `docs/PRODUCT_SPEC.md`, evitando duplicação desnecessária entre documentos canônicos. |
