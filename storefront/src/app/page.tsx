import { getServerApi } from "../lib/api";

export const dynamic = "force-dynamic";

export default async function Home() {
  const { data, response } = await getServerApi().GET("/api/store/meta");
  if (!data) {
    throw new Error(
      `Failed to load store metadata from /api/store/meta (status ${response.status})`,
    );
  }
  return (
    <main className="p-8">
      <h1 className="text-3xl font-bold">{data.name}</h1>
    </main>
  );
}
