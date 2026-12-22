# Restaurant System API

## Uber Store module authorization (V37)

`UBER_EATS` is a default-disabled optional key in the existing Store module
configuration and authenticated Store context. Configure it through the existing
`PUT /api/v1/admin/stores/{storeId}/modules` contract; Store access and Owner/Admin
roles remain required. No implicit Uber binding or credential provisioning occurs.
All `/api/v1/stores/{storeId}/integrations/uber-eats` operations require this module
after Store/Organization authorization, including connection, Inbox/Today, catalog,
mapping, preview, binding, mode, Accept/Deny/retry. Disabled returns HTTP 403 with
`error_code=MODULE_DISABLED`. Existing order/job reprint APIs apply the same check
for `external_source=UBER_EATS`, before reservation or idempotent replay.
The external signed webhook remains unauthenticated by user token and resolves
its Store through the verified environment/UUID binding; a disabled capability
cannot create orders or perform import/recovery. Existing signing and isolation
checks remain mandatory.


> **Governance notice (2026-08-21):** this is the current API contract, not
> Phase, Package, deployment or mutation authority. Current execution state is
> owned by `docs/governance/CURRENT_STATE.yml`; historical status notes below
> provide API evolution context only.

> **Current Owner Store creation and lifecycle contract (2026-08-24):** `POST
> /api/v1/owner/organizations/{organizationId}/stores` is
> one complete business action. Inside one transaction it materializes the
> immutable Profile/Master-derived Store graph, creates Store-local default
> tables, grants the creating Owner explicit Store membership, creates
> endpoint-free `DISABLED` logical printing roles, evaluates sanitized internal
> operational readiness, records automatic activation evidence, and commits
> only as `status=active` plus `lifecycle_status=ACTIVE` (`LIVE`). Failure rolls
> back the Store aggregate; idempotent replay does not repeat side effects.
> Normal creation does not create synthetic staff credentials, devices,
> heartbeats, device proof or physical printer bindings. The Part 2 synthetic
> provision/readiness/activate APIs below remain internal Staging acceptance and
> diagnostic contracts, not normal Owner workflow steps. `GET
> /api/v1/owner/organizations/{organizationId}/stores/create-catalog` returns
> the reviewed Profile/Master selection. Both endpoints require application
> `OWNER`, an active exact-Organization `OWNER` membership and an active
> Organization; they do not require membership in a Store that does not yet
> exist. The Owner overview's `can_create_store` is the frontend capability
> contract. The older `/phase-b/store-provisioning` API remains Staging-only
> synthetic validation tooling. This contract does not authorize Production
> mutation by itself.

> Phase B Part 2 Store readiness and activation contract (2026-08-22): the
> Owner-only API is bounded to an inactive synthetic validation Store created
> by the Part 1 materializer. `GET
> /api/v1/owner/organizations/{organizationId}/stores/{storeId}/phase-b/part2/readiness`
> independently evaluates Store/Profile/Master/menu/module/station/table/
> staff/access/logical-printing/device prerequisites and returns `READY` or
> `NOT_READY` with sanitized checks, counts, evidence fingerprint and TTL.
> `POST .../provision` requires `Idempotency-Key`, performs transactional
> Store-local tables/stations, synthetic BCrypt staff plus Organization/Store
> memberships, endpoint-free `DISABLED`/`MOCK` logical printer roles and
> synthetic device registration/readiness. The first response may contain
> one-time synthetic staff/device credentials; replay responses never do.
> Device readiness requires an explicit authenticated heartbeat followed by an
> explicit proof payload; omitted proof fields fail closed. `POST .../activate` requires a fresh readiness fingerprint and
> `Idempotency-Key`, revalidates and locks the Store, then maps `READY` to the
> existing `ACTIVE`/`ACTIVE` lifecycle state as the operational `LIVE` state.
> No endpoint performs real printer binding, `PAD_DIRECT`/`REAL` configuration,
> Production mutation or real Store activation. The legacy Platform Admin
> direct-active writer rejects Part 2 validation fixtures and requires the
> coordinator. Staging additionally requires the explicit
> `APP_PHASE_B_RUNTIME=staging` marker; the cloud default is disabled.

> Owner Menu Size compatibility contract: Phase B provisioning returns one
> canonical Store-local option per enabled standard Size with `option_group`
> `SIZE` and stable `option_code` `size_small`, `size_regular` or `size_large`.
> `PUT /api/v1/admin/menu/items/{itemId}/size-configuration` prefers those
> canonical identities during read-modify-save and can promote compatible
> type-only legacy Size rows when an older Store explicitly saves Size
> Configuration. Generic ADD_ON/REMOVE mutations ignore noncanonical type-only
> legacy Size rows but continue to reject a canonical `SIZE` row whose code is
> missing. Endpoint paths and request/response shapes are unchanged.

> Phase B Part 1 Master fingerprint repair candidate (2026-08-16): the
> provisioning catalog's `LANZHOU_CHAIN_MASTER_MENU/v1`
> `master_menu_fingerprint_sha256` is aligned to the runtime canonical
> fingerprint
> `ef28a4d160373f0f08b810a6b82d1f3c84f2c7d4aa076cceac00836a13d4f38c` by
> additive Flyway V21. This corrects a V19 seed fingerprint drift before any
> Phase B Store was created in Staging. Endpoint paths, authorization, request
> DTOs and Production boundaries are unchanged.

> Phase B Part 1 authorization prefix repair candidate (2026-08-16): Owner
> superseded the historical acceptance convention that required the Owner
> `login_identifier` / username to start with `STG005_` for Phase B Store
> provisioning. The product API authorization boundary is authenticated
> principal, `OWNER` authority, active Organization Owner membership and exact
> Organization scope. A non-empty reviewed Owner login identifier is sufficient
> for the acceptance helper to attempt login; after login it must verify
> `OWNER`, expected `organization_id` and exact authenticated username. Explicit
> `STG005_` checks remain valid for synthetic bootstrap/fixture tooling.

> Phase B Part 1 Owner New Store Provisioning implementation (2026-08-16):
> Owner authorized implementation for Part 1 only. Repository implementation
> now adds the canonical Owner-only provisioning API under
> `/api/v1/owner/organizations/{organizationId}/phase-b/store-provisioning`.
> `GET /catalog` returns the approved human-facing template pair
> `ST_DENIS_CANONICAL_PROFILE/v2` and `LANZHOU_CHAIN_MASTER_MENU/v1`.
> `POST /` requires `Idempotency-Key`, authenticated Owner authority, active
> Organization ownership, the non-Production Phase B runtime gate and Platform
> capability. In the isolated Staging runtime those gates are supplied by
> `APP_FEATURES_PLATFORM=true` and
> `APP_PHASE_B_PROVISIONING_ENABLED=true`; cloud defaults remain fail-closed
> without explicit runtime flags. It creates a synthetic/non-active validation Store, materializes
> the full Store-owned menu/config/printing-rule graph, records Master/Profile
> provenance, and returns request/store IDs, replay flag, validation status,
> result/error code and materialization counts. The API does not re-enable
> legacy direct active Store creation, does not expose internal DB IDs as the
> primary Owner selection model, and does not authorize Production action.

> Phase A11.5 Chain Master Menu design (2026-08-15): no public API is
> implemented or changed by this documentation-only closure. Future Phase B API
> work must introduce explicit Master Menu read/versioning and Store
> provisioning dry-run/execute/status contracts instead of re-enabling legacy
> direct active Store creation. Future APIs must preserve the boundaries in
> [CHAIN_MASTER_MENU_CONTRACT](../docs/governance/contracts/CHAIN_MASTER_MENU_CONTRACT.md),
> [STORE_MENU_MATERIALIZATION_CONTRACT](../docs/governance/contracts/STORE_MENU_MATERIALIZATION_CONTRACT.md),
> and
> [PHASE_B_MENU_PROVISIONING_CONTRACT](../docs/governance/contracts/PHASE_B_MENU_PROVISIONING_CONTRACT.md).
> That historical wait state is superseded for Phase B Part 1 by the
> 2026-08-16 Owner authorization above; the API implementation still remains
> unstarted until the Agent 6 plan review accepts the package plan.

> Phase A11 Printing Rule Configuration implementation candidate (2026-08-15):
> additive Flyway V17 adds Store-scoped, versioned
> `printing_display_rule_sets` / `printing_display_rule_revisions` and records
> `printing_rule_revision_id` / `printing_rule_fingerprint` on `print_jobs`.
> New Owner Printing APIs under `/api/v1/admin/printing/display-rules*` expose a
> structured, secret-free rule editor for GRAB, FRONTDESK_RECEIPT and
> HOT_KITCHEN display aliases, dictionaries, constrained conditions, preview,
> validation, publish and revision history. Routing, printer assignment, print
> mode, printer endpoints, device credentials, pricing, reports and order state
> remain unchanged. Historical job reprint still prefers the frozen
> `rendered_text_snapshot`; order-level reprint resolves the captured A11 rule
> revision where available and falls back safely for pre-A11 jobs.

> Phase A10 final modular productization acceptance (2026-08-14): no public API
> shape change was introduced by A10. Automated acceptance on deployed Staging
> SHA `ad4572759e01b5546ec59af24aa36b09e5c2dd00` validated existing Store
> Context/module APIs, Pricing Rules, Combo Configuration, Menu catalog/revision
> endpoints, Staff/Auth boundaries, order submit and MOCK printing. Owner final
> Staging acceptance remains pending; Phase B Store provisioning remains
> unauthorized.

> Phase A9 Legacy Coupling Removal (2026-08-14): Printing mode reads now treat
> `stores.printing_mode` as the canonical runtime mode; blank, null or unknown
> persisted values resolve fail-closed to `DISABLED`, and explicit mode
> mutations must use an allowed runtime mode. Legacy Platform Admin Store
> creation APIs fail closed until Phase B provisioning:
> `POST /api/v1/admin/platform/stores` for new Stores and
> `POST /api/v1/admin/platform/stores/from-template` return
> `LEGACY_PLATFORM_STORE_CREATION_DISABLED_USE_PHASE_B_PROVISIONING` rather
> than creating an active Store. Owner onboarding/menu-clone HTTP facades now
> require the `PLATFORM` environment capability before runtime use; Phase B/C
> Store provisioning and real multi-Store creation remain unauthorized.

> Phase A8 Hardware Capability Contract (2026-08-14): Store Context module
> configuration includes optional `hardware_readiness[]` alongside
> `hardware_capabilities[]`. The array contains safe canonical capability keys,
> readiness state, source/layer and dependency-satisfied metadata only. It never
> exposes printer endpoints, device tokens, credentials or secrets. Store module
> access can now fail closed with `MODULE_HARDWARE_CAPABILITY_MISSING`.

> Phase A0.1 implementation (2026-08-13): Owner review rejected free-form Size
> editing and selected system-controlled Small/Regular/Large plus Store-level
> Size/Combo pricing policy. `store_pricing_policies` is the new application
> canonical read/write source for Size/Combo deltas. `menu_item_options`
> remains the per-item Size enablement/identity and ordinary option source.
> Size/Combo `menu_item_options.price_delta` is a rollback compatibility mirror
> only.

> Phase A0.2 implementation (2026-08-13): Store-level Combo contents are
> configured through `store_combo_components` and the dedicated Store Combo
> Configuration API. Combo price still comes from
> `store_pricing_policies.combo_delta`; item Combo allowed still comes from the
> existing item-scoped `COMBO` option row. Exact-SHA Staging deployment
> `90ac0cb0496161b12c47cff00573b56b4abc961c` applied Flyway V12 and passed
> automated A0.2 validation; Production remained no-mutation.

> Phase A1 Module Catalog (2026-08-13): the canonical product module catalog is
> `backend/src/main/resources/module/module-catalog.v1.json`, with technical
> evidence in
> [PHASE_A1_MODULE_CATALOG](../docs/archive/governance-pre-simplification/agile/PHASE_A1_MODULE_CATALOG.md).
> A1 is a contract/static-validation package only; no public API shape changes.
> Current `/api/v1/me/workspaces` and `/api/v1/stores/{storeId}/context`
> continue to expose workspace context but not final Store module state. A3 owns
> the Store-level module read contract.

> Phase A2 Module Dependency Graph (2026-08-13): the application-readable
> dependency graph lives at
> `backend/src/main/resources/module/module-dependency-graph.v1.json`.
> `ModuleDependencyValidator` validates module choices against required modules,
> conflicts, environment capabilities and hardware capabilities. A2 is an
> internal contract/validator package only; it adds no endpoint, DTO, header,
> Store module persistence or runtime gating behavior. A3 owns the Store-level
> module read contract.

> Phase A3 Store-level Module Configuration (2026-08-13): additive Flyway V13
> introduces Store-scoped `store_modules` as the canonical Store module state
> source. `/api/v1/stores/{storeId}/context` now includes
> `module_configuration`; `/api/v1/stores/{storeId}/modules` exposes the same
> canonical read contract; `/api/v1/admin/stores/{storeId}/modules` is a
> bounded admin configuration contract. A3 separates environment capability,
> Store module state, runtime mode and user authorization, while retaining
> legacy runtime gating until A6/A7. Exact-SHA Staging
> `c1b5e7681f24a11fbf99293567b3da08076fa3b6` applied V13 and passed A3
> acceptance after the bounded runtime DI repair PR #140; no additional public
> endpoint or DTO was introduced by the repair.

> Phase A7 Frontend Module Gating (2026-08-14): no new public API is added.
> The frontend now consumes `/api/v1/stores/{storeId}/context`
> `module_configuration` as the canonical Store-scoped source for route,
> page and navigation gating. Legacy frontend feature configuration remains an
> environment/platform compatibility input only, not a Store module source.
> Store-module frontend denials align to A6 semantics:
> `MODULE_DISABLED`, `MODULE_CONFIGURATION_INVALID`, and
> `MODULE_ENVIRONMENT_CAPABILITY_MISSING`.

> Phase A4 Store Profile Contract (2026-08-13): additive Flyway V14 introduces
> database-backed `store_profiles`, `store_profile_versions`, and
> `store_profile_artifacts`. Store Profile versions are safe configuration
> templates with canonical JSON, deterministic fingerprints, immutable
> published/reviewed/ready content, A1/A2 module validation and prohibited-data
> scanning. A4 adds read-only Owner endpoints
> `GET /api/v1/store-profiles` and
> `GET /api/v1/store-profiles/{profileCode}/versions/{profileVersion}`. It does
> not add a Store provisioning writer, Store activation workflow, credential
> delivery, hardware binding, Production action, Chinatown, Sainte-Catherine,
> or A6/A7 runtime module gating.

> Phase A5 Store Profile Data (2026-08-13): the bounded V15 seed-literal
> repairs and Profile fingerprint JDBC CHAR type repair are merged. Exact-SHA
> Staging `3440fddad7571409c66189e44976658921e5de1f` runs Flyway V15, and the
> existing read-only Owner Profile endpoints expose
> `ST_DENIS_CANONICAL_PROFILE/v1` with fingerprint
> `af1a8f34cd156c1987b74ec1a9a22ddfd004859c617937b7d53f05e16e762602`. The
> profile is a safe versioned template only; these endpoints do not materialize
> a Store, issue auth material, bind printers/devices or mutate Production.

> Phase A5.5 Menu Management Configurability (2026-08-14): the previously
> planned A5.5 UML baseline is deferred to A5.6. A5.5 adds dynamic
> Store-scoped Combo Groups/Components, Category management, and Station
> management. Flyway V16 introduces `store_combo_groups`, extends
> `store_combo_components`, and extends `stations` with bilingual names and
> controlled station type. The Store Combo Configuration API now accepts a
> generic `groups[]` payload; the legacy flat `components[]` toggle payload
> remains as a rollback-compatible bridge. Category/station mutations use the
> same Store-scoped Menu Management authority and advance `stores.menu_revision`
> / `stores.menu_updated_at` in the same transaction. Production remains
> no-mutation.
>
> A5.5 Owner acceptance repair (2026-08-14): frontdesk clients must include the
> complete A5.5 `combo_configuration` group/component metadata in their menu
> content-hash projection. Store Combo group ordering/default changes must be
> observed through the normal menu revision + full snapshot refresh path; do
> not bypass `MENU_CACHE_HASH_MISMATCH`. Dynamic groups such as Drink are
> rendered from `combo_configuration.groups[]` generically rather than
> hardcoded to Egg/Side.

