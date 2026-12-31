import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import NotFound from "../app/not-found";
import type {
  StoreCategoryNode,
  StoreProductImage,
  StoreProductSummary,
  StoreProductVariant,
} from "../lib/catalogTypes";
import { Breadcrumbs } from "./Breadcrumbs";
import { CatalogToolbar } from "./CatalogToolbar";
import { JsonLd } from "./JsonLd";
import { Pagination } from "./Pagination";
import { ProductCard } from "./ProductCard";
import { ProductGallery } from "./ProductGallery";
import { ProductGrid } from "./ProductGrid";
import { ProductVariantSelector } from "./ProductVariantSelector";
import { StoreFooter } from "./StoreFooter";
import { StoreHeader } from "./StoreHeader";

const categories: StoreCategoryNode[] = [
  {
    id: "cat-1",
    name: "Roupas",
    slug: "roupas",
    children: [
      {
        id: "cat-2",
        name: "Camisetas",
        slug: "camisetas",
        children: [],
      },
    ],
  },
];

const sampleProduct: StoreProductSummary = {
  id: "prod-1",
  name: "Camiseta Algodão",
  slug: "camiseta-algodao",
  mainCategory: { id: "cat-2", name: "Camisetas", slug: "camisetas" },
  primaryImage: {
    id: "img-1",
    urls: {
      thumb: "/media/products/1/cover_thumb.jpg",
      card: "/media/products/1/cover_card.jpg",
      zoom: "/media/products/1/cover_zoom.jpg",
    },
    displayOrder: 0,
    altText: "Camiseta Algodão frente",
  },
  minPrice: 79.9,
  maxPrice: 79.9,
  compareAtPrice: 99.9,
  inStock: true,
};

afterEach(cleanup);

