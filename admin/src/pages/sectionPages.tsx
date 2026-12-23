import type { ComponentType } from "react";
import { SentEmailsPage } from "./emails/SentEmailsPage";

export const SECTION_PAGES: Partial<Record<string, ComponentType>> = {
  "store:emails": SentEmailsPage,
};