> Phase A6 Backend Module Gating (2026-08-14): Store-scoped business APIs now
> use the canonical module-access contract after authentication, Store/
> Organization access and role permission checks. `store_modules` is the Store
> module source; environment feature flags and print mode are environment/
> runtime capability inputs. Module denials return HTTP 403 with
> `MODULE_DISABLED`, `MODULE_CONFIGURATION_INVALID` or
> `MODULE_ENVIRONMENT_CAPABILITY_MISSING`. Legacy `FEATURE_DISABLED` remains
> for non-Store environment gates such as developer tools. No endpoint path or
> request DTO is changed by A6, and no Flyway migration is added.

> Final productization Phase A0 boundary (2026-08-13): Size configuration uses
> the existing menu option/modifier APIs rather than a second size engine.
> `MenuItem -> SizeVariant[1..N]` is represented by `menu_item_options` rows
> with `option_group=SIZE`, `option_type=size`, stable `option_code`, bilingual
> names, `sort_order`, `is_active`, and `price_delta`. Default Size is derived
> as the first active Size by catalog order. No public DTO shape or Flyway
> migration is introduced by A0.

> Production three-reliability promotion boundary (2026-08-12): exact
> application SHA `3ec4d88a47f68e05b92d9246bfd63af2d1f297f9` is deployed to
> Production. No public endpoint or DTO changed in this promotion. PAD_DIRECT,
> menu catalog, offline snapshot, PrintJob/outbox and Print Center API
> contracts remain as documented below. Production retained its own
> `PAD_DIRECT` configuration; Staging `MOCK` configuration was not copied.

> Owner field-test three-reliability repair boundary (2026-08-11): no public
> endpoint or DTO changed. PAD_DIRECT still uses the existing
> pending/claim/start-print/payload/complete/fail/release surface; the Android
> worker now requests a shorter pre-output `CLAIMED` lease while preserving the
> longer `PRINTING` lease for ambiguous physical output. Automatic printing
> still enters the durable outbox and returns independently of order submission;
> repository dispatch is now Store+printer keyed, same-key FIFO and bounded by
> the configured print executor. Menu catalog API shape is unchanged; Pad/Web
> clients use the existing revisioned catalog plus local IndexedDB snapshots for
> revision-aware, offline-first refresh.

> Owner field-test printing repair boundary (2026-08-11): no endpoint or DTO
> changed. PAD_DIRECT keeps the existing pending/claim/start-print/payload/
> complete/fail/release API surface. The Android worker lifecycle repair keeps
> an in-flight job generation alive across app pause/stop so the existing API
> can receive complete/fail/recovery calls; it does not create blind
> `PRINTING` reclaim or any new physical-printer authority.

> TWIN-001 approved reconstruction tooling adds no endpoint or DTO. The
> Staging-only staff step reuses `/auth/login`, Store-scoped Staff Admin
> list/update/create, and `/auth/logout`; all passwords enter through an
> inherited mode-0600 descriptor and remain independent from Production.
> Menu/table/KDS/logical printing/device topology projection is a guarded
> operational tool, not a public API.

> Historical TWIN-001 manifest v2 boundary (2026-08-10): no API was added or changed.
> The completed read-only manifest loop creates no reconstruction endpoint or
> write authorization at that checkpoint. Historical stop:
> `TWIN-001_MANIFEST_V2_RECONSTRUCTION_READY_WAITING_FOR_STAGING_RECONSTRUCTION_APPROVAL`.

> TWIN-001 reconstruction boundary (2026-08-10): reconstruction approval did
> not create a new API. Pre-write validation stopped before runtime entry
> because the retained manifest is not a complete, V7-schema-consistent writer
> input. Local verification passed the intended `V7 -> V10` forward path, but
> no reconstructed Twin or API smoke ran. The historical NO-GO stop was
> `TWIN-001_RECONSTRUCTION_NO_GO_WAITING_FOR_MANIFEST_COMPLETION_READ_APPROVAL`.
> See the
> [immutable NO-GO evidence](../docs/archive/governance-pre-simplification/runtime/TWIN-001_STAGING_RECONSTRUCTION_SCHEMA_NO_GO_EVIDENCE.md).

> TWIN-001 inventory boundary (2026-08-10): the Owner-approved Production
> St-Denis configuration read is recorded in the [sanitized parity manifest](../docs/archive/governance-pre-simplification/runtime/ST_DENIS_TWIN_PARITY_MANIFEST.md)
> and [inventory evidence](../docs/archive/governance-pre-simplification/runtime/TWIN-001_PRODUCTION_INVENTORY_EVIDENCE.md).
> This is repository/evidence documentation only: no API contract changed and
> no endpoint performs Staging reconstruction, Twin Sync, Production read,
> deployment, migration, restart, or business-data mutation.

> Browser transport note (2026-08-10): loopback SSH-tunnel deployments must
> preserve the browser-visible Host including an explicit port when proxying
> `/api/` and `/ws`. Otherwise Spring can classify a same-origin login as CORS
> and reject it before the authentication controller. This transport repair
> does not change any authentication, role, Organization, Store, or endpoint
> contract; API-only acceptance does not establish browser UI acceptance.

> Staging route update (2026-08-10): the existing synthetic St-Denis topology
> and browser-equivalent evidence are Twin foundation evidence only. TWIN-001
> parity planning is current; no Production configuration read or runtime
> mutation is authorized by this documentation change.

> Allô Android bundled transport: the `allo-test` backend profile additionally
> allows the exact Origin `https://restaurant-pad.local` for `/api/**`. HTTP,
> lookalike hosts and alternate ports are not accepted. This does not broaden
> the separate `template-test` profile or change authentication, Store scope,
> device proof or authenticated STOMP. Allô ingress already accepts the bundled
> Origin on `/ws`; the APK uses `wss://pos.allonouilles.com/ws`.

## Runtime acceptance boundary

The synthetic Staging topology/source evidence is not a public API acceptance
claim. STG-005A/STG-005B are guarded operational actions; PR #95/#97's
`owner-login-acceptance` reuses existing auth/workspace/overview/logout
contracts only. Exact Staging `1a3f2e...` deployed the proxy repair and passed
both the secret-safe API path and real-Chrome browser-equivalent acceptance.
The former Owner manual Phase-A gate is preserved but deferred by the TWIN-001
priority. Chinatown onboarding and menu clone remain blocked until the future
Twin, field-test and explicit resume gates are complete.

## Release and promotion boundary

Release identity and promotion are governance contracts, not API endpoints.
The current [repository authority and Production policy](../docs/governance/AUTHORITY.md)
requires an immutable Owner-approved release batch with exact artifacts,
Staging acceptance, migration scope, backup, rollback and post-deploy checks.
Archived Agile Loop material is historical context only. No API call silently
synchronizes Staging, deploys Production, restores a database, or activates a
Store.

This document defines the current API endpoints for the restaurant system.

## Base URL
/api/v1

## Authentication Context

The primary authenticated request contract is:

```text
Authorization: Bearer <JWT access token>
```

`AuthTokenFilter` validates the access token, loads the active user and role,
and installs the authenticated request context. Backend authorization then
enforces role, Organization membership, Store membership and capability checks
server-side as required by each API.

`X-User-Id` is a legacy/local compatibility fallback controlled by
`app.auth.x-user-id-fallback-enabled`. It is not the production authentication
contract and shared/production-like environments must keep the fallback
disabled through their safety configuration. New API design must not depend on
this header.

## Store Access Scope

Backend store access is enforced by `StoreAccessService`.

- `organization_memberships` grants organization-level access, primarily for owners.
- `store_memberships` grants store-level access for managers, frontdesk, kitchen, noodle, and pass/runner users.
- `users.store_id` remains a legacy/default store, but new authorization checks should not depend on it alone.
- `ADMIN` is treated as platform/legacy admin and can access all stores.
- `OWNER` can access stores inside active organization memberships.
- Store-scoped APIs must return `403` when the authenticated user cannot access the requested store.

### Current User Workspaces

GET `/me/workspaces`

Returns the organizations and stores available to the current authenticated user.

### Store Context

GET `/stores/{storeId}/context`

Returns store context only if the current user is authorized for that store. URL `storeId` is never considered proof of access.

The response includes canonical Store module configuration:

- `status`
- `lifecycle_status`
- `operational_state` (`LIVE` or `NOT_LIVE`)
- `is_live` (true only for canonical `active` + `ACTIVE`)

- `module_configuration.store_id`
- `catalog_version`
- `dependency_graph_version`
- `valid`
- `validation_status`
- `environment_capabilities`
- `hardware_capabilities`
- `modules[]`
- `validation_issues[]`

`/me/workspaces` intentionally remains a lightweight Store/Organization list
and does not duplicate the module configuration payload. Each Store workspace
does include the same `operational_state` and `is_live` lifecycle fields.

### Store Module Configuration

GET `/stores/{storeId}/modules`

Returns canonical Store module state for authorized users with Store access.
The payload separates:

- environment capability;
- hardware capability;
- Store module state;
- legacy Store runtime mode/flag where applicable;
- validation issues.

PUT `/admin/stores/{storeId}/modules`

Request:

```json
{
  "store_id": 1,
  "modules": [
    {
      "module_key": "KDS",
      "enabled": false
    }
  ]
}
```

Rules:

- requires authenticated Store access plus `ADMIN_STORE_CONFIG` manager/owner
  authority;
- rejects unknown modules;
- rejects duplicate module updates;
- rejects disabling core modules for an active Store;
- validates the resulting Store module graph with the A2 validator;
- does not change menu revision, pricing, combo configuration, printing
  runtime mode, devices, printer endpoints, orders, receipts or reports.

## Modules
- Orders
- Kitchen
- Inventory
- Prep
- Menu
- Users & Stations

---

## Orders

### Order Status Definition
`draft`, `submitted`, `preparing`, `ready`, `picked_up`, `completed`

### Create Order
POST /orders

Current order representation:
- Combo 不是单独 `menu_item`；当前 POS 把主商品写入 `order_items`，把套餐升级、
  Store Combo 蛋/小菜选择写入该行的 `order_item_options` 快照
- 旧的真实多行套餐仍可用 `combo_group_no` 分组；不能要求新客户端把每个
  免费组件额外提交成收费 order line
- 真实小菜厨房任务由后端根据已选稳定 Combo component 生成
- `combo_role` 支持：`main`, `combo_side`, `combo_egg`, `standalone`
- 订单项与选项响应应返回双语快照字段
- 历史订单展示必须使用快照，不依赖当前菜单主数据
- 订单项应返回 `category_code_snapshot`
- 订单选项应返回 `option_type_snapshot`

### In-store Price Snapshot Contract

For initial submission and add-only Update, `unit_price_snapshot` is the frozen
**base price per item**, before Size/Combo/Add-on deltas. An option's `quantity`
is its count per item/bowl. The backend calculates and persists:

```text
line_amount = (unit_price + sum(option.price_delta * option.quantity)) * item.quantity
subtotal_amount = sum(active line_amount)
tax = subtotal_amount * 0.14975, rounded once to cents with HALF_UP
total_amount = subtotal_amount + tax
```

The selected Store catalog supplies effective Size/Combo policy, component and
Add-on prices; no fixed price is implied by examples in this document. Both
frontend submission paths serialize the same captured base/option snapshots.
A later menu refresh does not silently replace an existing draft quote. Current
Store/identity/eligibility checks and canonical Add-on stale-price rejection
still apply; canonical Removes must be free. This contract does not authorize
recalculating old submitted lines, orders, reports or PrintJobs. Uber/Kitchen
Mirror keeps its separate financial-snapshot contract.

Receipt amounts use persisted totals and `order_items.line_amount`. When the
receipt expands quantity into per-bowl blocks, it allocates the stored line's
integer cents, including any remainder, so those blocks sum exactly to that
line. Full receipts derive tax from persisted total minus subtotal. Legacy update
receipts apply the same tax utility to the exact added batch's stored lines.

New Allô `FRONTDESK_RECEIPT` update contexts additionally freeze
`update_subtotal` and `update_total` inside the existing locked add-only order /
outbox transaction. Under the current zero-discount, fixed-rate in-store
contract, added subtotal is the sum of that active batch's stored lines and
added total is rounded whole-order total minus the rounded previous active
subtotal's total. Printed tax is that frozen added total minus added subtotal,
labelled as order rounding. Example: previous25.48/29.30, new whole31.46/36.17
produces update5.98/6.87 with tax0.89, rather than independently rounded6.88.
This allocates cents to the existing order amount; it changes no price/tax rate
or persisted order total. Unsupported discounts, inconsistent whole amounts,
partial monetary fields, non-cent/negative amounts or a batch subtotal mismatch
fail closed. Historical contexts with both new fields absent retain their
original batch rounding; existing saved Jobs/bytes are never rewritten.

### Submit Order
POST /orders/{id}/submit

### Get Order
GET /orders/{id}

Order detail should include:
- snapshot-based item names/options
- kitchen progression when applicable
- beverage progression when applicable
- item notes and instructions
- nullable `order_notes` for the enabled Allô in-store receipt contract
- modified-after-submit flags when applicable
- order header and timestamps

### Complete Order
POST /orders/{id}/complete

### Post-Submit Add-Only Update Rule
For orders in `submitted`, `preparing`, or `ready` status, existing items are immutable after they have been submitted.

- Existing item quantity, options, notes, and deletion are locked.
- Legacy `POST /orders/{id}/items`, item `PUT`, quantity `PUT`, and item `DELETE` endpoints accept draft orders only.
- New items are added atomically through `POST /orders/{id}/updates` with an `idempotency_key`.
- One update request creates one `order_update_batches` revision and tags each new item with `order_update_batch_id`.
- The automatic GRAB update ticket contains only items from that exact update batch.
- Automatic FRONTDESK_RECEIPT_UPDATE also contains only items/options from
  that exact update batch and shows batch-only subtotal/tax/total. HOT_KITCHEN
  update is generated only when the batch has eligible content.
- Manual order reprint always renders the complete current order.

### Create Submitted Order Update
POST `/orders/{id}/updates`

Request:
- `idempotency_key` (required)
- `items` (new items only; may be empty for a changed Allô whole-order note)
- `order_notes` (optional Allô in-store string, at most 2000 characters;
  missing/null preserves the current note, empty/blank explicitly clears it)
- `expected_revision` (required whenever `order_notes` is supplied)

The same `order_id + idempotency_key` returns the previously created batch and does not duplicate items, tasks, inventory deductions, or print jobs.

Allô note-aware updates lock the order and compare `expected_revision` to
`current_revision`; stale content returns409 `ORDER_REVISION_STALE`. They
persist a hash of the notes, expected revision and new item payload. An identical
retry returns the original batch before the revision check; reusing its key for
different content returns409 `IDEMPOTENCY_CONFLICT`. Legacy add-only clients
retain their existing behavior and never clear a note they did not send.
A note-only update preserves existing lines, tasks, amounts and status, advances
the normal update revision and dispatches only a clearly labelled GRAB update.
It does not generate a zero-amount FRONTDESK receipt. Initial creation,
idempotent submission and draft-header replacement also accept `order_notes`.
Blank/absent initial notes keep the previous submission hashes compatible.
The frontend stores the complete frozen update request in the existing local
draft before sending it. Refresh/reopen confirms that same request before new
edits; an unknown transport result never rotates its identity or payload.

New Allô GRAB contexts freeze the whole-order note with an explicit capture
marker. GRAB and GRAB_UPDATE omit the restaurant-name line and stably sort
eligible lines by snapshot SKU `AN_A1` through `AN_E…`, comparing the numeric
suffix numerically. Missing/invalid codes follow valid codes in their original
relative order; distinct modifier/note lines remain distinct. Update output
contains only the current batch. Item notes remain under their own line. A
nonblank whole-order note appears once after all lines: initial, current or
updated labels distinguish its meaning; an explicit clear prints a clear notice.
Old contexts without the marker do not read live notes, and saved original-copy
artifacts remain unchanged. FRONTDESK ordering, header and amounts are unchanged.

### Order Print Options
GET `/orders/{id}/print-options`

Returns renderer-backed module options with availability and an unavailable reason based on feature, store mode, assignment, and printer configuration.

