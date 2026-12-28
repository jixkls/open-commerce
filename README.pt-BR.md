# open-commerce

🌐 [English](README.md) · **Português**

Uma base open-source de e-commerce para lojas brasileiras: **uma loja por deploy**. Clone, suba localmente com Docker e adapte para começar a vender, sem escrever do zero todo o boilerplate de uma loja online.

> [!NOTE]
> **Status: início do desenvolvimento (fase F0, Fundação).** O esqueleto do backend compila, sobe com o Docker Compose e é testado no CI. As funcionalidades abaixo ainda não existem: descrevem o que está sendo construído.

## O que vai ter

- **Painel admin:** um lugar só para gerir a loja e os canais de venda externos, com um "mundo" separado por canal (primeiro a loja própria, depois o Mercado Livre). Cobre produtos, categorias, preços, estoque, pedidos, envio e rastreio, cupons, banners, blog, redirecionamentos 301 e o registro dos e-mails enviados.
- **Storefront de referência:** renderizado no servidor para SEO, com catálogo, carrinho, checkout, pagamento, acompanhamento do pedido e conta do cliente. Cada loja pode construir o próprio front a partir dele, usando a mesma API.
- **Checkout sem senha:** criar conta é opcional. O cliente entra com um código de uso único enviado por e-mail.
- **Integrações, cada uma atrás de uma interface:**
  - Mercado Pago (PIX e cartão) para pagamentos;
  - Melhor Envio para frete;
  - NF-e via Sefaz para notas fiscais;
  - Mercado Livre como canal de venda;
  - Resend para e-mail.

  Cada uma também tem uma implementação falsa, para o desenvolvimento não precisar de conta externa.
- **Segurança e integridade dos dados desde o início:**
  - cookies de sessão com proteção contra CSRF;
  - 2FA obrigatório no admin;
  - soft delete e chaves estrangeiras restritivas;
  - histórico só de inserção e trilha de auditoria;
  - exportação e anonimização pela LGPD.

## Stack

| Camada | Tecnologia |
|---|---|
| Backend | Java 25, Spring Boot 4, Spring Modulith (monólito modular), Spring Data JPA + QueryDSL, Flyway, PostgreSQL 18 |
| API | REST com contrato OpenAPI e cliente TypeScript gerado (`openapi-typescript` + `openapi-fetch`) |
| Admin | Vite, React, TypeScript, Tailwind |
| Storefront | Next.js (App Router, SSR), TypeScript, Tailwind |
| Ferramentas | Maven Wrapper, workspaces do Yarn 4, `mise`, Docker Compose, Testcontainers, Playwright |
| Produção | Uma VPS com Docker Compose, Nginx e Cloudflare (WAF, armazenamento R2) |

SQL nativo e JPQL em string são proibidos. As consultas usam métodos derivados ou QueryDSL, e o build barra quem quebrar essa regra.

## Estrutura do repositório (planejada)

```
backend/              Monólito modular Spring Boot
admin/                Painel admin (Vite + React)
storefront/           Storefront de referência (Next.js)
packages/api-client/  Cliente TypeScript gerado a partir do spec OpenAPI
e2e/                  Testes ponta a ponta com Playwright
infra/                Deploy de produção (compose.prod.yml, Nginx)
docker-compose.yml    Ambiente de desenvolvimento (Postgres, Mailpit, backend)
docs/en/, docs/pt-BR/ Design, planos e arquitetura (mesmos arquivos nos dois idiomas)
```

## Rodando localmente

