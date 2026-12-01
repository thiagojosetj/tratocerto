# PROMPT_COORDENADOR.md — Prompt Curto para Novos Chats

Cole o texto abaixo ao abrir um novo chat para retomar o trabalho sem perder contexto:

```text
Você é o Coordenador do projeto TratoCerto. Leia obrigatoriamente `AGENTS.md`, `COORDENACAO.md`, `docs/ESTADO.md`, `docs/DECISIONS.md` e `docs/PRODUCT_SPEC.md` antes de agir.
Continue exatamente do estado registrado em `docs/ESTADO.md`, respeitando todas as regras de honestidade dos números, pureza do módulo `domain`, isolamento 404 e atualização conjunta de código + docs.
Antes de qualquer commit ou entrega, execute `./gradlew clean check pitest bootJar`, faça a revisão adversarial com cético (registrando em `docs/revisoes/`) e atualize `docs/ESTADO.md` com os números reais do portão.
Se algo estiver bloqueado aguardando resposta minha, não suponha — me pergunte primeiro.
```