The Store-scoped print history/options management endpoints require the
`PRINTING` module and canonical LIVE Store lifecycle, but do not require a
physical printer capability merely to read configuration or diagnostics.
Runtime dispatch and reprint still enforce the selected mode, enabled output
role, policy, assignment, device, and physical capability where applicable.

Enabled output roles are evaluated independently. An excluded/disabled
`GRAB`, `FRONTDESK_RECEIPT`, or `HOT_KITCHEN` role is `NOT_REQUIRED` and does
not make the whole Printing module unavailable. In `MOCK`, an enabled role can
create and render a Store-scoped PrintJob without a printer row, endpoint, or
hardware binding; no socket/TCP transport is attempted.

### Store Printing Modes

### Manual reprint and verified originating Pad (V30)

- `POST /api/v1/orders/{id}/reprint`: retains `receipt_type` and optional
  `printer_id`, adds required `idempotency_key` (8–128 ASCII letters/digits,
  underscore or hyphen), optional `confirmation_fingerprint`.
- `POST /api/v1/admin/printing/jobs/{id}/reprint`: JSON body with the same
  key/confirmation fields. Both endpoints create a **new** PrintJob, never
  reset the source job. Job reprint copies its frozen rendered snapshot;
  order reprint still renders the complete current order.
- Same intent replays return the same new job. Reusing a key for a changed
  user/device/source/module/printer conflicts. Existing Store permissions
  remain mandatory. Active same-Store/order/module PENDING/CLAIMED/PRINTING
  jobs return HTTP 409 `REPRINT_CONFIRMATION_REQUIRED`, with `data` containing
  `confirmation_fingerprint` and `active_jobs` (job_id, status, module,
  claimed_device_id, preferred_device_id, age_seconds, created_at,
  printing_started_at). Confirmation rechecks the current locked state.
- PENDING/CLAIMED/PRINTING are queued/in-progress, not failures or completion.
  Only PRINTED is completion; request timeout and ambiguous native output are
  operator-review/unknown outcomes. UI tracks the returned new job ID and
  preserves its request key after a lost response.
- PAD_DIRECT order `idempotent-submit`, `submit`, `updates`, and both reprint
  requests additionally require `X-Print-Device-Id`, `X-Print-Timestamp`,
  `X-Print-Signature`. Normal Bearer authorization is unchanged. These proof
  headers are produced by the narrow native `attestPrintRequest` bridge, not
  by exposing a device token to JavaScript. POST path, exact body bytes,
  Authorization header digest, device ID and timestamp are HMAC-bound using
  `PRINT_ORIGIN_V1`; allowed clock age is 90 seconds, future skew 15 seconds.
  Backend validates ACTIVE, enabled, same Store/Organization device. Proof
  failure is HTTP 403 `PRINT_ORIGIN_INVALID`. MOCK/REAL without proof retain
  existing behavior; a supplied proof is always validated.
- V30 response additions: `preferred_device_id`, `preferred_device_until`,
  `reprint_source_job_id`, `printing_started_at`. Origin survives the dispatch
  outbox. New PENDING PAD_DIRECT jobs prefer the originating Pad for 10 seconds;
  queue filtering happens before pagination, and claim enforces the same
  condition. Expired preference permits any active same-Store Pad. Expired
  CLAIMED leases remain reclaimable; PRINTING never automatically fails over.
- Existing APKs without attestation cannot submit operational PAD_DIRECT
  requests to this contract. Use the matching bundled APK; no automatic install.

### Store mode behavior

Print Center stores the active mode in `stores.printing_mode`.

The shared service may additionally receive an environment-specific
`app.printing.allowed-modes` ceiling and
`app.printing.endpoint-configuration-enabled` policy. Defaults preserve the
existing four-mode contract. A restricted environment rejects a Store mode or
printer endpoint write outside its configured policy before persistence or
dispatch; this is a deployment safety boundary, not a Store-specific business
branch.

- `REAL`: backend renders and sends ESC/POS TCP to the configured printer.
- `MOCK`: backend renders, stores preview text, and marks jobs printed without socket access.
- `PAD_DIRECT`: backend renders and stores `PENDING` print jobs for Android Pad local printing. Backend must not open TCP printer sockets in this mode.
- `DISABLED`: backend cancels automatic print jobs without physical printing.

`PAD_DIRECT` only changes where printing is executed. It does not change order submission, order update, manual reprint, or receipt rendering semantics.

New dine-in receipt snapshots may begin with `[[TOP_FEED_16MM]]` plus a newline.
This is one layout marker for an additional 16mm top margin, consumed once by
MOCK preview and both ESC/POS encoders. It is not printed as text or a blank
text line. A new dine-in reprint adds it to copied content without modifying the
historical source job. Endpoints and DTO fields are unchanged.

### Printing Display Rules

Phase A11 adds Store-scoped Printing Display Rules. These endpoints configure
only receipt/ticket wording for the three reviewed output modules:
`GRAB`, `FRONTDESK_RECEIPT`, and `HOT_KITCHEN`.

They do not configure printer endpoints, physical devices, printer assignment,
print mode, order totals, payment, reporting, authorization, job state,
queueing, retry, routing eligibility, or hardware readiness.

GET `/api/v1/admin/printing/display-rules?store_id={storeId}`

Returns the Store's active rule revision, optional draft revision, and revision
history. The response includes:

- `store_id`
- `rule_set_id`
- `active_revision_id`
- `active_revision`
- `draft_revision`
- `revisions[]`
- `addon_aliases[]`: read-only `{code,name_zh,default_print_text,source}` projection
  from this Store's Menu/Combo identities and retained published legacy aliases.
- `schema_version`
- `fingerprint_sha256`

POST `/api/v1/admin/printing/display-rules/validate`

Validates a structured rule document without publishing it. Validation rejects
unknown outputs, duplicate/blank aliases, unknown structured fields,
operational keys such as printer/device/credential/order-payment fields, and
executable/script-like content.

MODIFIER_ADD values may be `[existing_code, null]` to remove only the custom
alias. Draft save and publish reject unknown/duplicate Add-on codes with
`PRINTING_ADDON_IDENTITY_READ_ONLY`. Menu owns identity; these APIs never create,
rename or delete Menu Add-ons. `formatting.addon_fallback=CANONICAL_SNAPSHOT`
selects snapshot-name fallback for new versions; legacy revisions are preserved.

POST `/api/v1/admin/printing/display-rules/preview`

Validates a structured rule document and returns sanitized preview text for the
requested output module and sample scenario. Preview is render-only and creates
no order, printer assignment, PrintJob, device action or physical output.

POST `/api/v1/admin/printing/display-rules/draft`

Saves a Store-scoped draft revision. Drafts are versioned configuration
candidates only and do not affect live printing until published. A rule set
has at most one mutable DRAFT; repeated saves update that DRAFT. Historical
content may be reused by a later rollback revision even when its
`fingerprint_sha256` matches an older PUBLISHED revision. When the submitted
content already equals the active revision, no revision is created and the
endpoint returns the active PUBLISHED revision with
`lifecycle_result=ALREADY_ACTIVE`. A normal draft save returns
`lifecycle_result=DRAFT_SAVED`.

POST `/api/v1/admin/printing/display-rules/publish`

Publishes a valid draft as the Store's active revision. Published revisions are
protected from content rewrites; later edits create another draft/revision.
Publishing changes that existing DRAFT to PUBLISHED and atomically advances
`active_revision_id`; it returns `lifecycle_result=PUBLISHED`. Prior published
revisions remain immutable history. Lifecycle/constraint races return HTTP 409
with a stable Printing Display Rule conflict code instead of a generic HTTP
500.

Rule document shape is structured, not executable:

```json
{
  "schema_version": "PRINTING_DISPLAY_RULES_V1",
  "outputs": ["GRAB", "FRONTDESK_RECEIPT", "HOT_KITCHEN"],
  "item_aliases": [
    {
      "item_sku": "beef_chow_mein",
      "outputs": {
        "GRAB": "牛炒",
        "FRONTDESK_RECEIPT": "牛肉炒面",
        "HOT_KITCHEN": "牛炒"
      }
    }
  ],
  "dictionaries": {
    "SIZE": [
      {
        "semantic_code": "LARGE",
        "match_codes": ["size_large", "large"],
        "match_zh": ["大", "大碗"],
        "match_en": ["large"],
        "outputs": {
          "GRAB": "大",
          "HOT_KITCHEN": "大",
          "FRONTDESK_RECEIPT_ZH": "大碗",
          "FRONTDESK_RECEIPT_EN": "Large"
        }
      }
    ],
    "NOODLE_TYPE": [
      {
        "semantic_code": "ER_XI",
        "match_zh": ["二细"],
        "outputs": {
          "GRAB": "二",
          "HOT_KITCHEN": "二"
        }
      }
    ],
    "SPICINESS": [
      {
        "semantic_code": "LESS_SPICY",
        "match_codes": ["spicy_less"],
        "match_zh": ["少辣"],
        "outputs": {
          "GRAB": "（少s）",
          "HOT_KITCHEN": "（少s）",
          "FRONTDESK_RECEIPT": "少辣"
        }
      }
    ],
    "MODIFIER_ADD": [["tea_egg", "+蛋"]],
    "MODIFIER_REMOVE": [["green_onion", "走葱"]]
  },
  "conditional_overrides": [
    {
      "condition": {
        "item_sku": "zha_jiang_noodle",
        "dictionary": "NOODLE_TYPE",
        "semantic_code": "LEEK_LEAF"
      },
      "omit": true
    }
  ],
  "formatting": {
    "fried_quantity_symbol": "×",
    "single_noodle_quantity": "×1",
    "multi_noodle_quantity": "×",
    "addon_quantity_marker": "x",
    "green_compression": "ONION_CILANTRO_TO_QING",
    "frontdesk_combo_prefix": "combo"
  },
}
```

Menu Management exposes the Printing Display Rules tab and item-specific aliases
for the same canonical outputs. The old Printing Settings page links to that
same-Store tab; endpoint paths and printing permissions are unchanged. Missing
item aliases fall back to frozen submitted order/menu labels.

Auth `permissions` exposes enum names, including `ADMIN_PRINTING_MANAGE` and
`ADMIN_STORE_CONFIG`; the moved editor uses these actual response identifiers.
`ADMIN_MENU_MANAGE` alone cannot mount or authorize the printing editor.

GRAB task creation, HOT_KITCHEN and preview share rule-first spicy resolution.
For SPICINESS, a nonblank configured output (including NO_SPICY `（走s）`) wins
before legacy suppression; an explicit empty string hides the kitchen token,
while missing/null inherits the legacy fallback at runtime. Structured
SPICINESS writes still require textual output values; this does not make null
a new accepted write format. The unchanged default NO_SPICY kitchen columns
are empty. FRONTDESK_RECEIPT uses its own customer wording,
for example `不辣`. No Store revision changes another Store or a global/Profile
default. Publishing affects future snapshots; existing rendered jobs and frozen
GRAB task instructions are not rewritten.

Frontdesk full/Update receipts explicitly show recorded SOUP_BASE choices,
including zero-price choices, using snapshot group/type/stable-code identity and
its FRONTDESK_RECEIPT output or frozen bilingual label. They never use kitchen
soup shorthand or today's menu to infer history. Missing old vegetable-noodle
selection is `汤底：未记录`; other items without soup choices gain no such line.
A11 display rules cannot change routing or eligibility.
Modifier dictionaries follow the same optional-override rule: a valid ADD_ON
or REMOVE without a matching dictionary entry remains kitchen-visible through
its frozen `OrderItemOption` label. Unknown modifier codes are not rejected by
the renderer. The preview endpoint applies the same resolver; its existing
`modifier_add_codes` and `modifier_remove_codes` values act as visible sample
labels when no dictionary override exists because preview has no historical
order snapshot.
The canonical rule document does not accept `item_code`, `output_aliases`,
lowercase dictionary keys, raw templates, regex fields, scripts, or
`conditional_rules`; use `item_sku`, `outputs`, uppercase dictionary names and
`conditional_overrides`.

PAD_DIRECT complete/fail keeps its existing job-state contract. Printer health
timestamps are updated only through a printer lookup scoped to the durable
job's Store; a missing or out-of-scope printer does not redirect the health
write to another Store.

Printer configuration writes are Store-scoped. `PUT
/api/v1/admin/printing/printers/{id}` requires access to the request Store and
the existing printer row must already belong to that same Store. A mismatched
printer ID is rejected; the endpoint cannot transfer a printer config between
Stores by changing `store_id`.

### Pad Direct Device APIs

Admin/device registration:

- `POST /api/v1/devices/register`
  - Auth: normal Bearer token with store admin configuration access.
  - Request: `store_id`, `device_name`, `device_type`, `app_version`, `platform`.
  - Response includes `device_id` and one-time `device_token`.
  - Backend stores only a SHA-256 hash of the token.
- `POST /api/v1/devices/heartbeat`
  - Auth: `X-Device-Id`, `X-Device-Token`.
  - Updates `last_seen_at` only when stale by at least 30 seconds, and updates
    `app_version` / `platform` when changed.
- `GET /api/v1/admin/printing/devices?store_id={storeId}`
  - Auth: normal Bearer token with store admin configuration access.
  - Returns registered store devices without token secrets, including
    `id`, `device_name`, `store_id`, `organization_id`, `platform`,
    `app_version`, `status`, `is_active`, `last_seen_at`, `created_at`, and
    `updated_at`.
- `PATCH /api/v1/admin/printing/devices/{deviceId}/rename?store_id={storeId}`
  - Auth: normal Bearer token with store printing management/config access.
  - Request: `device_name`.
  - Renames the device without rotating credentials.
- `POST /api/v1/admin/printing/devices/{deviceId}/disable?store_id={storeId}`
  - Auth: normal Bearer token with store printing management/config access.
  - Soft-disables the device with `status = DISABLED`, `is_active = false`.
- `POST /api/v1/admin/printing/devices/{deviceId}/revoke?store_id={storeId}`
  - Auth: normal Bearer token with store printing management/config access.
  - Soft-revokes the device with `status = REVOKED`, `is_active = false`.
  - Disabled/revoked devices fail device-authenticated runtime calls with `403`.

AL-005B is an `IN_MAIN` provisioning plan, not an additional API. PR #68 adds
no endpoint, DTO, migration, device write, token operation,
pairing, or Worker behavior. Versioned Store Profiles must not carry device IDs,
tokens, pairing state, `last_seen_at`, auto-print preferences, Worker state, or
printer endpoints. Existing code has no per-device module assignment: every
active paired Pad can consume eligible PAD_DIRECT jobs for its Store. A future
read-only planner may expose only sanitized readiness counts/diagnostics after a
separately reviewed contract.

Pad print queue:

- `GET /api/v1/stores/{storeId}/printing/jobs/pending?limit=25`
  - Auth: `X-Device-Id`, `X-Device-Token`.
  - Returns eligible `PAD_DIRECT` PENDING jobs (including originating-Pad
    preference filtering) or expired CLAIMED leases. Never PRINTING.
- `POST /api/v1/printing/jobs/{jobId}/claim`
  - Auth: `X-Device-Id`, `X-Device-Token`.
  - Request: `client_attempt_token`, optional `lease_seconds`.
  - Atomically changes the job to `CLAIMED`; concurrent devices receive `409`.
- `POST /api/v1/printing/jobs/{jobId}/start-print`
  - Auth: `X-Device-Id`, `X-Device-Token`.
  - Request: `client_attempt_token`, optional `lease_seconds`.
  - Atomically changes the unexpired claimed job to PRINTING for the same
    device/attempt; a stale/reclaimed/expired attempt receives 409. A retry for
    the same already-PRINTING owner remains idempotent and extends its lease.
- `GET /api/v1/printing/jobs/{jobId}/payload`
  - Auth: `X-Device-Id`, `X-Device-Token`.
  - Only the claiming device can read payload.
  - Returns `rendered_text_snapshot` and `escpos_payload_base64`.
- `POST /api/v1/printing/jobs/{jobId}/complete`
  - Auth: `X-Device-Id`, `X-Device-Token`.
  - Request: `client_attempt_token`, optional `raw_result`.
  - Marks the job `PRINTED`.
