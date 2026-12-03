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
- **Adendo (2026-12-01 — Fase 1):** Com o amadurecimento da suíte matemática no módulo `domain`, o piso mínimo (`mutationThreshold`) em `domain/build.gradle.kts` foi elevado de **90%** para **95%** (nunca podendo ser reduzido).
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

- **Status:** Aceito *(com adendo em 2026-12-01)*
- **Data:** 2026-11-30
- **Contexto:** Na abertura do projeto, o usuário acrescentou a ressalva de que o vendedor precisa poder definir quanto o animal consome de acordo com o peso, com o cálculo baseado nessas métricas do vendedor, mantendo um valor padrão para cada variável e permitindo que o vendedor altere esses parâmetros.
- **Decisão:**
  - Modelar parâmetros configuráveis de consumo em função do peso vivo (ex.: percentual de peso vivo, faixas/fatores por peso, GMD padrão, faixas de consumo livre e fator sazonal águas/seca), com **valores padrão explícitos e editáveis** para cada variável.
  - Aplicar a hierarquia explícita de honestidade: `Medido (conferência física) > Declarado no lote > Métrica configurada pelo vendedor > Padrão de referência (explicitamente aceito)`. Nunca aplicar valor padrão por fallback silencioso sem confirmação prévia quando não houver taxa declarada/configurada (§2.3).
  - Tratar alterações nas métricas do vendedor de forma **versionada e append-only** (como evento/versão), para que projeções passadas permaneçam auditáveis com a regra vigente na época.
  - Exibir na projeção e nos avisos exatamente qual origem (`padrão`, `métrica do vendedor`, `declarado` ou `medido`) e versão sustentam o resultado.
