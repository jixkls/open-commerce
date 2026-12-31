import type { components } from "@open-commerce/api-client";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { ProductsPage } from "./ProductsPage";

type Product = components["schemas"]["AdminProductResponse"];

const category = { id: "cat-1", name: "Roupas", slug: "roupas", displayOrder: 0, active: true, version: 0 };
const extraCategory = { id: "cat-2", name: "Promoções", slug: "promocoes", displayOrder: 1, active: true, version: 0 };

const draftProduct = {
  id: "prod-1",
  mainCategoryId: "cat-1",
  extraCategoryIds: ["cat-2"],
  name: "Camiseta Básica",
  slug: "camiseta-basica",
  descriptionHtml: "<p>Algodão</p>",
  status: "DRAFT" as const,
  version: 0,
  createdAt: "2026-12-28T10:00:00Z",
  updatedAt: "2026-12-28T10:00:00Z",
  variants: [],
  images: [],
  missingActivationRequirements: ["MISSING_ACTIVE_VARIANT", "MISSING_IMAGE"],
};

const summary = {
  id: "prod-1",
  name: "Camiseta Básica",
  slug: "camiseta-basica",
  status: "DRAFT" as const,
  mainCategoryId: "cat-1",
  mainCategoryName: "Roupas",
  variantCount: 0,
  activeVariantCount: 0,
  version: 0,
  updatedAt: "2026-12-28T10:00:00Z",
};

function pageOf(items = [summary]) {
  return { items, page: 0, size: 20, totalItems: items.length, totalPages: items.length ? 1 : 0 };
}

