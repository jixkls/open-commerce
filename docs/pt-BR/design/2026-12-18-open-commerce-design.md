# open-commerce: documento de design

> 🌐 **Português (fonte)** · [English](../../en/design/2026-12-18-open-commerce-design.md)

- **Data:** 2026-12-18
- **Status:** aprovado
- **Repositório:** `github.com/jixkls/open-commerce` (Apache 2.0)

Neste documento, **[decisão]** marca algo que o mantenedor do projeto decidiu. **[proposta]** marca uma escolha do planejador, aceita pelo mantenedor mas ainda corrigível. **[a cargo do builder]** marca o que fica para quem implementar resolver.

**Como usar este documento:** ele é base, não roteiro. Firme é o que está marcado **[decisão]** e o que a §16 registra como decisão do mantenedor. O resto (**[proposta]**, esboços, nomes de classe, bibliotecas e mecanismos citados como exemplo) é sugestão: quem implementa pode seguir outro caminho e explicar a escolha no PR, onde os pares revisam.

---

## 1. Intenção e motivação

O open-commerce é uma **base open-source de e-commerce**: uma loja por deploy, que um desenvolvedor clona, sobe localmente com Docker e adapta para vender. A ideia é poupar outros desenvolvedores de escrever todo o boilerplate de uma loja do zero.

O projeto nasce das necessidades de um lojista real que vende ao mesmo tempo num site próprio e no Mercado Livre. Esse lojista sofre com gestão duplicada e espalhada: cadastra produtos, cupons, banners e blog num painel, e opera anúncios, estoque e pedidos em outro. Por isso, o **painel admin do open-commerce é o ponto único de gestão** da loja própria e dos canais de venda externos.

**[decisão]** Lojas usam **o mesmo core**, sem fork. Tudo o que é específico de uma loja fica em configuração, em extensões (implementações das interfaces de integração) e no front, nunca em alterações do core.

## 2. Objetivos, não-objetivos e anti-objetivos

### Objetivos
1. Backend Spring Boot que sobe com um único `docker compose up` em qualquer máquina, sem precisar de conta em serviço pago para desenvolver.
2. Painel admin único com **"mundos" por canal de venda**, começando por Loja e Mercado Livre.
3. Storefront de referência com SEO (renderização no servidor), cobrindo catálogo, carrinho, checkout, pagamento, rastreio, conta do cliente e avaliações. Lojas podem construir o próprio front a partir dele, consumindo a mesma API.
4. Integrações principais: Mercado Pago, Mercado Livre, Melhor Envio e NF-e própria via Sefaz.
5. Código organizado em módulos, com a responsabilidade de cada camada documentada, para servir de base a outros desenvolvedores.
6. Segurança tratada como requisito de primeira classe, não como etapa final.
7. Permitir que uma loja migre de outra plataforma sem perder SEO, por meio de redirecionamentos 301.

### Não-objetivos (fora do escopo agora, previstos para depois)
- Cache dedicado (Redis/Valkey). Entra depois; ver §14.
- Canais Shopee e TikTok Shop. A arquitetura de canais prevê esses canais, mas eles não serão implementados agora.
- Rota ou feed dedicado a agentes de IA, crawlers e scrapers (feed de produtos, `llms.txt`, MCP). Nesta fase, o storefront só entrega dados estruturados e sitemap; ver §8.4.
- Regras de atacado (tabela de preço por cliente, quantidade mínima, boleto a prazo). O cadastro PJ já existe, mas essas regras não.
- Produtos personalizados ou feitos sob encomenda.
- Importação de dados de outras plataformas. A importação em massa por planilha (CSV padronizado) está prevista para depois do MVP (§14.2).
- Multi-tenant (várias lojas num mesmo deploy).
- Boleto (fica para depois do MVP).

### Anti-objetivos (o que tornaria o projeto um fracasso, mesmo funcionando)
- Exigir contas em nuvem (R2, Mercado Pago etc.) só para rodar localmente.
- Ter SQL nativo ou JPQL escritos em string que quebram em silêncio quando uma tabela ou coluna é renomeada.
- Manter a gestão espalhada, obrigando o lojista a entrar no painel do marketplace para operar o dia a dia. Ter um cadastro em cada mundo **não** é fracasso: é escolha deliberada (§7.1).
- Fazer a loja perder o posicionamento no Google ao migrar de plataforma.
- Confiar em preço, total ou desconto calculados pelo cliente.
- Deixar segredos (certificado A1, tokens) no repositório ou em texto puro no banco.

## 3. Restrições

| Item | Valor |
|---|---|
| Linguagem / runtime | Java 25 (Temurin, via `mise`; versão fixada em `mise.toml` no repositório) |
| Framework | Spring Boot 4.x, com Spring Modulith 2.x |
| Build | Maven (com Maven Wrapper `mvnw`) |
| Banco | PostgreSQL |
| Acesso a dados | Spring Data JPA (Hibernate 7) + QueryDSL pelo fork `io.github.openfeign.querydsl` (os pacotes continuam `com.querydsl.*`). O Spring Boot ainda gerencia o QueryDSL antigo, então a versão do fork é fixada no `pom.xml`. |
| Migrações | Flyway, com o Hibernate em `ddl-auto=validate` |
| Front admin | Vite + React + Tailwind |
| Storefront | Next.js (SSR) |
| Pacotes JS | Yarn (via corepack), com workspaces |
| Contrato front↔back | OpenAPI gerado pelo backend e cliente TypeScript gerado a partir dele |
| Armazenamento de arquivos | Cloudflare R2 (API S3) em produção; disco local em desenvolvimento. **[decisão]** Sem Cloudinary. |
| Hospedagem de referência | VPS com Docker Compose, Nginx como proxy reverso e Cloudflare na frente (DNS com proxy e WAF gratuito) |
| Segredos de desenvolvimento | Infisical |
| Gestão do projeto | Linear, via MCP |
| Idioma | **[decisão]** Código, banco e API em inglês, mantendo os termos brasileiros (`cpf`, `cnpj`, `nfe`). Telas em pt-BR, já preparadas para tradução. |
| Licença | Apache 2.0. As dependências precisam ter licença compatível (o java-nfe é MIT). |

