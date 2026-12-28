import { describe, expect, it } from "vitest";
import { ALL_ADMIN_MODULES } from "../auth/roles";
import { DEFAULT_WORLDS, filterWorldForUser, getAllWorldItems } from "./worlds";
import type { WorldDefinition } from "./worlds";

const storeWorld = DEFAULT_WORLDS.find((world) => world.id === "store") as WorldDefinition;
const mercadoLivreWorld = DEFAULT_WORLDS.find((world) => world.id === "mercado-livre") as WorldDefinition;

function itemIds(world: WorldDefinition) {
  return getAllWorldItems(world).map((item) => item.id);
}

describe("filterWorldForUser", () => {
  it("adminSeesEverySection", () => {
    for (const world of DEFAULT_WORLDS) {
      expect(filterWorldForUser(world, { role: "ADMIN", modules: [...ALL_ADMIN_MODULES] })).toEqual(world);
    }
  });

  it("managerSeesUsersAndGrantedModulesOnly", () => {
    const storeIds = itemIds(filterWorldForUser(storeWorld, { role: "MANAGER", modules: ["CATALOG", "ORDERS"] }));
    const mlIds = itemIds(filterWorldForUser(mercadoLivreWorld, { role: "MANAGER", modules: ["CATALOG", "ORDERS"] }));

    expect(storeIds).toEqual(["overview", "products", "categories", "stock", "orders", "users"]);
    expect(mlIds).toEqual(["overview"]);
  });

  it("operatorSeesOnlyGrantedModulesAndNeverUsers", () => {
    const storeIds = itemIds(filterWorldForUser(storeWorld, { role: "OPERATOR", modules: ["ORDERS"] }));
    const mlIds = itemIds(filterWorldForUser(mercadoLivreWorld, { role: "OPERATOR", modules: ["MERCADO_LIVRE"] }));

    expect(storeIds).toEqual(["overview", "orders"]);
    expect(mlIds).toEqual(["overview", "listings", "ml-orders", "questions", "shipments"]);
  });

  it("auditFollowsTheAuditModule", () => {
    expect(itemIds(filterWorldForUser(storeWorld, { role: "MANAGER", modules: ["ORDERS"] }))).not.toContain("audit");
    expect(itemIds(filterWorldForUser(storeWorld, { role: "OPERATOR", modules: ["AUDIT"] }))).toContain("audit");
  });

  it("emptySectionsAreRemoved", () => {
    const restrictedOnlyWorld: WorldDefinition = {
      ...storeWorld,
      navSections: [
        { id: "restricted", label: "Restrita", items: [{ ...storeWorld.navSections[1].items[0], roles: ["ADMIN"] }] },
        storeWorld.navSections[0],
      ],
    };

    const filtered = filterWorldForUser(restrictedOnlyWorld, { role: "OPERATOR", modules: [] });

    expect(filtered.navSections.map((section) => section.id)).toEqual(["main"]);
  });
});
