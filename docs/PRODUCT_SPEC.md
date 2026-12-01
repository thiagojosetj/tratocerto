# PRODUCT_SPEC.md — Especificação de Produto do Cocho

> Documento vivo de produto. Contém apenas requisitos já definidos pelo usuário e decisões explícitas.
> Suposições sobre perguntas abertas da Fase 0 são proibidas.

## 1. O Problema

Produtores rurais compram ração, sal mineral e suplemento para o gado sem visibilidade confiável de quando o estoque vai terminar. O estoque zera de surpresa, o gado fica sem suplemento e o vendedor perde o momento certo de reabastecer o cliente.

**Solução:** Calcular por quanto tempo o estoque entregue ao produtor vai durar, considerando crescimento do rebanho e regras de consumo, e gerar avisos antecipados no ponto de reposição.

### 1.1 O que o Cocho NÃO faz

- Emissão de nota fiscal, financeiro, boleto ou cobrança.
- Formulação de dieta nutricional (não recomenda formulação; projeta o consumo configurado/declarado).
- Rastreabilidade individual de animais, controle vacinal ou pesagem individual.
- Marketplace / transação comercial dentro da plataforma.

## 2. Princípios de Honestidade dos Números

1. **Projeção é sempre rotulada como projeção**, nunca como fato absoluto.
2. **Toda projeção exibe sua base** (ou a mantém a um toque): cabeças, peso/GMD ou regra de consumo, origem da métrica, e data da última conferência física.
3. **Nenhuma taxa de consumo é inventada.** Valores padrão existem apenas como referência explícita e editável; se nada foi configurado nem declarado, o sistema solicita a informação.
4. **Conferência física vence projeção** e exibe ao usuário a diferença entre o projetado e o medido.
5. **Inconsistências nunca são escondidas:** conferência maior que o estoque projetado sem compra intermediária gera alerta visível.
6. **Histórico append-only:** compras/entregas, conferências, eventos de rebanho e alterações de métricas de consumo preservam a linha do tempo imutável para auditabilidade de projeções passadas.
7. **Consumo livre (`ad libitum`) usa faixa (`mín–máx`)** na matemática, na interface, nos relatórios e nos avisos.

## 3. Especificação Matemática e Unidades

### 3.1 Integração dia a dia (nunca divisão simples)

Para animais em crescimento, o consumo depende do peso vivo, que cresce diariamente pelo Ganho Médio Diário (GMD):

- `peso(d) = peso_inicial + GMD * d`
- `consumo(d) = f(peso(d), métrica_ativa, estação)`
- O saldo em gramas (`long`) é decrementado dia a dia. O primeiro dia em que o saldo não cobre o consumo diário define a data de esgotamento projetada.

### 3.2 Consumo livre (`ad libitum`)

Para suplementos de consumo livre (ex.: sal mineral, proteico), a projeção calcula dois cenários de consumo (limite inferior e limite superior da faixa configurada/sazonal), produzindo um intervalo explícito (ex.: *"entre 38 e 61 dias"*).

### 3.3 Métricas de consumo por peso configuráveis pelo vendedor

*(Ressalva explícita registrada pelo usuário na abertura do projeto.)*

- O vendedor deve poder definir e ajustar **quanto o animal consome de acordo com o peso** (ex.: percentual do peso vivo por dia, parâmetros por faixa de peso, GMD de referência, faixas mín–máx para consumo livre e fatores de estação águas/seca).
- **Valores padrão editáveis:** Cada variável da fórmula/tabela de consumo possui um **valor padrão de referência** sugerido, que o vendedor pode **aceitar explicitamente**, **alterar** ou **restaurar**. Em coerência com o §2.3, valores padrão **nunca** entram em cálculo por fallback silencioso: se nenhuma métrica do vendedor foi configurada/aceita nem houve declaração no lote, o sistema solicita a informação antes de gerar projeção.
- **Cálculo guiado pelas métricas do vendedor:** Quando não há taxa específica declarada no lote nem taxa medida por conferência física, o motor de projeção utiliza as métricas configuradas (ou explicitamente aceitas) pelo vendedor para derivar `consumo(d)` a partir do peso do lote.
- **Rastreabilidade e honestidade (§2.3 e §2.6):**
  - Hierarquia explícita de origem: `Medido (conferência física) > Declarado no lote > Métrica configurada pelo vendedor > Padrão de referência (explicitamente aceito)`.
  - A tela e o aviso informam qual origem e qual versão de regra sustentam o número exibido.
  - Alterações do vendedor geram **nova versão** de configuração (append-only), preservando o histórico do que estava vigente em projeções passadas.