### Regras de acesso a dados **[decisão]**
1. **Proibido SQL nativo e proibido JPQL em string** (`@Query`). O motivo: texto não acompanha renomeações de tabela, coluna ou atributo.
2. Consultas simples usam **métodos derivados** do Spring Data (`findBySlug`), validados quando a aplicação sobe.
3. As demais consultas, incluindo filtros dinâmicos e updates condicionais, usam **QueryDSL** (`JPAQueryFactory` e classes `Q*` geradas), validadas na compilação.
4. O SQL escrito à mão só aparece nas **migrações Flyway**, e serve para definir o schema, não para consultar.
5. Com `ddl-auto=validate`, a aplicação não sobe se entidade e schema divergirem.

**Plano B:** se o spike do fork do QueryDSL falhar com o Hibernate 7 (F0), as consultas dinâmicas passam para a Criteria API com o metamodel gerado pelo Hibernate. As entidades não mudam.

## 4. Abordagens consideradas

| | Abordagem | Prós | Contras |
|---|---|---|---|
| **A** | **Monólito modular**: uma aplicação Spring Boot (um `.jar`, um container), dividida em módulos por assunto. As fronteiras são verificadas por teste com o Spring Modulith. | Simples de rodar e operar numa VPS; mudanças entre módulos acontecem num commit só; refatorar é barato. | As fronteiras dependem de um teste, não do compilador. |
| B | Multi-módulo Maven: cada assunto vira um módulo Maven. | O compilador impõe as fronteiras. | Mais `pom.xml`, build mais lento e mudanças cruzadas mais caras. A vantagem de desligar módulos a opção A também entrega por configuração. |
| C | Microsserviços | Escala independente. | Vários serviços e bancos para operar numa VPS única, o que vai contra o "subir fácil". Descartada. |

**[decisão] Abordagem A**, acompanhada de quatro decisões:
1. **Monorepo** com backend, admin, storefront, cliente da API, infra e docs.
2. **Tarefas em segundo plano sem broker:** eventos do Spring Modulith persistidos no Postgres (Event Publication Registry, starter JPA ou JDBC), com reprocessamento das falhas.
3. **Integrações atrás de interfaces** (`PaymentGateway`, `ShippingProvider`, `FiscalIssuer`, `SalesChannel`), cada uma ligada ou desligada por configuração.
4. **Código em inglês**, conforme a §3.

## 5. Estrutura do repositório

```
open-commerce/
├── mise.toml                     # Java 25, Node (versões fixadas)
├── docker-compose.yml            # desenvolvimento: Postgres, Mailpit, backend (e os fronts num perfil)
├── backend/                      # Spring Boot 4 · Java 25 · Maven
│   ├── mvnw, pom.xml
│   └── src/main/java/<base>/opencommerce/
│       ├── catalog/              # produto, variação, categoria, imagens, estoque (mundo Loja)
│       ├── customer/             # cliente PF/PJ, endereços, conta
│       ├── cart/                 # carrinho
│       ├── order/                # checkout, pedido, máquina de estados, reserva de estoque, devoluções
│       ├── payment/              # PaymentGateway + implementação Mercado Pago
│       ├── shipping/             # ShippingProvider + implementação Melhor Envio, rastreio
│       ├── fiscal/               # FiscalIssuer + implementação java-nfe (Sefaz)
│       ├── marketing/            # cupons, banners
│       ├── content/              # blog, redirecionamentos 301
│       ├── review/               # avaliações de produto e moderação
│       ├── notification/         # e-mails transacionais + registro dos enviados
│       ├── storage/              # armazenamento de arquivos (local / S3-R2)
│       ├── channel/              # SalesChannel (contrato comum dos canais externos)
│       │   └── mercadolivre/     # mundo Mercado Livre
│       ├── identity/             # usuários admin, clientes (autenticação), papéis, 2FA, auditoria
│       └── shared/               # classes base, erros, segurança, utilidades transversais
├── admin/                        # Vite + React + Tailwind
├── storefront/                   # Next.js (storefront de referência)
├── packages/
│   └── api-client/               # cliente TypeScript gerado do OpenAPI (usado por admin e storefront)
├── infra/
│   ├── compose.prod.yml          # Nginx, backend, storefront, admin (estático), Postgres, backup
│   └── nginx/
└── docs/                         # cada documento existe nos dois idiomas, com o mesmo nome
    ├── pt-BR/                    # fonte
    │   ├── architecture.md       # visão geral e mapa de módulos
    │   ├── layers.md             # responsabilidade de cada camada (ver §6)
    │   ├── security.md
    │   ├── deploy.md             # VPS + Cloudflare + DNS + backups + checklist de go-live
    │   ├── design/               # documentos de design (este arquivo)
    │   └── plans/                # roadmap e planos de implementação
    └── en/                       # tradução em inglês, mesma estrutura
```

O nome do pacote base fica **[a cargo do builder]**, por exemplo `org.opencommerce`.

## 6. Camadas dentro de cada módulo

Todo módulo segue a mesma estrutura. O documento `docs/<idioma>/layers.md` é **entrega obrigatória** da fundação, porque o mantenedor pediu que a responsabilidade de cada camada fique bem documentada.

| Camada | Pode | Não pode |
|---|---|---|
| `controller/` | Receber HTTP, validar o DTO de entrada (Bean Validation), chamar o service e devolver o DTO de resposta. | Ter regra de negócio, acessar repository, expor entidade. |
| `dto/` | Records de entrada e saída da API e da API pública do módulo. | Conter lógica. |
| `mapper/` | Converter entidade ↔ DTO. **[proposta]** MapStruct. | Acessar banco ou ter regra de negócio. |
| `service/` | Concentrar a regra de negócio e as transações (`@Transactional` só aqui), orquestrar repositories, chamar a API pública de outros módulos e publicar eventos. | Conhecer HTTP (request/response). |
| `repository/` | Interfaces Spring Data; consultas QueryDSL em `XRepositoryCustom` + `XRepositoryImpl`. | Ter regra de negócio, SQL nativo ou JPQL em string. |
| `entity/` | Mapeamento JPA e invariantes simples da própria entidade. Todas herdam uma entidade base com id, `createdAt`, `updatedAt` e `version`. | Depender de service. |
| `helper/` | Funções puras e sem estado do módulo, como cálculos e formatação. | Fazer I/O ou acessar banco ou HTTP. |
| `integration/` | Clientes HTTP de APIs externas (Mercado Pago, ML, Melhor Envio) e adaptadores das interfaces (`PaymentGateway` etc.). | Ter regra de negócio do domínio. |
| `event/` | Eventos de domínio publicados ou consumidos pelo módulo. | — |
| `config/` | Configuração e propriedades do módulo (`@ConfigurationProperties`). | — |