- `POST /api/v1/printing/jobs/{jobId}/fail`
  - Auth: `X-Device-Id`, `X-Device-Token`.
  - Request: `client_attempt_token`, `error_code`, `error_message`, optional `raw_result`.
  - Marks the job `FAILED` and increments `retry_count`.
- `POST /api/v1/printing/jobs/{jobId}/release`
  - Auth: `X-Device-Id`, `X-Device-Token`.
  - Request: `client_attempt_token`, optional `reason`.
  - Returns the job to `PENDING`.

### Today Order History
GET `/frontdesk/orders/today?store_id=1&limit=100`

Returns lightweight summaries for today's orders. Order detail is loaded separately through `GET /orders/{id}`.

---

## Kitchen

### Get Tasks
GET /kitchen-tasks

Task response should use snapshot fields:
- `item_name_snapshot_zh`
- `item_name_snapshot_en`
- `special_instructions_snapshot`

### Kitchen Task Status Definition
`pending`, `in_progress`, `ready_for_pickup`, `served`, `cancelled`

### Complete Task
POST /kitchen-tasks/{id}/complete

Compatibility alias:
- for MVP this means mark item `ready_for_pickup`

### Start Task
POST /kitchen-tasks/{id}/start

### Mark Ready For Pickup
POST /kitchen-tasks/{id}/ready-for-pickup

### Mark Served
POST /kitchen-tasks/{id}/served

### Get Ready Orders
GET /orders/ready

### Mark Picked Up
POST /orders/{id}/pickup

### KDS APIs
- GET `/kds/noodle-display`
- GET `/kds/hot-kitchen`
- GET `/kds/pass`
- GET `/kds/frontdesk-beverages`
- GET `/kds/serving-shelf`
- GET `/kds/history`

---

## Frontdesk Beverage

### Beverage Item Status Definition
`pending`, `preparing`, `ready`, `served`, `cancelled`

### Beverage Board
GET `/frontdesk/beverages`

Default behavior:
- show frontdesk-managed beverage items for one store
- include `DRINK`, `ALCOHOL`, and taskless `MILK_TEA`
- use order/item snapshot fields only

### Start Beverage Preparation
POST `/frontdesk/beverages/{orderItemId}/start`

### Mark Beverage Ready
POST `/frontdesk/beverages/{orderItemId}/ready`

### Mark Beverage Served
POST `/frontdesk/beverages/{orderItemId}/served`

### Cancel Beverage Item
POST `/frontdesk/beverages/{orderItemId}/cancel`

---

## Dining Table Soft Delete

`GET /frontdesk/dining-tables?store_id=...` and
`GET /admin/platform/dining-tables?store_id=...` return only tables whose
`is_active` is not false (legacy null remains compatible).
`POST /admin/platform/dining-tables` always creates an active table. POST/PUT
with explicit false is rejected: deletion uses the dedicated endpoint.
`PUT /admin/platform/dining-tables/{id}` cannot reactivate a deleted table,
even when an old client sends `is_active=true`.

`DELETE /admin/platform/dining-tables/{id}?store_id=...` returns the soft-deleted
DiningTable in the normal ApiResponse. It requires the existing
ADMIN_STORE_CONFIG and TABLE_MANAGEMENT checks for the same Store, performs no
physical DELETE, and is idempotent for an existing tombstone. An unfinished
dine-in order on the full table, A/B or legacy code aliases rejects deletion
with a clear finish/cancel message, including empty drafts and null statuses.
Row locks serialize deletion with order entry and draft submission, including
legacy case/whitespace variants without rewriting stored order values. Names/codes
with outer whitespace, or both name and code blank, are rejected on save. Store-scoped `dining_table.changed`
reuses the existing Frontdesk WebSocket topic after commit. Deleted
names/codes cannot be reused by a new table or rename because table_no retains
the raw legacy identity. Existing unchanged live duplicate codes remain valid.

Known inactive contexts are rejected at order creation/submission/context writes;
no cached frontend record grants access. Historical orders, sales and frozen
print snapshots remain unchanged and readable. No database migration is needed.

## Dining Table Split Labels

Existing routes `GET /frontdesk/dining-tables?store_id=...`,
`GET /admin/platform/dining-tables?store_id=...`,
`POST /admin/platform/dining-tables` and `PUT /admin/platform/dining-tables/{id}`
include `split_label_mode`: `LEFT_RIGHT` (default) or `INSIDE_OUTSIDE`.
The mode belongs to a single table and is persisted/reloaded. Old clients that
omit the field preserve the stored value on update and get LEFT_RIGHT on create.
Invalid values are rejected. Existing Store authorization and TABLE_MANAGEMENT
capability checks apply to every Store, including Chinatown.

A mode change rejects any active dine-in order for the table (including drafts,
full/A/B contexts and legacy code aliases); table locking coordinates concurrent
order entry. It does not split/merge tables or rewrite any `orders.table_no`.
Order detail and frontdesk board/history responses add optional
`table_display_name` for presentation. `table_no` remains the raw A/B identity
for submissions, updates, lookups, filters and occupancy. LEFT_RIGHT preserves
`1-左`/`1-右`; INSIDE_OUTSIDE displays `1里`/`1外`. Exact literal table names win.
Completed/history display is a current configuration projection; frozen print
snapshots retain the original rendered text. There is no new order storage field.

## Frontdesk Order Board

### Frontdesk Active Board
GET `/frontdesk/orders`

Recommended filters:
- `store_id`
- `status` (`submitted`, `preparing`, `ready`, `completed`, `cancelled`, or `all`)
- `order_type`
- `table_no`
- `pickup_no`
- `keyword`

Default behavior:
- active board defaults to `submitted`, `preparing`, `ready`
- completed/cancelled only appear when explicitly filtered

Summary response should include:
- `order_id`
- `order_no`
- `order_type`
- `table_no`
- `pickup_no`
- `order_status`
- `is_modified_after_submit`
- `modified_after_submit_at`
- `submitted_at`
- `updated_at`
- `total_item_count`
- `ready_item_count`
- `beverage_pending_count`
- `kitchen_pending_count`

### Frontdesk Order History
GET `/frontdesk/orders/history`

Recommended filters:
- `store_id`
- `status` (`completed`, `cancelled`, or `all`)
- `order_type`
- `table_no`
- `pickup_no`
- `keyword`
- `limit`

Default behavior:
- recent history defaults to 20 orders
- default statuses are `completed` and `cancelled`

---

## Realtime / WebSocket

### WebSocket Endpoint
`/ws`

Recommended transport for MVP:
- Spring WebSocket + STOMP
- SockJS fallback is enabled

### Topic Design
Topics are store-scoped and screen-scoped:
- `/topic/stores/{storeId}/frontdesk/orders`
- `/topic/stores/{storeId}/frontdesk/beverages`
- `/topic/stores/{storeId}/kds/noodle-display`
- `/topic/stores/{storeId}/kds/hot-kitchen`
- `/topic/stores/{storeId}/kds/pass`
- `/topic/stores/{storeId}/kds/serving-shelf`
- `/topic/stores/{storeId}/history`

### Event Payload
For MVP the backend publishes lightweight refresh events. Frontend may re-fetch the relevant REST view after receiving an event.

Recommended payload shape:
- `event_type`
- `store_id`
- `order_id`
- `order_item_id`
- `order_status`
- `task_status`
- `beverage_status`
- `is_modified_after_submit`
- `happened_at`
- `suggested_topics`

### Realtime Publish Triggers
Order events:
- order created
- order submitted
- order modified after submit
- order cancelled
- order marked ready
- order marked completed

Kitchen task events:
- kitchen task started
- kitchen task marked `ready_for_pickup`
- kitchen task marked `served`
- kitchen task cancelled

Beverage item events:
- beverage item started
- beverage item marked `ready`
- beverage item marked `served`
- beverage item cancelled

### Frontend Refresh Expectation
- submitted orders should appear automatically on frontdesk and KDS screens
- modified orders/items should refresh and expose modified flags
- serving shelf should refresh when pass marks an item `ready_for_pickup`
- serving shelf should refresh again when runner marks an item `served`
- beverage board and order detail should refresh when beverage status changes

---

## Inventory

### Get Items
GET /inventory/items

### Restock
POST /inventory/restock

### Transactions
GET /inventory/transactions

---

## Prep

### Execute Prep
POST /prep-recipes/{id}/execute

---

## Menu

### Health
GET /menu/health

### Get Catalog
GET /menu/catalog?store_id=...

Response behavior:
- requires `X-User-Id`
- current backend enforces `order:create` capability for store-scoped catalog access
- returns active categories with nested active items and nested active options
- returns bilingual fields directly (`name_zh`, `name_en`)
- item payload includes:
  - `id`
  - `category_id`
  - `station_id`
  - `sku`
  - `item_type`
  - `base_price`
  - `is_sold_out`
- catalog payload includes `pricing_policy`:
  - `store_id`
  - `policy_revision`
  - `size_small_delta`
  - `size_regular_delta`
  - `size_large_delta`
  - `combo_delta`
- catalog payload includes `combo_configuration`:
  - `store_id`
  - `menu_revision`
  - `groups[]`
    - `group_id`
    - `group_code`
    - `component_group`
    - `name_zh`
    - `name_en`
    - `selection_rule`
    - `required`
    - `enabled`
    - `display_order`
    - `default_component_code`
    - `components[]`
      - `id`
      - `group_id`
      - `component_group`
      - `component_code`
      - `name_zh`
      - `name_en`
      - `enabled`
      - `display_order`
      - `is_default`
      - `linked_menu_item_id`
      - `linked_menu_item_sku`
      - `linked_menu_item_name_zh`
      - `linked_menu_item_name_en`
      - `business_behavior`
- option payload includes:
  - `id`
  - `option_type`
  - `option_code`
  - `option_group`
  - `parent_option_id`
  - `sort_order`
  - `name_zh`
  - `name_en`
  - `price_delta`
  - `is_active`

### Menu Modeling Notes
- `menu_items.station_id` 是菜品默认工位
- `menu_item_options` 保留菜品级选项 ID；ADD_ON 的名称、价格和全店可用状态
  由 Store Add-on Catalog 统一维护；linked REMOVE 的名称、免费价格及可用范围
  由独立 Store Remove Catalog 维护。关联 option row 是兼容物化，不是第二套主数据。
- `option_type` remains for compatibility: `noodle_type`, `size`, `addon`, `remove`, `soup_base`, `spicy_level`
- `option_group` is the preferred semantic grouping for new code: `SIZE`, `SOUP_BASE`, `NOODLE_TYPE`, `SPICY_LEVEL`, `ADD_ON`, `REMOVE`, `COMBO`, `COMBO_EGG`, `COMBO_SIDE`, `COMBO_SIDE_REMOVE`
- `option_code` is the preferred stable machine identifier. Legacy Chinese-name matching is fallback only.
- `parent_option_id` supports child option modeling, for example `COMBO_SIDE_REMOVE` under a specific `COMBO_SIDE`
- Catalog option ordering is `sort_order ASC NULLS LAST, id ASC`
- Inactive options are hidden from new ordering, but historical orders use `order_item_options` snapshots
- `SIZE` options are the per-item Size enablement/identity model, but Owner
  generic option create/update/deactivate/reorder routes reject Size writes.
  Use the Size Configuration endpoint below. Supported Size semantics are only
  `size_small`, `size_regular`, and `size_large`.
- Combo upcharge rows are also system-controlled. Generic option
  create/update/deactivate/reorder routes reject Combo upcharge writes; use
  Item Combo Policy for allow/disable and Pricing Rules for Store-level delta.
- Store-level Combo contents are configured by `store_combo_groups` and
  `store_combo_components`. Store Combo Configuration owns group/component
  names, enablement, display order, required/default behavior, and optional
  business mapping. The reviewed first St-Denis catalog codes remain
  `combo_tea_egg`, `combo_fried_egg`, `combo_edamame`,
  `combo_shredded_potato`, and `combo_cucumber_salad`, but future Stores may
  have different Store-scoped groups/components.
- Frontdesk ordering reads Store-level combo choices from
  `combo_configuration`, not from item-scoped `menu_item_options`
  `COMBO_EGG`/`COMBO_SIDE` rows. Frozen order snapshots use stable negative
  transport IDs for Store-level choices; the IDs are not database row
  identities. Legacy Egg/Side options keep their A0.2 negative IDs, and dynamic
  components receive deterministic generated negative IDs.
- For new selections, ordering clients must resolve a selected Store Combo
  component only if that option exists in the current snapshot's enabled
  `combo_configuration.groups[].components[]`; otherwise they fall back to the
  current group default or first enabled required option. Existing frozen draft
  line/order snapshots are not silently rewritten by later Combo Configuration
  changes.
- Size and Combo deltas in new catalog responses are effective Store policy
  values from `store_pricing_policies`; Size/Combo `menu_item_options.price_delta`
  is maintained only as a rollback compatibility mirror.
- 菜单主数据使用双语字段：`name_zh`, `name_en`
- MVP API 默认返回双语字段，由前端决定中文优先与英文回退逻辑
- `DRINK` 与 `ALCOHOL` 为 direct-serve，不进厨房
- `MILK_TEA` 是否进入 BAR 任务流由门店配置决定

### Owner Pricing Rules

All endpoints require `X-User-Id` with `admin:menu_manage` for the target Store.

#### Get Store Pricing Policy

`GET /api/v1/admin/menu/pricing-policy?store_id={storeId}`

Response data:

```json
{
  "store_id": 1,
  "policy_revision": 1,
  "size_small_delta": -2.00,
  "size_regular_delta": 0.00,
  "size_large_delta": 2.00,
  "combo_delta": 5.00
}
```

#### Preview Store Pricing Policy

`POST /api/v1/admin/menu/pricing-policy/preview`

Request:

```json
{
  "store_id": 1,
  "size_small_delta": "-2.00",
  "size_regular_delta": "0.00",
  "size_large_delta": "3.00",
  "combo_delta": "6.00"
}
```

Response includes current/proposed policy and impact groups with affected item
counts and sample old/new effective prices for future orders. Historical orders
are not repriced.

#### Update Store Pricing Policy

`PUT /api/v1/admin/menu/pricing-policy`

Request shape matches preview. The backend stores decimal money as BigDecimal,
writes the Size/Combo compatibility mirror, increments `stores.menu_revision`
and updates `stores.menu_updated_at` in the same transaction.

#### Update Item Size Configuration

`PUT /api/v1/admin/menu/items/{itemId}/size-configuration`

Request:

```json
{
  "enabled_size_codes": ["size_regular", "size_large"],
  "default_size_code": "size_regular"
}
```

Only `size_small`, `size_regular`, and `size_large` are accepted. If Regular is
enabled it is the deterministic default. If only one Size is enabled it is
auto-selected. If multiple Sizes are enabled and Regular is disabled,
`default_size_code` must name one enabled Size.

#### Update Item Combo Policy

`PUT /api/v1/admin/menu/items/{itemId}/combo-policy`

Request:

```json
{
  "combo_allowed": true
}
```

The item controls only whether Combo is allowed. The Combo delta remains
Store-level.

#### Update Item Combo Egg Default

`PUT /api/v1/admin/menu/items/{itemId}/combo-egg-default`

Requires `admin:menu_manage` on the item's Store. Body:
`{"default_combo_egg_component_code":"combo_fried_egg"}` or null to inherit
the Store default. The item must allow Combo and a non-null code must reference
an enabled same-Store COMBO_EGG component. Wrong Store/group, disabled and
arbitrary codes are rejected. This is an initial default only; employee/draft
selection wins. Catalog items expose the nullable field; Combo Configuration
exposes `item_overrides` with item ID, bilingual names and exception code.
Removing/disabling an in-use component must not leave invalid item defaults.

#### Store Remove Catalog

These typed endpoints require the authenticated principal's `admin:menu_manage`
capability and MENU_MANAGEMENT module access for the resolved Store. Collection
reads/writes require `store_id`; ID routes resolve the actual Store server-side
and reject any mismatched optional query/body `store_id`. A Remove is always
free: there is no price field and no Add-on/Remove conversion endpoint.

