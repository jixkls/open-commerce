import type { StoreProductDetail, StoreProductVariant } from "./catalogTypes";

const DEFAULT_SITE_URL = "http://localhost:3000";

const HTML_ENTITIES: Readonly<Record<string, string>> = {
  "&amp;": "&",
  "&lt;": "<",
  "&gt;": ">",
  "&quot;": '"',
  "&#39;": "'",
  "&apos;": "'",
  "&nbsp;": " ",
};

export interface AggregateRatingInput {
  ratingValue: number;
  reviewCount: number;
}

export interface ProductJsonLdOptions {
  siteUrl?: string;
  currency?: string;
  aggregateRating?: AggregateRatingInput;
}

export function getSiteUrl(): string {
  const raw =
    process.env.SITE_URL ?? process.env.NEXT_PUBLIC_SITE_URL ?? DEFAULT_SITE_URL;
  const trimmed = raw.trim().replace(/\/+$/, "");
  return trimmed.length > 0 ? trimmed : DEFAULT_SITE_URL;
}

export function buildAbsoluteUrl(pathOrUrl: string, siteUrl?: string): string {
  if (/^https?:\/\//i.test(pathOrUrl)) {
    return pathOrUrl;
  }
  const base = (siteUrl ?? getSiteUrl()).trim().replace(/\/+$/, "");
  const normalizedPath = pathOrUrl.startsWith("/") ? pathOrUrl : `/${pathOrUrl}`;
  return `${base}${normalizedPath}`;
}

export function stripHtml(
  html: string | null | undefined,
  maxLength = 160,
): string {
  if (!html) {
    return "";
  }
  const withoutTags = html
    .replace(/<script[\s\S]*?<\/script>/gi, " ")
    .replace(/<style[\s\S]*?<\/style>/gi, " ")
    .replace(/<[^>]+>/g, " ");
  const decoded = withoutTags.replace(
    /&(?:amp|lt|gt|quot|#39|apos|nbsp);/gi,
    (entity) => HTML_ENTITIES[entity.toLowerCase()] ?? entity,
  );
  const collapsed = decoded.replace(/\s+/g, " ").trim();
  if (maxLength <= 0 || collapsed.length <= maxLength) {
    return collapsed;
  }
  const slice = collapsed.slice(0, maxLength);
  const lastSpace = slice.lastIndexOf(" ");
  const truncated = lastSpace > 0 ? slice.slice(0, lastSpace) : slice;
  return `${truncated.replace(/[,.;:!?-]+$/, "").trim()}…`;
}

export function serializeJsonLd(data: unknown): string {
  // Escape `<` to prevent `</script>` breakout inside inline JSON-LD tags.
  return JSON.stringify(data).replace(/</g, "\\u003c");
}

export function buildBreadcrumbJsonLd(
  items: ReadonlyArray<{ name: string; path: string }>,
  siteUrl?: string,
): Record<string, unknown> {
  return {
    "@context": "https://schema.org",
    "@type": "BreadcrumbList",
    itemListElement: items.map((item, index) => ({
      "@type": "ListItem",
      position: index + 1,
      name: item.name,
      item: buildAbsoluteUrl(item.path, siteUrl),
    })),
  };
}

function variantAvailabilityUrl(variant: StoreProductVariant): string {
  return variant.inStock
    ? "https://schema.org/InStock"
    : "https://schema.org/OutOfStock";
}

function buildOffer(
  variant: StoreProductVariant,
  currency: string,
  productUrl: string,
): Record<string, unknown> {
  const offer: Record<string, unknown> = {
    "@type": "Offer",
    priceCurrency: currency,
    price: variant.price.toFixed(2),
    availability: variantAvailabilityUrl(variant),
    url: productUrl,
    sku: variant.sku,
  };
  if (variant.gtin) {
    offer.gtin = variant.gtin;
  }
  return offer;
}

export function buildProductJsonLd(
  product: StoreProductDetail,
  options: ProductJsonLdOptions = {},
): Record<string, unknown> {
  const siteUrl = options.siteUrl ?? getSiteUrl();
  const currency = options.currency ?? "BRL";
  const productUrl = buildAbsoluteUrl(`/produtos/${product.slug}`, siteUrl);
  const description =
    product.seoDescription?.trim() || stripHtml(product.descriptionHtml);
  const images = product.images.map((image) =>
    buildAbsoluteUrl(image.urls.zoom, siteUrl),
  );

  const jsonLd: Record<string, unknown> = {
    "@context": "https://schema.org",
    "@type": "Product",
    name: product.name,
    url: productUrl,
  };

  if (description.length > 0) {
    jsonLd.description = description;
  }
  if (images.length > 0) {
    jsonLd.image = images;
  }

  if (product.variants.length === 1) {
    const [variant] = product.variants;
    jsonLd.sku = variant.sku;
    if (variant.gtin) {
      jsonLd.gtin = variant.gtin;
    }
    jsonLd.offers = buildOffer(variant, currency, productUrl);
  } else if (product.variants.length > 1) {
    const prices = product.variants.map((variant) => variant.price);
    const lowPrice = Math.min(...prices);
    const highPrice = Math.max(...prices);
    jsonLd.offers = {
      "@type": "AggregateOffer",
      priceCurrency: currency,
      lowPrice: lowPrice.toFixed(2),
      highPrice: highPrice.toFixed(2),
      offerCount: product.variants.length,
      offers: product.variants.map((variant) =>
        buildOffer(variant, currency, productUrl),
      ),
    };
  }

  // Only emit aggregateRating when real approved reviews exist (prepared for M2-4).
  if (options.aggregateRating && options.aggregateRating.reviewCount > 0) {
    jsonLd.aggregateRating = {
      "@type": "AggregateRating",
      ratingValue: options.aggregateRating.ratingValue,
      reviewCount: options.aggregateRating.reviewCount,
    };
  }

  return jsonLd;
}