**Fronteiras entre módulos:** cada módulo expõe só os seus services públicos, DTOs e eventos (as *named interfaces* do Spring Modulith). Entidades e repositories são internos. Um teste `ApplicationModules.of(...).verify()` roda no build e quebra se alguém atravessar uma fronteira.

## 7. Domínio

> **Modelagem de dados:** é feita do zero no card **F0-12**, a partir das funcionalidades. As entidades, campos e status citados nesta seção são um esboço antigo e não definem tabelas; servem como lista do que o domínio precisa cobrir.

### 7.1 Mundos (canais) no admin **[decisão]**
O admin tem um **seletor de mundo**: Loja ou Mercado Livre, com Shopee e TikTok no futuro. Trocar de mundo troca o conteúdo inteiro do painel. **Cada mundo tem seus próprios produtos, estoque e pedidos, sem vínculo com os outros.** **Em revisão:** o estoque único por SKU, compartilhado entre Loja e Mercado Livre, está sendo avaliado na modelagem (F0-12). Os motivos:
- lojas frequentemente mantêm estoque dedicado por canal;
- marketplaces bloqueiam a edição de anúncios que já têm vendas;
- alguns produtos não podem ser exibidos em certos marketplaces por política da plataforma.

Um **catálogo mestre** foi considerado e descartado: cadastro único, com um anúncio por canal herdando fotos, descrição e dados fiscais. Com cadastros independentes, o lojista edita cada mundo separadamente. A digitação repetida é reduzida pela ação "copiar para o ML" (§7.4). O builder **não** deve criar vínculo nem sincronização de produto entre os mundos.

| Mundo | Fonte da verdade | Telas |
|---|---|---|
| **Loja** | O nosso banco | Produtos, categorias, estoque, pedidos, clientes, cupons, banners, blog, redirecionamentos, avaliações, e-mails enviados, notas fiscais, envios |
| **Mercado Livre** | O Mercado Livre | Anúncios, estoque dos anúncios, pedidos e status, envios (etiquetas do Mercado Envios), perguntas, notas fiscais (Faturador do ML) |

### 7.2 Mundo Loja: entidades principais (esboço)
Esboço antigo, sem valor de especificação: a modelagem do F0-12 substitui esta lista.

- **Category:** hierárquica (pai/filho), com slug e campos de SEO.
- **Product:** slug, nome, descrição (rich text sanitizado), status (`DRAFT`, `ACTIVE`, `ARCHIVED`), categoria principal e categorias extras, imagens ordenadas, opções (ex.: Tamanho, Cor), campos de SEO e **dados fiscais** (NCM, origem, CFOP padrão, CST/CSOSN e os códigos de IBS/CBS, como `cClassTrib`). Os valores fiscais vêm do contador da loja; o sistema os armazena e valida o formato. Eles são opcionais até o módulo fiscal entrar (§8.3).
- **ProductVariant (SKU):** valores das opções, SKU, GTIN opcional, preço, preço "de" opcional, **estoque**, peso e dimensões (usados no frete).
- **StockMovement:** histórico de cada alteração de estoque (venda, reserva, liberação, devolução, perda, ajuste manual com autor).
- **Customer:** tipo `PF` (CPF) ou `PJ` (CNPJ, razão social, inscrição estadual ou isento) **[decisão]**, além de nome, e-mail, telefone e consentimentos (LGPD).
- **Address:** endereços do cliente, com CEP validado.
- **Cart / CartItem:** carrinho mantido no servidor, ligado à conta ou a um token anônimo em cookie.
- **Checkout sem senha [proposta]:** exigir conta derruba vendas (18% dos compradores na pesquisa do Baymard Institute abandonam por isso). Então, no checkout, o cliente informa só o que a compra já exige: e-mail, CPF/CNPJ, telefone e endereço. O sistema cria ou reaproveita um `Customer` **sem senha**, identificado pelo e-mail e pelo CPF/CNPJ.
  - **Acompanhamento do pedido:** por um link com token assinado enviado por e-mail.
  - **Login sem senha:** o cliente nunca tem senha. Para entrar em "meus pedidos", informa o e-mail e recebe um código de 6 dígitos (válido por 10 min, uso único, no máximo 5 tentativas, com limite de envios por e-mail e por IP). Entrar pela primeira vez confirma o e-mail e dá acesso a todos os pedidos daquele cliente. Sem senha, não há cadastro de senha, recuperação de senha nem vazamento de senha. O admin continua com senha e 2FA (§10).
  - **Limite de cupom por cliente:** é aplicado pelo CPF/CNPJ, que é mais difícil de burlar que o e-mail.
  - **Checagem de propriedade:** aceita a sessão do cliente logado ou o token do link.
- **Order / OrderItem:** número do pedido e **snapshots** do cliente, do endereço e dos itens (nome, SKU e preço no momento da compra), além dos totais (subtotal, desconto, frete, total) e do histórico de status.
- **Payment:** guarda o id no provedor, o método e o status, com histórico.
- **Shipment:** guarda o serviço escolhido, a cotação, a etiqueta, o código de rastreio e os eventos de rastreio.
- **FiscalDocument (NF-e):** número, série, chave, status, XML e DANFE (no armazenamento privado) e eventos (cancelamento, CC-e).
- **Coupon:** percentual, valor fixo ou frete grátis; validade; limite de usos (total e por cliente); valor mínimo.
- **Banner:** imagem, link, posição e período de exibição.
- **BlogPost:** título, slug, conteúdo, capa, SEO e data de publicação.
- **Redirect:** caminho antigo → caminho novo (301), com contador de acessos.
- **Review:** nota, texto, cliente, produto, item do pedido de origem e status de moderação. Só quem comprou e recebeu o produto avalia.
- **EmailLog:** destinatário, assunto, template, status, id no provedor, erro e data.
- **AdminUser / AuditLog:** usuário administrativo, papel e 2FA; auditoria de quem fez o quê, quando, e o antes e depois.

