# DECISIONS.md — Registro de Decisões Arquiteturais (ADRs)

Decisões arquiteturais e de produto numeradas e imutáveis. Quando uma decisão precisar ser alterada, cria-se um novo ADR que supera o anterior — nunca se apaga nem se altera um ADR em silêncio.

---

## ADR-001: Arquitetura modular (`domain` puro + `app` Spring Boot), Java 21 LTS e Gradle Kotlin DSL

- **Status:** Aceito
- **Data:** 2026-11-30
- **Contexto:** Toda a matemática de projeção de estoque (integração dia a dia, faixas de consumo livre, eventos append-only e conferências) exige testes unitários extremamente rápidos, determinísticos e submetidos a teste de mutação rigoroso, sem acoplamento a framework ou banco de dados. Além disso, o mantenedor revisa código Java 21 LTS com Gradle Kotlin DSL.
- **Decisão:**
  - Usar **Java 21 (LTS)** sem recursos de preview (`--enable-preview` proibido), com `-Xlint:all -Werror`.
  - Dividir o repositório em dois módulos Gradle (Kotlin DSL):
    - `domain`: Java puro, **zero dependências externas** (verificado automaticamente pela task `checkDomainPurity` no `check`).
    - `app`: Spring Boot 4 (`4.0.10`), Spring MVC, Thymeleaf, Spring Data JPA e Flyway; orquestra o `domain` sem duplicar regras.
- **Alternativas descartadas:** Monólito único com anotações JPA/Spring nas entidades de cálculo; uso de Kotlin/Scala; uso de recursos de preview do Java.
- **Consequências:** O domínio permanece testável em milissegundos e portável; exige mapeamento explícito entre modelos do `domain` e entidades/DTOs do `app`.

---

## ADR-002: Persistência em PostgreSQL com Flyway versionado e testes em Testcontainers real

- **Status:** Aceito
- **Data:** 2026-11-30
- **Contexto:** Bancos em memória (H2) não validam SQL, tipos, índices nem migrações reais do PostgreSQL, e `ddl-auto=update` mascara erros de esquema e permite alterações implícitas perigosas.
- **Decisão:**
  - Utilizar PostgreSQL com migrações explícitas e não destrutivas via **Flyway** (`app/src/main/resources/db/migration`).
  - Manter `spring.jpa.hibernate.ddl-auto=validate` (nunca `update` ou `create-drop`).
  - Toda alteração de esquema deve ser validada em testes de integração contra PostgreSQL real via **Testcontainers** (`postgres:17-alpine`).
- **Alternativas descartadas:** H2 em memória; geração automática de esquema pelo Hibernate.
- **Consequências:** Testes de integração requerem Docker disponível no ambiente de execução, garantindo fidelidade total com produção.

---

## ADR-003: Interface HTML renderizada no servidor (Thymeleaf) com JavaScript mínimo

- **Status:** Aceito
- **Data:** 2026-11-30
- **Contexto:** Caso o acesso direto do produtor seja habilitado nas definições de produto (Q3/Q4), o acesso tende a ocorrer em celular com sinal fraco (3G/rural); vendedores usam computadores de loja e o mantenedor precisa conseguir ler e manter toda a camada web com simplicidade.
- **Decisão:** Adotar **Thymeleaf** (HTML renderizado no servidor) com CSS leve e JavaScript mínimo apenas onde estritamente necessário. Proibir SPA (React/Vue/Angular) e pipelines de build JavaScript.
- **Alternativas descartadas:** SPA React/TypeScript com API REST separada.
- **Consequências:** Páginas leves e resilientes em redes lentas; interações complexas devem ser desenhadas como fluxos HTML claros e progressivos.

---

## ADR-004: Portão verde único, lint com zero achados e baseline de mutação PITest

- **Status:** Aceito
- **Data:** 2026-11-30
- **Contexto:** Sem um portão único e objetivo antes de cada commit, testes de mutação, formatação e integração tendem a degradar ao longo das fases.
- **Decisão:**
  - Exigir o comando único `./gradlew clean check pitest bootJar` verde antes de todo commit.
  - Configurar **Spotless** (`palantirJavaFormat`) e **Checkstyle** (`maxWarnings = 0`, `maxErrors = 0`) sem desligar regras para mascarar achados.
  - Configurar **PITest** no módulo `domain` com grupo de mutadores `STRONGER` e piso mínimo (`mutationThreshold`) de **90%**, registrando o baseline exato medido na Fase 0 (**17 mutações geradas, 17 mortas — 100%, test strength 100%**) em `docs/ESTADO.md` e proibindo qualquer redução futura desse limite.
