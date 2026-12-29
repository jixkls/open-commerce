# open-commerce: modelagem e base de dados (Marco 1)

> 🌐 **Português (fonte)** · [English](../../en/design/2026-12-21-database-model.md)

- **Data:** 2026-12-21
- **Card:** `AUR-82` (F0-12 Modelagem e base de dados)
- **Status:** em revisão
- **Referências:** [Documento de design](2026-12-18-open-commerce-design.md) (§7, §7.2.1, §7.5, §10, §15 e §16) e [Roadmap](../plans/2026-12-18-roadmap.md)

> **Escopo:** este documento descreve o modelo de dados do Marco 1 e a base compartilhada já implementada em `backend/` (`BaseEntity`, Envers, `event_publication`, trigger append-only, `SecretCipher`, `ProblemDetail` e testes de integração). As tabelas específicas de cada domínio continuam sendo criadas nos cards de cada funcionalidade. A versão interativa em HTML está anexada diretamente no card `AUR-82` no Linear.

---

## 1. Base comum e fronteiras de módulo

### Herança padrão (`BaseEntity`)
Toda tabela de domínio herda:
- `id uuid PRIMARY KEY` — `UUIDv7` (não sequencial em URLs públicas e ordenável no índice B-Tree)
- `created_at timestamptz NOT NULL` — UTC
- `updated_at timestamptz NOT NULL` — UTC
- `version bigint NOT NULL` — lock otimista (`@Version`) evitando sobrescritas silenciosas

### Regra de fronteira PostgreSQL × Spring Modulith
- **No PostgreSQL:** todas as relações usam `FOREIGN KEY ... ON DELETE RESTRICT` (inclusive entre tabelas de módulos diferentes), garantindo integridade referencial no banco. `CASCADE` e `SET NULL` são proibidos e verificados por `ForeignKeyPolicyIT`.
- **No Java (JPA):** associações `@ManyToOne` só existem **dentro do mesmo módulo**. Para apontar para outro módulo, a entidade armazena apenas o `UUID` e consulta via `<modulo>.api`, respeitando o `ModularityTest`.

### Políticas obrigatórias no banco
| Política | Regra | Garantia |
|---|---|---|
| **Chaves públicas** | `UUIDv7` em todas as entidades | `BaseEntity` + `BaseEntityIT` |
| **Concorrência** | `@Version` em cadastros; update condicional atômico via QueryDSL no estoque | `BaseEntityIT` + `QuerydslCompatibilityIT` |
| **Foreign Keys** | Sempre `ON DELETE RESTRICT` (zero `CASCADE` / `SET NULL`) | `ForeignKeyPolicyIT` |
| **Cadastros versionados** | Soft delete + **Hibernate Envers** (`<tabela>_aud` na mesma migração) | `V2__audit_revision.sql` + `BaseEntityIT` |
| **Histórico operacional** | Tabelas **append-only** protegidas por dois triggers chamando `forbid_update_delete()`: `BEFORE UPDATE OR DELETE ... FOR EACH ROW` e `BEFORE TRUNCATE ... FOR EACH STATEMENT` | `V4__append_only_guard.sql` + `AppendOnlyGuardIT` |
| **Eventos assíncronos** | `event_publication` (Modulith v2) com monitor de staleness nativo + reenvio agendado apenas de `FAILED` (`EventResubmissionJob`) | `V3__event_publication.sql` + `EventPublicationIT` |
| **Segredos no banco** | Tokens OAuth e TOTP cifrados em AES-256-GCM | `AesGcmSecretCipher` + `AesGcmSecretCipherTest` |
| **Schema e queries** | Flyway + `ddl-auto=validate`; zero SQL nativo ou JPQL em string | `SchemaValidationIT` + `ArchitectureRulesTest` |

---

## 2. Diagrama ER (visão geral do Marco 1)

```mermaid
erDiagram
    category ||--o{ category : "parent_id"
    category ||--o{ product : "main_category_id"
    product ||--o{ product_category : "extras"
    category ||--o{ product_category : "extras"
    product ||--o{ product_image : "imagens"
    product ||--|{ product_variant : "variacoes (SKU)"
    product_variant ||--|| stock : "variant_id"
    stock ||--o{ stock_movement : "append-only"

    customer ||--o{ address : "enderecos"
    customer ||--o{ customer_login_code : "OTP 6 digitos"
    customer ||--o{ cart : "carrinho opcional"
    cart ||--o{ cart_item : "itens"
    product_variant ||--o{ cart_item : "variant_id"

    customer ||--o{ orders : "pedidos"
    coupon ||--o{ orders : "cupom opcional"
    orders ||--|{ order_item : "itens congelados"
    product_variant ||--o{ order_item : "variant_id"
    orders ||--|{ order_status_history : "append-only"

    orders ||--o{ payment : "pagamentos"
    payment ||--|{ payment_status_history : "append-only"
    orders ||--o{ shipment : "envios"
    shipment ||--|{ shipment_event : "append-only"

    admin_user ||--o{ admin_user_module : "modulos"
    admin_user ||--o{ audit_log : "append-only"
    admin_user ||--o{ stock_movement : "manual"
    admin_user ||--o{ payment_status_history : "manual"
```

---

## 3. Ciclo de vida do pedido

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT : Pedido criado
    PENDING_PAYMENT --> PAID : Pagamento aprovado
    PENDING_PAYMENT --> CANCELED : Expirou ou recusado
    PAID --> INVOICED : NF-e autorizada (Marco 2)
    PAID --> READY_TO_SHIP : Fluxo direto no MVP
    INVOICED --> READY_TO_SHIP : Etiqueta pronta
    PAID --> REFUNDED : Estorno ou chargeback
    note right of PAID
        Sem transição direta PAID → CANCELED.
        Cancelar pedido pago exige estorno
        (PAID → REFUNDED, spec §16 decisão 23).
    end note
    READY_TO_SHIP --> SHIPPED : Postado com rastreio
    SHIPPED --> DELIVERED : Entregue
    CANCELED --> [*]
    REFUNDED --> [*]
    DELIVERED --> [*]