Valores monetários usam `BigDecimal` com `numeric(12,2)` em BRL. Datas são `timestamptz` em UTC, exibidas em `America/Sao_Paulo`.

### 7.2.1 Integridade dos dados **[decisão]**
Plataformas de e-commerce costumam acumular dados inconsistentes, como produtos sem categoria. Aqui, a regra é que **nenhuma operação antiga se perde** e que **o banco impede o dado inconsistente**, sem depender só da tela.
- **Nada com histórico é apagado de verdade.** Produtos, variações, categorias, clientes, cupons, banners e posts são **inativados** (soft delete, com status ou `deleted_at`), nunca removidos. Pedidos, pagamentos, envios, notas e movimentos de estoque nunca são apagados nem inativados.
- **Sem `ON DELETE CASCADE` em dado de negócio.** As FKs usam `RESTRICT`. Se algo tentar apagar um registro referenciado, o banco recusa.
- **Restrições no banco, não só na aplicação:**
  - `NOT NULL` em tudo que é obrigatório;
  - `UNIQUE` em slug, SKU, CPF/CNPJ e número do pedido;
  - `CHECK` para preço ≥ 0 e estoque ≥ 0;
  - FKs em todas as relações.
- **Todo produto tem categoria:** uma **categoria principal obrigatória** (`main_category_id NOT NULL`), além de categorias extras opcionais. Assim o banco garante que não existe produto sem categoria.
- **Ativação validada:** um produto só passa de `DRAFT` para `ACTIVE` com pelo menos uma variação ativa com preço, pelo menos uma imagem, e peso e dimensões preenchidos.
- **Categoria com produto ativo não pode ser inativada** sem antes mover os produtos.
- **Pedidos guardam snapshots** (§7.2). Editar ou inativar um produto depois não altera pedidos antigos.
- **Inativados somem da vitrine, mas continuam visíveis no admin e nos pedidos antigos.**
- **Exclusão por LGPD:** os dados pessoais do cliente são **anonimizados**, e o registro e os pedidos continuam existindo.
- Os testes de integração cobrem essas restrições (ex.: tentar apagar um produto com pedido deve falhar no banco).

### 7.3 Pedido: ciclo de vida (mundo Loja)
```
PENDING_PAYMENT ──pagamento aprovado──▶ PAID ──NF-e autorizada──▶ INVOICED ──etiqueta comprada──▶ READY_TO_SHIP
       │                                  │                                                         │
       ├─ expirou/recusado ─▶ CANCELED     └─ estorno ─▶ REFUNDED                     postado ─▶ SHIPPED ─▶ DELIVERED
```
- Enquanto o módulo fiscal não existir, ou se ele estiver desligado, o pedido passa direto de `PAID` para a etapa de envio.
- **[proposta, em revisão no F0-12]** Quando o pedido é criado, o estoque fica **reservado**. Se o pagamento expirar ou for recusado, a reserva é liberada. O prazo da reserva é configurável e sempre maior que o prazo do PIX, então o cliente não consegue pagar um pedido já cancelado; antes de cancelar, o sistema confirma com o gateway que não há pagamento aprovado.
- Toda transição gera um registro no histórico (§7.5) e um evento. Os eventos disparam e-mails, a emissão de NF-e etc.
- Os nomes e transições exatos ficam **[a cargo do builder]**, desde que respeitem esse fluxo.
- **Devoluções e trocas [decisão]:** a solicitação é feita **fora do sistema**, pelo canal de atendimento da loja (e-mail, WhatsApp etc.). O cliente recebe as instruções e envia o produto de volta. O storefront **não** tem formulário de devolução. No admin, a devolução tem etapas:
  1. **Devolução solicitada:** o admin registra no pedido, depois do contato com o atendimento.
  2. **Em trânsito:** o admin anexa o **comprovante de postagem** da devolução.
  3. **Recebida:** o admin confirma que o produto chegou. **[proposta]** Para cada item, ele marca "volta ao estoque" ou "avariado". Só os que voltam ao estoque geram movimento de entrada; o avariado gera um movimento de perda.
  - **[decisão]** O **estorno** no provedor de pagamento (total ou parcial) só fica liberado depois da etapa 2 (comprovante anexado) ou da etapa 3 (produto recebido).
  - A NF-e de devolução entra junto com o módulo fiscal. Uma troca é registrada como devolução mais um pedido novo.

### 7.4 Mundo Mercado Livre
- **Conexão:** OAuth do aplicativo do ML. O refresh token fica criptografado no banco (§10).
- **Dados atualizados ao abrir a tela [decisão]:** ao entrar numa tela do mundo ML, o backend busca os dados no ML, com cache curto em memória para não estourar o limite de requisições.
- **Notificações (webhooks) [proposta aceita]:** o ML avisa na hora sobre pedidos, anúncios, perguntas e envios. Cada aviso é validado buscando o recurso na própria API do ML com o nosso token, porque o conteúdo do aviso não é confiável.
- **Cópia local dos pedidos [proposta aceita]:** os pedidos do ML são gravados localmente, para histórico e relatórios sem depender da API.
- **Ações:** criar e editar anúncio (respeitando o que o ML bloqueia depois de haver vendas), atualizar preço, estoque e status, pausar, imprimir etiqueta do Mercado Envios, responder perguntas e emitir NF-e pelo **Faturador do ML via API** (gratuito, usando o certificado A1 que o vendedor configurou no ML).
- **"Copiar para o ML" [proposta aceita]:** a partir de um produto da Loja, cria um **rascunho** de anúncio no ML aproveitando fotos e descrição. Depois disso, os dois ficam independentes, sem vínculo.
- Esse mundo implementa a interface `SalesChannel`. Shopee e TikTok entram no futuro como novas implementações.