Pré-requisitos: [mise](https://mise.jdx.dev) e Docker.

```bash
mise install && corepack enable && yarn install
docker compose up -d postgres mailpit
cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

- Health: <http://localhost:8080/actuator/health>
- Mailpit (e-mails enviados pela aplicação): <http://localhost:8025>
- `./mvnw verify` exige o Docker em execução, pois os testes usam Testcontainers.
- Todas as configurações têm padrão, então não é preciso um `.env`. Para mudar portas, veja [`.env.example`](.env.example).
- O profile `dev` guarda os padrões locais. Sem ele, o backend exige as variáveis `POSTGRES_*` e falha na inicialização se faltarem.
- Login do admin em desenvolvimento: `admin@example.com` / `dev-admin-password`, criado só no profile `dev`. O primeiro acesso pede configurar um aplicativo autenticador (2FA obrigatório). Em produção, defina `OPENCOMMERCE_ADMIN_BOOTSTRAP_EMAIL`, `OPENCOMMERCE_ADMIN_BOOTSTRAP_NAME` e `OPENCOMMERCE_ADMIN_BOOTSTRAP_PASSWORD` (senha com no mínimo 12 caracteres); o administrador inicial é criado só se ainda não existir um.

### Tudo em contêineres

```bash
docker compose --profile apps up -d --build   # backend, admin e storefront, além de postgres e mailpit
```

- Storefront: <http://localhost:3000> (`STOREFRONT_PORT`)
- Admin: <http://localhost:8081> (`ADMIN_PORT`); faz proxy de `/api` para o backend
- Backend: <http://localhost:8080/actuator/health>

### Testes end-to-end

Com a stack acima em execução:

```bash
yarn workspace e2e exec playwright install chromium   # uma vez
yarn workspace e2e test
```

Use `STOREFRONT_URL` e `ADMIN_URL` se você mudou as portas. O smoke test entra no admin com o administrador de desenvolvimento (`ADMIN_EMAIL` e `ADMIN_PASSWORD` substituem o login). O mesmo smoke test roda no CI (job `E2E · smoke`).

## Documentação

Todo documento existe em português (`docs/pt-BR/`) e em inglês (`docs/en/`), com os mesmos nomes de arquivo. O português é a fonte: se as versões divergirem, vale ele.

- [Documento de design](docs/pt-BR/design/2026-12-18-open-commerce-design.md): objetivos, arquitetura, domínio, integrações, segurança e decisões.
- [Roadmap](docs/pt-BR/plans/2026-12-18-roadmap.md): fases e cards com critérios de aceite.
- [Plano da fase F0](docs/pt-BR/plans/2026-12-18-f0-foundation.md): objetivos, regras firmes e critérios dos cards da fundação (guia, não roteiro).
- [Arquitetura](docs/pt-BR/architecture.md): módulos, dependências entre eles e como o backend está organizado hoje.
- [Camadas](docs/pt-BR/layers.md): onde cada tipo de classe fica dentro de um módulo e o que o build permite ou proíbe.
- [Segurança](docs/pt-BR/security.md): controles de segurança que já existem e o esboço planejado para as próximas fases.

## Roadmap resumido

- **Marco 1 (MVP):** fundação, identidade do admin, catálogo, clientes e checkout, pagamentos, envio com rastreio manual, conteúdo (banners, blog, redirecionamentos) e preparação para produção com auditoria de segurança.
- **Marco 2:** etiqueta de envio automática, devoluções, importação por CSV, avaliações de produtos, emissão de NF-e e o canal Mercado Livre.
- **Depois:** cache dedicado, novos canais de venda (Shopee, TikTok Shop), regras de atacado e boleto.

## Como contribuir

Veja o [CONTRIBUTING.pt-BR.md](CONTRIBUTING.pt-BR.md) para o ambiente, o fluxo de branches e PRs, o padrão de commits e os templates de issue. Em resumo:

- **Código:** código e identificadores em inglês; a interface em português do Brasil.
- **Commits:** `<feature|fix|hotfix|mergeback>(whatChanged): Title` e uma frase de descrição, em inglês, com código de produção e testes em commits separados.
- **Branches:** `feature/*` e `fix/*` → `develop` → `release/<data>` → `main`; `hotfix/*` → `main`, depois `mergeback/*` → `develop`.
- **Pull requests:** pelo menos uma aprovação e o CI verde.

## Licença

[Apache License 2.0](LICENSE)
