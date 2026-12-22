# Segurança (esboço inicial)

> 🌐 **Português (fonte)** · [English](../en/security.md)

Este documento registra os controles de segurança **que já existem no código** na fase F0 e o **esboço planejado** para as próximas fases, conforme a §10 do [documento de design](design/2026-12-18-open-commerce-design.md). Ele será ampliado à medida que autenticação, checkout, pagamentos e deploy entrarem no repositório.

Documentos relacionados: [Arquitetura](architecture.md) · [Camadas](layers.md) · [Documento de design (§10)](design/2026-12-18-open-commerce-design.md)

---

## 1. O que já existe no código hoje (F0)

| Controle                                 | Onde está                                                                              | Comportamento atual                                                                                                                                                                                                                         |
| ---------------------------------------- | -------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Credenciais obrigatórias fora de `dev`   | `backend/src/main/resources/application.yml`                                           | `POSTGRES_HOST`, `POSTGRES_DB`, `POSTGRES_USER` e `POSTGRES_PASSWORD` não têm valor padrão fora do profile `dev` (`POSTGRES_PORT` tem padrão `5432`), impedindo que produção suba com senha local por acidente.                             |
| Padrões locais isolados no profile `dev` | `backend/src/main/resources/application-dev.yml`, `.env.example`, `docker-compose.yml` | Contêm apenas valores de desenvolvimento local (sem segredos reais). O comentário de `application-dev.yml` alerta para nunca usar esse profile em produção.                                                                                 |
| Superfície mínima do Actuator            | `backend/src/main/resources/application.yml`                                           | Expõe somente `health` (`management.endpoints.web.exposure.include: health`).                                                                                                                                                               |
| Cabeçalhos de proxy                      | `backend/src/main/resources/application.yml`                                           | `server.forward-headers-strategy: framework` habilitado para uso atrás de proxy reverso.                                                                                                                                                    |
| Prevenção de SQL dinâmico por string     | `backend/src/test/java/org/opencommerce/ArchitectureRulesTest.java`                    | Bloqueia `@Query`, `@NativeQuery`, `Named(Native)Query`, `create...Query(String...)`, `JdbcTemplate`, `NamedParameterJdbcTemplate` e `JdbcClient` no código de produção.                                                                    |
| Dependências Maven fixadas               | `backend/pom.xml`                                                                      | `maven-enforcer-plugin` proíbe `SNAPSHOT` e versões dinâmicas.                                                                                                                                                                              |
| GitHub Actions fixadas por SHA           | `.github/workflows/ci.yml` (job `compile`)                                             | O CI falha se qualquer `uses:` não estiver fixado por SHA completo de 40 caracteres hexadecimais.                                                                                                                                           |
| Permissões mínimas no CI                 | `.github/workflows/ci.yml`                                                             | `permissions: contents: read`.                                                                                                                                                                                                              |
| Atualização automática de dependências   | `.github/dependabot.yml`                                                               | Configurado no repositório para acompanhar atualizações.                                                                                                                                                                                    |
| Segredos cifrados no banco               | `backend/src/main/java/org/opencommerce/shared/crypto/AesGcmSecretCipher.java`         | `SecretCipher` cifra com AES-256-GCM (IV aleatório por valor; adulteração é detectada na leitura). A chave vem de `OPENCOMMERCE_ENCRYPTION_KEY` (32 bytes em Base64): fora do `dev` não há padrão, e a aplicação não sobe sem chave válida. |
| Erros sem detalhes internos              | `backend/src/main/java/org/opencommerce/shared/web/GlobalExceptionHandler.java`        | Respostas de erro em `ProblemDetail` (RFC 9457); um erro inesperado volta 500 com mensagem genérica, e o detalhe fica só no log.                                                                                                            |

---

## 2. Tratamento de segredos (decisão)

- **Gerenciador de segredos em desenvolvimento:** **Infisical** (decisão do mantenedor no documento de design, §3, §10 e §16). Ainda não há arquivo de configuração do Infisical no repositório; o uso previsto é injetar credenciais de sandbox/ambiente via `infisical run -- ...`.
- **Proibido versionar segredos:** senhas, tokens de API, chaves de assinatura e certificado A1 nunca entram no repositório nem em `.env.example` (que mantém apenas nomes e padrões locais de desenvolvimento).
- **Segredos persistidos no banco:** tokens de integração (como OAuth/refresh tokens) e o segredo do 2FA são gravados cifrados com `SecretCipher` (seção 1); as tabelas que guardam esses segredos entram nas próximas fases. O certificado A1 deve ser montado via gerenciador de segredos/ambiente, sem ficar em texto puro no banco.

---

## 3. Controles planejados (ainda NÃO implementados)

Nenhum dos itens abaixo existe em `backend/pom.xml` ou no código atual da branch `develop`; eles entram nas próximas fases conforme o [roadmap](plans/2026-12-18-roadmap.md) e o [design §10](design/2026-12-18-open-commerce-design.md):

- **Autenticação e sessão:** sessões no servidor (cookie `HttpOnly`, `Secure`, `SameSite=Lax`, proteção CSRF e cookies separados para admin e cliente), sem JWT.
- **Admin:** login com senha, 2FA (TOTP) obrigatório, bloqueio progressivo por tentativas, papéis (`dono`, `administrador`, `operador`) e auditoria das ações.
- **Cliente:** checkout e acesso a pedidos sem senha (código de 6 dígitos enviado por e-mail, expiração curta, limite de tentativas e de envios), além de checagem de propriedade em todo recurso.
- **Integridade de preços e estoque:** preço, desconto, frete e total recalculados no servidor; baixa/reserva de estoque atômica sob concorrência (como a ideia já provada em `backend/src/test/java/org/opencommerce/shared/persistence/QuerydslCompatibilityIT.java`); idempotência na criação de pedidos.
- **Webhooks:** validação de assinatura, confirmação consultando a API do provedor e idempotência por evento; rotas de webhook fora do desafio anti-bot.
- **Entrada, texto rico e uploads:** Bean Validation em todos os DTOs, sanitização de HTML contra XSS armazenado e validação + re-encode de imagens (removendo EXIF).
- **Infraestrutura de produção (fase F9):** VPS aceitando tráfego apenas da Cloudflare nas portas 80/443 com SSL _Full (strict)_, IP real via `CF-Connecting-IP` no Nginx, `limit_req` em rotas sensíveis, cabeçalhos HSTS/CSP/`X-Content-Type-Options`/`Referrer-Policy`, backups diários em bucket privado e auditoria de segurança pré go-live.
- **LGPD:** exportação e anonimização de dados pessoais mantendo registros históricos e fiscais.