### 7.5 Histórico e eventos **[decisão]**
Nenhum registro de histórico pode sumir. Quando o status de um pedido muda, o anterior continua registrado, como nas grandes plataformas de venda.
- **Linha do tempo append-only:** pedido, pagamento, envio, devolução e nota fiscal têm tabelas de histórico em que só se insere, nunca se altera nem se apaga. Cada linha guarda status anterior, status novo, data, autor (usuário, cliente ou sistema/provedor) e motivo. Exemplo: o pedido #1042 mostra "criado 10:02 → pago 10:05 (Mercado Pago) → enviado 14:30 (por Ana) → entregue 2 dias depois".
- **Estoque:** cada alteração é um `StockMovement` (§7.2). O saldo é sempre explicável pela soma dos movimentos.
- **Cadastro e configuração:** produtos, variações (inclusive mudanças de preço), categorias, cupons e banners são versionados automaticamente pelo **Hibernate Envers**, que guarda cada versão com quem alterou e quando. O admin mostra o histórico de alterações.
- **Eventos entre módulos:** a aplicação é orientada a eventos (§9). Cada transição publica um evento de domínio, persistido pelo Spring Modulith, que dispara as reações (e-mail, NF-e, estoque).
- **O que não fazemos: event sourcing completo** (estado reconstruído a partir do log de eventos). Ele entregaria o mesmo histórico, mas com custo alto: cada consulta precisa de projeções, perde-se a simplicidade de Spring Data/QueryDSL sobre tabelas, e corrigir um dado vira escrever um evento compensatório. As tabelas de estado atual mais o histórico append-only e o Envers garantem que nada se perde, sem esse custo.

## 8. Integrações

### 8.1 Mercado Pago (pagamento, mundo Loja)
- **[proposta]** Checkout embutido no storefront (Bricks / Checkout API), com **PIX e cartão** (com parcelamento). **[decisão]** O boleto fica para depois do MVP. Os dados do cartão são tokenizados pelo SDK do Mercado Pago e **nunca passam pelo nosso servidor**. O motivo da escolha: o cliente fica no site, ao contrário do Checkout Pro, que redireciona.
- O backend cria o pagamento com o valor **recalculado no servidor**.
- **Desconto por meio de pagamento [proposta]:** é configurável por método (ex.: % no PIX) e vem desligado por padrão. Quando o cliente escolhe o método, o servidor recalcula o total. O desconto aparece como linha própria no snapshot do pedido e entra como desconto na NF-e.
- Os webhooks têm a **assinatura validada** e são idempotentes (aviso repetido não gera efeito duplicado). O status também é confirmado consultando a API do Mercado Pago.
- A versão exata da API do Mercado Pago (Payments ou Orders) fica **[a cargo do builder]**, que deve seguir a recomendação atual da documentação oficial.

### 8.2 Melhor Envio (frete, mundo Loja) **[decisão]**
- A cotação aparece só no checkout, não no carrinho, e usa o CEP e o peso e as dimensões das variações.
- **No MVP,** a etiqueta é comprada no painel do Melhor Envio e o admin informa o código de rastreio no pedido. **Depois do MVP,** o admin compra e imprime a etiqueta pela API, e o rastreio é atualizado por webhook do Melhor Envio ou por consulta periódica.
- O rastreio aparece no admin ("envios"), no link de acompanhamento e na conta do cliente.
- Autenticação OAuth2 da conta da loja, com o token guardado criptografado.

### 8.3 NF-e (mundo Loja) **[decisão]**
- A emissão usa a **biblioteca java-nfe** (`github.com/Samuel-Oliveira/Java_NFe`, MIT, `br.com.swconsultoria:java-nfe`). Ela é gratuita e está ativa: a versão 4.3.3 é de 08/12/2026 e cobre a NT 2025.002-RTC v1.60, os eventos da NT 2026.011, o IBS/CBS e o DANFE no layout novo.
- **Risco a validar primeiro:** a biblioteca compila para Java 8 e usa o JAXB `javax.xml.bind` 2.3 (`com.sun.xml.bind`), enquanto o Spring Boot 4 é Jakarta. O **primeiro card do módulo fiscal é um spike** para emitir uma nota em homologação com a biblioteca rodando dentro do backend (Java 25 + Boot 4), confirmando que não há conflito de dependências. Se houver, as alternativas na ordem são: (1) isolar dependências ou ajustar versões; (2) rodar o emissor como processo separado no mesmo compose. A segunda opção precisaria de uma nova conversa com o mantenedor.
- **Regime tributário:** antes de construir o módulo, levantar com o contador da loja o regime tributário (Simples, Presumido ou Real) e se ela é contribuinte de IPI. Isso define se basta preencher campos fixos por produto ou se é preciso calcular por estado de destino (CFOP, ICMS, DIFAL), e se o IPI soma ao total do pedido.
- **Certificado A1:** o `.pfx` e a senha ficam no gerenciador de segredos e chegam como arquivo e variável de ambiente montados no container. Nunca vão para o repositório nem ficam em texto puro no banco.
- **Ambientes:** desenvolvimento e testes usam a homologação da Sefaz (notas sem valor fiscal).
- **Série própria:** as notas da Loja usam uma **série diferente** da usada pelo Faturador do ML no mesmo CNPJ, para evitar números duplicados.
- **Fluxo:** emissão (manual pelo admin, com opção configurável de emitir automaticamente quando o pagamento é aprovado **[proposta]**), contingência e reprocessamento via fila (§9), cancelamento, CC-e e DANFE em PDF enviado ao cliente por e-mail. O XML e o DANFE ficam no armazenamento **privado**. O prazo de guarda segue a legislação fiscal (5 anos).
- A interface `FiscalIssuer` permite ligar um provedor diferente, como uma API de terceiros. O módulo pode ficar desligado: a loja emite as notas por fora (contador, ERP) até ligá-lo.

### 8.4 SEO e descoberta (storefront)
- Renderização no servidor (Next.js), URLs canônicas e Open Graph.
- Dados estruturados schema.org (`Product`, `Offer`, `AggregateRating`, `BreadcrumbList`) em JSON-LD.
- `sitemap.xml` gerado a partir do catálogo e do blog, além de `robots.txt`.
- **Redirecionamentos 301 [decisão]:** a lista "caminho antigo → novo" é mantida no admin e exposta por um endpoint público. O storefront de referência aplica a lista num middleware, com cache, e fronts próprios de cada loja consomem o mesmo endpoint. Ao migrar de outra plataforma, a loja usa o sitemap antigo para montar a lista antes de trocar o DNS.
- Uma rota dedicada a agentes ou crawlers fica para o futuro (§2), mas os dados estruturados já servem a buscadores e agentes desde o início.