- **Adendo (2026-12-01 — Fase 1):** Em resposta às definições do usuário (#9 e #3), fica confirmado o escopo na loja por produto/categoria com permissão de **sobrescrita por cliente/lote** (`CLIENT_OVERRIDE`), com autoria (`EventAuthor`) e data de vigência (`effectiveDate`). Uma métrica `SELLER_METRIC` ou `CLIENT_OVERRIDE` criada **após** uma conferência física antiga entra em vigor a partir da sua `effectiveDate`, sem reinterpretar retroativamente conferências passadas.
- **Alternativas descartadas:** Embutir taxas de consumo fixas em código ou sobrescrever parâmetros antigos sem versionamento.
- **Consequências:** Respeita a realidade prática de diferentes produtos e vendedores sem violar os princípios de honestidade e imutabilidade histórica (§2).

---

## ADR-007: Nome definitivo TratoCerto e modelo single-store com foco de portfólio e validação prática

- **Status:** Aceito
- **Data:** 2026-12-01
- **Contexto:** O nome `Cocho` era provisório e havia duas decisões de escopo em aberto (portfólio vs loja real imediata; uma loja vs multi-inquilino).
- **Decisão:**
  - Adotar **`TratoCerto`** como nome definitivo do produto, pacotes (`com.tratocerto.*`), artefatos e configurações (`TRATOCERTO_DB_*`).
  - Modelar para **uma única loja** (*single-store*), mantendo nível de qualidade de produção para portfólio e validação prática futura com cliente real do ramo agropecuário.
  - Preservar isolamento rigoroso entre produtores/clientes da loja (acesso cruzado sempre retorna **HTTP 404**).
- **Alternativas descartadas:** Multi-inquilino SaaS entre múltiplas lojas desde a Fase 1; manter nome provisório em código até fases tardias.
- **Consequências:** Reduz complexidade acidental de multi-tenancy de loja sem sacrificar a segurança entre produtores nem a clareza de código de portfólio.

---

## ADR-008: Decomposição e exibição exata de embalagens por divisão euclidiana em gramas inteiros

- **Status:** Aceito
- **Data:** 2026-12-01
- **Contexto:** Exibir `12,4 sacos` de 30 kg ou truncar para `12 sacos` mascara massa real de estoque e quebra a honestidade dos números (§7 do `AGENTS.md`).
- **Decisão:**
  - Decompor qualquer `Mass` (em gramas inteiros `long`) relativa a uma `PackagingUnit` (`unitGrams > 0`) por divisão euclidiana exata: `wholeUnits = grams / unitGrams` e `remainderGrams = grams % unitGrams`.
  - Exibir o restante em quilogramas exatos quando múltiplo de 1.000 g (ex.: `12 sacos e 12 kg`), com separador decimal apenas na apresentação quando houver fração sub-quilograma (ex.: `12 sacos e 12,5 kg` ou `500 g`), sem nunca truncar saldo positivo para zero nem usar `double` no armazenamento ou cálculo.
- **Alternativas descartadas:** Arredondamento comercial para inteiro mais próximo; exibição fracionária decimal de sacos (`12,4 sacos`).
- **Consequências:** Consistência exata entre módulo `domain`, telas SSR, relatórios e avisos.

---

## ADR-009: Entrada dupla (vendedor e produtor) com autoria explícita, áreas por papel e consentimento LGPD

- **Status:** Aceito
- **Data:** 2026-12-01
- **Contexto:** O usuário confirmou o desejo de ter áreas separadas para vendedor e produtor e permitir que ambos registrem informações relevantes sem gerar conflitos nem vazamento entre clientes.
- **Decisão:**
  - Todo evento de estoque e rebanho carrega autoria explícita (`SELLER` ou `PRODUCER`) em histórico append-only (nunca sobrescrevendo silenciosamente entradas do outro ator).
  - Na camada web (Fases 2–4), implementar autenticação via Spring Security com papéis distintos (`ROLE_SELLER` e `ROLE_PRODUCER`), separando a área operacional do vendedor da área de programação/conferência do produtor (nunca apenas abas visuais no mesmo contexto sem controle de autorização).
  - A visibilidade do vendedor sobre projeções/estoques alimentados pelo produtor respeitará consentimento LGPD explícito e revogável pelo produtor (a detalhar no esquema da Fase 2).
- **Alternativas descartadas:** Sistema somente para vendedor; abas na mesma interface sem autenticação e separação de papéis.
- **Consequências:** Permite uso autônomo pelo vendedor ou colaborativo com o produtor mantendo rastreabilidade total e segurança por papel.

---

## ADR-010: Alvo de implantação em VPS Linux com Docker e proxy HTTPS

- **Status:** Aceito
- **Data:** 2026-12-01
- **Contexto:** O usuário busca custo previsível e possibilidade de hospedar outros projetos pessoais junto com a aplicação Java 21 + PostgreSQL.
- **Decisão:**
  - Preparar o empacotamento e a operação (a partir das fases de endurecimento/deploy) para **VPS Linux com Docker** (compatível com Hostinger KVM 2 — 8 GB RAM / 2 vCPU — ou Hetzner Cloud), com proxy reverso HTTPS (ex.: Caddy) servindo múltiplas aplicações por subdomínio.
  - Não provisionar nem contratar VPS durante as Fases 1–2; desenvolvimento e portão seguem 100% locais com Docker/Testcontainers.
- **Alternativas descartadas:** Hospedagem compartilhada PHP (incompatível com JVM/Postgres); PaaS gerenciado caro por serviço.
- **Consequências:** Arquitetura simples, portável e econômica sem custo recorrente antecipado.

---

## ADR-011: Autenticação Spring Security, papéis, isolamento HTTP 404, credenciais e consentimento LGPD revogável

- **Status:** Aceito
- **Data:** 2026-12-01
- **Contexto:** A Fase 2 introduz persistência em PostgreSQL para produtores, usuários, estoques, rebanhos, métricas de consumo e consentimento LGPD, exigindo controle de acesso explícito (ADR-009), isolamento estrito com retorno **HTTP 404** em acesso cruzado (`AGENTS.md` §6.1), zero segredos versionados (`AGENTS.md` §6.2) e nenhuma PII em logs/erros (`AGENTS.md` §6.3).
- **Decisão:**
  - **Dependências novas autorizadas (`app/build.gradle.kts`):** `org.springframework.boot:spring-boot-starter-security` e `org.springframework.boot:spring-boot-starter-security-test` (versões gerenciadas pelo BOM do Spring Boot `4.0.10`).
  - **Modelo de autenticação e sessão:** Sessão HTTP *stateful* com autenticação por formulário (`GET /login`, `POST /login`, `POST /logout`), proteção CSRF ativa (padrão Spring Security para SSR Thymeleaf) e `BCryptPasswordEncoder` como `PasswordEncoder`.
  - **Rotas públicas vs autenticadas:** Apenas `GET /`, `GET /login` e `GET /error` são públicos. Rotas `/produtor/**` exigem `ROLE_PRODUCER`; rotas `/vendedor/**` exigem `ROLE_SELLER`; qualquer outra rota exige usuário autenticado (`anyRequest().authenticated()`).
  - **Gestão de credenciais (zero segredos versionados):** A tabela `app_users` armazena apenas `password_hash` BCrypt. Nenhuma senha real ou de demonstração pode aparecer em `application.properties`, migrações Flyway ou código versionado; eventuais contas operacionais ou de demonstração são provisionadas somente por variáveis de ambiente ou fixtures isoladas de teste.
  - **Isolamento estrito e HTTP 404 (nunca 403 em dados de cliente):**
    - Todo usuário `ROLE_PRODUCER` é vinculado no banco a exatamente um `producer_id` (`CHECK` relacional em `app_users`).
    - Toda consulta e comando sob `/produtor/**` é escopado exclusivamente pelo `producer_id` do usuário autenticado. Qualquer tentativa de acessar `stockAccountId` inexistente ou pertencente a outro produtor lança `ResourceNotFoundException` retornando **HTTP 404** com resposta genérica (sem PII e sem stack trace).
    - Fronteiras entre papéis (`ROLE_PRODUCER` acessando `/vendedor/**` ou `ROLE_SELLER` acessando `/produtor/**`) falham fechadas pela autorização do Spring Security.
  - **Consentimento LGPD append-only e revogável:**
    - Histórico registrado na tabela append-only `lgpd_consent_events` (`GRANTED` ou `REVOKED`), protegida por trigger PostgreSQL contra `UPDATE` e `DELETE`.
    - Ausência de evento significa **sem consentimento** (*fail-closed*). O estado vigente é sempre o último evento por sequência (`id DESC`).
    - Apenas o próprio produtor autenticado (`ROLE_PRODUCER`) concede ou revoga seu consentimento (`POST /produtor/consentimento`).
    - Quando `ROLE_SELLER` consulta `GET /vendedor/estoques/{stockAccountId}` de produtor sem consentimento `GRANTED` vigente, o sistema retorna **HTTP 404** sem vazar existência nem dados do produtor; a fila `GET /vendedor/fila` exibe exclusivamente estoques de produtores com consentimento `GRANTED` vigente.
  - **Higiene de PII e logs:** A tabela `producers` armazena apenas `id` opaco e `operational_label` (sem CPF/CNPJ, telefone ou endereço). Logs, exceções e páginas de erro nunca registram nome completo, documento, telefone, endereço ou credenciais, utilizando apenas identificadores opacos.
- **Alternativas descartadas:** Autenticação stateless JWT (complexidade desnecessária para SSR Thymeleaf); retorno HTTP 403 em acesso cruzado entre produtores (violaria `AGENTS.md` §6.1 ao confirmar existência do recurso alheio); coluna booleana mutável de consentimento em `producers` (violaria `AGENTS.md` §2.6).
- **Consequências:** Isolamento auditável desde a camada de persistência, histórico LGPD imutável e compatibilidade direta com as telas SSR das Fases 3 e 4.

---

## ADRs Obrigatórios Pendentes para Fases Futuras

1. **Canais externos de aviso (WhatsApp/SMS/e-mail)** (fora do escopo inicial; só entra mediante ADR aprovado pelo usuário).