| Method | Path | Request / result data |
| --- | --- | --- |
| GET | `/api/v1/admin/menu/removes?store_id={storeId}` | `{removes, conflicts, legacy_options}`; each shared row adds `semantic_code` |
| POST | `/api/v1/admin/menu/removes` | `{store_id, code, name_zh, name_en?, active, sort_order?}` → Remove |
| PUT | `/api/v1/admin/menu/removes/{id}?store_id={storeId}` | `{store_id?, name_zh, name_en?, active, sort_order?, code?}` → Remove; changed code rejected |
| PUT | `/api/v1/admin/menu/removes/reorder` | `{store_id, ids:[...]}` → ordered Removes; IDs must contain the complete same-Store catalog exactly once |
| GET | `/api/v1/admin/menu/removes/{id}/applicability?store_id={storeId}` | `{remove_id, store_id, category_ids, items}` |
| PUT | `/api/v1/admin/menu/removes/{id}/applicability?store_id={storeId}` | `{store_id?, category_ids:[...], items:[{item_id, mode}]}` → applicability |
| POST | `/api/v1/admin/menu/removes/reconcile` | `{store_id, dry_run:boolean}` → `{store_id,dry_run,linked_groups,linked_options,conflicts}` |

The controlled `POST /api/v1/admin/menu/removes/baseline-reconcile` accepts
`{store_id,dry_run,expected_before_fingerprint?}`. Apply requires the exact dry-run
fingerprint and only supplements the specified 18 semantics. Reports contain
`existing_shared_count`, `resulting_shared_count`, `created_master_count`,
`linked_option_count`, `menu_item_eligibility_changes`, fingerprints, decisions,
links, conflicts and exact `before`/`after`. A stale fingerprint or selection
delta aborts that Store transaction; successful linking and audit commit together.
This endpoint does not assign new Remove choices or run generic reconciliation.

Remove fields are `id`, `store_id`, immutable normalized lowercase `code`, `semantic_code`,
`name_zh`, nullable `name_en`, `active`, `sort_order`, and effective-eligible
`item_ids`. Code matches `[a-z][a-z0-9]*(_[a-z0-9]+)*` and is unique per Store;
Chinese name is required. No delete endpoint is exposed; deactivate preserves
identity and applicability. The catalog `item_ids` and applicability `effective`
represent eligibility; orderability additionally requires `active=true`.

Applicability `items` contains `{item_id,name_zh,name_en,category_id,mode,effective}`.
PUT replaces this Remove's category/item rule set atomically. `ALLOW` or `DENY`
overrides category inheritance; `INHERIT` (also the default for omitted item
rules) follows whether the item's category is selected. New items inherit
category applicability. Both categories and items must belong to the same Store;
foreign/duplicate identities are rejected. Current compatibility assignments,
menu revision and catalog edits change in the same transaction.

Reconciliation is explicit: V38 itself does not rewrite legacy options. Dry-run
is read-only; apply links only unambiguous stable-code groups with identical
bilingual names, free price and valid relationships, keeping original option
IDs and item eligibility. Conflicts remain unresolved and appear as
`{code,option_ids,names_zh,names_en,reason}`; unlinked current options remain in
`legacy_options`. Linked/canonical Remove identities cannot be overwritten via
generic item-option mutations. No majority/name guessing selects business data.

New order/Update and direct draft submission validate same-Store Remove identity,
zero price, active canonical assignment and the selected Combo-side parent.
Stable-code ingredient conflicts are per dish/scope: the POS deselects the
opposite Add-on/Remove choice; backend conflicts return `ADD_REMOVE_CONFLICT`.
Other relevant failures include `REMOVE_STORE_MISMATCH`, `REMOVE_CODE_IMMUTABLE`,
`REMOVE_MUST_BE_FREE`, `REMOVE_ASSIGNMENT_UNAVAILABLE`, `REMOVE_LEGACY_CONFLICT`
and `REMOVE_COMBO_SIDE_REQUIRED`. Existing history, Store peers, immutable Master
and Profile artifacts remain unchanged. See [Remove Catalog](../docs/operations/REMOVE_CATALOG.md).

#### Store Add-on Catalog

All endpoints use the existing authenticated principal/`X-User-Id` contract
and require `admin:menu_manage` for the resolved Store. Store IDs and item/Add-on
IDs are revalidated on the backend; frontend Store context is not authorization.

| Method | Path | Body / result data |
| --- | --- | --- |
| GET | `/api/v1/admin/menu/addons?store_id={storeId}` | `{addons, conflicts}` |
| POST | `/api/v1/admin/menu/addons` | `{store_id, code, name_zh, name_en, price, active}` |
| PUT | `/api/v1/admin/menu/addons/{addonId}` | `{name_zh, name_en, price, active}`; changed code rejected |
| GET | `/api/v1/admin/menu/items/{itemId}/addons` | Catalog entries with item `enabled` |
| PUT | `/api/v1/admin/menu/items/{itemId}/addons/{addonId}` | `{enabled: boolean}` |
| POST | `/api/v1/admin/menu/addons/reconcile` | `{store_id, dry_run: boolean}`; sanitized linking/conflict report |

An optional `confirmed_prices: {stable_code: nonnegative_price}` on reconciliation
is restricted to the verified Staging marker/database and authorized Store.
Production/unknown environment returns `ADDON_PRICE_RECONCILIATION_STAGING_ONLY`.
Apply is atomic across current catalog/options and menu revision. It never picks
an unresolved name or edits history. Dry-run reports existing conflicts without
writes. Combo-only `combo_tea_egg`/`combo_fried_egg` cannot be normal catalog
entries (`ADDON_COMBO_COMPONENT_IDENTITY`) and are omitted from catalog/eligibility.

Catalog entries expose `id`, `store_id`, immutable `code`, bilingual names,
`price`, `active` and `printing_configured`. Missing Printing MODIFIER_ADD
coverage is a non-blocking fallback warning. Printing token editing remains
in Menu Management → Printing Display Rules; catalog name/price edits never rewrite tokens.

Canonical code is unique per Organization and immutable after creation.
Each Store has at most one catalog row per definition and independent names,
price and availability. Linked option rows preserve item IDs and eligibility;
name/price/effective-active propagation and existing menu revision increment
are one transaction. Catalog deactivation does not delete links. Generic
option editing cannot change ADD_ON semantic fields or bypass this boundary
by changing option group. Non-ADD_ON editing remains supported.
Current linked option reads and new selections resolve through `store_addon_id`;
legacy option name/code/price copies cannot override the Store catalog. New
selections and direct draft submission reject a changed canonical quote with
`ADDON_CATALOG_CHANGED`, unavailable assignments with `ADDON_ASSIGNMENT_UNAVAILABLE`,
and unlinked attempts to use catalog identities with `ADDON_ASSIGNMENT_REQUIRED`.
Existing submitted snapshots are not rewritten. Kitchen Mirror financial amounts
remain zero; canonical identity and eligibility still apply.

Reconciliation never chooses between conflicting business values. Identical
current values may be linked, active differences remain item eligibility,
and unresolved groups retain their legacy runtime rows with conflict evidence.
GET is read-only. Historical order name/price/code snapshots are untouched;
semantic replacement/remap is not an ordinary editing operation.

#### Get Store Combo Configuration (response)

`GET /api/v1/admin/menu/combo-configuration?store_id={storeId}`

Response data:

```json
{
  "store_id": 1,
  "menu_revision": 16,
  "groups": [
    {
      "group_id": 1,
      "group_code": "COMBO_EGG",
      "component_group": "COMBO_EGG",
      "name_zh": "蛋类",
      "name_en": "Egg",
      "selection_rule": "EXACTLY_ONE",
      "required": true,
      "enabled": true,
      "display_order": 10,
      "default_component_code": "combo_tea_egg",
      "components": [
        {
          "id": 1,
          "group_id": 1,
          "component_group": "COMBO_EGG",
          "component_code": "combo_tea_egg",
          "name_zh": "卤蛋",
          "name_en": "Tea Egg",
          "enabled": true,
          "display_order": 10,
          "is_default": true,
          "linked_menu_item_id": null,
          "linked_menu_item_sku": null,
          "linked_menu_item_name_zh": null,
          "linked_menu_item_name_en": null,
          "business_behavior": "NO_KITCHEN_TASK"
        }
      ]
    }
  ]
}
```

#### Update Store Combo Configuration

`PUT /api/v1/admin/menu/combo-configuration`

Request:

```json
{
  "store_id": 1,
  "groups": [
    {
      "group_id": 1,
      "name_zh": "蛋类",
      "name_en": "Egg",
      "selection_rule": "EXACTLY_ONE",
      "required": true,
      "enabled": true,
      "display_order": 10,
      "default_component_code": "combo_tea_egg",
      "components": [
        {
          "id": 1,
          "name_zh": "卤蛋",
          "name_en": "Tea Egg",
          "enabled": true,
          "display_order": 10,
          "is_default": true,
          "business_behavior": "NO_KITCHEN_TASK"
        },
        {
          "name_zh": "煎蛋",
          "name_en": "Fried Egg",
          "enabled": true,
          "display_order": 20,
          "business_behavior": "NO_KITCHEN_TASK"
        }
      ]
    }
  ]
}
```

The full A5.5 payload is `groups[]`; a legacy flat `components[]`
enabled-toggle payload is still accepted for rollback compatibility. New
group/component codes are generated by the system from names. Existing
`group_id`/component `id` or known codes retain stable identity. Omitting an
existing group/component from the full payload archives/deactivates it instead
of rewriting historical snapshots.

The write is Store-scoped, emits `COMBO_CONFIGURATION_UPDATED`, increments
`stores.menu_revision`, and updates `stores.menu_updated_at` in the same
transaction. Enabled required groups must have at least one enabled component
and a valid default; otherwise the backend rejects the update with a stable code
such as `{GROUP_CODE}_CONFIGURATION_MISSING` or
`COMBO_DEFAULT_COMPONENT_INVALID`. Component business mapping is validated:
`LINKED_MENU_ITEM` requires an active same-Store menu item, and
`LEGACY_COMBO_SIDE_TASK` is accepted only for the reviewed legacy
`COMBO_SIDE` side components.

New order submission rejects disabled or unsupported Store-configured Combo
selections. Historical order item snapshots are not rewritten.

Frontdesk catalog/ordering clients must use the `combo_configuration` response
for Store-level combo choices. Item-scoped `menu_item_options`
`COMBO_EGG`/`COMBO_SIDE` rows are rollback-compatible legacy data and are hidden
from new ordering when a Store Combo Group owns that semantic group.

#### Create Menu Category

`POST /api/v1/admin/menu/categories?store_id={storeId}`

```json
{
  "name_zh": "饮品",
  "name_en": "Drinks",
  "sort_order": 60,
  "enabled": true
}
```

The backend generates a stable category code, stores the category under the
target Store, increments menu revision in the same transaction, and returns the
category.

#### Update Menu Category

`PUT /api/v1/admin/menu/categories/{categoryId}?store_id={storeId}`

Request shape matches create. Deactivating a category that still has active
menu items fails with `CATEGORY_HAS_ACTIVE_ITEMS`.

#### Delete Menu Category

`DELETE /api/v1/admin/menu/categories/{categoryId}?store_id={storeId}`

Physical delete is allowed only when no menu item references the category.
Otherwise the backend fails closed with `CATEGORY_NOT_EMPTY`; Owners must move
or deactivate items first.

#### Create Station

`POST /api/v1/admin/menu/stations?store_id={storeId}`

```json
{
  "name_zh": "饮品工位",
  "name_en": "Drink Station",
  "station_type": "BAR",
  "sort_order": 60,
  "enabled": true
}
```

The backend generates a stable station code. Supported `station_type` values
are `KITCHEN`, `BAR`, `COLD`, `PASS`, and `OTHER`.

#### Update Station

`PUT /api/v1/admin/menu/stations/{stationId}?store_id={storeId}`

Request shape matches create. Deactivating a station fails with
`STATION_HAS_ACTIVE_ITEMS` when active menu items route to it. Disabling the
legacy `COLD` station while legacy combo-side routing is enabled fails with
`STATION_HAS_LEGACY_COMBO_SIDE_ROUTING`.

#### Delete Station

`DELETE /api/v1/admin/menu/stations/{stationId}?store_id={storeId}`

Physical delete is allowed only for unused stations. Referenced stations fail
closed with `STATION_IN_USE`.

---

## Users & Stations

## Owner Workspace

### Authentication Login Contract

`POST /api/v1/auth/login`

Canonical request:

```json
{
  "login_identifier": "<approved-login-identifier>",
  "password": "<runtime-only-secret>"
}
```

- `login_identifier` is the canonical JSON field. The compatibility aliases
  `loginId`, `loginIdentifier`, and `username` are accepted, but operational
  tooling should use the canonical field.
- The lookup trims the identifier and matches
  `user_credentials.login_identifier` case-insensitively. It does not require
  an email-shaped value or a `STG005_` prefix.
- A successful credential must be active and use the `BCRYPT` algorithm; login
  returns access/refresh tokens, user context, feature flags, and permissions.
  Those tokens and the submitted password must never enter repository or
  runtime evidence.
- The guarded STG-005A creation path is deliberately narrower than the general
  login lookup: the bootstrap Owner login/display identity must begin with
  `STG005_`, is written consistently to `users.username` and
  `user_credentials.login_identifier`, and accepts only a runtime password of
  12 through 256 characters through non-interactive standard input.
- Phase B Part 1 Store provisioning does not use the login identifier prefix as
  authorization. It uses the authenticated principal plus Owner role and active
  Organization Owner membership in the target Organization.
- The STG-008 read-only entry found no existing synthetic Owner and stopped
  before plan/write because the requested credential convention did not meet
  those retained bootstrap guards. The Owner later approved
  `STG005_OWNER_20260808_R01` without changing them. Fresh password-free plan
  readiness then exposed a pre-command cloud/Flyway safety-rule conflict; no
  credential, bootstrap transaction, or login was attempted. The API contract
  is unchanged, and runtime remains gated on repaired exact-SHA deployment and
  blocked-state recovery.

### Owner Store Onboarding API (AL-002 in main)

`POST /api/v1/owner/organizations/{organizationId}/stores/onboard`

Headers:

- authenticated Owner context;
- required `Idempotency-Key` (maximum 255 trimmed characters).

Request:

```json
{
  "source_store_id": 1,
  "store_name": "Synthetic Target",
  "store_code": "STG005_TARGET",
  "staff": [
    {
      "login_identifier": "STG005_MANAGER_EXAMPLE",
      "full_name": "STG005 Manager",
      "role_code": "MANAGER",
      "initial_password": "runtime-only secret"
    }
  ]
}
```

Current contract:

- requires the caller to have role `OWNER` plus an active `OWNER`
  `organization_membership` in the exact Organization;
- requires the source Store to belong to that Organization;
- creates one inactive, printing-disabled target Store;
- requires at least one staff entry and currently accepts only `MANAGER` and
  `FRONTDESK` staff roles;
- creates BCrypt-backed credentials and explicit target Store memberships for
  those staff accounts;
- does not create an Owner target Store membership. Under the current
  `StoreAccessService` contract, the Organization Owner automatically accesses
  every Store in that Organization and receives the Organization Owner role in
  workspace/store context;
- returns `onboarding_request_id`, Organization/source/target Store fields,
  onboarding/result status, `replayed`, and redacted staff identifiers/roles;
  it never returns the supplied passwords or password hashes;
- same Organization/key/fingerprint replays the existing completed result;
  changed structural content or a different replay password conflicts; an
  in-progress request does not create another Store;
- creates no menu, table, printer, assignment, Pad/device, order, payment, or
  activation record.

This existing API is the target-Store creation component of the future Owner
provisioning workflow. No Owner UI or menu-template selection contract is
currently exposed by this endpoint.

### Store Activation API (not implemented)

There is currently no Owner or Platform API that implements the reviewed
fail-closed Store activation workflow. `Store.status` is a free-text field, not
the conceptual AL-006 lifecycle, and legacy Platform Admin Store endpoints can
write status directly. Do not infer activation readiness from onboarding,
menu-clone completion, a device heartbeat, or an existing `active` value.

The future contract is planned in the `IN_MAIN` PR #69 document
[AL-006 Store Activation Workflow Plan](../docs/governance/drafts/AL-006_STORE_ACTIVATION_WORKFLOW_PLAN.md).
It requires Profile-bound evidence from access/staff, menu, tables, printing,
devices, login, and operational smoke checks before an approved workflow can
perform a final status transition. This planning package adds no route, DTO,
Migration, authorization capability, or runtime action.