### 8.5 Armazenamento de arquivos **[decisão: R2]**
- A porta de infraestrutura `ObjectStorage` tem duas implementações: `local` (disco, servido pelo backend em `/media`, para desenvolvimento) e `s3` (R2 em produção; funciona com qualquer serviço compatível com S3).
- Há dois espaços. O **público** guarda mídia pública (imagens de produto, banner e blog e, futuramente, vídeos), servida pelo subdomínio da CDN, ex.: `img.<dominio>`. O **privado** guarda XML, DANFE e comprovantes de devolução, acessíveis só por URL assinada e temporária.
- **Processamento de mídia:** a persistência (`ObjectStorage`) fica separada dos pipelines de processamento e upload (`MediaProcessor` + `MediaAssetUploader`), para que novos tipos de mídia (como vídeo) entrem como novos pipelines sem alterar o fluxo de imagens.
- **Imagens:** no upload, o backend valida o tipo real do arquivo e o tamanho, **re-encoda** a imagem (o que remove metadados EXIF e neutraliza arquivos maliciosos) e gera os tamanhos `thumb`, `card` e `zoom`. A biblioteca e o formato de saída ficam **[a cargo do builder]**, com a condição de não exigir serviço externo pago.
- Testes de integração do adaptador S3 usam um emulador S3 em container (Testcontainers). Evitar o MinIO, que não publica mais imagens oficiais desde out/2025.

### 8.6 E-mail
- E-mails transacionais: código de acesso do cliente, pedido recebido (com o link de acompanhamento), pagamento aprovado, NF-e emitida, pedido enviado (com rastreio) e pedido entregue.
- O envio fica atrás da interface `EmailSender`, com dois adaptadores:
  - **SMTP genérico** (Spring Mail): é o padrão e, em desenvolvimento, entrega no **Mailpit** do compose, sem conta externa;
  - **Resend** (API HTTP): o provedor de produção, ligado por configuração. Usa chave de idempotência por envio e recebe pelo webhook do Resend (assinatura verificada) os eventos de entrega, bounce e reclamação, que atualizam o `EmailLog`.
- Quem usa outro provedor configura o adaptador SMTP, sem código novo.
- Cada envio gera um registro (`EmailLog`), visível no admin ("e-mails enviados"), com status, erro e opção de reenviar.

## 9. Processamento em segundo plano **[decisão]**
- Não há broker (RabbitMQ/Kafka). A comunicação assíncrona entre módulos usa **eventos do Spring Modulith** com o **Event Publication Registry** persistido no Postgres. Eventos cujo processamento falhou são reprocessados.
- Usos: e-mails, emissão de NF-e (inclusive quando a Sefaz está fora), processamento de webhooks, sincronização com o ML e expiração de reservas de estoque (tarefa agendada).
- Webhooks: o endpoint valida, grava o aviso, responde rápido e processa de forma assíncrona e idempotente.

## 10. Segurança

**[decisão]** A segurança tem seção própria e o marco de produção termina com uma **auditoria usando a skill `cloudflare/security-audit-skill`** (MIT).

- **Integridade de valores:** preço, desconto, frete e total são sempre recalculados no servidor. O cliente só envia IDs e quantidades.
- **Estoque sob concorrência:** a baixa e a reserva são atômicas (update condicional "estoque ≥ quantidade" via QueryDSL ou lock otimista com `@Version`). Não pode haver venda acima do estoque.
- **Webhooks:** assinatura validada (Mercado Pago, Melhor Envio), confirmação consultando a API do provedor (inclusive o ML), idempotência pelo id do evento e rotas de webhook fora do desafio anti-bot da Cloudflare.
- **Idempotência na criação de pedido:** clique duplo ou repetição da requisição não gera dois pedidos.
- **Autenticação [proposta]:** sessões no servidor (Spring Session JDBC no Postgres) com cookie `HttpOnly`, `Secure` e `SameSite=Lax`, proteção CSRF e cookies separados para admin e cliente. Escolhida em vez de JWT porque o logout e o bloqueio têm efeito imediato e nenhum token fica acessível ao JavaScript. Fronts próprios de lojas devem rodar no mesmo domínio, atrás do mesmo proxy, para que o cookie funcione sem CORS.
- **Admin:** 2FA (TOTP) obrigatório, hierarquia de papéis (`ADMIN > MANAGER > OPERATOR`) com módulos atribuíveis por usuário (`admin_user_module`) e delegação anti-escalação, bloqueio progressivo após tentativas de login e **auditoria** de toda ação administrativa.
- **Autorização:** checagem de propriedade em todo recurso do cliente (um cliente não acessa o pedido de outro) e segurança por método nos services.
- **Entrada e saída:** Bean Validation em todos os DTOs. Rich text (descrições, blog) passa por sanitizador de HTML no backend contra XSS armazenado. Uploads são validados e re-encodados (§8.5).
- **Segredos:** no desenvolvimento ficam no Infisical, com `.env.example` versionado só com os nomes. Tokens de integração gravados no banco (ex.: refresh tokens do ML e do Melhor Envio) são **criptografados** com chave vinda do ambiente. O certificado A1 segue a §8.3.
- **Infraestrutura (Cloudflare + VPS) [decisão]:**
  1. O firewall da VPS só aceita as portas 80 e 443 vindas dos IPs da Cloudflare, e o SSL fica em *Full (strict)* com certificado de origem no Nginx.
  2. O IP real do cliente vem do cabeçalho `CF-Connecting-IP` (Nginx `real_ip`), e o Spring confia nos cabeçalhos de proxy.
  3. As rotas de webhook ficam fora do desafio anti-bot, protegidas pela validação de assinatura.
