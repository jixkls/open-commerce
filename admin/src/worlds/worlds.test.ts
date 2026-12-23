import { describe, expect, it } from "vitest";
import { DEFAULT_WORLDS, filterWorldForRole, getAllWorldItems } from "./worlds";
import type { WorldDefinition } from "./worlds";

const storeWorld = DEFAULT_WORLDS.find((world) => world.id === "store") as WorldDefinition;
const mercadoLivreWorld = DEFAULT_WORLDS.find((world) => world.id === "mercado-livre") as WorldDefinition;

function itemIds(world: WorldDefinition) {
  return getAllWorldItems(world).map((item) => item.id);
}

describe("filterWorldForRole", () => {
  it("operatorDoesNotSeeCouponsCustomersAndUsers", () => {
    const ids = itemIds(filterWorldForRole(storeWorld, "OPERATOR"));

    expect(ids).not.toContain("coupons");
    expect(ids).not.toContain("customers");
    expect(ids).not.toContain("users");
    expect(itemIds(filterWorldForRole(mercadoLivreWorld, "OPERATOR"))).not.toContain("connection");
  });

  it("ownerAndAdminSeeEverySection", () => {
    for (const role of ["OWNER", "ADMIN"] as const) {
      for (const world of DEFAULT_WORLDS) {
        expect(filterWorldForRole(world, role)).toEqual(world);
      }
    }
  });

  it("itemsOutsideTheMatrixStayVisibleToOperator", () => {
    const labels = getAllWorldItems(filterWorldForRole(storeWorld, "OPERATOR")).map((item) => item.label);

    expect(labels).toContain("E-mails enviados");
  });

  it("auditIsOnlyForOwnerAndAdmin", () => {
    const operatorLabels = getAllWorldItems(filterWorldForRole(storeWorld, "OPERATOR")).map((item) => item.label);

    expect(operatorLabels).not.toContain("Auditoria");
    expect(getAllWorldItems(filterWorldForRole(storeWorld, "ADMIN")).map((item) => item.label)).toContain("Auditoria");
  });

  it("emptySectionsAreRemoved", () => {
    const restrictedOnlyWorld: WorldDefinition = {
      ...storeWorld,
      navSections: [
        { id: "restricted", label: "Restrita", items: [{ ...storeWorld.navSections[1].items[0], roles: ["OWNER"] }] },
        storeWorld.navSections[0],
      ],
    };

    const filtered = filterWorldForRole(restrictedOnlyWorld, "OPERATOR");

    expect(filtered.navSections.map((section) => section.id)).toEqual(["main"]);
  });
});