describe("ProductsPage", () => {
  afterEach(() => vi.unstubAllGlobals());

  it("renders list, filters by search, status and category, and handles empty and retry states", async () => {
    let calls = 0;
    const requestedUrls: string[] = [];
    vi.stubGlobal("fetch", vi.fn((request: Request) => {
      const url = new URL(request.url);
      requestedUrls.push(url.pathname + url.search);
      if (url.pathname === "/api/admin/categories") return Promise.resolve(Response.json([category, extraCategory]));
      calls += 1;
      if (calls === 1) return Promise.resolve(new Response(null, { status: 500 }));
      if (url.searchParams.get("search") === "nada") return Promise.resolve(Response.json(pageOf([])));
      return Promise.resolve(Response.json(pageOf()));
    }));

    render(<ProductsPage />);
    expect(await screen.findByRole("alert")).toHaveTextContent("Não foi possível carregar os produtos.");
    fireEvent.click(screen.getByRole("button", { name: "Tentar novamente" }));

    expect(await screen.findByText("Camiseta Básica")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Buscar produtos"), { target: { value: "nada" } });
    expect(await screen.findByRole("status")).toHaveTextContent("Nenhum produto encontrado.");

    fireEvent.click(screen.getByRole("button", { name: "À venda" }));
    fireEvent.change(screen.getByLabelText("Filtrar por categoria"), { target: { value: "cat-2" } });

    await waitFor(() => {
      expect(requestedUrls.some((u) => u.includes("status=ACTIVE") && u.includes("categoryId=cat-2"))).toBe(true);
    });
  });

  it("creates a draft product with auto slug, extra category, fiscal fields and Google preview", async () => {
    const createCalls: unknown[] = [];
    vi.stubGlobal("fetch", vi.fn(async (request: Request) => {
      const url = new URL(request.url);
      if (url.pathname === "/api/admin/categories") return Response.json([category, extraCategory]);
      if (url.pathname === "/api/admin/products" && request.method === "GET") return Response.json(pageOf([]));
      if (url.pathname === "/api/admin/products" && request.method === "POST") {
        createCalls.push(await request.json());
        return Response.json(draftProduct, { status: 201 });
      }
      if (url.pathname.endsWith("/history")) return Response.json([]);
      return new Response(null, { status: 404 });
    }));

    render(<ProductsPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Novo produto" }));

    fireEvent.change(screen.getByLabelText("Nome"), { target: { value: "Calça Jeans Azul" } });
    expect(screen.getByLabelText(/Slug/)).toHaveValue("calca-jeans-azul");
    fireEvent.change(screen.getByLabelText("Categoria principal"), { target: { value: "cat-1" } });
    fireEvent.click(screen.getByLabelText("Promoções"));
    fireEvent.change(screen.getByLabelText("NCM"), { target: { value: "62034200" } });

    const preview = screen.getByLabelText("Prévia no Google");
    expect(within(preview).getByText("Calça Jeans Azul")).toBeInTheDocument();
    expect(within(preview).getByText("sualoja.com.br › produto › calca-jeans-azul")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Criar rascunho" }));

    expect(await screen.findByText("Falta para colocar à venda:")).toBeInTheDocument();
    expect(createCalls[0]).toMatchObject({
      mainCategoryId: "cat-1",
      extraCategoryIds: ["cat-2"],
      name: "Calça Jeans Azul",
      slug: "calca-jeans-azul",
      ncm: "62034200",
    });
  });

  it("manages variants, images upload/reorder, activation requirements error, archive and history", async () => {
    const img1 = {
      id: "img-1",
      storageKey: "products/prod-1/a",
      urls: { thumb: "/media/a_t.jpg", card: "/media/a_c.jpg", zoom: "/media/a_z.jpg" },
      displayOrder: 0,
      altText: "Frente",
      version: 0,
    };
    const img2 = {
      id: "img-2",
      storageKey: "products/prod-1/b",
      urls: { thumb: "/media/b_t.jpg", card: "/media/b_c.jpg", zoom: "/media/b_z.jpg" },
      displayOrder: 1,
      altText: "Costas",
      version: 0,
    };
    const variant = {
      id: "var-1",
      productId: "prod-1",
      sku: "CAM-M",
      optionValues: { Tamanho: "M" },
      price: 79.9,
      weightGrams: 250,
      heightCm: 5,
      widthCm: 20,
      lengthCm: 30,
      active: true,
      version: 0,
    };

    let current: Product = { ...draftProduct };
    let uploadedAltText: string | null = null;
    let uploadedFile: string | Blob | undefined;
    let reorderBody: unknown;
    const appendSpy = vi.spyOn(FormData.prototype, "append").mockImplementation((
      name: string,
      value: string | Blob,
    ) => {
      if (name === "file") uploadedFile = value;
    });

    vi.stubGlobal("fetch", vi.fn(async (request: Request) => {
      const url = new URL(request.url);
      if (url.pathname === "/api/admin/categories") return Response.json([category]);
      if (url.pathname === "/api/admin/products" && request.method === "GET") return Response.json(pageOf());
      if (url.pathname === "/api/admin/products/prod-1" && request.method === "GET") return Response.json(current);
      if (url.pathname === "/api/admin/products/prod-1/status" && request.method === "PATCH") {
        const body = await request.json() as { status: "ACTIVE" | "ARCHIVED" };
        if (body.status === "ACTIVE" && current.missingActivationRequirements.length > 0) {
          return Response.json(
            {
              type: "https://open-commerce.dev/problems/product-activation-requirements",
              missingRequirements: current.missingActivationRequirements,
            },
            { status: 422 },
          );
        }
        current = { ...current, status: body.status, version: current.version + 1 };
        return Response.json(current);
      }
      if (url.pathname === "/api/admin/products/prod-1/variants" && request.method === "POST") {
        current = { ...current, variants: [variant], missingActivationRequirements: ["MISSING_IMAGE"] };
        return Response.json(variant, { status: 201 });
      }
      if (url.pathname === "/api/admin/products/prod-1/images" && request.method === "POST") {
        uploadedAltText = url.searchParams.get("altText");
        current = { ...current, images: [img1, img2], missingActivationRequirements: [] };
        return Response.json(img1, { status: 201 });
      }
      if (url.pathname === "/api/admin/products/prod-1/images/order" && request.method === "PUT") {
        reorderBody = await request.json();
        current = { ...current, images: [img2, img1] };
        return Response.json([img2, img1]);
      }
      if (url.pathname.endsWith("/history")) {
        return Response.json([{
          revision: 1,
          kind: "CREATED",
          changedAt: "2026-12-28T10:00:00Z",
          changedBy: "ana@example.com",
          changes: [{ field: "name", before: null, after: "Camiseta Básica" }],
        }]);
      }
      return new Response(null, { status: 404 });
    }));

    render(<ProductsPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Editar Camiseta Básica" }));
    expect(await screen.findByText("ana@example.com")).toBeInTheDocument();

    // Try publishing before requirements are satisfied.
    fireEvent.click(screen.getByRole("button", { name: "Colocar à venda" }));
    expect(await screen.findByRole("alert"))
      .toHaveTextContent("O produto ainda não cumpre todos os requisitos para entrar à venda.");

    // Add variant.
    fireEvent.click(screen.getByRole("button", { name: "Nova variação" }));
    fireEvent.change(screen.getByLabelText("SKU"), { target: { value: "CAM-M" } });
    fireEvent.change(screen.getByLabelText("Preço (R$)"), { target: { value: "79.90" } });
    fireEvent.change(screen.getByLabelText("Peso (g)"), { target: { value: "250" } });
    fireEvent.change(screen.getByLabelText("Altura (cm)"), { target: { value: "5" } });
    fireEvent.change(screen.getByLabelText("Largura (cm)"), { target: { value: "20" } });
    fireEvent.change(screen.getByLabelText("Comprimento (cm)"), { target: { value: "30" } });
    fireEvent.click(screen.getByRole("button", { name: "Salvar variação" }));
    expect(await screen.findByText("CAM-M")).toBeInTheDocument();

    // Upload image via FormData.
    const file = new File(["fake"], "front.png", { type: "image/png" });
    fireEvent.change(screen.getByLabelText("Arquivo (JPEG, PNG ou WebP)"), { target: { files: [file] } });
    fireEvent.change(screen.getByLabelText("Texto alternativo (opcional)"), { target: { value: "Frente" } });
    fireEvent.click(screen.getByRole("button", { name: "Enviar imagem" }));
    await waitFor(() => expect(uploadedFile).toBe(file));
    expect(uploadedAltText).toBe("Frente");
    appendSpy.mockRestore();
    expect(await screen.findByText("Capa")).toBeInTheDocument();

    // Reorder images.
    fireEvent.click(screen.getByRole("button", { name: "Mover imagem 2 para antes" }));
    await waitFor(() => expect(reorderBody).toEqual({ imageIds: ["img-2", "img-1"] }));

    // Publish and archive.
    fireEvent.click(screen.getByRole("button", { name: "Colocar à venda" }));
    expect(await screen.findByRole("button", { name: "Tirar de venda" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Tirar de venda" }));
    expect(await screen.findByRole("button", { name: "Voltar para rascunho" })).toBeInTheDocument();
  });

  it("reloads list after creating a draft and avoids refetching categories on search", async () => {
    let categoryFetches = 0;
    let created = false;
    vi.stubGlobal("fetch", vi.fn(async (request: Request) => {
      const url = new URL(request.url);
      if (url.pathname === "/api/admin/categories") {
        categoryFetches += 1;
        return Response.json([category]);
      }
      if (url.pathname === "/api/admin/products" && request.method === "GET") {
        return Response.json(pageOf(created ? [summary] : []));
      }
      if (url.pathname === "/api/admin/products" && request.method === "POST") {
        created = true;
        return Response.json(draftProduct, { status: 201 });
      }
      if (url.pathname.endsWith("/history")) return Response.json([]);
      return new Response(null, { status: 404 });
    }));

    render(<ProductsPage />);
    expect(await screen.findByText("Nenhum produto cadastrado.")).toBeInTheDocument();
    expect(categoryFetches).toBe(1);

    fireEvent.change(screen.getByLabelText("Buscar produtos"), { target: { value: "cam" } });
    await waitFor(() => expect(screen.getByText("Nenhum produto encontrado.")).toBeInTheDocument());
    expect(categoryFetches).toBe(1);

    fireEvent.click(screen.getByRole("button", { name: "Novo produto" }));
    fireEvent.change(screen.getByLabelText("Nome"), { target: { value: "Camiseta Básica" } });
    fireEvent.change(screen.getByLabelText("Categoria principal"), { target: { value: "cat-1" } });
    fireEvent.click(screen.getByRole("button", { name: "Criar rascunho" }));
    expect(await screen.findByText("Falta para colocar à venda:")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Voltar para produtos" }));
    expect(await screen.findByText("Camiseta Básica")).toBeInTheDocument();
  });

  it("resets variant form fields when switching directly from one variant to another", async () => {
    const variantA = {
      id: "var-a",
      productId: "prod-1",
      sku: "SKU-A",
      optionValues: {},
      price: 50,
      active: true,
      version: 0,
    };
    const variantB = {
      id: "var-b",
      productId: "prod-1",
      sku: "SKU-B",
      optionValues: {},
      price: 80,
      active: true,
      version: 0,
    };
    const productWithTwoVariants: Product = { ...draftProduct, variants: [variantA, variantB] };

    vi.stubGlobal("fetch", vi.fn(async (request: Request) => {
      const url = new URL(request.url);
      if (url.pathname === "/api/admin/categories") return Response.json([category]);
      if (url.pathname === "/api/admin/products" && request.method === "GET") return Response.json(pageOf());
      if (url.pathname === "/api/admin/products/prod-1" && request.method === "GET") {
        return Response.json(productWithTwoVariants);
      }
      if (url.pathname.endsWith("/history")) return Response.json([]);
      return new Response(null, { status: 404 });
    }));

    render(<ProductsPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Editar Camiseta Básica" }));
    fireEvent.click(await screen.findByRole("button", { name: "Editar variação SKU-A" }));
    expect(screen.getByLabelText("SKU")).toHaveValue("SKU-A");
    expect(screen.getByLabelText("Preço (R$)")).toHaveValue(50);

    fireEvent.click(screen.getByRole("button", { name: "Editar variação SKU-B" }));
    expect(screen.getByLabelText("SKU")).toHaveValue("SKU-B");
    expect(screen.getByLabelText("Preço (R$)")).toHaveValue(80);
  });

  it("keeps loaded form version after variant refresh so concurrent product edits trigger conflict", async () => {
    const variant = {
      id: "var-1",
      productId: "prod-1",
      sku: "CAM-M",
      optionValues: {},
      price: 79.9,
      active: true,
      version: 0,
    };
    let current: Product = { ...draftProduct, version: 0 };
    let updateBody: { version?: number; name?: string } | undefined;

    vi.stubGlobal("fetch", vi.fn(async (request: Request) => {
      const url = new URL(request.url);
      if (url.pathname === "/api/admin/categories") return Response.json([category]);
      if (url.pathname === "/api/admin/products" && request.method === "GET") return Response.json(pageOf());
      if (url.pathname === "/api/admin/products/prod-1" && request.method === "GET") return Response.json(current);
      if (url.pathname === "/api/admin/products/prod-1/variants" && request.method === "POST") {
        // Simulate another user editing the product while the editor stayed open on version 0.
        current = { ...current, name: "Nome alterado por outro usuário", version: 1, variants: [variant] };
        return Response.json(variant, { status: 201 });
      }
      if (url.pathname === "/api/admin/products/prod-1" && request.method === "PUT") {
        updateBody = await request.json() as { version?: number; name?: string };
        return Response.json(
          { type: "https://open-commerce.dev/problems/product-conflict" },
          { status: 409 },
        );
      }
      if (url.pathname.endsWith("/history")) return Response.json([]);
      return new Response(null, { status: 404 });
    }));

    render(<ProductsPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Editar Camiseta Básica" }));

    fireEvent.click(await screen.findByRole("button", { name: "Nova variação" }));
    fireEvent.change(screen.getByLabelText("SKU"), { target: { value: "CAM-M" } });
    fireEvent.change(screen.getByLabelText("Preço (R$)"), { target: { value: "79.90" } });
    fireEvent.click(screen.getByRole("button", { name: "Salvar variação" }));
    expect(await screen.findByText("CAM-M")).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("Nome"), { target: { value: "Camiseta Editada" } });
    fireEvent.click(screen.getByRole("button", { name: "Salvar alterações" }));

    expect(await screen.findByRole("alert"))
      .toHaveTextContent("Outra pessoa alterou este produto. Atualize a página antes de salvar.");
    expect(updateBody).toMatchObject({ version: 0, name: "Camiseta Editada" });
  });

  it("steps back to last valid page when current page becomes empty", async () => {
    let shrank = false;
    const requestedPages: (string | null)[] = [];
    const secondPageSummary = { ...summary, id: "prod-2", name: "Calça Slim", slug: "calca-slim" };

    vi.stubGlobal("fetch", vi.fn(async (request: Request) => {
      const url = new URL(request.url);
      if (url.pathname === "/api/admin/categories") return Response.json([category]);
      if (url.pathname === "/api/admin/products" && request.method === "GET") {
        const reqPage = url.searchParams.get("page");
        requestedPages.push(reqPage);
        if (!shrank) {
          return reqPage === "1"
            ? Response.json({ items: [secondPageSummary], page: 1, size: 20, totalItems: 21, totalPages: 2 })
            : Response.json({ items: [summary], page: 0, size: 20, totalItems: 21, totalPages: 2 });
        }
        return reqPage === "1"
          ? Response.json({ items: [], page: 1, size: 20, totalItems: 1, totalPages: 1 })
          : Response.json({ items: [summary], page: 0, size: 20, totalItems: 1, totalPages: 1 });
      }
      if (url.pathname === "/api/admin/products/prod-2" && request.method === "GET") {
        return Response.json({ ...draftProduct, id: "prod-2", name: "Calça Slim", slug: "calca-slim" });
      }
      if (url.pathname === "/api/admin/products/prod-2/status" && request.method === "PATCH") {
        shrank = true;
        return Response.json({ ...draftProduct, id: "prod-2", name: "Calça Slim", slug: "calca-slim", status: "ARCHIVED", version: 1 });
      }
      if (url.pathname.endsWith("/history")) return Response.json([]);
      return new Response(null, { status: 404 });
    }));

    render(<ProductsPage />);
    expect(await screen.findByText("Camiseta Básica")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Próxima" }));
    expect(await screen.findByText("Calça Slim")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Editar Calça Slim" }));
    fireEvent.click(await screen.findByRole("button", { name: "Colocar à venda" }));
    await waitFor(() => expect(shrank).toBe(true));
    fireEvent.click(screen.getByRole("button", { name: "Voltar para produtos" }));

    expect(await screen.findByText("Camiseta Básica")).toBeInTheDocument();
    expect(requestedPages.slice(-2)).toEqual(["1", "0"]);
  });
});
