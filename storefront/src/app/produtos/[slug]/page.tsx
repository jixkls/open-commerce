import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { Breadcrumbs } from "../../../components/Breadcrumbs";
import { JsonLd } from "../../../components/JsonLd";
import { ProductGallery } from "../../../components/ProductGallery";
import { ProductVariantSelector } from "../../../components/ProductVariantSelector";
import { getStoreProductBySlug } from "../../../lib/catalogApi";
import {
  buildAbsoluteUrl,
  buildBreadcrumbJsonLd,
  buildProductJsonLd,
  stripHtml,
} from "../../../lib/seo";

export const dynamic = "force-dynamic";

interface ProductPageProps {
  params: Promise<{ slug: string }>;
}

export async function generateMetadata({
  params,
}: ProductPageProps): Promise<Metadata> {
  const { slug } = await params;
  const product = await getStoreProductBySlug(slug);
  if (!product) {
    return {};
  }
  const title = product.seoTitle ?? product.name;
  const description =
    product.seoDescription ?? (stripHtml(product.descriptionHtml) || undefined);
  const canonicalUrl = buildAbsoluteUrl(`/produtos/${product.slug}`);
  const primaryImage = product.images[0];
  return {
    title,
    description,
    alternates: { canonical: canonicalUrl },
    openGraph: {
      title,
      description,
      url: canonicalUrl,
      type: "website",
      images: primaryImage
        ? [
            {
              url: buildAbsoluteUrl(primaryImage.urls.zoom),
              alt: primaryImage.altText ?? product.name,
            },
          ]
        : undefined,
    },
  };
}

export default async function ProductPage({ params }: ProductPageProps) {
  const { slug } = await params;
  const product = await getStoreProductBySlug(slug);
  if (!product) {
    notFound();
  }

  const breadcrumbItems = [
    { label: "Início", href: "/" },
    ...product.breadcrumbs.map((item) => ({
      label: item.name,
      href: `/categorias/${item.slug}`,
    })),
    { label: product.name },
  ];

  const breadcrumbJsonLd = buildBreadcrumbJsonLd([
    { name: "Início", path: "/" },
    ...product.breadcrumbs.map((item) => ({
      name: item.name,
      path: `/categorias/${item.slug}`,
    })),
    { name: product.name, path: `/produtos/${product.slug}` },
  ]);

  const productJsonLd = buildProductJsonLd(product);

  return (
    <main className="mx-auto max-w-7xl px-4 py-8 sm:px-6 lg:px-8">
      <JsonLd data={breadcrumbJsonLd} />
      <JsonLd data={productJsonLd} />

      <Breadcrumbs items={breadcrumbItems} />

      <div className="mt-6 grid grid-cols-1 gap-10 lg:grid-cols-2">
        <ProductGallery images={product.images} productName={product.name} />

        <div className="flex flex-col gap-6">
          <div>
            <p className="text-sm font-medium uppercase tracking-wide text-zinc-500">
              {product.mainCategory.name}
            </p>
            <h1 className="mt-1 text-3xl font-bold tracking-tight text-zinc-900">
              {product.name}
            </h1>
          </div>

          <ProductVariantSelector variants={product.variants} />

          {product.descriptionHtml && (
            <section
              aria-labelledby="product-description-heading"
              className="border-t border-zinc-200 pt-6"
            >
              <h2
                id="product-description-heading"
                className="mb-3 text-lg font-semibold text-zinc-900"
              >
                Descrição
              </h2>
              <div
                className="space-y-3 text-sm leading-relaxed text-zinc-700"
                dangerouslySetInnerHTML={{ __html: product.descriptionHtml }}
              />
            </section>
          )}
        </div>
      </div>
    </main>
  );
}