- **Limite de requisições:** no Nginx (`limit_req`) para login, cadastro, checkout e cotação de frete, além do bloqueio por tentativas no login da aplicação.
- **Cabeçalhos de segurança:** HSTS, CSP, `X-Content-Type-Options` e `Referrer-Policy`.
- **Dependências:** Dependabot no GitHub para Maven, npm e Docker.
- **LGPD:** consentimento para e-mail de marketing; exportação e exclusão de dados a pedido, com anonimização do cliente mas mantendo os documentos fiscais pelo prazo legal.
- **Backups:** `pg_dump` diário enviado para um bucket R2 privado, com retenção definida e teste de restauração documentado.

## 11. Infraestrutura

### 11.1 Desenvolvimento local
- `mise install` instala Java 25 e Node nas versões fixadas.
- `docker compose up postgres mailpit` sobe Postgres e Mailpit; `docker compose up` sobe também o backend. Os apps rodam pela IDE, por `./mvnw spring-boot:run` e por `yarn dev`, ou como containers num perfil do compose.
- O desenvolvimento funciona **sem nenhuma conta externa**: armazenamento local, e-mail no Mailpit e integrações desligadas por padrão. Para testar uma integração, o desenvolvedor usa credenciais de sandbox (Mercado Pago de teste, usuários de teste do ML, sandbox do Melhor Envio, homologação da Sefaz) injetadas pelo Infisical (`infisical run -- ...`).

### 11.2 Produção (deploy de referência) **[decisão]**
- VPS com `infra/compose.prod.yml`: Nginx, backend, storefront (Node), admin (estático servido pelo Nginx), Postgres e um job de backup.
- Uma loja com front próprio usa um arquivo de override do compose que troca o container do storefront de referência pelo dela, mantendo-o atrás do mesmo Nginx e no mesmo domínio.
- Cloudflare: DNS com proxy, WAF gratuito, regras da §10, R2 na mesma conta e imagens no subdomínio.
- **Roteamento [proposta]:** tudo sob o domínio da loja, com `/api` encaminhado ao backend pelo Nginx e o admin num subdomínio (ex.: `admin.<dominio>`). Isso evita problemas de CORS e de cookies entre domínios.
- **Observabilidade mínima [proposta]:** logs estruturados (JSON), health checks do Actuator e um monitor de disponibilidade externo e gratuito. Uma stack de observabilidade completa fica fora do escopo.
- **Checklist de go-live** (em `docs/<idioma>/deploy.md`): DNS apontado para a VPS, lista de redirecionamentos 301 preenchida (se houver migração), auditoria de segurança concluída, backups testados, e dumps de plataformas antigas guardados criptografados e com acesso restrito (LGPD).

## 12. API e contrato
- REST/JSON, com prefixos separados: `/api/store/**` (público e cliente), `/api/admin/**` (admin) e `/api/webhooks/**`.
- O OpenAPI é gerado pelo springdoc a partir dos controllers e DTOs.
- **[proposta]** Cliente TypeScript gerado com `openapi-typescript` + `openapi-fetch` no pacote `packages/api-client`. É leve e funciona tanto nos componentes de servidor do Next.js quanto no Vite.
- O CI regenera o cliente e **falha se ele estiver desatualizado** em relação ao backend. Assim, uma mudança que quebra o contrato quebra o build do front no mesmo PR.
- Fronts próprios de lojas, em repositórios separados, consomem o mesmo contrato. A forma de publicação do cliente para eles (pacote npm ou spec versionado) fica **[a cargo do builder]**.

## 13. Qualidade, testes e convenções
- **Backend:**
  - testes unitários (JUnit 5, Mockito);
  - testes de integração com **Testcontainers** (Postgres real);
  - teste do Spring Modulith (`verify()`);
  - integrações externas simuladas com WireMock no CI;
  - teste de regressão para todo bug corrigido.
- **Front:** Vitest nos componentes e utilitários, checagem de tipos e lint.
- **E2E:** Playwright headless sobre o compose, cobrindo os fluxos principais (navegar → carrinho → checkout → pagamento de teste → pedido no admin), com análise das requisições de rede.
- **CI (GitHub Actions):** build e testes do backend, verificação do Modulith, build, tipos e lint dos fronts, checagem do cliente gerado e E2E.
- Nenhum card é considerado concluído sem build e testes passando.
- **Git:**
  - branches `feature/<ID-do-Linear>-descricao` (o Linear vincula automaticamente);
  - commits no formato `feature(escopoEmCamelCase): Título objetivo`, sem descrição longa;
  - **testes em commit separado** do código de produção.

## 14. Fases de entrega

Cada fase vira uma *milestone* do projeto `open-commerce` no Linear, e os cards saem do plano de implementação.

### 14.1 Marco 1: MVP (loja própria vendendo) **[decisão]**

| Fase | Conteúdo |
|---|---|
| **F0 Fundação** | Monorepo, `mise.toml`, Maven Wrapper, esqueleto Spring Boot 4 com os módulos vazios e o teste do Modulith, Flyway, QueryDSL (fork) configurado, Envers, springdoc + geração do cliente TS, workspaces Yarn com admin e storefront vazios, compose de dev, CI, `docs/<idioma>/architecture.md`, `docs/<idioma>/layers.md`, `.env.example`, Infisical. **Spike primeiro:** QueryDSL fork + Hibernate 7 + Java 25 (plano B na §3). |
| **F1 Identidade** | Usuários admin, papéis, login com sessão, 2FA, auditoria básica; casca do admin com o seletor de mundo. |
| **F2 Catálogo (Loja)** | Categorias, produtos, variações, imagens (armazenamento local e R2), estoque com movimentos, integridade (§7.2.1), histórico (§7.5), SEO; telas do admin; API pública; storefront com listagem e página de produto (SSR, JSON-LD, sitemap). Os campos fiscais existem, mas são opcionais. |
| **F3 Cliente, carrinho e checkout** | Checkout sem senha (§7.2), PF/PJ, endereços, carrinho, cotação de frete (Melhor Envio), cupons, criação de pedido com reserva de estoque. |
| **F4 Pagamento** | Mercado Pago com PIX e cartão, webhooks, máquina de estados e linha do tempo do pedido, acompanhamento pelo cliente (link e conta). |
| **F5 Envio e e-mails** | Código de rastreio informado no admin (§8.2), e-mails transacionais, tela de e-mails enviados. |
| **F7 Conteúdo** | Banners, blog, redirecionamentos 301. |
| **F9 Produção** | Compose de produção (com suporte a override de front próprio), Nginx, Cloudflare, hardening da VPS, backups, observabilidade mínima, **auditoria de segurança**, `docs/<idioma>/deploy.md` com o checklist de go-live. |