- **Alternativas descartadas:** Rodar apenas testes unitários antes do commit; usar apenas cobertura de linha (JaCoCo) sem mutação.
- **Consequências:** Commits só avançam com prova completa de compilação, formatação, lint, testes unitários, migração em Postgres real, mutação e empacotamento.

---

## ADR-005: Fuso horário canônico (`America/Sao_Paulo`) e massa interna em gramas inteiros (`long`)

- **Status:** Aceito
- **Data:** 2026-11-30
- **Contexto:** Servidores em nuvem normalmente rodam em UTC, fazendo o dia virar às 21h no Brasil e deslocando o cálculo de "dias restantes". Além disso, ponto flutuante (`double`) em somas e subtrações de massa gera resíduos como `0,0000001 saco`.
- **Decisão:**
  - Toda lógica de data civil de negócio usa explicitamente `BusinessTime.ZONE_ID` (`America/Sao_Paulo`), nunca `LocalDate.now()` sem relógio/fuso explícito.
  - Toda massa de estoque e consumo é armazenada e calculada internamente em **gramas inteiros (`long`)**, convertendo unidades comerciais (saco, big bag, tonelada) apenas na borda.
- **Alternativas descartadas:** Usar `ZoneId.systemDefault()` ou UTC para datas de corte; usar `double` ou `BigDecimal` para massa básica sem necessidade.
- **Consequências:** Elimina deriva de fuso horário e erro de ponto flutuante em estoques.

---

## ADR-006: Métricas de consumo por peso configuráveis pelo vendedor com padrões editáveis e rastreabilidade

- **Status:** Aceito *(escopo global vs por cliente/lote a detalhar após respostas da Fase 0/1)*
- **Data:** 2026-11-30
- **Contexto:** Na abertura do projeto, o usuário acrescentou a ressalva de que o vendedor precisa poder definir quanto o animal consome de acordo com o peso, com o cálculo baseado nessas métricas do vendedor, mantendo um valor padrão para cada variável e permitindo que o vendedor altere esses parâmetros.
- **Decisão:**
  - Modelar parâmetros configuráveis de consumo em função do peso vivo (ex.: percentual de peso vivo, faixas/fatores por peso, GMD padrão, faixas de consumo livre e fator sazonal águas/seca), com **valores padrão explícitos e editáveis** para cada variável.
  - Aplicar a hierarquia explícita de honestidade: `Medido (conferência física) > Declarado no lote > Métrica configurada pelo vendedor > Padrão de referência (explicitamente aceito)`. Nunca aplicar valor padrão por fallback silencioso sem confirmação prévia quando não houver taxa declarada/configurada (§2.3).
  - Tratar alterações nas métricas do vendedor de forma **versionada e append-only** (como evento/versão), para que projeções passadas permaneçam auditáveis com a regra vigente na época.
  - Exibir na projeção e nos avisos exatamente qual origem (`padrão`, `métrica do vendedor`, `declarado` ou `medido`) e versão sustentam o resultado.
- **Alternativas descartadas:** Embutir taxas de consumo fixas em código ou sobrescrever parâmetros antigos sem versionamento.
- **Consequências:** Respeita a realidade prática de diferentes produtos e vendedores sem violar os princípios de honestidade e imutabilidade histórica (§2).

---

## ADRs Obrigatórios Pendentes para Fases Futuras

1. **Autenticação, papéis, isolamento de dados e consentimento LGPD** (obrigatório antes da Fase 2/3, após respostas às perguntas 2, 3 e 4).
2. **Regra de arredondamento e exibição de embalagens fracionadas** (obrigatório antes da Fase 1/3).
3. **Canais externos de aviso (WhatsApp/SMS/e-mail)** (fora do escopo inicial; só entra mediante ADR aprovado pelo usuário).
