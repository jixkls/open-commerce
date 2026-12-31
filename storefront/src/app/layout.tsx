import type { Metadata } from "next";
import type { ReactNode } from "react";
import { StoreFooter } from "../components/StoreFooter";
import { StoreHeader } from "../components/StoreHeader";
import { getStoreCategories, getStoreMeta } from "../lib/catalogApi";
import { getSiteUrl } from "../lib/seo";
import "./globals.css";

export const dynamic = "force-dynamic";

export async function generateMetadata(): Promise<Metadata> {
  const meta = await getStoreMeta();
  return {
    metadataBase: new URL(getSiteUrl()),
    title: {
      default: meta.name,
      template: `%s | ${meta.name}`,
    },
  };
}

export default async function RootLayout({ children }: { children: ReactNode }) {
  const [meta, categories] = await Promise.all([
    getStoreMeta(),
    getStoreCategories(),
  ]);

  return (
    <html lang="pt-BR">
      <body className="flex min-h-screen flex-col bg-white text-zinc-900 antialiased">
        <StoreHeader storeName={meta.name} categories={categories} />
        <div className="flex-1">{children}</div>
        <StoreFooter storeName={meta.name} />
      </body>
    </html>
  );
}