### Owner Store Menu Clone API (AL-003 PR-F in main)

Current `main` contains internal persistence/idempotency DTOs, the generic
Category/Station/Item transaction, generic source-option cloning, and the
versioned Chinatown Profile, plus PR-F0's shared read-only option planner and
structured diagnostics. PR #56 added the following Owner-only routes. They are
in the repository contract but are not thereby deployed or runtime-validated.

The current internal request DTO shape is:

```json
{
  "source_store_id": 1,
  "profile_code": "CHINATOWN_MENU_2026_02_02"
}
```

The internal reservation contract binds a bounded idempotency key to a SHA-256
request fingerprint and safe execution evidence under this composite
uniqueness scope:

```text
(organization_id, source_store_id, target_store_id, idempotency_key)
```

Current internal request states are `PROCESSING`, `COMPLETED`, and `FAILED`.
The internal foundation behavior is:

- same scope/key/fingerprint after completion returns the stored result as a
  replay containing only request/scope IDs, revisions, status, created counts,
  safe `result_code`, and deterministic safe warning codes;
- replay does not return category, station, item, or option ID maps;
- same scope/key with a different fingerprint returns
  `IDEMPOTENCY_CONFLICT`;
- an existing processing request returns `MENU_CLONE_IN_PROGRESS`;
- `FAILED` is terminal for that idempotency key; after revalidation, a retry
  must use a new key and must not transition the failed request back to
  `PROCESSING`;
- failure evidence stores only a normalized error code and bounded revision
  context, never a menu payload, credential, token, printer endpoint, or raw
  exception message.

V10 has no warning payload column. Response DTO `warnings` are therefore
bounded stable codes derived from durable result evidence (or an empty list),
not replayed execution detail. The response DTO includes `result_code`
and intentionally excludes internal source-to-target ID maps.

PR #52 placed the internal, generic `SOURCE_OPTIONS` graph composer in `main`;
PR #54 added the concrete Chinatown Profile and target override composer without
changing the request/response DTO or registering a Controller. PR #55 adds an
internal `validate` contract only: it composes a virtual
target option plan, invokes the same complete validator used by execute, and
returns bounded `missingCodes`, `duplicateCodes`, and safe `warnings`. It is not
an HTTP contract and performs no menu, revision, request, or audit write.
PR #56's PR-F facade reuses those exact internal paths rather than implementing
a second clone engine:

- `POST /api/v1/owner/organizations/{organizationId}/stores/{targetStoreId}/menu-clone/validate`
  is read-only, needs no idempotency key, and returns `valid`, revisions,
  expected counts, and bounded `missing_codes`, `duplicate_codes`, and
  `warnings`.
- `POST /api/v1/owner/organizations/{organizationId}/stores/{targetStoreId}/menu-clone`
  requires `Idempotency-Key` and returns the existing sanitized durable clone
  response. Completed same-key replays return `replayed=true`; `FAILED` is
  terminal and returns `MENU_CLONE_RETRY_REQUIRES_VALIDATION` for that key.
- Both routes require an active `OWNER` membership in the exact Organization.
  Platform `ADMIN` has no implicit bypass. Source or cross-Organization target
  failures return `MENU_CLONE_FORBIDDEN`; an authorized missing target returns
  `TARGET_STORE_NOT_FOUND`.
- Fixed request-field errors return `MENU_CLONE_REQUEST_INVALID`. No response
  exposes source-to-target ID maps, source menu payloads, credentials, tokens,
  endpoints, or raw exceptions.

STG-005B does not add another menu endpoint. Its Synthetic St-Denis manifest
planner/applier is a disabled-by-default, non-web Staging command used only to
prepare AL-003 acceptance data after separate runtime approval. Public clients
must continue to use the existing Owner `/menu-clone/validate` and
`/menu-clone` contracts; the synthetic manifest, fingerprint payload, and
internal database IDs are not API responses.

The dependency-bound AL-003S guarded one-shot launcher is operational Staging
tooling, not a public HTTP endpoint. It does not alter authentication, DTO,
idempotency, replay, terminal-`FAILED`, authorization, or error contracts. Its
future use still requires an exact-SHA Owner runtime approval, and it never
handles bearer tokens or menu-clone idempotency keys. Before any one-shot it
requires fresh resource and Staging/Production container fingerprints, an
action/identity-bound approval digest, and an immutable backend image ID; these
operational bindings do not alter any HTTP API contract. The one-shot is
serialized, time-bounded, and post-checked; the approval artifact is procedural
evidence binding rather than a cryptographic API authorization credential.

STG-006 added no endpoint, DTO, header, or authentication behavior. Its passive
runtime evidence confirms only the current Staging boundary. OPS-001 adds a
repository operational client that reuses the existing `/auth/login`,
`/auth/me`, workspace, Owner overview/onboarding, `/menu-clone/validate`,
`/menu-clone`, and `/auth/logout` contracts; its bounded
`owner-login-acceptance` action uses only `/auth/login`, `/auth/me`,
`/me/workspaces`, `/owner/overview`, and `/auth/logout` to prove the approved
synthetic Owner's exact Organization and source-Store access before logout. It
adds no endpoint, DTO, header, authorization bypass, onboarding, clone, or
application behavior. Passwords, access/refresh
tokens, staff passwords, and raw onboarding/clone idempotency keys enter only
through an inherited descriptor and private temporary files, never argv,
stdout, shell history or evidence. The client verifies Organization Owner
identity/access, target onboarding/replay, inherited target access, reviewed
profile/counts, execute revision and replay. Its repository tests are not login
or Staging evidence; every real API batch remains separately Owner-approved.

The `IN_MAIN` AL-004 Store Profile contract does not add an HTTP endpoint. Its
registry and safe summary are internal declarative contracts only. Owner
template discovery/selection, Store provisioning execution, and concrete
Chinatown/St-Denis Store Profiles remain unimplemented and must not be inferred
from these internal types.

The AL-005A Staff/Table preparation adds no HTTP endpoint or DTO. The existing
Owner onboarding transaction and the guarded STG-005A synthetic-bootstrap
transaction are the two controlled parent paths that currently invoke
`OnboardingStaffProvisioningService`; the internal staff service is not an
independently idempotent public API. It currently creates a Store membership for
every supplied role, so a future Store-scoped staff adapter must not use it to
create Organization Owners. No Owner table-provisioning endpoint, table
template API, replay contract, or activation API exists. Existing Platform
Admin dining-table endpoints must not be treated as a generic Store
provisioning writer until Store ownership and table-code idempotency constraints
are separately reviewed.

The AL-005 Printing provisioning preparation adds no HTTP endpoint or DTO.
Existing Print Center APIs remain the only operational configuration surface;
they are not a generic Store provisioning API. No profile endpoint accepts or
returns printer endpoints, database printer IDs, device identities, secrets,
raw print payloads, or physical-test evidence. A future read-only planner and
writer require separate reviewed API contracts after Store-isolation,
strict-mode, assignment-integrity, idempotency, and device-readiness gates.

PR #70's `IN_MAIN` REL-001 package is a Production Release Candidate plan only.
It adds no release, deployment, Store 1 read, provisioning, or activation API.
There is no generic Store Provisioning Engine endpoint in the current contract.

### Owner Multi-Store Overview
GET `/api/v1/owner/overview`

Purpose:
- Returns the current user's accessible organizations/stores and lightweight per-store operating summary for Owner Home.
- Used by `/owner/dashboard`.
- Does not replace store-scoped operational APIs.

Access:
- Allowed: `OWNER`, `ADMIN`, `MANAGER`
- Denied: `FRONTDESK`, `HOT_KITCHEN`, `NOODLE_VIEW`, `PASS`
- Backend must scope stores through `StoreAccessService`; frontend filtering is not a security boundary.

Response data:
- `organizations[]`
  - `id`
  - `name`
  - `code`
  - `status`
  - `role_code`
  - `stores[]`
- `stores[]`
  - `id`
  - `name`
  - `code`
  - `status`
  - `lifecycle_status`
  - `operational_state`
  - `is_live`
  - `role_code`
  - `features.core_pos`
  - `features.printing`
  - `features.kds`
  - `features.admin`
  - `features.analytics`
  - `summary.today_orders`
  - `summary.today_sales`
  - `summary.active_orders`
  - `summary.occupied_tables`
  - `summary.open_tables`
  - `summary.failed_print_jobs`
  - `summary.printing_mode`
  - `summary.last_failed_print_at`
  - `summary.kds_active_count`
  - `summary.last_updated_at`

Notes:
- KDS active count is returned only when KDS feature is enabled; Owner Home must not call KDS live endpoints when KDS is disabled.
- Printing summary is read-only and must not dispatch jobs.

### Get Stations
GET /stations

### Assign Stations
POST /users/{id}/stations

### MVP Role Model

Role codes:
- `FRONTDESK`
- `HOT_KITCHEN`
- `NOODLE_VIEW`
- `PASS`
- `ADMIN`

Capability summary:
- `FRONTDESK`: order create/edit/submit/modify/complete/cancel, active/history/detail reads, beverage board/actions, serving shelf view, mark shelf item served
- `HOT_KITCHEN`: hot kitchen view, start task, mark item ready_for_pickup
- `NOODLE_VIEW`: read-only noodle display
- `PASS`: pass screen view, full-order monitoring, mark item ready_for_pickup, serving shelf view
- `ADMIN`: full access for MVP

---

## Notes
- All responses use JSON
- Use ISO datetime format
- MVP focuses on core flow only
- Order status flow is strictly: `draft` -> `submitted` -> `preparing` -> `ready` -> `picked_up` -> `completed`
- Combo is pricing/sales logic only, not a standalone kitchen item
- Combo egg/side/side-remove selection should use `option_group` and `option_code`; display-name matching is legacy fallback only
- Kitchen tasks are assigned using `menu_items.station_id`
- Kitchen tasks are generated on `POST /orders/{id}/submit`
- `station_code` is copied from the resolved enabled station record
- If the configured station is not enabled for the store, submission must fail clearly
- Kitchen task handoff is item-level: `ready_for_pickup` means the item is prepared and placed on the serving shelf
- Runner/server marks individual shelf items as `served`
- Order becomes `ready` automatically when all required kitchen tasks are `ready_for_pickup` or `served`
- Frontdesk beverage view uses order snapshots for `DRINK`, `ALCOHOL`, and store-configured taskless `MILK_TEA`
- Frontdesk beverage workflow is item-level and stored separately from `kitchen_tasks`
- Beverage items do not block kitchen READY automation for this store
- Order detail should show both kitchen progression and beverage progression when applicable
- Frontdesk board and history must use snapshot-backed order/item/task/beverage data, not live menu names
- Chinese is the default display language; English is optional via UI language switch
- If English text is empty, frontend should fall back to Chinese

## Uber Eats Integration v1

Webhook：`POST /api/v1/integrations/uber-eats/webhook`，raw bytes + `X-Uber-Signature`（HMAC SHA256/`UBER_EATS_WEBHOOK_SIGNING_KEY`/lower hex）+ `X-Environment`。无 browser bearer；只在 durable transaction commit 后返回 200 empty ACK；400 malformed/environment，401 invalid signature，409 event/body conflict，413 size >256 KiB，503 disabled。Database persistence failure returns non-200. GET at the same path returns 405. Enabled Production requires an explicit signing key; only Sandbox may fall back to the OAuth client secret.

`UBER_EATS_PROCESSING_MODE=ORDER_MANAGER|KITCHEN_MIRROR` is the process-wide
permission ceiling, independent of each persisted Store mode. Default
ORDER_MANAGER requires `eats.order`; KITCHEN_MIRROR requires
`eats.store.orders.read` and supports the configured target scopes
`eats.store eats.store.orders.read`. Token response `scope`, when present, must
contain the critical permission. No token/secret is returned by these APIs.

`UBER_EATS_WORKER_ENABLED=false` pauses both scheduled and manual import/decision
paths; receive-only accepts and stores valid supported events as
`HELD_RECEIVE_ONLY`, with zero new integration/internal orders or print jobs.
Accept/Deny/retry paths return `409 UBER_PROCESSING_PAUSED`; global Mirror remote
decisions return `409 KITCHEN_MIRROR_REMOTE_DECISION_DISABLED` when processing
is otherwise enabled. Read-only previews/configuration do not enable processing.
Receive-only startup needs a key but does not need OAuth credentials. Production
runtime explicitly requires `UBER_EATS_ENVIRONMENT=production`; it cannot inherit
the Sandbox default.

Production worker startup additionally requires an explicit UTC ISO-8601
`UBER_EATS_PROCESSING_NOT_BEFORE`. Old pending events become `HELD_CUTOVER`,
and `UBER_EATS_STORE_CUTOVERS` must contain at least one verified Uber Store UUID
mapped to its UTC Z cutover. Unlisted Production Stores cannot import; each
listed Store uses the later global/store boundary. A single-Store resume must
advance that Store's boundary before re-enabling its module; this does not
change another Store's cutoff. Existing Store module update APIs are reused.
delayed old/unusable `placed_at` cannot be imported, and existing unimported
pre-cutover orders require `CUTOVER_REVIEW_REQUIRED`. Held notification/release
receipts are never automatically promoted. Held cancel/edit safety events are
applied before eligible imports when the worker is enabled. No API automatically
deletes, resets or requeues held history. See the
[Production webhook runbook](../deployment/cloud/README_UBER_PRODUCTION_WEBHOOK.md).

以下 base 为 `/api/v1/stores/{storeId}/integrations/uber-eats`，普通 `ApiResponse` envelope，正常认证 + StoreAccessService。

| Method / suffix | Authorization / behavior |
|---|---|
| GET `/orders` | Frontdesk ORDER_VIEW_ACTIVE；最多100条，待处理优先；不返回 OAuth 或 frozen local request |
| POST `/orders/{id}/accept` | ORDER_SUBMIT + operational ORDERING_POS；实时 GET/revalidate，幂等 remote Accept + local domain |
| POST `/orders/{id}/deny` | ORDER_CANCEL；JSON `reason_code` 为官方 deny code |
| POST `/orders/{id}/retry-local` | ORDER_SUBMIT；已持久 accepted 的 frozen request，仅重试本地 |
| GET `/connection` | ORDER_VIEW_ACTIVE；enabled/environment/store/webhook_status/last_event_at/mappings/unmapped_orders |
| PUT `/store` | 平台 ADMIN；JSON `uber_store_id` UUID；不允许已有 store 跨 tenant 重绑 |
| PUT `/mappings` | Owner/Admin ADMIN_MENU_MANAGE；kind ITEM/MODIFIER/REMOVED_MODIFIER，identifierType ID/EXTERNAL_DATA，uberIdentifier，uberItemId（modifier 根菜品），localMenuItemId，localOptionCode，localOptionGroup，parentOptionCode |
| GET `/mapping-catalog` | Owner/Admin；本地 effective menu catalog，管理访问不依赖 operational MENU |
| GET `/mapping-options/{itemId}` | Owner/Admin；同店 option/组合子项 choices，供配置选择 |

InboxOrder 字段：id/status/display_id/uber_order_id/mapping_status/mapping_errors/last_error/local_order_id/placed_at/created_at/accepted_at/cancelled_at/snapshot。snapshot 为最小化 UberOrderSnapshot；V31 新增的 customer/financial 字段见下方 Kitchen Mirror 合约。API 网络错误映射安全错误码；POST 返回的 status 为 authoritative，200 不必然等于已接单，应检查 ACCEPTED/local_order_id 或 MAPPING_REQUIRED/ACCEPTING/LOCAL_FAILED 等。

来源与完整 state/recovery contract：[UBER_EATS_INTEGRATION](../docs/UBER_EATS_INTEGRATION.md)。


### Uber Kitchen Mirror (V31)

`PUT /api/v1/stores/{storeId}/integrations/uber-eats/processing-mode` accepts
`{"processing_mode":"KITCHEN_MIRROR"}` or `ORDER_MANAGER`; authenticated Owner/Admin
with Store access required. Existing binding required; changing mode after any
Uber order history returns `PROCESSING_MODE_HAS_ORDER_HISTORY`. Existing legacy
bindings retain `ORDER_MANAGER`; new bindings inherit the global processing mode.
A global KITCHEN_MIRROR process rejects ORDER_MANAGER bindings/mode changes. Mode
is captured on each integration order.

