# Como contribuir com o open-commerce

🌐 [English](CONTRIBUTING.md) · **Português**

## Ambiente

Pré-requisitos: [mise](https://mise.jdx.dev) e Docker.

```bash
mise install                              # Java 25 (fixado no mise.toml)
docker compose up -d postgres mailpit     # dependências de desenvolvimento
cd backend && ./mvnw spring-boot:run      # backend em http://localhost:8080
```

`docker compose up -d --build` sobe tudo, inclusive o backend. Se uma porta estiver ocupada, troque-a por variável: `POSTGRES_PORT`, `BACKEND_PORT`, `MAILPIT_SMTP_PORT` ou `MAILPIT_UI_PORT`.

Antes de abrir um PR, rode `./mvnw clean install` dentro de `backend/`. Os testes de integração (`*IT`) usam Testcontainers e precisam do Docker rodando.

## Branches e fluxo de Pull Requests

| Branch | Para quê | Fluxo |
|---|---|---|
| `main` | Código em produção | Recebe merge de `release/*` e de `hotfix/*` |
| `develop` | Integração do próximo release | Recebe merge de `feature/*`, `fix/*` e `mergeback/*` |
| `release/<AAAA-MM-DD>` | Preparação de uma versão, com a data do release | `develop` → `release/<data>` → `main` |
| `feature/<card-ou-titulo>` | Nova funcionalidade ou implementação | `feature/*` → `develop` → `release/<data>` → `main` |
| `fix/<card-ou-titulo>` | Correção de algo que ainda está em `develop` | `fix/*` → `develop` → `release/<data>` → `main` |
| `hotfix/<card-ou-titulo>` | Correção urgente de algo que já está em `main` | `hotfix/*` → `main` → `release/*` (se houver) → `develop` |
| `mergeback/<card-ou-titulo>` | Levar um hotfix de volta para `develop` (e para o release aberto), resolvendo conflitos | `main` → `mergeback/*` → `develop` |

- `<card-ou-titulo>` é o código do card (ex.: `feature/AUR-8-estrutura-inicial`) ou, para quem não tem acesso ao Linear, um título curto em kebab-case (ex.: `fix/frete-cep-invalido`).
- Uma branch resolve uma tarefa só. Não misture alterações de outra tarefa num hotfix: abra uma branch própria.
- Depois de um hotfix entrar na `main`, abra um `mergeback/*` para a `develop` (e para o `release/*` aberto, se houver) e resolva os conflitos nessa branch.
- Como cada PR é integrado:

  | PR | Método | Por quê |
  |---|---|---|
  | `feature/*` ou `fix/*` → `develop` | **Squash** | Um commit por tarefa na `develop`, com o título do PR. Os commits separados de código e de testes continuam visíveis no PR e listados na descrição do commit de squash. |
  | `release/*` → `main` | **Merge commit** | Mantém a ligação entre `main` e `develop`, para o próximo release não dar conflito. |
  | `hotfix/*` → `main` | **Merge commit** | Mesmo motivo; os commits do hotfix precisam ser os mesmos que voltam para a `develop`. |
  | `mergeback/*` → `develop` | **Merge commit** | Traz o histórico da `main` para a `develop` sem duplicar o hotfix. |

- Como o commit de squash usa o título do PR, o título do PR precisa seguir o formato de commit.

## Commits

**Commits e Pull Requests são escritos em inglês** (título e descrição do commit, título e texto do PR).

Formato do título: `<type>(whatChanged): Self-explanatory title`

- **Tipo:** acompanha o prefixo da branch, por extenso: `feature`, `fix`, `hotfix` ou `mergeback`.
- **Escopo:** em camelCase e diz o que mudou (ex.: `checkout`, `stockReservation`, `ci`).
- **Título:** objetivo e auto-explicativo, no imperativo (ex.: "Add", "Fix").
- **Descrição:** uma frase simples, sem muita coisa, dizendo o porquê.
- **Código e testes em commits separados:** primeiro o código, depois os testes, sem deixar o build quebrado em nenhum dos dois.

Exemplos:

```text
feature(checkout): Add shipping quote by zip code
Uses Melhor Envio to calculate shipping in the cart.

fix(coupon): Fix per-CPF usage limit bypassed with different e-mails
The limit counted by e-mail instead of the customer's CPF/CNPJ.

hotfix(payment): Fix Mercado Pago webhook rejected despite a valid signature
The signature check used the parsed body instead of the raw one.

mergeback(payment): Bring the Mercado Pago webhook fix into develop
Takes the hotfix from main into develop, with conflicts resolved.
```

Mudanças só de documentação seguem o mesmo padrão, com o tipo da branch em que estão (ex.: `feature(docs): ...`).

## Pull Requests

- Todo PR precisa ser **aprovado por pelo menos um revisor** e estar com o CI verde.
- Na `main`, essa aprovação precisa ser do mantenedor (@jixkls), o code owner em `.github/CODEOWNERS`.
- Todo PR deve conter (o template já traz as seções):
  - **Title:** no mesmo formato dos commits, em inglês.
  - **Context:** o problema ou o card que motivou a mudança.
  - **What changes:** a lista objetiva das alterações.
  - **Tests:** o que foi testado e como (testes automatizados, passos manuais).
  - **Dependency:** o PR do qual este depende, se houver.
  - **Notes:** opcional, para qualquer coisa a mais.
- Toda documentação existe em `docs/pt-BR/` (fonte) e `docs/en/` (tradução), com o mesmo nome de arquivo. Um PR que muda um documento atualiza os dois.

## Issues

As issues são priorizadas nesta ordem:

1. **Urgent:** algo quebrado em produção ou um risco de segurança. Só os mantenedores aplicam o label `urgent`.
2. **Fix:** bug (label `fix`).
3. **Improvement:** melhoria ou nova funcionalidade (label `improvement`).

Problemas de segurança **não** devem virar issue pública: fale diretamente com os mantenedores.

**Bug (Fix)** deve conter:
- **Descrição do bug:** o que deu errado, de forma objetiva.
- **Passos para reproduzir:** lista numerada do caminho exato que causa o erro.
- **Comportamento esperado vs. atual:** o que deveria ter acontecido e o que realmente aconteceu.
- **Ambiente:** sistema operacional, navegador, versões do projeto, do Node e do banco, ou o dispositivo usado.

**Improvement** deve conter:
- **Problema / motivação:** qual dor ou necessidade a mudança resolve.
- **Solução proposta:** como você imagina o funcionamento esperado.
- **Critérios de aceite:** uma checklist (`- [ ]`) do que precisa estar pronto para a tarefa ser considerada concluída.

Os formulários de issue do GitHub já pedem esses campos.

## Licença

Ao contribuir, você concorda que sua contribuição é licenciada sob a [Apache License 2.0](LICENSE).
