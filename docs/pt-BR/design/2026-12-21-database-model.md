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
| **Histórico operacional** | Tabelas **append-only** protegidas por trigger `forbid_update_delete()` | `V4__append_only_guard.sql` + `AppendOnlyGuardIT` |
| **Eventos assíncronos** | `event_publication` (Modulith v2) com reenvio agendado (sem broker) | `V3__event_publication.sql` + `EventPublicationIT` |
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
    product_variant ||--|| stock_placeholder : "sku (TBD)"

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

    admin_user ||--o{ audit_log : "append-only"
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
    READY_TO_SHIP --> SHIPPED : Postado com rastreio
    SHIPPED --> DELIVERED : Entregue
    CANCELED --> [*]
    REFUNDED --> [*]
    DELIVERED --> [*]
```

---

## 4. Catálogo completo de tabelas (27 entidades)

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

- **Constraints:** `UNIQUE(slug)` · `CHECK(parent_id <> id)` · `CHECK(display_order >= 0)` · `FK parent_id -> category(id) RESTRICT` · `Inativação bloqueada se houver product ativo`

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
| `status` | `varchar` | — | Estado de publicação: DRAFT (rascunho), ACTIVE (na loja) ou ARCHIVED (inativado). |
| `seo_title` | `varchar` | — | Título customizado para buscadores (Google / Open Graph). |
| `seo_description` | `varchar` | — | Resumo curto do produto para resultados de busca. |
| `ncm` | `varchar` | — | Código fiscal NCM do produto (opcional no MVP; usado na NF-e do Marco 2). |
| `origin_code` | `varchar` | — | Origem da mercadoria (0 = nacional, etc.) para emissão fiscal futura. |
| `default_cfop` | `varchar` | — | CFOP padrão informado pelo contador (opcional no MVP). |
| `cst_csosn` | `varchar` | — | Código tributário CST/CSOSN para NF-e (opcional no MVP). |
| `c_class_trib` | `varchar` | — | Classificação tributária da reforma IBS/CBS (opcional no MVP). |

- **Constraints:** `main_category_id NOT NULL (RESTRICT)` · `UNIQUE(slug)` · `Ativar exige >=1 variação ativa com preço, imagem, peso e dimensões`
- **Enums:** status: DRAFT (rascunho), ACTIVE (vitrine), ARCHIVED (inativado)

#### `product_category` (`catalog`)

- **Para que serve:** Tabela de ligação para colocar um mesmo produto em categorias extras além da principal (ex.: Promoções, Mais Vendidos).
- **Por que existe:** Não serve para hierarquia (isso é o parent_id de category); existe só para categorias extras opcionais. Se o MVP usar 1 categoria por produto, pode ser removida.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `product_id` | `uuid` | `PK,FK` | ID do produto. |
| `category_id` | `uuid` | `PK,FK` | ID da categoria extra onde esse produto também aparece. |

- **Constraints:** `PK composta (product_id, category_id)` · `FKs ON DELETE RESTRICT`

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

- **Constraints:** `FK product_id RESTRICT` · `CHECK(display_order >= 0)`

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

- **Constraints:** `UNIQUE(sku)` · `CHECK(price >= 0)` · `FK product_id RESTRICT`

#### `stock (placeholder)` (`catalog`) — aguarda planilha, append-only

- **Para que serve:** Placeholder da tabela de estoque (será fechada após ler a planilha do lojista). Controla saldo por SKU, reservas de Pix e buffer de marketplaces.
- **Por que existe:** Desacopla o saldo por SKU para permitir compartilhar estoque entre Loja e ML/Shopee/Magalu sem perder proteção contra overselling.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `sku` | `varchar` | `UK` | SKU único que liga o saldo à variação da loja e aos anúncios externos. |
| `stock_quantity` | `int` | — | Quantidade física total disponível no estoque para esse SKU. |
| `reserved_quantity` | `int` | — | Unidades temporariamente travadas por pedidos com Pix aguardando pagamento. |
| `safety_buffer` | `int` | — | Limite de segurança: quando saldo disponível <= buffer, zera no marketplace e mantém só na Loja. |

- **Constraints:** `Detalhar após planilha (+ tabela stock_movement append-only)` · `Update condicional atômico no QueryDSL` · `Histórico protegido por forbid_update_delete()`
- **Enums:** Movimentos previstos: SALE, RESERVE, RELEASE, RETURN, LOSS, ADJUSTMENT, EXTERNAL_SALE

### Marketing e Conteúdo (`marketing`, `content`)

#### `coupon` (`marketing`) — Envers `_aud`, soft delete

- **Para que serve:** Cadastro de cupons promocionais criados no admin (percentual, valor fixo ou frete grátis) e aplicados no checkout.
- **Por que existe:** Permite campanhas com validade, valor mínimo e trava de usos totais e por CPF/CNPJ sem brecha de reuso com outro e-mail.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do cupom. |
| `code` | `varchar` | `UK` | Código digitado pelo cliente no checkout (ex.: PRIMEIRACOMPRA). |
| `discount_type` | `varchar` | — | Tipo de benefício: PERCENTAGE (%), FIXED (R$) ou FREE_SHIPPING (frete grátis). |
| `discount_value` | `numeric(12,2)` | — | Valor do desconto (ex.: 10 para 10% ou 25.00 para R$ 25; 0 no frete grátis). |
| `min_order_amount` | `numeric(12,2)` | — | Valor mínimo do carrinho para o cupom ser aceito (opcional). |
| `max_uses_total` | `int` | — | Quantidade máxima total de pedidos que podem usar este cupom na loja. |
| `max_uses_per_customer` | `int` | — | Limite de usos por CPF/CNPJ (validado contando pedidos em orders.customer_document). |
| `current_uses` | `int` | — | Contador atual de usos já consumidos (atualizado de forma segura sob concorrência). |
| `starts_at` | `timestamptz` | — | Data/hora em que o cupom passa a valer. |
| `ends_at` | `timestamptz` | — | Data/hora de expiração do cupom. |
| `active` | `boolean` | — | Permite desligar o cupom a qualquer momento sem apagá-lo (soft delete). |

- **Constraints:** `UNIQUE(code)` · `CHECK(discount_value >= 0)` · `CHECK(current_uses >= 0)`
- **Enums:** discount_type: PERCENTAGE, FIXED, FREE_SHIPPING

#### `banner` (`marketing`) — Envers `_aud`, soft delete

- **Para que serve:** Banners promocionais exibidos na home e posições da loja, com agendamento de entrada e saída.
- **Por que existe:** O lojista troca banners de campanha toda semana sem precisar pedir deploy de front para um desenvolvedor (AUR-54).

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do banner. |
| `title` | `varchar` | — | Nome interno/título do banner para identificação no admin e texto alt. |
| `position` | `varchar` | — | Lugar onde o banner aparece no storefront (ex.: HERO, SECONDARY). |
| `storage_key` | `varchar` | — | Caminho relativo da imagem no disco/R2 (ex.: banners/<id>/hero.webp); sem domínio fixo. |
| `target_url` | `varchar` | — | Link para onde o cliente vai ao clicar no banner (opcional). |
| `starts_at` | `timestamptz` | — | Quando o banner começa a aparecer automaticamente na loja. |
| `ends_at` | `timestamptz` | — | Quando o banner sai do ar automaticamente. |
| `active` | `boolean` | — | Permite tirar o banner do ar sem apagá-lo do admin (soft delete). |

- **Constraints:** `API pública entrega apenas ativos dentro de starts_at..ends_at`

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
| `status` | `varchar` | — | DRAFT (rascunho), SCHEDULED (agendado), PUBLISHED (no ar) ou ARCHIVED (removido). |
| `published_at` | `timestamptz` | — | Data/hora de publicação; posts agendados só ficam visíveis após essa data. |

- **Constraints:** `UNIQUE(slug)`
- **Enums:** status: DRAFT, SCHEDULED, PUBLISHED, ARCHIVED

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

- **Constraints:** `UNIQUE(source_path)` · `CHECK(hit_count >= 0)` · `target_path começa com / e nunca //`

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

- **Constraints:** `UNIQUE(document) WHERE anonymized_at IS NULL` · `UNIQUE(email) WHERE anonymized_at IS NULL` · `CHECK(anonymized_at IS NOT NULL OR (document IS NOT NULL AND email IS NOT NULL))`
- **Enums:** person_type: PF (CPF), PJ (CNPJ numérico ou alfanumérico)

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

- **Constraints:** `FK customer_id RESTRICT`

#### `cart` (`cart`)

- **Para que serve:** Carrinho de compras guardado no servidor — funciona tanto para visitante anônimo quanto para cliente logado.
- **Por que existe:** Permite adicionar itens sem exigir login (via cookie HttpOnly) e fundir carrinhos automaticamente quando o cliente se identifica.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do carrinho. |
| `customer_id` | `uuid` | `FK` | Cliente dono do carrinho. Fica NULL enquanto o visitante navega sem logar. |
| `anonymous_token` | `varchar` | `UK` | Token aleatório salvo no cookie do navegador para reconhecer o carrinho do visitante anônimo. |
| `expires_at` | `timestamptz` | — | Prazo de expiração para limpeza automática de carrinhos abandonados antigos. |

- **Constraints:** `UNIQUE(anonymous_token)` · `FK customer_id RESTRICT (nullable)`

#### `cart_item` (`cart`)

- **Para que serve:** Cada produto/variação e quantidade que o visitante colocou dentro do carrinho.
- **Por que existe:** Garante por FK que o item existe no catálogo e evita duplicar a mesma variação quando carrinhos são fundidos.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único da linha do carrinho. |
| `cart_id` | `uuid` | `FK` | Carrinho ao qual este item pertence. |
| `variant_id` | `uuid` | `FK` | Variação (SKU) escolhida pelo cliente. |
| `quantity` | `int` | — | Quantidade desejada dessa variação (sempre maior que 0). |

- **Constraints:** `UNIQUE(cart_id, variant_id)` · `CHECK(quantity > 0)` · `FKs RESTRICT`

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

- **Constraints:** `Validade 10 min` · `Uso único` · `Trava após 5 erros`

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

- **Constraints:** `CHECK(unit_price >= 0)` · `CHECK(quantity > 0)` · `FKs RESTRICT`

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

- **Constraints:** `Trigger forbid_update_delete()` · `FK order_id RESTRICT`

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
| `status` | `varchar` | — | Status atual na máquina de estados (PENDING_PAYMENT, PAID, READY_TO_SHIP, SHIPPED, DELIVERED, CANCELED, REFUNDED). |
| `subtotal` | `numeric(12,2)` | — | Soma dos itens antes de descontos e frete. |
| `coupon_discount` | `numeric(12,2)` | — | Desconto aplicado pelo cupom (0 se não houver). |
| `payment_discount` | `numeric(12,2)` | — | Desconto por meio de pagamento, ex.: % no Pix (linha própria no pedido — AUR-64). |
| `shipping_cost` | `numeric(12,2)` | — | Valor do frete escolhido no checkout. |
| `total` | `numeric(12,2)` | — | Valor final cobrado do cliente (subtotal - descontos + frete). |
| `customer_snapshot` | `jsonb` | — | Foto completa dos dados do cliente na compra (nome, razão social, IE, telefone). |
| `shipping_address_snapshot` | `jsonb` | — | Foto congelada do endereço de entrega completo na hora da compra. |
| `expires_at` | `timestamptz` | — | Prazo máximo aguardando pagamento (sempre maior que payment.expires_at). |

- **Constraints:** `UNIQUE(order_number)` · `UNIQUE(idempotency_key)` · `INDEX(coupon_id, customer_document)` · `CHECK(subtotal, total >= 0)` · `expires_at > payment.expires_at`
- **Enums:** status: PENDING_PAYMENT, PAID, INVOICED (M2), READY_TO_SHIP, SHIPPED, DELIVERED, CANCELED, REFUNDED

#### `payment` (`payment`) — imutável

- **Para que serve:** Cada tentativa/transação de pagamento do pedido no Mercado Pago (Pix ou Cartão).
- **Por que existe:** Permite tentar pagar novamente se o 1º cartão recusar, exibir parcelas sem consultar o MP toda hora e registrar estornos parciais.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do pagamento no nosso banco. |
| `order_id` | `uuid` | `FK` | Pedido que este pagamento está quitando. |
| `provider` | `varchar` | — | Gateway utilizado (ex.: MERCADO_PAGO ou FAKE em dev/CI). |
| `provider_payment_id` | `varchar` | `UK` | ID da transação gerado pelo Mercado Pago (usado para consultar status e conciliar). |
| `method` | `varchar` | — | Meio escolhido: PIX ou CREDIT_CARD. |
| `installments` | `smallint` | — | Número de parcelas no cartão (1 para Pix/à vista). Só para exibição; quem cobra é o MP. |
| `status` | `varchar` | — | PENDING, APPROVED, REJECTED, CANCELED, REFUNDED ou CHARGEBACK. |
| `amount` | `numeric(12,2)` | — | Valor total enviado ao gateway (recalculado no servidor). |
| `refunded_amount` | `numeric(12,2)` | — | Quanto já foi estornado (suporta estorno parcial ou total sem perder histórico). |
| `expires_at` | `timestamptz` | — | Quando o QR Code do Pix expira (sempre antes de orders.expires_at). |

- **Constraints:** `UNIQUE(provider_payment_id)` · `CHECK(amount >= 0)` · `CHECK(refunded_amount >= 0 AND refunded_amount <= amount)` · `CHECK(installments >= 1)`
- **Enums:** method: PIX, CREDIT_CARD · status: PENDING, APPROVED, REJECTED, CANCELED, REFUNDED, CHARGEBACK

#### `payment_status_history` (`payment`) — append-only

- **Para que serve:** Registro cronológico de cada mudança de status de um pagamento (append-only).
- **Por que existe:** Mostra exatamente se o pagamento mudou por webhook, consulta periódica ou ação manual, sem apagar estados anteriores.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único da entrada de histórico. |
| `payment_id` | `uuid` | `FK` | Pagamento que mudou de status. |
| `previous_status` | `varchar` | — | Status anterior (NULL na criação). |
| `new_status` | `varchar` | — | Novo status registrado. |
| `source` | `varchar` | — | Origem da atualização: WEBHOOK, POLLING (consulta à API) ou ADMIN. |
| `occurred_at` | `timestamptz` | — | Data/hora exata (UTC) da atualização. |

- **Constraints:** `Trigger forbid_update_delete()` · `FK payment_id RESTRICT`
- **Enums:** source: WEBHOOK, POLLING, ADMIN

#### `payment_method_config` (`payment`) — Envers `_aud`

- **Para que serve:** Configuração de desconto por meio de pagamento (ex.: 5% de desconto no Pix), gerenciada pelo dono/admin.
- **Por que existe:** Critério explícito da AUR-64: desconto por método vem desligado por padrão, é configurável sem deploy e auditado pelo Envers.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único da configuração. |
| `method` | `varchar` | `UK` | Meio de pagamento (PIX ou CREDIT_CARD) — uma regra por método. |
| `discount_percent` | `numeric(5,2)` | — | Percentual de desconto aplicado (0.00 a 100.00). |
| `enabled` | `boolean` | — | Liga ou desliga o desconto na loja (padrão false). |

- **Constraints:** `UNIQUE(method)` · `CHECK(discount_percent >= 0 AND discount_percent <= 100)`
- **Enums:** method: PIX, CREDIT_CARD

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
| `status` | `varchar` | — | PENDING, READY_TO_SHIP, SHIPPED ou DELIVERED. |
| `quoted_price` | `numeric(12,2)` | — | Preço do frete retornado pela cotação na compra. |
| `estimated_days` | `int` | — | Prazo estimado em dias úteis informado ao cliente no checkout. |

- **Constraints:** `destination_zip_code NOT NULL` · `CHECK(quoted_price >= 0)` · `FK order_id RESTRICT`
- **Enums:** status: PENDING, READY_TO_SHIP, SHIPPED, DELIVERED

#### `shipment_event` (`shipping`) — append-only

- **Para que serve:** Linha do tempo append-only de postagem, movimentação e entrega do pacote.
- **Por que existe:** Permite mostrar o histórico completo do rastreio para o cliente e no admin, sem perder eventos antigos.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do evento de rastreio. |
| `shipment_id` | `uuid` | `FK` | Envio ao qual o evento pertence. |
| `status` | `varchar` | — | Status registrado neste passo (ex.: SHIPPED, IN_TRANSIT, DELIVERED). |
| `description` | `varchar` | — | Texto descritivo do andamento (ex.: "Objeto postado nos Correios"). |
| `actor` | `varchar` | — | Quem registrou (e-mail do admin no MVP ou Melhor Envio no Marco 2). |
| `occurred_at` | `timestamptz` | — | Data/hora (UTC) do evento. |

- **Constraints:** `Trigger forbid_update_delete()` · `FK shipment_id RESTRICT`

### Infraestrutura Compartilhada (`shared`, `notification`)

#### `audit_revision` (`shared`) — imutável

- **Para que serve:** Cabeçalho das versões gravadas pelo Hibernate Envers. Cada edição em produto/categoria/cupom/banner cria 1 linha aqui.
- **Por que existe:** Alimenta automaticamente o histórico de alterações ("quem mudou o quê e quando") de todos os cadastros auditados (AUR-30).

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `bigint` | `PK` | Número sequencial da revisão (1, 2, 3...) referenciado pelas tabelas *_aud. |
| `revision_timestamp` | `bigint` | — | Carimbo de data/hora em milissegundos (epoch) exigido pelo Hibernate Envers. |
| `changed_by` | `varchar(100)` | — | Quem fez a alteração (e-mail do admin logado ou "system" em tarefas automáticas). |

- **Constraints:** `GENERATED ALWAYS AS IDENTITY` · `changed_by via CurrentActorProvider`

#### `event_publication` (`shared`)

- **Para que serve:** Fila assíncrona persistida no Postgres (Spring Modulith). Substitui RabbitMQ/Kafka para e-mails, webhooks e syncs.
- **Por que existe:** Grava o evento na mesma transação do banco: se o provedor de e-mail cair na hora do pagamento, um job reprocessa a cada 1 min até entregar.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único da publicação do evento. |
| `publication_date` | `timestamptz` | — | Quando o evento foi criado dentro da transação. |
| `listener_id` | `varchar` | — | Qual módulo/método vai consumir esse evento (ex.: OrderEmailListener). |
| `event_type` | `varchar` | — | Nome da classe do evento publicado (ex.: OrderPaidEvent). |
| `serialized_event` | `text` | — | Dados do evento em JSON para o listener processar em segundo plano. |
| `completion_date` | `timestamptz` | — | Quando o listener terminou com sucesso (NULL enquanto pendente ou com erro). |
| `status` | `varchar` | — | Estado atual: PUBLISHED, PROCESSING, COMPLETED, FAILED ou RESUBMITTED. |

- **Constraints:** `Schema v2 do spring-modulith-events-jdbc 2.2.0` · `Reprocessamento agendado a cada 1 min`
- **Enums:** status: PUBLISHED, PROCESSING, COMPLETED, FAILED, RESUBMITTED

#### `webhook_receipt` (`shared`) — imutável

- **Para que serve:** Lista de deduplicação ("avisos externos que já processei") compartilhada por todas as integrações.
- **Por que existe:** Provedores reenviam o mesmo webhook várias vezes; tentar inserir aqui antes de processar impede baixar estoque 2x ou duplicar ações.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `provider` | `varchar` | `PK` | Quem enviou o aviso (MERCADO_PAGO, RESEND, MERCADO_LIVRE, SHOPEE, MAGALU). |
| `dedup_key` | `varchar` | `PK` | Chave única do evento montada pelo controller daquela integração (evita colisão). |
| `received_at` | `timestamptz` | — | Quando o webhook foi recebido e aceito pela primeira vez. |

- **Constraints:** `PK composta (provider, dedup_key)` · `Conflito na PK => 200 OK e ignora`
- **Enums:** provider: MERCADO_PAGO, RESEND, MELHOR_ENVIO, MERCADO_LIVRE, SHOPEE, MAGALU

#### `integration_credential` (`shared`)

- **Para que serve:** Guarda os tokens OAuth das contas externas conectadas à loja (Melhor Envio agora; ML/Shopee/Magalu depois), sempre cifrados.
- **Por que existe:** Exigência de segurança (AUR-53 / spec §10): tokens renováveis não podem ficar em texto puro no banco nem em arquivo fixo.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único da credencial. |
| `provider` | `varchar` | `UK` | Serviço integrado (MELHOR_ENVIO, MERCADO_LIVRE, SHOPEE, MAGALU). |
| `access_token_enc` | `text` | — | Access token OAuth cifrado com SecretCipher (AES-256-GCM). |
| `refresh_token_enc` | `text` | — | Refresh token OAuth cifrado, usado para renovar acesso expirado automaticamente. |
| `expires_at` | `timestamptz` | — | Quando o access_token atual vence (sinaliza hora de renovar). |
| `last_synced_at` | `timestamptz` | — | Último checkpoint do job de reconciliação (5–15 min) para pegar vendas cujo webhook falhou. |

- **Constraints:** `UNIQUE(provider)` · `Tokens cifrados em AES-256-GCM`
- **Enums:** provider: MELHOR_ENVIO, MERCADO_LIVRE, SHOPEE, MAGALU

#### `email_log` (`notification`) — imutável

- **Para que serve:** Histórico de todos os e-mails transacionais enviados pela loja (código de login, pedido criado, pago, enviado).
- **Por que existe:** Alimenta a tela "E-mails enviados" do admin (AUR-31), mostrando entregas/bounces do Resend e permitindo reenviar manualmente.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do envio. |
| `recipient` | `varchar` | — | Endereço de e-mail do destinatário. |
| `subject` | `varchar` | — | Assunto do e-mail enviado. |
| `template` | `varchar` | — | Qual modelo foi usado (ex.: ORDER_PAID, LOGIN_CODE). |
| `status` | `varchar` | — | QUEUED, SENT, DELIVERED, BOUNCED, COMPLAINED ou FAILED. |
| `provider_id` | `varchar` | — | ID retornado pelo Resend para cruzar com o webhook de entrega/bounce. |
| `idempotency_key` | `varchar` | `UK` | Trava que garante 1 único e-mail por evento (ex.: order:<id>:PAID), mesmo se reprocessar. |
| `error_message` | `text` | — | Detalhe do erro quando o envio falha ou dá bounce. |

- **Constraints:** `UNIQUE(idempotency_key)` · `Reenvio gera novo registro e mantém o antigo`
- **Enums:** status: QUEUED, SENT, DELIVERED, BOUNCED, COMPLAINED, FAILED

### Identidade e Auditoria (`identity`)

#### `admin_user` (`identity`) — soft delete

- **Para que serve:** Contas da equipe que opera o painel admin (dono, administrador e operador), com senha forte e 2FA obrigatório.
- **Por que existe:** Separada de customer porque tem regras de segurança próprias: senha Argon2id, papéis, 2FA obrigatório e proteção ao último OWNER.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do usuário admin. |
| `email` | `varchar` | `UK` | E-mail usado para entrar no painel admin. |
| `password_hash` | `varchar` | — | Hash da senha gerado com Argon2id (nunca texto puro). |
| `role` | `varchar` | — | Nível de permissão: OWNER (tudo), ADMIN (quase tudo) ou OPERATOR (operação diária). |
| `totp_secret_enc` | `varchar` | — | Segredo do app autenticador (2FA) cifrado com SecretCipher. |
| `recovery_codes` | `jsonb` | — | Lista JSON com os ~8 códigos de emergência do 2FA ({hash, used_at}); evita tabela extra. |
| `failed_attempts` | `int` | — | Contador de senhas erradas seguidas para o bloqueio progressivo por conta. |
| `locked_until` | `timestamptz` | — | Até quando a conta fica travada após 5 falhas (1 min, 2 min... até 1 h). |
| `active` | `boolean` | — | Desativa um ex-funcionário sem apagar o histórico de auditoria dele (soft delete). |

- **Constraints:** `UNIQUE(email)` · `Último OWNER ativo não pode ser desativado` · `totp_secret_enc via SecretCipher`
- **Enums:** role: OWNER, ADMIN, OPERATOR

#### `audit_log` (`identity`) — append-only

- **Para que serve:** Log imutável de toda ação de escrita feita no painel admin (criar, editar, cancelar, anonimizar, trocar permissão).
- **Por que existe:** Alimenta a tela geral de auditoria da loja (AUR-30) para rastrear quem fez o quê e qual era o valor antes e depois.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do registro de auditoria. |
| `admin_user_id` | `uuid` | `FK` | Qual usuário admin executou a ação. |
| `action` | `varchar` | — | Nome da operação executada (ex.: UPDATE_PRODUCT, CANCEL_ORDER). |
| `entity_type` | `varchar` | — | Tipo do registro afetado (ex.: Product, Order, Coupon). |
| `entity_id` | `uuid` | — | ID do registro afetado. |
| `before_state` | `jsonb` | — | Estado do registro antes da alteração (NULL em criações). |
| `after_state` | `jsonb` | — | Estado do registro depois da alteração. |
| `occurred_at` | `timestamptz` | — | Data/hora exata (UTC) da ação. |

- **Constraints:** `Trigger forbid_update_delete()` · `FK admin_user_id RESTRICT`

#### `login_lockout` (`identity`)

- **Para que serve:** Controla bloqueio progressivo por IP no login do admin e limite de envios de código por e-mail/IP do cliente.
- **Por que existe:** Como o MVP não tem Redis, guardar aqui impede força bruta e spam de e-mail mesmo se o backend reiniciar (AUR-19 / AUR-35).

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `id` | `uuid` | `PK` | Identificador único do controle. |
| `scope_type` | `varchar` | `UK` | Tipo de alvo bloqueado: ADMIN_IP, OTP_IP ou OTP_EMAIL. |
| `scope_key` | `varchar` | `UK` | Valor do alvo (o endereço IP real vindo da Cloudflare ou o e-mail). |
| `failed_attempts` | `int` | — | Quantidade de tentativas/envios acumulados na janela atual. |
| `locked_until` | `timestamptz` | — | Até quando novas tentativas desse IP/e-mail são recusadas. |
| `window_started_at` | `timestamptz` | — | Início da janela de contagem para resetar automaticamente depois que o tempo passa. |

- **Constraints:** `UNIQUE(scope_type, scope_key)` · `CHECK(failed_attempts >= 0)`
- **Enums:** scope_type: ADMIN_IP, OTP_IP, OTP_EMAIL

#### `spring_session` (`identity`)

- **Para que serve:** Sessões ativas de admins e clientes logados no servidor (tabelas oficiais do Spring Session JDBC).
- **Por que existe:** Escolhida no lugar de JWT (spec §10): logout e bloqueio têm efeito imediato e nenhum token fica exposto ao JavaScript.

| Coluna | Tipo | Chave | O que faz |
|---|---|---|---|
| `primary_id` | `char(36)` | `PK` | Chave interna criada pelo Spring Session JDBC. |
| `session_id` | `char(36)` | `UK` | ID aleatório salvo no cookie HttpOnly do navegador. |
| `expiry_time` | `bigint` | — | Timestamp (ms) em que a sessão expira automaticamente. |
| `principal_name` | `varchar` | — | Identificador do usuário autenticado (admin ou cliente), permitindo derrubar sessões dele. |

- **Constraints:** `Schema oficial Spring Session JDBC PostgreSQL (+ SPRING_SESSION_ATTRIBUTES)`


---

## 5. Decisões arquiteturais registradas na AUR-82

1. **Estoque Loja × Marketplaces (pendente de planilha):** direção definida para **Arquitetura B (Pool único por SKU + Buffer de segurança)** — tabela `stock` desacoplada por `sku` a detalhar após leitura da planilha do lojista. Sincronização externa via **webhook em tempo real (primário)** + **job leve a cada 5–15 min (reconciliação)** usando `last_synced_at` (nunca polling de 1s, que gera HTTP 429). Quando o saldo disponível cai para `<= safety_buffer`, o sistema zera no marketplace (ML/Shopee/Magalu) e preserva a última unidade na Loja para proteger reputação. *(Ao fechar a tabela de estoque, atualizar a spec §7.1 / §16 item 6.)*
2. **Pix não pago e concorrência:** reserva com expiração curta (`payment.expires_at < orders.expires_at`), com consulta prévia ao Mercado Pago antes de cancelar por expiração. Concorrência de compras simultâneas resolvida com **update condicional atômico no QueryDSL** (`SET reserved = reserved + :q WHERE (stock - reserved) >= :q`), em vez de depender só de `@Version`.
3. **Hierarquia de categorias e `display_order`:** hierarquia de N níveis feita exclusivamente por `category.parent_id -> category.id` (`CHECK (parent_id <> id)`), ordenada no menu por `display_order`. Como a loja possui poucas categorias (~20–200), a árvore é montada em memória a partir de 1 query sem SQL recursivo. `product_category` (N:N) existe apenas para categorias extras opcionais.
4. **Limite de cupom por CPF/CNPJ sem tabela `coupon_usage`:** `customer_document` e `customer_email` foram promovidos do JSONB de snapshot para colunas indexadas em `orders`, eliminando a tabela `coupon_usage` e evitando JOIN com `customer` em buscas comuns.
5. **LGPD sem quebrar `UNIQUE`:** `customer.document` e `customer.email` usam índices únicos parciais (`WHERE anonymized_at IS NULL`) com `CHECK` exigindo preenchimento enquanto não anonimizado.
6. **Recuperação de 2FA sem tabela `admin_recovery_code`:** os ~8 códigos hasheados de uso único ficam em `admin_user.recovery_codes` (`jsonb`).
7. **Deduplicação multi-provedor em `webhook_receipt`:** uma única tabela `PK (provider, dedup_key)` em `shared` atende Mercado Pago, Resend, Mercado Livre, Shopee e Magalu. Cada controller monta sua `dedup_key` (ex.: `event_id` no MP/Resend, `code:order_sn:status:update_time` na Shopee, `topic:order_id:status` na Magalu).
8. **Bloqueio por IP sem Redis (`login_lockout`):** persiste bloqueio progressivo por IP do admin (`AUR-19`) e rate limit de envio de código OTP (`AUR-35`) no Postgres atrás de uma interface, permitindo migração trivial para Redis no futuro.
9. **Parcelas e estorno parcial em `payment`:** `installments` (`smallint`, padrão `1`) serve apenas para exibição (sem tabela de parcelas); `refunded_amount` (`numeric(12,2)`, padrão `0`) suporta estorno parcial e total (`AUR-66`).
10. **Carrinho anônimo × cliente sem login:** visitantes recebem um `cart` com `customer_id = NULL` e `anonymous_token` em cookie `HttpOnly`; no checkout sem senha, o cliente é criado/reaproveitado por CPF/CNPJ sem expor dados antigos, e um login posterior por código de 6 dígitos funde os carrinhos somando quantidades.