O storefront de referência é construído **primeiro** **[decisão]**, ao longo de F2 a F5, e serve de base para fronts próprios de lojas.

### 14.2 Marco 2: depois do MVP (nesta ordem; antecipar se sobrar tempo)
1. Etiqueta automática e rastreio automático do Melhor Envio.
2. Ação de devolução (§7.3). Até lá, os estornos são feitos pelo painel do Mercado Pago.
3. Importação em massa por planilha (CSV padronizado de produtos e variações).
4. Avaliações com moderação.
5. **F6 Fiscal:** NF-e com java-nfe, começando pelo spike de compatibilidade e pelo levantamento do regime tributário (§8.3).
6. **F8 Mundo Mercado Livre.**

### 14.3 Futuro (fora do escopo)
Cache (Redis/Valkey), Shopee e TikTok, rota para agentes e crawlers, regras de atacado, boleto.

**Preparação para o cache futuro [proposta]:** as leituras do catálogo passam pelos services e não acessam o repository diretamente de fora do módulo. Assim, o `@Cacheable` (Spring Cache) entra depois sem mudar quem consome.

## 15. O que fica a cargo do builder
- Como implementar cada card: estrutura de código, nomes, bibliotecas dentro da stack, testes e ordem de trabalho, com as escolhas explicadas no PR.
- A modelagem de dados (card F0-12), respeitando as regras da §7.2.1.
- Pacote base Java, nomes exatos de classes, endpoints e estados (respeitando este documento).
- Versões exatas das dependências. Usar as estáveis mais recentes compatíveis com o Boot 4 e conferir a compatibilidade de MapStruct, springdoc e do fork do QueryDSL.
- A estratégia de ID das entidades, desde que os identificadores expostos em URLs públicas não sejam sequenciais nem fáceis de adivinhar.
- A biblioteca e o formato de saída das imagens (§8.5).
- O detalhe da API do Mercado Pago (§8.1) e dos endpoints do ML e do Melhor Envio, seguindo a documentação oficial atual.
- O layout visual do admin e do storefront de referência: limpo, funcional e reaproveitando componentes.
- A escolha do emulador S3 para os testes de integração.

## 16. Registro de decisões

| # | Decisão | Origem |
|---|---|---|
| 1 | Lojas usam o mesmo core, sem fork; customização por configuração, extensões e front | mantenedor |
| 2 | Java 25, Spring Boot 4, Maven, PostgreSQL | mantenedor |
| 3 | Spring Data JPA + QueryDSL (fork); sem SQL nativo nem JPQL em string; Flyway + validate | mantenedor, sobre proposta |
| 4 | R2 para arquivos, sem Cloudinary; disco local no desenvolvimento | mantenedor |
| 5 | Storefront Next.js; admin Vite + React + Tailwind; cliente gerado do OpenAPI | mantenedor |
| 6 | Mundos separados por canal, sem vínculo de produto ou estoque (o estoque está em revisão no F0-12) | mantenedor |
| 7 | Mundo ML: dados buscados ao abrir a tela, mais webhooks e cópia local dos pedidos | mantenedor + proposta aceita |
| 8 | "Copiar para o ML" e canais como módulos plugáveis | proposta aceita |
| 9 | Clientes PF e PJ desde o início; regras de atacado fora | mantenedor |
| 10 | NF-e da Loja via java-nfe; NF-e do ML via Faturador do ML | mantenedor |
| 11 | Frete pelo Melhor Envio | mantenedor |
| 12 | Redirecionamentos 301 gerenciados no admin, para migração de plataforma | mantenedor |
| 13 | Deploy de referência: VPS + Compose + Nginx + Cloudflare, com os três cuidados da §10 | mantenedor |
| 14 | Storefront de referência construído primeiro; fronts próprios de lojas partem dele e consomem a mesma API | mantenedor |
| 15 | Monólito modular (A), monorepo, eventos no Postgres, integrações por interface, código em inglês | mantenedor, sobre proposta |
| 16 | Segredos no Infisical; auditoria de segurança com a skill da Cloudflare | mantenedor |
| 17 | Checkout embutido do Mercado Pago, sessão em vez de JWT, MapStruct, `openapi-fetch`, reserva de estoque com prazo, roteamento `/api` e subdomínio do admin, checkout e login do cliente sem senha (código por e-mail), desconto configurável por meio de pagamento, Criteria API como plano B do QueryDSL | proposta do planejador (sugestões; a reserva de estoque está em revisão no F0-12) |
| 18 | Integridade: nada com histórico é apagado (soft delete), FKs `RESTRICT`, restrições no banco, categoria principal obrigatória | mantenedor |
| 19 | Histórico append-only + Envers + eventos entre módulos; sem event sourcing completo | mantenedor pediu o histórico; o mecanismo é proposta aceita |
| 20 | Devolução solicitada fora do sistema; estorno só com comprovante de postagem ou produto recebido | mantenedor |
| 21 | Escopo do MVP conforme a §14.1: cupom dentro; boleto e NF-e depois | mantenedor |
| 22 | Sem produtos personalizados ou sob encomenda; importação em massa por planilha depois do MVP | mantenedor |
| 23 | O último administrador ativo (`ADMIN`) não pode ser desativado nem ter o papel trocado; o frete aparece só no checkout; o admin pode cancelar pedido já pago, sempre com estorno (o pedido vai para `REFUNDED`, nunca direto para `CANCELED`) | mantenedor |
| 24 | Hierarquia estrita do admin `ADMIN > MANAGER > OPERATOR` (removendo o papel redundante `OWNER`) com módulos atribuíveis por usuário (`admin_user_module`) para `MANAGER` e `OPERATOR`; `ADMIN` tem todos os módulos implicitamente e gerencia qualquer papel; `MANAGER` gerencia apenas `OPERATOR` e não pode conceder módulos que não possui | mantenedor |
