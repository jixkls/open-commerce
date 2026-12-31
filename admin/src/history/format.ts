export const STORE_TIME_ZONE = "America/Sao_Paulo";

const DATE_TIME = new Intl.DateTimeFormat("pt-BR", {
  dateStyle: "short",
  timeStyle: "medium",
  timeZone: STORE_TIME_ZONE,
});

export function formatDateTime(iso: string): string {
  return DATE_TIME.format(new Date(iso));
}

export const ACTION_LABELS: Readonly<Record<string, string>> = {
  ADMIN_LOGIN: "Login no painel",
  ADMIN_LOGOUT: "Logout do painel",
  ADMIN_USER_CREATED: "Usuário criado",
  ADMIN_USER_UPDATED: "Usuário atualizado",
  ADMIN_USER_DEACTIVATED: "Usuário desativado",
  ADMIN_USER_ACTIVATED: "Usuário reativado",
  ADMIN_USER_2FA_RESET: "2FA redefinido",
  CREATE_CATEGORY: "Criação de categoria",
  UPDATE_CATEGORY: "Alteração de categoria",
  RESEND_EMAIL: "Reenvio de e-mail",
  SEND_TEST_EMAIL: "Envio de e-mail de teste",
  CREATE_PRODUCT: "Criação de produto",
  UPDATE_PRODUCT: "Alteração de produto",
  UPDATE_PRODUCT_STATUS: "Alteração de status de produto",
  CREATE_PRODUCT_VARIANT: "Criação de variação",
  UPDATE_PRODUCT_VARIANT: "Alteração de variação",
  ADD_PRODUCT_IMAGE: "Envio de imagem de produto",
  UPDATE_PRODUCT_IMAGE: "Alteração de imagem de produto",
  REORDER_PRODUCT_IMAGES: "Reordenação de imagens de produto",
  DELETE_PRODUCT_IMAGE: "Remoção de imagem de produto",
};

export const ENTITY_LABELS: Readonly<Record<string, string>> = {
  AdminUser: "Usuário do admin",
  Category: "Categoria",
  EmailLog: "E-mail enviado",
  Product: "Produto",
  ProductVariant: "Variação de produto",
  ProductImage: "Imagem de produto",
};