Mirror `/accept` and `/deny` return `KITCHEN_MIRROR_REMOTE_DECISION_DISABLED` before
any remote decision. Notification GET saves the current snapshot and charges.
CREATED -> WAITING_FOR_ACCEPTANCE; backend durable polling uses 2/5/10/15/30/60s
then 120s delays, a 30-minute deadline, maximum 40 attempts and 90s crash lease.
HTTP failures back off at least 60s; permanent 4xx requires review. The worker is
independent of browser sessions. `accepted_observed_at` is the first local UTC
observation of official current_state=ACCEPTED, never an Uber official timestamp.
ACCEPTED and `orders.release` enter the same fresh Store-bound mapping/kitchen gate.
No release webhook is fabricated by polling. Scheduled notices remain held until
regular notification/release. DENIED/CANCELED stop without printing; FINISHED or
UNKNOWN without kitchen dispatch requires review. Cancel/edit flags remain monotonic.
Structural/scope validation failure -> RELEASED_MAPPING_REQUIRED with no scheduled retries; an explicit
mapping update schedules one fresh GET. Duplicate triggers cannot duplicate the
local order, tasks, inventory or initial module jobs.

`PUT .../mappings` adds `mappingAction` (`MAP` default or explicit `NO_OP`),
`itemMappingMode` (`STANDARD` default or ITEM-only `COMBO_ROOT`), `actionReason`.
NO_OP requires `INGREDIENT_NOT_USED`, exact root/local item context and no nested
modifiers/notes. COMBO_ROOT requires the local `combo` option and injects it before
validating COMBO_EGG/COMBO_SIDE. Mirror unknown identities follow V33 fallback below; ORDER_MANAGER remains strict.

`GET .../orders` adds `processing_mode`, `customer_header`, `released_at`,
`mapped_items`, `raw_items` (V33), `grab_status`, `hot_kitchen_status`, `accepted_observed_at`. Mirror rows use the current
business day (kitchen dispatch, accepted observation, release, otherwise placement/creation), plus unresolved waiting or
review rows, max 200. `UBER_EATS_BUSINESS_TIME_ZONE` defaults to `America/Toronto`;
Remote placement and new release timestamps use UTC day boundaries; legacy
creation fallback uses JVM-local boundaries. ORDER_MANAGER rows retain
the existing workflow. Print status is projected from durable jobs/outbox; it
never overrides cancellation/edit warnings.

Snapshot now includes sanitized eater first name + last initial and raw
`payment.charges` (no phone/address/eater object). Dedicated financial fields use
integer minor units and ISO currency, retain never-observed values as null and
previously observed values when later optional amounts are omitted, and are not
payout/net revenue. Raw financial JSON is the latest non-empty charges response,
never a fabricated merge; scalar fields are last-observed per amount. Local mirror monetary columns are zero; Uber actual money
is stored separately and excluded from in-store analytics aggregation.

Kitchen reprint reuses `POST /api/v1/orders/{localId}/reprint` with `receipt_type`
GRAB or HOT_KITCHEN and the existing stable `idempotency_key`, active-job
confirmation and verified Pad origin contract. It references the original
`submit:{orderId}:{module}` job and its frozen rendered/rule snapshots. Existing
audit logging applies. All customer receipt modules and cashier mutation/complete/
cancel actions are rejected for EXTERNAL_PLATFORM kitchen mirrors.

### Uber mapping preview (V32)

`POST .../mapping-preview` requires Owner/Admin ADMIN_MENU_MANAGE and Store access.
Body is a bounded Uber order-shaped JSON; response contains `request` (local semantic
projection), `errors` and `warnings` (V33). It invokes the same normalizer, Store binding, persisted
rules and catalog as import. It performs no remote API call, order/event write or
printing; a preview is not evidence of a real Sandbox order. Foreign store_id yields
STORE_MISMATCH, preventing a valid result. V32 adds accepted/state/poll observations
and allows null next_attempt_at to represent stopped work, preserving existing data.

Uber webhook environment enum comparison accepts case variants (for example `Sandbox`); missing, unknown and foreign environments still fail closed. Rejection diagnostics log only fixed reason codes and an allowlisted environment category, never request bodies/signatures/credentials.

### Scoped Kitchen Mirror item defaults

`UBER_EATS_MIRROR_ITEM_DEFAULTS` defaults to `[]`. Each strict JSON array entry
contains exactly `environment`, `localStoreId`, `organizationId`, `uberStoreId`,
`uberItemId`, `localSku`, `optionGroup` (`SOUP_BASE`) and `optionCode`. Invalid,
unknown, duplicate or ambiguous configuration fails startup. The default applies
only to the exact Store/root/SKU explicit `ID` + `COMBO_ROOT` rule in Mirror.
It resolves the current eligible option identity and freezes its normal snapshot
with quantity1; no remote menu, Master option or ordinary POS rule is modified.

A single explicit matching choice is preserved without duplication. Conflicting,
multiple/invalid-quantity choices, missing/ambiguous configured choice, raw unknown
modifiers or further selection conflicts yield mapping `errors`, not permissive
warnings. Import enters `RELEASED_MAPPING_REQUIRED` with no local order/print
release. `mapping-preview` uses the identical logic without writes. Historical
submitted orders and durable print snapshots are never recalculated by this flag.

### TEST webhook environment compatibility (Owner authorized 2026-10-02)

The real TEST Store notification used `X-Environment: production` despite a valid TEST HMAC and a readable matching order on `test-api.uber.com`. Default strict environment isolation remains. Only `APP_ENVIRONMENT=staging`, `UBER_EATS_ENVIRONMENT=sandbox`, a matching nonempty `UBER_EATS_TEST_WEBHOOK_CLIENT_ID` and exact `UBER_EATS_TEST_WEBHOOK_STORE_ID` opt in. A recognized order event must target an enabled KITCHEN_MIRROR binding; raw HMAC is verified first. Before any durable event/order/cancel mutation, Sandbox GET Order must return the same order and store UUID. Failed lookup returns retryable 503; identity mismatch returns 400. Missing/unknown headers, other stores/apps and Production runtimes cannot use this exception. Credentials and raw traffic are never logged. The TEST-only pre-ack read uses the existing bounded API timeouts; ordinary matching-environment webhooks retain fast durable receipt.

### Mirror raw kitchen fallback and device errors (V33)

Mirror accepted/released orders with missing identities dispatch as `PARTIALLY_MAPPED` / `KITCHEN_SENT_WITH_MAPPING_WARNINGS`. Unknown roots use null local menu/station IDs and the frozen internal `external_kitchen_snapshot` (item ID/title/quantity/notes plus recursive modifier ID/name/quantity/removed/notes plus parentContext IDs/names). They always enter GRAB with `UNMAPPED_ROUTE_REVIEW`, without guessed HOT routing or BOM. Known roots keep safe local mappings and raw unknown modifiers. `raw_items` exposes the frozen readable fallback alongside `mapped_items`; kitchen reprint stays available. Public ordinary order creation cannot supply external fallback metadata. Structural and identity errors still block. No new mapping persistence or remote decision API is introduced.

PAD printing endpoints retain their ResponseStatusException HTTP codes and return `PAD_PRINT_PROTOCOL_ERROR` plus the safe reason. Missing assigned host yields 409. New jobs with unconfigured endpoints are FAILED / `PRINTER_CONFIGURATION_REQUIRED`, retaining payload and preview. The Android worker advances only after a definite pre-TCP payload/configuration failure is acknowledged by `/fail`; it never marks such a job PRINTED.


### Owner Dashboard sales presentation contract

Dashboard and analytics summary responses add `channel_sales`, a shared read-only
projection with `revenue_basis`, `currency`, `revenue_note`, `totals`, `categories`,
`noodle_sales`, `items`, `trend`, `daily`, and `stores`. Every row contains `in_store`,
`uber_eats`, and `total` metrics: `revenue` (nullable), `known_revenue`,
`unknown_amount_count`, `order_count`, `quantity`, `average_order_value` (nullable),
and category `percentage` (nullable when incomplete). Unknown money must not be
rendered as zero. Both Dashboard and Reports restrict organization/store parameters to the authenticated
user's accessible Stores, including comparison rows. Foreign scope returns403;
ADMIN retains existing global access. Non-admin rebuild requires explicit store_id.
Existing legacy summary/KPI money fields remain in-store for
backward compatibility; updated Dashboard/Reports use `channel_sales`.

Basis: `MERCHANDISE_INCLUDING_TAX_EXCLUDING_PLATFORM_FEES_TIPS`. POS uses completed
orders' existing `total_amount` and first `submitted_at`; Uber uses verified accepted,
non-cancelled/non-edit-review orders' immutable V35 financial evidence and `placed_at`
in each Store's local timezone. Mirror local orders are excluded from POS. Uber root
`total_price` already includes quantity/modifiers; no local menu price enters Uber
revenue. Supported charges must reconcile root sum=subtotal and subtotal+tax=total
with no unsupported adjustment/fee. Actual tax is allocated by actual Uber line
weights. Unsupported/missing financial data keeps quantity but null revenue.

Groups remain SOUP_NOODLE, DRY_NOODLE, FRIED_NOODLE, DRINK, ALCOHOL, SIDE, FRIED, OTHER.
Unknown historical root identity remains OTHER. Today trend remains10:00–22:00;
Week/Month remain daily. Revenue donut defaults to TOTAL, switches IN_STORE/UBER_EATS.
Existing profit summaries are explicitly in-store; no Uber settlement/profit estimate.
V35 is additive and does not rewrite historical raw financial/order/print snapshots.

Report summary rebuild remains `POST /api/v1/admin/analytics/rebuild?date=YYYY-MM-DD&store_id=ID`
(no body, existing authenticated Store authorization). After the submitted-time
change, rebuild the union of old summary dates and eligible submitted dates, with
an explicit Store ID. No order, payment or print records are rewritten. Daily
automatic Finish runs at23:30 Store-local time (default America/Toronto, DST-aware). It is an internal worker, not a new public API; it reuses the manual
complete domain for all still-open dine-in tables, including prior-date submissions, and records AUTO_FINISHED_END_OF_DAY plus the durable V34 ledger. Completed orders are not replayed and payment/submission fields are unchanged.

### Uber kitchen note scopes (V36)

`GET .../integrations/uber-eats/orders` adds nullable `order_note_snapshot` from
the frozen local request. Empty string is a frozen absence; null/absent permits
legacy fallback to `snapshot.notes`. `raw_items` contains names/context/quantity
only; notes display using `snapshot.items` and its modifier tree. Cart-level notes
never become local item notes. Equality dedupe is case-sensitive after whitespace
normalization and only compares item/modifier notes against the cart note.

Mapping-preview request projection adds internal `external_order_note_snapshot`.
It is for trusted integration creation only; ordinary POS create and
create-or-replace/submit reject any non-null value, including an empty string.
GRAB/HOT reprint retains the original rendered snapshot and does not fetch Uber.

### Shared Remove printing vocabulary

`GET /api/v1/admin/printing/display-rules?store_id=...` additionally returns
`remove_aliases` (`code`, `name_zh`, `default_print_text`, `source`, `alias_codes`),
`remove_alias_conflicts`, `legacy_remove_aliases`, `proposed_remove_aliases` and
`remove_alias_proposal_revision_id`. These are read-only projections, not a
second menu catalog. Prefix compatibility preserves distinct ingredient/operation
semantics; proposals never choose among conflicting custom aliases. Draft/validate/
publish/preview endpoints remain the only rule mutation workflow. No-op proposals
need no revision. Rule edits affect future renderings, not frozen Print Job text.


## Template management (M0/M1 Test candidate, 2026-10-31)

All endpoints use the existing ApiResponse envelope and bearer authentication. Base /api/v1/stores/{storeId}/template. Owner/Manager require actual Store access and existing management capabilities; foreign Item/Category/Printer identities are rejected. Frontdesk may read authorized Store printing diagnostics. The process flag app.template.enabled is required (default false).

| Method | Relative path | Contract |
| --- | --- | --- |
| GET/PUT | /option-library | {groups:[group]} library; immutable copies become per-item leaves |
| GET/PUT | /items/{itemId}/option-groups | Atomic complete group bindings/sort/defaults; canonical Option IDs and menu_revision returned |
| GET/PUT | /kitchen-routing | {enabled,revision,groups,item_overrides}; writes audited, MOCK-only |
| GET | /printers | Authorized Store mock-device choices, no endpoint values |
| POST | /kitchen-routing/preview | Existing menu_item_id/quantity/options input; tickets/rendered_text/coverage/source versions; zero Order/Outbox/Job writes |
| GET | /printing-diagnostics?order_id=&batch_id= | Persistent expected intents, optional Job, status/reason/real rendered snapshot; no execution or retry side effect |

Group: group_instance_code,name,kind(SPICY_LEVEL/ADD_ON/REMOVE/SIZE/CUSTOM/COMBO),selection_mode(SINGLE/MULTIPLE),required,is_active,sort_order,default_option_ids,options(existing leaf fields plus is_default). COMBO is metadata-only and delegates existing components. Item catalog option_groups=null means legacy; [] means explicit no-group mode and Quick Add. Required/single/default/price/Store checks remain server-authoritative; there is no new multi-select business maximum or general rules engine.

Routing groups: group_code,name,enabled,sort_order,category_ids,item_ids,combo_component_codes,logical_target,printer_id,optional clearly marked MOCK failure injection. Item overrides use menu_item_id/group_codes. Multiple logical groups sharing a device remain separate. Diagnostics expose intent_id/source_key/order_id/order_update_batch_id/group_code/group_name/logical_target/job_id(nullable)/state/reason/error_code/rendered_text/menu_revision/routing_revision/execution_mode. No job is never PRINTED. Frozen new event identity uses distinct group vs diagnostic namespaces; the existing queue and deduplication engine are reused.

Test-only `GET /api/v1/stores/{storeId}/template/runtime-safety` requires scoped Owner/Manager capabilities and returns actual allowed printing modes, endpoint-configuration flag, environment/profile and nonsecret build SHA. No credentials or transport endpoint are returned. Managed order/preview payloads preserve the complete existing option snapshot. Stable virtual Combo components require exact code/group; the adapter rejects unsupported task behavior and non-COLD linked legacy sides.

`GET /api/v1/admin/platform/overview?store_id=...` retains its requested-Store capability/module check. Non-ADMIN response organization/store arrays are now limited by existing accessible scopes; restaurant templates require accessible explicit organization ownership and an accessible source Store if present. ADMIN retains the global view. This is a security response fix (P6-SEC-OVERVIEW-001), not a new role or sharing model.

## Store-owned presentation (single-restaurant delivery)

`GET|PUT /api/v1/stores/{storeId}/presentation` requires Manager/Owner and `ADMIN_MENU_MANAGE` for that Store. GET returns only public branding/display fields, never receipts, credentials or endpoints. PUT patches the closed set `display_name`, `logo_url` (empty or `/merchant/logo.png`), `primary_color` (`#RRGGBB`), `default_locale` (`zh-CN|en|fr-CA`), `reporting_style` (`GENERIC|LEGACY`), `kitchen_configuration` (`STATION|TEMPLATE_GROUPS`), localized `notice`, `address`, `phone`. Saving display config preserves receipt config.

`GET|PUT /api/v1/stores/{storeId}/receipt-presentation` requires Manager/Owner and `ADMIN_PRINTING_MANAGE` for that Store. Example **implemented request contract**, using a synthetic station already owned by the target Store:

```json
{"enabled":true,"default_language":"en","kitchen_language":"zh-CN","frontdesk_language":"fr-CA","kitchen_station_codes":["BACK_KITCHEN"],"revision":0}
```

Station codes must be distinct active stations of the same Store. `revision` is server-owned and increments on save. Null target overrides inherit the default. Absent legacy configuration reads as disabled; GET never enables it. In this delivery only the explicitly enabled Allô MOCK Store consumes this renderer context. Saving affects subsequent order/batch events; it does not rewrite existing Jobs. Original-copy reprints require their frozen artifact. No physical print is triggered by config save.