describe("Storefront catalog components", () => {
  it("renders StoreHeader with home link, search form, and category links", () => {
    render(
      <StoreHeader
        storeName="Loja Demo"
        categories={categories}
        initialSearch="camiseta"
      />,
    );

    expect(screen.getByRole("link", { name: "Loja Demo" })).toHaveAttribute(
      "href",
      "/",
    );
    expect(screen.getByRole("search")).toHaveAttribute("action", "/busca");
    expect(screen.getByRole("searchbox")).toHaveValue("camiseta");
    expect(screen.getByRole("link", { name: "Todos os produtos" })).toHaveAttribute(
      "href",
      "/busca",
    );
    expect(screen.getByRole("link", { name: "Roupas" })).toHaveAttribute(
      "href",
      "/categorias/roupas",
    );
  });

  it("renders StoreFooter with store name, year, and catalog link", () => {
    render(<StoreFooter storeName="Loja Demo" year={2026} />);

    expect(screen.getByText("© 2026 Loja Demo. Todos os direitos reservados.")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Catálogo" })).toHaveAttribute(
      "href",
      "/busca",
    );
  });

  it("renders Breadcrumbs with links and aria-current on the last item", () => {
    render(
      <Breadcrumbs
        items={[
          { label: "Início", href: "/" },
          { label: "Camisetas", href: "/categorias/camisetas" },
          { label: "Camiseta Algodão" },
        ]}
      />,
    );

    expect(screen.getByRole("link", { name: "Início" })).toHaveAttribute("href", "/");
    expect(screen.getByRole("link", { name: "Camisetas" })).toHaveAttribute(
      "href",
      "/categorias/camisetas",
    );
    expect(screen.getByText("Camiseta Algodão")).toHaveAttribute(
      "aria-current",
      "page",
    );
  });

  it("renders ProductCard with compareAtPrice and out-of-stock badge when unavailable", () => {
    const { rerender } = render(<ProductCard product={sampleProduct} />);

    expect(screen.getByRole("link")).toHaveAttribute(
      "href",
      "/produtos/camiseta-algodao",
    );
    expect(screen.getByText(/R\$\s*99,90/)).toBeInTheDocument();
    expect(screen.getByText(/R\$\s*79,90/)).toBeInTheDocument();
    expect(screen.queryByText("Indisponível")).not.toBeInTheDocument();

    rerender(
      <ProductCard
        product={{
          ...sampleProduct,
          primaryImage: null,
          compareAtPrice: null,
          inStock: false,
        }}
      />,
    );

    expect(screen.getByText("Sem imagem")).toBeInTheDocument();
    expect(screen.getByText("Indisponível")).toBeInTheDocument();
  });

  it("renders ProductGrid items and empty state", () => {
    const { rerender } = render(<ProductGrid products={[sampleProduct]} />);
    expect(screen.getByText("Camiseta Algodão")).toBeInTheDocument();

    rerender(<ProductGrid products={[]} />);
    expect(screen.getByText("Nenhum produto encontrado")).toBeInTheDocument();
  });

  it("renders CatalogToolbar with total count, flattened categories, and inStock checkbox", () => {
    render(
      <CatalogToolbar
        basePath="/busca"
        state={{
          search: "algodao",
          category: "camisetas",
          inStock: true,
          sort: "PRICE_ASC",
          page: 1,
        }}
        totalItems={12}
        categories={categories}
      />,
    );

    expect(screen.getByText("12 produtos")).toBeInTheDocument();
    expect(screen.getByLabelText("Categoria")).toHaveValue("camisetas");
    expect(screen.getByRole("option", { name: "— Camisetas" })).toBeInTheDocument();
    expect(screen.getByLabelText("Apenas com estoque")).toBeChecked();
    expect(screen.getByLabelText("Ordenar por")).toHaveValue("PRICE_ASC");
    expect(screen.getByRole("link", { name: "Limpar" })).toHaveAttribute(
      "href",
      "/busca",
    );
  });

  it("resets CatalogToolbar form fields when filter state clears on soft navigation", () => {
    const { rerender } = render(
      <CatalogToolbar
        basePath="/busca"
        state={{
          search: "algodao",
          minPrice: 50,
          inStock: true,
          sort: "PRICE_ASC",
          page: 1,
        }}
        totalItems={5}
        categories={categories}
      />,
    );

    expect(screen.getByLabelText("Buscar")).toHaveValue("algodao");
    expect(screen.getByLabelText("Preço mínimo (R$)")).toHaveValue(50);
    expect(screen.getByLabelText("Apenas com estoque")).toBeChecked();
    expect(screen.getByLabelText("Ordenar por")).toHaveValue("PRICE_ASC");

    rerender(
      <CatalogToolbar
        basePath="/busca"
        state={{ sort: "NEWEST", page: 1 }}
        totalItems={20}
        categories={categories}
      />,
    );

    expect(screen.getByLabelText("Buscar")).toHaveValue("");
    expect(screen.getByLabelText("Preço mínimo (R$)")).toHaveValue(null);
    expect(screen.getByLabelText("Apenas com estoque")).not.toBeChecked();
    expect(screen.getByLabelText("Ordenar por")).toHaveValue("NEWEST");
  });

  it("renders Pagination only when totalPages > 1 and preserves active filters", () => {
    const { rerender, container } = render(
      <Pagination
        basePath="/busca"
        state={{ sort: "NEWEST", page: 1 }}
        totalPages={1}
      />,
    );
    expect(container.firstChild).toBeNull();

    rerender(
      <Pagination
        basePath="/busca"
        state={{
          category: "camisetas",
          inStock: true,
          sort: "PRICE_ASC",
          page: 2,
        }}
        totalPages={3}
      />,
    );

    expect(screen.getByRole("link", { name: "2" })).toHaveAttribute(
      "aria-current",
      "page",
    );
    expect(screen.getByRole("link", { name: "Anterior" })).toHaveAttribute(
      "href",
      "/busca?category=camisetas&inStock=true&sort=PRICE_ASC",
    );
    expect(screen.getByRole("link", { name: "Próxima" })).toHaveAttribute(
      "href",
      "/busca?category=camisetas&inStock=true&sort=PRICE_ASC&page=3",
    );
  });

  it("switches ProductGallery active image when clicking a thumbnail and handles empty list", () => {
    const images: StoreProductImage[] = [
      {
        id: "img-1",
        urls: {
          thumb: "/media/1_thumb.jpg",
          card: "/media/1_card.jpg",
          zoom: "/media/1_zoom.jpg",
        },
        displayOrder: 0,
        altText: "Foto 1",
      },
      {
        id: "img-2",
        urls: {
          thumb: "/media/2_thumb.jpg",
          card: "/media/2_card.jpg",
          zoom: "/media/2_zoom.jpg",
        },
        displayOrder: 1,
        altText: "Foto 2",
      },
    ];

    const { rerender } = render(
      <ProductGallery images={images} productName="Produto Teste" />,
    );

    expect(screen.getAllByRole("img")[0]).toHaveAttribute("src", "/media/1_zoom.jpg");
    fireEvent.click(screen.getByRole("button", { name: "Ver imagem 2 de 2" }));
    expect(screen.getAllByRole("img")[0]).toHaveAttribute("src", "/media/2_zoom.jpg");

    rerender(<ProductGallery images={[]} productName="Produto Teste" />);
    expect(screen.getByText("Sem imagem")).toBeInTheDocument();
  });

  it("switches ProductVariantSelector variant and updates price, SKU, and compareAtPrice", () => {
    const variants: StoreProductVariant[] = [
      {
        id: "var-p",
        sku: "CAM-P",
        optionValues: { Cor: "Preta", Tamanho: "P" },
        price: 79.9,
        compareAtPrice: 99.9,
        inStock: true,
      },
      {
        id: "var-g",
        sku: "CAM-G",
        optionValues: { Cor: "Preta", Tamanho: "G" },
        price: 89.9,
        compareAtPrice: null,
        inStock: false,
      },
    ];

    render(<ProductVariantSelector variants={variants} />);

    expect(screen.getByText("SKU: CAM-P")).toBeInTheDocument();
    expect(screen.getByText(/R\$\s*99,90/)).toBeInTheDocument();
    expect(screen.getByText("Em estoque")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "G" }));

    expect(screen.getByText("SKU: CAM-G")).toBeInTheDocument();
    expect(screen.getByText(/R\$\s*89,90/)).toBeInTheDocument();
    expect(screen.queryByText(/R\$\s*99,90/)).not.toBeInTheDocument();
    expect(screen.getByText("Indisponível")).toBeInTheDocument();
  });

  it("renders JsonLd script tag with escaped < characters", () => {
    const { container } = render(
      <JsonLd data={{ "@type": "Product", name: "</script><b>Test</b>" }} />,
    );

    const script = container.querySelector('script[type="application/ld+json"]');
    expect(script).not.toBeNull();
    expect(script?.innerHTML).not.toContain("</script>");
    expect(script?.innerHTML).toContain("\\u003c/script>");
  });

  it("renders NotFound page with 404 heading and navigation links", () => {
    render(<NotFound />);

    expect(
      screen.getByRole("heading", { level: 1, name: "Página não encontrada" }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole("link", { name: "Voltar para a página inicial" }),
    ).toHaveAttribute("href", "/");
    expect(screen.getByRole("link", { name: "Ver catálogo" })).toHaveAttribute(
      "href",
      "/busca",
    );
  });
});