```

> **Regra de cancelamento de pedido pago:** não existe transição direta `PAID → CANCELED`. Todo cancelamento de pedido já pago ocorre exclusivamente via estorno (`PAID → REFUNDED`, spec §16 decisão 23).

---

## 4. Catálogo completo de tabelas (34 entidades)

### Catálogo e Estoque (`catalog`)

#### `category` (`catalog`) — Envers `_aud`, soft delete

- **Para que serve:** Organiza o menu da loja em árvore de quantos níveis precisar (ex.: Roupas > Camisetas > Manga Longa).
- **Por que existe:** Permite navegar e filtrar produtos por categoria/subcategoria sem SQL recursivo e sem perder SEO ao inativar.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único (UUIDv7) da categoria. |
| `parent_id` | `uuid` | `FK` | ID da categoria pai. Fica NULL quando é uma categoria raiz (topo do menu). |
| `slug` | `varchar` | `UK` | Texto amigável usado na URL da loja (ex.: camisetas-manga-longa). |
| `name` | `varchar` | — | Nome visível da categoria no menu e nas páginas. |
| `display_order` | `int` | — | Número que define a ordem entre categorias irmãs no menu (0, 1, 2...). |
| `seo_title` | `varchar` | — | Título customizado para o Google (<title>); se vazio, usa o nome. |
| `seo_description` | `varchar` | — | Descrição curta exibida nos resultados de busca do Google. |
| `active` | `boolean` | — | Liga/desliga a categoria (soft delete). Bloqueia desativar se tiver produto ativo. |

- **Restrições no banco:** `UNIQUE(slug)` · `CHECK(parent_id <> id)` · `CHECK(display_order >= 0)` · `FK parent_id -> category(id) ON DELETE RESTRICT`
- **Regras na aplicação:** Inativação bloqueada se houver `product` com `status = ACTIVE` vinculado a ela.

#### `product` (`catalog`) — Envers `_aud`, soft delete

- **Para que serve:** Cadastro principal de cada produto exibido na loja (nome, descrição, categoria principal, SEO e dados fiscais).
- **Por que existe:** Separa o que é comum ao produto inteiro (descrição, fotos, categoria) do que muda por tamanho/cor (que fica em product_variant).

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único (UUIDv7) do produto. |
| `main_category_id` | `uuid` | `FK` | Categoria principal obrigatória (folha da árvore). Impede produto sem categoria no banco. |
| `slug` | `varchar` | `UK` | URL única do produto na vitrine (ex.: camiseta-basica-algodao). |
| `name` | `varchar` | — | Nome do produto exibido na vitrine e no admin. |
| `description_html` | `text` | — | Descrição rica do produto, já limpa/sanitizada contra XSS antes de salvar. |
| `status` | `varchar` | — | Estado de publicação do produto na loja. |
| `seo_title` | `varchar` | — | Título customizado para buscadores (Google / Open Graph). |
| `seo_description` | `varchar` | — | Resumo curto do produto para resultados de busca. |
| `ncm` | `varchar` | — | Código fiscal NCM do produto (opcional no MVP; usado na NF-e do Marco 2). |
| `origin_code` | `varchar` | — | Origem da mercadoria (0 = nacional, etc.) para emissão fiscal futura. |
| `default_cfop` | `varchar` | — | CFOP padrão informado pelo contador (opcional no MVP). |
| `cst_csosn` | `varchar` | — | Código tributário CST/CSOSN para NF-e (opcional no MVP). |
| `c_class_trib` | `varchar` | — | Classificação tributária da reforma IBS/CBS (opcional no MVP). |

- **Restrições no banco:** `main_category_id NOT NULL` · `FK main_category_id -> category(id) ON DELETE RESTRICT` · `UNIQUE(slug)`
- **Regras na aplicação:** Ativar (`DRAFT → ACTIVE`) exige pelo menos 1 variação ativa com preço, pelo menos 1 imagem, peso e dimensões preenchidos.
- **Enums:** `status`:
  - `DRAFT` — rascunho interno, invisível na vitrine
  - `ACTIVE` — publicado e disponível na vitrine
  - `ARCHIVED` — inativado (soft delete), oculto da vitrine mas preservado no admin e pedidos antigos

#### `product_category` (`catalog`)

- **Para que serve:** Tabela de ligação para colocar um mesmo produto em categorias extras além da principal (ex.: Promoções, Mais Vendidos).
- **Por que existe:** Não serve para hierarquia (isso é o parent_id de category); existe só para categorias extras opcionais. Se o MVP usar 1 categoria por produto, pode ser removida.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `product_id` | `uuid` | `PK,FK` | ID do produto. |
| `category_id` | `uuid` | `PK,FK` | ID da categoria extra onde esse produto também aparece. |

- **Restrições no banco:** `PK composta (product_id, category_id)` · `FK product_id -> product(id) ON DELETE RESTRICT` · `FK category_id -> category(id) ON DELETE RESTRICT`

#### `product_image` (`catalog`)

- **Para que serve:** Lista ordenada das fotos de cada produto.
- **Por que existe:** Permite várias fotos por produto, reordenar qual é a capa e gerar os tamanhos thumb/card/zoom a partir de uma única chave.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único da imagem. |
| `product_id` | `uuid` | `FK` | Produto ao qual esta foto pertence. |
| `storage_key` | `varchar` | — | Caminho base no disco/R2 (ex.: products/<id>/<imgId>); os sufixos _thumb, _card e _zoom derivam dele. |
| `display_order` | `int` | — | Ordem de exibição na galeria (0 = imagem principal/capa). |
| `alt_text` | `varchar` | — | Texto alternativo para acessibilidade e SEO do Google Imagens. |

- **Restrições no banco:** `FK product_id -> product(id) ON DELETE RESTRICT` · `CHECK(display_order >= 0)`

#### `product_variant` (`catalog`) — Envers `_aud`, soft delete

- **Para que serve:** Cada versão realmente comprável de um produto (ex.: Camiseta Preta M, Camiseta Preta G), com seu SKU, preço e medidas.
- **Por que existe:** Quem tem preço, SKU, peso e dimensões para frete é a variação, não o produto genérico. Mesmo produto simples tem 1 variação padrão.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único da variação. |
| `product_id` | `uuid` | `FK` | Produto pai ao qual esta variação pertence. |
| `sku` | `varchar` | `UK` | Código único do item (ex.: CAM-PRT-M). Faz a ponte com estoque e marketplaces. |
| `gtin` | `varchar` | — | Código de barras EAN/GTIN opcional (exigido em vários anúncios do ML e NF-e). |
| `option_values` | `jsonb` | — | Combinação de opções da variação (ex.: {"Cor": "Preta", "Tamanho": "M"}). |
| `price` | `numeric(12,2)` | — | Preço atual de venda em reais (BRL). Nunca negativo. |
| `compare_at_price` | `numeric(12,2)` | — | Preço "de" opcional para mostrar desconto riscado na vitrine. |
| `weight_grams` | `int` | — | Peso em gramas usado na cotação de frete do Melhor Envio. |
| `height_cm` | `int` | — | Altura da embalagem em centímetros para cálculo de frete. |
| `width_cm` | `int` | — | Largura da embalagem em centímetros para cálculo de frete. |
| `length_cm` | `int` | — | Comprimento da embalagem em centímetros para cálculo de frete. |
| `active` | `boolean` | — | Ativa ou inativa esta variação específica sem apagar pedidos antigos (soft delete). |

- **Restrições no banco:** `UNIQUE(sku)` · `CHECK(price >= 0)` · `FK product_id -> product(id) ON DELETE RESTRICT`

#### `stock` (`catalog`)

- **Para que serve:** Saldo atual de estoque por variação (`variant_id`), separando quantidade física, unidades reservadas por pedidos aguardando pagamento e limiar opcional de aviso de estoque baixo.
- **Por que existe:** Garante integridade no banco (`CHECK >= 0`, spec §7.2.1), serializa reservas simultâneas com update condicional atômico via QueryDSL e avisa o lojista quando o saldo está baixo para reposição (sem margem de segurança bloqueando vendas).

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único (UUIDv7) do registro de estoque. |
| `variant_id` | `uuid` | `UK,FK` | Variação (SKU) dona deste saldo (relação 1:1). |
| `stock_quantity` | `int` | — | Quantidade física total disponível no estoque (`NOT NULL`). |
| `reserved_quantity` | `int` | — | Unidades temporariamente reservadas por pedidos aguardando pagamento (`NOT NULL`). |
| `low_stock_threshold` | `int` | — | Limite opcional (nullable): quando `(stock_quantity - reserved_quantity) <= low_stock_threshold`, avisa o lojista para repor. |

- **Restrições no banco:** `UNIQUE(variant_id)` · `FK variant_id -> product_variant(id) ON DELETE RESTRICT` · `CHECK(stock_quantity >= 0)` (spec §7.2.1) · `CHECK(reserved_quantity >= 0)` · `CHECK(reserved_quantity <= stock_quantity)` · `CHECK(low_stock_threshold IS NULL OR low_stock_threshold >= 0)`
- **Regras na aplicação:** Update condicional atômico via QueryDSL (`SET reserved_quantity = reserved_quantity + :q WHERE (stock_quantity - reserved_quantity) >= :q`) + lock otimista (`@Version`); `stock_quantity` sempre coincide com a soma do `quantity_delta` dos movimentos físicos (`SALE`, `RETURN`, `LOSS`, `ADJUSTMENT`, `EXTERNAL_SALE`) e `reserved_quantity` com a soma dos movimentos de reserva (`RESERVE`, `RELEASE`); dispara alerta de estoque baixo ao lojista quando o saldo disponível atinge `low_stock_threshold`.

#### `stock_movement` (`catalog`) — append-only

- **Para que serve:** Histórico imutável de todas as entradas, saídas, reservas, liberações e ajustes manuais de estoque (exigência do F2-7).
- **Por que existe:** Permite auditar como o saldo atual foi formado, garantindo autor e motivo em ajustes manuais e perdas, sem possibilidade de alteração ou exclusão.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único (UUIDv7) do movimento. |
| `stock_id` | `uuid` | `FK` | Registro de estoque afetado. |
| `type` | `varchar` | — | Tipo do movimento (`NOT NULL`). |
| `quantity_delta` | `int` | — | Variação aplicada ao saldo que o tipo altera: `stock_quantity` nos movimentos físicos (positiva na entrada, negativa na saída); `reserved_quantity` em `RESERVE` (positiva) e `RELEASE` (negativa) (`NOT NULL`). |
| `balance_after` | `int` | — | Saldo físico (`stock_quantity`) após este movimento; em `RESERVE` e `RELEASE` repete o físico, que não muda (`NOT NULL`). |
| `reference_type` | `varchar` | — | Tipo do registro de origem opcional (ex.: ORDER, RETURN, MANUAL). |
| `reference_id` | `uuid` | — | ID do registro de origem opcional (ex.: `order.id`). |
| `admin_user_id` | `uuid` | `FK` | Usuário admin responsável pelo ajuste/perda manual (nullable para movimentos automáticos). |
| `actor` | `varchar` | — | Quem gerou o movimento (e-mail do admin, `system` ou nome do canal; `NOT NULL`). |
| `reason` | `varchar` | — | Motivo do movimento (obrigatório para `ADJUSTMENT` e `LOSS`). |
| `occurred_at` | `timestamptz` | — | Data/hora exata (UTC) em que o movimento ocorreu (`NOT NULL`). |

- **Restrições no banco:** `FK stock_id -> stock(id) ON DELETE RESTRICT` · `FK admin_user_id -> admin_user(id) ON DELETE RESTRICT` · `CHECK(quantity_delta <> 0)` · `CHECK(balance_after >= 0)` · `CHECK(type NOT IN ('ADJUSTMENT', 'LOSS') OR (reason IS NOT NULL AND length(trim(reason)) > 0))` · Triggers `forbid_update_delete()` (`BEFORE UPDATE OR DELETE ... FOR EACH ROW` e `BEFORE TRUNCATE ... FOR EACH STATEMENT`)
- **Regras na aplicação:** Ajuste manual (`ADJUSTMENT`) exige `admin_user_id` preenchido e motivo legível; `stock` e `stock_movement` são gravados na mesma transação.
- **Enums:** `type`:
  - `SALE` — baixa definitiva do físico na confirmação de pagamento de pedido da loja (a reserva do pedido é liberada no mesmo momento com um `RELEASE`)
  - `RESERVE` — retenção temporária na criação do pedido aguardando pagamento
  - `RELEASE` — liberação da reserva quando o pedido expira, é cancelado antes do pagamento ou é pago (junto com o `SALE`)
  - `RETURN` — retorno ao estoque de item devolvido em boas condições (Marco 2)
  - `LOSS` — perda/avaria/quebra de inventário (exige motivo)
  - `ADJUSTMENT` — ajuste manual feito no admin (exige `admin_user_id`, `actor` e `reason`)
  - `EXTERNAL_SALE` — baixa por venda em canal externo / Mercado Livre (Marco 2)

### Marketing e Conteúdo (`marketing`, `content`)

#### `coupon` (`marketing`) — Envers `_aud`, soft delete

- **Para que serve:** Cadastro de cupons promocionais criados no admin (percentual, valor fixo ou frete grátis) e aplicados no checkout.
- **Por que existe:** Permite campanhas com validade, valor mínimo e trava de usos totais e por CPF/CNPJ sem brecha de reuso com outro e-mail.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do cupom. |
| `code` | `varchar` | `UK` | Código digitado pelo cliente no checkout (ex.: PRIMEIRACOMPRA). |
| `discount_type` | `varchar` | — | Tipo de benefício concedido pelo cupom. |
| `discount_value` | `numeric(12,2)` | — | Valor do desconto (ex.: 10 para 10% ou 25.00 para R$ 25; 0 no frete grátis). |
| `min_order_amount` | `numeric(12,2)` | — | Valor mínimo do carrinho para o cupom ser aceito (opcional). |
| `max_uses_total` | `int` | — | Quantidade máxima total de pedidos que podem usar este cupom na loja. |
| `max_uses_per_customer` | `int` | — | Limite de usos por CPF/CNPJ (validado contando pedidos em orders.customer_document). |
| `current_uses` | `int` | — | Contador atual de usos já consumidos (atualizado de forma segura sob concorrência). |
| `starts_at` | `timestamptz` | — | Data/hora em que o cupom passa a valer. |
| `ends_at` | `timestamptz` | — | Data/hora de expiração do cupom. |
| `active` | `boolean` | — | Permite desligar o cupom a qualquer momento sem apagá-lo (soft delete). |

- **Restrições no banco:** `UNIQUE(code)` · `CHECK(discount_value >= 0)` · `CHECK(current_uses >= 0)`
- **Regras na aplicação:** Incremento atômico de `current_uses` validando `max_uses_total`, vigência `starts_at..ends_at`, `min_order_amount` e limite por CPF/CNPJ (`orders.customer_document`).
- **Enums:** `discount_type`:
  - `PERCENTAGE` — desconto percentual sobre o subtotal
  - `FIXED` — desconto de valor fixo em reais (BRL)
  - `FREE_SHIPPING` — zera o custo do frete (`discount_value = 0`)

#### `banner` (`marketing`) — Envers `_aud`, soft delete

- **Para que serve:** Banners promocionais exibidos na home e posições da loja, com agendamento de entrada e saída.
- **Por que existe:** O lojista troca banners de campanha toda semana sem precisar pedir deploy de front para um desenvolvedor (AUR-54).

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do banner. |
| `title` | `varchar` | — | Nome interno/título do banner para identificação no admin e texto alt. |
| `position` | `varchar` | — | Posição fixa onde o banner aparece no storefront. |
| `storage_key` | `varchar` | — | Caminho relativo da imagem no disco/R2 (ex.: banners/<id>/hero.webp); sem domínio fixo. |
| `target_url` | `varchar` | — | Link para onde o cliente vai ao clicar no banner (opcional). |
| `starts_at` | `timestamptz` | — | Quando o banner começa a aparecer automaticamente na loja. |
| `ends_at` | `timestamptz` | — | Quando o banner sai do ar automaticamente. |
| `active` | `boolean` | — | Permite tirar o banner do ar sem apagá-lo do admin (soft delete). |

- **Restrições no banco:** `position NOT NULL` · `storage_key NOT NULL` · `CHECK(ends_at IS NULL OR starts_at IS NULL OR ends_at > starts_at)`
- **Regras na aplicação:** API pública entrega apenas banners com `active = true` e dentro da janela `starts_at..ends_at`.
- **Enums:** `position`:
  - `HOME_HERO` — destaque principal no topo da página inicial
  - `HOME_SECONDARY` — banner secundário intermediário na página inicial
  - `CATEGORY_TOP` — faixa promocional no topo das páginas de categoria

#### `blog_post` (`content`) — Envers `_aud`, soft delete

- **Para que serve:** Artigos do blog da loja para atrair tráfego orgânico pelo Google (SEO) com publicação agendável.
- **Por que existe:** Alimenta páginas públicas do blog e entra automaticamente no sitemap.xml quando publicado (AUR-58).

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do post. |
| `slug` | `varchar` | `UK` | URL única do artigo (ex.: como-cuidar-de-algodao). |
| `title` | `varchar` | — | Título do artigo exibido na página e na listagem. |
| `content_html` | `text` | — | Corpo do artigo em HTML já sanitizado no backend contra scripts maliciosos. |
| `cover_storage_key` | `varchar` | — | Caminho relativo da imagem de capa no disco/R2. |
| `seo_title` | `varchar` | — | Título otimizado para resultados do Google. |
| `seo_description` | `varchar` | — | Descrição curta para resultados de busca e compartilhamento social. |
| `status` | `varchar` | — | Estado de publicação do artigo. |
| `published_at` | `timestamptz` | — | Data/hora de publicação; posts agendados só ficam visíveis após essa data. |

- **Restrições no banco:** `UNIQUE(slug)`
- **Regras na aplicação:** Sanitização de `content_html` contra XSS ao salvar; posts com `status = SCHEDULED` só aparecem na vitrine e no `sitemap.xml` após `published_at`.
- **Enums:** `status`:
  - `DRAFT` — rascunho em edição, não visível publicamente
  - `SCHEDULED` — agendado para publicação em `published_at`
  - `PUBLISHED` — publicado e visível no blog e no `sitemap.xml`
  - `ARCHIVED` — arquivado (soft delete), oculto do blog público

#### `redirect_301` (`content`) — soft delete

- **Para que serve:** Mapa de URLs antigas para URLs novas (redirecionamento permanente 301).
- **Por que existe:** Quando uma loja migra de outra plataforma, evita perder o posicionamento no Google redirecionando links antigos (AUR-55).

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único da regra de redirecionamento. |
| `source_path` | `varchar` | `UK` | Caminho antigo que o visitante ou Google acessa (ex.: /produto-antigo). |
| `target_path` | `varchar` | — | Novo caminho interno (sempre começa com / e nunca //, evitando open redirect). |
| `hit_count` | `bigint` | — | Quantas vezes esse redirecionamento já foi acessado. |
| `active` | `boolean` | — | Liga/desliga a regra sem apagá-la do histórico. |

- **Restrições no banco:** `UNIQUE(source_path)` · `CHECK(hit_count >= 0)` · `CHECK(target_path LIKE '/%' AND target_path NOT LIKE '//%')`
- **Regras na aplicação:** Incremento assíncrono de `hit_count` e validação adicional contra loops de redirecionamento.

### Cliente e Carrinho (`customer`, `cart`)

#### `customer` (`customer`) — soft delete

- **Para que serve:** Cadastro do comprador (pessoa física ou empresa) sem senha — login é sempre por código no e-mail.
- **Por que existe:** Centraliza identidade fiscal (CPF/CNPJ), pedidos e consentimento LGPD, permitindo anonimizar dados pessoais sem apagar pedidos.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do cliente. |
| `person_type` | `varchar` | — | Define se é PF (pessoa física) ou PJ (pessoa jurídica). |
| `document` | `varchar(14)` | `UK` | CPF (11 dígitos) ou CNPJ numérico/alfanumérico (14 caracteres). UNIQUE enquanto não anonimizado. |
| `name` | `varchar` | — | Nome completo da pessoa física ou contato principal. |
| `company_name` | `varchar` | — | Razão social quando person_type = PJ. |
| `state_registration` | `varchar` | — | Inscrição Estadual ou "ISENTO" para clientes PJ (usado na NF-e). |
| `email` | `varchar` | `UK` | E-mail para envio do código de login e notificações de pedido. UNIQUE enquanto ativo. |
| `phone` | `varchar` | — | Telefone/WhatsApp de contato para entrega e atendimento. |
| `marketing_opt_in` | `boolean` | — | Registra se o cliente aceitou receber e-mails promocionais (LGPD). |
| `anonymized_at` | `timestamptz` | — | Preenchido quando o cliente pede exclusão LGPD; limpa dados pessoais mantendo o registro/pedidos. |

- **Restrições no banco:** `UNIQUE(document) WHERE anonymized_at IS NULL` · `UNIQUE(email) WHERE anonymized_at IS NULL` · `CHECK(anonymized_at IS NOT NULL OR (document IS NOT NULL AND email IS NOT NULL))`
- **Regras na aplicação:** Fluxo LGPD limpa PII e preenche `anonymized_at` sem apagar o registro nem os pedidos associados; validação algorítmica de CPF/CNPJ antes de persistir.
- **Enums:** `person_type`:
  - `PF` — pessoa física (CPF de 11 dígitos)
  - `PJ` — pessoa jurídica (CNPJ numérico ou alfanumérico de 14 caracteres)

#### `address` (`customer`) — soft delete

- **Para que serve:** Endereços de entrega salvos pelo cliente para reaproveitar em compras futuras.
- **Por que existe:** Guarda o CEP usado na cotação do Melhor Envio e agiliza próximos checkouts sem alterar endereços congelados em pedidos antigos.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do endereço. |
| `customer_id` | `uuid` | `FK` | Cliente dono deste endereço. |
| `zip_code` | `varchar` | — | CEP validado (8 dígitos), usado para cotar o frete no checkout. |
| `street` | `varchar` | — | Rua / Avenida / Logradouro. |
| `number` | `varchar` | — | Número do imóvel (ou "S/N"). |
| `complement` | `varchar` | — | Apartamento, bloco, ponto de referência (opcional). |
| `neighborhood` | `varchar` | — | Bairro. |
| `city` | `varchar` | — | Cidade. |
| `state` | `char(2)` | — | Sigla do estado (UF, ex.: SP, RJ). |
| `active` | `boolean` | — | Permite o cliente remover um endereço antigo sem deletar fisicamente. |

- **Restrições no banco:** `FK customer_id -> customer(id) ON DELETE RESTRICT`

#### `cart` (`cart`)

- **Para que serve:** Carrinho de compras guardado no servidor — funciona tanto para visitante anônimo quanto para cliente logado.
- **Por que existe:** Permite adicionar itens sem exigir login (via cookie HttpOnly) e fundir carrinhos automaticamente quando o cliente se identifica.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do carrinho. |
| `customer_id` | `uuid` | `FK` | Cliente dono do carrinho. Fica NULL enquanto o visitante navega sem logar. |
| `anonymous_token` | `varchar` | `UK` | Token aleatório salvo no cookie do navegador para reconhecer o carrinho do visitante anônimo. |
| `expires_at` | `timestamptz` | — | Prazo de expiração para limpeza automática de carrinhos abandonados antigos. |

- **Restrições no banco:** `UNIQUE(anonymous_token)` · `FK customer_id -> customer(id) ON DELETE RESTRICT` (nullable)
- **Regras na aplicação:** Job periódico remove carrinhos expirados; login funde o carrinho anônimo ao carrinho do cliente somando quantidades por SKU.

#### `cart_item` (`cart`)

- **Para que serve:** Cada produto/variação e quantidade que o visitante colocou dentro do carrinho.
- **Por que existe:** Garante por FK que o item existe no catálogo e evita duplicar a mesma variação quando carrinhos são fundidos.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único da linha do carrinho. |
| `cart_id` | `uuid` | `FK` | Carrinho ao qual este item pertence. |
| `variant_id` | `uuid` | `FK` | Variação (SKU) escolhida pelo cliente. |
| `quantity` | `int` | — | Quantidade desejada dessa variação (sempre maior que 0). |

- **Restrições no banco:** `UNIQUE(cart_id, variant_id)` · `CHECK(quantity > 0)` · `FK cart_id -> cart(id) ON DELETE RESTRICT` · `FK variant_id -> product_variant(id) ON DELETE RESTRICT`

#### `customer_login_code` (`customer`)

- **Para que serve:** Armazena o código temporário de 6 dígitos enviado por e-mail para o cliente acessar "Meus pedidos" sem senha.
- **Por que existe:** Elimina vazamento e recuperação de senha, garantindo expiração em 10 min, uso único e bloqueio após 5 erros (AUR-35).

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único da solicitação de código. |
| `customer_id` | `uuid` | `FK` | Cliente que pediu o código de acesso. |
| `code_hash` | `varchar` | — | Hash seguro do código de 6 dígitos (nunca guardado em texto puro). |
| `attempts` | `int` | — | Quantas vezes erraram esse código; invalida ao chegar em 5 tentativas. |
| `expires_at` | `timestamptz` | — | Data/hora limite de validade (10 minutos após geração). |
| `consumed_at` | `timestamptz` | — | Quando o código foi usado com sucesso (impede usar o mesmo código duas vezes). |

- **Restrições no banco:** `FK customer_id -> customer(id) ON DELETE RESTRICT` · `CHECK(attempts >= 0)`
- **Regras na aplicação:** Validade de 10 minutos; uso único (`consumed_at IS NULL`); invalida e bloqueia o código após 5 tentativas incorretas.

### Pedido, Pagamento e Envio (`order`, `payment`, `shipping`)

#### `order_item` (`order`) — imutável

- **Para que serve:** Itens congelados de um pedido fechado (nome, SKU e preço exatamente como estavam na hora da compra).
- **Por que existe:** Se amanhã o lojista mudar o nome ou dobrar o preço do produto, o pedido antigo continua fiel ao que o cliente pagou.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do item no pedido. |
| `order_id` | `uuid` | `FK` | Pedido ao qual este item pertence. |
| `variant_id` | `uuid` | `FK` | Referência original à variação comprada (FK RESTRICT impede apagar variação já vendida). |
| `product_name_snapshot` | `varchar` | — | Cópia congelada do nome do produto no momento da compra. |
| `sku_snapshot` | `varchar` | — | Cópia congelada do SKU no momento da compra. |
| `unit_price` | `numeric(12,2)` | — | Preço unitário calculado pelo servidor na hora do fechamento. |
| `quantity` | `int` | — | Quantidade comprada dessa variação. |
| `line_total` | `numeric(12,2)` | — | Total da linha (unit_price × quantity). |

- **Restrições no banco:** `CHECK(unit_price >= 0)` · `CHECK(quantity > 0)` · `CHECK(line_total >= 0)` · `FK order_id -> orders(id) ON DELETE RESTRICT` · `FK variant_id -> product_variant(id) ON DELETE RESTRICT`

#### `order_status_history` (`order`) — append-only

- **Para que serve:** Linha do tempo imutável de toda mudança de status do pedido (criado → pago → enviado → entregue).
- **Por que existe:** Nunca sobrescreve o passado: permite auditar exatamente quem mudou cada status, quando e por qual motivo (trigger append-only).

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do evento na linha do tempo. |
| `order_id` | `uuid` | `FK` | Pedido que sofreu a transição. |
| `previous_status` | `varchar` | — | Status em que o pedido estava antes (NULL na criação). |
| `new_status` | `varchar` | — | Novo status assumido pelo pedido. |
| `actor` | `varchar` | — | Quem disparou a mudança (cliente, e-mail do admin, Mercado Pago ou sistema). |
| `reason` | `varchar` | — | Motivo legível (ex.: "Expirou sem pagamento", "Cancelado pelo admin"). |
| `occurred_at` | `timestamptz` | — | Data/hora exata (UTC) em que a transição ocorreu. |

- **Restrições no banco:** `FK order_id -> orders(id) ON DELETE RESTRICT` · Triggers `forbid_update_delete()` (`BEFORE UPDATE OR DELETE ... FOR EACH ROW` e `BEFORE TRUNCATE ... FOR EACH STATEMENT`)

#### `orders` (`order`) — imutável

- **Para que serve:** Registro central da compra. Guarda totais recalculados no servidor, snapshots do cliente/endereço e trava contra pedido duplicado.
- **Por que existe:** Nunca é apagado e nunca confia em preço vindo do front. Colunas customer_document e customer_email indexadas aceleram buscas e validam limite de cupom sem tabela extra.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único (UUIDv7) do pedido. |
| `order_number` | `varchar` | `UK` | Número amigável mostrado ao cliente e no admin (ex.: OC-2026-0001). |
| `customer_id` | `uuid` | `FK` | Referência ao cadastro do cliente que fez o pedido. |
| `coupon_id` | `uuid` | `FK` | Cupom aplicado neste pedido (NULL se não usou cupom). |
| `customer_document` | `varchar(14)` | `IDX` | CPF/CNPJ congelado na compra e indexado (valida limite de cupom por documento sem JOIN). |
| `customer_email` | `varchar` | `IDX` | E-mail congelado na compra e indexado (acelera busca no admin e acompanhamento). |
| `idempotency_key` | `varchar` | `UK` | Chave enviada pelo checkout; se o cliente clicar 2x no botão comprar, gera só 1 pedido. |
| `tracking_token_hash` | `varchar` | — | Hash do token do link de acompanhamento enviado por e-mail (para ver o pedido sem logar). |
| `status` | `varchar` | — | Status atual na máquina de estados do pedido. |
| `subtotal` | `numeric(12,2)` | — | Soma dos itens antes de descontos e frete. |
| `coupon_discount` | `numeric(12,2)` | — | Desconto aplicado pelo cupom (0 se não houver). |
| `payment_discount` | `numeric(12,2)` | — | Desconto por meio de pagamento, ex.: % no Pix (linha própria no pedido — AUR-64). |
| `shipping_cost` | `numeric(12,2)` | — | Valor do frete escolhido no checkout. |
| `total` | `numeric(12,2)` | — | Valor final cobrado do cliente (subtotal - descontos + frete). |
| `customer_snapshot` | `jsonb` | — | Foto completa dos dados do cliente na compra (nome, razão social, IE, telefone). |
| `shipping_address_snapshot` | `jsonb` | — | Foto congelada do endereço de entrega completo na hora da compra. |
| `expires_at` | `timestamptz` | — | Prazo máximo aguardando pagamento (sempre maior que `payment.expires_at`). |

- **Restrições no banco:** `UNIQUE(order_number)` · `UNIQUE(idempotency_key)` · `INDEX(coupon_id, customer_document)` · `INDEX(customer_email)` · `CHECK(subtotal >= 0)` · `CHECK(coupon_discount >= 0)` · `CHECK(payment_discount >= 0)` · `CHECK(shipping_cost >= 0)` · `CHECK(total >= 0)` · `FK customer_id -> customer(id) ON DELETE RESTRICT` · `FK coupon_id -> coupon(id) ON DELETE RESTRICT`
- **Regras na aplicação:** `orders.expires_at > payment.expires_at` **não** pode ser um `CHECK` no PostgreSQL porque compara colunas de duas tabelas diferentes; essa invariante é garantida na camada de aplicação (serviço de criação de pedido/pagamento usando margens de TTL configuráveis). Cancelamento de pedido já pago sempre passa por estorno (`PAID → REFUNDED`), nunca direto para `CANCELED`.
- **Enums:** `status`:
  - `PENDING_PAYMENT` — pedido criado com estoque reservado, aguardando confirmação de pagamento
  - `PAID` — pagamento aprovado pelo provedor
  - `INVOICED` — NF-e autorizada pela Sefaz (Marco 2; no MVP o fluxo segue direto para `READY_TO_SHIP`)
  - `READY_TO_SHIP` — pedido separado/etiquetado, pronto para postagem na transportadora
  - `SHIPPED` — postado na transportadora com código de rastreio
  - `DELIVERED` — entrega confirmada ao destinatário (estado terminal)
  - `CANCELED` — cancelado antes do pagamento por expiração ou recusa (estado terminal)
  - `REFUNDED` — pedido pago que foi cancelado via estorno ou chargeback (estado terminal)

#### `payment` (`payment`) — imutável

- **Para que serve:** Cada tentativa/transação de pagamento do pedido no Mercado Pago (Pix ou Cartão).
- **Por que existe:** Permite tentar pagar novamente se o 1º cartão recusar, exibir parcelas sem consultar o MP toda hora e registrar estornos parciais.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do pagamento no nosso banco. |
| `order_id` | `uuid` | `FK` | Pedido que este pagamento está quitando. |
| `provider` | `varchar` | — | Gateway utilizado (`MERCADO_PAGO` ou `FAKE` em dev/CI). |
| `provider_payment_id` | `varchar` | `UK` | ID da transação gerado pelo Mercado Pago (usado para consultar status e conciliar). |
| `method` | `varchar` | — | Meio de pagamento escolhido. |
| `installments` | `smallint` | — | Número de parcelas no cartão (1 para Pix/à vista). Só para exibição; quem cobra é o MP. |
| `status` | `varchar` | — | Status atual da transação no provedor. |
| `amount` | `numeric(12,2)` | — | Valor total enviado ao gateway (recalculado no servidor). |
| `refunded_amount` | `numeric(12,2)` | — | Quanto já foi estornado (suporta estorno parcial ou total sem perder histórico). |
| `expires_at` | `timestamptz` | — | Quando o QR Code do Pix expira (sempre antes de `orders.expires_at`). |

- **Restrições no banco:** `UNIQUE(provider_payment_id)` · `CHECK(amount >= 0)` · `CHECK(refunded_amount >= 0 AND refunded_amount <= amount)` · `CHECK(installments >= 1)` · `FK order_id -> orders(id) ON DELETE RESTRICT`
- **Regras na aplicação:** `payment.expires_at < orders.expires_at` é garantido na criação do pagamento (TTL do Pix menor que o TTL de reserva do pedido).
- **Enums:**
  - `method`: `PIX` (pagamento instantâneo via QR Code), `CREDIT_CARD` (cartão de crédito parcelado ou à vista)
  - `status`: `PENDING` (aguardando pagamento), `APPROVED` (aprovado), `REJECTED` (recusado), `CANCELED` (cancelado/expirado antes de aprovar), `REFUNDED` (estornado), `CHARGEBACK` (contestação no cartão)

#### `payment_status_history` (`payment`) — append-only

- **Para que serve:** Registro cronológico de cada mudança de status de um pagamento (append-only).
- **Por que existe:** Mostra exatamente se o pagamento mudou por webhook, consulta periódica ou ação manual (e qual admin executou), sem apagar estados anteriores.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único da entrada de histórico. |
| `payment_id` | `uuid` | `FK` | Pagamento que mudou de status. |
| `previous_status` | `varchar` | — | Status anterior (NULL na criação). |
| `new_status` | `varchar` | — | Novo status registrado. |
| `source` | `varchar` | — | Origem da atualização. |
| `admin_user_id` | `uuid` | `FK` | Admin responsável quando `source = ADMIN` (nullable para `WEBHOOK` e `POLLING`). |
| `occurred_at` | `timestamptz` | — | Data/hora exata (UTC) da atualização. |

- **Restrições no banco:** `FK payment_id -> payment(id) ON DELETE RESTRICT` · `FK admin_user_id -> admin_user(id) ON DELETE RESTRICT` · `CHECK(source <> 'ADMIN' OR admin_user_id IS NOT NULL)` · Triggers `forbid_update_delete()` (`BEFORE UPDATE OR DELETE ... FOR EACH ROW` e `BEFORE TRUNCATE ... FOR EACH STATEMENT`)
- **Enums:** `source`:
  - `WEBHOOK` — notificação assíncrona recebida do Mercado Pago
  - `POLLING` — consulta ativa de conciliação à API do Mercado Pago
  - `ADMIN` — alteração/estorno manual disparado por usuário administrativo (`admin_user_id` obrigatório)

#### `payment_method_config` (`payment`) — Envers `_aud`

- **Para que serve:** Configuração de desconto por meio de pagamento (ex.: 5% de desconto no Pix), gerenciada pelo dono/admin.
- **Por que existe:** Critério explícito da AUR-64: desconto por método vem desligado por padrão, é configurável sem deploy e auditado pelo Envers.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único da configuração. |
| `method` | `varchar` | `UK` | Meio de pagamento — uma regra por método. |
| `discount_percent` | `numeric(5,2)` | — | Percentual de desconto aplicado (0.00 a 100.00). |
| `enabled` | `boolean` | — | Liga ou desliga o desconto na loja (padrão false). |

- **Restrições no banco:** `UNIQUE(method)` · `CHECK(discount_percent >= 0 AND discount_percent <= 100)`
- **Enums:** `method`: `PIX`, `CREDIT_CARD`

#### `shipment` (`shipping`) — imutável

- **Para que serve:** Dados da entrega do pedido: CEP destino, transportadora, prazo, valor cotado e código de rastreio.
- **Por que existe:** Mantém o módulo shipping independente do JSONB de orders e já prepara a estrutura para etiqueta automática no Marco 2.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do envio. |
| `order_id` | `uuid` | `FK` | Pedido que está sendo enviado. |
| `destination_zip_code` | `varchar` | — | CEP de destino congelado no envio (desacopla shipping do JSONB de orders). |
| `carrier` | `varchar` | — | Transportadora (ex.: Correios, Jadlog). |
| `service_name` | `varchar` | — | Modalidade escolhida na cotação (ex.: SEDEX, PAC, .Package). |
| `tracking_code` | `varchar` | — | Código de rastreio informado no admin no MVP (ou via API no Marco 2). |
| `status` | `varchar` | — | Etapa atual da preparação e entrega do envio. |
| `quoted_price` | `numeric(12,2)` | — | Preço do frete retornado pela cotação na compra. |
| `estimated_days` | `int` | — | Prazo estimado em dias úteis informado ao cliente no checkout. |

- **Restrições no banco:** `destination_zip_code NOT NULL` · `CHECK(quoted_price >= 0)` · `FK order_id -> orders(id) ON DELETE RESTRICT`
- **Enums:** `status`:
  - `PENDING` — envio criado após aprovação do pagamento, aguardando separação e embalagem (em preparo)
  - `READY_TO_SHIP` — pacote embalado/etiquetado, pronto para despacho ou coleta da transportadora
  - `SHIPPED` — postado na transportadora com código de rastreio informado
  - `DELIVERED` — entrega concluída ao destinatário

#### `shipment_event` (`shipping`) — append-only

- **Para que serve:** Linha do tempo append-only de postagem, movimentação e entrega do pacote.
- **Por que existe:** Permite mostrar o histórico completo do rastreio para o cliente e no admin, sem perder eventos antigos.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do evento de rastreio. |
| `shipment_id` | `uuid` | `FK` | Envio ao qual o evento pertence. |
| `status` | `varchar` | — | Marco de rastreio registrado neste evento. |
| `description` | `varchar` | — | Texto descritivo do andamento (ex.: "Objeto postado nos Correios"). |
| `actor` | `varchar` | — | Quem registrou (e-mail do admin no MVP ou Melhor Envio no Marco 2). |
| `occurred_at` | `timestamptz` | — | Data/hora (UTC) do evento. |

- **Restrições no banco:** `FK shipment_id -> shipment(id) ON DELETE RESTRICT` · Triggers `forbid_update_delete()` (`BEFORE UPDATE OR DELETE ... FOR EACH ROW` e `BEFORE TRUNCATE ... FOR EACH STATEMENT`)
- **Enums:** `status`:
  - `PENDING` — envio criado após aprovação do pagamento, aguardando separação e embalagem (em preparo)
  - `READY_TO_SHIP` — pacote preparado/etiquetado aguardando coleta ou postagem
  - `SHIPPED` — objeto postado na transportadora
  - `IN_TRANSIT` — em transferência entre unidades da transportadora
  - `OUT_FOR_DELIVERY` — saiu para entrega ao destinatário
  - `DELIVERED` — entregue ao destinatário
  - `DELIVERY_FAILED` — tentativa de entrega sem sucesso
  - `RETURNED_TO_SENDER` — pacote devolvido ao remetente pela transportadora

### Infraestrutura Compartilhada (`shared`, `notification`)

#### `audit_revision` (`shared`) — imutável

- **Para que serve:** Cabeçalho das versões gravadas pelo Hibernate Envers. Cada edição em produto/categoria/cupom/banner cria 1 linha aqui.
- **Por que existe:** Alimenta automaticamente o histórico de alterações ("quem mudou o quê e quando") de todos os cadastros auditados (AUR-30).

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `bigint` | `PK` | Número sequencial da revisão (1, 2, 3...) referenciado pelas tabelas *_aud. |
| `revision_timestamp` | `timestamptz` | — | Carimbo de data/hora UTC (`Instant` no `@RevisionTimestamp`, suportado nativamente pelo Hibernate Envers 7.4). |
| `changed_by` | `varchar(100)` | — | Quem fez a alteração (e-mail do admin logado ou "system" em tarefas automáticas). |

- **Restrições no banco:** `GENERATED ALWAYS AS IDENTITY` · `revision_timestamp NOT NULL` · `changed_by NOT NULL`
- **Regras na aplicação:** `changed_by` preenchido por `AuditRevisionListener` via `CurrentActorProvider` injetado por construtor.

#### `event_publication` (`shared`)

- **Para que serve:** Fila assíncrona persistida no Postgres (Spring Modulith). Substitui RabbitMQ/Kafka para e-mails, webhooks e syncs.
- **Por que existe:** Grava o evento na mesma transação do banco: se um listener falhar, o `EventResubmissionJob` reprocessa apenas registros `FAILED` a cada 1 min; publicações travadas em `PUBLISHED`/`PROCESSING`/`RESUBMITTED` (ex.: queda do processo) são marcadas como `FAILED` pelo monitor nativo de `staleness` do Spring Modulith antes do reenvio.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único da publicação do evento. |
| `publication_date` | `timestamptz` | — | Quando o evento foi criado dentro da transação. |
| `listener_id` | `varchar` | — | Qual módulo/método vai consumir esse evento (ex.: OrderEmailListener). |
| `event_type` | `varchar` | — | Nome da classe do evento publicado (ex.: OrderPaidEvent). |
| `serialized_event` | `text` | — | Dados do evento em JSON para o listener processar em segundo plano. |
| `completion_date` | `timestamptz` | — | Quando o listener terminou com sucesso (NULL enquanto pendente ou com erro). |
| `status` | `varchar` | — | Estado atual da publicação no Spring Modulith. |

- **Restrições no banco:** `PRIMARY KEY (id)` · Schema v2 do `spring-modulith-events-jdbc 2.2.0`
- **Regras na aplicação:** `EventResubmissionJob` reenvia apenas eventos `FAILED` a cada 60s; `spring.modulith.events.staleness` (5m / check 1m) detecta registros órfãos em `PUBLISHED`/`PROCESSING`/`RESUBMITTED` e os marca como `FAILED`. Limite: um listener que continue rodando depois de 5 min também é marcado e reenviado, e passa a rodar em paralelo com a execução original; por isso listeners devem terminar bem antes desse prazo e ser idempotentes.
- **Enums:** `status`:
  - `PUBLISHED` — gravado na transação e aguardando início do listener
  - `PROCESSING` — em execução por um listener
  - `COMPLETED` — processado com sucesso (`completion_date` preenchido)
  - `FAILED` — falhou ou expirou no monitor de staleness; elegível ao `EventResubmissionJob`
  - `RESUBMITTED` — reenviado para nova tentativa de execução
  - `ABANDONED` — descartado após atingir a política de abandono

#### `webhook_receipt` (`shared`) — imutável

- **Para que serve:** Lista de deduplicação ("avisos externos que já processei") compartilhada por todas as integrações.
- **Por que existe:** Provedores reenviam o mesmo webhook várias vezes; tentar inserir aqui antes de processar impede baixar estoque 2x ou duplicar ações.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `provider` | `varchar` | `PK` | Quem enviou o aviso. |
| `dedup_key` | `varchar` | `PK` | Chave única do evento montada pelo controller daquela integração (evita colisão). |
| `received_at` | `timestamptz` | — | Quando o webhook foi recebido e aceito pela primeira vez. |

- **Restrições no banco:** `PK composta (provider, dedup_key)` · `received_at NOT NULL`
- **Regras na aplicação:** Em conflito na PK (evento já recebido), o controller responde `200 OK` e ignora sem reprocessar.
- **Enums:** `provider`:
  - `MERCADO_PAGO` — webhooks de pagamento, estorno e chargeback
  - `RESEND` — webhooks de entrega, bounce e spam de e-mail
  - `MELHOR_ENVIO` — webhooks de rastreio e etiqueta (Marco 2)
  - `MERCADO_LIVRE` — webhooks de pedidos, anúncios e perguntas (Marco 2)

#### `integration_credential` (`shared`)

- **Para que serve:** Guarda os tokens OAuth das contas externas conectadas à loja (Melhor Envio e Mercado Livre), sempre cifrados.
- **Por que existe:** Exigência de segurança (AUR-53 / spec §10): tokens renováveis não podem ficar em texto puro no banco nem em arquivo fixo.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único da credencial. |
| `provider` | `varchar` | `UK` | Serviço integrado. |
| `access_token_enc` | `text` | — | Access token OAuth cifrado com SecretCipher (AES-256-GCM). |
| `refresh_token_enc` | `text` | — | Refresh token OAuth cifrado, usado para renovar acesso expirado automaticamente. |
| `expires_at` | `timestamptz` | — | Quando o access_token atual vence (sinaliza hora de renovar). |
| `last_synced_at` | `timestamptz` | — | Último checkpoint do job de reconciliação (5–15 min) para pegar vendas cujo webhook falhou. |

- **Restrições no banco:** `UNIQUE(provider)`
- **Regras na aplicação:** Cifragem/decifragem via `SecretCipher` (AES-256-GCM) usando chave de ambiente (`EncryptionProperties`); nunca gravar ou logar tokens em texto puro.
- **Enums:** `provider`:
  - `MELHOR_ENVIO` — OAuth de frete e etiquetas
  - `MERCADO_LIVRE` — OAuth de anúncios e pedidos do Mercado Livre (Marco 2)

#### `email_log` (`notification`) — imutável

- **Para que serve:** Histórico de todos os e-mails transacionais enviados pela loja (código de login, pedido criado, pago, enviado).
- **Por que existe:** Alimenta a tela "E-mails enviados" do admin (AUR-31), mostrando entregas/bounces do Resend e permitindo reenviar manualmente.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do envio. |
| `recipient` | `varchar` | — | Endereço de e-mail do destinatário. |
| `subject` | `varchar` | — | Assunto do e-mail enviado. Nulo quando a montagem do e-mail falha. |
| `template` | `varchar` | — | Qual modelo foi usado (ex.: ORDER_PAID, LOGIN_CODE). |
| `status` | `varchar` | — | Situação atual da entrega do e-mail. |
| `provider_id` | `varchar` | `UK` | ID retornado pelo Resend para cruzar com o webhook de entrega/bounce. Nulo no envio por SMTP. |
| `idempotency_key` | `varchar` | `UK` | Trava que garante 1 único e-mail por evento (ex.: order:<id>:PAID), mesmo se reprocessar. |
| `error_message` | `text` | — | Detalhe do erro quando o envio falha ou dá bounce. |
| `order_id` | `uuid` | `FK` | Pedido que originou o e-mail (`orders(id) ON DELETE RESTRICT`). Nulo em e-mails sem pedido (teste, código de login). Coluna e FK criadas pelo F5-1. |

- **Restrições no banco:** `UNIQUE(idempotency_key)` · `UNIQUE(provider_id)` · `CHECK(status IN (...))` · `FK order_id -> orders(id) ON DELETE RESTRICT` (criada pelo F5-1)
- **Regras na aplicação:** O conteúdo do e-mail não é gravado (o registro é um log do envio). Reenvio manual remonta o e-mail com os dados atuais pelo montador do `template` e gera novo registro preservando o anterior, com `idempotency_key` `<original>:resend:<n>` (o original conta como tentativa 1). O status vindo do webhook nunca volta: `QUEUED` < `SENT` < `DELIVERED` < (`BOUNCED` | `COMPLAINED` | `FAILED`).
- **Enums:** `status`:
  - `QUEUED` — enfileirado localmente antes da chamada ao provedor
  - `SENT` — aceito pelo provedor para envio (API do Resend ou servidor SMTP)
  - `DELIVERED` — entrega confirmada ao servidor do destinatário via webhook
  - `BOUNCED` — devolvido/rejeitado permanentemente ou temporariamente pelo servidor de destino
  - `COMPLAINED` — marcado como spam/reclamação pelo destinatário (notificado via webhook do Resend)
  - `FAILED` — falha ao montar ou enviar o e-mail, ou falha reportada depois pelo webhook do Resend

### Identidade e Auditoria (`identity`)

#### `admin_user` (`identity`) — soft delete

- **Para que serve:** Contas da equipe que opera o painel admin (administrador, gerente e operador), com senha forte e 2FA obrigatório.
- **Por que existe:** Separada de customer porque tem regras de segurança próprias: senha Argon2id, papéis, 2FA obrigatório e proteção ao último ADMIN.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do usuário admin. |
| `name` | `varchar` | — | Nome de exibição do usuário na interface do admin e históricos (`NOT NULL`). |
| `email` | `varchar` | `UK` | E-mail usado para entrar no painel admin. |
| `password_hash` | `varchar` | — | Hash da senha gerado com Argon2id (nunca texto puro). |
| `role` | `varchar` | — | Nível de permissão RBAC no painel admin. |
| `totp_secret_enc` | `varchar(512)` | — | Segredo do app autenticador (2FA) cifrado com SecretCipher. |
| `recovery_codes` | `jsonb` | — | Lista JSON com os ~8 códigos de emergência do 2FA ({hash, used_at}); evita tabela extra. |
| `totp_last_used_step` | `bigint` | — | Último intervalo TOTP de 30 s aceito; impede replay do mesmo código na janela de tolerância. |
| `active` | `boolean` | — | Desativa um ex-funcionário sem apagar o histórico de auditoria dele (soft delete). |

- **Restrições no banco:** `UNIQUE(email)` · `name NOT NULL` · `CHECK(totp_last_used_step IS NULL OR totp_last_used_step >= 0)` · `CHECK(recovery_codes IS NULL OR jsonb_typeof(recovery_codes) = 'array')`
- **Regras na aplicação:** Último `ADMIN` ativo não pode ser desativado nem rebaixado; `totp_secret_enc` cifrado via `SecretCipher`; o bloqueio progressivo fica em `login_lockout` (`ADMIN_EMAIL`, `ADMIN_IP` e `ADMIN_2FA`).
- **Nota de implementação:** implementada no F1-1 (migração `V5__admin_user.sql`) com as colunas da base, `name`, `email`, `password_hash`, `role` e `active`; as colunas do F1-3 e o escopo `ADMIN_2FA` em `login_lockout` entraram em `V12__admin_user_2fa.sql`; o papel `OWNER` foi migrado para `ADMIN`, o papel `MANAGER` e a tabela `admin_user_module` entraram no F1-8 (`V8__admin_role_hierarchy_and_modules.sql`). A gestão de usuários (F1-6) reutiliza essas tabelas sem nova migração: usa trava `PESSIMISTIC_WRITE` ordenada por `id` nos `ADMIN` ativos ao desativar ou rebaixar um `ADMIN` ativo, trava de linha por alvo sem outer join nas demais mutações (`update`, `deactivate`, `activate`, `resetTwoFactor`) e no login/2FA (`lockByEmail`) para serializar a emissão e a revogação atômica de sessões no Spring Session JDBC (`PROPAGATION_REQUIRED` + `flush-mode: immediate`), registrando as alterações em `audit_log`. `email` é `varchar(100)`, guardado normalizado (minúsculas, sem espaços nas pontas), com `CHECK` no banco.
- **Enums:** `role`:
  - `ADMIN` — nível 3: acesso total (todos os módulos implícitos), gerencia qualquer papel mantendo o último ativo
  - `MANAGER` — nível 2: módulos atribuídos em `admin_user_module`, gerencia `OPERATOR` dentro dos próprios módulos
  - `OPERATOR` — nível 1: operação restrita aos módulos atribuídos em `admin_user_module`, sem gestão de usuários

#### `admin_user_module` (`identity`)

- **Para que serve:** Armazena os módulos explicitamente concedidos a cada conta `MANAGER` ou `OPERATOR` (autorização granular por módulo).
- **Por que existe:** Garante integridade no banco (`PK`, `FK RESTRICT`, `CHECK`) em vez de usar `jsonb` ou criar explosão de papéis fixos; `ADMIN` não grava linhas aqui porque tem acesso implícito a todos os módulos.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `admin_user_id` | `uuid` | `PK,FK` | Usuário admin que recebeu o módulo. |
| `module` | `varchar(40)` | `PK` | Identificador do módulo concedido. |

- **Restrições no banco:** `PK composta (admin_user_id, module)` · `FK admin_user_id -> admin_user(id) ON DELETE RESTRICT` · `CHECK(module IN ('CATALOG', 'ORDERS', 'CUSTOMERS', 'COUPONS', 'CONTENT', 'EMAILS', 'AUDIT', 'INTEGRATIONS', 'MERCADO_LIVRE'))`
- **Regras na aplicação:** `ADMIN` mantém zero linhas nesta tabela (acesso implícito a todos os módulos); `MANAGER` e `OPERATOR` recebem apenas subconjunto dos módulos efetivos de quem atribuiu (`AdminAccessPolicy`).
- **Nota de implementação:** criada no F1-8 (migração `V8__admin_role_hierarchy_and_modules.sql`).
- **Enums:** `module`:
  - `CATALOG` — produtos, categorias e estoque
  - `ORDERS` — pedidos e envios
  - `CUSTOMERS` — clientes e LGPD
  - `COUPONS` — cupons de desconto
  - `CONTENT` — banners, blog e redirecionamentos 301
  - `EMAILS` — e-mails enviados e reenvio
  - `AUDIT` — consulta ao log de auditoria e histórico
  - `INTEGRATIONS` — conexões e integrações externas
  - `MERCADO_LIVRE` — canal Mercado Livre (anúncios, pedidos, perguntas e envios)

#### `audit_log` (`identity`) — append-only

- **Para que serve:** Log imutável de toda ação de escrita feita no painel admin (criar, editar, cancelar, anonimizar, trocar permissão).
- **Por que existe:** Alimenta a tela geral de auditoria da loja (AUR-30) para rastrear quem fez o quê e qual era o valor antes e depois.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do registro de auditoria. |
| `admin_user_id` | `uuid` | `FK` | Qual usuário admin executou a ação. |
| `action` | `varchar` | — | Nome da operação executada (ex.: UPDATE_PRODUCT, CANCEL_ORDER). |
| `entity_type` | `varchar` | — | Tipo do registro afetado (ex.: Product, Order, Coupon). |
| `entity_id` | `uuid` | — | ID do registro afetado; NULL quando a ação não tem um registro único. |
| `before_state` | `jsonb` | — | Estado do registro antes da alteração (NULL em criações). |
| `after_state` | `jsonb` | — | Estado do registro depois da alteração (NULL em remoções). |
| `occurred_at` | `timestamptz` | — | Data/hora exata (UTC) da ação. |

- **Restrições no banco:** `FK admin_user_id -> admin_user(id) ON DELETE RESTRICT` · `CHECK(action ~ '^[A-Z][A-Z0-9_]*$')` (UPPER_SNAKE_CASE) · `entity_id` anulável · Triggers `forbid_update_delete()` (`BEFORE UPDATE OR DELETE ... FOR EACH ROW` e `BEFORE TRUNCATE ... FOR EACH STATEMENT`)

#### `login_lockout` (`identity`)

- **Para que serve:** Controla bloqueio progressivo por conta e por IP no login do admin e limite de envios de código por e-mail/IP do cliente.
- **Por que existe:** Como o MVP não tem Redis, guardar aqui impede força bruta e spam de e-mail mesmo se o backend reiniciar (AUR-19 / AUR-35).

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do controle. |
| `scope_type` | `varchar` | `UK` | Tipo de alvo bloqueado ou limitado por taxa. |
| `scope_key` | `varchar` | `UK` | Valor do alvo: o IP real do cliente (IPv6 reduzido ao bloco /64) ou o e-mail digitado, normalizado. |
| `failed_attempts` | `int` | — | Quantidade de tentativas/envios acumulados na janela atual. |
| `locked_until` | `timestamptz` | — | Até quando novas tentativas desse IP/e-mail são recusadas. |
| `window_started_at` | `timestamptz` | — | Início da janela de contagem para resetar automaticamente depois que o tempo passa. |

- **Restrições no banco:** `UNIQUE(scope_type, scope_key)` · `CHECK(failed_attempts >= 0)`
- **Enums:** `scope_type`:
  - `ADMIN_EMAIL` — bloqueio progressivo por conta no login do painel admin, pelo e-mail digitado, exista ou não a conta (AUR-19)
  - `ADMIN_IP` — bloqueio progressivo por IP no login do painel admin (AUR-19)
  - `OTP_IP` — limite de solicitações de código OTP por IP do cliente (AUR-35)
  - `OTP_EMAIL` — limite de solicitações/reenvios de código OTP por endereço de e-mail (AUR-35)
- **Regras na aplicação:** a conta bloqueia na 5ª falha seguida e o IP na 20ª falha em 1 h; o bloqueio começa em 1 min e dobra a cada nova falha, até 1 h. Acertar a senha zera a contagem da conta. Tentativa recusada durante o bloqueio não conta como falha, nem na conta nem no IP. A contagem expira 24 h (conta) ou 1 h (IP) depois do início da janela ou do fim do último bloqueio, o que for mais tarde. Registros parados há mais de 2 dias são apagados.
- **Nota de implementação:** criada no F1-2 (migração `V7__login_lockout.sql`) com os escopos `ADMIN_EMAIL` e `ADMIN_IP`; os escopos de OTP entram na migração do AUR-35. A contagem por conta fica aqui, e não em `admin_user`, para a resposta ser a mesma quando o e-mail não existe.

#### `spring_session` (`identity`)

- **Para que serve:** Sessões ativas de admins e clientes logados no servidor (tabelas oficiais do Spring Session JDBC).
- **Por que existe:** Escolhida no lugar de JWT (spec §10): logout e bloqueio têm efeito imediato e nenhum token fica exposto ao JavaScript.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `primary_id` | `char(36)` | `PK` | Chave interna criada pelo Spring Session JDBC. |
| `session_id` | `char(36)` | `UK` | ID aleatório salvo no cookie HttpOnly do navegador. |
| `expiry_time` | `bigint` | — | Timestamp (ms) em que a sessão expira automaticamente. |
| `principal_name` | `varchar` | — | Identificador do usuário autenticado (admin ou cliente), permitindo derrubar sessões dele. |

- **Restrições no banco:** Schema oficial Spring Session JDBC PostgreSQL (`+ SPRING_SESSION_ATTRIBUTES`)
- **Nota de implementação:** criada na migração `V6__spring_session.sql`, copiada literalmente do schema oficial. `SPRING_SESSION_ATTRIBUTES` mantém a FK com `ON DELETE CASCADE`, exceção à regra de `RESTRICT` (decisão D3): sessão é dado temporário e o Spring Session apaga só a linha da sessão. O `ForeignKeyPolicyIT` isenta apenas `spring_session_attributes_fk`.


---

## 5. Decisões arquiteturais registradas na AUR-82

1. **Estoque Loja × Mercado Livre (sem margem de segurança):** tabela `stock` vinculada 1:1 a `product_variant` com `stock_quantity >= 0`, `reserved_quantity >= 0` e `reserved_quantity <= stock_quantity` garantidos no banco (spec §7.2.1), acompanhada do histórico imutável `stock_movement`. Seguimos **sem** margem de segurança: a concorrência é resolvida pelas checagens da migration e update condicional atômico/lock otimista; opcionalmente, `low_stock_threshold` avisa o lojista para repor quando o saldo disponível ficar baixo. A sincronização externa com o Mercado Livre (Marco 2) usa **webhook em tempo real (primário)** + **job leve de reconciliação (5–15 min)** via `last_synced_at`. Outros marketplaces ficam para entregas posteriores. *(Ao fechar a implementação do F2-7, manter a spec §7.1 / §16 item 6 alinhada.)*
2. **Pix não pago e concorrência:** reserva com expiração curta (`payment.expires_at < orders.expires_at`, garantido na aplicação), com consulta prévia ao Mercado Pago antes de cancelar por expiração. Concorrência de compras simultâneas resolvida com **update condicional atômico no QueryDSL** (`SET reserved_quantity = reserved_quantity + :q WHERE (stock_quantity - reserved_quantity) >= :q`), em vez de depender só de `@Version`.
3. **Hierarquia de categorias e `display_order`:** hierarquia de N níveis feita exclusivamente por `category.parent_id -> category.id` (`CHECK (parent_id <> id)`), ordenada no menu por `display_order`. Como a loja possui poucas categorias (~20–200), a árvore é montada em memória a partir de 1 query sem SQL recursivo. `product_category` (N:N) existe apenas para categorias extras opcionais.
4. **Limite de cupom por CPF/CNPJ sem tabela `coupon_usage`:** `customer_document` e `customer_email` foram promovidos do JSONB de snapshot para colunas indexadas em `orders`, eliminando a tabela `coupon_usage` e evitando JOIN com `customer` em buscas comuns.
5. **LGPD sem quebrar `UNIQUE`:** `customer.document` e `customer.email` usam índices únicos parciais (`WHERE anonymized_at IS NULL`) com `CHECK` exigindo preenchimento enquanto não anonimizado.
6. **Recuperação de 2FA sem tabela `admin_recovery_code`:** os ~8 códigos hasheados de uso único ficam em `admin_user.recovery_codes` (`jsonb`).
7. **Deduplicação multi-provedor em `webhook_receipt`:** uma única tabela `PK (provider, dedup_key)` em `shared` atende Mercado Pago, Resend, Melhor Envio e Mercado Livre (outros marketplaces entram em entregas posteriores). Cada controller monta sua `dedup_key` (ex.: `event_id` no MP/Resend, `topic:order_id:status` no ML).
8. **Bloqueio de login sem Redis (`login_lockout`):** persiste bloqueio progressivo por conta e por IP do admin (`AUR-19`) e rate limit de envio de código OTP (`AUR-35`) no Postgres atrás de uma interface, permitindo migração trivial para Redis no futuro.
9. **Parcelas e estorno parcial em `payment`:** `installments` (`smallint`, padrão `1`) serve apenas para exibição (sem tabela de parcelas); `refunded_amount` (`numeric(12,2)`, padrão `0`) suporta estorno parcial e total (`AUR-66`).
10. **Carrinho anônimo × cliente sem login:** visitantes recebem um `cart` com `customer_id = NULL` e `anonymous_token` em cookie `HttpOnly`; no checkout sem senha, o cliente é criado/reaproveitado por CPF/CNPJ sem expor dados antigos, e um login posterior por código de 6 dígitos funde os carrinhos somando quantidades.
11. **Hierarquia de papéis e módulos atribuíveis (`admin_user_module`, AUR-85):** remove o papel redundante `OWNER` e adota hierarquia estrita `ADMIN > MANAGER > OPERATOR` (com bootstrap e proteção do último `ADMIN` ativo), separando **quem gerencia quem** (`AdminRole`) de **o que acessa** (`AdminModule`). Módulos para `MANAGER` e `OPERATOR` ficam na tabela normalizada `admin_user_module` com `PK (admin_user_id, module)`, `FK ON DELETE RESTRICT` e `CHECK`, evitando `jsonb` sem validação no banco e mantendo delegação anti-escalação via `AdminAccessPolicy`.