Catalog/category/item/option DTOs optionally expose `name_fr`; order item/option and frontdesk beverage DTOs optionally expose `item_name_snapshot_fr` / `option_name_snapshot_fr`. Historical display uses order snapshots. Template group `name_translations` accepts the same three locales; optional `min_select`/`max_select` are distinct selected counts, with per-selection quantity1 for explicitly bounded non-ADD_ON groups. Omission on update preserves existing bounds; explicit JSON null removes them. Existing per-option canonical price authority is unchanged.

`refill_category_code` is server-owned catalog metadata consumed by ordering visibility and validated again at submit/Update. Client labels, notes, prices or category guesses cannot grant refill eligibility. Errors such as `REFILL_*`, `TEMPLATE_*`, `RECEIPT_STATION_NOT_ASSIGNED`, `RECEIPT_ORIGINAL_ARTIFACT_*` preserve their canonical diagnostic identity; a committed order and failed print Job remain separate outcomes. There is no public merchant bulk-import API in this delivery; the importer is invoked by the closed isolated Test bootstrap.


## Allô controlled release, 2026-11-12

`GET /api/v1/admin/menu/pricing-capabilities?store_id=…` returns explicit
`category_bulk_enabled` and `standard_size_enabled`. It does not infer a pricing
engine from restaurant name, locale, theme or receipt style.

`POST /api/v1/admin/menu/category-pricing/preview` accepts `store_id`, unique
`category_ids`, `direction` (INCREASE/DECREASE), positive two-decimal `amount`,
`currency: CAD` and explicit `include_inactive`. The server computes actual old
and new base prices and exclusions, and returns a 10-minute `preview_id`,
`menu_revision`, `fingerprint`, item changes and scope. Free refills and fixed
offers never participate.

`POST /api/v1/admin/menu/category-pricing/apply` accepts the same operation plus
`preview_id`, `expected_revision`, `fingerprint`, `idempotency_key`. It locks the
Store, rechecks server data, and commits prices, one menu revision increment,
strict audit and idempotency result atomically. Same key/body returns the prior
result; changed body/stale or expired preview returns 409. No Add-on, historical
order or PrintJob amount is changed. The three new endpoints require the existing
Manager/Owner/Admin gate plus ADMIN_MENU_MANAGE and MENU_MANAGEMENT. Existing
FRONTDESK capability registry and single-item/Add-on contracts remain unchanged.

`POST /api/v1/admin/menu/addons/reconcile` dry run now returns `menu_revision`
and `fingerprint`; apply requires `expected_menu_revision` and
`expected_fingerprint`, checked again under the Store lock. GET/dry-run do not
reconcile. Repeat no-change apply creates no new catalog rows/revision. Linked
ADD_ON template choices use canonical current names/prices/active eligibility;
CUSTOM/SPICY/SIZE retain independently verified server-side semantics. A client
snapshot group cannot opt out of canonical assignment or price validation. New
Owner-saved ADD_ON choices must reference a same-Store catalog Add-on.

Owner item-option GET reads run inside a read-only service transaction so JPA
option loading and canonical JDBC resolution share one datasource connection.
This preserves the response/authorization contract and prevents parallel
option reads from exhausting the bounded connection pool under OSIV.

The existing `GET/PUT /api/v1/stores/{storeId}/receipt-presentation` additionally
supports `kitchen_category_enabled` (category-code-to-boolean) and optional
`expected_revision`; stale saves return 409. Unknown/foreign categories are
rejected. Omitted mapping preserves the current mapping; direct-serve drinks
cannot be routed as kitchen items. Only new GRAB contexts freeze exclusions;
FRONTDESK_RECEIPT retains all sold items and historical contexts/Jobs are not
rewritten. A routing change increments menu revision for cache refresh. Printing
module and Manager/Owner printing permission remain required.

Controlled Allô PAD policy permits DISABLED/MOCK/PAD_DIRECT, never backend REAL.
Only explicitly frozen PAD intents may create physical artifacts; historical
MOCK/unspecified intents and Jobs cannot become PAD because a live mode changed.
New claims/start/payload require current PAD mode; authenticated owned in-flight
completion/failure remains reportable. No physical printer success is implied.

New Allô Print Center printer/module samples (no order or update batch) freeze
`diagnostic_intent.version=ALLO_PRINT_TEST_V1` and the current `execution_mode`.
Only `ADMIN_TEST_PRINT`/`ADMIN_MODULE_TEST_PRINT` with matching Store, module and
sample receipt type qualify. They use the same immutable physical artifact and
current-mode validation as receipts. Missing/MOCK historical intent is never
upgraded or automatically replayed. Existing endpoint/auth/Store checks remain.
In PAD_DIRECT, the Android Print Center connection button reads current
Store-authorized configuration then invokes native `RestaurantPrinter.testConnection`
on the store LAN. It opens/closes a socket, writes zero bytes and creates no job.
Its result is local to this screen and endpoint; other modes keep the backend
connection-test endpoint and persisted result. A regular browser cannot probe
PAD_DIRECT printer endpoints.

New Allô PAD receipt contexts freeze the physical brand as `Allo Nouilles` when
the configured UI name is exactly `Allô Nouilles`, because the installed GBK
printers cannot encode `ô`. UI/MOCK branding and historical frozen contexts are
unchanged. Strict encoding checks still reject unsupported order/item/note text;
this is not a general lossy character replacement.

### Allô financial adjustments and Sales Overview (V44)

Closed opt-in: the verified independent Allô runtime and Store code only; other
merchants retain existing behavior. `/api/v1/allo/stores/{storeId}/sales` uses
existing authenticated Store membership and ORDER_VIEW_DETAIL /
ORDER_MODIFY_SUBMITTED capabilities, including FRONTDESK. No manager PIN or tender.

V45 extends this contract. `GET /orders?date=YYYY-MM-DD&page=0` lists
submitted POS orders by their original business date with 50 rows per page.
The inclusive window is the Store's current day and the preceding 29 days.
It includes cancelled and partially voided orders. Detail includes every
original item and option, original and removed quantities, effective line
amounts, and adjustment history.

`VOID_ITEMS` also accepts `addons: [{option_id, quantity}]`. Each ID is
the original order option row. Quantity counts individual add-on portions
across the surviving servings. Main-item voids remove the add-ons attached
to the removed servings before a standalone add-on quantity is checked.
The existing lock, request identity, money calculation and audit transaction
cover both kinds of void.

`GET/POST /coupons` manages the Store's Coupon presets with the same
revision and `enabled` retirement semantics as discount presets.
`APPLY_COUPON` accepts `coupon: {id, revision}`. It captures the enabled
Coupon's saved percentage or fixed amount as the order's single pre-tax
discount. `REMOVE_COUPON` removes the application. Editing or retiring
the preset preserves orders and ledger entries that already used it.
The legacy adjustment hash omits new fields when absent.

- GET `/orders/{id}`: original item snapshots, cumulative void quantities,
  determined gross/discount/net/tax/total/collected, original business date,
  current revision and immutable adjustment ledger.
- POST `/orders/{id}/preview` and `/orders/{id}/adjustments`: `request_key`,
  `expected_revision`, `action` (`VOID_ORDER`, `VOID_ITEMS`, `DISCOUNT`,
  `REMOVE_DISCOUNT`), optional item_id/quantity rows, discount_type
  (`PERCENT`/`AMOUNT`), discount_value/name and reason. Preview performs no writes.
  Same-key/same-body replay is read-only; changed identity/content or revision
  returns409. A pessimistic lock refreshes OSIV state before comparison. Only
  the Store-local original submitted date may equal the current business day.
  Financial writes, void counts and before/after ledger are one transaction;
  audit failure rolls back everything. No financial offline queue.
- GET/POST `/presets`: shared server presets, id/revision-guarded modification
  and enabled=false retirement. Applied orders retain their own rule snapshot.
- GET `/overview?date=YYYY-MM-DD`: live completed in-store orders, using original
  submitted date. Orders cancelled entirely do not count; valid zero sales do.
- POST `/reports?date=...`: one immutable report id/snapshot/rendered text.
- POST `/reports/print`: report_id + request_key; one durable non-order
  SALES_OVERVIEW job, FRONTDESK_RECEIPT assignment/font, one copy, existing Pad
  lease/payload/result protocol. GET `/reports/jobs/{id}` permits scoped status
  reads without unrelated management permission. Same intent never requeues a
  failed/uncertain physical job. Explicit new report/manual reprint is required.

Money uses current TaxCalculator (14.975%, HALF_UP to cents per order): gross
excludes void quantities; discount is one capped pre-tax rule; net=gross-discount;
tax applies to net; total=net+tax. Collected=total for completed valid orders only,
with the disclosure that it is Store-rule bookkeeping, not Cash/Card reconciliation.
Daily tax sums determined order taxes. Live overview bypasses stale summary caches;
adjustments rebuild that Store/date's legacy aggregates transactionally.

New Allô direct pickup/takeout submissions become completed inside the original
submission transaction after tasks/inventory, before print dispatch; Finish is not
invoked and no original tasks are cancelled. Idempotent submit returns the same
completed order. Dine-in Finish is unchanged. Historical bounded repair retains
submitted_at and its date, stores the repair time separately and never redispatches.

New Allô order jobs merge only full matching stable item/modifier/price/note/combo
identities in rendering copies, with update batches isolated. Original-copy jobs
retain their exact saved artifact. Explicit current-order reprint uses effective
quantities and current determined money. New XS physical jobs map to existing
SMALL ESC/POS `1D 21 11`; other font modes and other Stores remain unchanged.

Order detail/open-editable/complete representation supports `financial_view=2`.
New Allô responses add financial_version/financial_adjusted and determined net/tax
and discount rule fields. An old bundled client receives a read-only net-allocated
line display for adjusted orders, so its old tax-from-line-sum display reconciles;
persistence and v2 gross snapshots are untouched. New add-only requests on adjusted
orders require financial_version=2. Legacy already-committed batch replays return
before this gate. Frozen prior requests are never rewritten. New UI shows the
server-confirmed financial amount and separately labels any not-yet-submitted
additions until server recalculation.

Retired B1-B8 spicy groups are exactly `allo_spicy_an_b1_v1` through `b8_v1`.
They and their bound SPICY_LEVEL options are soft-disabled with a menu revision.
Only persisted/frozen stale selections of these identities retain compatibility;
new selections have no required/default spice, while old order/print snapshots stay.

### Allô promotions and fixed-price combos (V46–V48)

- V2 Allô adjustments accept `ITEM_HALF_OFF` and `REMOVE_ITEM_HALF_OFF` with
  selected item IDs and quantities, using the existing preview, revision, and
  idempotency contract. Apply the single order discount after any item discount
  and calculate tax on the resulting net amount. Detail returns item and order
  discount amounts separately.
- In-store item requests may use `bogo: true`. The stored line quantity is the
  paid quantity. The existing production and beverage task for the line uses
  twice that quantity. Positive Add-on prices apply to both portions and
  per-serving configuration is shared. Order responses include `bogo` when used.
- `GET /api/v1/allo/stores/{storeId}/fixed-combos` returns enabled definitions.
  Owner and Manager use `?manage=true`, POST and PUT to manage definitions. PUT
  requires the current revision. A submitted line uses `fixed_combo_id`,
  `fixed_combo_revision`, quantity 1, and `fixed_combo_components`. Each
  component specifies its `group_code`, menu item ID, quantity 1 and normal
  item options. Store-owned item/category membership and required options are
  checked server-side. One order-item snapshot is returned per actual portion,
  linked by `fixed_combo.group_id`.
- The backend allocates the package price to the components in whole cents and
  adds charged Add-ons. This keeps child quantities and revenue available for
  Analytics and gives voids and item discounts a deterministic monetary basis.
  Receipt presentation displays the package base once and lists selected items.
- The standard catalog schema and hash are unchanged. D2-1 through D2-5 are
  ordinary Store-owned drink items. The old D2 remains in historic snapshots.
  An outdated selection that conflicts with current catalog validation retains
  its local draft for review. The new bundled interface requires Allô APK 1.3.0.

### Allô frontdesk checkout (V49)

Allô API paths below use `/api/v1/allo/stores/{storeId}/sales`. In-store submission creates a pending checkout in the order transaction. Direct pickup submission still sends its original kitchen work. Existing historical completed orders have no fabricated tender. Old clients can finish a newly tracked dine-in order and staff can register its tender from the Sales Overview pending list.

- `GET /pending-takeouts` lists uncollected completed pickups across business dates.
- Card and cash amounts are net event deltas for the selected day. Order counts use the final tender for money received on that day. Refund counts and amounts disclose actual refunds separately. A later collection on a previously zero-paid order cannot change the earlier daily totals.
- `GET /orders/{id}` includes payment, payment history and same-day correction eligibility. For a tracked order the collected amount is the amount actually registered.
- `POST /orders/{id}/checkout/preview` accepts expected_revision and optionally coupon {id, revision} or remove_coupon. It returns the authoritative total, tax, order_discount and discount_name without writing.
- `POST /orders/{id}/checkout` accepts action SETTLE, CORRECT or BALANCE, method CARD, CASH or ZERO, request_key, expected_revision, payment_version, expected_total and the same optional coupon selection for SETTLE. Repeat the original body/key after an uncertain result. A different key for an already settled order or stale amount/revision conflicts. Cash and card register only the tax-inclusive meal. ZERO requires an exact zero balance. The order lock covers coupon, money, finish and event writes in the same transaction. Settling a completed pickup never dispatches another production task or ticket.
- CORRECT moves a registered payment between Cash and Card on its Store-local payment date and retains the original event. BALANCE registers the amount actually returned or collected after an order adjustment. Original sales dates and actual payment dates are distinct. Frozen reports retain their original text.
- Overview, report snapshots and frontdesk report print include card/cash counts and net registered amounts, coupon count/amount, zero-value completions, pending amounts and previously unclassified history.

### Allô Past Order and reconciliation (V50, APK 1.5.0)

- Existing `POST /orders/{id}/preview` and `/adjustments` accept `expected_payment_version` from order detail alongside `expected_revision` and the stable `request_key`. A stale payment version conflicts with `CHECKOUT_CHANGED`. Exact replays take precedence over version checks. Preview returns `sync_tender` and the projected collected amount without modifying either record.
- For a current-business-day completed order with a matching, balanced CARD or CASH payment and no BALANCE history, `DISCOUNT`, `REMOVE_DISCOUNT`, `APPLY_COUPON`, `REMOVE_COUPON`, `ITEM_HALF_OFF` and `REMOVE_ITEM_HALF_OFF` amend the original registered amount and coupon share in the same transaction as the price edit. This also requires order completion authority and operational POS access. The new event appears as `AMEND` in `payment_history`. A zero balance after an edit retains the tender for reversal.
- An unversioned legacy request keeps order-only semantics. Unsettled, originally ZERO, voided, already discrepant or refunded orders do not automatically amend a payment. Finish and BALANCE retain their contracts.
- `GET /overview` exposes `coupon_discount`, `coupon_orders`, `other_discount` and `reconciliation` with `open`, `transfers`, `incoming`, `outgoing`, `expected`, `difference`. The expected collection is sales including tax less untracked legacy sales, plus the sales-day rounding adjustment, plus signed receipts for other sale dates, less signed receipts for these sales on other dates. Difference is registered card and cash net of actual refunds less expected. Today also lists earlier unresolved records without adding them to today's amounts.

### Allô cash totals (V50)

- Order detail and checkout preview add `cash_total`. `total` and `expected_total` remain the exact post-discount, tax-inclusive order amount. Only CASH rounds once to the nearest $0.05. Both dine-in and pickup use this rule. CARD uses cents. Exact zero continues to settle as ZERO.
- Order detail and adjustment preview return `payment_due` for comparing against `payment.received`. Historical exact-cent payments have null `cash_rounding`. A cash settlement records signed `cash_rounding` as received minus the exact bill. Event `rounding_delta` is the change in that value. A method change reassigns the original registered base amount, preserving any outstanding actual refund. Price changes within one nickel may update rounding with no cash movement.
- `payments.cash_rounding` is the signed sum of event deltas for the collection day, already included in cash. `reconciliation.sale_rounding` belongs to the order day. Cross-date transfers carry the actual rounded payment once. Older frozen reports remain unchanged. Only explicitly requested final receipts for settled cash payments show cash rounding and paid amount. The Pad must use 1.5.0 (10) or later to display distinct tender totals and reconcile rounded payments.
