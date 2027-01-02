# Devices and templates to copy

Nothing here is installed. Copy a file, and it is there within a second.

## Devices: into `~/.nmox/devices.d/`

| File | Device | What it does |
|---|---|---|
| `compose.json` | **DRYDOCK** | `docker compose up` and `down`. READY pulses only when UP worked, so a dev server can wait for its database. |
| `migrate.json` | **LEDGERMAIN** | Database migrations with Knex: up, back, status, in the environment on a knob. Change the command and it is Prisma or Flyway. |
| `make.json` | **MILLWRIGHT** | A `make` target on a knob. Put your own targets into `options`. |
| `terraform-plan.json` | **SURVEYOR** | `terraform plan` and `validate`. There is no apply, on purpose. |

## Templates: into `~/.nmox/templates.d/`

| File | Template | What you get |
|---|---|---|
| `node-service.json` | **Node service** | An HTTP server and its test, with nothing to install. |
| `static-site.json` | **Static site** | One page and its style sheet, no build step. |

Every file is read by the product's own reader in each build
(`ExampleDevicesGateTest`, `ExampleTemplatesGateTest`). The formats are in
[docs/device-files.md](../../docs/device-files.md) and
[docs/project-templates.md](../../docs/project-templates.md). Yours is welcome:
each page has a **Share it** section.
