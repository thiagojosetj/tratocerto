# Revisão Completa de Acessibilidade (WCAG 2.1 AA) e Leveza SSR — TratoCerto

Este documento registra a auditoria de acessibilidade (**WCAG 2.1 nível AA**) e de orçamento leve para 3G rural (**ADR-003**) realizada na **Fase 7 — Endurecimento** sobre todas as 18 páginas e 6 fragmentos Thymeleaf e sobre `app/src/main/resources/static/css/tratocerto.css`.

---

## 1. Resumo das Melhorias Aplicadas

| Categoria | Critério WCAG 2.1 | Achado Identificado na Auditoria | Correção Aplicada |
|---|---|---|---|
| **Contraste não textual** | 1.4.11 (Contraste não textual ≥ 3:1) | Bordas de `<input>`, `<select>` (`#b8c2b0` — **1,85:1**) e `.filter-pill` (`#d7ddd1` — **1,39:1**) sobre `#ffffff` estavam abaixo de 3:1. | Escurecidas para `#6f7c68` sobre `#ffffff` (**4,41:1**, acima do piso 3:1) em `tratocerto.css`. |
| **Foco visível** | 2.4.7 (Foco visível) | Faltavam regras `:focus-visible` explícitas e de alto contraste (especialmente na `.topbar` verde). | Adicionado `outline: 3px solid var(--info); outline-offset: 2px;` global e `outline: 3px solid #ffffff;` dentro de `.topbar a:not(.skip-link)` / `.topbar button`. |
| **Salto de bloco** | 2.4.1 (Ignorar blocos) | Layouts públicos, de erro e autenticados não possuíam *skip link* nem destino `#conteudo-principal` focável. | Adicionado `<a class="skip-link" href="#conteudo-principal">Ir para o conteúdo principal</a>` antes do `<header class="topbar">` e `id="conteudo-principal" tabindex="-1"` nos 18 `<main>`. |
| **Página/filtro atual** | 1.3.1 / 4.1.2 (Nome, função e valor) | Navegação e pílulas de filtro indicavam estado apenas por classe visual (`.nav-active`, `.filter-pill-active`). | Adicionados `aria-current="page"` nos links de navegação e `aria-current="true"` nos filtros ativos de avisos, além de texto `.sr-only` com singular/plural (`aviso pendente` / `avisos pendentes`) separado por espaço no contador do menu. |
| **Rótulos em formulários** | 1.3.1 / 3.3.2 / 4.1.2 | Os dois `<input type="text" name="note">` inline de `fragments/alert-card.html` dependiam apenas de `placeholder`. | Adicionado `aria-label="Observação opcional da ciência"` em ambos os campos; demais formulários já possuíam `<label for>` explícito. |
| **Cabeçalhos de tabela** | 1.3.1 (Informação e relações) | Cabeçalhos `<th>` de todas as tabelas não declaravam `scope="col"`. | Adicionado `scope="col"` em **todos** os `<th>` das páginas e fragmentos. |
| **Páginas de erro** | 2.4.5 / 3.2.3 / 1.4.4 | `error.html` e `error-404.html` estavam sem stylesheet `tratocerto.css`, cabeçalho e rota de retorno. | Estilizadas com `tratocerto.css`, `<header class="topbar">`, `role="alert"` no erro 400/405 e link `"Voltar para a página inicial"`. |

---

## 2. Matriz de Contraste Medida (`tratocerto.css`)

| Par de Cores | Hexadecimal (Frente / Fundo) | Razão Calculada | Exigência WCAG AA | Situação |
|---|---|---|---|---|
| Texto principal / fundo | `#1c2419` / `#f6f7f4` | **14,84:1** | ≥ 4,5:1 | Aprovado |
| Texto principal / cartão | `#1c2419` / `#ffffff` | **15,96:1** | ≥ 4,5:1 | Aprovado |
| Texto secundário `.muted` / cartão | `#52604d` / `#ffffff` | **6,69:1** | ≥ 4,5:1 | Aprovado |
| Texto secundário `.muted` / premissa | `#52604d` / `#f8f9f6` | **6,33:1** | ≥ 4,5:1 | Aprovado |
| Texto secundário `.muted` / fundo | `#52604d` / `#f6f7f4` | **6,22:1** | ≥ 4,5:1 | Aprovado |
| Barra e botão primário (branco / `--accent`) | `#ffffff` / `#245c36` | **7,90:1** | ≥ 4,5:1 | Aprovado |
| Botão secundário (`--accent` / branco) | `#245c36` / `#ffffff` | **7,90:1** | ≥ 4,5:1 | Aprovado |
| Selo / alerta perigo (`--danger` / `--danger-bg`) | `#9b1c1c` / `#fdeaea` | **7,04:1** | ≥ 4,5:1 | Aprovado |
| Selo / alerta atenção (`--warn` / `--warn-bg`) | `#8a4b00` / `#fff5e5` | **6,30:1** | ≥ 4,5:1 | Aprovado |
| Selo informativo (`--info` / `--info-bg`) | `#1d4e89` / `#eaf2fb` | **7,43:1** | ≥ 4,5:1 | Aprovado |
| Selo ok (`--ok` / `--ok-bg`) | `#1e6b3a` / `#e9f6ee` | **5,86:1** | ≥ 4,5:1 | Aprovado |
| Borda de `<input>`, `<select>` e `.filter-pill` / fundo branco | `#6f7c68` / `#ffffff` | **4,41:1** | ≥ 3,0:1 (SC 1.4.11) | Aprovado |

---

## 3. Semântica, Mobile 3G Rural e Zero JavaScript

- **Idioma e viewport:** todas as 18 páginas declaram `<html lang="pt-BR">` e `<meta name="viewport" content="width=device-width, initial-scale=1.0">`.
- **Zero JavaScript e CSP restritiva:** nenhuma página renderizada contém `<script>`, reforçado no cabeçalho HTTP `Content-Security-Policy: ... script-src 'none'`.
- **Alvos de toque mobile (`@media (max-width: 640px)`):** `button`, `.btn`, `input`, `select`, links de navegação, `.back-link`, `.filter-pill` e `<summary>` garantem `min-height: 44px` em telas estreitas.
- **Orçamento de carga (3G rural):** páginas da área do produtor permanecem compactas em HTML puro sem *bundles* ou fontes externas (`< 32 KB` validado continuamente em `AccessibilityAndHardeningIntegrationTest`).
- **Regiões vivas e erros:** mensagens flash usam `role="status"` (sucesso) e `role="alert"` (aviso/erro); tela de erro genérico usa `role="alert"`.