- **Detalhe pendente de confirmação com o usuário:** se as métricas do vendedor valem por produto/categoria para toda a loja ou se também permitem ajuste fino por cliente/lote (ver §7).

### 3.4 Ponto de reposição

O aviso de reposição dispara quando:

`dias_restantes <= prazo_de_entrega + folga_de_seguranca`

Ambos os prazos são dados configuráveis por cliente e produto, nunca constantes em código. A visão principal do vendedor é a **fila ordenada pela data de reposição**.

### 3.5 Unidades e precisão

- Estoque interno armazenado exclusivamente em **gramas inteiros (`long`)**.
- Conversão na borda para a unidade de compra do cliente (saco de 30 kg/40 kg, big bag de 500 kg/1000 kg, granel em tonelada).
- Regra de arredondamento e exibição de fracionado (ex.: `12 sacos e 12 kg`) será formalizada em ADR específico antes da Fase 1/3.

## 4. Entrada Quase Zero

- **Vendas/entregas:** lançadas no fluxo normal do vendedor; o estoque inicia na **data de entrega**.
- **Rebanho:** declarado uma vez por lote/cocho e atualizado apenas por eventos (compra, venda, morte, mudança de lote, mudança de suplemento/dieta).
- **Conferência física:** entrada opcional de alto valor para recalibrar a taxa real e revelar inconsistências.
- **Proibido:** tela ou fluxo de lançamento diário de trato.

## 5. Segurança, Privacidade e LGPD

- Isolamento rigoroso por dono do dado com resposta **HTTP 404** (nunca 403) em tentativas de acesso cruzado.
- Zero segredos no código ou configuração versionada.
- Zero PII em logs, mensagens de erro ou métricas.
- Consentimento explícito e revogável para compartilhamento de estoque entre produtor e vendedor (modelado por ADR na Fase 2/4).
- Avisos externos (WhatsApp, SMS, e-mail) fora do escopo inicial até ADR dedicado.

## 6. Armadilhas Críticas a Validar em Toda Fase

1. Data de compra ≠ data de entrega ≠ início do estoque.
2. Fuso horário explícito `America/Sao_Paulo`.
3. Rebanho zerado retorna ausência de projeção (nunca infinito ou exceção aritmética).
4. Mudança de época (águas × seca) dentro da janela de projeção.
5. Transferência de animais entre lotes sem dupla contagem.
6. Estoques separados por lote/cocho e produto.
7. Proibição de `double`/`float` para massa.
8. Arredondamento consistente de embalagens.
9. Conferência maior que o projetado sem compra gera inconsistência visível.

## 7. Perguntas em Aberto (Bloqueiam início da Fase 1)

As 8 perguntas do prompt inicial (e o detalhe de escopo da ressalva do vendedor) permanecem **sem suposição** aguardando resposta do usuário:

1. Projeto para uma **loja de ração real** (com cliente e prazo) ou **projeto de portfólio**?
2. **Uma loja ou várias?** (Impacto de multi-inquilino real desde a modelagem.)
3. **Quem digita:** o vendedor, o produtor ou os dois?
4. **O produtor terá acesso**, ou só o vendedor vê?
5. **Quais produtos entram:** só sal mineral e proteico, ou também ração, concentrado, silagem, núcleo?
6. **Qual o prazo de entrega típico** da loja e a folga de segurança usada na prática?
7. **Onde vai rodar**, e qual o orçamento mensal máximo?
8. **O nome:** `Cocho` é definitivo ou provisório?
9. *(Sobre a ressalva do vendedor)* As métricas configuráveis de consumo por peso do vendedor devem valer por **produto/categoria** na loja inteira, ou também permitir **sobrescrita por cliente/lote**?
