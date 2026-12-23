# Contributing to open-commerce

🌐 **English** · [Português](CONTRIBUTING.pt-BR.md)

## Environment

Requirements: [mise](https://mise.jdx.dev) and Docker.

```bash
mise install                              # Java 25 (pinned in mise.toml)
docker compose up -d postgres mailpit     # development dependencies
cd backend && ./mvnw spring-boot:run      # backend at http://localhost:8080
```

`docker compose up -d --build` starts everything, backend included. If a port is taken, change it through a variable: `POSTGRES_PORT`, `BACKEND_PORT`, `MAILPIT_SMTP_PORT` or `MAILPIT_UI_PORT`.

Before opening a PR, run `./mvnw clean install` inside `backend/`. Integration tests (`*IT`) use Testcontainers and need Docker running.

## Branches and pull request flow

| Branch | Purpose | Flow |
|---|---|---|
| `main` | Production code | Receives merges from `release/*` and `hotfix/*` |
| `develop` | Integration of the next release | Receives merges from `feature/*`, `fix/*` and `mergeback/*` |
| `release/<YYYY-MM-DD>` | Preparing a version, named after the release date | `develop` → `release/<date>` → `main` |
| `feature/<card-or-title>` | New feature or implementation | `feature/*` → `develop` → `release/<date>` → `main` |
| `fix/<card-or-title>` | Fix for something still in `develop` | `fix/*` → `develop` → `release/<date>` → `main` |
| `hotfix/<card-or-title>` | Urgent fix for something already in `main` | `hotfix/*` → `main` → `release/*` (if any) → `develop` |
| `mergeback/<card-or-title>` | Bring a hotfix back into `develop` (and the open release), resolving conflicts | `main` → `mergeback/*` → `develop` |

- `<card-or-title>` is the card code (e.g. `feature/AUR-8-estrutura-inicial`) or, for contributors without Linear access, a short kebab-case title (e.g. `fix/invalid-zip-code-shipping`).
- One branch solves one task. Do not mix changes from another task into a hotfix: open a separate branch.
- After a hotfix lands in `main`, open a `mergeback/*` to `develop` (and to the open `release/*`, if any) and resolve conflicts there.
- How each PR is merged:

  | PR | Method | Why |
  |---|---|---|
  | `feature/*` or `fix/*` → `develop` | **Squash** | One commit per task in `develop`, titled with the PR title. The separate code and test commits stay visible in the PR and are listed in the squash commit body. |
  | `release/*` → `main` | **Merge commit** | Keeps the link between `main` and `develop`, so the next release does not conflict. |
  | `hotfix/*` → `main` | **Merge commit** | Same reason; the hotfix commits must be the same ones that go back to `develop`. |
  | `mergeback/*` → `develop` | **Merge commit** | Brings the `main` history into `develop` without duplicating the hotfix. |

- Because a squash commit takes the PR title, the PR title must follow the commit format.

## Commits

Title format: `<type>(whatChanged): Self-explanatory title`

- **Type:** matches the branch prefix, spelled out: `feature`, `fix`, `hotfix` or `mergeback`.
- **Scope:** camelCase, says what changed (e.g. `checkout`, `stockReservation`, `ci`).
- **Title:** objective and self-explanatory, in the imperative.
- **Body:** one simple sentence saying why.
- **Code and tests in separate commits:** code first, then tests, without leaving the build broken in either.

**Commits and pull requests are written in English** (commit title and body, PR title and description). Examples:

```text
feature(checkout): Add shipping quote by zip code
Uses Melhor Envio to calculate shipping in the cart.

fix(coupon): Fix per-CPF usage limit bypassed with different e-mails
The limit counted by e-mail instead of the customer's CPF/CNPJ.

hotfix(payment): Fix Mercado Pago webhook rejected despite a valid signature
The signature check used the parsed body instead of the raw one.

mergeback(payment): Bring the Mercado Pago webhook fix into develop
Takes the hotfix from main into develop, with conflicts resolved.
```

Documentation-only changes follow the same pattern, with the type of the branch they are in (e.g. `feature(docs): ...`).

## Pull requests

- Every PR needs **approval from at least one reviewer** and a green CI.
- On `main`, that approval must come from the maintainer (@jixkls), the code owner in `.github/CODEOWNERS`.
- Every PR must contain (the template already has the sections):
  - **Title:** same format as commits.
  - **Context:** the problem or card that motivated the change.
  - **What changes:** an objective list of the changes.
  - **Tests:** what was tested and how (automated tests, manual steps).
  - **Dependency:** the PR this one depends on, if any.
  - **Notes:** optional, for anything else.
- Every document exists in `docs/pt-BR/` (source) and `docs/en/` (translation), with the same file name. A PR that changes a document updates both.

## Issues

Issues are prioritized in this order:

1. **Urgent:** something broken in production or a security risk. Only maintainers apply the `urgent` label.
2. **Fix:** a bug (`fix` label).
3. **Improvement:** an enhancement or new feature (`improvement` label).

Security problems must **not** be filed as public issues: contact the maintainers directly.

**Bug (Fix)** issues must contain:
- **Bug description:** what went wrong, objectively.
- **Steps to reproduce:** a numbered list of the exact path that causes the error.
- **Expected vs. actual behavior:** what should have happened and what actually happened.
- **Environment:** operating system, browser, versions of the project, Node and database, or the device used.

**Improvement** issues must contain:
- **Problem / motivation:** which pain or need the change addresses.
- **Proposed solution:** how you picture it working.
- **Acceptance criteria:** a checklist (`- [ ]`) of what must be done for the task to be considered complete.

The GitHub issue forms already ask for these fields.

## License

By contributing, you agree that your contribution is licensed under the [Apache License 2.0](LICENSE).
