# SYSTEM DOCUMENTATION

## Uber Store capability and confirmed Add-on identity (V37)

`UBER_EATS` is an optional formal Store module in catalog/graph V3, default off.
V37 adds the key and explicitly backfills existing Stores disabled; normal Owner
Store provisioning also persists it disabled when older immutable profiles omit it.
Authenticated module configuration controls the Frontdesk badge, desktop sidebar, both Uber routes
and Owner/Admin navigation. Store switches reset context immediately and discard
stale capabilities. Store/Organization access and roles are checked before module
authorization; disabled Store APIs return `403 MODULE_DISABLED`. Connection,
Inbox, Today, mapping, preview, Accept/Deny/retry, manual reprint and internal
import/recovery all require this capability. Signed webhooks retain durable receipt,
but a disabled mapped Store cannot create orders or run import/recovery. Module
enablement neither binds a Store nor enables Production; enabled configuration
management remains available before credentials or binding are complete.

Owner confirmed option 370 on `braised_beef_noodle` as `tea_egg` / 加卤蛋 /
Extra Tea Egg, group `ADD_ON`, type `addon`, linked to the existing Store catalog.
The reviewed Staging reconciliation preserves ID, price 1.99, active state and all
historical order/print snapshots. No generic egg name inference is performed.


## Uber webhook signing-key contract

`UBER_EATS_WEBHOOK_SIGNING_KEY` is the backend HMAC key. An enabled Production
integration requires an explicit key and `UBER_EATS_ENVIRONMENT=production` in a
Production runtime. Sandbox retains the legacy OAuth client-secret fallback;
an explicit key replaces that fallback rather than trusting both credentials.
Raw bytes, lowercase SHA-256 HMAC, constant-time comparison, signature-before-parse
and environment guards are unchanged. Only the exact webhook POST bypasses POS
Bearer login. The deployed key must match the PROD App's Basic HMAC Primary
Signing Key; Secondary Signing Key overlap is not implemented.
The full menu audit and stable parent contexts are recorded in the
[comparison](docs/governance/UBER_TEST_MENU_FULL_COMPARE_20261002.md) and
[approved final mapping table](docs/governance/UBER_KITCHEN_MAPPING_FINAL_20261002.md).
Mapping is explicit and fail-closed; names never authorize automatic persistence.

## Uber read-only scopes and receive-only Production preparation

`UBER_EATS_PROCESSING_MODE` is a process-wide permission ceiling evaluated before
Store bindings are loaded. Default `ORDER_MANAGER` retains the `eats.order`
requirement and legacy behavior. `KITCHEN_MIRROR` requires
`eats.store.orders.read`; the target read-only scope set is
`UBER_EATS_SCOPES=eats.store eats.store.orders.read`. A mirror process cannot
create an ORDER_MANAGER binding or invoke remote Accept/Deny, even if a stale
binding is configured incorrectly. New bindings inherit the global mode; each
order still freezes the binding's mode. No remote Cancel, Store mutation or Menu
mutation capability is added.

Client Credentials requests use the actual configured scope string. The token
remains in memory, refreshes before expiration and is invalidated after 401. If
a token response includes `scope`, its critical mode permission is validated
before caching; an absent scope field remains compatible. Missing OAuth
credentials fail closed before token HTTP calls. API errors never retain remote
response bodies, credentials or tokens.

`UBER_EATS_ENABLED=true` plus `UBER_EATS_WORKER_ENABLED=false` is receive-only:
valid signed events are durably committed before empty HTTP 200, supported events
receive `HELD_RECEIVE_ONLY`, and no new integration order, internal order, task,
Print Job or PAD_DIRECT dispatch is created. OAuth credentials may remain absent
until processing is authorized; a usable signing key is still mandatory. Disabled
integration returns 503; invalid signatures 401, environment/malformed input 400,
and event ID/body conflicts 409. Persistence failure cannot ACK 200. GET on the
webhook path returns 405 and does not relax POST authentication.

Turning the worker on never promotes held notification/release receipts. Before
any Production worker startup, an explicit UTC ISO-8601
`UBER_EATS_PROCESSING_NOT_BEFORE` watermark and nonempty
`UBER_EATS_STORE_CUTOVERS` JSON (verified Uber Store UUID -> UTC Z instant) are
required. Unlisted Production Stores cannot import. Each Store uses the later
global/store boundary; after pausing a Store module, advance only its own
watermark before resuming to prevent replaying the paused interval. Other
Stores' boundaries remain unchanged. Older pending receipts
are retained as `HELD_CUTOVER`; delayed remote orders with old or unusable
`placed_at` cannot bypass it. Existing unimported pre-cutover integration rows
require `CUTOVER_REVIEW_REQUIRED`. Held cancellation/edit events are safety
signals: when processing is enabled they are applied before eligible imports,
without reviving held notifications. Already imported order/print history is
preserved. No delete/reset/requeue/replay tool is introduced; an operator reviews
retained evidence and obtains explicit disposition authority for any exceptional
recovery.

The default remains disabled, and Production examples additionally set the
worker false. Changing receive-only into import is a separate real-order and
printing gate: enabled Stores already using PAD_DIRECT may print immediately
when an accepted order is permitted. Code readiness does not prove a deployed
signed Production POST or grant Store Access. See the
[Production webhook runbook](deployment/cloud/README_UBER_PRODUCTION_WEBHOOK.md)
for configuration, backlog inventory and activation boundaries. This change
alone does not deploy or activate Production.

The [two-store operator runbook](deployment/cloud/README_UBER_TWO_STORE_ACTIVATION.md)
uses existing Store modules, binding/mapping APIs and canonical Add-on FK
assignments. It adds no self-service onboarding, remote Store/menu/order writes,
second Add-on identity, new order pipeline or PAD_DIRECT state change. A local
module pause stops new imports but does not retract existing queued Print Jobs.

`deployment/cloud/configure-uber-production-receiver.py` performs the bounded
configuration-only bootstrap on the current verified Production image. It reads
the Primary Signing Key from stdin, reuses the existing private Compose model
and both deployment locks, backs up the database/configuration, and changes only
the Primary key and receiver enablement. The worker stays false, cutovers empty
and OAuth credentials unchanged. Public HMAC probes are synthetic supported
notifications, retained as HELD_RECEIVE_ONLY; they do not prove official Uber
delivery. Acceptance checks the committed event and zero new Uber orders,
kitchen/production tasks or Print Jobs. Failure restores the disabled receiver
and worker on the same image, including when the existing smoke exits early.

## Uber TEST Store and kitchen-mirror evidence

The fixed HTTPS TEST webhook targets Staging Store 1 / organization 1 /
`STG005_SRC_20260809_R01`, Uber TEST UUID
`bd993244-5589-4b19-8f0d-dc2ba73d4273`, printing MOCK. Current deployed identity
belongs in [CURRENT_STATE](docs/governance/CURRENT_STATE.yml); real TEST consumer
order → human Uber Pad Accept → accepted-state detection → shared kitchen/print
pipeline is documented in the [real E2E evidence](docs/governance/UBER_KITCHEN_MIRROR_E2E_20261002.md).
The TEST integration remains enabled after resigning Order Manager. The accepted
worker supports this store even with `order_release_enabled=false`. Production
activation and physical-printer acceptance remain separate gates.

## Staging PAD_DIRECT runtime policy

Staging uses an explicit `DISABLED,MOCK,PAD_DIRECT` mode ceiling and continues to
reject REAL. Endpoint write permission is a separate
`APP_PRINTING_ENDPOINT_CONFIGURATION_ENABLED` field. The Owner-authorized
endpoint batch changes only that permission to true; no business code changes
or application build are needed. Application images remain `7b70a4f` / V30.
See the [bounded policy runbook](deployment/cloud/staging-pad-direct/README.md).

The previous mode-only deployment is [recorded here](docs/governance/runtime/STAGING_PAD_DIRECT_POLICY_20260930_EVIDENCE.md).
Endpoint config `d2316234` is deployed: create/update API, REAL rejection and
42 HTTPS/WSS checks passed. Temporary unassigned API-test printer was deleted;
Store 18 still needs confirmed real endpoints and module mapping. No online
PENDING job was created; payload generation passed focused tests. See the
[endpoint execution evidence](docs/governance/runtime/STAGING_ENDPOINT_POLICY_20260930_EVIDENCE.md).
Chinatown is Store 18; bind only confirmed endpoints, preserve module assignment
settings, and do not generate executable PENDING jobs without paused Pad workers.
Backend PAD_DIRECT queues payloads and returns before TCP transport. Existing
queued jobs remain claimable after mode/policy rollback. Production is out of scope.

## Staging HTTPS ingress

Staging ingress 的一次性 Compose 校验按服务器 v5 的字面美元转义及字节数字字符串序列化比较，
重建后再核对实际容器 Env/Entrypoint/Cmd；差异会触发 Staging 配置回滚。

The bounded ingress configuration is in `deployment/cloud/staging-ingress/`.
It adds only the Staging TLS hostname to the existing edge Nginx and uses a
separate host relay to the existing loopback Staging entry. Production HTTP
remains unchanged. Staging uses Tomcat NATIVE forwarded-header processing with
exact-proxy trust; Origin and the existing REST CORS whitelist are preserved.
No application image, business contract or migration is changed. See the
[ingress runbook](deployment/cloud/staging-ingress/README.md) for deployment,
renewal, rollback, runtime-address guards and Android configuration. Repository
configuration alone does not prove public runtime acceptance. The deployed
Staging URL is `https://staging-pos.lanzhounoodlesmtl.com`; public TLS, API,
CORS, real WSS upgrade and renewal dry-run passed on 2026-09-30. See
[Phase 1 evidence](docs/governance/runtime/STAGING_HTTPS_PHASE1_20260930_EVIDENCE.md).
The standard future Staging deploy must retain this forwarding/mount overlay;
see the ingress runbook before replacing either app container.

Printing Reliability Staging (2026-09-28): exact application
`7b70a4fac4e350444bcd37687ca88a8636ff8f2a`, Flyway V30; endpoint-free
MOCK/API acceptance PASS for the executed slice. The matching bundled debug APK
is versionCode 3 / `0.3.0-printing-reliability`. Real three-Pad/TCP/renderer
acceptance, online PAD_DIRECT state transitions and the remaining browser
interaction checks are not implied by that PASS. See
`docs/governance/PRINTING_RELIABILITY_EVIDENCE.md` for evidence and limitations.
Production remains unchanged at V28; this package is not Production-approved.

Printing acceptance compares the full Menu Catalog business representation
excluding only the per-response `generated_at` clock; revision/content hash,
Store/Organization, pricing, names and eligibility must remain identical.

Pad print-origin proof uses the bytes of the existing SHA-256 device-token
hash; its persisted representation is Base64 (the canonical device-registration
contract), while the HMAC signature and body/auth digests are lowercase hex.
Native and server interoperability is tested through real registration logic.

Staging release retention treats NUL-containing opaque state artifacts
(executables/caches) conservatively: all retained releases are protected and
the binary is not interpreted as line-oriented evidence. This prevents slow
pre-build scanning without weakening cleanup safety or changing runtime code.

Current Production runtime (2026-09-28): exact accepted application
`11996ef919d9b28ee5366c7e40a58a78c074b675`, Flyway V28. Uber PR #234/V29
are excluded from Production. DB container/storage and printing/device/Store
configuration preserved; 21 read-only smoke checks passed. Release-local
Compose configuration and rollback limits are recorded in
`docs/governance/PRODUCTION_V26_V28_RELEASE_EVIDENCE.md`. Earlier release
observations below are historical, not the current deployed identity.

> 2026-08-24 Production V10 → V26 release: the exact immutable application
> artifact accepted on Staging at SHA
> `ae446874e6a6bc7d2c19cdbc1ca92603ed53d6de` is now deployed to Production
> with backend image
> `sha256:d4e20d682b12fc7f0055eb7e259972af4bd118989cf54109272c3217c3ad8a77`
> and frontend image
> `sha256:2071601ba5064e323dad1723cf210dac14b079fdabb717bc2e3b6ebcc6ccbfb9`.
> Normal Flyway startup advanced the retained Production database from exact
> V10 to exact V26 while preserving the PostgreSQL container and canonical
> business/printing fingerprints. Fresh backup, isolated restore/migration,
> read/write clone smoke, Android compatibility, recovery proof, frozen-RC
> preflight, private/public authenticated smoke and post-deploy verification
> passed. The current Android app remains compatible and no real credential,
> Printer/Pad binding or hardware action occurred. Phase B Part 2 Owner manual
> acceptance remains pending and Phase C is not authorized. See
> `docs/governance/PRODUCTION_V10_V26_RELEASE_EVIDENCE.md`.

> 2026-08-22 Phase B Part 2 P0/P1 repair: Frontdesk now uses only Store-scoped
> tables with guarded loading/switching, a single static SockJS/STOMP lifecycle
> and bounded reconciliation. Printing requirements follow enabled logical
> Store roles; endpoint-free MOCK supports PrintJob snapshots and reprints
> without repeated 403 polling. Admin reads are Store-scoped, and reviewed
> Staging release/log/disk hygiene plus request timing observability are active.
> Exact implementation SHA `7dfe1e9d691941c6c36ee61aaaa69b4e17fca9ed`
> is represented by final exact Staging artifact
> `ae446874e6a6bc7d2c19cdbc1ca92603ed53d6de` after governance/evidence sync;
> Flyway remains V26 and Owner manual acceptance remains pending. See
> `docs/governance/PHASE_B_PART2_P0_P1_REPAIR_STAGING_EVIDENCE.md`.

> 2026-08-23 Frontdesk browser bootstrap repair: the Vite browser bundle maps
> the Node-style `global` reference used by SockJS transitive code to the
> standard browser `globalThis`. This keeps static Frontdesk realtime imports
> bootable without adding a product step or changing the WebSocket contract.

> 2026-08-23 Staging hygiene compatibility repair: BuildKit cache dry-run now
> consumes Docker Buildx's fixed, delimiter-safe Go-template fields directly.
> It no longer requires host `jq`, while retaining strict field validation,
> exact-plan replay, protected active/Production images, and cache-only scope.
> Builder identity uses the broadly supported fixed-name inspect output and
> requires the local `default`/`docker` builder node to be running.
> The dry-run plan also binds the installed Buildx 10GB retention spelling:
> current `--reserved-space` or legacy `--keep-storage`; no other option is
> accepted and execute must observe the same CLI contract.
> Buildx records that are not reclaimable may legitimately omit `LastUsedAt`;
> an empty timestamp never qualifies a reclaimable record for deletion.

> **Governance notice (2026-08-21):** this file is the supporting current
> technical reference, not Phase, Package, Gate, next-action or deployment
> authority. Read `AGENTS.md`, `docs/governance/AUTHORITY.md` and
> `docs/governance/CURRENT_STATE.yml` first. The chronological status/evidence
> notes below preserve technical context and must not be interpreted as current
> mutation authorization.

> 2026-08-22 Phase B Part 2 Owner-flow correction: normal Owner Store creation
> is one transactional business action. Profile/Master materialization,
> Store-local default tables, explicit Owner Store membership, endpoint-free
> logical printing roles, operational readiness evidence and automatic
> activation complete internally before the API returns. Success commits only
> as canonical `status=active` plus `lifecycle_status=ACTIVE` (`LIVE`); failure
> rolls back the Store aggregate and replay is side-effect free. Normal creation
> does not create synthetic staff credentials, devices, heartbeat/proof or real
> printer bindings. Owner Home no longer exposes Part 2 provisioning/readiness/
> activation controls. Store Context and workspace/overview APIs expose shared
> `operational_state`/`is_live`; Admin Shell, StoreSwitcher and Frontdesk consume
> that contract. Printing Management requires Store authorization plus an
> enabled module, but not pre-existing hardware capability; runtime dispatch
> remains fail-closed. No Flyway change is required.

> 2026-08-22 Phase B Owner-flow acceptance repair: the reviewed Staging host
> uses `ops001-jq-compat.py` when system `jq` is unavailable. The compatibility
> subset now explicitly validates the exact list-cardinality filters used for
> the post-create Frontdesk table baseline and empty synthetic device list.
> This fixes a fail-closed acceptance false negative; it does not change Store
> lifecycle, module access, provisioning data or runtime API behavior.

> 2026-08-22 final Phase B Part 2 product-flow acceptance: exact application
> SHA `d0b1bde3a0e3382032a214a315703c5c18d4d058` is deployed on isolated
> Staging with Flyway V26. Synthetic Store 21 passed one-action
> `Create -> LIVE`, immediate same-token Frontdesk access, endpoint-free
> Printing Management, Store-local Menu isolation, rollback/replay and
> Master/Profile immutability. Owner-created Staging Chinatown Store 18 now
> exposes canonical `LIVE` consistently through Store Context and Owner
> overview; Frontdesk and Printing Management return HTTP 200 with zero
> physical printer bindings. Failed acceptance fixtures 19/20 were removed by
> the reviewed cleanup path while historical evidence was preserved. Owner
> manual acceptance remains pending. See
> `docs/governance/PHASE_B_PART2_PRODUCT_FLOW_STAGING_ACCEPTANCE_EVIDENCE.md`.

> 2026-08-22 earlier internal Phase B Part 2 repository implementation and
> exact-SHA Staging
> automated acceptance are complete on application SHA
> `72fecac3a17e0ac40d6207f4c501eb0308210123` with Flyway V25. The implementation
> adds additive readiness/evidence history, Store-local provisioning ledgers,
> logical printer-role readiness, synthetic device proof and the locked Owner
> activation coordinator. Final automated acceptance passed on synthetic Store
> 17; Owner manual acceptance is pending. The implementation remains
> fail-closed and Staging-only for validation fixtures: it does not authorize
> real Store, credential, Printer, Pad or Production mutation, and Phase C
> remains unauthorized.

> 2026-08-22 Staging Store cleanup audit: the isolated Staging Owner Dashboard
> was reconciled against the database and current provisioning/reference
> records. Store 1 (`STG005_SRC_20260809_R01`) is the retained STG005 and the
> required synthetic source/reference Store; the current bootstrap provenance
> records `source_store_id=1`. Sixteen other Stores were
> classified as disposable automated or Owner test fixtures, but no reviewed
> Store deletion/decommission path exists in the current repository. Cleanup
> therefore failed closed with zero Store deletions; no historical evidence,
> Master Menu, Store Profile, mapping, Production or real hardware state was
> mutated. See
> `docs/governance/PHASE_B_STAGING_STORE_CLEANUP_EVIDENCE.md`.

> 2026-08-22 Part 2 runtime repair: provisioning responses now use the
> transactionally persisted request returned by the request coordinator, so a
> successful write is reported as `COMPLETED` rather than exposing the stale
> reservation state `PROCESSING`. A focused regression test covers this
> response-state boundary. This repair does not change the readiness contract,
> Store/Organization scope, credential delivery policy or activation gate.

> 2026-08-22 Staging acceptance tooling repair: the host-side jq-compatible
> parser now extracts the nested provisioning response fingerprint at
> `.data.readiness.readiness_fingerprint` as well as the existing readiness
> endpoint shape. The parser regression test covers this exact response shape;
> no credential or endpoint value is emitted.

> 2026-08-22 Device readiness boundary repair: authenticated device heartbeat
> now requires the Store-local PRINTING module to be enabled, but does not
> require an environment or hardware printing capability. Heartbeat is a
> readiness signal and has no physical print side effect, so this preserves
> DISABLED/MOCK Staging safety while allowing the synthetic Part 2 device TTL
> and proof contract to be exercised.

> 2026-08-21 Owner confirmed `PHASE_B_PART1_OWNER_ACCEPTANCE = PASS` after the
> exact-SHA Staging automated acceptance. `CURRENT_STATE.yml` now closes Part 1
> and records `PHASE_B_PART2` as Owner-authorized for planning and implementation
> within the current roadmap candidate scope. This does not authorize Phase C,
> real Chinatown/Sainte-Catherine creation or activation, real credential
> mutation, physical Printer/Pad binding, Production deployment, migration or
> restart. The Part 1 Staging runtime remains the historical exact SHA
> `dc2836f6805aa97c24454a27371f88d307db2c5e` / Flyway V22 until a later
> Part 2 exact-SHA workflow is separately executed.

> Phase B Store option identity contract: provisioning promotes each active
> standard Size semantic to one Store-local canonical `SIZE` row using the
> system-controlled `size_small`, `size_regular` or `size_large` code. Duplicate
> or inactive legacy Master Size rows retain independent Store-local rows and
> Master mappings, remain inactive/noncanonical, and receive a stable code
> derived from Master `option_ref`; the immutable Master/Profile artifacts are
> not rewritten. Owner generic ADD_ON/REMOVE edits validate canonical `SIZE`
> rows without allowing type-only legacy rows to block unrelated mutations.
> Explicit Size Configuration still canonicalizes compatible legacy rows, and
> a canonical `SIZE` row with a missing code remains invalid. No schema or data
> backfill is required.

> Kitchen modifier presentation contract: Menu Management defines orderable
> Store options, while Store-scoped Printing Display Rules are optional wording
> overrides and never admission control. `KitchenModifierTokenResolver` uses
> frozen `OrderItemOption` group/code/name/quantity snapshots for both order
> submission and HOT_KITCHEN re-rendering. Known ADD_ON/REMOVE codes retain
> their existing shorthand; an unknown, Store-only or legacy code falls back
> visibly to the frozen label (`加牛筋` -> `+牛筋`) instead of being silently
> dropped. Display labels are presentation fallback only and are not used for
> Combo identity, deduplication, station routing or Store isolation. Printing
> preview uses the same resolver; because its existing request supplies sample
> codes rather than order snapshots, an unknown preview code is itself the
> visible sample label. Existing nonblank `PrintJob.rendered_text_snapshot`
> reprints, FRONTDESK_RECEIPT, Combo component/egg semantics, station routing
> and MOCK/REAL/PAD_DIRECT transport remain unchanged.

> Printing Display Rule revision lifecycle: revision identity is
> `(rule_set_id, revision_number)`. `fingerprint_sha256` is a content checksum
> and query key, not a historical uniqueness identity, so a later rollback may
> publish the same canonical content/fingerprint as an older immutable
> PUBLISHED revision. Each rule set has at most one mutable DRAFT. Saving
> content equal to the active revision returns `lifecycle_result=ALREADY_ACTIVE`
> without creating a revision; saving historical non-active content creates or
> updates the single DRAFT, and publishing atomically advances
> `active_revision_id`. V22 replaces the historical fingerprint unique
> constraint with a normal lookup index and adds the single-DRAFT partial
> unique index. `OPTION-CODE-STABILITY` remains separate deferred debt.

> 2026-08-21 Printing Display Rule lifecycle Staging acceptance: PR #181
> merged at exact SHA `dc2836f6805aa97c24454a27371f88d307db2c5e` and
> isolated Staging applied Flyway V22. Store 1 rule set 3 successfully
> published `addon_beef_tendon` as `+牛筋` (v9), changed it to `+牛筋鸡`
> (v10), and rolled back to `+牛筋` (v11). v7/v9/v11 intentionally share a
> content fingerprint while retaining distinct revision identity; v6/v7/v8
> remained unchanged, active pointer moved to v11, and DRAFT count returned to
> zero. Saving active v11 again returned `ALREADY_ACTIVE` without a new
> revision. GRAB/HOT_KITCHEN preview resolved `+牛筋`. The actual Store-local
> option remains `addon_beef_tendons`, so `OPTION-CODE-STABILITY` remains
> separate debt. Health/readiness passed and Production was not mutated.

> 2026-08-21 Phase B Part 1 Staging automated acceptance: exact merged runtime
> `96c81cf4fab8e771187ceeddeed28e5fc3e87f4a` is deployed to isolated Staging
> with Flyway V21. Canonical acceptance created inactive validation Store 11,
> `PHASE_B_VALIDATION_STORE_96C81CF_R1`, and passed Owner authentication,
> Organization scope, Profile/Master materialization, independent local IDs and
> mappings, modules, item/category/pricing/Combo/Printing Rule isolation,
> Store-only item behavior, idempotent replay and global immutability. A
> separate scope probe returned HTTP 403 for a wrong Organization and fixture
> hygiene passed. Endpoint-free Store 1 MOCK jobs verified the Combo side as a
> standalone first line, no duplicate side modifier, parent-only note,
> preserved `COMBO_EGG + combo_fried_egg` HOT eligibility, no COLD side leakage
> into HOT_KITCHEN, and a nonblank FRONTDESK_RECEIPT snapshot. The persisted
> display contract renders that fried-egg semantic as `+煎`; changing it to
> `+蛋` would be a separate Display Rule/master-data decision. Production and
> real printer/Pad state were not mutated. Owner manual Part 1 acceptance
> subsequently passed; Phase B Part 2 is now the active authorized package. No
> real Store, credential, printer/Pad binding or Production state was changed.

> 2026-08-16 Phase B Part 1 combo acceptance payload repair candidate:
> Staging deploy of `origin/main@a9be0c858dab52ef46170551e14f7c8633ffac72`
> passed health, readiness, runtime evidence and Flyway V21. Phase B Part 1
> acceptance then created validation Store
> `PHASE_B_VALIDATION_STORE_A9BE0C8_R1` / `store_id=7` and passed provisioning
> replay, materialization, Store context/catalog, item/category isolation,
> Store-only item isolation and pricing independence. It stopped at combo
> independence because the acceptance helper sent combo components at the
> top-level `components` field while the canonical combo API expects
> `groups[].components` when group updates are present. The repair changes only
> the acceptance payload shape and jq fallback for that fixed filter. Production
> remains no-mutation; the next Staging acceptance rerun must use a new
> validation Store code.

> 2026-08-16 Phase B Part 1 jq fallback replay repair candidate:
> Staging deploy of `origin/main@489e157433307c4b5aabdeb99e069a77e84561f5`
> passed health, readiness, runtime evidence and Flyway V21, then Phase B
> Part 1 acceptance created validation Store
> `PHASE_B_VALIDATION_STORE_489E157_R1` / `store_id=6` and completed the
> provisioning ledger. Acceptance stopped at the replay assertion because the
> jq-absent Staging host used `ops001-jq-compat.py`; its `-er` boolean path
> returned exit 0 without printing `true`, so command substitution read an
> empty value. The repair restores jq-compatible boolean output and adds a
> replay regression assertion. Production remains no-mutation; the next
> Staging acceptance rerun must use a new validation Store code.

> 2026-08-16 Phase B Part 1 Master fingerprint repair candidate:
> Runtime-gate repair PR #167 is merged and deployed to Staging at
> `218777e418c7415fee4deff7f1c026b3897308d9`; health/readiness, Flyway V20,
> runtime evidence and acceptance `--validate` passed. Runtime acceptance then
> reached Owner login/workspace and provisioning catalog, but `provision_first`
> returned HTTP 400 before Store creation. DB evidence shows no target Store
> and no provisioning ledger row. Fresh audit identifies Chain Master Menu
> fingerprint drift: V19 stored
> `e55ad23773753ade22e3e090622c361b58268ae5b43ee354ec7eef5b78f233f7` while
> runtime canonical JSON validation recomputes
> `ef28a4d160373f0f08b810a6b82d1f3c84f2c7d4aa076cceac00836a13d4f38c`. The
> repair adds additive Flyway V21 to align the persisted Master/Profile
> fingerprint authority and updates API/acceptance constants. Production
> remains `NO_MUTATION`; this does not authorize Phase B Part 2, activation,
> credential mutation, printer endpoints or hardware binding.

> 2026-08-16 Phase B Part 1 Staging runtime-gate repair candidate:
> Auth-prefix repair is merged and deployed to Staging at
> `6fff80e81651727f27f5b999c2e9c5c438fd7f31`; health/readiness/Flyway V20 and
> acceptance `--validate` passed. Runtime acceptance stopped before Store
> creation after Owner login/workspace passed and catalog returned HTTP 403.
> Fresh runtime evidence shows the backend container lacked
> `APP_FEATURES_PLATFORM` and `APP_PHASE_B_PROVISIONING_ENABLED`. The repair
> maps and validates those flags only for the isolated Staging deploy helper;
> backend cloud defaults remain fail-closed, and Production remains
> `NO_MUTATION`.

> 2026-08-16 Phase B Part 1 authorization prefix repair candidate: Owner
> superseded the previous Phase B Part 1 acceptance convention that required
> the Owner login identifier to begin with `STG005_`. Phase B Store
> provisioning authorization is authenticated principal plus `OWNER` authority
> plus active Organization Owner membership plus exact Organization scope; the
> login/username prefix is not a product permission boundary. Fresh audit found
> the backend provisioning API and frontend Owner surfaces already follow
> role/membership/scope gates, while the Phase B acceptance helper and jq
> fallback contained the blocking prefix assumption. The local repair updates
> only that acceptance/tooling path, preserving explicit `STG005_` checks for
> synthetic bootstrap/fixture identity. Local validation passed the Phase B
> acceptance helper test, focused backend authorization tests, full backend
> tests, frontend tests and frontend build. Frontend lint still fails on
> pre-existing unrelated lint debt. Staging remains deployed at
> `83741ea88e07bf6735462fb5f3816650b6db59b4` / Flyway V20 until the repair
> passes PR/merge, exact-SHA Staging deploy and automated acceptance. Agent 6
> returned `PHASE_B_AUTH_PREFIX_REPAIR_ACCEPT`; Production remains no-mutation.

> 2026-08-16 Phase B Part 1 Staging runtime update: V19 repair PR #163 first
> deployed `origin/main@397bf09d01371961f6a438db67fd069afa7ed049` and brought
> Staging to Flyway v20 without Flyway repair/clean/history edit. Follow-up PR
> #164 added the reviewed `ops001-jq-compat.py` fallback for jq-absent Staging
> hosts, and `origin/main@83741ea88e07bf6735462fb5f3816650b6db59b4` is now the
> deployed Staging SHA. Fresh preflight, exact deploy/start, loopback health
> and Phase B acceptance `--validate` all pass for `83741ea...`; the validate
> action performs no login, Store creation or API mutation. Automated Phase B
> Part 1 Store creation remains blocked by runtime credential identity drift:
> current `user_credentials` contains zero `STG005_` login identifiers even
> though Organization/Store STG005 rows and historical governance claim a
> synthetic Owner credential exists. Credential identity reconciliation remains
> a separate Staging Owner gate and must not be bypassed with legacy `owner`
> login, raw SQL, Production access, or relaxed synthetic identity checks.

> 2026-08-16 Phase B Part 1 V19 Staging runtime repair: exact `origin/main`
> `908902b41d4d4b34b0ce663da4a7dd75800cdb36` completed release/env
> preparation, fresh same-host preflight and Staging deploy/start, but health
> check failed because Flyway V19 attempted to insert Master Menu options with
> `sort_order = null` for source Profile options that do not carry that field.
> Read-only DB evidence showed Flyway successful through V18 and no successful
> V19 row, so no Flyway repair/clean/history edit is required or allowed. The
> repair gives V19 option seed rows a deterministic ordinality fallback and
> updates the Flyway manifest. Production remains no-mutation.

> 2026-08-16 Phase B Part 1 Owner New Store Provisioning repository
> implementation: Owner has granted
> `PHASE_B_OWNER_IMPLEMENTATION_APPROVAL = GRANTED_FOR_PART_1`. Fresh
> repository authority at implementation start was
> `origin/main@0de03c773ef04594e7d737c6bccdf6f607692eca`; implementation merged
> through PR #161 at `4ace6988dd4793b3b7259bf7455289af24f13d4b`. Part 1
> repository implementation is now pending fresh Staging runtime preflight,
> exact-SHA Staging deploy and automated acceptance. It adds additive Flyway
> V18-V21, `LANZHOU_CHAIN_MASTER_MENU/v1`,
> `ST_DENIS_CANONICAL_PROFILE/v2`, Owner-only idempotent Store provisioning
> APIs, Store/Profile/Master provenance, validation fixture hygiene, Owner
> Dashboard Create New Store UI and a Staging acceptance harness. Materialized
> Part 1 Stores are synthetic/non-active validation fixtures with Store-owned
> menu/config/printing-rule rows, new local DB IDs, Master mappings and runtime
> `MOCK` printing mode. This does not authorize Phase B Part 2, final
> activation, Chinatown, Sainte-Catherine, physical printer/Pad binding, final
> staff credentials, Production deploy/restart/Flyway or Production mutation.
> Agent 6 final repository review returned `PHASE_B_PART1_ACCEPT`; next gate is
> fresh Staging runtime preflight before exact-SHA deploy from the current
> fresh-fetched `origin/main`.
> Evidence:
> [PHASE_B_PART1_IMPLEMENTATION_AUDIT](docs/archive/governance-pre-simplification/agile/PHASE_B_PART1_IMPLEMENTATION_AUDIT.md)
> ,
> [PHASE_B_PART1_PACKAGE_PLAN](docs/archive/governance-pre-simplification/agile/PHASE_B_PART1_PACKAGE_PLAN.md),
> and
> [PHASE_B_PART1_IMPLEMENTATION_EVIDENCE](docs/archive/governance-pre-simplification/agile/PHASE_B_PART1_IMPLEMENTATION_EVIDENCE.md).

> 2026-08-15 Phase A11.5 Chain Master Menu and Store Materialization Design:
> Owner formally declared `PHASE_A11_OWNER_ACCEPTANCE = PASS`; any older A11
> `PENDING` governance is stale. Fresh repository authority is
> `origin/main@0de03c773ef04594e7d737c6bccdf6f607692eca`. A11.5 defines
> `LANZHOU_CHAIN_MASTER_MENU/v1` as an Organization-scoped immutable Master
> Menu derived from reviewed St-Denis profile/menu artifacts, not live
> Production St-Denis and not a live-linked Store. The design defines Master
> product identity, Master versioning, Store materialization, Store-local
> overrides and Phase B menu provisioning. No code, Flyway, Staging deploy,
> restart, Production action or Phase B implementation occurred in the A11.5
> design closure. That historical stop has now been superseded for Part 1 by
> the 2026-08-16 Owner implementation authorization above.
> Evidence:
> [CURRENT_CHAIN_MENU_READINESS_AUDIT](docs/archive/governance-pre-simplification/agile/CURRENT_CHAIN_MENU_READINESS_AUDIT.md),
> [PHASE_A11_5_CHAIN_MASTER_MENU_DESIGN](docs/archive/governance-pre-simplification/agile/PHASE_A11_5_CHAIN_MASTER_MENU_DESIGN.md),
> [CHAIN_MASTER_MENU_CONTRACT](docs/governance/contracts/CHAIN_MASTER_MENU_CONTRACT.md),
> [CHAIN_MASTER_MENU_VERSIONING_CONTRACT](docs/governance/contracts/CHAIN_MASTER_MENU_VERSIONING_CONTRACT.md),
> [MASTER_PRODUCT_IDENTITY_CONTRACT](docs/governance/contracts/MASTER_PRODUCT_IDENTITY_CONTRACT.md),
> [STORE_MENU_MATERIALIZATION_CONTRACT](docs/governance/contracts/STORE_MENU_MATERIALIZATION_CONTRACT.md),
> [STORE_MENU_LOCAL_OVERRIDE_CONTRACT](docs/governance/contracts/STORE_MENU_LOCAL_OVERRIDE_CONTRACT.md),
> [PHASE_B_MENU_PROVISIONING_CONTRACT](docs/governance/contracts/PHASE_B_MENU_PROVISIONING_CONTRACT.md),
> [MASTER_MENU_SCHEMA_OPTIONS](docs/archive/governance-pre-simplification/agile/MASTER_MENU_SCHEMA_OPTIONS.md), and
> [PHASE_B_CHAIN_MENU_ENTRY_READINESS](docs/archive/governance-pre-simplification/agile/PHASE_B_CHAIN_MENU_ENTRY_READINESS.md).

> 2026-08-15 Phase A11 Printing Rule Configuration implementation candidate:
> Owner answered the five A11 product decisions and approved implementation.
> Additive Flyway V17 introduces Store-scoped, versioned
> `printing_display_rule_sets` and `printing_display_rule_revisions`; published
> revisions are protected from content rewrites, and `print_jobs` now records the
> rule revision/fingerprint used for rendered output. The application resolves
> GRAB / FRONTDESK_RECEIPT / HOT_KITCHEN display aliases from A11 structured
> Store configuration with menu/order snapshot fallback; routing, eligibility,
> pricing, PrintJob state, printer assignments, device credentials and physical
> endpoints remain system/runtime-owned. Menu Management owns item-specific
> output aliases, Printing Settings owns Store-global dictionaries, constrained
> conditional display rules, preview, validation, publish, fingerprint and
> revision history. Post-A11 Store Profile versions must include a
> `PRINTING_DISPLAY_RULES` artifact; historical `ST_DENIS_CANONICAL_PROFILE/v1`
> remains immutable and valid. Production remains no-mutation; Staging
> deployment/Owner retest require the separate exact-SHA runtime step. Evidence:
> [PHASE_A11_PRINTING_RULE_CONFIGURATION_IMPLEMENTATION_EVIDENCE](docs/archive/governance-pre-simplification/agile/PHASE_A11_PRINTING_RULE_CONFIGURATION_IMPLEMENTATION_EVIDENCE.md).

> 2026-08-14 Phase A10 Final Modular Productization Acceptance: automated
> Phase A acceptance passed on fresh main/deployed Staging SHA
> `ad4572759e01b5546ec59af24aa36b09e5c2dd00`, Flyway V16. A10 validated
> module catalog/dependencies, Store-scoped module state, pricing/combo/menu
> revision behavior, module gates, hardware readiness, MOCK printing,
> Store/staff/auth isolation, legacy source-of-truth closure and Phase B
> readiness using a bounded Staging-only fixture. Production remained
> no-mutation. Owner final Staging acceptance remains pending. Evidence:
> [PHASE_A10_FINAL_MODULAR_PRODUCTIZATION_ACCEPTANCE_EVIDENCE](docs/archive/governance-pre-simplification/agile/PHASE_A10_FINAL_MODULAR_PRODUCTIZATION_ACCEPTANCE_EVIDENCE.md).

> 2026-08-14 Phase A9 Legacy Coupling Removal: A9 records the current
> `BUILD ONCE, CONFIGURE MANY` cleanup. Store modules remain canonical in
> `store_modules`; module definitions remain the catalog; dependencies remain
> the dependency graph; Pricing remains `store_pricing_policies`; Combo/Menu
> remain Store-scoped configuration; authorization remains membership + role +
> capability; hardware readiness remains the A8 contract. `stores.printing_mode`
> is the canonical runtime print mode and blank/unknown persisted values resolve
> fail-closed to `DISABLED`. `stores.printing_enabled` is a bounded
> compatibility mirror only. Legacy Platform Admin active Store creation and
> template-copy Store creation are disabled until Phase B provisioning. Owner
> onboarding/menu-clone HTTP facades require the `PLATFORM` environment
> capability. `users.store_id` is retained only as a bounded compatibility
> fallback when a user has no active Organization/Store membership. A9 adds no
> Flyway migration and does not mutate Production. Evidence:
> [PHASE_A9_LEGACY_COUPLING_REMOVAL_EVIDENCE](docs/archive/governance-pre-simplification/agile/PHASE_A9_LEGACY_COUPLING_REMOVAL_EVIDENCE.md)
> and
> [PHASE_A9_LEGACY_COMPATIBILITY_LEDGER](docs/archive/governance-pre-simplification/agile/PHASE_A9_LEGACY_COMPATIBILITY_LEDGER.md).

> 2026-08-14 Phase A8 Hardware Capability Contract: A8 adds the canonical
> hardware capability catalog at
> `backend/src/main/resources/hardware/hardware-capability-catalog.v1.json`.
> Store modules remain canonical in `store_modules`; runtime feature flags are
> environment capabilities; Store logical printers/assignments are logical
> hardware topology; printer endpoints and Pad credentials are physical runtime
> bindings and must not enter Store Profiles. Store Context now includes
> `hardware_readiness`, and module access distinguishes
> `MODULE_HARDWARE_CAPABILITY_MISSING`. A8 performs no Flyway migration,
> physical binding or Production mutation. Evidence:
> [PHASE_A8_HARDWARE_CAPABILITY_CONTRACT_EVIDENCE](docs/archive/governance-pre-simplification/agile/PHASE_A8_HARDWARE_CAPABILITY_CONTRACT_EVIDENCE.md).

> 2026-08-13 final productization planbook: the Owner closed the PR #126
> 30-answer gate and authorized Final Productization Planbook plus Phase A.
> The active authority is
> [FINAL_PRODUCTIZATION_PLANBOOK](docs/archive/governance-pre-simplification/agile/FINAL_PRODUCTIZATION_PLANBOOK.md).
> The product rule remains `BUILD ONCE, CONFIGURE MANY`.
> `PHASE_A0_DYNAMIC_ITEM_SIZE_CONFIGURATION` and A0.1 Store-level Pricing Rules
> are deployed to Staging and validated. The Owner accepted the A0.1 manual UX
> retest. Phase B Owner New Store Provisioning and Phase C real
> Chinatown/Sainte-Catherine creation are not authorized yet. Production remains
> no-mutation.

> 2026-08-13 Phase A0.1 product-rule refinement: Owner review accepted the
> existing `OPTION + MODIFIER_GROUP + PRICE_DELTA` Size engine but rejected
> free-form Size creation/editing as final product UX. The Owner approved
> `PHASE_A0_1_PRICING_POLICY_SCHEMA_CHANGE_APPROVAL`. The implementation adds
> additive Flyway V11 `store_pricing_policies` as the Store-level canonical
> Size/Combo pricing source, system-controlled `SMALL/REGULAR/LARGE`
> (`小碗/中碗/大碗`, `Small/Regular/Large`,
> `size_small/size_regular/size_large`), Pricing Rules impact preview, item
> Size Configuration and per-item Combo allowed policy. Size/Combo
> `menu_item_options.price_delta` is now a rollback compatibility mirror only,
> not the new application source of truth. See
> [PHASE_A0_1_STANDARD_SIZE_AND_STORE_PRICING_POLICY_SCHEMA_GATE](docs/archive/governance-pre-simplification/agile/PHASE_A0_1_STANDARD_SIZE_AND_STORE_PRICING_POLICY_SCHEMA_GATE.md)
> and
> [PHASE_A0_1_STANDARD_SIZE_PRICING_POLICY_IMPLEMENTATION_EVIDENCE](docs/archive/governance-pre-simplification/agile/PHASE_A0_1_STANDARD_SIZE_PRICING_POLICY_IMPLEMENTATION_EVIDENCE.md).
> The exact Staging deployment runs
> `ed3e4cdbf38c4d8812620baf64cd42ce3a229431` at Flyway V11 with automated
> validation PASS; see
> [PHASE_A0_1_STANDARD_SIZE_PRICING_POLICY_STAGING_EVIDENCE](docs/archive/governance-pre-simplification/agile/PHASE_A0_1_STANDARD_SIZE_PRICING_POLICY_STAGING_EVIDENCE.md).
> A0.1 Owner retest is `PASS`.

> 2026-08-13 Phase A0.2 Store Combo Configuration: Owner approved
> `PHASE_A0_2_STORE_COMBO_CONFIGURATION` to add Store-level Combo Contents
> configuration separate from A0.1 Combo pricing. The implementation adds
> additive Flyway V12 `store_combo_components` as the Store-level canonical
> Combo content source for system-controlled `COMBO_EGG` and `COMBO_SIDE`
> components. Item-level `menu_item_options` still controls `COMBO_ALLOWED`,
> item-scoped component identity, `parent_option_id`, ordinary options and
> order snapshots. `store_pricing_policies.combo_delta` remains the only
> Store-level Combo price source. Combo content mutations increment
> `stores.menu_revision` and update `stores.menu_updated_at` in the same
> database transaction, catalog/hash/cache include `combo_configuration`, and
> backend order submission rejects disabled or unsupported Store-configured
> combo components for new selections. Historical drafts/submitted orders,
> receipts, printing snapshots and reports are not repriced or reselected. See
> [PHASE_A0_2_STORE_COMBO_CONFIGURATION_IMPLEMENTATION_EVIDENCE](docs/archive/governance-pre-simplification/agile/PHASE_A0_2_STORE_COMBO_CONFIGURATION_IMPLEMENTATION_EVIDENCE.md).
> A0.2 is deployed to exact-SHA Staging
> `90ac0cb0496161b12c47cff00573b56b4abc961c` at Flyway V12 with automated
> validation PASS; see
> [PHASE_A0_2_STORE_COMBO_CONFIGURATION_STAGING_EVIDENCE](docs/archive/governance-pre-simplification/agile/PHASE_A0_2_STORE_COMBO_CONFIGURATION_STAGING_EVIDENCE.md).
> Production remained no-mutation. Owner manual Staging retest is accepted:
> `OWNER_A0_2_MANUAL_STAGING_RETEST = PASS`. Historical A0.2 closure:
> `PHASE_A0_2_STORE_COMBO_CONFIGURATION_DEPLOYED_TO_STAGING_WAITING_FOR_OWNER_RETEST`.
> Current Phase A authority continues through A1 Module Catalog, A2 Module
> Dependency Graph and A3 Store-level Module Configuration, then stops before
> A4.

> 2026-08-13 Phase A1 Module Catalog: canonical product modules are recorded in
> [PHASE_A1_MODULE_CATALOG](docs/archive/governance-pre-simplification/agile/PHASE_A1_MODULE_CATALOG.md)
> and the machine-readable catalog
> `backend/src/main/resources/module/module-catalog.v1.json`. A1 classifies
> current business capabilities, route/API/auth mappings and feature flags. KDS
> is optional/default-off/not activation-blocking. Reporting Core is required;
> Advanced Analytics is optional. A1 does not add Store module persistence,
> deploy Staging or touch Production.

> 2026-08-13 Phase A2 Module Dependency Graph: A1 is accepted and merged
> (`PHASE_A1_MODULE_CATALOG = PASS`, PR #137,
> `34169152c6d48ecf503b441fe7428416c399d0a9`). A2 is accepted and merged
> (`PHASE_A2_MODULE_DEPENDENCY_GRAPH = PASS`, PR #138,
> `1780c8934a502709844713d91c493b076e714983`). A2 adds
> `backend/src/main/resources/module/module-dependency-graph.v1.json` and the
> reusable `ModuleDependencyValidator`. The validator supports
> `REQUIRES`, `CONFLICTS_WITH`, `REQUIRES_ENVIRONMENT_CAPABILITY`, and
> `REQUIRES_HARDWARE_CAPABILITY`, returns stable machine-readable issue codes,
> treats `KDS = DISABLED` as valid, and fails closed for unknown modules,
> invalid dependency graph entries, disabled required modules, missing
> environment/hardware capability, and conflicts. A2 does not add Store module
> persistence, public API behavior, schema migration, Staging deployment or
> Production mutation.

> 2026-08-13 Phase A3 Store-level Module Configuration: A3 adds additive
> Flyway V13 `store_modules` as the canonical Store-scoped module state source
> and deterministically materializes existing Stores from the A1 catalog:
> normal core modules enabled, `KDS` disabled/default-off, and
> `ANALYTICS_ADVANCED` disabled/default-off. The Store Context response now
> includes `module_configuration`, and `GET /api/v1/stores/{storeId}/modules`
> plus `PUT /api/v1/admin/stores/{storeId}/modules` provide the bounded
> read/config contract. A3 separates environment capability, Store module
> state, Store runtime mode and user authorization. Existing runtime behavior
> still uses legacy environment flags and Store runtime fields until A6/A7; A3
> does not rewrite backend/frontend gating, create profiles, touch Production,
> or start Phase B/C.
> A3 runtime deployment of
> `1643ca071199c49b5d4404feac6ba367a3143a81` applied Flyway V13 but exposed a
> bounded Spring constructor injection bug in `StoreModuleServiceImpl`: the
> production constructor needed explicit `@Autowired` because the class also
> retains a package-private test constructor. The repair is application-only,
> keeps the V13 schema, adds constructor-injection regression coverage, and does
> not change Store module semantics or Production.
> The repair merged through PR #140 and exact-SHA Staging now runs
> `c1b5e7681f24a11fbf99293567b3da08076fa3b6` at Flyway V13. A3 automated
> acceptance passed: Store Context exposes `module_configuration`, 11 Store
> modules are present, 9 core modules are enabled, KDS is disabled/default-off,
> fail-closed mutation guards pass, Printing remains `MOCK/true` with four
> logical printers and three assignments, and core login/menu/tables/pricing/
> combo/reports/order/GRAB/FRONTDESK_RECEIPT smoke passed. Production remained
> no-mutation. Current stop:
> `PHASE_A3_STORE_LEVEL_MODULE_CONFIGURATION_COMPLETE_WAITING_FOR_PHASE_A4_OWNER_CONTINUATION`.

> 2026-08-13 Phase A4 Store Profile Contract: A4 adds additive Flyway V14
> `store_profiles`, `store_profile_versions`, and `store_profile_artifacts` as
> the database-backed versioned Store Profile contract. A Store Profile is a
> safe reusable configuration template, not a database clone, Production export,
> live Store binding, code branch, or Store-name conditional. Profile versions
> contain canonical JSON content and referenced artifacts with deterministic
> SHA-256 fingerprints; published/reviewed/ready versions are protected from
> business-content rewrites by database triggers. The validator integrates the
> A1/A2 module contract, requires explicit profile-local materialization
> references/new target IDs, rejects source Store DB IDs, and scans for
> credentials, PII, physical printer endpoints, device identities, DB/SSH
> secrets and runtime-only data. A4 adds only Owner read APIs for profile list
> and version read; it does not create Stores, provision staff, bind hardware,
> implement A6/A7 gating, start Phase B/C, create Chinatown/Sainte-Catherine,
> or touch Production.

> 2026-08-13 Phase A5 St-Denis Canonical Profile: A4 entered `main` through PR
> #142 at `be14923c96098d80b1b841e2ba0edbe3ca2563a5`; A5 entered `main`
> through PR #143 at `b83afa98d304223834793d03bfc367b4cf4238f1`. A5 adds
> additive Flyway V15 seed data for `ST_DENIS_CANONICAL_PROFILE/v1` and a
> dry-run materialization validator. The profile fingerprint is
> `af1a8f34cd156c1987b74ec1a9a22ddfd004859c617937b7d53f05e16e762602`; counts
> are categories/items/options `6/39/380`, parent option relationships `11`,
> tables `13`, stations `5`, logical printers/assignments `4/3`, combo
> components `5`, staff templates `4`, and device slots `7`. A5 uses
> profile-local refs and excludes Production DB IDs, auth material, physical
> printer endpoints and device pairing material. It does not create a Store or
> start Phase B/C/A6. First exact-SHA Staging deploy of PR #143 merge preserved
> Staging-only `MOCK/true` printing and applied Flyway V14, then V15 failed
> closed before a history row because its `content_json` dollar literals began
> with a newline and the A4 PostgreSQL check uses
> `left(btrim(content_json), 1)`. PR #145 repaired only the V15 seed literal
> layout and OPS-001 checksum evidence; exact-SHA Staging then applied Flyway
> V15 successfully. Backend startup next failed closed during Hibernate schema
> validation because the A4 Profile fingerprint columns are PostgreSQL
> `char(64)` while the entities still mapped them as default `varchar(255)`.
> PR #146 added explicit `char(64)` DDL metadata, but Staging proved Hibernate
> still expected JDBC `Types#VARCHAR`. The current bounded repair adds explicit
> JDBC `Types#CHAR` metadata and regression coverage only. PR #147 entered
> `main` at `3440fddad7571409c66189e44976658921e5de1f`; exact-SHA Staging
> deploy passed health, WebSocket readiness, Flyway V15 and Profile graph
> validation. A5 is complete and waits for Phase A6 Owner continuation.
> Production remains no-mutation.

> 2026-08-14 Phase A5.5 Menu Management Configurability Closure:
> Owner superseded the planned A5.5 UML baseline and deferred that work to
> `PHASE_A5_6_CURRENT_STAGING_ARCHITECTURE_UML_BASELINE`. The active A5.5 loop
> is `PHASE_A5_5_MENU_MANAGEMENT_CONFIGURABILITY_CLOSURE`. It adds Flyway V16
> `store_combo_groups`, extends `store_combo_components` with group/link/
> behavior/archive metadata, and exposes Owner Menu Management controls for
> dynamic Store-scoped Combo Groups/Components, Categories, Stations, existing
> Menu Items and Pricing Rules. Combo price remains
> `store_pricing_policies.combo_delta`; item Combo allowed remains the
> item-scoped `menu_item_options` `COMBO` row; historical order, receipt,
> print-snapshot and report rows remain snapshot-backed and are not repriced or
> reselected. Combo/category/station mutations lock the Store and increment
> `stores.menu_revision` / `stores.menu_updated_at` in the same transaction so
> Pad/Web IndexedDB refreshes switch complete menu snapshots atomically. See
> [PHASE_A5_5_MENU_MANAGEMENT_CONFIGURABILITY_EVIDENCE](docs/archive/governance-pre-simplification/agile/PHASE_A5_5_MENU_MANAGEMENT_CONFIGURABILITY_EVIDENCE.md).
> Production remains no-mutation. A5.5 must stop after exact-SHA Staging
> automated acceptance and wait for Owner manual retest; it does not start
> A5.6, A6, Phase B/C, Chinatown, Sainte-Catherine or Production deployment.
>
> 2026-08-14 A5.5 Owner manual acceptance repair: Owner manual Staging
> acceptance failed after the first A5.5 deployment. The bounded repair fixes
> `MENU_CACHE_HASH_MISMATCH` by aligning frontend IndexedDB content hashing
> with backend A5.5 `combo_configuration` metadata, keeps dynamic Combo group
> rendering generic, resolves disabled/removed current combo selections to the
> Store-configured default for new selections while preserving frozen draft
> snapshots, and labels Combo `display_order` as `Display Order / 排序` with
> Up/Down controls. Historical automated PASS evidence is retained; the repair
> must stop at
> `PHASE_A5_5_OWNER_ACCEPTANCE_REPAIR_DEPLOYED_TO_STAGING_WAITING_FOR_OWNER_RETEST`.
>
> 2026-08-14 A5.5 final Combo sort-control UI repair: Owner manual retest found
> a final UI-only blocker where Combo Configuration `Display Order / 排序`,
> Up/Down, mapping type, linked menu item, enabled, and delete controls could
> overlap in group/component rows. The bounded repair changes only frontend
> responsive layout: group and component rows use explicit CSS Grid columns,
> Up/Down controls have their own minimum-width Reorder container, and mapping/
> linked item controls have separate grid areas that wrap below wide widths.
> Combo persistence, defaults, enabled/disabled semantics, menu revision,
> ordering, backend validation, Flyway/schema, Store Profile, A6, Phase B/C,
> and Production remain out of scope. Stop state:
> `PHASE_A5_5_FINAL_UI_REPAIR_DEPLOYED_TO_STAGING_WAITING_FOR_OWNER_RETEST`.

> 2026-08-14 Phase A5.5/A5.6 closure and A6 authorization: Owner manual
> acceptance of A5.5 is PASS. The Current Staging Architecture UML package is
> now the formal anti-drift baseline at fresh main/deployed Staging
> `923346f15757ca85fdafb509a803e87f04ae55bd`, Flyway V16:
> [Current Staging Architecture UML Baseline](docs/archive/architecture/phase-a-staging-2026-08-14/README.md).
> A6 backend module gating introduces
> `StoreModuleAccessEvaluator` as the application guard after authentication,
> Store/Organization access and role permission checks. `store_modules` is the
> canonical Store module source; environment feature flags and printing mode
> remain environment/runtime capability inputs; A8 owns hardware capability.
> See
> [PHASE_A6_BACKEND_MODULE_GATING_EVIDENCE](docs/archive/governance-pre-simplification/agile/PHASE_A6_BACKEND_MODULE_GATING_EVIDENCE.md).
> Production remains no-mutation.

> 2026-08-14 Phase A7 Frontend Module Gating: A7 rewires Store-scoped
> frontend route/page/navigation visibility to the authenticated Store Context
> `module_configuration`. Store pages now fail closed through a Store-module
> unavailable screen for `MODULE_DISABLED`,
> `MODULE_CONFIGURATION_INVALID`, and
> `MODULE_ENVIRONMENT_CAPABILITY_MISSING`, while legacy frontend
> `featureConfig` remains only a bounded environment/platform compatibility
> gate for non-Store runtime surfaces such as Platform Admin and Developer
> Tools. KDS disabled now renders a Store-level disabled UX; Reports use
> `REPORTING_CORE` and are not hidden by `ANALYTICS_ADVANCED=false`; Printing
> Settings remain Store-module gated while preserving runtime print-mode
> messaging. See
> [PHASE_A7_FRONTEND_MODULE_GATING_EVIDENCE](docs/archive/governance-pre-simplification/agile/PHASE_A7_FRONTEND_MODULE_GATING_EVIDENCE.md).
> Initial A7 exact-SHA Staging deploy surfaced a backend runtime DI defect:
> `StoreModuleAccessEvaluator` had multiple constructors and no explicit
> Spring injection constructor, so cloud startup attempted default
> instantiation. The bounded repair marks the runtime constructor with
> `@Autowired` and adds a Spring container instantiation regression test; it
> does not change Store module semantics, API shape, schema, or Production.
> See
> [PHASE_A7_BACKEND_DI_RUNTIME_REPAIR_EVIDENCE](docs/archive/governance-pre-simplification/agile/PHASE_A7_BACKEND_DI_RUNTIME_REPAIR_EVIDENCE.md).
> Production remains no-mutation and A8 hardware capability remains pending.

> 2026-08-12 final productization roadmap audit: planning-only audit completed
> for the route from one working Store to reliable N-Store productization. The
> product rule is `BUILD ONCE, CONFIGURE MANY`; future Stores must not be
> created by code/database copies, per-Store branches, or shared-code
> Store-name/Store-ID conditionals. The accepted roadmap order is Phase A
> modular productization, Phase B Owner Store provisioning, then Phase C real
> multi-Store proof with Chinatown and Sainte-Catherine. Current Production and
> Staging both retain exact application artifact
> `3ec4d88a47f68e05b92d9246bfd63af2d1f297f9`; read-only health checks passed
> and no runtime was changed. See
> [FINAL_PRODUCTIZATION_THREE_PHASE_ROADMAP_AUDIT](docs/archive/governance-pre-simplification/agile/FINAL_PRODUCTIZATION_THREE_PHASE_ROADMAP_AUDIT.md).
> Current stop:
> `FINAL_PRODUCTIZATION_AUDIT_COMPLETE_WAITING_FOR_OWNER_30_ANSWERS`.

> 2026-08-12 Production three-reliability promotion result: exact
> Staging-tested SHA `3ec4d88a47f68e05b92d9246bfd63af2d1f297f9` is deployed to
> Production as `RC-THREE-RELIABILITY-20260812-3EC4D88`. Production stayed on
> Flyway V10, preserved its own `PAD_DIRECT` printing topology/configuration,
> and passed health/WebSocket/second-start/bounded observation. The Pad sleep,
> menu revision and printing latency repairs are deployed but still require
> Owner field retest; they are not `OWNER_FIELD_VERIFIED`.

> 2026-08-12 Production promotion tooling note: exact-artifact promotion now
> separates previous running application identity from retained Production
> control checkout identity, and Production backup rehearsal accepts a
> manifest-bound backup Flyway target. This supports three-reliability repair
> promotion from a V10 Production baseline without changing API contracts,
> business behavior, schema, migrations or runtime configuration by itself.

> 2026-08-11 Owner field-test three-reliability repair batch: repository repair
> entered `main` through PR #122 and exact Staging deployed
> `3ec4d88a47f68e05b92d9246bfd63af2d1f297f9` for Owner retest. Android
> PAD_DIRECT now requests
> a short pre-output `CLAIMED` lease so a background/screen-off Pad cannot hold
> a not-yet-started job for minutes; `PRINTING` still uses the conservative
> physical-output lease and is not blindly reclaimed. Pad menu remains
> offline-first through the existing IndexedDB complete-snapshot/head model;
> foreground, focus, online and bounded periodic checks now trigger revision
> refresh, and a failed refresh keeps the last complete snapshot. Ordering UI
> now makes `draftSubmissionLocked` visible and disables item/customization
> actions instead of silently returning. Automatic printing still uses the
> durable outbox, but dispatch is scheduled by Store+printer key with
> same-printer FIFO and bounded executor concurrency for unrelated printers. No
> endpoint, DTO, schema, migration, Production runtime, Production printer, Pad
> pairing or physical binding is changed. Staging health and automated MOCK
> smoke passed; real physical Pad sleep behavior remains Owner retest scope.

> 2026-08-11 Production exact-RC result: existing St-Denis Production now runs
> the immutable backend/frontend artifacts accepted on Staging for application
> SHA `2661eb76c36dd9aa58db94ceacd278242ef4c9ab`. Flyway advanced only through
> reviewed V8/V9/V10; second-start/no-pending, frontend/API/WebSocket, auth
> boundary, Store-scoped configuration preservation, `PAD_DIRECT` printing
> topology, continuity and bounded observation passed. The fixed PostgreSQL
> state root/container and previous application images were retained. Backup
> integrity, isolated restore and old-app-on-V10 compatibility passed; rollback
> is application-only, while database restore remains separately Owner-gated.
> Current unique stop:
> `PRODUCTION_EXACT_RC_PROMOTED_POST_DEPLOY_OBSERVATION_PASS`.

> Historical 2026-08-11 Production promotion tooling boundary: existing Production
> releases must not use the generic build-oriented `deployment/cloud/deploy.sh`.
> The exact-artifact promotion helper and Production-only Compose override bind
> project `cloud` to the retained fixed state root, require immutable local
> image IDs already accepted in Staging, prohibit build/pull/database recreation,
> enforce a 1 GiB available-memory gate, and start backend before frontend.
> Runtime use remains conditional on RC, migration, rollback compatibility,
> backup/isolated-restore, preflight, and Owner gates.
> The paired promotion backup helper creates a private atomic custom-format
> dump from the identified `cloud` database container, validates it with
> `pg_restore --list`, and rehearses it only in a network-isolated disposable
> PostgreSQL tmpfs with transactional, exit-on-error restore semantics. It
> contains no Production restore authority.
>
> The bounded V10 → V26 extension is documented in
> [README_PRODUCTION_V26_RELEASE](deployment/cloud/README_PRODUCTION_V26_RELEASE.md).
> It keeps the V10 RC tooling intact and adds a separate V26 checksum manifest,
> an internal-network Production-clone rehearsal, sanitized read/write smoke,
> backup-plus-old-artifact recovery proof and a V26-only exact-image promotion
> helper. Typed RC gates and strict parsed evidence bind full V10 business and
> printing fingerprints, exact run-owned cleanup and pre-public-edge automatic
> recovery. Recovery restores into and validates a separate V10 database before
> a bounded name switch; the failed V26 database is retained until the V10 app
> and legacy smoke pass, and an injected restore failure proves the primary is
> unchanged and retryable. The helper parses Production configuration through
> the Compose dotenv/resolved-model contract rather than shell-sourcing `.env`,
> cross-checks DB identity with the canonical running container, and rejects any
> unknown or duplicate `cloud` project resource before the switch.
> Database recovery additionally requires Nginx to be absent or the same exact
> stopped V10 rollback container; target-image or running Nginx state closes the
> recovery boundary and is rejected.
> Promotion remains no-build/no-pull, preserves the fixed Production PostgreSQL
> container/state root, applies only Flyway V11–V26 through normal backend
> startup, proves a same-image no-pending restart, and performs authenticated
> read-only smoke through a run-owned loopback target frontend. Automatic
> database-restore authority is then permanently closed before reopening the
> public edge, so edge-only failures keep V26 and use the bounded finalize-edge
> path instead of overwriting possible public writes. The rehearsal
> permits MOCK writes only inside its disposable internal-network clone; its
> write guard rejects Production/Staging DB identities before token or DB access.
> All required evidence markers bind one random run ID, parser execution uses an
> isolated Python environment, untracked tooling drift is rejected, and Docker
> query/timeout errors cannot be treated as successful temporary-resource cleanup.
> Historical stop (superseded):
> `RC_PREPARED_WAITING_FOR_MANDATORY_PROMOTION_GATES`.

> 2026-08-11 Owner field-test printing repair: bounded repository
> repair fixes GRAB/Frontdesk display defects and PAD_DIRECT lifecycle
> reliability without changing API endpoints, schema, Production, or queue
> architecture. `remove_bok_choy` now renders `走上海青`; chicken cold noodle
> hides `细`/`细面` and appends `韭` for `韭叶`; Frontdesk receipt expands
> item quantity into separate receipt sections; GRAB fried quantities use
> `×`. Android PAD_DIRECT defers lifecycle stop while a print job is in
> flight, preserving the completion/failure callback path instead of
> invalidating the worker generation. Issue 6 is documented as audit-only:
> automatic dispatch remains a durable outbox polled every 1000ms by default
> and processed sequentially per scheduler batch. PR #117 merged at
> `2661eb76c36dd9aa58db94ceacd278242ef4c9ab`; exact Staging deployed that SHA
> and passed automated MOCK submit/update/reprint smoke. Its historical retest
> wait was
> `HISTORICAL_OWNER_FIELD_TEST_PRINTING_FIXES_DEPLOYED_WAITING_FOR_OWNER_RETEST`, now superseded.

> 2026-08-11 Staging MOCK field-test package: Owner field testing is active and
> `STAGING_MOCK_PRINTING_FIELD_TEST_ENABLEMENT` is complete and superseded by
> the current field-test repair runtime on exact Staging
> `2661eb76c36dd9aa58db94ceacd278242ef4c9ab` / Flyway V10.
> The shared printing service gains environment-configured allowed modes and
> endpoint-write policy. Defaults preserve existing behavior; isolated Staging
> resolves to `DISABLED,MOCK` only with endpoint configuration disabled. The
> existing MOCK path renders and persists Print Jobs before marking them
> printed without transport. Submit, GRAB, FRONTDESK_RECEIPT, HOT_KITCHEN,
> update, reprint, browser visibility and health passed. Production and
> physical hardware remain unchanged. Historical stop, now superseded:
> `HISTORICAL_OWNER_FIELD_TEST_PRINTING_FIXES_DEPLOYED_WAITING_FOR_OWNER_RETEST`.

> Historical 2026-08-10 TWIN-001 operational Twin foundation: exact Staging
> `53209823fa320cc56c31d04ee5c7719a83a78acc` on Flyway V10 passed complete
> manifest-v2 parity, independent Staff credential verification,
> safe automated POS beverage workflow smoke, realtime/health checks and
> Production continuity with `BLOCKING_BEHAVIOR_DIFFERENCE=0`. Production
> remained read-only at `4667f3c35f85c9f8538f82789d9df1531d4fbc9e` / V7.
> The reconstruction foundation stop was
> `TWIN-001_ST_DENIS_OPERATIONAL_TWIN_READY_WAITING_FOR_OWNER_FIELD_TEST`;
> the Owner has since opened that loop. Historical stop, now superseded, is
> `HISTORICAL_OWNER_FIELD_TEST_PRINTING_FIXES_DEPLOYED_WAITING_FOR_OWNER_RETEST`. See
> [operational Twin evidence](docs/archive/governance-pre-simplification/runtime/TWIN-001_ST_DENIS_OPERATIONAL_TWIN_EVIDENCE.md).

> Historical 2026-08-10 TWIN-001 reconstruction tooling: Owner approval was active and a
> bounded manifest-v2 projector plus secret-FD staff reconciler is repository
> verified. Fresh read-only Staging planning accepts the exact retained
> `4/3/13/38` baseline and plans an in-place, zero-delete projection to
> `6/5/39/380`, 13 tables, 6 KDS configs, 4 endpoint-free logical printers, 3
> assignments and 7 token-free device topology rows. Printing remains
> disabled; Production is never contacted. See the
> [runbook](deployment/cloud/README_TWIN001_STAGING_RECONSTRUCTION.md) and
> [tooling evidence](docs/archive/governance-pre-simplification/runtime/TWIN-001_STAGING_RECONSTRUCTION_TOOLING_EVIDENCE.md).

> Historical 2026-08-10 TWIN-001 manifest v2 completion: the corrected Owner-approved
> Production/Staging read-only loop produced a deterministic, secret-free,
> V7-to-V10 configuration input with the complete 380-option graph. No
> Staging reconstruction, migration, credential action or Production mutation
> occurred at that checkpoint. Historical stop:
> `TWIN-001_MANIFEST_V2_RECONSTRUCTION_READY_WAITING_FOR_STAGING_RECONSTRUCTION_APPROVAL`.
> See [completion evidence](docs/archive/governance-pre-simplification/runtime/TWIN-001_MANIFEST_V2_COMPLETION_EVIDENCE.md).

> 2026-08-10 TWIN-001 reconstruction NO-GO: the Owner granted
> `TWIN-001_STAGING_RECONSTRUCTION_APPROVAL`, but pre-write source validation
> stopped before runtime entry. The retained manifest omits deterministic
> row-level writer values and documents table/column names that conflict with
> the checksum-identical V7 repository schema. No Staging or Production action
> occurred. Local PostgreSQL 16.14 evidence proves the intended append-only
> `V7 -> V8 -> V9 -> V10` path, preserves a representative St-Denis safe
> configuration fingerprint/counts, passes current-candidate JPA/health, and
> requires no migration on second startup. The observed V7/V10 delta is
> `CURRENT_PRODUCTION_VERSION_DIFFERENCE`, not a downgrade target. Aggregate
> `SCHEMA = BLOCKING_BEHAVIOR_DIFFERENCE` and `TWIN-001 = NO_GO` remain until a
> complete reconstructed Twin operates on V10. The historical NO-GO stop was
> `TWIN-001_RECONSTRUCTION_NO_GO_WAITING_FOR_MANIFEST_COMPLETION_READ_APPROVAL`.
> See
> [immutable evidence](docs/archive/governance-pre-simplification/runtime/TWIN-001_STAGING_RECONSTRUCTION_SCHEMA_NO_GO_EVIDENCE.md).

> Historical 2026-08-10 TWIN-001 inventory checkpoint: Owner-approved bounded
> Production configuration read completed without writes. Fresh
> `origin/main=34ef8c577dd5e8464ef885bf235b0bece0018503`; Production retained
> `4667f3c35f85c9f8538f82789d9df1531d4fbc9e`/Flyway V7 and isolated Staging
> `1a3f2e761aded38a246460ffa6bc1c6a28a7ca5c`/Flyway V10. Exact Production
> identity is Store `1 / 4483_R_SAINT_DENIS / 4483 R. Saint-Denis` in
> Organization `1 / LANZHOU_NOODLES / Lanzhou Noodles`.
> The [sanitized parity manifest](docs/archive/governance-pre-simplification/runtime/ST_DENIS_TWIN_PARITY_MANIFEST.md)
> and [inventory evidence](docs/archive/governance-pre-simplification/runtime/TWIN-001_PRODUCTION_INVENTORY_EVIDENCE.md)
> contain explicit-column safe configuration only. No Staging reconstruction,
> Twin Sync, deployment, migration, restart, business-data read, or mutation
> occurred. Checkpoint stop:
> `TWIN-001_PRODUCTION_INVENTORY_COMPLETE_WAITING_FOR_STAGING_RECONSTRUCTION_APPROVAL`.

> Owner route update (2026-08-10): Staging is now planned as a long-lived
> Production-like St-Denis Operational Twin and mandatory pre-Production
> validation environment. TWIN-001 inventory is complete; the existing
> synthetic St-Denis runtime is a `CURRENT_SYNTHETIC_BASELINE`, not a parity
> Twin. Its next gate was `TWIN-001_STAGING_RECONSTRUCTION_APPROVAL`, later
> granted before the current pre-write NO-GO.

> 2026-08-10 Phase-A Ground Truth: synthetic topology/source remains complete.
> Exact Staging `1a3f2e...` deployed the generic `$http_host` repair, retained
> Flyway V10 and passed formal preflight, readiness, private credential
> rotation, API acceptance and real-Chrome browser-equivalent acceptance
> without a 401/403. The former manual Phase-A item is preserved as historical
> evidence and deferred behind TWIN-001; Chinatown/Production remains gated.

> Historical release policy note (2026-08-10): the then-current Agile Loop
> required immutable RC freeze, build-once/same-artifact promotion, recurring
> read-only drift detection with explicit Twin sync, the
> `APPLICATION_ROLLBACK_COMPATIBILITY_GATE`, and backup-integrity plus isolated
> restore-rehearsal readiness. Current release authority is
> `docs/governance/AUTHORITY.md`; this historical note authorizes no action.

## Historical verified STG-008 continuation

Staging is exact `1a3f2e...` at Flyway V10. STG-005A and STG-005B have
completed PLAN/EXECUTE/REPLAY as `VALIDATED/CREATED/REPLAYED`; the synthetic
source menu is `4/3/13/38`, replay is `2 -> 2`, no one-shot or blocked marker is
active, and the lock is empty. This is `DEPLOYED_TO_STAGING` evidence only;
`IN_MAIN` and `STAGING_ACCEPTED` remain separate. PR #97 is `IN_MAIN` and its
Phase-A-only jq fallback was deployed and its API-only checks passed on this
exact Staging runtime. Manual Chrome acceptance superseded that conclusion with
the initial CORS 403. PR #99's proxy/rotation repair is `IN_MAIN` and deployed;
the rotated credential, API flow and real-Chrome browser-equivalent flow
passed. This is a `CURRENT_SYNTHETIC_BASELINE`, not a Production-parity Twin;
the Owner has deferred Phase-A manual closure and Phase B behind TWIN-001.

## Current Governance Routing

Repository governance was consolidated on 2026-08-21. The default authority
bundle is now intentionally limited to:

- [`AGENTS.md`](AGENTS.md) for permanent Agent operating rules;
- [`docs/governance/AUTHORITY.md`](docs/governance/AUTHORITY.md) for authority
  precedence, routing and the bounded Agile Loop;
- [`docs/governance/CURRENT_STATE.yml`](docs/governance/CURRENT_STATE.yml) for
  the single current Phase, Package, Gate, next action and authorization state.

Phase definitions are owned by
[`docs/governance/ROADMAP.md`](docs/governance/ROADMAP.md), and active work is
owned by [`docs/governance/BACKLOG.md`](docs/governance/BACKLOG.md). This file
remains the supporting current technical system reference; it is not Phase,
Package, Gate or runtime-deployment authority.

Historical Planbooks, Handoffs, workflow/status documents and evidence were
moved under [`docs/archive`](docs/archive/README.md). They retain historical and
forensic value but authorize no current action. Current technical contracts are
under [`docs/governance/contracts`](docs/governance/contracts/README.md), while
future candidate plans are explicitly non-authoritative under
[`docs/governance/drafts`](docs/governance/drafts/README.md).

## Historical Governance Evidence

The pre-simplification Planbooks, Handoffs, backlogs, workflow documents and
runtime evidence are preserved under
[docs/archive](docs/archive/README.md). They are historical and forensic
context only; wording such as “current”, “living”, “canonical” or “required”
inside those snapshots is scoped to its original date and is superseded for
governance purposes.

Current workflow and release policy are owned by
[docs/governance/AUTHORITY.md](docs/governance/AUTHORITY.md); current execution
state is owned by
[docs/governance/CURRENT_STATE.yml](docs/governance/CURRENT_STATE.yml); current
active work is owned by
[docs/governance/BACKLOG.md](docs/governance/BACKLOG.md). Archived evidence may
prove a specific past deployment or acceptance result, but never authorizes a
new action.

## STG-001 to STG-004 Isolated Staging Verification

STG-001 documents a repeatable Staging design without changing runtime
configuration or application behavior. The current production-shaped Compose
package cannot safely be reused as a second checkout with defaults because the
Compose project defaults to the directory name, image tags default to shared
host-wide `:local` tags, ports default to 80/443, and persistent paths are
relative to the checkout.

The proposed Staging architecture therefore requires:

- a detached worktree for the exact approved commit SHA outside the production
  checkout;
- explicit Compose project `restaurant-pos-staging`;
- SHA-specific Staging backend/frontend image tags;
- loopback-only initial access on non-production ports;
- a dedicated Staging PostgreSQL 16 container, database credentials, and
  persistent state root that cannot resolve to production data;
- an independent JWT secret and cloud safety settings with unsafe seeding,
  auth fallback, and developer tooling disabled;
- Store printing `DISABLED` by default, with bounded `MOCK` tests only and no
  real printer or production Pad identity;
- empty-database and synthetic-data Flyway/startup verification, including a
  second startup and exact migration history;
- shared-host resource limits, log rotation, disk thresholds, and no load
  testing.

The implementation files, migration procedure, synthetic AL-002 checks,
acceptance criteria, release gates, rollback constraints, NO-GO conditions,
and Owner decisions are maintained in
`docs/archive/governance-pre-simplification/agile/STG-001_STAGING_ENVIRONMENT_PLAN.md`.

PR #31 merged the standalone STG-002 deployment package into `main`. STG-003
then completed a real local Docker Desktop rehearsal at exact commit
`b17ffa9a397bef62d474a58b649f1e55467a974f`:

- Compose project `restaurant-pos-staging` contained exactly `db`, `backend`,
  and `nginx`;
- only `127.0.0.1:18080` was published;
- backend/frontend images used `staging-<full-sha>` tags;
- PostgreSQL 16.14 used an isolated temporary bind mount and applied Flyway
  V1-V8;
- a second startup reported schema version 8 and no migration necessary;
- cloud-profile JPA schema validation and backend startup passed;
- frontend root, backend health through `/api`, and SockJS `/ws/info` returned
  HTTP 200;
- printing remained `DISABLED`, business table counts remained zero, and no
  real account, printer, Pad, order, or customer data was created;
- cleanup removed only local Staging containers/network and preserved the
  PostgreSQL state directory.

The evidence is maintained in
`docs/archive/governance-pre-simplification/runtime/STG-003_LOCAL_REHEARSAL_EVIDENCE.md`.
PR #35 repeated the concise regression against final runtime Head
`74dd6a628002f96e4f2b4fbe3cf479fb23ed8e01`, recorded
`FINAL_HEAD_REHEARSAL_PASS`, and merged STG-003 into `main`.

STG-004 prepared a read-only same-host server preflight and explicit
Owner-controlled start gate in PR #33. The Owner subsequently approved one
exact-SHA Staging start for
`3c1b117e137cc90b984bb392cb3f9e4b7a7f149f`, but its PLAN gate stopped at
`STG-004_PLAN_NO_GO_WAITING_FOR_OWNER`: the approved deploy wrapper issued a
combined `docker compose build backend nginx` and did not guarantee the
required sequential backend/frontend build. The Owner selected a minimal
follow-up that performs `build backend` and then `build nginx`; backend failure
prevents the nginx build and project start. Existing exact-SHA,
preflight-evidence, environment-digest, project/root, and `--execute-start`
gates remain unchanged. The fix is
`STG-004_SERIAL_BUILD_FIX_WAITING_FOR_OWNER_REVIEW`; it is not a new deployment
approval. No new server deployment, Docker build/start/stop, Flyway execution,
or Staging environment creation occurred. Production remains outside the
Staging scope. STG-005, STG-006, and AL-003 remain unauthorized and unstarted.

PR #36 merged that serial-build correction as
`35033645b5414f0804cc0aba92a8b8bb832bb074`. Its next Owner-approved isolated
server run passed formal PREFLIGHT but stopped before backend image creation
because the wrapper's `HOME=/nonexistent` and
`DOCKER_CONFIG=/nonexistent` isolation did not provide writable BuildKit/buildx
CLI state. The bounded follow-up uses an owner-only `mktemp` root containing
mode-`0700` `home` and `docker-config` directories, verifies the Compose plugin
under context `default`, rejects symlink replacement, and cleans temporary
state on success, error, interrupt, or termination. It does not read
`~/.docker`, change Compose topology or image names, or weaken the existing
approval, evidence, environment, project, path, printing, or sequential-build
gates. PR #37 merged this correction. Exact Owner-approved SHA
`4397f995bdc56f35b4d65a6ee9b99ab966dc4e9c` passed PLAN, a fresh formal
PREFLIGHT, serial backend/nginx builds, isolated startup, and stop/start
recovery on the server. Project `restaurant-pos-staging` remains running with
only `127.0.0.1:18080`, printing `DISABLED`, PostgreSQL 16.14/Flyway schema
version 8, and healthy frontend, backend, and SockJS entry checks. Production
project `cloud` container identity, start time, and restart counts remained
unchanged. Full evidence is in
[STG-004 Same-Host Server Staging Evidence](docs/archive/governance-pre-simplification/runtime/STG-004_SERVER_STAGING_EVIDENCE.md).
At the close of STG-004, its status was
`STG-004_SERVER_STAGING_RUNNING_WAITING_FOR_OWNER_VALIDATION`; STG-005,
STG-006, and AL-003 were then unauthorized and unstarted.

After PR #38 merged the STG-004 evidence, the Owner authorized STG-005 planning
only. The plan is maintained in
[STG-005 Synthetic Business Acceptance Plan](docs/archive/governance-pre-simplification/runtime/STG-005_SYNTHETIC_ACCEPTANCE_PLAN.md).
Repository inspection found no currently verified formal path for bootstrapping
the first synthetic Owner, Organization, and source Store into the empty
Staging runtime: AL-002 requires those prerequisites, while Staging disables
default/demo/bootstrap users, developer switching, and Platform Admin entry.
The current backend and frontend also disable KDS, so positive Kitchen and
Assembling acceptance is separately Owner-gated. No SSH, API/database write,
Docker operation, account, Store, menu, table, order, restart, or Production
change was performed during planning. Current status is
`STG-005_PLAN_COMPLETE_WAITING_FOR_OWNER_REVIEW`; STG-005 execution, STG-006,
and AL-003 remain unauthorized.

The Owner subsequently authorized the bounded
`STG-005A_STAGING_SYNTHETIC_BOOTSTRAP` implementation and accepted the current
feature-disabled KDS/Assembling boundary for STG-005. Positive
Kitchen/Assembling workflow remains `EVIDENCE_PENDING`.

STG-005A introduces a one-shot, non-web Spring command that is present only
under the exact `cloud,staging-synthetic-bootstrap` profiles and requires an
explicit command-enable property. It defaults to validation and cannot write
unless both `--execute` and `--password-stdin` are present. Guards require
Compose project `restaurant-pos-staging`, root
`/srv/restaurant-pos/staging`, matching full runtime SHAs, a full reviewed tool
SHA, the isolated Staging database name/user, and printing `DISABLED`.

The transactional service reuses the formal BCrypt staff provisioning flow and
creates only an active synthetic Organization, disabled-printing source Store,
Owner user/credential, active Organization membership, and source-Store
membership. It creates no menu, table, order, printer, Pad, customer, or
Production data. Exact run replay returns the same IDs; changed content or
password conflicts; any transaction failure leaves no partial topology.

Flyway
`V9__add_staging_synthetic_bootstrap_requests.sql` is append-only and contains
no seed data. It stores only a run ID, request fingerprint, safe status/result
metadata, runtime/tool SHAs, and resulting synthetic IDs. It never stores a
password, password hash, token, printer endpoint, or full request payload. V9
in the repository is schema intent only: this loop does not apply it to the
server, and the current retained Staging runtime evidence remains Flyway V8.
Runtime migration and bootstrap execution each require later, separate Owner
approval. PR #40 subsequently merged the STG-005A implementation into `main`,
thereby reserving V9 for this bootstrap request table; the merge does not prove
the migration or command ran against server Staging.

## AL-003 Store 1 Live Menu Clone Foundation

PR #41 merged the AL-003 PR-A documentation contract. PR-B is based on
`origin/main` `11be5c94f9b73e3beb8ec1f84b4a5a3c586c9d34`. The only source for a future
approved clone is the current live menu of St-Denis, Store ID `1`.
`RuntimeDataSeeder`, `menuImportSeed.ts`, and other repository seed content are
historical reference and cannot supply or repair clone rows.

The fixed target profile is `CHINATOWN_MENU_2026_02_02`. Product mapping,
prices, categories, ordering, size, Combo, noodle-type, add/remove, language,
and new-SKU rules are maintained only in
[AL-003A final menu comparison](docs/archive/governance-pre-simplification/agile/AL-003A_FINAL_MENU_COMPARISON.md).
The transaction/API/idempotency/source-invariance design and reviewable PR
sequence are maintained in
[AL-003 technical plan](docs/archive/governance-pre-simplification/agile/AL-003_STORE_MENU_CLONE_TECHNICAL_PLAN.md).

AL-003 PR-B2 adds the shared Store-row locking boundary used by menu revisions:
formal Station writes now advance `menu_revision`, Store-template Station and
Category writes advance only the new target Store once, and multi-Store menu
revision locks are acquired in ascending Store ID order. The reusable profile
architecture follows the current
[supporting technical contracts](docs/governance/contracts/README.md): shared
provisioning code remains restaurant-neutral, while Store-specific rules remain
in reviewed versioned Store Profiles. Future generic profile, printing,
staff/table, device and activation modules are not implemented by this
prerequisite.

The current [bounded repair policy](docs/governance/AUTHORITY.md) requires
dependent packages to stop on a prerequisite mismatch and resume only through
the smallest in-scope repair; shared services remain Store-neutral, with
reviewed versioned profiles carrying Store-specific behavior.

The first application of that gate is the AL-003 PR-B3 prerequisite: independent
review found that the merged PR-B coordinator and fingerprint still imported
Chinatown constants. PR-B3 replaces that coupling with a generic profile
descriptor/registry and binds the idempotency fingerprint to the reviewed
profile fingerprint. It changes no migration, public response, replay state, or
menu graph behavior. PR #45 merged that repair.

The subsequent PR-C compatibility audit found one narrower prerequisite:
registry normalization accepted case/whitespace profile-code aliases while V10
and fingerprinting retained the raw request value. PR-B4 therefore makes
profile codes exact, case-sensitive version identifiers and rejects aliases
before reservation writes. PR #46 merged that repair.

AL-003 PR-C adds the generic clone base transaction. It locks source and target
Stores in ascending ID order, validates an exact registered profile, captures a
Store-scoped source snapshot, creates fresh Category/Station/Item rows in an
inactive target with printing disabled, runs deterministic staged graph
composers, rechecks the source revision, and advances the target menu revision
exactly once. Completion evidence is bound to the reserved Organization,
source Store, target Store, and exact profile code. The shared implementation
contains no Chinatown or Store-ID branch.

PR #47 merged PR-C into `main` at
`ba169ed8b689ddef8dffe94deee82fea191cdcfb`. PR #52 then merged PR-D's generic
reviewed source-option clone into `main` through merge commit `13f26f1`.
Current main therefore includes idempotency, revision/lock consistency, exact
profile identity, Category/Station/Item creation, and active source-option copy
with fresh target IDs and target-local parent mapping. PR #56 later added the
public Owner Controller; this paragraph describes the earlier PR-D boundary.

PR #54 placed the first complete versioned Chinatown Profile in `main` at
`82b8059f6af1c7dff4eeb1648ca47bec039b5e52`. The concrete Profile owns Store 1,
PDF prices, four categories, 17 target items, ordering, size sets, seven noodle
types, four Combo definitions, and new target SKUs; shared clone services remain
Store-neutral. PR #55 adds only the internal read-only planning
boundary: a virtual target option plan, one shared validate/execute validator,
and bounded safe diagnostics. It adds no Migration, public endpoint,
authorization, runtime query, real clone, print routing/state change, or
deployment. PR #55 subsequently merged that PR-F0 boundary into `main`.
PR #56 merged the PR-F protected Owner API facade into `main`: it maps the
reviewed validate and execute routes onto the existing read-only planner,
shared option-plan validator, V10 idempotency/replay/terminal-FAILED
coordinator, and lock-owning transaction. It neither creates a second clone
engine nor proves a runtime clone. The exact mainline release candidate is
`8f909525781804f61d1da388882f530da358c3c4`; it is not deployed. See
[AL-003 PR-F0 Read-only Planning Boundary](docs/archive/governance-pre-simplification/agile/AL-003_PR_F0_READ_ONLY_PLANNING_BOUNDARY.md).

The AL-003 read-only Staging release preflight found the existing isolated
runtime still healthy at `4397f995...` with Flyway V8 and printing disabled.
The candidate contains V9 and V10 but neither migration has run on Staging.
Resources, loopback port isolation, and Production continuity support an Owner
approval request; immediate deployment remains `NO-GO` until the exact-SHA
release and fresh formal evidence gates are approved. The retained V8-era
images are not an approved rollback target after V10 without separate runtime
compatibility evidence. See
[AL-003 Staging Release Read-only Preflight Evidence](docs/archive/governance-pre-simplification/runtime/AL-003_STAGING_RELEASE_PREFLIGHT_EVIDENCE.md)
and
[AL-003 Exact-SHA Staging Release and Acceptance Plan](docs/archive/governance-pre-simplification/agile/AL-003_STAGING_RELEASE_ACCEPTANCE_PLAN.md).

The Owner-approved deployment attempt created the clean detached `8f909...`
release but stopped before image build. Formal preflight attempted to
canonicalize the initialized PostgreSQL UID-70 mode-0700 data leaf by entering
it as `ubuntu`, returned `NO-GO`, and triggered pre-migration recovery. Staging
is restored at `4397f995...` / Flyway V8 with health checks passing; Production
was unchanged. The guard must receive a bounded upgrade-path repair and a new
merged-SHA approval. Do not loosen database-directory permissions or bypass the
evidence gate. See
[AL-003 Staging Release Attempt Evidence](docs/archive/governance-pre-simplification/runtime/AL-003_STAGING_RELEASE_ATTEMPT_EVIDENCE.md).

The bounded repair replaces leaf traversal with parent-anchored metadata
validation in both the formal preflight and the deployment wrapper's input
gate. The exact leaf must remain a real non-symlink directory named
`state/postgres`, owned by the deploy user before initialization or
`postgres:16-alpine` UID 70 afterward, with mode `0700`. The repair neither
enters the leaf nor changes its permissions. Missing, symlinked, or unexpected
topology/metadata remains fail-closed. PR #59 merged the repair into `main` at
`c3956592da8a33092ab745c7cc6aac05e9babfa7`; it has not been deployed by this
record, and the old exact-SHA approval cannot be reused.

Historical AL-003/STG-008 entry evidence (before the successful synthetic run)
recorded `AL-003_STAGING_OWNER_LOGIN_PREREQUISITE_PENDING`, exact Staging
`2837ae88...`, Flyway V10, and zero Organization/Store/user/credential/
membership/bootstrap-request rows. It also recorded the guarded identity and
password contract, the pre-command Flyway safety NO_GO, and fail-closed
cleanup. That historical zero baseline is superseded by exact Staging
`468b8705...`: STG-005A/B are complete, and the synthetic Owner and source
Store are ready. The login/workspace/overview/logout result was API-only;
manual Chrome 403 reopened browser Phase A. The current synthetic evidence
remains separate from Chinatown target onboarding.
`StoreAccessService` grants the Organization Owner access to every Store in the
same active Organization membership, so no redundant Owner target-Store
membership is required. The superseded API-only evidence proves only the
synthetic source workspace/overview API contract; browser acceptance remains
open. Target onboarding and authenticated validate/execute remain future
Owner-gated actions. No Production credentials, raw SQL,
authorization bypasses, or real business data may supply those gates.

Owner decisions recorded on 2026-08-08 establish Chinatown as the second
planned real Production Store. The frozen Chinatown Profile is its initial
menu target, Production Store 1 / St-Denis is the live Production source, and
the first menu initialization must use the generic validate/execute clone
engine. Future Owner Store creation must select reviewed versioned menu
templates, including Chinatown and a planned St-Denis profile, without adding
Store-ID branches or another clone engine.

FT-001 is not complete at Store creation or menu clone. Production activation
requires Owner/staff access, menu, tables, printing, Pad/device binding, login,
actual dine-in order/update, expected ticket printing, and operational-flow
acceptance. Staging is the long-lived Production-like but synthetic-only gate;
Production credentials/data, customer/order/payment data, real printer
endpoints, and device secrets are never copied into it. Production deployment
must use an exact SHA that passed Staging, then a formal Production gap audit,
Release Candidate, migration and backup/rollback review, Owner approval, and
post-deploy verification. The authoritative gap matrix and bounded loop order
are in [FEATURE_BACKLOG.md](docs/archive/governance-pre-simplification/FEATURE_BACKLOG.md).

The reported Production runtime remains `4667f3c`. Its difference from current
main is neither a release approval nor proof of deployment. Current-main
capability must not be described as
Production behavior.

PR #60 merged the 2026-08-08 Owner direction into `main` at
`2058d7fcac6b4d2ee05f49f6e6e431d9ea96170d`; PR #71 then merged the Current
Project Handoff navigation at `5baada03935e004d80af1e7a36fb7db39bd6abbb`; PR
#61 then merged the modular architecture foundation at
`bbb1af9520c188b6ef6362e783284ba4001a7e63`; PR #62 then merged the guarded
Synthetic St-Denis baseline at `467ab5f8758fdafc3d6d0d3e2ede4145a9fb3b4b`,
and PR #63 then merged guarded AL-003S acceptance preparation at
`732d77c89ff067982702426ff918d5e097e1d0fb`; PR #64 then merged the declarative
Generic Store Profile contract at `54b784e3a5c5e257c4fc4df4c1ce21f14160e9a6`.
PRs #65 through #70 then entered main in dependency order, with independent
Printer Store-isolation repair #66 between #65 and #67; PR #72's post-stack
audit entered main at `33c6e3c52aa40793f6bb861101c16ccdd1b85b5b`.
STG-006 bound that exact SHA but did not deploy it. The
modular target is a Generic
Store Provisioning Engine consuming Versioned Store Profiles and Reusable
Provisioning Modules. Shared implementation must remain Store-neutral;
Store-specific desired state belongs in a reviewed profile, physical
endpoints/secrets remain runtime-only, and accepted actions are retained as
sanitized evidence. The architecture authority is
[STORE_PROVISIONING_MODULAR_ARCHITECTURE_PLAN.md](docs/governance/drafts/STORE_PROVISIONING_MODULAR_ARCHITECTURE_PLAN.md).

The `IN_MAIN` AL-004 contract introduces a Store-neutral registry above the
existing menu-profile registry. It validates exact code/version identities,
unique module references carrying reviewed expected fingerprints, applicable activation
requirements, and a deterministic canonical fingerprint. It intentionally
registers no concrete Chinatown or St-Denis Store Profile: Store-level
timezone, language, tax, receipt defaults, and complete module references must
not be guessed from repository seed data. This repository-only contract does
not provision a Store and does not register an Owner API or UI.
It does not yet verify a referenced module/configuration against a module
registry or deployed runtime; that compatibility gate remains a later engine
capability.

The AL-005A audit confirms that `OnboardingStaffProvisioningService` is the
existing internal authority for transactionally creating a Store-scoped user,
BCrypt credential, and explicit Store membership. It must remain subordinate
to a parent authorization/idempotency transaction, and Organization Owners do
not receive redundant target-Store memberships. The current Platform Admin
dining-table path is not a safe provisioning upsert: table-code uniqueness,
loaded-row Store ownership, immutable template identity, normalization, replay,
and update/deactivation semantics are unresolved. Chinatown retains the
approved blank-table/manual-setup policy. AL-005A therefore plans only
versioned non-secret contracts and a read-only table planner before any
separately reviewed predefined-table writer or migration.

The AL-005 Printing audit keeps the existing Print Engine authoritative.
Versioned profiles may eventually declare logical printer roles, supported
module mappings, paper/encoding/font/copy defaults, and activation
requirements, but never physical endpoints, database printer IDs, device
secrets, or runtime health. Provisioning starts and remains `DISABLED`; mode
activation, endpoint binding, Pad readiness, and physical tickets require
separate operational evidence. Chinatown's fixed target is PAD_DIRECT with
exactly GRAB and FRONTDESK_RECEIPT across two on-site printers; role-code names
are not inferred from physical printer labels. A generic Store-scoped
enabled-module policy must run before Print Job creation so excluded
HOT_KITCHEN work does not become an assignment failure. The inactive writer is
gated by the independent Store-isolation repair PR #66, unknown-mode
compatibility, that pre-job policy gate, logical-role/assignment integrity, and
parent idempotency. AL-005B readiness gates runtime binding/activation, not the
inactive logical-configuration writer.

The AL-005B Device/Pad audit keeps the current Store-scoped device and Android
execution authorities intact. Current code has no per-device module assignment:
any active paired Pad may consume eligible PAD_DIRECT jobs for its Store. A
versioned Store Profile may eventually state only reviewed readiness intent,
such as minimum Pad count, allowed platform, executor type, and dependency on
the AL-005 enabled-module policy. Device IDs, tokens/hashes, pairing, local
auto-print preference, app installation, `last_seen_at`, Worker state/errors,
printer endpoints, and Print Job data remain runtime-only. `last_seen_at` is set
at registration and later touched by authenticated calls; it is not proof of
successful local pairing or that the Worker is enabled and polling. Current
app-version reporting may be `unknown` or client-controlled, so exact installed
APK/build provenance remains a separate acceptance gate.
Chinatown requires four independently paired Pads and retains the Store-wide
queue; AL-005B does not invent device-module affinity or perform pairing.

The future Store activation boundary is defined in
[AL-006 Store Activation Workflow Plan](docs/governance/drafts/AL-006_STORE_ACTIVATION_WORKFLOW_PLAN.md).
Current code has no unified activation orchestrator: `Store.status` remains a
free-text field, onboarding creates an inactive/printing-disabled Store, and
legacy Platform Admin Store writers may still set `active` directly. AL-006 is
therefore a planning-only, fail-closed evidence contract. It does not create an
activation endpoint, migration, persisted lifecycle, or runtime status change.
The Profile declares required modules, modules produce sanitized evidence, and
only a future reviewed workflow may own the final inactive-to-active transition.

The future Chinatown Production release boundary is defined in
[REL-001 Chinatown Production Release Candidate Plan](docs/governance/drafts/REL-001_CHINATOWN_PRODUCTION_RELEASE_CANDIDATE_PLAN.md).
One exact SHA must be merged to `main`, accepted unchanged on isolated Staging,
and then pass a separately approved fresh Production gap, migration,
compatibility, backup/recovery, and rollback review. The completed planning
stack is not an RC. This documentation package does not select a candidate, inspect a
runtime, run Flyway, deploy, read Store 1, clone a menu, or activate a Store.
The checked-in Production Compose currently binds PostgreSQL through a path
relative to its Compose file, while the deploy helper uses one combined
backend/frontend build command. A detached exact-SHA deployment is therefore
`NO-GO` until a reviewed guard preserves the existing fixed Production state
root and enforces serial builds plus the approved memory threshold.

Agile Loop agents and workers are ephemeral resources. Completed bounded tasks
must return persisted evidence to the Coordinator, terminate their active
session/process, release temporary resources, and clean only known safe
task-owned scratch/build/worktree artifacts. Unknown or shared resources are
retained and reported; destructive global cleanup is prohibited.

Multi-Agent execution follows the permanent Smart Multi-Agent rule in the
Agile Loop Operating Model: build the dependency graph first, parallelize only
work that can start and finish independently, keep serial delivery with the
Coordinator, use exactly one runtime executor, and end normal rounds with zero
active Agents. An independent reviewer may start after implementation/evidence
completion to preserve review independence.

STG-005B prepares a Staging-only, non-web source-menu fixture around the
existing menu entities, Store lock, and revision service. Its source graph has
4 categories, 3 stations, 13 items, and 38 options and is proven locally to
produce the existing Chinatown read-only target plan of 4 categories, 3
stations, 17 items, and 74 options. It adds no migration or HTTP endpoint.
Synthetic display/topology identity uses `STG005_`; stable menu technical codes
remain the exact AL-003 semantic identifiers. The implementation is in `main`
via PR #62 and has not been run on Staging or Production.

The dependency-bound AL-003S preparation adds a guarded operational launcher
for the existing STG-005A/STG-005B non-web commands. It defaults to validation,
requires exact release/env/preflight binding, isolates Docker CLI state, and
separates plan from explicit write actions. One-shot actions additionally
require a fresh bounded resource plus Staging/Production fingerprint record,
an exact action/identity-bound Owner approval artifact, and an immutable
running backend image ID. Actions are serialized, time-bounded, scoped for
interrupt cleanup, and followed by the same continuity/resource checks. The
approval artifact is a procedural binding to an external Owner review, not a
cryptographic authorization mechanism. This repository tooling is not
runtime authorization or runtime evidence. Owner login, target onboarding,
menu-clone API calls, restart persistence, and runtime execution remain
separately gated and must not be inferred from launcher tests.

STG-006 freshly confirmed the retained Staging runtime is still
`4397f995bdc56f35b4d65a6ee9b99ab966dc4e9c` / Flyway V8 with the isolated
project, loopback bind, disabled printing, separate state/network/mounts,
healthy endpoints, and current resource headroom. The bounded Production
continuity snapshot stayed unchanged. The exact-main candidate is not present
as a server release. PR #73 placed that passive evidence in main at
`85d97b7327b2e15aa561ed28a5788b92cedf6f5b`. OPS-001 closes the repository
tooling gap with a dedicated-bare-repository detached release/four-field atomic
private-env rotation helper, an approval-bound same-container restart/Flyway
collector, and a secret-FD Owner login/onboarding/clone client. All default to
validation and every real action consumes a distinct exact-SHA/environment/
action-bound Owner approval. During the latest Batch A attempt, only the
release-control bootstrap entry guard ran: it stopped before delegating to the
release/env helper, and its unexecuted task root plus unconsumed approval were
removed. No release, env rotation, deploy, Flyway or restart action ran.

The first STG-007 bounded read-only identity check confirmed that the retained
Staging nginx still owns `127.0.0.1:18080`. The formal preflight previously
treated every occupied port as `NO_GO`, which made an in-place exact-SHA
upgrade impossible without stopping the retained runtime before Batch A had
passed. The repaired guard keeps first-deploy free-port behavior and accepts an
occupied port only when sanitized `ss` plus Docker metadata prove one running
`restaurant-pos-staging/nginx` container with the sole
`80/tcp -> 127.0.0.1:18080` mapping. All public, unexpected, multiple, stopped,
or unverifiable ownership remains fail-closed. The repair itself performs no
runtime action; once merged, it invalidates the previous exact candidate and
requires STG-007 Batch A to restart from the new main.

The restarted Batch A then found that the retained pre-OPS-001 release cannot
invoke the new release helper, while that helper deliberately creates the next
release and does not fetch. The release-control bootstrap closes only this
first-use control-path gap. It is materialized from the exact approved Git
blob into a private task-owned control root, proves its own digest and the
fixed bare repository/ref, extracts a symlink-free exact candidate bundle,
verifies the release helper/library digests, and delegates unchanged arguments
to `staging-release-rotation.sh`. It has no second release/env engine and
performs no fetch, clone, Docker, Flyway, API, business-data, or Production
action. Its merge invalidates the prior candidate and requires another full
Batch A restart.

After that bootstrap entered main through PR #76, Batch A restarted from exact
candidate `e6fac236...`. The reviewed candidate import passed, but bootstrap
delegation stopped because its state-parent guard required `0700` while the
established owner-owned, non-group-writable Staging containment directory is
`0750`. The bounded correction accepts only `0700` or `0750`, records and
revalidates the exact initial mode, and preserves the owner, canonical path,
symlink, inode, private task-root and fail-closed cleanup checks. Mode `0775`
and every group/world-writable mode remain rejected. No release, environment
rotation, preflight, Docker lifecycle or Flyway action occurred.

After PR #77 merged that correction, Batch A restarted from exact candidate
`5c6d8bb7...`. Candidate import passed and bootstrap delegated to the release
helper, which stopped before approval consumption or mutation because the
existing canonical/operator-owned releases parent is mode `0750`, not its
hardcoded `0700`. The bounded correction permits only exact `0700` or
non-group-writable `0750` and revalidates the starting mode plus device/inode
before and after worktree creation. The new release remains private `0700`;
`0775`, path replacement and identity drift remain `NO_GO`.

After PR #78 merged, Batch A restarted from candidate `35ccf5cb...`, imported
it and created its clean private detached release. The action approval was
consumed, then rotation stopped before any recovery/env write because
`rotate_environment` retained a second hardcoded `0700` state-parent check.
The complete reconciliation validates exact `0700` or established
non-group-writable `0750` during initial input validation, then revalidates the
starting mode and device/inode after lock acquisition, before recovery work
and before atomic env replacement. The inert release and consumed approval
remain preserved; Staging remains on the old SHA/V8.

After PR #79 merged the final rotation guard, STG-007 restarted from exact main
`868e229f1b5afd28163e5031ad8fabffaad651f6`. Batch A passed release/environment
rotation and formal preflight. Conditional Batch B built and deployed that
exact SHA and Flyway advanced from V8 through V9 and V10. Staging remained
isolated, printing stayed disabled, frontend/backend/SockJS returned 200, and
Production continuity was unchanged. The next passive readiness capture stopped
before PASS evidence because Docker omits `State.Health` for services without a
healthcheck and shared fingerprinting used a direct optional-field lookup. The
bounded repair first enumerates state-map keys and emits `NO_HEALTHCHECK` only
when `Health` is genuinely absent; present-empty, invalid or unhealthy health
status, missing services, and non-running containers remain fail-closed. No
runtime evidence collection or same-image restart occurred after the failure.

PR #80 merged the optional-health repair at
`39fa284b7bccd64d650c396f2c7532b0a0858b4b`. Under a new explicit V10-aware
Owner authorization, Ground Truth reconfirmed Staging `868e229f...` / V10 and
Production continuity, then created and deployed exact `39fa284b...` through a
fresh release/environment binding and formal preflight. Flyway remained exact
V1-V10 with no pending migration, health stayed `200/200/200`, printing stayed
disabled, and repaired readiness passed. The following read-only runtime
collector stopped before PASS evidence because its query emits PostgreSQL
`success::text=true` while its validator and mock fixture accepted only `t`.
No same-image restart followed. The bounded correction now requires exact
`true`, rejects `false` and abbreviated `t`, and changes no migration, runtime
action sequence, product behavior, deployment configuration, or Production
state. Its merge creates a new exact-main candidate and requires the V10-aware
continuation evidence chain to restart.

PR #81 merged the Flyway success-token repair at
`63600b13b10a5549d9095a03c94e69a9f880af9f`. A fully fresh V10-aware chain
deployed that exact SHA to isolated Staging and passed formal preflight,
readiness and sanitized runtime/Flyway collection. The same-image restart kept
the exact db/backend/nginx container and immutable image IDs, but its one
immediate backend health request returned 502 before the roughly 36-second
Spring startup completed. Runtime later returned `200/200/200` with Flyway
still V10, printing disabled, isolation intact and Production port-80 health/
container continuity unchanged. The action remains `NO_GO`: its approval was
consumed, its redirected evidence is empty/non-PASS, and explicit `die/exit`
bypassed the ERR-only blocked-marker handler.

The bounded repair treats Docker `running` without a healthcheck only as a
lifecycle signal. After ordered same-container starts it waits inside a fixed
window for backend health, frontend root and `/ws/info` HTTP 200, retries only
transport/502/503/504 startup states, and then revalidates exact container,
image, Flyway and project identity. A centralized nonzero `EXIT` handler
persists blocked state before cleanup for explicit exits, command failures,
signals, timeouts and evidence failures after mutation begins; the mutation
flag clears only after complete PASS evidence. No application, API, migration,
Compose/runtime configuration or Production behavior changes.

PR #82 merged that bounded repair at
`2837ae88e55142c99c6975f8b6575febffc913a1`. A fully fresh Owner-authorized
continuation imported that pinned main object, created a clean detached release,
rotated only the four private release-identity fields, and formally accepted
the existing Staging V10 schema as a V10-to-V10 entry with repository
migrations V1-V10 and no pending migration. Serial builds and Staging-only
deploy completed. Repaired readiness, sanitized runtime/Flyway collection, one
same-image restart, and post-restart verification all passed with exact
container/image/release/environment/Flyway identity unchanged. Health returned
`200/200/200`, printing stayed `DISABLED/false`, loopback/state/network/mount
isolation remained intact, and permitted Production continuity fields plus
health remained unchanged. `STG-007 = PASS`; AL-003 is not yet Staging accepted.
PR #83 then advanced `main` to `2ed56b06...` with evidence/governance only;
the deployed runtime correctly remained `2837ae88...`. The next authorized
STG-008 entry stopped read-only before `bootstrap-plan` at the credential
contract. PR #84 later entered `main@828af4e8...` with that sanitized evidence.
After the Owner aligned the identity/credential contract, fresh exact
readiness passed and the password-free plan started one bounded one-shot. The
older `ProductionSafetyConfig` rejected required `Flyway=false` before the
STG-005A command or data path. Cleanup succeeded; Flyway stayed V10, topology
stayed empty, Production continuity stayed unchanged, and fail-closed state was
persisted. PR #85 merged the bounded repository repair at
`c95c3840fa972f84b3e5dbd345fef3e4c12aa8c6`; it has not been deployed.
No credential input, synthetic topology/source write, login, target onboarding,
clone, Store 1 read, printer/Pad, Production, or ACT-001 action occurred.

The later bounded recovery continuation re-established Git and runtime Ground
Truth before mutation: Staging remained exact `2837ae88...` at V10, all
synthetic topology/request and menu-business counts remained zero, Printing
remained disabled, all three Staging endpoints returned 200, isolation was
intact, and permitted Production continuity was unchanged. Both retained
AL-003S files contained the same single reviewed failure record and no scoped
one-shot existed. Static control-flow review then proved a dependency deadlock:
ordinary release rotation called the full blocked-state action gate before it
could create the repaired exact release, while the approved recovery sequence
forbids clearing those records until after that repaired exact runtime is
deployed. The bounded repository correction separates the shared mutex from
the ordinary unblocked assertion and adds only
`prepare-recovery-release-env`. That action requires the exact fixed marker and
lock, owner/mode/shape parity, and approval-bound digests; it keeps both files
byte-for-byte unchanged while preparing only the detached release and four
non-secret environment identity fields. Ordinary release and every synthetic,
runtime-evidence/restart, and Owner/API action retain the original block.

Agent 6 first blocked three fail-closed gaps in that release-rebind correction:
an unsafe existing lock could be silently chmod-repaired, a trailing
unterminated record could pass the line-count check, and record drift could be
noticed only after rotation had committed. The implementation now rejects the
unsafe mode, validates one complete ASCII record plus final newline, and
revalidates while rotation can still roll back. All 13 deployment shell test
files and repository checks passed; Agent 6's final result was `ACCEPT`. PR #87
merged the repair at
`4b954e09a365fec909ed6da3ddf8fa9f13639cdc`. A later Owner-authorized
continuation used that control path to bind, preflight, build and deploy exact
`6753855497b8c47be99a8d88ae9d9961653addb0` to isolated Staging at V10. PR #89
then entered `main` and exact `2a6c30a...` was deployed under a new Owner gate.
The password-free STG-005A plan reached `VALIDATED`, proving the request-context
repair before credential or data access, but the non-web WebSocket broker kept
the JVM alive to the 600-second bound. Compose cleanup and the scoped finalizer
overlapped, so the fail-closed pair was correctly retained. Zero synthetic data
was written. PR #91 merged the narrow lifecycle fix at `9a776d3...`; it remains
`IN_MAIN`, and its former exact Staging rebind requirement is satisfied only by
retained historical runtime evidence. That old Owner authorization is consumed
and does not grant a current rebind or repair action; the current route is the
TWIN-001 planning/read gate. No migration, Production action or
security/product/identity boundary is changed.

The bounded repository repair for that non-web authorization-context defect is
documented in [STG-008 Non-Web Request-Context Repair Evidence](docs/archive/governance-pre-simplification/runtime/STG-008_NON_WEB_REQUEST_CONTEXT_REPAIR_EVIDENCE.md).
It entered `main` through PR #89 at `434c9cc808648a4f80c91435d8667ad9fe160018`
and was runtime-validated by exact `2a6c30a...`. PR #91 is `IN_MAIN` at
`9a776d3...`; the former Owner authorization covered a bounded continuous
Staging loop from fresh exact rebind through guarded topology/source work and
conditional Phase-A Owner-login acceptance; that authorization is consumed and
historical. Exact `1a3f2e...` deployed the proxy repair,
rotated the credential privately and passed API plus real-Chrome
browser-equivalent acceptance. The former manual Phase-A gate is deferred by
the Owner Twin priority. The historical inventory checkpoint stop was
`TWIN-001_PRODUCTION_INVENTORY_COMPLETE_WAITING_FOR_STAGING_RECONSTRUCTION_APPROVAL`.

Fresh read-only inspection later found that the retained STG-005A failure’s
normal two-line cleanup/action-failure lock is more specific than the
recovery helper’s one-line legacy shape. The bounded compatibility repair
accepts only that exact ordered pair with full-digest approval binding; it
does not clear state, deploy, migrate, or alter synthetic business data.

Repository PRs now follow the permanent auto-merge gate in the Agile Loop
Operating Model: latest-main base, exact single-package scope, all applicable
tests/checks, secret/link/drift/diff scans, independent `ACCEPT`, clean GitHub
mergeability, and unchanged final head are all required. Any drift or blocking
finding stops at the Owner Gate. Repository auto-merge never authorizes or
executes Staging/Production activity.

STG-005A owns `V9__add_staging_synthetic_bootstrap_requests.sql`. PR-B adds the
separate append-only `V10__add_owner_store_menu_clone_requests.sql`. V10 creates
only the durable clone request/evidence table, the composite uniqueness scope
`(organization_id, source_store_id, target_store_id, idempotency_key)`, a
`target_store_id` lookup index, and a bounded status constraint. It does not
seed or clone menu data.

The PR-B coordinator uses PostgreSQL insert-if-absent plus pessimistic row
locking. It distinguishes completed replay, changed-fingerprint conflict, and
in-progress execution. Success evidence is limited to revisions, created-row
counts, and a safe result code. Failure evidence is limited to revisions and a
normalized error code; raw requests, menu payloads, exception messages,
credentials, tokens, and printer endpoints are not persisted or returned.

The compile-time DTO for the planned future public/replay contract returns only
the durable clone request and Store scope IDs, profile, revisions, status,
replay marker, created counts, safe result code, and deterministic safe warning
codes. Category, station, item, and option ID maps may exist transiently inside
the clone transaction but are not persisted or exposed. V10 stores no warning
payload; non-durable execution detail cannot appear on replay. `FAILED` is
terminal for its idempotency key.
After revalidation, an operator must retry with a new key; automatic retry and
`FAILED -> PROCESSING` are not supported.

PR-B also supplies compile-time DTO, error, profile, and transaction-service
interfaces for later packages. It deliberately has no menu graph clone
implementation and no Controller/public endpoint. It does not read Store 1,
create or update categories/stations/items/options, apply Chinatown overrides,
increment a live menu revision, or perform a runtime clone.

Local PostgreSQL 16.14 verification applied V1-V10 to an empty isolated
database, verified V10's exact table/constraint/index, and started the cloud
profile with JPA schema validation. A second startup validated ten migrations,
reported schema version 10, and performed no migration. Focused,
concurrency/replay, full backend, and compile checks passed. See
[AL-003 PR-B PostgreSQL/Flyway V10 verification](docs/archive/governance-pre-simplification/runtime/AL-003_PR_B_POSTGRES_FLYWAY_V10_VERIFICATION.md).
This is local repository evidence only; no SSH, Store 1 runtime read, Staging
or Production migration, clone, or deployment occurred. PR #42 subsequently
merged PR-B into `main`; the current AL-003 stop state is maintained in the
Alive Runtime Planbook rather than this historical verification paragraph.

## AL-002 Owner Store Onboarding Backend Foundation

AL-002 adds the locally verified backend foundation for a future owner-scoped
Store onboarding workflow. PR #27 merged it into `main`; that merge does not
provision a production Store or prove a Production deployment. It does not copy
a menu, create printers or devices, or provide an Owner UI.

- `POST /api/v1/owner/organizations/{organizationId}/stores/onboard` requires
  an authenticated `OWNER`, an active membership in that exact Organization,
  and an `Idempotency-Key` request header.
- The selected source Store must belong to the same Organization. Platform
  Admin access is not an implicit bypass for this owner-only endpoint.
- The durable onboarding request record is unique by Organization plus
  idempotency key and stores only a request fingerprint and safe state/result
  metadata. It never stores raw request bodies, passwords, tokens, or printer
  endpoints.
- The onboarding transaction creates an initially inactive Store with printing
  disabled, then creates BCrypt-backed staff credentials and target-Store-only
  memberships. Menu clone, WOK exclusion, print policy, printer configuration,
  and Pad pairing remain outside AL-002.
- Timezone, tax, and language are currently global application behavior rather
  than proven Store-scoped defaults, so AL-002 does not invent or copy those
  settings. Existing receipt configuration is Store scoped but is configured
  later through Print Center without copying endpoints.
- An isolated PostgreSQL 16.14 cloud-profile verification applied and validated
  Flyway V1-V8, including the V8 onboarding-request table, Organization/idempotency
  unique constraint, and Store lookup index. A second backend startup made no
  repeat migration. This is local machine evidence only; production/staging
  migration status and populated Store Code duplicate risk remain pending.

Generated from the current codebase only. If a detail is not explicit in code, it is marked as `UNKNOWN`.

Additional maintainable architecture document:
- `doc/SystemDesign_Bilingual.md`
- `doc/PAD_APP_ARCHITECTURE.md`
- `docs/archive/legacy-root/PAD_APP_PR_PROMPTS.md`

## Cloud Deployment Regression Fix After 943ed07

Commit `943ed07` promoted the foundation snapshot to `main` and accidentally
regressed the production cloud deployment package. The regression replaced the
server's stable `db/backend/nginx` compose structure with a template-oriented
`backend/frontend` shape, removed local build definitions, made PostgreSQL
profile-only, and expected a host `frontend/dist` bind mount. That broke the
server update path that used:

```bash
docker compose build backend nginx
docker compose up -d
```

The deployment package now restores the production shape without reverting any
business code, offline ordering work, hotfixes, or migrations:

- `deployment/cloud/docker-compose.yml` defines exactly `db`, `backend`, and
  `nginx` services.
- `backend` builds from `backend/Dockerfile` and uses the `cloud` Spring profile.
- `nginx` builds from `frontend/Dockerfile`, serves the React build, and proxies
  `/api` and `/ws` to the backend.
- `db` uses `postgres:16-alpine`, a healthcheck, and persistent
  `deployment/cloud/data/postgres`.
- `deployment/cloud/deploy.sh --help` prints help only.
- Default deployment validates compose, builds `backend` and `nginx`, then runs
  `docker compose up -d`.
- `deploy.sh` does not pull default `restaurant-pos-*:local` images unless
  `--pull-images` is explicitly requested.

Production update command:

```bash
cd deployment/cloud
./deploy.sh --validate
./deploy.sh --http
./health-check.sh
```

Use `./deploy.sh --https` only after certificates are present under
`deployment/cloud/data/letsencrypt`.

Do not run `docker compose down -v` or delete `deployment/cloud/data/postgres`
during normal application updates.

## Cloud Ready PR2: Flyway Migration Baseline

PR2 introduces Flyway as the versioned schema migration mechanism for pilot/cloud profiles while preserving local development convenience.

Current behavior after PR2:

- Local/default profile still uses JPA `ddl-auto=update` and has Flyway disabled, so existing local developer databases are not unexpectedly blocked by missing Flyway history.
- Pilot profile uses Flyway and `spring.jpa.hibernate.ddl-auto=validate`.
- Cloud profile is introduced through `backend/src/main/resources/application-cloud.yml` and uses Flyway plus `ddl-auto=validate`.
- `backend/src/main/resources/db/migration/V1__baseline_current_schema.sql` is the first schema baseline.
- The V1 baseline was generated from the current PostgreSQL schema using `pg_dump --schema-only --no-owner --no-privileges --no-comments --schema=public` and then cleaned for Flyway execution.
- V1 intentionally captures the existing schema as-is. It does not insert seed data, rename columns, drop tables, rewrite historical records, or add aggressive new production constraints.
- `spring.flyway.baseline-on-migrate=true` is enabled for pilot/cloud so an existing non-empty database can be marked as baseline version `1` without replaying V1 over existing tables.
- An empty pilot/cloud database can run V1 normally to create the baseline schema.

Operational notes:

- Before enabling the pilot/cloud profile on an existing database, create a PostgreSQL backup with `pg_dump -Fc`.
- Existing databases without `flyway_schema_history` should be baselined by the application/Flyway startup path before follow-up migrations are added.
- Follow-up migrations should add indexes, data checks, data repair, and stricter constraints in small reviewed PRs.
- The current PR does not change order submission, `completeOrder`, payment/refund behavior, print modes, Android Pad code, Store Access rules, or menu/order business flows.

## Cloud Ready PR3: Production Safety Guard

PR3 adds a backend startup safety guard for cloud, production, and pilot profiles.

The guard lives in `backend/src/main/java/com/restaurant/system/common/config/ProductionSafetyConfig.java` and runs before regular singleton beans are created. This is intentional: unsafe cloud/prod configuration should fail fast before Hibernate, Flyway, auth, printing, or business services start normal runtime work.

Strict production profiles:

- `cloud`
- `prod`
- `production`

Strict production profiles fail startup when any of the following are true:

- `app.auth.jwt-secret` is empty.
- `app.auth.jwt-secret` is shorter than 32 characters.
- `app.auth.jwt-secret` contains `dev-local`.
- `app.auth.jwt-secret` contains `replace-this`.
- `app.auth.x-user-id-fallback-enabled=true`.
- `app.dev-tools.role-switcher-enabled=true`.
- `app.seed.force-overwrite=true`.
- `spring.jpa.hibernate.ddl-auto` is `update`, `create`, or `create-drop`.
- `spring.flyway.enabled=false` for ordinary cloud/prod runtime.

The exact guarded `cloud,staging-synthetic-bootstrap` non-web one-shot is the
only narrower contract. It must use Flyway disabled so a data command cannot
migrate, while also requiring `ddl-auto=validate`, printing/runtime seeding
disabled, exactly one STG-005 command, and the exact isolated Staging JDBC
URL/user. Flyway enabled, a broadened profile set, or any missing predicate
fails startup. All ordinary cloud/prod checks above continue to apply.

Pilot profile is semi-strict. It fails startup when:

- `app.auth.jwt-secret` is empty.
- `app.auth.jwt-secret` is shorter than 32 characters.
- `app.auth.jwt-secret` contains `replace-this`.
- `app.auth.jwt-secret` contains `dev-local`.

Local/dev behavior remains unchanged. Local development may continue using the dev JWT secret, `X-User-Id` fallback, optional Dev Role Switcher, JPA `ddl-auto=update`, and Flyway disabled.

Deployment notes:

- Cloud/prod must provide a strong `JWT_SECRET` through environment variables or a secret manager.
- Cloud/prod must keep `app.auth.x-user-id-fallback-enabled=false`.
- Cloud/prod must keep `app.dev-tools.role-switcher-enabled=false`.
- Cloud/prod must keep `app.seed.force-overwrite=false`.
- Cloud/prod must use Flyway and `spring.jpa.hibernate.ddl-auto=validate` or `none`.
- If startup fails with `Production safety check failed`, fix the listed configuration item rather than bypassing the guard.

## Cloud Ready PR4: RuntimeDataSeeder Production Safety

PR4 makes startup seed behavior explicit so cloud, production, and pilot deployments do not silently create default accounts or demo restaurant data.

Runtime seeding is controlled by:

- `app.seed.runtime-enabled`
- `app.seed.force-overwrite`
- `app.seed.safe-metadata-enabled`
- `app.seed.default-users-enabled`
- `app.seed.demo-data-enabled`
- `app.seed.membership-supplement-enabled`
- `app.seed.production-bootstrap-enabled`

Local/default seed policy:

- `safe-metadata-enabled=true`
- `default-users-enabled=true`
- `demo-data-enabled=true`
- `membership-supplement-enabled=true`
- `production-bootstrap-enabled=false`

This keeps local development convenient. Local startup can still create the familiar demo store, roles, demo menu, dining tables, printer settings, memberships, and default recoverable login accounts.

Cloud and pilot seed policy:

- `safe-metadata-enabled=true`
- `default-users-enabled=false`
- `demo-data-enabled=false`
- `membership-supplement-enabled=false`
- `production-bootstrap-enabled=false`

Under cloud/pilot policy, `RuntimeDataSeeder` does not:

- create or reset `owner`, `manager`, `staff`, `frontdesk`, or `kitchen` default credentials
- reset any password to `741xu741`
- create demo menu categories, menu items, menu item options, or demo option reconciliation
- run fried-noodle option activation/deactivation reconciliation
- create demo dining tables
- create the default `192.168.2.200` printer or printer assignments
- create ramen/noodle demo templates or KDS display configs
- attach stores to the demo `RAMEN_NOODLE_RESTAURANT` organization
- supplement memberships from legacy `users.store_id`

Strict production profiles (`cloud`, `prod`, `production`) fail startup if any of these are enabled:

- `app.seed.default-users-enabled=true`
- `app.seed.demo-data-enabled=true`
- `app.seed.membership-supplement-enabled=true`
- `app.seed.production-bootstrap-enabled=true`

Pilot profile fails startup if either of these are enabled:

- `app.seed.default-users-enabled=true`
- `app.seed.demo-data-enabled=true`

Production bootstrap is intentionally not implemented in PR4. A future PR must provide an explicit one-time owner/admin initialization path. Until then, cloud/pilot deployments should initialize real owner credentials through a reviewed operational script or migration/runbook, not through the local/demo default `owner / 741xu741` flow.

## Cloud Ready PR5: Cloud Printing Guard

PR5 adds a cloud/prod printing safety boundary. Strict production profiles (`cloud`, `prod`, `production`) must not open backend TCP sockets to store-private ESC/POS printers.

Blocked backend printer endpoints include:

- `10.0.0.0/8`
- `172.16.0.0/12`
- `192.168.0.0/16`
- `127.0.0.0/8`
- `localhost`
- `0.0.0.0`
- IPv4 link-local `169.254.0.0/16`
- IPv6 loopback, any-local, link-local, and site-local literals

The first implementation intentionally checks literal IPv4, literal IPv6, `localhost`, and `0.0.0.0` without DNS resolution. Domain names are not resolved during the guard check to avoid introducing DNS blocking during print dispatch. A future enhancement may add bounded DNS resolved-private-IP detection.

Cloud/prod behavior:

- `REAL` mode with a blocked private/local printer endpoint fails before socket connect.
- The related print job is marked `FAILED` with `error_code = CLOUD_PRIVATE_PRINTER_BLOCKED`.
- The error message tells operators to use `PAD_DIRECT`, `MOCK`, `DISABLED`, or a local print bridge.
- Order submit still succeeds; print failure does not roll back the order.
- Print Center keeps printer configuration visible and editable, but shows a cloud/private-printer warning when applicable.

Local/dev/pilot behavior:

- Local development and Windows/Mac store pilot deployments may continue using `REAL` mode with LAN printer IPs.
- `MOCK` still renders receipts and marks jobs printed without opening sockets.
- `PAD_DIRECT` still renders jobs and leaves them pending for Android Pad local printing; the backend does not connect to the LAN printer.
- `DISABLED` still prevents automatic dispatch using the existing cancelled-job behavior.

## Cloud Ready PR6: Print Failure Visibility Hardening

PR6 keeps the existing rule that print failures do not roll back order submission, but makes failures easier for staff and owners to see and act on.

Backend behavior:

- `PrintJobResponse` now includes `operator_message`.
- `operator_message` is generated dynamically from existing fields such as `status`, `error_code`, `module_code`, `receipt_type`, and `printing_mode` behavior.
- No database schema or migration is added.
- Existing raw `error_code` and `error_message` remain available for debugging.
- Mapped operator-facing cases include `CLOUD_PRIVATE_PRINTER_BLOCKED`, `PRINTING_DISABLED`, `ASSIGNMENT_MISSING`, `ASSIGNMENT_DISABLED`, `PRINTER_MISSING`, `PRINTER_DISABLED`, render failures, dispatch/connection failures, Pad Direct failures, and fallback unknown failures.

Frontend behavior:

- Frontdesk ordering checks relevant print jobs shortly after submit/update for `GRAB`, `FRONTDESK_RECEIPT`, `GRAB_UPDATE`, and `FRONTDESK_RECEIPT_UPDATE`.
- If a relevant job is `FAILED` or `CANCELLED`, the order is still saved and the page shows a visible warning that tells staff which ticket needs attention and where to reprint.
- After returning to the table board, `DineInPage` performs a short one-time check for the just-submitted order at approximately 1s, 3s, 6s, and 10s so asynchronous printer failures such as socket timeouts are still visible to frontdesk staff.
- Order History loads print jobs only when an order detail is opened, avoiding list-level N+1 requests.
- Order History displays print job status, operator message, raw error detail when useful, and keeps full-order reprint buttons.
- Print Center marks `FAILED` and `CANCELLED` jobs as needing attention, shows `error_code`, `operator_message`, and raw error details, and keeps manual reprint behavior unchanged.

Explicitly unchanged:

- No automatic retry system is introduced.
- Print Center job reprint still reprints from that job snapshot.
- Order Center reprint still prints the full current order.
- Print failures still do not roll back orders.
- `MOCK`, `REAL`, `PAD_DIRECT`, and `DISABLED` print modes keep their existing dispatch semantics.

## PR6.5: Chinese-First UI Copy Cleanup

PR6.5 is a display-only cleanup pass. It makes the most visible staff/owner UI copy Chinese-first without introducing a full i18n system and without changing backend business behavior.

Frontend behavior:

- Print Center uses Chinese-first labels for printer lists, printer assignments, print jobs, reprint actions, previews, connection tests, and failure/attention states.
- Frontdesk Ordering uses Chinese-first loading, submit/update, cancel, totals, and print-failure warning copy.
- Order History uses Chinese-first order detail, print job, reprint, status, empty-state, and refresh copy.
- Login, store access, and feature-disabled screens use Chinese-first user-facing copy.
- A lightweight frontend display helper centralizes module labels, print status labels, order status labels, and print error messages.

Stable internal codes are intentionally not translated:

- Print modules remain `GRAB`, `FRONTDESK_RECEIPT`, `HOT_KITCHEN`, `GRAB_UPDATE`, `FRONTDESK_RECEIPT_UPDATE`, and `HOT_KITCHEN_UPDATE`.
- Print statuses remain `PENDING`, `PRINTING`, `PRINTED`, `FAILED`, and `CANCELLED`.
- Print error codes such as `CLOUD_PRIVATE_PRINTER_BLOCKED`, `DISPATCH_ERROR`, and `PRINTING_DISABLED` remain stable English machine codes.
- Backend `BusinessException` messages, `GlobalExceptionHandler`, `PrintJobResponse` fields, receipt renderers, database schema, and print routing logic are unchanged.

Future language work:

- Full `zh-CN` / `en-US` i18n dictionaries, owner/store language preference, and backend `message_key + params` localization are deferred to a later PR.

## Cloud Ready PR7-1: Frontend API Context Cleanup

PR7-1 removes remaining frontend identity/store context shortcuts before cloud deployment.

Frontend REST rules:

- Business REST calls must use the shared `apiRequest` / `apiClient` path.
- Frontend code must not add `X-User-Id`; `apiClient` strips the header as a defense-in-depth measure.
- Production frontend paths must not hardcode `store_id=1`, `storeId=1`, or `DEFAULT_STORE_ID`.
- Draft order creation no longer sends `created_by: 1`; the backend fills `created_by` from the authenticated JWT user after store/capability authorization.

Admin context cleanup:

- Platform Admin draft JSON now uses the active store workspace context instead of falling back to store `1`.
- Menu Management and Dining Tables editor normalization use the active store as fallback when a backend record omits `store_id`.
- Missing related ids such as organization, category, station, role, or menu item are left empty/zero-like for the operator to correct instead of silently targeting store `1`.

Explicitly unchanged:

- KDS/Pickup polling cleanup is deferred to PR7-2.
- Order lifecycle, printing dispatch semantics, payment/refund, `completeOrder`, Android App code, and database schema are unchanged.

## Cloud Ready PR7-2: Printer Restaurant Mode KDS/Pickup Route Guard

PR7-2 documents the current Printer Restaurant Mode frontend boundary without changing business code.

Current Printer Restaurant Mode:

- `PRINTING=true`
- `KDS=false`
- `HOT_KITCHEN` printing module enabled

KDS/Pickup display behavior:

- When `KDS=false`, `/pickup`, `/kds/*`, `/stores/{storeId}/pickup`, and `/stores/{storeId}/kds/*` render `FeatureDisabledPage`.
- Because those pages do not mount, KDS/Pickup hooks do not run.
- Frontdesk, Order Center, Owner/Admin, Print Center, Menu, Dining Tables, Staff, Audit, and Reports pages should not create `/api/v1/kds/*`, `/api/v1/kitchen-tasks/*`, or KDS WebSocket polling/subscriptions while KDS is disabled.

Important distinction:

- `HOT_KITCHEN` printing module and `HOT_KITCHEN` KDS display page are separate features.
- Disabling KDS/Pickup display pages does not disable `HOT_KITCHEN` print assignment, Test HOT_KITCHEN, automatic HOT_KITCHEN print job creation, Print Center visibility, or reprint behavior.

Future work:

- If `KDS=true` is re-enabled, do a dedicated KDS/Pickup polling cleanup PR before production use. Current KDS/Pickup display hooks still use short polling and should be converted to WebSocket-first, visibility-aware fallback polling before the feature is used operationally.

## Cloud Ready PR7A: HOT_KITCHEN Print Routing With Stable Semantics

PR7A enables the `HOT_KITCHEN` printing module for heat-line / fry / wok / fried-egg workflows while keeping `COLD_KITCHEN`, `BAR`, and `TAKEOUT_RECEIPT` reserved.

Routing rules:

- Fried items route to `HOT_KITCHEN` by stable station/category metadata:
  - primary: `kitchen_tasks.station_code = DEEPFRIED`
  - fallback: `order_items.category_code_snapshot in (FRIED, DEEPFRIED)`
- Chow mein routes to `HOT_KITCHEN` by stable station/category/SKU metadata:
  - primary: `kitchen_tasks.station_code = WOK`
  - fallback: `order_items.category_code_snapshot = FRIED_NOODLE`
  - fallback: known chow-mein `menu_items.sku`
- Noodle items route to `HOT_KITCHEN` only when they include fried egg semantics:
  - extra fried egg: `order_item_options.option_code_snapshot = fried_egg`
  - combo fried egg: `option_group_snapshot = COMBO_EGG` and `option_code_snapshot = combo_fried_egg`
  - current `menu_item_options.option_code` is used only as fallback for older snapshots.
  - Chinese/English display-name checks are legacy fallback only and are centralized in `OptionSemanticResolver`.

Dispatch behavior:

- Initial order submit still dispatches `GRAB` and `FRONTDESK_RECEIPT`.
- Submit additionally dispatches `HOT_KITCHEN` only when the order has hot-kitchen content.
- Update Order still dispatches `GRAB_UPDATE` and `FRONTDESK_RECEIPT_UPDATE`.
- Update Order additionally dispatches `HOT_KITCHEN_UPDATE` only when the current `order_update_batch_id` has hot-kitchen content.
- If an order or update batch has no hot-kitchen content, no `HOT_KITCHEN` print job is created. This avoids blank failed jobs.
- Manual order reprint supports `HOT_KITCHEN`, but rejects orders without hot-kitchen content before creating a print job.
- `HOT_KITCHEN` Test Module Print uses the real renderer path with synthetic wok and fried-egg examples.
- Combo side tasks such as combo edamame, shredded potato, or cucumber salad do not inherit the main combo item's fried-egg eligibility. Synthetic combo side kitchen tasks route to `HOT_KITCHEN` only if their own task station is hot, such as `DEEPFRIED` or `WOK`.

Renderer behavior:

- `HotKitchenReceiptRenderer` renders only eligible hot-kitchen tasks.
- For noodle items routed because of fried egg, the ticket prints the whole kitchen-facing item line, not just an isolated egg.
- The renderer reuses `kitchen_tasks.special_instructions_snapshot` so HOT_KITCHEN output stays aligned with existing GRAB/kitchen shorthand where possible.

Combo component rendering contract:

- The legacy standalone Combo sides are identified only by the stable pair
  `option_group_snapshot = COMBO_SIDE` plus one of
  `combo_edamame`, `combo_shredded_potato`, or
  `combo_cucumber_salad`. Display names are not classification keys.
- These components keep their existing synthetic `KitchenTask` identity
  (`priority = 100`) and existing task station routing. Their component-level
  child removals/instructions stay on the synthetic task, while the parent
  `OrderItem.notes` belongs only to the main item.
- GRAB prints synthetic Combo sides before the main item. Once represented by
  a synthetic task, the same option is omitted from the main item's modifier
  snapshot. An addon with the same display name or code but a different
  semantic group remains a real main-item addon.
- HOT_KITCHEN never inherits a parent item's aliases, modifiers, or note onto a
  synthetic Combo-side task. A side appears there only when that task's own
  existing station routing is hot. Combo fried egg remains a parent-line
  option and continues to use `OptionSemanticResolver` eligibility; no egg
  task or station identity is introduced.
- Historical options missing the stable group or code fail safe: renderers do
  not infer Combo-side ownership from a display label. Existing nonblank
  `PrintJob.rendered_text_snapshot` reprints remain byte-for-byte snapshot
  based. Preview, MOCK, REAL, and PAD_DIRECT continue to consume the same
  renderer output, and FRONTDESK_RECEIPT semantics are unchanged.

Printing Management is a Store-scoped configuration surface. Owner Print
Center, printer/assignment configuration, job inspection, tests, Display Rule
configuration and device enrollment require Store authorization, an enabled
persisted `PRINTING` module and the Printing feature flag where applicable, but
do not require an already configured physical Printer or Pad. Runtime dispatch,
reprint and device transport services continue to evaluate the full PRINTING
runtime capability and fail closed when hardware/runtime prerequisites are
missing.

Print Center behavior:

- `HOT_KITCHEN` assignment is active and editable.
- `Test HOT_KITCHEN` is available.
- `COLD_KITCHEN`, `BAR`, and `TAKEOUT_RECEIPT` remain Future / Reserved.

Explicitly unchanged:

- GRAB routing and FRONTDESK_RECEIPT routing/rendering semantics are unchanged;
  GRAB Combo-side rendering follows the contract above.
- Print failures still do not roll back orders.
- No automatic retry system is introduced.
- No database migration is added.
- Payment/refund, completeOrder semantics, Android Pad, Pad Direct worker, and order lifecycle are unchanged.

## Pad App Architecture PR 1

`doc/PAD_APP_ARCHITECTURE.md` defines the proposed independent Android Pad shell architecture. This is documentation only and does not change runtime behavior.

Key decisions:

- `Restaurant_System` remains the stable Web + Backend source of truth.
- A separate `restaurant-pad-app` should host the Android WebView / Capacitor shell.
- The Pad App should reuse the current React frontend build instead of rewriting POS UI.
- Backend remains responsible for orders, menu, auth, store workspace, owner multi-store access, print jobs, and receipt rendering.
- Android native code should execute local LAN ESC/POS printing through a Pad-local printer bridge.
- `PAD_DIRECT` printing mode creates and renders print jobs on the backend while the Pad claims, prints, and reports completion/failure locally.
- The Android WebView shell serves the bundled frontend from `https://restaurant-pad.local`; backend REST APIs under `/api/**` must allow that origin through CORS. WebSocket origin configuration alone does not cover login or other REST calls.
- Cloud servers must not directly connect to store-private `192.168.x.x` printers.
- Current `MOCK`, `REAL`, and `DISABLED` printing modes must remain available for local testing, Windows pilot, and operations.

The document also records the claim/lease anti-duplicate-print mechanism, device registration APIs, `print_jobs` / `store_devices` schema additions, Android native printing POC plan, environment configuration, risks, and follow-up PR sequence.

`docs/archive/legacy-root/PAD_APP_PR_PROMPTS.md` expands the follow-up work into PR2-PR8 execution prompts. It is a planning document only and does not implement Android, backend APIs, database migrations, frontend runtime changes, or printing behavior changes.

Pad App PR2 has added an independent `restaurant-pad-app/` skeleton with documentation and placeholder directories only. It does not add Android runtime files, install dependencies, load frontend assets, implement printing, or modify existing backend/frontend business behavior.

Pad App PR3 adds an independent Android WebView shell POC under `restaurant-pad-app/android`. It is isolated from the current Restaurant_System frontend/backend runtime. The shell serves bundled assets from Android assets, falls back to `index.html` for path-based routes, and stores a runtime API base URL in Android preferences. It does not implement printing, `PAD_DIRECT`, or print job integration.

Pad App PR4 adds a code-level native TCP printer test POC under `restaurant-pad-app/android`. It exposes `RestaurantPrinter.testConnection(...)` and `RestaurantPrinter.printRawTcp(...)` to a Pad-only test page. This POC sends raw bytes only, does not print restaurant orders, does not use `print_jobs`, and requires manual hardware QA with a real Android Pad and LAN ESC/POS printer.

Pad App PR5 adds backend/frontend recognition for `PAD_DIRECT` printing mode. In `PAD_DIRECT`, the backend creates `print_jobs`, resolves assignment/printer, renders `rendered_text_snapshot`, and leaves jobs `PENDING` for Android Pad local printing. The backend does not open TCP printer sockets in this mode. Existing `MOCK`, `REAL`, and `DISABLED` modes remain available.

Pad App PR6 adds backend device registration and Pad Direct print job APIs. Store devices are recorded in `store_devices`; the raw device token is returned only at registration and only a SHA-256 hash is stored. Pad clients authenticate with `X-Device-Id` and `X-Device-Token`, poll pending jobs for their store, claim a job with a lease, fetch the rendered/ESC-POS base64 payload, and report complete/fail/release. Claiming uses an atomic database update so only one Pad can own a `PENDING` job at a time; expired claims can be reclaimed.

Pad Direct JPA entities use camelCase Java properties mapped to snake_case database columns with `@Column(name = "...")`. Spring Data derived repository methods must reference Java property names such as `storeId`, `deviceTokenHash`, `claimedByDeviceId`, and `claimExpiresAt`, never database column names such as `store_id`.

Pad App PR7 surfaces the PR6 queue state in Print Center. `/admin/settings/printing` shows registered Pad Direct devices, last seen/app/platform status, job execution mode, claimed device id, claim lease expiration, printed device id, and whether a Pad Direct preview has an ESC/POS base64 payload.

Pad App PR11A adds a debug/local Web App URL mode to the Android shell. The shell can now load `http://{developer-lan-ip}:5173` directly for LAN production-preview testing, letting the frontend continue to use relative `/api` and `/ws` paths through the Vite preview proxy to backend `localhost:8080`. If no Web App URL is configured, the existing bundled assets mode at `https://restaurant-pad.local/index.html` remains available with the runtime API Base URL bridge. Debug builds allow local HTTP cleartext and WebView debugging; release/default assets mode still keeps cleartext disabled by default.

## Web POS Field Compatibility Fixes

- Submitted/preparing/ready order updates still require an `idempotency_key`, but the frontend now generates it through a compatibility helper instead of directly calling `crypto.randomUUID()`. The helper falls back to `crypto.getRandomValues()` and then a timestamp/random suffix for older iPad/Pad browsers on local HTTP pages.
- GRAB kitchen instructions keep `加上海青` as a full modifier name. Green onion/cilantro can still use the existing green-shortening rules, but bok choy must not be collapsed to `加青`.
- The shared frontend API client applies request timeouts and normalizes offline/network-timeout failures so long-running frontdesk/menu pages can recover after Android browser network suspension instead of leaving requests pending indefinitely.

## Phase 1 Store Access Backend Scope

Backend store scope is now based on explicit memberships instead of relying only on `users.store_id`.

- `organization_memberships` records which organizations a user belongs to and the user's organization-level role.
- `store_memberships` records which stores a user can access and the user's store-level role.
- `users.store_id` remains as a legacy/default store for compatibility and login token claims.
- `StoreAccessService` is the shared backend authority for store access checks.
- `ADMIN` remains the platform/legacy admin role and can access all stores.
- `OWNER` no longer bypasses store scope by role alone; an owner can access stores inside active `organization_memberships`.
- `MANAGER`, `FRONTDESK`, `HOT_KITCHEN`, `NOODLE_VIEW`, and `PASS` require active `store_memberships`.
- A legacy fallback allows `users.store_id` only when the user has no active organization or store memberships, so older local data can still boot before the seeder has filled memberships.
- Runtime seeding adds missing memberships for existing users and dev role switcher users, but it does not overwrite or delete existing membership records.
- Phase 1 QA tightened workspace listing to use the same fallback rule: `users.store_id` appears in workspaces only when the user has no active membership records.

New backend APIs:

- `GET /api/v1/me/workspaces`: returns accessible organizations, stores, and the user's default store.
- `GET /api/v1/stores/{storeId}/context`: returns store context only after `StoreAccessService` authorizes the current user for that store.

Phase 1 intentionally does not change frontend routes, does not add Store Switcher UI, and does not introduce `/stores/:storeId/...` workspace routes. Those are Phase 2 concerns.

## Phase 1 Add-Only Order Updates and Read-Only History

Submitted order editing now uses immutable old lines plus transactional update batches:

- `orders.current_revision` tracks the latest committed order revision.
- `order_update_batches` stores one revision per update and enforces unique `(order_id, revision)` and `(order_id, idempotency_key)` constraints.
- New update items store `order_items.added_revision` and `order_items.order_update_batch_id`.
- `POST /api/v1/orders/{orderId}/updates` performs batch creation, new item insertion, kitchen/frontdesk production task creation, inventory deduction, total recalculation, and revision update in one transaction.
- The order row is pessimistically locked while checking idempotency, so duplicate taps with the same key do not duplicate items or GRAB update jobs.
- Printing is registered after commit. A print failure cannot roll back the order update.
- `is_modified_after_submit` remains a UI/KDS indicator only; it is not used to select update ticket lines.
- GRAB update jobs use receipt type `GRAB_UPDATE`, retain `order_update_batch_id`, and render only items tagged with that exact batch.
- FRONTDESK update jobs use receipt type `FRONTDESK_RECEIPT_UPDATE`, retain `order_update_batch_id`, and render only items tagged with that exact batch.
- FRONTDESK update receipts are marked `UPDATED` / `Added items only`; legacy contexts calculate subtotal, tax, and total independently from the added batch lines. New Allô contexts freeze the added subtotal and rounded whole-order total difference, so successive receipts reconcile to the unchanged authoritative order amount (see the Allô receipt amount contract below).
- FRONTDESK receipts display combo side dishes under the combo main item, including combo side remove instructions such as `走花生`, so staff can pack takeout combo sides correctly.
- Order-level manual reprint renders the complete current order from persisted item/option snapshots and the captured historical rule revision when available. Print-job reprint instead copies the source job's nonblank `rendered_text_snapshot`; it does not add newly configured wording to an old ticket.

The occupied table card now exposes `Edit Order`, `Print`, and `Finish` in that order. Print choices come from `GET /api/v1/orders/{orderId}/print-options`; unavailable modules include a reason rather than being hardcoded in the client.

`/frontdesk/order` is now a read-only today-order history page. It has no checkout, split-bill, cash/payment, or completion controls. The first request loads up to 100 lightweight summaries from `/api/v1/frontdesk/orders/today`; details and print options are loaded only after selecting an order. The today endpoint treats an order as visible when any operational timestamp (`created_at`, `submitted_at`, `updated_at`, or `completed_at`) falls within the current local day, so a draft created earlier but submitted today still appears in frontdesk history. Summary construction batch-loads beverage rows for all listed order IDs, removing the prior per-order beverage query pattern.

Owner/admin pages use a single shared `OwnerAdminShell` from the application route layer. Individual admin content pages such as Menu Management, Dining Tables, Printing Settings, Staff Management, Audit Logs, Dashboard, and Reports must render only their page content and must not create a second Owner Console sidebar/header internally.
Audit Logs is available through `/admin/audit-logs`; `/admin/audit` is accepted as a compatibility alias and still renders inside the same single Owner Admin shell.

Database compatibility:

- Shared Staging/Production schema changes use reviewed Flyway migrations; JPA startup is not a substitute for a release migration. Existing update-batch tables and nullable revision columns are part of the baseline schema.
- Existing orders with null `current_revision` are interpreted as revision `1` and are assigned the next revision on their first update.
- Existing order items remain valid with null update batch fields and are treated as original/locked submitted items.

Takeout receipt copies remain assignment-driven through `printer_assignments.takeout_receipt_copies`. `FRONTDESK_RECEIPT` resolves one copy for dine-in regardless of configuration, and one or two copies for `pickup`/`takeout`; GRAB always resolves one copy.

## In-store Order Pricing Snapshots

`order_items.unit_price` (request `unit_price_snapshot`) is the captured base
price of one menu item before options. `order_item_options.quantity` is the
option count **per item/bowl**, not the count for the entire line:

```text
configured_unit = unit_price + sum(option.price_delta * option.quantity)
line_amount = configured_unit * order_item.quantity
subtotal_amount = sum(active order_item.line_amount)
```

Size, soup-base, Combo upgrade, selected Combo component deltas and Add-ons all
use the same formula. Their values come from the selected Store catalog quote:
Size/Combo policy projections, Store Combo configuration and canonical Store
Add-ons. Free selections, including canonical Removes, contribute zero. There
is no fixed Combo/Size price in the receipt renderer. `OrderServiceImpl` owns
persisted totals. Frontend `utils/orderPricing.ts` uses integer cents for the
same line preview and snapshot construction; `mapFrozenOrderItem` serializes
both initial submission and add-only Update from the captured base/option
snapshots, rather than reconstructing an Update from a later menu revision.

Existing local lines retain their captured quote across menu refresh and
IndexedDB recovery. Submission still enforces current Store identity,
availability, Add-on canonical-price validation and Remove eligibility; a
rejected queued payload is not silently repriced. Submitted old lines, historical
orders, reports and print snapshots are not recalculated/backfilled by this
repair. Kitchen Mirror/Uber financial snapshots keep their separate contract.

## Order Tax Policy

- The active order tax rate is `14.975%`.
- Backend order totals use `TaxCalculator`:
  - `backend/src/main/java/com/restaurant/system/common/pricing/TaxCalculator.java`
- Frontend order summary displays use the matching shared utility:
  - `frontend/src/utils/tax.ts`
- Tax is calculated from the full order subtotal and rounded once to cents with half-up style rounding.
- Example:
  - subtotal `$1.99`
  - tax `$0.30`
  - total `$2.29`
- The current schema has no dedicated tax column, so persisted orders store:
  - `orders.subtotal_amount`
  - `orders.total_amount = subtotal + rounded tax`
- `FRONTDESK_RECEIPT` derives the tax amount as `orders.total_amount - orders.subtotal_amount` and labels it as `Tax (14.975%)`.

## 1. Project Overview

### 1.1 Tech Stack

#### Backend
- Java 17
- Spring Boot 3.3.3
- Spring Web
- Spring Validation
- Spring Data JPA
- Spring JDBC
- MyBatis-Plus 3.5.7
- Spring WebSocket + STOMP

#### Database
- PostgreSQL
- Runtime driver: `org.postgresql:postgresql`
- JPA `ddl-auto` setting: `update`

#### Frontend
- React 19.2.0
- TypeScript 5.9.x
- Vite 7.1.x
- Tailwind CSS 4.1.x

#### Realtime
- Spring WebSocket
- STOMP broker with `/topic`
- WebSocket endpoint: `/ws`
- Frontdesk pickup / handoff board uses WebSocket subscription to serving-shelf updates
- Current noodle KDS frontend screen does not use WebSocket yet.
- Current noodle KDS frontend screen uses polling every 4 seconds.

### 1.2 Project Structure

```text
Restaurant_System/
├── AGENTS.md
├── README.md
├── SYSTEM_DOCUMENTATION.md
├── backend/
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/com/restaurant/system/
│       │   │   ├── analytics/
│       │   │   ├── common/
│       │   │   ├── inventory/
│       │   │   ├── kitchen/
│       │   │   ├── menu/
│       │   │   ├── order/
│       │   │   ├── production/
│       │   │   ├── station/
│       │   │   └── user/
│       │   └── resources/
│       └── test/
├── doc/
└── frontend/
    ├── package.json
    └── src/
        ├── components/
        ├── data/
        ├── features/
        ├── pages/
        ├── services/
        └── types/
```

### 1.3 Backend Modules Present in Code

- `analytics`
- `common`
- `inventory`
- `kitchen`
- `menu`
- `order`
- `production`
- `station`
- `user`

### 1.4 Frontend Status

- The frontend currently implements:
  - table selection screen
  - ordering page
  - item customization modal
  - pickup / handoff board
- In iPad landscape, frontdesk pages use a shared top-navbar workstation shell.
- The frontdesk entry page no longer uses a table search box in the main top bar.
- Takeout entry is started from a dedicated `Takeout / 外带` button on the main frontdesk page.
- Clicking that button now opens the same shared ordering page used by dine-in immediately in `pickup` mode.
- The frontend generates a temporary takeout pickup label automatically for that first entry.
- A customer name or phone number can be added later from inside the shared ordering page and is optional for walk-in takeout flow.
- The ordering page menu read layer is connected to the backend menu catalog API.
- Menu categories, menu items, and customization options are fetched from:
  - `GET /api/v1/menu/catalog?store_id=1`
  - request header `X-User-Id: 1`
- The ordering page order-edit layer is partially connected to backend order APIs.
- Current frontend order-edit behavior uses backend APIs for:
  - find/reuse editable order by table slot
  - create draft order
  - add draft item
  - update draft item
  - update draft item quantity
  - remove draft item
  - cancel draft order
- submit draft order
- Submit-order flow is now connected from the frontend ordering page.
- Owner Admin `Sales Report` now uses a split presentation rule:
  - the trend chart always keeps the full selected date range visually, including zero-sales dates
  - the `Daily Summary Table` hides rows where both sales and orders are `0`
  - if no non-zero days exist in the selected range, the table shows `No sales data for this period.`
- The `Sales Trend` chart now shows compact value labels only for non-zero bars:
  - examples: `$727`, `$2.0k`, `$65`
  - zero-value bars do not render `$0.00`
  - exact value and order count remain available through hover tooltip text
- The analytics layer now includes profit-oriented fields:
  - `menu_items.cost_per_item`
  - `sales_daily_summary.total_cost`
  - `sales_daily_summary.total_profit`
  - `sales_daily_summary.profit_margin`
  - `menu_item_sales_summary.total_cost`
  - `menu_item_sales_summary.total_profit`
- Profit values are derived only from analytics summary tables in reports:
  - item total cost = `quantity_sold * cost_per_item`
  - item total profit = `sales_amount - total_cost`
  - daily total profit = `net_sales - total_cost`
  - daily profit margin = `total_profit / net_sales`
- Owner Admin Reports now include `/admin/reports/profit`:
  - KPI cards for total sales, total cost, total profit, and profit margin
  - top profitable items
  - worst margin items
  - daily profit trend
  - profit by day table
- Profit analytics do not change POS, KDS, Frontdesk, or Platform Admin behavior.
- If `menu_items.cost_per_item` is missing or `0`, profit analytics will treat that item cost as `0` until restaurant cost data is maintained.
- Owner Admin now includes a menu maintenance module at `/admin/menu/items`.
- The owner menu management page uses existing database-driven configuration:
  - `menu_items`
  - `menu_categories`
  - `stations`
- The page displays and edits:
  - item name zh/en
  - category
  - station
  - `base_price`
  - `cost_per_item`
  - `is_active`
  - `is_sold_out`
- Menu item updates are saved through the existing admin platform API:
  - `GET /api/v1/admin/platform/menu/items?store_id=...`
  - `POST /api/v1/admin/platform/menu/items`
  - `PUT /api/v1/admin/platform/menu/items/{id}`
- `PlatformAdminServiceImpl.saveMenuItem(...)` now persists `cost_per_item`.
- The owner menu page now verifies save results by:
  - saving through the existing backend API
  - reloading menu items from `GET /api/v1/admin/platform/menu/items?store_id=...`
  - showing success only after persisted values match the saved form values
  - keeping the edit form open and showing an error if backend verification fails
- The owner menu page supports search and filters:
  - search by Chinese name
  - search by English name
  - search by SKU
  - filter by category
  - filter by station
  - filter by status: `All`, `Active`, `Inactive`, `Sold Out`, `Available`
- The owner menu page supports quick row-level toggles:
  - `Active / Inactive`
  - `Sold Out / Available`
  - each toggle saves to backend and refreshes the row from backend data
- The owner menu page shows an explicit rebuild warning when price or cost changes are saved:
  - `Price or cost changes affect future orders immediately. Historical profit reports require analytics rebuild.`
- The owner menu page includes a `Rebuild Analytics` action:
  - uses the existing backend API `POST /api/v1/admin/analytics/rebuild?date=YYYY-MM-DD&store_id=...`
  - currently rebuilds one selected summary date at a time

### 1.5 Table System

Dining Tables uses `is_active=false` as a soft-delete tombstone. Add defaults to
active; the UI has no Active checkbox/status column. Edit provides a red
**Delete Table / 删除桌台** action with a table-name confirmation. Both Admin and
Frontdesk list endpoints filter inactive tables. Normal saves cannot resurrect
a tombstone, and its name/code identities cannot be reused by Add or rename.
This prevents old raw table contexts from pointing to a recreated table without
changing `orders.table_no` or adding an order storage field.

Deletion holds the Store/table configuration locks and rejects unfinished
dine-in orders for the full table, A/B and legacy code aliases, including empty
drafts. Order entry, draft submission and header changes lock and revalidate the
table before writing. Historical table-display lookup still includes tombstones;
orders, sales and frozen print records are never deleted or rewritten.
Table names/codes reject outer whitespace on save; lock/occupancy guards recognize
legacy case and whitespace variants without rewriting order identities. Saves and
deletes publish `dining_table.changed` after commit on the existing Store Frontdesk
topic, triggering a prompt table-list refresh on other Pads.
Frontdesk does not use cached table configuration as permission: opening or
restoring a dining menu and manual submission require a fresh active context.
When the server cannot confirm it, local drafts/outbox are retained but that
context cannot enter ordering. Existing automatic idempotent replay is preserved.

Each dining table persists its own `split_label_mode`: `LEFT_RIGHT` (default)
or `INSIDE_OUTSIDE`. Dining Tables Add/Edit exposes **Split Label / 拆桌命名方式**
when Table Config is Split. The existing endpoints save and reload this field;
omitting it on an old client preserves an existing value. V39 adds only this
column with a non-null default and a two-value check; all pre-existing table
codes, names, capacity, areas, sort order, configuration and order identities stay intact.

The raw slot/order identity remains `<table_name>-A` / `<table_name>-B`.
`DiningTableDisplayService` and the frontend `tableDisplay` helper project the
configured name for display: LEFT_RIGHT preserves `1-左` / `1-右`, INSIDE_OUTSIDE
shows `1里` / `1外`. Exact literal table names take precedence; independent single
tables named `13里` and `13外` stay separate. Duplicate table codes are supported;
mode resolution uses Store plus exact table name, never an arbitrary code match.
Frontdesk cards, ordering/edit/update summaries and order center/history share
these display values; `table_display_name` is additive to order DTOs and never
replaces `table_no` in routes, drafts, offline keys, requests, filters or occupancy.
Display-only table configuration reuses the existing account/Organization/Store
workspace snapshot cache; unknown offline configuration falls back to the legacy display.

Changing a mode is rejected while any non-completed/non-cancelled dine-in order
(including empty drafts, full table, A/B and legacy code aliases) occupies the
table. Scoped table row locks serialize mode changes with new draft/submission
and draft-header context changes. Orders retain independent A/B identity through
Update and Finish. A completed order's display field is a current configuration
projection; its raw stored identity and frozen receipt text are not rewritten.
New six-type dine-in receipts use the same backend display and preserve leftmost
LARGE table text, inline UPDATE and exactly one extra nominal 16mm top feed.
Takeout and existing frozen PrintJobs are unchanged. See
[split-label release evidence](docs/SPLIT_TABLE_LABEL_MODE_20261024.md).
Promotion compares bind mounts by their complete source/target/options independent
of Docker array order; a bounded same-artifact retry retains the original migration
and failed-release evidence and requires the existing V39 ledger to stay unchanged.

Current frontend table behavior in code:

- Table rendering is configuration-driven per table.
- Each table has a configuration field:
  - `split_supported`
  - `single_only`
- Each table also has a separate runtime occupancy field:
  - `empty`
  - `full`
  - `split`
- Each rendered card represents one order slot.
- The UI is flat. There is no parent-child nesting between `T1` and `T1-A` / `T1-B`.
- Valid rendered slot labels are:
  - `T1` for full-table mode
  - `T1-A`
  - `T1-B`
- Rendering rules in current code:
  - `single_only` + `empty` -> render only `T1` with `Start order`
  - `single_only` + `full` -> render only `T1` with `Edit order`
  - `split_supported` + `empty` -> render only `T1` with `Left`, `Right`, and `Full` entry buttons
  - split table -> render `T1-A` and `T1-B`
  - full-table order -> render only `T1`
- `T1` is never rendered together with `T1-A` or `T1-B`.
- Empty split slots render `Start order`.
- Occupied slots render `Edit order`.
- Empty table entry actions behave like this:
  - on `split_supported` tables:
    - `Left` -> local mock state becomes split mode with `T1-A` occupied
    - `Right` -> local mock state becomes split mode with `T1-B` occupied
    - `Full` -> local mock state becomes full-table mode with `T1` occupied
  - on `single_only` tables:
    - `Start order` -> local mock state becomes full-table mode with `T1` occupied
- The local table-state hook also contains `endOrder(tableLabel, target)` so slot release logic exists in code for:
  - ending `T1-A`
  - ending `T1-B`
  - ending full-table `T1`
- Start/edit actions open the ordering page.
- The table board derives occupancy from backend active orders only, using table config only as the base shape.
- The board does not preserve local occupied/split state after finish or cancel.
- Active occupancy is read through:
  - `GET /api/v1/frontdesk/orders?store_id=1&status=draft&status=submitted&status=preparing&status=ready`
- Outside iPad landscape mode, the frontdesk table board sidebar is collapsible:
  - expanded: icon + label navigation
  - collapsed: icon-only rail
- The frontend now has a dedicated `iPad landscape workstation` layout mode across frontdesk pages:
  - activated by client viewport detection for landscape widths roughly in the iPad range
  - uses a shared top-navbar shell instead of the left sidebar shell
  - table board uses a denser 4-column layout on smaller iPads
  - table board expands to 5 columns on larger iPad landscape widths when space allows
  - compacts the top bar, legend row, and table cards to maximize one-screen table visibility
  - ordering page keeps the existing 3-column workflow under the same shared top navbar
- Operational pages outside frontdesk also use the same compact iPad-landscape density rule:
  - reduced header and card padding
  - tighter grid gaps
  - more content visible per screen while keeping touch-safe controls
- In this compact mode, split-table entry actions use a denser layout:
  - `Left` and `Right` on the first row
  - `Full table` on the second row
- If the backend reports an active order on a slot, the slot is rendered as occupied/editable even if the local mock seed was empty.
- Empty draft orders with zero active items are excluded from the frontdesk active board and do not keep a table or split seat occupied.
- Occupied/editable slots with a real backend `order_id` also render a `Finish` button below `Edit order`.
- `Finish` is the normal frontdesk completion flow, not cancellation.
- `Finish` is shown only for active editable orders in status:
  - `submitted`
  - `preparing`
  - `ready`
- Draft-only placeholder orders do not show `Finish`.
- Clicking `Finish` shows a confirmation dialog, then calls:
  - `POST /api/v1/orders/{id}/complete`
- After a successful complete response, the table board refreshes backend occupancy and the slot returns to available when no other active order remains on that slot.
- For split tables, finishing `T1-A` only frees `T1-A`; `T1-B` remains occupied if it still has its own active order. When both sides are completed, the table is fully available again.
- The frontend performs a short follow-up refresh sequence after `Finish` so split tables collapse back automatically once the backend active-order board reflects the completion.
- On split-supported tables, each `Finish` also performs an explicit same-table check:
  - if the other seat still has an active order, keep split view
  - if neither seat has an active order, collapse back to the main available table immediately
- Frontend draft initialization also de-duplicates concurrent `ensureEditableOrder(slotLabel)` calls for the same slot so React development double-mount behavior does not create duplicate empty draft orders.

## 2. Backend Architecture (Spring Boot)

### 2.1 Application Entry and Shared Infrastructure

#### Main Application
- `backend/src/main/java/com/restaurant/system/RestaurantSystemApplication.java`

#### Shared Backend Components
- `common/config/MybatisPlusConfig.java`
- `common/config/RuntimeDataSeeder.java`
  - controlled by:
    - `app.seed.runtime-enabled`
    - `app.seed.force-overwrite`
  - default mode is missing-data supplement only
- `common/config/WebSocketConfig.java`
- `common/response/ApiResponse.java`
- `common/exception/BusinessException.java`
- `common/exception/GlobalExceptionHandler.java`
- `common/auth/*`
- `common/realtime/*`

### 2.2 Controller List

#### Order Module
- `OrderController`
- `FrontdeskOrderController`
- `FrontdeskBeverageController`

#### Kitchen Module
- `KitchenController`
- `KdsController`

#### Analytics Module
- `AnalyticsAdminController`

#### Placeholder / Health Controllers
- `InventoryController`
- `StationController`
- `UserController`

#### Menu Controller
- `MenuController`

### 2.3 API Endpoints Overview

All normal API responses use this wrapper:

```json
{
  "success": true,
  "message": "string or null",
  "data": {}
}
```

Validation and business errors use the same wrapper with `success = false`.

### 2.4 Detailed Controllers and Endpoints

#### OrderController

Base path: `/api/v1/orders`

##### POST /api/v1/orders
- Method: `POST`
- Auth capability: `order:create`
- Request body DTO: `CreateOrderRequest`
- Response type: `ApiResponse<OrderResponse>`
- Current backend behavior: if the same table or pickup slot already has an editable order in status `draft`, `submitted`, or `preparing`, this endpoint returns that existing order instead of creating a duplicate draft.

Request DTO structure:

```json
{
  "store_id": 0,
  "created_by": 0,
  "order_type": "string",
  "table_no": "string or null",
  "pickup_no": "string or null",
  "items": [
    {
      "menu_item_id": 0,
      "quantity": 1,
      "combo_group_no": 0,
      "combo_role": "string",
      "notes": "string or null",
      "options": [
        {
          "option_id": 0,
          "quantity": 1
        }
      ]
    }
  ]
}
```

##### GET /api/v1/orders/{id}
- Method: `GET`
- Auth capability: `order:view_detail`
- Request body: `NONE`
- Response type: `ApiResponse<OrderResponse>`

##### GET /api/v1/orders/draft-open
- Method: `GET`
- Auth capability: `order:create`
- Query params:
  - `store_id` required
  - `table_no` optional
  - `pickup_no` optional
- Request body: `NONE`
- Response type: `ApiResponse<OrderResponse | null>`

##### GET /api/v1/orders/open-editable
- Method: `GET`
- Auth capability: `order:view_detail`
- Query params:
  - `store_id` required
  - `table_no` optional
  - `pickup_no` optional
- Request body: `NONE`
- Response type: `ApiResponse<OrderResponse | null>`

##### PUT /api/v1/orders/{id}/draft-header
- Method: `PUT`
- Auth capability: `order:edit_draft` or `order:modify_submitted`
- Request body DTO: `UpdateDraftOrderHeaderRequest`
- Response type: `ApiResponse<OrderResponse>`

Request DTO structure:

```json
{
  "order_type": "string or null",
  "table_no": "string or null",
  "pickup_no": "string or null"
}
```

##### POST /api/v1/orders/{id}/items
- Method: `POST`
- Auth capability: `order:edit_draft` or `order:modify_submitted`
- Request body DTO: `CreateOrderItemRequest`
- Response type: `ApiResponse<OrderResponse>`

##### PUT /api/v1/orders/{id}/items/{itemId}/quantity
- Method: `PUT`
- Auth capability: `order:edit_draft` or `order:modify_submitted`
- Request body DTO: `UpdateDraftOrderItemQuantityRequest`
- Response type: `ApiResponse<OrderResponse>`

Request DTO structure:

```json
{
  "quantity": 1
}
```

##### PUT /api/v1/orders/{id}/items/{itemId}
- Method: `PUT`
- Auth capability: `order:edit_draft` or `order:modify_submitted`
- Request body DTO: `UpdateDraftOrderItemRequest`
- Response type: `ApiResponse<OrderResponse>`

Request DTO structure:

```json
{
  "quantity": 1,
  "combo_group_no": 0,
  "combo_role": "string",
  "notes": "string or null",
  "options": [
    {
      "option_id": 0,
      "quantity": 1
    }
  ]
}
```

##### DELETE /api/v1/orders/{id}/items/{itemId}
- Method: `DELETE`
- Auth capability: `order:edit_draft` or `order:modify_submitted`
- Request body: `NONE`
- Response type: `ApiResponse<OrderResponse>`

##### POST /api/v1/orders/{id}/submit
- Method: `POST`
- Auth capability: `order:submit`
- Request body: `NONE`
- Response type: `ApiResponse<OrderResponse>`

##### GET /api/v1/orders/active
- Method: `GET`
- Auth capability: `order:view_active`
- Query params:
  - `store_id` required
  - `status` optional, repeated list
  - `order_type` optional
  - `sort_by` optional
- Response type: `ApiResponse<List<OrderResponse>>`

##### POST /api/v1/orders/{id}/complete
- Method: `POST`
- Auth capability: `order:complete`
- Request body: `NONE`
- Response type: `ApiResponse<OrderResponse>`

##### POST /api/v1/orders/{id}/cancel
- Method: `POST`
- Auth capability: `order:cancel`
- Request body: `NONE`
- Response type: `ApiResponse<OrderResponse>`

#### FrontdeskOrderController

Base path: `/api/v1/frontdesk/orders`

##### GET /api/v1/frontdesk/orders
- Method: `GET`
- Auth capability: `order:view_active`
- Query params:
  - `store_id` required
  - `status` optional list
  - `order_type` optional
  - `table_no` optional
  - `pickup_no` optional
  - `keyword` optional
- Response type: `ApiResponse<List<FrontdeskOrderBoardResponse>>`

##### GET /api/v1/frontdesk/orders/history
- Method: `GET`
- Auth capability: `order:view_history`
- Query params:
  - `store_id` required
  - `status` optional list
  - `order_type` optional
  - `table_no` optional
  - `pickup_no` optional
  - `keyword` optional
  - `limit` optional
- Response type: `ApiResponse<List<FrontdeskOrderBoardResponse>>`
- Sorting behavior:
  - completed orders sort by `completed_at` descending
  - cancelled orders sort by `updated_at` descending
  - ties break by `order_id` descending

#### FrontdeskBeverageController

Base path: `/api/v1/frontdesk/beverages`

##### GET /api/v1/frontdesk/beverages
- Method: `GET`
- Auth capability: `beverage:view_board`
- Query params:
  - `store_id` required
  - `status` optional list
- Response type: `ApiResponse<List<FrontdeskBeverageItemResponse>>`

##### POST /api/v1/frontdesk/beverages/{orderItemId}/start
- Method: `POST`
- Auth capability: `beverage:start`
- Request body: `NONE`
- Response type: `ApiResponse<FrontdeskBeverageItemResponse>`

##### POST /api/v1/frontdesk/beverages/{orderItemId}/ready
- Method: `POST`
- Auth capability: `beverage:ready`
- Request body: `NONE`
- Response type: `ApiResponse<FrontdeskBeverageItemResponse>`

##### POST /api/v1/frontdesk/beverages/{orderItemId}/served
- Method: `POST`
- Auth capability: `beverage:served`
- Request body: `NONE`
- Response type: `ApiResponse<FrontdeskBeverageItemResponse>`

##### POST /api/v1/frontdesk/beverages/{orderItemId}/cancel
- Method: `POST`
- Auth capability: `beverage:cancel`
- Request body: `NONE`
- Response type: `ApiResponse<FrontdeskBeverageItemResponse>`

#### KitchenController

Base path: `/api/v1/kitchen-tasks`

##### GET /api/v1/kitchen-tasks/health
- Method: `GET`
- Auth: `NONE`
- Request body: `NONE`
- Response type: `ApiResponse<String>`

##### GET /api/v1/kitchen-tasks
- Method: `GET`
- Auth capability: `kds:hot:view`
- Query params:
  - `store_id` required
  - `station_code` optional
- Response type: `ApiResponse<List<KitchenTaskResponse>>`

##### POST /api/v1/kitchen-tasks/{id}/start
- Method: `POST`
- Auth capability: `kds:hot:start`
- Request body: `NONE`
- Response type: `ApiResponse<KitchenTaskResponse>`

##### POST /api/v1/kitchen-tasks/{id}/ready-for-pickup
- Method: `POST`
- Auth capability: `kds:hot:ready_for_pickup` or `kds:pass:ready_for_pickup`
- Request body: `NONE`
- Response type: `ApiResponse<KitchenTaskResponse>`

##### POST /api/v1/kitchen-tasks/{id}/served
- Method: `POST`
- Auth capability: `shelf:served`
- Request body: `NONE`
- Response type: `ApiResponse<KitchenTaskResponse>`

##### POST /api/v1/kitchen-tasks/{id}/complete
- Method: `POST`
- Auth capability: `kds:hot:ready_for_pickup` or `kds:pass:ready_for_pickup`
- Request body: `NONE`
- Response type: `ApiResponse<KitchenTaskResponse>`
- Note: in code this is an alias to `ready-for-pickup`

#### KdsController

Base path: `/api/v1/kds`

##### GET /api/v1/kds/noodle-display
- Method: `GET`
- Auth capability: `kds:noodle:view`
- Query params:
  - `store_id` required
  - `limit` optional
- Response type: `ApiResponse<List<KdsTaskDisplayResponse>>`

##### GET /api/v1/kds/hot-kitchen
- Method: `GET`
- Auth capability: `kds:hot:view`
- Query params:
  - `store_id` required
- Response type: `ApiResponse<List<KdsTaskDisplayResponse>>`

##### GET /api/v1/kds/pass
- Method: `GET`
- Auth capability: `kds:pass:view`
- Query params:
  - `store_id` required
- Response type: `ApiResponse<List<KdsOrderGroupResponse>>`

##### GET /api/v1/kds/frontdesk-beverages
- Method: `GET`
- Auth capability: `beverage:view_board`
- Query params:
  - `store_id` required
- Response type: `ApiResponse<List<FrontdeskBeverageOrderResponse>>`

##### GET /api/v1/kds/serving-shelf
- Method: `GET`
- Auth capability: `shelf:view`
- Query params:
  - `store_id` required
- Response type: `ApiResponse<List<ServingShelfItemResponse>>`
- Current backend behavior:
  - returns serving-shelf rows for kitchen tasks already marked `ready_for_pickup`
  - excludes orders whose `order_type = delivery`
  - enriches each row with:
    - `order_item_id`
    - `order_type`
    - `category_code_snapshot`

##### GET /api/v1/kds/history
- Method: `GET`
- Auth capability: `kds:hot:view` or `kds:pass:view`
- Query params:
  - `store_id` required
  - `limit` optional
  - `station_code` optional
- Response type: `ApiResponse<List<KdsOrderGroupResponse>>`

#### Health Controllers

##### GET /api/v1/inventory/health
##### GET /api/v1/menu/health
##### GET /api/v1/stations/health
##### GET /api/v1/users/health

All four:
- Method: `GET`
- Request body: `NONE`
- Response type: `ApiResponse<String>`

#### Menu Controller

##### GET /api/v1/menu/catalog
- Method: `GET`
- Auth capability: `order:create`
- Query params:
  - `store_id` required
- Response type: `ApiResponse<MenuCatalogResponse>`

### 2.5 Service Layer Overview

#### OrderService / OrderServiceImpl

Implemented responsibilities in current code:
- Create draft order
- Read order detail
- Edit draft order header and items
- Modify submitted/preparing/ready orders with restrictions
- Submit order
- Generate kitchen tasks on submit
- Generate frontdesk beverage operational records on submit
- Deduct inventory on submit
- Create inventory transaction records
- Complete order
- Cancel order
- Query active orders
- Query frontdesk order board and history
- Publish realtime events

#### FrontdeskBeverageService / FrontdeskBeverageServiceImpl

Implemented responsibilities:
- Beverage board query
- Start beverage preparation
- Mark beverage ready
- Mark beverage served
- Cancel beverage item
- Publish realtime events

#### KitchenService / KitchenServiceImpl

Implemented responsibilities:
- Query kitchen tasks
- Start task
- Mark task ready for pickup
- Mark task served
- Alias complete -> ready for pickup
- Auto-update order to `ready` when all kitchen-required tasks are at least `ready_for_pickup` or `served`
- Publish realtime events

#### KdsService / KdsServiceImpl

Implemented responsibilities:
- Noodle display query
- Hot kitchen screen query
- Pass screen query
- Frontdesk beverage view query
- Serving shelf query
- KDS history query
- Serving shelf query now enriches rows with order item id, order type, and category snapshot for frontdesk pickup display
- Serving shelf query excludes `delivery` orders from pickup/handoff reads

#### MenuService / MenuServiceImpl

Implemented responsibilities:
- Read store-scoped active menu catalog
- Return categories with nested active items
- Return nested active item options

#### InventoryService / StationService / UserService

Current code status:
- Interfaces exist
- Business implementations are `UNKNOWN`
- Corresponding controllers currently expose health endpoints only

### 2.6 Entity Models

The following entity classes exist in code and map to database tables:

- `Store` -> `stores`
- `Role` -> `roles`
- `User` -> `users`
- `UserStation` -> `user_stations`
- `MenuCategory` -> `menu_categories`
- `MenuItem` -> `menu_items`
- `MenuItemOption` -> `menu_item_options`
- `MenuItemBom` -> `menu_item_bom`
- `MenuItemOptionBom` -> `menu_item_option_bom`
- `Order` -> `orders`
- `OrderItem` -> `order_items`
- `OrderItemOption` -> `order_item_options`
- `FrontdeskBeverageItem` -> `frontdesk_beverage_items`
- `KitchenTask` -> `kitchen_tasks`
- `ProductionTask` -> `production_tasks`
- `InventoryItem` -> `inventory_items`
- `InventoryTransaction` -> `inventory_transactions`
- `PrepRecipe` -> `prep_recipes`
- `PrepRecipeDetail` -> `prep_recipe_details`
- `Station` -> `stations`
- `DiningTable` -> `dining_tables`

## 3. API Specification

This section describes the current API surface based on controller code and DTOs only.

### 3.1 Order APIs

#### POST /api/v1/orders

Request:

```json
{
  "store_id": 1,
  "created_by": 1,
  "order_type": "dine_in",
  "table_no": "T1-L",
  "pickup_no": null,
  "items": [
    {
      "menu_item_id": 100,
      "quantity": 2,
      "combo_group_no": null,
      "combo_role": "standalone",
      "notes": "less spicy",
      "options": [
        {
          "option_id": 1000,
          "quantity": 1
        }
      ]
    }
  ]
}
```

Response:

```json
{
  "success": true,
  "message": "Order created in draft status",
  "data": {
    "id": 1,
    "order_no": "string",
    "status": "draft",
    "store_id": 1,
    "created_by": 1,
    "order_type": "dine_in",
    "table_no": "T1-L",
    "pickup_no": null,
    "subtotal_amount": 0,
    "discount_amount": 0,
    "total_amount": 0,
    "submitted_at": null,
    "ready_at": null,
    "completed_at": null,
    "created_at": "timestamp",
    "updated_at": "timestamp",
    "is_modified_after_submit": false,
    "modified_after_submit_at": null,
    "modified_after_submit_by": null,
    "items": [],
    "beverage_items": [],
    "kitchen_items": []
  }
}
```

### 3.6 Menu APIs

#### GET /api/v1/menu/health

Request:

```json
{}
```

Response:

```json
{
  "success": true,
  "message": "OK",
  "data": "menu module ready"
}
```

#### GET /api/v1/menu/catalog?store_id=1

Request:

```json
{}
```

Response:

```json
{
  "success": true,
  "message": "OK",
  "data": {
    "store_id": 1,
    "categories": [
      {
        "id": 1,
        "code": "SOUP_NOODLE",
        "name_zh": "汤面",
        "name_en": "Soup Noodle",
        "sort_order": 1,
        "items": [
          {
            "id": 1,
            "category_id": 1,
            "station_id": 1,
            "name_zh": "经典牛肉面",
            "name_en": "Traditional Beef Noodle",
            "sku": "traditional_beef_noodle",
            "item_type": "menu_item",
            "base_price": 12.50,
            "is_sold_out": false,
            "options": [
              {
                "id": 1,
                "option_type": "size",
                "name_zh": "标准份",
                "name_en": "Regular",
                "price_delta": 0.00
              }
            ]
          }
        ]
      }
    ]
  }
}
```

Current runtime menu seed verified against the live backend on 2026-04-03:
- `SOUP_NOODLE / 汤面`
  - `traditional_beef_noodle / 传统牛肉面`
  - `braised_beef_tendon_noodle / 红烧牛筋面`
  - `pickled_vegetable_beef_noodle / 酸菜牛肉面`
  - `vegetable_noodle / 蔬菜面`
- `FRIED_NOODLE / 炒面`
  - `beef_chow_mein / 牛肉炒面`
  - `chicken_chow_mein / 鸡肉炒面`
  - `tomato_chow_mein / 番茄炒面`
  - `vegetable_chow_mein / 素菜炒面`
- `DRY_NOODLE / 拌面`
  - `cold_noodle_shredded_chicken / 鸡丝凉面`
  - `zha_jiang_noodle / 炸酱面`
  - `dan_dan_noodle / 担担面`
- `SIDE / 小菜`
  - `cucumber_salad / 拌黄瓜`
  - `edamame / 毛豆`
  - `shredded_potato / 土豆丝`
  - `braised_beef_shank_salad / 拌牛展`
- `FRIED / 炸物`
  - `fried_spring_rolls / 炸春卷`
  - `tempura_shrimp / 炸虾`
  - `fried_steamed_buns / 炸馒头`
  - `fried_wontons / 炸馄饨`
- `DRINK / 饮品`
  - `coke / 可乐`
  - `diet_coke / 健怡可乐`
  - `chinese_herbal_tea / 王老吉`
  - `ice_tea / 冰红茶`
  - `shochu / 烧酒`
  - `sake / 清酒`
  - `tsingtao_beer / 青岛啤酒`

Current option behavior in runtime seed:
- all noodle items expose an optional combo path using add-on options:
  - `套餐`
  - combo egg: `套餐卤蛋` or `套餐煎蛋`
  - combo side: `套餐毛豆`, `套餐土豆丝`, `套餐拌黄瓜`
- when the frontend user enables combo but does not manually change the combo egg or combo side dropdowns, the frontend now still submits the default combo egg and default combo side option IDs with the same order item
- `加香菜` and `加葱` are currently seeded as zero-price add-ons and are intended to behave as one-tap garnish toggles rather than quantity-priced extras
- soup noodles and `担担面` default to noodle type `三细`
- `炸酱面` and `鸡丝凉面` default to noodle type `韭叶`
- spicy level order is:
  - `不辣`
  - `少辣`
  - `正常辣`
  - `加辣`
- `vegetable_noodle` exposes required `soup_base` choices:
  - `素汤`
  - `肉汤`

#### GET /api/v1/orders/{id}

Request:

```json
{}
```

Response:

```json
{
  "success": true,
  "message": null,
  "data": {
    "id": 1,
    "order_no": "string",
    "status": "string",
    "store_id": 1,
    "created_by": 1,
    "order_type": "string",
    "table_no": "string or null",
    "pickup_no": "string or null",
    "subtotal_amount": 0,
    "discount_amount": 0,
    "total_amount": 0,
    "submitted_at": "timestamp or null",
    "ready_at": "timestamp or null",
    "completed_at": "timestamp or null",
    "created_at": "timestamp",
    "updated_at": "timestamp",
    "is_modified_after_submit": false,
    "modified_after_submit_at": "timestamp or null",
    "modified_after_submit_by": 0,
    "items": [
      {
        "id": 1,
        "menu_item_id": 100,
        "category_code_snapshot": "string or null",
        "item_name_snapshot_zh": "string",
        "item_name_snapshot_en": "string or null",
        "quantity": 1,
        "unit_price": 0,
        "line_amount": 0,
        "combo_group_no": 1,
        "combo_role": "standalone",
        "notes": "string or null",
        "is_modified_after_submit": false,
        "modified_after_submit_at": "timestamp or null",
        "requires_kitchen_task": true,
        "is_beverage_item": false,
        "is_kitchen_related_item": true,
        "station_code": "NOODLE",
        "task_status": "pending",
        "started_at": "timestamp or null",
        "ready_for_pickup_at": "timestamp or null",
        "served_at": "timestamp or null",
        "beverage_status": "string or null",
        "beverage_special_instructions_snapshot": "string or null",
        "beverage_started_at": "timestamp or null",
        "beverage_ready_at": "timestamp or null",
        "beverage_served_at": "timestamp or null",
        "beverage_cancelled_at": "timestamp or null",
        "options": [
          {
            "id": 1,
            "option_id": 1000,
            "option_type_snapshot": "size",
            "option_name_snapshot_zh": "大份",
            "option_name_snapshot_en": "Large",
            "price_delta": 0,
            "quantity": 1
          }
        ]
      }
    ],
    "beverage_items": [],
    "kitchen_items": []
  }
}
```

#### PUT /api/v1/orders/{id}/draft-header

Request:

```json
{
  "order_type": "pickup",
  "table_no": null,
  "pickup_no": "P-001"
}
```

Response:

```json
{
  "success": true,
  "message": "Draft order header updated",
  "data": {}
}
```

#### POST /api/v1/orders/{id}/items

Request:

```json
{
  "menu_item_id": 100,
  "quantity": 1,
  "combo_group_no": null,
  "combo_role": "standalone",
  "notes": "no cilantro",
  "options": [
    {
      "option_id": 1000,
      "quantity": 1
    }
  ]
}
```

Response:

```json
{
  "success": true,
  "message": "Draft order item added",
  "data": {}
}
```

#### PUT /api/v1/orders/{id}/items/{itemId}/quantity

Request:

```json
{
  "quantity": 3
}
```

Response:

```json
{
  "success": true,
  "message": "Draft order item quantity updated",
  "data": {}
}
```

#### PUT /api/v1/orders/{id}/items/{itemId}

Request:

```json
{
  "quantity": 2,
  "combo_group_no": null,
  "combo_role": "standalone",
  "notes": "extra spicy",
  "options": [
    {
      "option_id": 1000,
      "quantity": 1
    }
  ]
}
```

Response:

```json
{
  "success": true,
  "message": "Draft order item updated",
  "data": {}
}
```

#### DELETE /api/v1/orders/{id}/items/{itemId}

Request:

```json
{}
```

Response:

```json
{
  "success": true,
  "message": "Draft order item removed",
  "data": {}
}
```

#### POST /api/v1/orders/{id}/submit

Request:

```json
{}
```

Response:

```json
{
  "success": true,
  "message": "Order submitted and moved to preparing after kitchen task and inventory processing",
  "data": {}
}
```

#### GET /api/v1/orders/active

Request:

```json
{
  "store_id": 1,
  "status": ["submitted", "preparing", "ready"],
  "order_type": "dine_in",
  "sort_by": "updated_at"
}
```

Response:

```json
{
  "success": true,
  "message": null,
  "data": []
}
```

#### POST /api/v1/orders/{id}/complete

Request:

```json
{}
```

Response:

```json
{
  "success": true,
  "message": "Order completed",
  "data": {}
}
```

#### POST /api/v1/orders/{id}/cancel

Request:

```json
{}
```

Response:

```json
{
  "success": true,
  "message": "Order cancelled",
  "data": {}
}
```

### 3.2 Frontdesk Order Board APIs

#### GET /api/v1/frontdesk/orders

Request:

```json
{
  "store_id": 1,
  "status": ["submitted", "preparing", "ready"],
  "order_type": "dine_in",
  "table_no": "T1",
  "pickup_no": null,
  "keyword": "ORD"
}
```

Response item shape:

```json
{
  "order_id": 1,
  "order_no": "string",
  "order_type": "string",
  "table_no": "string or null",
  "pickup_no": "string or null",
  "order_status": "string",
  "is_modified_after_submit": false,
  "modified_after_submit_at": "timestamp or null",
  "submitted_at": "timestamp or null",
  "updated_at": "timestamp",
  "total_item_count": 0,
  "ready_item_count": 0,
  "beverage_pending_count": 0,
  "kitchen_pending_count": 0
}
```

#### GET /api/v1/frontdesk/orders/history

Request:

```json
{
  "store_id": 1,
  "status": ["completed", "cancelled"],
  "order_type": "dine_in",
  "table_no": null,
  "pickup_no": null,
  "keyword": "ORD",
  "limit": 20
}
```

Response:

```json
{
  "success": true,
  "message": null,
  "data": []
}
```

### 3.3 Frontdesk Beverage APIs

#### GET /api/v1/frontdesk/beverages

Request:

```json
{
  "store_id": 1,
  "status": ["pending", "preparing", "ready"]
}
```

Response item shape:

```json
{
  "beverage_item_id": 1,
  "order_id": 1,
  "order_no": "string",
  "table_no": "string or null",
  "pickup_no": "string or null",
  "order_type": "string",
  "order_item_id": 1,
  "item_name_snapshot_zh": "string",
  "item_name_snapshot_en": "string or null",
  "quantity": 1,
  "special_instructions_snapshot": "string or null",
  "beverage_status": "pending",
  "created_at": "timestamp",
  "submitted_at": "timestamp or null",
  "updated_at": "timestamp",
  "started_at": "timestamp or null",
  "ready_at": "timestamp or null",
  "served_at": "timestamp or null",
  "cancelled_at": "timestamp or null"
}
```

#### POST /api/v1/frontdesk/beverages/{orderItemId}/start
#### POST /api/v1/frontdesk/beverages/{orderItemId}/ready
#### POST /api/v1/frontdesk/beverages/{orderItemId}/served
#### POST /api/v1/frontdesk/beverages/{orderItemId}/cancel

All four:

Request:

```json
{}
```

Response:

```json
{
  "success": true,
  "message": "string",
  "data": {}
}
```

### 3.4 Kitchen APIs

#### GET /api/v1/kitchen-tasks

Request:

```json
{
  "store_id": 1,
  "station_code": "WOK"
}
```

Response item shape:

```json
{
  "id": 1,
  "order_id": 1,
  "order_item_id": 1,
  "store_id": 1,
  "station_code": "WOK",
  "item_name_snapshot_zh": "string",
  "item_name_snapshot_en": "string or null",
  "quantity": 1,
  "special_instructions_snapshot": "string or null",
  "status": "pending",
  "priority": 0,
  "created_at": "timestamp",
  "started_at": "timestamp or null",
  "completed_at": "timestamp or null",
  "served_at": "timestamp or null",
  "cancelled_at": "timestamp or null"
}
```

#### POST /api/v1/kitchen-tasks/{id}/start
#### POST /api/v1/kitchen-tasks/{id}/ready-for-pickup
#### POST /api/v1/kitchen-tasks/{id}/served
#### POST /api/v1/kitchen-tasks/{id}/complete

All four:

Request:

```json
{}
```

Response:

```json
{
  "success": true,
  "message": "string",
  "data": {}
}
```

### 3.5 KDS Read APIs

#### GET /api/v1/kds/noodle-display

Current backend behavior:
- Despite the endpoint name, this endpoint currently powers the assembling/prep KDS screen.
- It returns visible task rows from the combined assembling station group:
  - `NOODLE`
  - `WOK`
  - `COLD`
  - `DEEPFRIED`
- In the frontend these are rendered as logical sections:
  - `NOODLE`
  - `WOK`
  - `SIDE`
  - `FRIED`
- The backend now writes concise Chinese kitchen shorthand into the task snapshot fields used by this endpoint:
  - `item_name_snapshot_zh`
  - `special_instructions_snapshot`
- Runtime-verified examples:
  - soup noodle: `中（s） | 走香 +蛋 +土豆`
  - wok noodle: `（s） | +煎`
  - braised beef tendon noodle: `中红`
  - pickled vegetable beef noodle: `中酸`
  - large vegetable noodle default broth shorthand: `大素`
  - large vegetable noodle with meat broth: `大素（肉汤）`
  - side dish with remove-only modifiers: `牛展 | 走花生`
  - tea egg add-on / combo egg now renders as `+蛋` rather than `+卤`
- Internal normalization for remove/add-on semantics is handled by backend mapping helpers rather than a dedicated database code column. Examples of normalized semantics in code include:
  - `cilantro`
  - `green_onion`
  - `peanut`
  - `bok_choy`
  - `extra_noodle`
  - `tea_egg`

Response item shape:

```json
{
  "task_id": 1,
  "order_id": 1,
  "order_no": "string",
  "table_no": "string or null",
  "pickup_no": "string or null",
  "station_code": "NOODLE | WOK | COLD | DEEPFRIED",
  "item_name_snapshot_zh": "string",
  "item_name_snapshot_en": "string or null",
  "quantity": 1,
  "is_order_modified_after_submit": false,
  "is_item_modified_after_submit": false,
  "status": "pending",
  "special_instructions_snapshot": "string or null",
  "size_label": "string or null",
  "noodle_type_label": "string or null",
  "extra_flags": ["string"],
  "created_at": "timestamp",
  "started_at": "timestamp or null",
  "completed_at": "timestamp or null",
  "served_at": "timestamp or null"
}
```

#### GET /api/v1/kds/hot-kitchen

Response:

```json
{
  "success": true,
  "message": null,
  "data": []
}
```

#### GET /api/v1/kds/pass
#### GET /api/v1/kds/history

Current backend behavior:
- `station_code` is optional.
- When `station_code=ASSEMBLING`, history is built from the combined assembling station group:
  - `NOODLE`
  - `WOK`
  - `COLD`
  - `DEEPFRIED`
- Orders appear there only after they have at least one completed assembling task and no active assembling tasks remain.
- Results are sorted by the latest relevant assembling completion timestamp descending.

Response item shape:

```json
{
  "order_id": 1,
  "order_no": "string",
  "table_no": "string or null",
  "pickup_no": "string or null",
  "order_status": "string",
  "is_modified_after_submit": false,
  "modified_after_submit_at": "timestamp or null",
  "created_at": "timestamp",
  "ready_at": "timestamp or null",
  "completed_at": "timestamp or null",
  "items": [
    {
      "order_item_id": 1,
      "category_code_snapshot": "string or null",
      "item_name_snapshot_zh": "string",
      "item_name_snapshot_en": "string or null",
      "quantity": 1,
      "is_modified_after_submit": false,
      "modified_after_submit_at": "timestamp or null",
      "station_code": "WOK",
      "requires_kitchen_task": true,
      "task_status": "pending",
      "special_instructions_snapshot": "string or null",
      "started_at": "timestamp or null",
      "completed_at": "timestamp or null",
      "served_at": "timestamp or null"
    }
  ]
}
```

#### GET /api/v1/kds/frontdesk-beverages

Response item shape:

```json
{
  "order_id": 1,
  "order_no": "string",
  "table_no": "string or null",
  "pickup_no": "string or null",
  "order_status": "string",
  "created_at": "timestamp",
  "items": [
    {
      "order_item_id": 1,
      "item_name_snapshot_zh": "string",
      "item_name_snapshot_en": "string or null",
      "quantity": 1,
      "special_instructions_snapshot": "string or null",
      "beverage_status": "pending"
    }
  ]
}
```

#### GET /api/v1/kds/serving-shelf

Response item shape:

```json
{
  "task_id": 1,
  "order_id": 1,
  "order_no": "string",
  "table_no": "string or null",
  "pickup_no": "string or null",
  "item_name_snapshot_zh": "string",
  "item_name_snapshot_en": "string or null",
  "quantity": 1,
  "created_at": "timestamp",
  "ready_for_pickup_at": "timestamp or null"
}
```

## 4. Database Schema

The schema below is based on entity classes. Exact SQL column types other than explicit `BIGSERIAL` are `UNKNOWN` unless directly inferable from Java field types.

### 4.1 Tables and Fields

#### stores
- `id` BIGSERIAL
- `name` String
- `code` String
- `status` String
- `enable_bar_kitchen_tasks` Boolean
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

#### roles
- `id` BIGSERIAL
- `name` String
- `code` String
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

#### users
- `id` BIGSERIAL
- `store_id` Long
- `role_id` Long
- `username` String
- `full_name` String
- `phone` String
- `status` String
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

#### user_stations
- `id` BIGSERIAL
- `user_id` Long
- `station_id` Long
- `is_primary` Boolean
- `is_active` Boolean
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

#### menu_categories
- `id` BIGSERIAL
- `store_id` Long
- `code` String
- `name_zh` String
- `name_en` String
- `sort_order` Integer
- `is_active` Boolean
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

#### menu_items
- `id` BIGSERIAL
- `store_id` Long
- `category_id` Long
- `station_id` Long
- `name_zh` String
- `name_en` String
- `sku` String
- `item_type` String
- `base_price` BigDecimal
- `is_active` Boolean
- `is_sold_out` Boolean
- `default_combo_egg_component_code` nullable String (Store Combo egg exception)
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

#### menu_item_options
- `id` BIGSERIAL
- `menu_item_id` Long
- `option_type` String
- `option_code` String
- `option_group` String
- `parent_option_id` Long
- `store_addon_id` nullable Long
- `store_addon_store_id` nullable Long (composite Store isolation FK)
- `addon_eligible` nullable Boolean (item enablement independent of catalog active)
- `sort_order` Integer
- `name_zh` String
- `name_en` String
- `price_delta` BigDecimal
- `is_active` Boolean
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

#### organization_addon_definitions

- `id`, `organization_id`, immutable `code`, `created_at`, `updated_at`
- Unique `(organization_id, code)`; Organization/code identity is immutable.

#### store_addons

- `id`, `store_id`, `organization_id`, `organization_addon_definition_id`
- Store-local `name_zh`, `name_en`, `price`, `active`, audit timestamps
- Unique `(store_id, organization_addon_definition_id)`
- Composite FKs bind the Store and definition to the same Organization, and
  linked option/item rows to the same Store.

#### store_pricing_policies
- `id` BIGSERIAL
- `store_id` Long, unique
- `size_small_delta` BigDecimal
- `size_regular_delta` BigDecimal
- `size_large_delta` BigDecimal
- `combo_delta` BigDecimal
- `policy_revision` Long
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

#### store_combo_groups
- `id` BIGSERIAL
- `store_id` Long
- `group_code` String
- `name_zh` String
- `name_en` String
- `selection_rule` String (`EXACTLY_ONE` or `OPTIONAL_ONE`)
- `required` Boolean
- `enabled` Boolean
- `display_order` Integer
- `default_component_code` String
- `archived_at` LocalDateTime
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

`store_combo_groups` is the Phase A5.5 Store-level canonical source for Combo
group definitions. Group codes are generated by the system and are unique per
Store; Owners edit names, ordering, enablement and selection/default rules.

#### store_combo_components
- `id` BIGSERIAL
- `store_id` Long
- `group_id` Long
- `component_group` String, mirroring the owning group code for legacy snapshot
  compatibility
- `component_code` String
- `name_zh` String
- `name_en` String
- `enabled` Boolean
- `display_order` Integer
- `linked_menu_item_id` Long
- `business_behavior` String (`NO_KITCHEN_TASK`, `LINKED_MENU_ITEM`, or
  `LEGACY_COMBO_SIDE_TASK`)
- `archived_at` LocalDateTime
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

`store_combo_components` remains the Store-level canonical source for Combo
component contents. Phase A5.5 removes the long-term Egg/Side-only catalog
constraint and links each component to a Store-scoped Combo Group. Existing
St-Denis first-catalog components are preserved:

- `COMBO_EGG`: `combo_tea_egg`, `combo_fried_egg`
- `COMBO_SIDE`: `combo_edamame`, `combo_shredded_potato`,
  `combo_cucumber_salad`

It does not control Combo pricing; `store_pricing_policies.combo_delta` remains
the canonical Store-level Combo price. It does not replace item-level
`menu_item_options` identity/snapshot rows; an item still controls
`COMBO_ALLOWED` through the existing `COMBO` option row.

#### menu_item_bom
- `id` BIGSERIAL
- `menu_item_id` Long
- `inventory_item_id` Long
- `qty_per_unit` BigDecimal
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

#### menu_item_option_bom
- `id` BIGSERIAL
- `menu_item_option_id` Long
- `inventory_item_id` Long
- `qty_per_unit` BigDecimal
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

#### orders
- `id` BIGSERIAL
- `store_id` Long
- `created_by` Long
- `order_no` String
- `order_type` String
- `status` String
- `table_no` String
- `pickup_no` String
- `subtotal_amount` BigDecimal
- `discount_amount` BigDecimal
- `total_amount` BigDecimal
- `submitted_at` LocalDateTime
- `ready_at` LocalDateTime
- `completed_at` LocalDateTime
- `is_modified_after_submit` Boolean
- `modified_after_submit_at` LocalDateTime
- `modified_after_submit_by` Long
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

#### order_items
- `id` BIGSERIAL
- `order_id` Long
- `menu_item_id` Long
- `category_code_snapshot` String
- `item_name_snapshot_zh` String
- `item_name_snapshot_en` String
- `quantity` Integer
- `unit_price` BigDecimal
- `line_amount` BigDecimal
- `combo_group_no` Integer
- `combo_role` String
- `status` String
- `notes` String
- `is_modified_after_submit` Boolean
- `modified_after_submit_at` LocalDateTime
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

#### order_item_options
- `id` BIGSERIAL
- `order_item_id` Long
- `option_id` Long
- `option_type_snapshot` String
- `option_name_snapshot_zh` String
- `option_name_snapshot_en` String
- `price_delta` BigDecimal
- `quantity` Integer
- `created_at` LocalDateTime

#### frontdesk_beverage_items
- `id` BIGSERIAL
- `order_id` Long
- `order_item_id` Long
- `store_id` Long
- `item_name_snapshot_zh` String
- `item_name_snapshot_en` String
- `special_instructions_snapshot` String
- `status` String
- `quantity` Integer
- `created_at` LocalDateTime
- `started_at` LocalDateTime
- `ready_at` LocalDateTime
- `served_at` LocalDateTime
- `cancelled_at` LocalDateTime

#### production_tasks
- `id` BIGSERIAL
- `order_id` Long
- `order_item_id` Long
- `store_id` Long
- `source_type` String
- `source_id` Long
- `station_code` String
- `item_name_snapshot_zh` String
- `item_name_snapshot_en` String
- `special_instructions_snapshot` String
- `status` String
- `quantity` Integer
- `priority` Integer
- `started_at` LocalDateTime
- `completed_at` LocalDateTime
- `ready_at` LocalDateTime
- `served_at` LocalDateTime
- `cancelled_at` LocalDateTime
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

#### dining_tables
- `id` BIGSERIAL
- `store_id` Long
- `table_code` String
- `table_name` String
- `area_name` String
- `capacity` Integer
- `supports_split` Boolean
- `is_active` Boolean
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

#### kitchen_tasks
- `id` BIGSERIAL
- `order_id` Long
- `order_item_id` Long
- `store_id` Long
- `station_code` String
- `item_name_snapshot_zh` String
- `item_name_snapshot_en` String
- `special_instructions_snapshot` String
- `status` String
- `quantity` Integer
- `priority` Integer
- `started_at` LocalDateTime
- `completed_at` LocalDateTime
- `served_at` LocalDateTime
- `cancelled_at` LocalDateTime
- `created_at` LocalDateTime

#### inventory_items
- `id` BIGSERIAL
- `store_id` Long
- `name` String
- `code` String
- `item_level` String
- `item_type` String
- `unit` String
- `current_stock` BigDecimal
- `safety_stock` BigDecimal
- `default_prep_batch` BigDecimal
- `is_key_item` Boolean
- `is_active` Boolean
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

#### inventory_transactions
- `id` BIGSERIAL
- `inventory_item_id` Long
- `operated_by` Long
- `txn_type` String
- `source_type` String
- `source_id` Long
- `qty_change` BigDecimal
- `stock_before` BigDecimal
- `stock_after` BigDecimal
- `remarks` String
- `created_at` LocalDateTime

#### prep_recipes
- `id` BIGSERIAL
- `output_inventory_item_id` Long
- `output_qty` BigDecimal
- `output_unit` String
- `is_active` Boolean
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

#### prep_recipe_details
- `id` BIGSERIAL
- `prep_recipe_id` Long
- `input_inventory_item_id` Long
- `input_qty` BigDecimal
- `input_unit` String
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

#### stations
- `id` BIGSERIAL
- `store_id` Long
- `name` String
- `name_zh` String
- `name_en` String
- `code` String
- `station_type` String (`KITCHEN`, `BAR`, `COLD`, `PASS`, or `OTHER`)
- `sort_order` Integer
- `is_active` Boolean
- `archived_at` LocalDateTime
- `created_at` LocalDateTime
- `updated_at` LocalDateTime

### 4.2 Relationships

#### Relationships inferable from field names and repository usage

- `users.store_id -> stores.id`
- `users.role_id -> roles.id`
- `user_stations.user_id -> users.id`
- `user_stations.station_id -> stations.id`
- `menu_categories.store_id -> stores.id`
- `menu_items.store_id -> stores.id`
- `menu_items.category_id -> menu_categories.id`
- `menu_items.station_id -> stations.id`
- `menu_item_options.menu_item_id -> menu_items.id`
- `menu_item_bom.menu_item_id -> menu_items.id`
- `menu_item_bom.inventory_item_id -> inventory_items.id`
- `menu_item_option_bom.menu_item_option_id -> menu_item_options.id`
- `menu_item_option_bom.inventory_item_id -> inventory_items.id`
- `orders.store_id -> stores.id`
- `orders.created_by -> users.id`
- `order_items.order_id -> orders.id`
- `order_items.menu_item_id -> menu_items.id`
- `order_item_options.order_item_id -> order_items.id`
- `order_item_options.option_id -> menu_item_options.id`
- `frontdesk_beverage_items.order_id -> orders.id`
- `frontdesk_beverage_items.order_item_id -> order_items.id`
- `production_tasks.order_id -> orders.id` inferred by field naming only
- `production_tasks.order_item_id -> order_items.id` inferred by field naming only
- `dining_tables.store_id -> stores.id` inferred by field naming only
- `kitchen_tasks.order_id -> orders.id`
- `kitchen_tasks.order_item_id -> order_items.id`
- `kitchen_tasks.store_id -> stores.id`
- `inventory_items.store_id -> stores.id`
- `inventory_transactions.inventory_item_id -> inventory_items.id`
- `inventory_transactions.operated_by -> users.id`
- `prep_recipes.output_inventory_item_id -> inventory_items.id`
- `prep_recipe_details.prep_recipe_id -> prep_recipes.id`
- `prep_recipe_details.input_inventory_item_id -> inventory_items.id`

#### Explicit database foreign key constraints
- `order_items.order_id -> orders.id`
- `order_item_options.order_item_id -> order_items.id`

## 5. Frontend Structure (React + TypeScript)

### 5.1 Frontend Project Structure

```text
frontend/src/
├── App.tsx
├── components/ui/
│   ├── Badge.tsx
│   ├── Button.tsx
│   ├── Card.tsx
│   └── Input.tsx
├── data/
│   └── mockDineIn.ts
│   └── mockOrdering.ts
│   └── menuImportSeed.ts
├── hooks/
│   └── useTableBoard.ts
│   └── useOrderSessions.ts
├── features/dinein/
│   ├── DineInPage.tsx
│   └── components/
│       ├── DineInSidebar.tsx
│       ├── DineInTopBar.tsx
│       ├── TableCard.tsx
│       ├── TableGrid.tsx
│       ├── TableStatusBadge.tsx
│       └── TableStatusLegend.tsx
├── features/ordering/
│   ├── OrderingPage.tsx
│   └── components/
│       ├── CategoryNav.tsx
│       ├── ItemCustomizationModal.tsx
│       ├── MenuItemCard.tsx
│       ├── OrderingTopBar.tsx
│       ├── OrderLineItemRow.tsx
│       └── OrderSummaryPanel.tsx
├── features/orders/
│   ├── OrdersPage.tsx
│   └── components/
│       ├── OrderDetailPanel.tsx
│       └── OrderMiniCard.tsx
├── features/pickup/
│   ├── PickupBoardPage.tsx
│   └── components/
│       └── PickupOrderCard.tsx
├── features/kds/noodle/
│   ├── NoodleStationPage.tsx
│   └── components/
│       ├── KdsOrderCard.tsx
│       ├── KdsSidebar.tsx
│       ├── KdsTopBar.tsx
│       └── KitchenItemRow.tsx
├── features/kds/history/
│   └── KdsHistoryPage.tsx
├── pages/
│   ├── DineIn.tsx
│   ├── KdsHistory.tsx
│   ├── KdsNoodle.tsx
│   └── PickupBoard.tsx
├── services/
│   ├── dineInService.ts
│   ├── kdsService.ts
│   ├── menuService.ts
│   ├── orderService.ts
│   └── pickupService.ts
├── types/
│   ├── dinein.ts
│   ├── kds.ts
│   └── ordering.ts
├── index.css
└── main.tsx
```

### 5.2 Pages / Screens

Current pages/screens present in code:
- `pages/DineIn.tsx`
- `pages/Orders.tsx`
- `pages/KdsHistory.tsx`
- `pages/KdsHotKitchen.tsx`
- `pages/KdsNoodle.tsx`
- `pages/PickupBoard.tsx`
- `features/dinein/DineInPage.tsx`
- `features/ordering/OrderingPage.tsx`
- `features/orders/OrdersPage.tsx`
- `features/pickup/PickupBoardPage.tsx`
- `features/kds/history/KdsHistoryPage.tsx`
- `features/kds/noodle/NoodleStationPage.tsx`

Current actual behavior:
- The root homepage is mounted at:
  - `/`
- The frontdesk table board is mounted at:
  - `/frontdesk`
- Additional dedicated frontdesk workstation routes are also mounted at:
  - `/frontdesk/menu/a`
  - `/frontdesk/menu/b`
- The shared ordering workflow is mounted at:
  - `/frontdesk/menu?slot={slotLabel}&table={tableLabel}&type={dine_in|pickup}[&pickup={pickupLabel}]`
  - `/frontdesk/menu/{workstation}?slot={slotLabel}&table={tableLabel}&type={dine_in|pickup}[&pickup={pickupLabel}]`
- The frontdesk order lookup / checkout page is mounted at:
  - `/frontdesk/order`
- The frontdesk pickup / handoff board is mounted at:
  - `/pickup`
- The frontend opens the ordering page after selecting or editing a table slot.
- The ordering page menu read layer uses the backend menu catalog API.
- The ordering page draft layer uses backend draft-order APIs.
- The orders page uses frontdesk order board + history reads for compact order cards, and order detail reads for itemized pricing and checkout.
- The frontend also exposes a separate assembling KDS screen at:
  - `/kds/grab`
- The frontend also exposes a separate hot-kitchen KDS screen at:
  - `/kds/hot-kitchen`
- The frontend also exposes a separate read-only ramen-station screen at:
  - `/kds/noodle`
- The frontend also exposes a separate KDS history screen at:
  - `/kds/history`
- The pickup board reads ready shelf items through:
  - `GET /api/v1/kds/serving-shelf?store_id=1`
- The pickup board subscribes to the realtime topic:
  - `/topic/stores/{store_id}/kds/serving-shelf`
- The pickup board preloads current ready shelf rows on first mount, then continues syncing through serving-shelf realtime events.
- The pickup board also polls the serving shelf every 4 seconds as a runtime fallback, so ready items still appear even if the WebSocket event is delayed or unavailable.
- The pickup board excludes delivery orders and only shows dine-in or pickup/takeout ready items.
- The assembling KDS screen reads active task rows through:
  - `GET /api/v1/kds/noodle-display?store_id=1`
- The assembling KDS screen also reads full order detail through:
  - `GET /api/v1/orders/{id}`
- The assembling KDS screen renders active combined assembling tasks from `kds/noodle-display`, and uses order detail for order-level context.
- The KDS history screen reads:
  - `GET /api/v1/kds/history?store_id=1&station_code=ASSEMBLING`
- Draft order data is no longer local-state only.
- Table occupancy on the board is derived from backend active-order reads plus table configuration, not from standalone local occupied-state mock data.
- `frontend/src/data/menuImportSeed.ts` contains a normalized backend-compatible menu import seed with `categories`, `items`, and `options`, but it is not wired into the UI or backend import process yet.
- In iPad landscape mode:
  - frontdesk pages use a shared compact top-navbar shell
  - ordering workflow keeps its 3-column structure but uses tighter panel widths and spacing
  - item customization modal uses a compact max-height/max-width layout around the 900 to 1000px range, with denser option sections and a tighter bottom action area
  - KDS active and history pages use tighter headers, denser order grids, and more compact item/action rows

### 5.3 Components

#### Base UI Components
- `Button`
- `Card`
- `Badge`
- `Input`

#### Dine-in Feature Components
- `DineInSidebar`
- `DineInTopBar`
- `TableGrid`
- `TableCard`
- `TableStatusBadge`
- `TableStatusLegend`

#### Ordering Feature Components
- `OrderingPage`
- `OrderingTopBar`
- `CategoryNav`
- `MenuItemCard`
- `OrderSummaryPanel`
- `OrderLineItemRow`
  - includes per-item `备注 / Special note` input in the cart
  - notes are bound to the concrete `order_items` row, not the whole order
- `ItemCustomizationModal`

#### Orders Feature Components
- `OrdersPage`
- `OrderMiniCard`
- `OrderDetailPanel`

#### Pickup Feature Components
- `PickupBoardPage`
- `PickupOrderCard`

#### KDS Feature Components
- `NoodleStationPage`
- `KdsHistoryPage`
- `KdsSidebar`
- `KdsTopBar`
- `KdsOrderCard`
- `KitchenItemRow`

### 5.4 State Management

Current state management in code:
- React local state with `useState`
- One custom local-state hook: `useTableBoard`
- One custom draft-order integration hook: `useDraftOrder`
- One KDS read hook: `useNoodleStationOrders`
- One KDS history hook: `useKdsHistory`
- One pickup board realtime hook: `usePickupBoard`
- No Redux, Zustand, React Query, or Context-based global state found
- The `/orders` page keeps selected-order state and a frontend-only split-bill assignment map in local component state.

State used in `DineInPage.tsx`:
- `serviceMode`
- `tableQuery`

State used in `useTableBoard.ts`:
- `tables`
- `nextOrderSequence`

State used in `useDraftOrder.ts`:
- `order`
- `loading`
- `saving`
- `error`

State used in `usePickupBoard.ts`:
- `ordersMap`
- `busyTaskIds`
- `error`

### 5.5 API Calls Mapping

Current frontend API integration:
- `GET /api/v1/menu/catalog?store_id=1`
- `GET /api/v1/orders/open-editable?store_id=1&table_no={slotLabel}`
- `GET /api/v1/orders/open-editable?store_id=1&pickup_no={pickupLabel}`
- `GET /api/v1/frontdesk/orders?store_id=1&status=submitted&status=preparing&status=ready`
- `GET /api/v1/frontdesk/orders/history?store_id=1&status=completed&status=cancelled&limit=20`
- `GET /api/v1/orders/{id}`
- `GET /api/v1/frontdesk/orders?store_id=1&status=submitted&status=preparing`
- `GET /api/v1/kds/noodle-display?store_id=1`
- `GET /api/v1/kds/history?store_id=1&station_code=ASSEMBLING`
- `GET /api/v1/kds/serving-shelf?store_id=1`
- `POST /api/v1/orders`
- `POST /api/v1/kitchen-tasks/{id}/ready-for-pickup`
- `POST /api/v1/kitchen-tasks/{id}/served`
- `POST /api/v1/orders/{id}/items`
- `PUT /api/v1/orders/{id}/items/{itemId}`
- `PUT /api/v1/orders/{id}/items/{itemId}/quantity`
- `DELETE /api/v1/orders/{id}/items/{itemId}`
- `POST /api/v1/orders/{id}/submit`
- `POST /api/v1/orders/{id}/complete`
- `POST /api/v1/orders/{id}/cancel`

Actual frontend data source:
- Table board: local mock data in `data/mockDineIn.ts`
- Ordering menu: backend menu catalog API through `services/menuService.ts`
- Ordering draft state: backend draft-order APIs through `services/orderService.ts`
- Orders page card list: backend frontdesk order board + history APIs through `services/orderService.ts`
- Orders page detail / checkout state: backend order detail + complete APIs through `services/orderService.ts`
- Pickup board: backend serving-shelf API + serving-shelf realtime subscription through `services/pickupService.ts`
- Noodle KDS screen: backend noodle KDS + order detail APIs through `services/kdsService.ts`
- KDS history screen: backend KDS history API through `services/kdsService.ts`

### 5.6 Frontend Domain Types

From `types/dinein.ts`:

- `ServiceMode = "dine_in" | "takeout"`
- `TableStatus = "available" | "occupied" | "alert"`
- `TableSeatCode = "A" | "B"`
- `TableConfigMode = "split_supported" | "single_only"`
- `TableOccupancyMode = "empty" | "full" | "split"`
- `SlotOrder`
- `DiningTable`
- `TableSlot`
- `DineInMockData`
- `LocalizedText`
- `ChoiceOption`
- `MenuCategory`
- `MenuItemCustomizationConfig`
- `MenuItem`
- `ItemSelectionState`
- `OrderLineItem`
- `OrderSession`
- `ItemCustomizationDraft`

## 5.7 Frontend Behavior

Current frontend behavior in code:

1. The main frontdesk entry page top bar no longer uses a dine-in/takeout tab switcher.
2. The main frontdesk entry page no longer renders a search field.
3. The page renders flat order-slot cards rather than nested table cards.
4. Table behavior depends on per-table configuration.
5. `split_supported` empty tables render a single `T1` card with three entry buttons: `Left`, `Right`, and `Full`.
6. `single_only` empty tables render a single `T1` card with one `Start order` button.
7. Choosing `Left` on a `split_supported` table creates local split mode and renders `T1-A` as occupied plus `T1-B` as available.
8. Choosing `Right` on a `split_supported` table creates local split mode and renders `T1-B` as occupied plus `T1-A` as available.
9. Choosing `Full` on a `split_supported` table creates local full-table mode and renders only `T1` as occupied.
10. Choosing `Start order` on a `single_only` table creates local full-table mode and renders only `T1` as occupied.
11. Empty split slots render `Start order`.
12. Occupied slots render `Edit order`.
13. Selecting or editing a slot opens the ordering page instead of staying on the table board.
13a. The ordering workflow route is `/frontdesk/menu`, not `/`, and route state is stored in URL query parameters for slot, table, order type, and optional pickup label.
14. The ordering page layout is:
    - left: category navigation only
    - center: menu item cards
    - right: current order summary
    - on iPad landscape, the page keeps the same 3-column workflow but switches to a compact workstation shell with a shared top navbar and tighter panel widths
15. Clicking `Takeout / 外带` on the main frontdesk page immediately opens the shared ordering page in `pickup` mode.
16. On takeout entry, the frontend generates a temporary pickup label in the format `TO-xxxxXX` and uses that as the initial editable pickup slot.
17. The ordering page top area shows:
    - back button
    - table / slot label
    - order type context (`Dine-in / 堂食` or `Takeout / 外带`)
    - takeout pickup label when the order type is `pickup`
    - menu search field
    - in iPad landscape, this top area is visually compressed to reduce wasted vertical space
18. In `pickup` mode, the ordering header also exposes an `Edit info` action that opens a lightweight dialog for an optional customer name or phone number.
19. Saving that dialog updates the same backend order through:
    - `PUT /api/v1/orders/{id}/draft-header`
    - and writes the value into the existing `pickup_no` field
20. The ordering page does not show history, logout, or quick checkout.
21. Clicking a menu item opens a separate customization modal.
22. The ordering page reads categories, items, and option groups from the backend menu catalog API and maps them into the frontend UI shape.
23. The live menu catalog currently supports these option groups on the ordering page when present on an item:
    - combo toggle
    - combo egg selection
    - combo side selection
    - size
    - soup base
    - noodle type
    - spicy level
    - add-ons with quantity controls
    - remove options
24. Fried items currently bypass the customization modal when they do not expose options and can be added directly from the item card plus button.
25. When the ordering page opens, the frontend reuses or creates an editable order through:
    - `GET /api/v1/orders/open-editable?store_id=1&table_no={slotLabel}`
    - or `GET /api/v1/orders/open-editable?store_id=1&pickup_no={pickupLabel}`
26. Only if no editable order exists does the frontend create a new draft with:
    - `POST /api/v1/orders`
27. The backend `POST /api/v1/orders` endpoint also has duplicate protection and will return the current editable order for the same table slot or pickup slot if one already exists.
28. The returned backend `order.id` is stored in local component state and is used for subsequent order item mutations.
29. Adding an item in the customization modal calls the backend order item API and sends:
    - `menu_item_id`
    - selected backend `option_id` values
    - selected add-on quantities
30. Editing an item calls the backend order item update API for the same order, including submitted/preparing orders.
31. Increment/decrement quantity calls the backend order item quantity API for the same order.
32. Removing an item calls the backend order item delete API for the same order.
33. Cancelling the order from the ordering page calls the backend cancel API for the current order.
34. The right-side order summary is derived from the real backend `OrderResponse`, not from mock menu order state.
35. The `Save Draft` button performs a backend detail refresh through `GET /api/v1/orders/{id}`.
36. `GET /api/v1/orders/{id}` reads in the frontend use a small retry window because the backend may have a short visibility delay immediately after a successful write response.
37. The primary bottom action button depends on order status:
    - `draft` -> active `Submit Order / 提交订单`
    - `submitted` or `preparing` with `is_modified_after_submit = false` -> disabled `Order In Progress / 订单进行中`
    - `submitted` or `preparing` with `is_modified_after_submit = true` -> active `Update Order / 更新订单`
38. Clicking `Submit Order` calls:
    - `POST /api/v1/orders/{id}/submit`
39. Clicking `Update Order` does not create a new order. For submitted/preparing orders, the frontend stages item changes locally and only writes them back to the same order when the user explicitly clicks `Update Order / 更新订单`.
40. After a successful submit response, the frontend leaves the ordering page and returns to the table board.
41. The table board shows a lightweight submitted message for the slot that was just submitted or updated.
42. On occupied slots backed by a real backend order id, the table board also shows a `Finish` button under `Edit order`.
43. Clicking `Finish` opens a confirmation dialog and, if confirmed, calls:
    - `POST /api/v1/orders/{id}/complete`
44. After a successful finish response, the frontend refreshes the backend-driven table occupancy state so the completed order no longer appears occupied on the table board.
45. The table board no longer shows backend order codes inside table cards; occupied cards only show table or slot label, zone, and available actions.
46. The frontdesk also has a dedicated `/frontdesk/order` page for operational order lookup and checkout.
47. The `/frontdesk/order` page renders compact order cards that show only the table number or takeout identifier plus a small status/type marker.
48. Clicking an order card loads the real backend order detail through:
    - `GET /api/v1/orders/{id}`
49. The `/frontdesk/order` page shows itemized line pricing, subtotal, tax, and total from the backend order response.
50. The `/frontdesk/order` page includes a frontend-only split-bill calculator.
51. Split billing exists only inside the checkout flow on `/frontdesk/order`; the ordering/menu workflow does not contain any bill assignment logic.
52. In `1 Bill` mode, the order behaves like normal checkout and no item-level split controls are shown.
53. In `2 Bills`, `3 Bills`, or `4 Bills` mode, every order item starts as `Unassigned`.
54. In split mode, each order item can be in one of three frontend-only states:
    - `UNASSIGNED`
    - `SINGLE`
    - `SHARED`
55. `SINGLE` assigns the full line amount to one bill bucket (`A`, `B`, `C`, or `D`).
56. `SHARED` opens a lightweight inline editor that supports:
    - participant selection (`A`/`B`/`C`/`D`)
    - `Equal Split`
    - `Manual Amount`
57. `Equal Split` uses deterministic 2-decimal rounding; any rounding remainder is assigned to the earliest selected bill so the participant totals always match the original line amount exactly.
58. `Manual Amount` keeps the apply action disabled until the entered amounts match the original line amount exactly.
59. In split mode, checkout is disabled while any item remains `Unassigned`.
60. Bill summary cards on `/frontdesk/order` currently show split subtotal, split tax, and split total using a frontend checkout tax rate of `14.975%`.
61. The overall order summary block on `/frontdesk/order` also uses the same frontend checkout tax rate of `14.975%` for display.
62. The `/frontdesk/order` page also supports a frontend-only `Cash` payment label toggle for checkout marking.
63. The `Cash` toggle does not persist to the backend; it is a frontend checkout label only.
64. Split billing does not create separate backend orders or payments; it is a checkout planning tool only.
65. The `/orders` page checkout action calls:
    - `POST /api/v1/orders/{id}/complete`
66. After a successful checkout response, the orders page refreshes active orders, recent history, and the selected order detail.
67. The frontend has a separate pickup / handoff board mounted at `/pickup`.
68. The pickup board is a frontdesk-serving screen for ready-item handoff and not a kitchen-production page.
69. The pickup board preloads already-ready shelf items on initial mount from:
    - `GET /api/v1/kds/serving-shelf?store_id=1`
70. The pickup board listens to `/topic/stores/{store_id}/kds/serving-shelf` and reacts only to:
    - `kitchen_task.ready_for_pickup`
    - `kitchen_task.served`
71. The pickup board refreshes ready shelf rows from:
    - `GET /api/v1/kds/serving-shelf?store_id=1`
72. Only dine-in and pickup/takeout ready items are shown there; delivery orders are excluded.
73. The pickup board renders one card per `order_id`, with each ready item row having its own `COMPLETE` action.
74. Ready pickup rows now also render noodle bowl size information when available, using backend shelf fields such as `size_label` and `special_instructions_snapshot` to distinguish `中` vs `大`.
75. For soup noodles and dry/mixed noodles on the pickup board, the row also renders the backend shorthand line from `special_instructions_snapshot`, so frontdesk can see noodle-type and modifier context such as `中韭`, `大毛`, `+蛋`, `走葱`.
76. Item completion from the pickup board calls:
    - `POST /api/v1/kitchen-tasks/{taskId}/served`
77. The pickup board removes the completed item row immediately and removes the whole card when no ready rows remain.
78. Cards with multiple ready rows also expose `ALL COMPLETE`, which completes each visible row sequentially.
79. Pickup cards are sorted by `ready_for_pickup_at` ascending, so the oldest ready card stays first.
78. The frontend has a separate KDS assembling screen mounted at `/kds/noodle`.
79. The assembling KDS screen includes a display-size control in the top-right corner (`Aa` popover) with 4 presets:
    - `Compact`
    - `Standard`
    - `Large`
    - `Extra Large`
    Default is `Standard`.
80. The selected assembling-screen display size is persisted in browser localStorage and restored automatically when the page is reopened.
81. Display-size changes affect only presentation density:
    - card width / height
    - item font sizes
    - quantity sizes
    - spacing / padding
    They do not affect task ordering, realtime updates, completion state, or ready-state logic.
82. The frontend has a separate Hot Kitchen KDS screen mounted at `/kds/hot-kitchen`.
83. The hot-kitchen KDS screen reads the same live task feed from:
    - `GET /api/v1/kds/noodle-display?store_id=1`
    but filters it down to hot-kitchen workload only:
    - `station_code = WOK`
    - `station_code = DEEPFRIED`
    and keeps only hot-kitchen tasks that are still active for this station (it does not keep `ready_for_pickup` rows on the hot-kitchen screen after the chef finishes them).
84. Each hot-kitchen card represents one order and renders only that order’s hot-kitchen items.
84a. The hot-kitchen screen uses a dense multi-column production-board layout with fixed minimum card width per display mode rather than a full-width one-card-per-row list.
85. Each hot-kitchen item row has its own `Complete` action, which calls:
    - `POST /api/v1/kitchen-tasks/{taskId}/ready-for-pickup`
    and sends that single item to the Ready Board immediately.
86. Hot-kitchen cards also expose `Complete All`, which applies only to the remaining hot-kitchen items inside that one order card.
87. The hot-kitchen screen includes its own `Aa` display-size popover with:
    - `Compact`
    - `Standard`
    - `Large`
    - `Extra Large`
    persisted in browser localStorage.
87a. In hot-kitchen `Large` and `Extra Large` modes, item names, quantities, modifier text, buttons, row spacing, and card spacing are intentionally much larger to support poor-eyesight kitchen staff.
87b. Hot-kitchen modifiers are rendered as compact inline Chinese text instead of separate chip labels, so rows scan faster and use less space.
88. The frontend has a separate KDS history screen mounted at `/kds/history`.
89. The frontend has a separate passive ramen-station monitor mounted at `/kds/ramen`.
90. The ramen-station monitor is display-only:
    - no complete button
    - no ready button
    - no pickup interaction
91. The ramen-station monitor reads the same live assembling task feed from:
    - `GET /api/v1/kds/noodle-display?store_id=1`
    and filters it down to noodle-chef workload:
    - `station_code = NOODLE`
    - `station_code = WOK` for stir-fried noodles that still require noodle-pull workflow.
92. Because it derives from the active assembling feed, it keeps showing noodle rows while the order still belongs to the active downstream workflow and removes the whole card automatically once assembling `Complete All` clears the order from active combined KDS reads.
84. The ramen-station monitor also subscribes to `/topic/stores/{store_id}/kds/noodle-display` and uses 4-second polling as a fallback, so cards add, update, and disappear without manual refresh.
85. The ramen-station monitor excludes:
    - side-only orders
    - fried-only orders
    - drink-only orders
    - delivery-only workflow rows when they do not have noodle-station items
86. Each ramen-station card represents one order and emphasizes:
    - table number or pickup code
    - shorthand noodle code in large Chinese text
    - quantity
    - smaller modifier text underneath when present
87. The ramen-station monitor uses a slim horizontal top bar only (station name, active count, current time) and does not reserve any side control panel.
88. The ramen-station card wall uses content-driven packed layout behavior instead of equal-height rows:
    - short orders render as short cards
    - longer orders render as taller cards
    - vertical space under short cards is reused by later cards to maximize visible orders.
89. In the ramen-station card rows, noodle lines with `item_modified_after_submit = true` or `order_modified_after_submit = true` display an `UPDATED` label to the right of the shorthand.
90. Because the ramen screen uses packed masonry layout, each card also shows a stable queue index and created-time hint so chefs can still identify which active order came earlier.
69. The assembling KDS screen polls automatically every 4 seconds.
70. The assembling KDS screen reads active combined assembling tasks from:
    - `GET /api/v1/kds/noodle-display?store_id=1`
71. For each active order returned by noodle-display, the frontend also reads full order detail from:
    - `GET /api/v1/orders/{id}`
72. The assembling KDS screen renders one card per `order_id` and does not split an order into separate update cards.
73. In compact iPad landscape mode, the assembling KDS board uses a horizontal production-board layout:
    - compact sidebar rail remains on the left
    - order cards are arranged left-to-right
    - the board scrolls horizontally for additional orders
    - the main browsing direction is horizontal rather than vertically stacked
    - card width is intentionally larger than before so compact iPad boards tend toward about five visible cards instead of six very narrow cards
52. The active assembling KDS screen only shows orders that still have at least one active assembling task in `kds/noodle-display`.
53. The current assembling task group is:
    - `NOODLE`
    - `WOK`
    - `COLD` rendered as `SIDE`
    - `DEEPFRIED` rendered as `FRIED`
54. KDS item rows are now Chinese-first and kitchen-oriented:
    - the row title uses `item_name_snapshot_zh`
    - wok and some dry noodle items use concise short names such as `牛炒`, `鸡炒`, `番炒`, `素炒`, `炸`, `担`, `鸡凉`
    - line 1 reads the compact primary shorthand from `special_instructions_snapshot`
    - examples verified from the running backend:
      - `中（s）`
      - `中（s） | 走香 +卤 +土豆`
      - `（s） | +煎`
      - `中红`
      - `中酸`
      - `中 | +蛋`
55. If one visible assembling item is completed but the same order still has another active assembling item, the completed item remains visible on the active card and is rendered in a greyed completed style.
56. An order leaves the active assembling KDS page only after no active assembling tasks remain for that order.
57. The KDS history page reads station-group history for the assembling screen from:
    - `GET /api/v1/kds/history?store_id=1&station_code=ASSEMBLING`
58. The active assembling KDS screen groups visible tasks into section blocks and only renders the sections that exist on that order:
    - `SIDE`
    - `NOODLE`
    - `WOK`
    - `FRIED`
    - `SIDE` is intentionally sorted first on the card so cold/small dish prep is visible before noodle and wok work
59. Each KDS item row renders:
    - a compact primary shorthand line with quantity appended using the multiplication sign, for example `大细（s） ×1`
    - prep detail line 2 only when extra remove/add-on shorthand exists
    - the previous separate large item-name title is intentionally minimized/omitted in the compact KDS row layout
    - if a side dish task only has remove modifiers, the frontend falls back to the dish short name as the primary line instead of showing a modifier alone
60. Combo side dishes are rendered through real backend kitchen tasks instead of frontend-only derived rows.
    - Selecting `套餐毛豆`, `套餐土豆丝`, or `套餐拌黄瓜` creates a separate `KitchenTask` on station `COLD`.
    - Those combo-side tasks are marked with `priority = 100` and are treated as `SIDE` rows by assembling KDS and serving-shelf reads.
    - Because they are real tasks, they can be individually selected on the assembling KDS card and completed through `Complete Selected`.
    - Combo side selections are not repeated inside the noodle shorthand line.
    - Combo egg selections are still kept inside the noodle shorthand line, for example `中酸 | +蛋 +香`.
    - Zero-price garnish add-ons such as `加香菜` remain attached to the noodle line and do not leak into the combo side row.
61. Repeated `SIDE` or `FRIED` tasks with the same dish on the same order are merged in the assembling UI into one row with summed quantity when they share the same completion state, for example `黄瓜 ×2` or `炸春卷 ×3`.
62. On the frontdesk ordering page, pressing the quantity minus button on a draft item removes the item when the quantity would drop below 1 instead of getting stuck at 1.
63. Fried-item cards on the ordering page use quick-add instead of opening the customization modal.
64. The fried-item quick-add button now shows immediate tap feedback in the UI:
    - `...` while the add request is in flight
    - `Added` briefly after success
65. On the assembling KDS screen, `Complete Selected` and `Complete All` now also apply an immediate optimistic completed state to the affected rows before the next background refresh arrives, so the selected items grey out without waiting for a manual refresh.
63. The assembling KDS screen does not render all prep details as small chips. Important prep details are rendered as larger wrapped text lines for readability.
64. If `order.is_modified_after_submit = true`, the KDS order card uses a light red background and shows an `UPDATED` badge.
65. If `item.is_modified_after_submit = true`, the KDS item row shows an `UPDATED` label.
66. Current backend task/detail data does not provide a reliable explicit "newly added after submit" item flag, so `NEW` item labeling is `UNKNOWN` in current frontend code.
64. The compact assembling KDS screen header is intentionally simplified:
    - station title
    - current time
    - current date
    - the previous active/urgent/avg metric blocks are no longer rendered in the current frontend layout
65. The assembling KDS `Complete Selected` and `Complete All` buttons call:
    - `POST /api/v1/kitchen-tasks/{id}/ready-for-pickup`
66. The current frontend KDS implementation uses `X-User-Id: 2` for KDS API calls because the seeded `X-User-Id: 1` frontdesk user does not have `kds:noodle:view`.
67. Re-entering the same slot after submit reuses the same submitted/preparing order instead of creating a new draft.
68. The customization modal supports, when configured on the item:
    - bilingual item name
    - base price
    - size selection
    - soup base selection
    - noodle type selection
      - the ordering UI appends presentation-only numbers `（1）` through `（7）` to the seven canonical noodle-type Chinese labels by stable `optionCode`; stored labels and order snapshots remain unchanged
    - spicy level selection
    - combo toggle
    - combo egg selection
    - combo side selection
    - add-ons with quantity controls
69. In iPad landscape, the customization modal uses a compact workstation layout:
    - reduced outer padding
    - denser section spacing
    - tighter choice controls sized roughly to 44 to 48px tall
    - narrower modal width around the 900px to 1000px range instead of a presentation-width dialog
    - quantity / subtotal / primary action remain visible in a compact bottom action area
70. In iPad landscape, the KDS active and history screens use compact workstation density:
    - tighter sidebar width
    - single compact header row
    - denser order cards with reduced padding and reduced dashboard chrome
    - smaller but still touch-friendly complete buttons
    - prep detail text remains readable while using less vertical space
    - active KDS card browsing is horizontal in compact mode, with additional cards available by horizontal swipe
    - order cards omit redundant order-id-heavy metadata in the main visual hierarchy and prioritize table number, timer, and item rows
    - remove options
    - quantity
    - live subtotal
71. In the current frontend configuration, `Extra Noodle / 加面` is modeled as an add-on, not a remove option.
72. When the customization modal is open, background page scrolling is locked and the modal content scrolls internally.
73. The order summary supports:
    - increment quantity
    - decrement quantity
    - edit item
    - remove item
    - subtotal
    - tax
    - total
    - save draft
    - cancel order
    - submit order
74. The table screen does not show kitchen execution states such as `preparing`, `ready_for_pickup`, or `served`.

## 6. Order Flow

### 6.1 Create Order

Implemented in `OrderServiceImpl#createOrder`.

Step-by-step:
1. Validate referenced store and creator user.
2. Create `orders` row with status `draft`.
3. Generate `order_no`.
4. Create `order_items` rows from request items, including per-item `notes` when provided.
5. Create `order_item_options` rows from selected options.
6. Copy snapshot data from menu master data into bilingual snapshot fields.
7. Calculate subtotal and total amount.
8. Save the order.
9. Publish realtime event `order.created`.

Current item-note behavior:
- frontend cart item rows allow staff to enter `备注 / Special note`
- notes are saved through draft item create/update APIs into `order_items.notes`
- notes survive refresh because they are returned in `OrderItemResponse.notes`
- GRAB tickets print notes under the corresponding item as `备注：...`
- `FRONTDESK_RECEIPT` intentionally does not print item notes

### 6.2 Submit Order

Implemented in `OrderServiceImpl#submitOrder`.

Step-by-step:
1. Load the order and require current status `draft`.
2. Load order items and validate that the order is not empty.
3. Update order status to `submitted`.
4. Set `submitted_at`.
5. For each order item:
   - Determine whether it is a kitchen item or frontdesk beverage/direct-serve item.
   - If kitchen item:
     - validate `menu_items.station_id`
     - resolve station
     - validate station is enabled for store
     - create `kitchen_tasks`
   - If beverage/direct-serve item:
     - create `frontdesk_beverage_items`
6. Phase 1 schema-refactor dual-write is active:
   - after old operational rows are created, the backend also inserts additive `production_tasks` rows
   - `source_type = kitchen_task` rows mirror newly created `kitchen_tasks`
   - `source_type = frontdesk_beverage_item` rows mirror newly created `frontdesk_beverage_items`
   - existing APIs and old tables remain the source of current runtime behavior
7. Deduct inventory using `menu_item_bom` and `menu_item_option_bom`.
8. Insert `inventory_transactions`.
9. If kitchen tasks exist:
   - final order status becomes `preparing`
10. If kitchen tasks do not exist:
   - final order status becomes `ready`
   - `ready_at` is set
11. Save the order.
12. Publish realtime event `order.submitted`.
13. If status became `ready`, also publish `order.ready`.

### 6.3 Kitchen Processing

Implemented in `KitchenServiceImpl`.

Step-by-step:
1. Kitchen task starts at `pending`.
2. Hot kitchen can mark task `in_progress`.
3. Hot kitchen or pass can mark task `ready_for_pickup`.
4. Runner/frontdesk can mark task `served`.
5. When all active kitchen-required tasks for an order are `ready_for_pickup` or `served`, the order becomes `ready`.

### 6.4 Serve Order

Current code has item-level serving behavior:

#### Kitchen-required items
1. Item reaches `ready_for_pickup`.
2. It appears on serving shelf.
3. Runner/frontdesk marks it `served`.

#### Beverage items
1. Beverage item starts at `pending`.
2. Frontdesk marks it `preparing`.
3. Frontdesk marks it `ready`.
4. Frontdesk marks it `served`.

### 6.5 Complete Order

Implemented in `OrderServiceImpl#completeOrder`.

Step-by-step:
1. Load order.
2. Require current order status to be one of:
   - `submitted`
   - `preparing`
   - `ready`
3. For kitchen tasks on that order:
   - `ready_for_pickup` tasks are advanced to `served`
   - `pending` and `in_progress` tasks are cancelled
4. For frontdesk beverage items on that order:
   - `ready` items are advanced to `served`
   - `pending` and `preparing` items are cancelled
5. Change status to `completed`.
6. Set `completed_at`.
7. Save order.
8. Publish realtime event `order.completed`.

Current frontend implication:
- The ordering page calls the backend menu catalog API for menu reads only.
- The ordering page now uses real backend draft-order APIs for:
  - create/reuse draft
  - reopen submitted/preparing order for the same table slot
  - add draft item
  - update draft item
  - update draft quantity
  - remove draft item
  - cancel draft order
  - submit draft order
- For submitted/preparing orders, item-level edits are already written to the same order immediately; the `Update Order` button is a frontend confirmation action rather than a second write API call.
- After a successful submit response, the frontend returns to the table board instead of remaining in editable draft mode.
- Re-entering the same slot after submit is intended to reopen the same submitted/preparing order rather than create a new draft.
- Cancel order releases the local table slot after the backend draft order is cancelled.
- Order completion / end-table behavior from the ordering page is still `TODO`.

### 6.6 Cancel Order

Implemented in `OrderServiceImpl#cancelOrder`.

Current behavior:
1. Completed and already-cancelled orders cannot be cancelled again.
2. Draft orders can be cancelled.
3. Submitted or preparing orders can be cancelled only if their kitchen tasks have not started.
4. Related pending kitchen tasks and beverage items are cancelled where applicable.
5. Order status becomes `cancelled`.
6. Publish realtime event `order.cancelled`.

### 6.7 Payment

- Payment flow in current code: `NOT IMPLEMENTED`

### 6.8 Pickup / Handoff Board

1. Kitchen task reaches `ready_for_pickup`.
2. Backend publishes realtime event `kitchen_task.ready_for_pickup`.
3. Frontdesk pickup board receives the event on `/topic/stores/{store_id}/kds/serving-shelf`.
4. Frontend refreshes only the affected order from `GET /api/v1/kds/serving-shelf?store_id=1`.
5. If the order is dine-in or pickup and still has ready shelf items, a pickup card appears or updates.
6. Frontdesk taps `COMPLETE` on one item row.
7. Frontend calls `POST /api/v1/kitchen-tasks/{taskId}/served`.
8. The served item is removed from the pickup board immediately.
9. If no ready shelf items remain for that order, the whole card disappears.

## 7. Realtime (WebSocket)

### 7.1 Infrastructure

Configured in `WebSocketConfig.java`:
- STOMP endpoint: `/ws`
- SockJS endpoint: `/ws`
- Application destination prefix: `/app`
- Broker prefix: `/topic`

### 7.2 Topic Pattern

Actual topic pattern in code:

```text
/topic/stores/{store_id}/{topic_suffix}
```

### 7.3 Topic Suffixes

Defined in `RealtimeTopics.java`:
- `frontdesk/orders`
- `frontdesk/beverages`
- `kds/noodle-display`
- `kds/hot-kitchen`
- `kds/pass`
- `kds/serving-shelf`
- `history`

### 7.4 Event Payload

`RealtimeUpdateMessage` fields:

```json
{
  "event_type": "string",
  "store_id": 1,
  "order_id": 1,
  "order_item_id": 1,
  "order_status": "string or null",
  "task_status": "string or null",
  "beverage_status": "string or null",
  "is_modified_after_submit": false,
  "happened_at": "timestamp",
  "suggested_topics": ["string"]
}
```

### 7.5 Events Published

#### Order events
- `order.created`
- `order.modified_after_submit`
- `order.submitted`
- `order.ready`
- `order.completed`
- `order.cancelled`

#### Kitchen task events
- `kitchen_task.started`
- `kitchen_task.ready_for_pickup`
- `kitchen_task.served`

#### Beverage events
- `beverage_item.started`
- `beverage_item.ready`
- `beverage_item.served`
- `beverage_item.cancelled`

### 7.6 Trigger Conditions

- Order created -> `order.created`
- Order submitted -> `order.submitted`
- Order becomes ready -> `order.ready`
- Order modified after submit -> `order.modified_after_submit`
- Order completed -> `order.completed`
- Order cancelled -> `order.cancelled`
- Kitchen task started -> `kitchen_task.started`
- Kitchen task ready for pickup -> `kitchen_task.ready_for_pickup`
- Kitchen task served -> `kitchen_task.served`
- Frontdesk pickup board listens specifically to serving-shelf topic messages and refreshes only the affected ready order when `kitchen_task.ready_for_pickup` or `kitchen_task.served` arrives
- Beverage started -> `beverage_item.started`
- Beverage ready -> `beverage_item.ready`
- Beverage served -> `beverage_item.served`
- Beverage cancelled -> `beverage_item.cancelled`

## 8. Important Enums / Constants

### 8.1 Order Status Values Found in Code

Found in `OrderServiceImpl`:
- `draft`
- `submitted`
- `preparing`
- `ready`
- `completed`
- `cancelled`
- `picked_up`

Note:
- `picked_up` exists in code constants/repository filtering.
- No dedicated controller endpoint for a `picked_up` transition exists in current code.

### 8.2 Kitchen Task Status

From `KitchenTaskStatus.java`:
- `pending`
- `in_progress`
- `ready_for_pickup`
- `served`
- `cancelled`

### 8.3 Beverage Status

Used in `FrontdeskBeverageServiceImpl`:
- `pending`
- `preparing`
- `ready`
- `served`
- `cancelled`

### 8.4 Combo Role

Used in `OrderServiceImpl`:
- `main`
- `combo_side`
- `combo_egg`
- `standalone`

### 8.5 Snapshot Category Codes Explicitly Referenced in Logic

Used in `OrderServiceImpl` and `KdsServiceImpl`:
- `DRINK`
- `ALCOHOL`
- `MILK_TEA`

### 8.6 Option Types Explicitly Referenced in Logic

Used in order submission and snapshot/instruction builders:
- `noodle_type`
- `size`
- `addon`
- `remove`
- `soup_base`

### 8.7 Frontend Table Status

From `types/dinein.ts`:
- `available`
- `occupied`
- `alert`

### 8.8 Frontend Seat Status

No standalone frontend seat status enum exists.

Current seat occupancy is represented by whether `seatOrders.A` or `seatOrders.B` exists on a table.

### 8.9 Frontend Service Mode

From `types/dinein.ts`:
- `dine_in`
- `takeout`

## 9. Known Issues / TODO / Missing Parts

This section is based on current code only.

### 9.1 Frontend Gaps

- Order completion / end-table flow is not wired into the visible ordering page yet.
- No payment UI exists.
- No routing beyond the current single-page setup is present.
- The frontend currently hardcodes:
  - `store_id = 1`
  - `X-User-Id = 1`
- The new platform admin UI is intentionally minimal:
  - one `/admin/platform` page
  - JSON editor workflow
  - no advanced form validation, pagination, or bulk operations yet
- Backend draft writes can have a short visibility delay on immediate follow-up `GET /api/v1/orders/{id}` reads; the frontend currently mitigates this with a small retry window for manual refresh reads.
- `GET /api/v1/orders/{id}` can still return stale order-level totals/flags after some submitted/preparing-order edits, even when mutation responses are correct.
- The frontend works around table re-entry by resolving the latest editable order id through the frontdesk order board before fetching full order detail.

### 9.2 Backend Gaps

- Payment flow is not implemented.
- Refund flow is not implemented.
- Authentication is not fully implemented; current authorization depends on `X-User-Id` request header.
- Explicit database foreign key constraints are `UNKNOWN` from code.
- No Flyway or Liquibase migration files were found in the current codebase.
- `production_tasks` has been introduced in additive migration mode, but the system still dual-writes to:
  - `kitchen_tasks`
  - `frontdesk_beverage_items`
  - `production_tasks`
- Platform onboarding is currently template-driven for:
  - stations
  - dining tables
  - menu category structure
  - KDS display configs
  - role setup
- Template-based store creation does not yet clone live menu items/options or historical transactional data.

### 9.3 Order Lifecycle Gaps

- `picked_up` exists in code constants, but no dedicated controller/API transition for `picked_up` was found.

### 9.4 TODO / FIXME Comments

Search result in current codebase:
- No `TODO`, `FIXME`, or `XXX` comments were found in the inspected source files.

### 9.5 Tests Present

Backend tests found:
- `backend/src/test/java/com/restaurant/system/common/auth/AuthorizationServiceTest.java`
- `backend/src/test/java/com/restaurant/system/order/service/impl/OrderServiceImplTest.java`

Frontend tests found:
- `NONE`

## 10. Platformization Phase 1

### 10.1 Goal

The current ramen / noodle restaurant has been preserved as the first onboarded tenant while introducing a platform-ready configuration layer.

This phase is intentionally additive and non-breaking:
- existing `store_id = 1` remains valid
- existing menu, station, user, role, dining, and order data stay attached to `store_id = 1`
- existing APIs for POS, KDS, pickup, and checkout remain unchanged

### 10.2 New Platform Tables

Additive tables now present in the running system:
- `organizations`
- `restaurant_templates`
- `store_kds_display_configs`

These are in addition to previously added:
- `dining_tables`
- `production_tasks`

### 10.3 Current Tenant Seed

Runtime seed now creates and maintains:
- `organization_id = 1`
- organization code: `RAMEN_NOODLE_RESTAURANT`
- organization name: `Ramen / Noodle Restaurant`

The existing store is attached without changing its id:
- `stores.id = 1`
- `stores.organization_id = 1`

### 10.4 Database-Driven Table Board

Frontdesk table layout is no longer frontend-mock-first.

Current runtime behavior:
- frontend requests `GET /api/v1/frontdesk/dining-tables?store_id=1`
- backend returns the configured `dining_tables` rows
- frontend derives slot display from:
  - `dining_tables`
  - active orders

Safe fallback:
- if the dining-table config endpoint fails, the frontend still falls back to local mock table definitions to avoid breaking service during development

### 10.5 Current Template

A default template is seeded from the current restaurant:
- template code: `RAMEN_NOODLE_SHOP_TEMPLATE`
- template name: `Ramen / Noodle Shop Template`

Template payload currently captures:
- default station setup
- default KDS display rules
- default menu category structure
- default dining table layout rules
- default role setup

### 10.6 New Admin APIs

Platform admin APIs are now available under:
- `GET /api/v1/admin/platform/overview?store_id=1`
- `GET/POST/PUT /api/v1/admin/platform/organizations`
- `GET/POST/PUT /api/v1/admin/platform/templates`
- `GET/POST/PUT /api/v1/admin/platform/stores`
- `POST /api/v1/admin/platform/stores/from-template`
- `GET/POST/PUT /api/v1/admin/platform/stations`
- `GET/POST/PUT /api/v1/admin/platform/dining-tables`
- `GET/POST/PUT /api/v1/admin/platform/menu/categories`
- `GET/POST/PUT /api/v1/admin/platform/menu/items`
- `GET/POST/PUT /api/v1/admin/platform/menu/item-options`
- `GET/POST/PUT /api/v1/admin/platform/kds-configs`
- `GET/POST/PUT /api/v1/admin/platform/users`
- `GET/POST/PUT /api/v1/admin/platform/roles`

### 10.7 New Admin UI

A minimal admin management page is available at:
- `/admin/platform`

Current UI characteristics:
- overview-based loading from the live backend
- JSON editor driven create/update workflow
- template-based store creation form
- intentionally minimal operational UI, suitable for solo-developer MVP maintenance

### 10.8 Current KDS / Screen Config Seed

Per-store KDS/screen config is now seeded in `store_kds_display_configs` for:
- `FRONTDESK_TABLE_BOARD`
- `FRONTDESK_MENU`
- `KDS_GRAB`
- `KDS_HOT_KITCHEN`
- `KDS_NOODLE_MONITOR`
- `PICKUP_BOARD`

This is the first step in moving restaurant-specific screen behavior out of hardcoded frontend defaults and into database-driven configuration.

### 10.9 Owner Admin Console

A separate owner/manager-facing admin shell is now available at:
- `/admin/dashboard`

This is intentionally distinct from:
- `/admin/platform`

Current role split:
- `Platform Admin`
  - software-provider / developer operations
  - tenant, template, and low-level configuration management
- `Owner Admin Console`
  - restaurant owner / manager experience
  - operational business dashboard
  - no developer-oriented configuration workflow

Current Owner Admin Console layout:
- left sidebar
  - `Home`
  - `Stores`
  - `Menu Management`
  - `Reports`
  - `Integrations`
  - `Settings`
- top header with:
  - current organization context
  - store selector
  - date range selector:
    - `Today`
    - `Week`
    - `Month`
  - compare toggle:
    - previous period on/off

Current owner routes also include:
- `/admin/menu/items`
  - menu maintenance
- `/admin/settings/printing`
  - Print Center
- `/admin/settings/tables`
  - dining table add/edit workflow for owners/managers
  - live clock

Current store selector behavior:
- `All Stores`
- each individual store under the current organization

Current data source behavior:
- organization/store seed data is loaded from the live backend via:
  - `GET /api/v1/admin/platform/overview?store_id=1`
- owner analytics are loaded from the live backend via:
  - `GET /api/v1/admin/dashboard`
- owner dashboard query params:
  - `organization_id`
  - `store_id`
  - `range=today|week|month`
  - `compare=true|false`
- the owner dashboard is no longer mock-only

Current dashboard widgets:
- KPI cards:
  - `Today Sales`
  - `Today Orders`
  - `Average Order Value`
  - `Active Orders`
  - each KPI includes percentage change vs the previous period
- `Alerts & Insights`
- `Sales Trend`
- `Top Selling Items`
- `Worst Items`
- `Order Status`
- `Sales by Hour`
- `Sales by Store`
- `Recent Orders`

Current owner analytics behavior:
- `Sales Trend`
  - uses real completed-order data
  - `Today` renders hourly points
  - `Week` renders daily points
  - `Month` renders weekly points
- `Top Selling Items`
  - shows quantity and revenue
- `Worst Items`
  - ranks lowest-performing items by revenue
- `Order Status`
  - shows `Pending / Preparing / Ready` counts from active orders
- `Alerts & Insights`
  - detects sales drops greater than 15%
  - detects trending items based on quantity change vs the previous period
  - detects low inventory when `current_stock <= safety_stock`
- `Sales by Store`
  - shows per-store sales, previous sales, change percentage, and active order count
- `Recent Orders`
  - is clickable
  - opens `/frontdesk/order?orderId={id}`
  - the checkout / order lookup page now respects this `orderId` query param as the initial selected order

Current non-home sections:
- present as layout-ready placeholders
- no deep CRUD/reporting logic yet

### 10.10 Analytics Data Layer

The backend now includes a dedicated `analytics` module for pre-aggregated owner-reporting data.

Current analytics package:
- `backend/src/main/java/com/restaurant/system/analytics/entity`
- `backend/src/main/java/com/restaurant/system/analytics/repository`
- `backend/src/main/java/com/restaurant/system/analytics/service`
- `backend/src/main/java/com/restaurant/system/analytics/controller`

Current analytics summary tables:
- `sales_daily_summary`
  - daily sales/order rollup per store and organization
  - fields include:
    - `summary_date`
    - `gross_sales`
    - `net_sales`
    - `order_count`
    - `completed_order_count`
    - `cancelled_order_count`
    - `average_order_value`
- `sales_hourly_summary`
  - hourly sales rollup for a single operating date
  - fields include:
    - `summary_date`
    - `hour_of_day`
    - `sales_amount`
    - `order_count`
- `menu_item_sales_summary`
  - per-item sales rollup by date
  - fields include:
    - `menu_item_id`
    - `item_name_snapshot_zh`
    - `item_name_snapshot_en`
    - `quantity_sold`
    - `sales_amount`
    - `order_count`
- `store_performance_summary`
  - daily store comparison snapshot
  - fields include:
    - `sales_amount`
    - `order_count`
    - `average_order_value`
    - `active_order_count`
- `analytics_alerts`
  - persisted analytics insight records
  - fields include:
    - `alert_type`
    - `severity`
    - `title`
    - `message`
    - `metric_value`
    - `comparison_value`
    - `is_resolved`

Current aggregation service:
- `AnalyticsAggregationService`
- implementation:
  - `AnalyticsAggregationServiceImpl`

Current rebuild behavior:
- `POST /api/v1/admin/analytics/rebuild?date=YYYY-MM-DD`
- optional:
  - `store_id`
- if `store_id` is omitted, the service rebuilds all stores
- rebuild currently:
  - loads raw `orders`
  - loads raw `order_items`
  - writes daily summary rows
  - writes hourly summary rows
  - writes item sales summary rows
  - writes store performance summary rows
  - writes analytics alert rows

Current source-of-truth rules for aggregation:
- completed sales metrics use `orders.status = completed`
- completed sales date uses `orders.completed_at`
- cancelled-order count uses `orders.status = cancelled`
- cancelled date uses `orders.updated_at`
- item sales are aggregated from `order_items` that belong to completed orders
- inventory alerts read live `inventory_items.current_stock` and `inventory_items.safety_stock`

Current rebuild query rule:
- `rebuild(date, store_id)` now queries completed sales rows with:
  - `store_id = :storeId`
  - `status = 'completed'`
  - `DATE(completed_at) = :date`
- summary rows for the same `summary_date + store_id` are deleted before reinsertion
- `sales_daily_summary.order_count` now counts completed orders only
- debug logs now print:
  - target date
  - store id
  - completed orders found
  - total gross sales
  - total net sales
  - summary rows inserted

Current analytics summary read API:
- `GET /api/v1/admin/analytics/summaries?store_id=1&range=today|week|month`
- optional:
  - `organization_id`
- current response includes:
  - `sales_daily_summaries`
  - `sales_hourly_summaries`
  - `menu_item_sales_summaries`
  - `store_performance_summaries`
  - `analytics_alerts`

Current scheduling behavior:
- Spring scheduling is enabled at application level with `@EnableScheduling`
- a daily analytics rebuild job now runs automatically for yesterday:
  - cron: `0 20 0 * * *`
  - timezone: `America/Toronto`

Current owner dashboard read strategy:
- owner dashboard still uses the existing API:
  - `GET /api/v1/admin/dashboard`
- dashboard now reads from analytics summary tables where possible
- current priority:
  - if current-day summary coverage exists for the selected scope, use summary tables for:
    - KPI sales/order/AOV
    - sales trend
    - top items
    - worst items
    - store comparison
    - persisted analytics alerts
  - always use live raw data for:
    - active orders KPI
    - order status panel
    - recent orders
    - low-inventory inspection fallback
- if current-day summary data does not exist yet, dashboard falls back to raw `orders` / `order_items`

Current scope protection:
- this analytics upgrade does not change:
  - POS ordering behavior
  - KDS behavior
  - Pickup / handoff behavior
  - Platform Admin behavior
- it is a backend data-layer upgrade only

### 10.11 Reports Module Design

Current owner reports routes:
- `/admin/reports/sales`
- `/admin/reports/items`
- `/admin/reports/stores`

Current reports module location:
- `frontend/src/features/reports`

Current report pages:
- `SalesReportPage`
- `ItemSalesReportPage`
- `StoreComparisonReportPage`

Current shared report components:
- `OwnerAdminReportsShell`
- `ReportsTopBar`
- `ReportMetricCard`
- `ReportPanel`
- `ReportTrendChart`
- `ReportEmptyState`

Current report data source rule:
- reports consume analytics summary APIs only
- reports do not query raw `orders`
- reports do not query raw `order_items`
- reports do not use the owner dashboard raw fallback path

Current analytics report API usage:
- `GET /api/v1/admin/analytics/summaries`

Current supported query parameters for reports:
- `organization_id`
- `store_id`
- `range=today|week|month|custom`
- `anchor_date=YYYY-MM-DD`
- `start_date=YYYY-MM-DD`
- `end_date=YYYY-MM-DD`

Current behavior of report date windows:
- `today`
  - current period uses today
  - compare mode uses previous day through `anchor_date`
- `week`
  - current period uses the current Monday-Sunday window
  - compare mode uses the previous Monday-Sunday window through `anchor_date`
- `month`
  - current period uses the current calendar month
  - compare mode uses the previous calendar month through `anchor_date`
- `custom`
  - current period uses `start_date` + `end_date`
  - compare mode uses the immediately preceding window with the same duration

Current reports data consumption:
- Sales Report
  - `sales_daily_summary`
  - `sales_hourly_summary`
- Item Sales Report
  - `menu_item_sales_summary`
- Store Comparison Report
  - `store_performance_summary`

Current empty-data rule:
- if analytics summary data does not exist for the selected scope or period:
  - report pages show an empty state
  - report pages do not fall back to raw order queries

Current report date-axis behavior:
- reports use `start_date` + `end_date` returned by analytics summaries as the display window
- `Sales Report` fills missing dates in the selected window with zero-value rows on the frontend
- this applies to:
  - `week`
  - `month`
  - `custom`
- result:
  - the daily summary table always shows every day in the selected period
  - the sales trend chart always shows a continuous day sequence for the selected period
- `Sales Report` KPI totals are also computed from this visible filled date sequence:
  - `Total Sales` = sum of visible daily sales rows
  - `Order Count` = sum of visible daily completed-order counts
  - `Average Order Value` = `Total Sales / Order Count`
- this zero-fill behavior is presentation-only
- reports still read only analytics summary tables and do not query raw order data

Current hourly chart readability rule:
- `today` uses the full `00:00-23:00` hourly series from `sales_hourly_summary`
- the sales trend chart suppresses repeated currency labels under every bar
- hourly x-axis shows sampled hour ticks to avoid overlap on laptop-width screens
- exact hourly value remains available through chart hover/title text and the hourly breakdown table

Current loading/caching rule:
- analytics summary responses are cached on the frontend per:
  - organization
  - store
  - range
  - anchor/custom date window
- cache is read-only and only affects report rendering performance
- cache does not change analytics values or business logic

Current navigation integration:
- owner dashboard `Reports` sidebar entry now routes to:
  - `/admin/reports/sales`
- home launcher page also links to:
  - sales report
  - item sales report
  - store comparison report

Current scope protection:
- this reports module upgrade does not modify:
  - POS ordering
  - KDS screens
  - Frontdesk table flow
  - Platform Admin
  - analytics aggregation logic
- this step adds a reporting layer on top of existing analytics summary tables only

### 10.12 Print Center Phase 1

Current Print Center route:
- `/admin/settings/printing`

Current Print Center purpose:
- provide a store-level multi-printer foundation
- keep printer IP/port out of order and KDS controllers
- support future printer routing by business module
- support future receipt template editing without redesigning the print data model

Current Phase 1 database additions:
- `printer_configs`
  - store-level printer registry
  - fields:
    - `id`
    - `store_id`
    - `name`
    - `ip_address`
    - `port`
    - `printer_type`
    - `enabled`
    - `font_size`
    - `font_size_mode`
      - legacy compatibility field from the temporary diagnostic implementation
      - production printing now reads `font_size`
    - `paper_width_mm`
    - `timeout_ms`
    - `created_at`
    - `updated_at`
- `printer_assignments`
  - module-to-printer routing
  - assignment-level print preferences override physical-printer defaults for that module
  - fields:
    - `id`
    - `store_id`
    - `printer_id`
    - `module_code`
    - `enabled`
    - `font_size`
    - `created_at`
    - `updated_at`
- `receipt_templates`
  - future-ready template storage placeholder
  - fields:
    - `id`
    - `store_id`
    - `template_code`
    - `template_name`
    - `template_json`
    - `is_default`
    - `created_at`
    - `updated_at`

Phase A11 Printing Display Rule additions:
- `printing_display_rule_sets`
  - Store-scoped canonical display-rule container
  - one active revision per Store
  - no physical printer endpoint, device credential, source Store ID, order
    data, customer PII, payment data, or PrintJob runtime payload
- `printing_display_rule_revisions`
  - versioned structured display-rule content
  - deterministic `fingerprint_sha256`
  - draft/published lifecycle
  - published content is protected from rewrite; new edits create a later
    revision
- `print_jobs`
  - `printing_rule_revision_id`
  - `printing_rule_fingerprint`
  - these fields record which display-rule revision was used for new rendered
    output; `rendered_text_snapshot` remains the primary frozen reprint
    artifact
  - `printing_rule_fingerprint` is a PostgreSQL fixed-length SHA-256
    fingerprint column and the JPA entity must keep an explicit `CHAR` JDBC
    mapping so cloud schema validation accepts the deployed column type without
    rewriting Flyway history

Current store-level global print flag:
- `stores.printing_enabled`
- this is the store-wide master gate for Print Center
- module assignment still applies underneath the global switch

Current supported module codes:
- `GRAB`
- `FRONTDESK_RECEIPT`
- `HOT_KITCHEN`
- `COLD_KITCHEN`
- `BAR`
- `TAKEOUT_RECEIPT`

Current Phase 1 active modules:
- `GRAB`
- `FRONTDESK_RECEIPT`

Current default local printer seed for store `1`:
- printer name:
  - `Main Print Center Printer`
- printer IP:
  - `192.168.2.200`
- printer port:
  - `9100`
- printer type:
  - `ESC_POS_TCP`

Current backend Print Center module location:
- `backend/src/main/java/com/restaurant/system/printing`

Current backend Print Center structure:
- `controller`
  - `OwnerPrintingController`
- `service`
  - `PrinterConfigService`
  - `PrinterAssignmentService`
  - `PrintDispatcherService`
  - `PrintingDisplayRuleService`
- `service/impl`
  - `PrinterConfigServiceImpl`
  - `PrinterAssignmentServiceImpl`
  - `PrintDispatcherServiceImpl`
- `repository`
  - `PrinterConfigRepository`
  - `PrinterAssignmentRepository`
  - `ReceiptTemplateRepository`
  - `PrintingDisplayRuleSetRepository`
  - `PrintingDisplayRuleRevisionRepository`
- `entity`
  - `PrinterConfig`
  - `PrinterAssignment`
  - `ReceiptTemplate`
- `dto`
  - `PrintCenterOverviewResponse`
  - `PrinterAssignmentUpdateRequest`
  - `PrinterTestRequest`
  - `PrinterTestResponse`
  - `StorePrintingStatusRequest`
  - `PrintRenderRequest`
  - `PrintingDisplayRuleSettingsResponse`
  - `PrintingDisplayRuleDraftRequest`
  - `PrintingDisplayRulePublishRequest`
  - `PrintingDisplayRuleValidationResponse`
  - `PrintingDisplayRulePreviewRequest`
  - `PrintingDisplayRulePreviewResponse`
- `transport`
  - `PrinterTransport`
  - `EscPosTcpPrinterTransport`
- `renderer`
  - `ReceiptRenderer`
  - `GrabReceiptRenderer`
  - `FrontdeskReceiptRenderer`

Current transport architecture:
- Print Center currently supports:
  - `ESC_POS_TCP`
- `EscPosTcpPrinterTransport` opens a TCP socket to the configured IP/port
- ESC/POS init + cut commands are handled inside the transport layer
- emphasized receipt / ticket lines respect assignment-level `font_size` first, then per-printer `font_size`
- production renderers do not write ESC/POS font bytes directly
- `EscPosTcpPrinterTransport` converts `PrintMarkup.doubleHeight(...)` content into the configured ESC/POS font command for the module assignment or assigned printer
- current supported `font_size` values:
  - `XS`
    - `GS ! 0x00`
  - `SMALL`
    - `GS ! 0x11`
  - `MEDIUM`
    - `GS ! 0x22`
  - `LARGE`
    - `GS ! 0x33`
  - `XL`
    - `GS ! 0x44`
- default `font_size`:
  - `MEDIUM`
- current font-size resolution priority:
  1. `printer_assignments.font_size`
  2. `printer_configs.font_size`
  3. `MEDIUM`
- after each enlarged line, transport resets font mode with:
  - `GS ! 0x00`

Current dispatch architecture:
- business modules do not look up printer IPs directly
- `PrintDispatcherService` receives:
  - `module_code`
  - `store_id`
  - `order_id`
- it resolves:
  - store global print enable state
  - module assignment
  - assigned printer
  - correct receipt renderer
  - correct transport

Phase A11 display-rule architecture:
- display rules are resolved before rendering and passed to renderers as a
  `PrintingDisplayRuleContext`
- `GRAB`, `FRONTDESK_RECEIPT`, and `HOT_KITCHEN` use their corresponding
  Store-owned output columns; customer labels and kitchen shorthand stay separate
- `KitchenSpicinessDisplayResolver` is shared by GRAB task-snapshot creation,
  HOT_KITCHEN rendering and rule preview. It reads the rule before legacy
  suppression: a nonblank `NO_SPICY` output such as `（走s）` is honored, an
  explicit empty string hides the token, and a missing/null output uses the
  existing fallback. Stable code matching works even without a Chinese label
- the unchanged default NO_SPICY kitchen outputs are empty; a Store's private
  revision does not change another Store, the global defaults or Profile artifacts
- missing aliases fall back to submitted order/menu snapshots
- display rules do not choose printers, change assignments, alter routing
  eligibility, mutate order totals, alter PrintJob state, contact devices, or
  access other Stores
- single job reprint still prefers `print_jobs.rendered_text_snapshot`
- order-level reprint resolves the most recent captured revision for that
  Store/order/module when available, otherwise its current Store context. GRAB
  still consumes frozen kitchen-task instructions; HOT_KITCHEN can rebuild its
  module wording from option snapshots and that selected revision. New rules
  do not rewrite old tasks or jobs, including already queued PAD_DIRECT bytes
- rule preview is render-only. Its spicy wording shares the runtime resolver;
  preview itself does not prove device output, order routing or full-receipt layout

Current async/safety rule:
- printing is dispatched after transaction commit
- printing runs on a dedicated background executor:
  - `printTaskExecutor`
- printing errors are logged
- printing errors do not block:
  - order submission
  - KDS update
  - frontdesk checkout completion

Current Phase 1 trigger points:
- `GRAB`
  - triggered after `OrderServiceImpl.submitOrder(...)`
- `FRONTDESK_RECEIPT`
  - triggered after `OrderServiceImpl.submitOrder(...)`
  - no longer triggered after `OrderServiceImpl.completeOrder(...)`

Current duplicate-print guard:
- `submitOrder(...)` only allows printing from `draft -> submitted`
- a second submit attempt fails because only draft orders can be submitted
- `GRAB` and `FRONTDESK_RECEIPT` are dispatched as two separate after-commit tasks during submit
- if one module print fails, the other module dispatch still continues independently
- `completeOrder(...)` still keeps business completion rules, but it no longer triggers `FRONTDESK_RECEIPT`
- Phase 1 therefore has basic duplicate-print protection at the business action level

Current Print Center priority order:
1. `stores.printing_enabled`
   - global store-wide master gate
2. `printer_assignments.enabled`
   - per-module enable gate
3. `printer_assignments.printer_id`
   - module must point to a real printer
4. `printer_configs.enabled`
   - assigned printer itself must be enabled
5. `printer_assignments.font_size`
   - optional module-specific font size
   - if blank, `printer_configs.font_size` is used
- if any layer above blocks printing, dispatch is skipped without breaking business flow

Current skip behavior:
- if global printing is disabled:
  - all module printing is skipped for that store
- if a module assignment is disabled:
  - that module is skipped even if global printing is enabled
- if no printer is assigned:
  - that module is skipped
- if the assigned printer is disabled:
  - that module is skipped

Current GRAB ticket content:
- table number or pickup number
- order type
- item name
- quantity
- special instructions/customizations
- submitted or created time if available
- no order number
- current GRAB renderer prints kitchen-task content only:
  - item name from `kitchen_tasks.item_name_snapshot_zh/en`
  - customization text from `kitchen_tasks.special_instructions_snapshot`
- item notes are printed as a separate line under the corresponding item:
  - `备注：{order_items.notes}`
- `OrderServiceImpl.buildKitchenSecondaryParts(...)` intentionally excludes item notes from the kitchen-task special-instruction snapshot so notes do not duplicate in GRAB output
- `FRONTDESK_RECEIPT` does not read or print `order_items.notes`
- current text layout:
  - centered `GRAB TICKET`
  - divider line
  - `Table/Pickup: ...`
  - `Order Type: ...`
  - `Submitted: ...` or `Created: ...`
  - divider line
  - GRAB item rows now use transport-level ESC/POS double-height mode for kitchen readability
  - GRAB item sorting is now kitchen-facing and module-specific:
    - `COLD` / side items first
    - `DEEPFRIED` items second
    - `NOODLE` and `WOK` items after that
    - any remaining fallback task types last
  - GRAB item rendering now prefers the kitchen shorthand when it already represents the real production instruction
    - example:
      - old:
        - `传统牛肉面 x1`
        - `大二（s） | +蛋 +葱 走香 走牛`
      - new:
        - `大二（s） | +蛋 +葱 走香 走牛 x1`
    - side-item shorthand also suppresses duplicated parent names when the shorthand is the real kitchen label
      - old:
        - `拌黄瓜 x1`
        - `黄瓜`
      - new:
        - `黄瓜 x1`
  - one GRAB item block now prints as:
    - primary kitchen-facing line in double-height mode:
      - `{kitchen_shorthand_or_item_name} x{quantity}`
    - optional secondary line in double-height mode only if the special instruction is modifier-only and should remain separate
      - `  {special_instructions_snapshot}`
  - divider line
  - `No order number printed.`

Current GRAB ticket target example:

```text
GRAB TICKET
Table/Pickup: T2
Order Type: Dine-in
Submitted: 2026-05-28 23:18
---------------------------
黄瓜 x1
炸春卷 x1
炸馒头 x1

大二（s） | +蛋 +葱 走香 走牛 x1
中素 x1
中酸大宽 x1
--------------------------------
No order number printed.
```

Current GRAB layout behavior notes:
- Chinese output is expected to use the printer-configured transport encoding
- the current local RP820 recommendation remains:
  - `text_encoding = GBK`
- GRAB ticket layout changes do not modify:
  - printer assignment routing
  - module dispatch architecture
  - frontdesk receipt rendering

Current frontdesk receipt content:
- enlarged table number or pickup number header; no `FRONTDESK RECEIPT` title
- `Order Type: Takeout` only for takeout / pickup orders
- one item block per sold unit/bowl, with Chinese soup-noodle size prefixes such
  as `中碗牛肉面`, `大碗蔬菜面` and `1* combo 大碗牛肉面`
- noodle-type line, customer-facing `辣度: ...`, Combo egg/side selections,
  chargeable options and the item's own note when present
- explicit `汤底：...` for a recorded soup choice, including zero-price choices.
  Identification uses frozen `SOUP_BASE` group, legacy `soup_base` type, then
  known legacy stable codes when both metadata fields are absent. The label
  uses only the FRONTDESK_RECEIPT dictionary column or frozen bilingual label;
  GRAB/HOT_KITCHEN shorthand is never substituted. Ordinary beef noodles with
  no soup choice gain no soup line. An old `vegetable_noodle` snapshot without
  a recorded soup selection prints `汤底：未记录`, never an assumed vegetarian broth
- a soup choice shown on its own line is not duplicated among chargeable options
- zero-priced ordinary Remove instructions remain kitchen-facing; Combo-side
  Remove instructions retain their established position under the selected side
- zero-priced included Combo parts do not become separate priced item rows
- money, subtotal, tax, total and submitted/created time; no order-number/debug line

Current frontdesk receipt totals source:
- full receipt subtotal and total come from `orders.subtotal_amount` and
  `orders.total_amount`; displayed tax is their persisted difference, labeled
  `Tax (14.975%)`
- Update receives only the exact `order_update_batch_id`, prints `UPDATED` /
  `Added items only`, and calculates batch subtotal from those stored line
  amounts plus the existing `TaxCalculator` 14.975% HALF_UP tax
- per-bowl money is allocated from the persisted `order_items.line_amount` in
  integer cents. Any indivisible remainder is assigned to earlier bowl blocks,
  so the printed blocks sum exactly to the stored line total. It is not read
  from the base `unit_price`, recomputed from today's menu or corrected by
  adding Size/Combo deltas in the renderer
- order-level full reprint uses the complete current persisted order; source-job
  reprint keeps the original frozen rendered text. Historical charged amounts
  remain unchanged even if a historical calculation was incorrect

Current owner admin APIs:
- `GET /api/v1/admin/printing?store_id=1`
  - print center overview
- `GET /api/v1/admin/printing/printers?store_id=1`
  - list printers
- `POST /api/v1/admin/printing/printers`
  - create printer
- `PUT /api/v1/admin/printing/printers/{id}`
  - update printer
- `DELETE /api/v1/admin/printing/printers/{id}?store_id=1`
  - soft disable printer
- `PUT /api/v1/admin/printing/status`
  - update global store print enabled flag
- `GET /api/v1/admin/printing/assignments?store_id=1`
  - list module assignments
- `PUT /api/v1/admin/printing/assignments/{moduleCode}`
  - update one module assignment
- `POST /api/v1/admin/printing/printers/test`
  - send a simple test ticket
- `POST /api/v1/admin/printing/printers/font-size-test`
  - send one current-font-size test ticket using that printer's saved `font_size`
- `POST /api/v1/admin/printing/modules/test`
  - send a module-routed test ticket using the currently assigned printer
  - currently used for `FRONTDESK_RECEIPT`
- `POST /api/v1/admin/printing/printers/encoding-test`
  - send temporary Chinese encoding comparison tickets for:
    - `UTF-8`
    - `GBK`
    - `GB2312`
- `POST /api/v1/admin/printing/grab-font-test`
  - send temporary GRAB font size comparison tickets for:
    - `FONT TEST A`
    - `FONT TEST B`
    - `FONT TEST C`
    - `FONT TEST D (3X)`
    - `FONT TEST E (4X)`
- `GET /api/v1/admin/printing/display-rules?store_id=1`
  - read active/draft/history Store-scoped Printing Display Rules
- `POST /api/v1/admin/printing/display-rules/validate`
  - validate a structured rule document without publishing or printing
- `POST /api/v1/admin/printing/display-rules/preview`
  - render sanitized preview output without creating orders, PrintJobs, device
    actions or physical printer output
- `POST /api/v1/admin/printing/display-rules/draft`
  - save a draft display-rule revision
- `POST /api/v1/admin/printing/display-rules/publish`
  - publish a valid draft as the Store's active display-rule revision

Current frontend Owner Admin page:
- `frontend/src/features/owner-admin/PrintingSettingsPage.tsx`

Current frontend page sections:
- `Print Center Status`
  - global enable/disable for the store
- `Printer List`
  - add printer
  - edit printer
  - disable printer
  - test print
  - encoding test
  - current font size test
  - GRAB font size test
  - per-printer `font_size` selector with 5 modes:
    - `XS`
    - `SMALL`
    - `MEDIUM`
    - `LARGE`
    - `XL`
  - show IP/port
  - show text encoding
  - show selected font size
  - optional ESC/POS code page
- `Printer Assignment`
  - editable in Phase 1:
    - `GRAB`
    - `FRONTDESK_RECEIPT`
  - each assignment row can configure:
    - assigned printer
    - enabled/disabled
    - assignment-level `font_size`
  - active assignment rows also include module test buttons:
    - `Test GRAB`
    - `Test FRONTDESK_RECEIPT`
    - this tests the currently assigned printer rather than a manually selected printer row
  - reserved for future:
    - `HOT_KITCHEN`
    - `COLD_KITCHEN`
    - `BAR`
    - `TAKEOUT_RECEIPT`

Current menu option price seed values:
- source of truth for runtime seeding:
  - `backend/src/main/java/com/restaurant/system/common/config/RuntimeDataSeeder.java`
- front-end import seed kept in sync:
  - `frontend/src/data/menuImportSeed.ts`
- current target option prices:
  - `套餐` / `Combo` / `Make it Combo`
    - `+5.00`
  - `加面`
    - `+3.99`
  - `加蛋`
    - `+1.99`
  - `加肉`
    - `+6.99`
  - `加上海青`
    - `+3.00`
- default startup behavior does not update existing `menu_item_options.price_delta`
- existing Admin-managed option prices are preserved across restart
- missing options are inserted on startup when `app.seed.runtime-enabled=true`
- `syncTargetOptionPrices()` only runs when `app.seed.force-overwrite=true`
- new order options freeze the selected effective catalog quote; Size/Combo
  deltas are Store policy projections, linked Add-ons use the canonical Store
  Add-on authority, and linked Removes are free. Raw compatibility option
  copies are not a second price source
- order totals continue to use persisted order item and option amounts from the order flow

Current runtime seed controls:
- `app.seed.runtime-enabled=true`
  - run startup seed
- `app.seed.runtime-enabled=false`
  - skip `RuntimeDataSeeder` entirely
- `app.seed.force-overwrite=false`
  - default
  - insert missing seed records only
  - skip existing menu categories, menu items, menu item options, dining tables, KDS configs, restaurant templates, and printer assignments
  - do not deactivate records that are not present in seed data
- `app.seed.force-overwrite=true`
  - force demo/test reset behavior
  - overwrite configured seed records
  - allow target option price sync
  - allow seed-driven dining-table deactivation

Current phase boundary:
- this Print Center step does not modify:
  - POS ordering UI behavior
  - KDS screen interaction logic
  - Frontdesk operational flow
  - analytics aggregation
  - receipt template editor UI
- this step adds a future-ready print routing foundation with Phase 1 live printing on:
  - `GRAB`
  - `FRONTDESK_RECEIPT`

Current local testing setup:
- default seeded local test printer for store `1`:
  - `192.168.2.200:9100`
- if the database is fresh, startup seed inserts:
  - the default printer row
  - module assignments for all supported module codes
  - active default assignments for:
    - `GRAB`
    - `FRONTDESK_RECEIPT`
  - existing assignments are now preserved across restart; startup seed no longer overwrites a manually selected printer assignment
- local print-center setup steps:
  1. open `/admin/settings/printing`
  2. confirm store printing is enabled
  3. confirm an enabled printer exists with:
     - IP `192.168.2.200`
     - port `9100`
     - type `ESC_POS_TCP`
     - text encoding `GBK`
     - preferred `font_size` for that physical printer
  4. confirm `GRAB` is assigned to its intended printer and enabled
  5. confirm `FRONTDESK_RECEIPT` is assigned to its intended printer and enabled
  6. run row-level `Test Print` for a raw printer connectivity check
  7. run `Test FRONTDESK_RECEIPT` inside the `FRONTDESK_RECEIPT` assignment row to verify module routing and receipt formatting together
  8. run `Encoding Test` to compare:
     - `UTF-8`
     - `GBK`
     - `GB2312`
  9. run `GRAB Font Size Test` to compare:
     - `ESC ! 0x10`
     - `ESC ! 0x30`
     - `GS ! 0x11`
     - `GS ! 0x22`
     - `GS ! 0x33`
  10. submit a draft order to test:
     - `GRAB`
     - `FRONTDESK_RECEIPT`
  11. complete an order only to verify business completion flow, not receipt auto-print

Current dining-table ordering rule:
- all frontdesk dining-table APIs now apply natural table-code sorting centrally in the backend
- sort behavior:
  - letter prefix first
  - numeric portion ascending
  - suffix next
  - raw fallback string last
- example:
  - `T1`
  - `T2`
  - `T3`
  - `...`
  - `T10`
  - `T11`
  - `T12`
- implementation lives in:
  - `PlatformAdminServiceImpl.getDiningTables(...)`
- this keeps both owner-admin table management and frontdesk table-board screens aligned on the same natural ordering

Current active dining-table seed for store `1`:

| Code | Name | Area | Config | Capacity | Status |
| ---- | ---- | ---- | ------ | -------: | ------ |
| T12 | 10 | Main Hall | Split | 4 | Active |
| T12 | 11 | Main Hall | Split | 4 | Active |
| T1 | 1里 | Main Hall | Single | 4 | Active |
| T9 | 7 | Main Hall | Single | 4 | Active |
| T10 | 8 | Main Hall | Single | 4 | Active |
| T11 | 9 | Main Hall | Single | 4 | Active |
| T2 | 1外 | Main Hall | Split | 4 | Active |
| T3 | 2里 | Main Hall | Single | 4 | Active |
| T4 | 2外 | Main Hall | Split | 4 | Active |
| T5 | 3 | Patio | Split | 4 | Active |
| T6 | 4 | Patio | Split | 4 | Active |
| T7 | 5 | Window | Split | 4 | Active |
| T8 | 6 | Window | Single | 4 | Active |

Seed behavior:
- `RuntimeDataSeeder.seedDiningTables()` inserts missing defaults only when `app.seed.force-overwrite=false`.
- Existing dining-table rows are not renamed, moved, reconfigured, resized, activated, or deactivated by default.
- Rows outside this configured set are preserved by default.
- Full seed synchronization and deactivation only happens when `app.seed.force-overwrite=true`.
- Duplicate table codes are currently allowed because the live restaurant uses two `T12` entries with different display names.

### 10.12.1 Frontdesk Ordering Concurrency Notes

Current `/frontdesk/menu` isolation model:
- versioned IndexedDB menu/draft/outbox storage is scoped by account,
  Organization, Store and local draft identity
- submitted-order identity and access remain backend-authoritative by Store
  and order/table/pickup context; local persistence is not server confirmation
- frontend hook:
  - `useDraftOrder`
- backend lookup:
  - `GET /api/v1/orders/open-editable`
- dedicated workstation routes are available:
  - `/frontdesk/menu/a`
  - `/frontdesk/menu/b`
- workstation routes share the same backend order model but keep each iPad on a stable frontdesk URL

Current safe behavior:
- two iPads can open different tables at the same time
- different tables do not share draft state
- browser recovery uses persisted local drafts and frozen quotes; clients must
  preserve draft/outbox identity and never assume that another tab is an
  independent server order
- the table board now subscribes to realtime `frontdesk/orders` updates and also polls every 4 seconds as a fallback, so table occupancy changes appear quickly across workstation pages

Current same-table behavior:
- two iPads opening the same table attach to the same backend editable order
- this is intentional current behavior, not isolated forked carts
- once one iPad submits the draft:
  - backend prevents a second successful `submitOrder(...)`
  - duplicate GRAB / FRONTDESK_RECEIPT auto-print is blocked by order status because only `draft` orders can be submitted
- current frontend now also has a local in-flight submit guard inside `useDraftOrder`

Current limitation:
- same-table concurrent editing is still last-write-wins at the backend editable-order level
- there is no optimistic locking or editor-presence indicator yet
- if two iPads edit the same table simultaneously after one side submits, they are still collaborating on the same backend order rather than on isolated copies

Temporary GRAB font size diagnostic:
- Owner Admin button:
  - `GRAB Font Size Test`
- current purpose:
  - compare kitchen ticket readability on RP820 before changing production GRAB font mode
- all 3 tickets print the same sample content:

```text
GRAB TICKET

Table/Pickup: T2
Order Type: Dine-in

黄瓜 x1
炸春卷 x1
炸馒头 x1

大二(S) | 走香 走牛 +蛋 +葱
中素
中酸大宽
----
```

- current command set:
  - `FONT TEST A`
    - activate: `1B 21 10`
    - reset: `1B 21 00`
    - meaning:
      - `ESC ! 0x10`
      - double-height only
  - `FONT TEST B`
    - activate: `1B 21 30`
    - reset: `1B 21 00`
    - meaning:
      - `ESC ! 0x30`
      - double-width + double-height
  - `FONT TEST C`
    - activate: `1D 21 11`
    - reset: `1D 21 00`
    - meaning:
      - `GS ! 0x11`
      - double-width + double-height using GS command
  - `FONT TEST D (3X)`
    - activate: `1D 21 22`
    - reset: `1D 21 00`
    - meaning:
      - `GS ! 0x22`
      - triple-width + triple-height
  - `FONT TEST E (4X)`
    - activate: `1D 21 33`
    - reset: `1D 21 00`
    - meaning:
      - `GS ! 0x33`
      - quadruple-width + quadruple-height
- the diagnostic resets the font mode back to normal after the enlarged sample section
- this path is temporary and does not modify production GRAB ticket rendering

Current printer text encoding support:
- `printer_configs.text_encoding`
  - dedicated text-to-bytes charset setting
  - current supported practical values:
    - `GBK`
    - `GB2312`
    - `UTF-8`
- `printer_configs.escpos_code_page`
  - optional numeric ESC/POS code page value
  - when present, Print Center sends:
    - `ESC t n`
  - this remains optional because Chinese output on ESC/POS printers is usually driven first by the selected multibyte charset and firmware support

Current transport encoding behavior:
- `EscPosTcpPrinterTransport` is the only place that converts rendered text into bytes
- previous Phase 1 behavior:
  - fixed `GBK`
  - no ESC/POS code page command
- current behavior:
  - resolve bytes using `printer_configs.text_encoding`
  - default fallback remains:
    - `GBK`
  - optionally send `ESC t n` before text bytes when `escpos_code_page` is configured

Current Chinese rendering findings:
- `GrabReceiptRenderer` and `FrontdeskReceiptRenderer` only generate Java `String` content
- they do not choose or enforce charset
- Chinese garbling risk is therefore in the transport layer, not in the renderer layer
- current RP820-class recommendation:
  - use `GBK` as the default encoding
  - treat `GB2312` as a secondary compatibility test option
  - do not use `UTF-8` as the default for ESC/POS Chinese tickets
- current ESC/POS code-page guidance:
  - single-byte code page selection alone usually does not solve Chinese output
  - for Chinese-capable firmware, correct multibyte charset selection is the first priority
  - keep code page support optional for vendor-specific testing, not as the default fix

Current print logging behavior:
- successful dispatch:
  - `Printed module {moduleCode} for store {storeId} order {orderId} using printer {printerId}`
- skipped dispatch:
  - info-level log with the skip reason
- failed dispatch:
  - `Print dispatch failed for module ...`
- test-print failure:
  - `Test print failed for printer ...`
- Phase 1 uses application log output from Spring Boot / SLF4J

## Feature Package Architecture

The system now has a lightweight Feature Package layer. This is not a SaaS billing system and it does not change existing business flows. The purpose is to define stable package boundaries so routes, APIs, and future permissions can be mapped consistently.

### Feature Packages

| Feature Package | Purpose | Current Page / API Scope |
| --- | --- | --- |
| `CORE_POS` | Core frontdesk table board, ordering, checkout, and order lookup | `/`, `/frontdesk`, `/frontdesk/menu`, `/frontdesk/menu/a`, `/frontdesk/menu/b`, `/frontdesk/order`, order/menu/frontdesk APIs |
| `PRINTING` | Print Center configuration and business receipt/ticket printing | `/admin/settings/printing`, `/api/v1/admin/printing/**`, automatic GRAB and FRONTDESK receipt dispatch |
| `KDS` | Kitchen display, pickup board, serving shelf, and kitchen task actions | `/pickup`, `/kds/grab`, `/kds/hot-kitchen`, `/kds/noodle`, `/kds/ramen`, `/kds/history`, `/api/v1/kds/**`, `/api/v1/kitchen-tasks/**` |
| `ADMIN` | Restaurant owner/admin operational configuration | `/admin/dashboard`, `/admin/menu/items`, `/admin/settings/tables`, admin menu/table APIs |
| `ANALYTICS` | Analytics summaries and reports | `/admin/reports/sales`, `/admin/reports/items`, `/admin/reports/stores`, `/admin/reports/profit`, `/api/v1/admin/analytics/**` |
| `PLATFORM` | Platform/developer tenant, template, store, and KDS display configuration tools | `/admin/platform`, platform-only organization/template/store/KDS-config APIs |
| `DEVELOPER_TOOLS` | Temporary diagnostics and JSON/debug editors | Print encoding/font diagnostics, Platform Admin JSON editor/debug tools |

### Backend Feature Configuration

Backend static configuration lives in:

- `backend/src/main/resources/application.yml`
- `backend/src/main/java/com/restaurant/system/common/feature/FeaturePackage.java`
- `backend/src/main/java/com/restaurant/system/common/feature/FeatureFlagService.java`

Default current customer configuration:

```yaml
app:
  features:
    core-pos: true
    printing: true
    kds: false
    admin: true
    analytics: true
    platform: false
    developer-tools: false
```

Backend guard behavior:

- `PRINTING` guard protects `/api/v1/admin/printing/**`
- `KDS` guard protects `/api/v1/kds/**` and `/api/v1/kitchen-tasks/**`
- `ANALYTICS` guard protects `/api/v1/admin/analytics/**`
- `PLATFORM` guard protects platform-only organization/template/store/KDS-config APIs
- disabled features return `403` with message `Feature Disabled: {FEATURE_PACKAGE}`
- automatic print dispatch skips safely when `PRINTING=false`, so core order submission remains available

Note: `PlatformAdminController` also hosts some current owner-admin APIs used by menu/table/printing pages. Those owner-admin endpoints remain available under `ADMIN`; only platform-only endpoints are gated by `PLATFORM`.

### Frontend Feature Configuration

Frontend static configuration lives in:

- `frontend/src/features/feature-flags/featureConfig.ts`
- `frontend/src/features/feature-flags/useFeatureFlags.ts`
- `frontend/src/features/feature-flags/FeatureDisabledPage.tsx`

Frontend behavior:

- routes declare a `requiredFeature`
- disabled routes render a `Feature Disabled / Not Available` page instead of crashing
- home page and navigation entries hide links for disabled features
- developer diagnostic buttons are hidden when `DEVELOPER_TOOLS=false`

### Current Customer Feature Config

```yaml
features:
  core_pos: true
  printing: true
  kds: false
  admin: true
  analytics: true
  platform: false
  developer_tools: false
```

Expected behavior:

- Core POS pages remain available
- Print Center remains available
- Owner Admin and Analytics reports remain available
- KDS routes and pickup board are hidden/disabled
- Platform Admin route is hidden/disabled
- developer-only print diagnostics and JSON editor are hidden/disabled

### Future KDS Tablet Configuration Example

```yaml
features:
  core_pos: true
  printing: false
  kds: true
  admin: true
  analytics: true
  platform: false
  developer_tools: false
```

Expected behavior:

- Core POS remains available
- KDS and pickup screens are available
- Print Center is hidden/disabled
- Admin and analytics remain available
- Platform and developer diagnostics remain disabled

### Future Authentication / Authorization Integration

This feature layer is intentionally separate from login and permissions. Future auth should combine:

- `Role`
- `FeaturePackage`
- `Permission`

Reserved code locations:

- `FeaturePackage`:
  - `backend/src/main/java/com/restaurant/system/common/feature/FeaturePackage.java`
- `Permission`:
  - `backend/src/main/java/com/restaurant/system/common/auth/Permission.java`
- route metadata:
  - `frontend/src/features/feature-flags/featureConfig.ts`
- backend feature checks:
  - controller/service-level calls to `FeatureFlagService.requireEnabled(...)`

Recommended future rule shape:

```text
CanAccess = feature_enabled && role_has_permission_for_feature
```

This allows the current custom restaurant setup to remain simple while giving future restaurants a clear path to package-specific access control.

## Authentication Phase 1 + Phase 2

### Design Goal

The authentication module adds modern login/session foundations inside the current Restaurant POS system without replacing the existing business user model.

Kept business model:

- `organizations`
- `stores`
- `users`
- `roles`

Added authentication model:

- `user_credentials`
- `refresh_tokens`
- `role_permissions`

The current `X-User-Id` development mode remains available as a fallback for local/dev flows while new clients can use `Authorization: Bearer <access_token>`.

### Backend Files

| File | Purpose |
| --- | --- |
| `backend/src/main/java/com/restaurant/system/auth/controller/AuthController.java` | Exposes `/api/v1/auth/login`, `/refresh`, `/logout`, `/me` |
| `backend/src/main/java/com/restaurant/system/auth/service/AuthService.java` | Auth use-case interface |
| `backend/src/main/java/com/restaurant/system/auth/service/impl/AuthServiceImpl.java` | Login, refresh rotation, logout revoke, current-user response |
| `backend/src/main/java/com/restaurant/system/auth/service/PasswordService.java` | Password hashing contract |
| `backend/src/main/java/com/restaurant/system/auth/service/impl/PasswordServiceImpl.java` | BCrypt password hashing and verification |
| `backend/src/main/java/com/restaurant/system/auth/service/TokenService.java` | Access/refresh token contract |
| `backend/src/main/java/com/restaurant/system/auth/service/impl/TokenServiceImpl.java` | HMAC-SHA256 JWT access token and SHA-256 refresh token hash support |
| `backend/src/main/java/com/restaurant/system/auth/filter/AuthTokenFilter.java` | Reads Bearer token and sets request authenticated user |
| `backend/src/main/java/com/restaurant/system/common/auth/RequestUserContextService.java` | Reads Bearer-derived context first, then optional `X-User-Id` fallback |
| `backend/src/main/java/com/restaurant/system/common/auth/RoleCapabilityRegistry.java` | Still provides current role capability summary |
| `backend/src/main/java/com/restaurant/system/common/config/RuntimeDataSeeder.java` | Ensures local/dev default login users are active and have recoverable BCrypt credentials |

### Database Tables

| Table | Purpose | Key Fields |
| --- | --- | --- |
| `user_credentials` | Login credentials linked to existing `users` | `user_id`, `login_identifier`, `password_hash`, `password_algorithm`, `password_updated_at`, `is_active` |
| `refresh_tokens` | Server-side refresh token lifecycle | `user_id`, `store_id`, `token_hash`, `expires_at`, `revoked_at`, `created_by_ip`, `user_agent` |
| `role_permissions` | Future-ready database permissions | `role_id`, `feature_package`, `permission`, `capability_code`, `is_allowed` |

`refresh_tokens.token_hash` stores only the hash of the refresh token. Raw refresh tokens are only returned to the client once.

### Auth APIs

`POST /api/v1/auth/login`

```json
{
  "login_identifier": "owner",
  "password": "741xu741"
}
```

Returns:

```json
{
  "access_token": "jwt...",
  "refresh_token": "random...",
  "expires_in": 900,
  "user": {
    "id": 1,
    "username": "owner",
    "full_name": "Owner User",
    "role_code": "ADMIN",
    "store_id": 1,
    "organization_id": 1
  },
  "features": {
    "core_pos": true,
    "printing": true,
    "kds": false,
    "admin": true,
    "analytics": true,
    "platform": false,
    "developer_tools": false
  },
  "permissions": []
}
```

Other endpoints:

- `POST /api/v1/auth/refresh`
- `POST /api/v1/auth/logout`
- `GET /api/v1/auth/me`

### Token Policy

Access token:

- JWT
- HMAC-SHA256
- default expiry: 15 minutes
- contains `user_id`, `role_id`, `store_id`, `organization_id`, `role_code`, `iat`, `exp`

Refresh token:

- secure random string
- default expiry: 30 days
- database stores only SHA-256 hash
- refresh rotates the refresh token and revokes the old token
- logout marks the token `revoked_at`

Config lives in `backend/src/main/resources/application.yml`:

```yaml
app:
  auth:
    jwt-secret: dev-local-restaurant-pos-change-this-secret-please-2026
    access-token-expiration-seconds: 900
    refresh-token-expiration-days: 30
    x-user-id-fallback-enabled: true
```

Production must replace `jwt-secret` and default dev passwords.

### Dev / Local Default Users

For local development, `RuntimeDataSeeder` ensures the default login users exist, are active, and have BCrypt credentials. These credentials are for local/dev recovery only and must be changed before production use.

| Login ID | Password | Role | Store |
| --- | --- | --- | --- |
| `owner` | `741xu741` | `OWNER` | `1` |
| `manager` | `741xu741` | `MANAGER` | `1` |
| `staff` | `741xu741` | `FRONTDESK` | `1` |
| `frontdesk` | `741xu741` | `FRONTDESK` | `1` |
| `kitchen` | `741xu741` | `HOT_KITCHEN` | `1` |

Passwords are stored as BCrypt hashes, never plaintext.

`POST /api/v1/auth/login` accepts the canonical `login_identifier` field and also tolerates legacy cached-client aliases `loginId`, `loginIdentifier`, and `username`.

Login failure diagnostics log only non-secret facts: whether a credential was found, whether it is active, which password algorithm is configured, and whether password verification failed. The raw password is never logged or returned.

### Request User Resolution

Current order:

1. `AuthTokenFilter` validates `Authorization: Bearer <token>` and attaches `AuthenticatedUser` to the request.
2. `RequestUserContextService` uses that authenticated user if present.
3. If no Bearer token exists and `app.auth.x-user-id-fallback-enabled=true`, existing `X-User-Id` mode still works.

This keeps existing POS, KDS, Print Center, and Admin APIs compatible during the transition.

### Frontend Phase 1 Connection

Added minimal frontend files:

- `frontend/src/pages/Login.tsx`
- `frontend/src/services/authService.ts`
- `frontend/src/services/apiClient.ts`

Route:

- `/login`

The login page saves `access_token` and `refresh_token` in `localStorage`. The frontend API client automatically refreshes an expired access token with `POST /api/v1/auth/refresh`, saves the rotated tokens, and retries the original request once. Concurrent 401 responses share one refresh request to avoid rotating the same refresh token multiple times.

Long-running pages such as `/stores/{storeId}/frontdesk` must route API calls through `frontend/src/services/apiClient.ts`. Frontdesk table polling, dining table loading, order APIs, menu catalog, Print Center, admin dashboard, reports, KDS, pickup, platform admin, and owner menu option services use the shared `apiRequest(...)` path so background 401 responses can refresh tokens instead of causing request storms. If one request refreshes tokens before another old request receives its 401, the later request detects the changed access token and retries once without rotating the refresh token again. AuthProvider listens for `restaurant-auth-updated` and `restaurant-auth-expired` events so background refreshes keep React auth state in sync, while failed refreshes clear tokens and allow route guards to return to `/login`.

### Next Authorization Step

Recommended next rule:

```text
CanAccess = feature_enabled && role_has_permission_for_feature
```

Suggested next backend pieces:

- `CurrentUserContext`
- permission-aware route/service guard
- `role_permissions` seed and admin maintenance screen
- gradual replacement of hardcoded `X-User-Id` frontend service headers

## Authentication Phase 3: Owner / Manager / Frontdesk Access

Phase 3 keeps the existing BCrypt + JWT + refresh-token authentication module and adds the first operational authorization layer for real restaurant usage.

### Business Roles

| Role | Scope | Main Access |
|---|---|---|
| `OWNER` | All stores | Frontdesk, Owner Console, Menu Management, Printing Settings, Staff Management, Audit Logs, store switching |
| `MANAGER` | Own store only | Frontdesk, Order History, Menu Management, Printing Settings, Dining Tables, own-store Frontdesk staff management, own-store Audit Logs |
| `FRONTDESK` | Own store only | `/frontdesk`, `/frontdesk/menu`, `/frontdesk/order`, submit/update orders, print/reprint, finish table |
| `ADMIN` | Legacy owner-equivalent | Kept for compatibility with existing local data while new data should use `OWNER` |

Legacy roles such as `HOT_KITCHEN`, `NOODLE_VIEW`, and `PASS` remain in the database for compatibility but are not exposed in the Owner Staff UI.

### Store Scope Rules

- `OWNER` and legacy `ADMIN` can access any store.
- `MANAGER` and `FRONTDESK` must match `users.store_id`.
- Backend store checks are enforced through `AuthorizationService`; frontend route hiding is convenience only.
- Production deployments should set `app.auth.x-user-id-fallback-enabled=false`.
- Local/dev can keep `app.auth.x-user-id-fallback-enabled=true` during migration from older service calls.
- Bearer token identity is always preferred over `X-User-Id`.

### Staff Management

Route: `/admin/staff`

APIs:

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/v1/admin/staff/stores` | Return stores visible to the current actor |
| `GET` | `/api/v1/admin/staff?store_id=` | List staff in a store |
| `POST` | `/api/v1/admin/staff` | Create staff with BCrypt password credential |
| `PUT` | `/api/v1/admin/staff/{userId}` | Edit staff profile / role |
| `POST` | `/api/v1/admin/staff/{userId}/deactivate` | Soft deactivate user and credential |
| `POST` | `/api/v1/admin/staff/{userId}/reactivate` | Reactivate user and credential |
| `POST` | `/api/v1/admin/staff/{userId}/reset-password` | Replace password hash |

Rules:

- OWNER can create and manage `MANAGER` and `FRONTDESK`.
- MANAGER can only create/edit/deactivate/reactivate/reset password for own-store `FRONTDESK`.
- FRONTDESK receives `403` for Staff APIs.
- Staff API responses never include `password_hash`, refresh tokens, or credential secrets.

### Audit Logs

Route: `/admin/audit-logs`

Table: `audit_logs`

| Field | Purpose |
|---|---|
| `store_id` | Store scope for filtering and authorization |
| `actor_user_id` | User who performed the action |
| `actor_name_snapshot` | Human-readable actor snapshot |
| `actor_role_snapshot` | Actor role at event time |
| `action` | Stable action code such as `LOGIN_SUCCESS`, `ORDER_REPRINTED` |
| `entity_type` / `entity_id` | Target resource reference |
| `summary` | Short human-readable description |
| `metadata_json` | Redacted structured metadata; never store passwords, PINs, or tokens |
| `request_ip` / `user_agent` | Operational trace metadata |

API:

`GET /api/v1/admin/audit-logs?store_id=&date=&actor=&action=&page=&size=`

Audit visibility:

- OWNER can view all stores or filter by store.
- MANAGER can view own-store audit logs.
- FRONTDESK cannot view audit logs.

Current audit write points include login success/failure/logout, staff create/update/role change/status/password reset, menu item save/update/deactivate, menu option create/update/deactivate/reorder, printing status/mode/assignment changes, print job/order reprint, Update Order, and Finish table.

Audit writes are best-effort. If audit persistence fails, the main order/printing/admin operation should continue and the backend logs a warning.

### Frontend Auth Guard

The frontend now has:

- `AuthProvider`
- `useAuth`
- `RequireAuth`
- `AccessDeniedPage`

On app start, the frontend calls `/api/v1/auth/me` when either an access token or refresh token exists. If the access token is expired but the refresh token is still valid, the shared API client refreshes the session and restores the user without showing a login error. Protected routes redirect unauthenticated users to `/login`. Role failures render Access Denied instead of a blank page.

Role redirects after login:

- OWNER / ADMIN -> `/admin/dashboard`
- MANAGER -> `/admin/dashboard`
- FRONTDESK -> `/frontdesk`

High-priority frontend services now route requests through the shared API header builder so Bearer tokens are attached consistently. The builder strips legacy `X-User-Id` headers before network dispatch.

### Dev Role Switcher

The Dev Role Switcher is a local-only testing tool for switching between real seeded users without bypassing authentication or authorization.

Security model:

- The switcher does not use `X-User-Id`.
- The switcher does not directly spoof frontend user state.
- The backend dev API signs a normal JWT access token and creates a normal hashed refresh token row.
- All subsequent API calls still use `Authorization: Bearer <token>`.
- `AuthorizationService` and `RoleCapabilityRegistry` remain the source of truth for permissions.
- The backend requires both:
  - active Spring profile `local` or `dev`
  - `app.dev-tools.role-switcher-enabled=true`
- Pilot/production config must keep `app.dev-tools.role-switcher-enabled=false`.

Backend APIs:

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/v1/dev/test-users` | List predefined dev users only |
| `POST` | `/api/v1/dev/switch-user` | Switch to one predefined dev user and return normal auth tokens |

The API only accepts predefined usernames:

| Login ID | Display Name | Role |
|---|---|---|
| `dev_owner` | Dev Owner | `OWNER` |
| `dev_frontdesk` | Dev Frontdesk | `FRONTDESK` |
| `dev_kitchen` | Dev Kitchen | `HOT_KITCHEN` |
| `dev_runner` | Dev Runner | `PASS` |
| `dev_platform_admin` | Dev Platform Admin | `ADMIN` |

Local backend enablement:

```yaml
app:
  dev-tools:
    role-switcher-enabled: true
```

Frontend enablement:

```bash
VITE_ENABLE_DEV_ROLE_SWITCHER=true npm run dev
```

When the frontend env flag is missing or not `true`, no switcher UI is rendered. When the backend flag/profile check fails, dev API calls return `403` and the switcher shows a backend-disabled error.

KDS route guards include the real KDS roles for local testing:

- `/kds/hot-kitchen`: `HOT_KITCHEN`, plus owner/admin/manager
- `/kds/noodle` and `/kds/ramen`: `NOODLE_VIEW`, plus owner/admin/manager
- `/pickup` and `/kds/grab`: `PASS`, plus owner/admin/manager

Feature flags still apply first. If `KDS=false`, these pages show Feature Disabled even when the switched user has the KDS role.

## Printing Reliability Module

Printing Mode has been upgraded from fire-and-forget dispatch to durable print job tracking for controlled restaurant pilot use.

## iPad Local Production Testing

Use a production preview build for iPad field testing. Do not use `npm run dev` from an iPad during restaurant trials because the Vite development server enables HMR, React development behavior, and extra websocket traffic that can make iPad Safari feel slow or unresponsive.

Recommended local setup:

1. Keep the backend running on port `8080`.
2. Build the frontend from `frontend/`:
   ```bash
   npm run build:prod-preview
   ```
3. Serve the production build on the LAN:
   ```bash
   npm run preview:lan
   ```
4. Find the Mac LAN IP, for example `192.168.2.33`.
5. Open the iPad browser at:
   ```text
   http://192.168.2.33:5173
   ```

Operational notes:

- The iPad and Mac must be on the same WiFi network.
- The Mac must not sleep during service.
- `preview:lan` serves the compiled `dist` bundle and does not enable Vite HMR.
- The preview server proxies `/api` and `/ws` to the backend at `http://localhost:8080`, so iPad pages can continue using relative API paths.
- Use `npm run dev -- --host 0.0.0.0` only for development debugging from a laptop, not for iPad field testing.
- If iPad production preview still feels slow, the next optimization targets are 4-second polling on frontdesk/KDS/pickup pages, WebSocket refresh debouncing, and KDS order-detail N+1 requests.

### Purpose

The target operating mode is Printer Restaurant Mode:

1. Frontdesk submits an order.
2. GRAB and FRONTDESK_RECEIPT print jobs are created.
3. Each receipt is dispatched through Print Center module assignment.
4. Waiter collects payment offline by terminal or cash.
5. Waiter clicks Finish in Order Center.
6. Order moves to completed history.

No online payment provider integration is included in this phase.

### New Tables

| Table | Purpose |
| --- | --- |
| `print_jobs` | Durable record for each required receipt print. Tracks module, order, printer, rendered snapshot, status, retry count, and failure reason. |
| `print_job_attempts` | Attempt history for each print job. Tracks attempt number, printer, status, start/end time, and error. |

### Print Job Statuses

| Status | Meaning |
| --- | --- |
| `PENDING` | Job was created but has not started transport dispatch. |
| `PRINTING` | Transport dispatch is in progress. |
| `PRINTED` | Socket print dispatch completed successfully. |
| `FAILED` | Dispatch could not complete or configuration was missing/disabled. |
| `CANCELLED` | Reserved for future operator cancellation. |

### Important Reliability Behavior

- Order submission still does not fail if printing fails.
- GRAB and FRONTDESK_RECEIPT each create their own `print_jobs` row.
- Missing assignment, disabled assignment, disabled printer, renderer failure, and socket failure are all recorded as `FAILED`.
- If store-level Print Center status is disabled, order-triggered GRAB and FRONTDESK_RECEIPT jobs are created as `CANCELLED` with `error_code = PRINTING_DISABLED`.
- Store-level Print Center status only controls automatic order-triggered printing.
- Disabling Print Center does not hide or disable Print Center configuration APIs.
- Printer list, printer assignment, print job history, printer save, assignment save, and connection test remain available while Print Center is disabled.
- Updating an existing printer config is Store-immutable: the persisted printer
  must already belong to the authorized request Store. A cross-Store ID cannot
  be moved by changing `store_id`, and the service rejects the request before
  mutating or saving the entity.
- Automatic dispatch revalidates that the assigned printer belongs to the
  dispatch Store before rendering or transport. A dirty cross-Store assignment
  is failed without sending content to that printer.
- PAD_DIRECT complete/fail updates printer success/failure health metadata only
  when the referenced printer belongs to the durable job Store. A dirty or
  missing printer reference does not change the existing job terminal result.
- Successful dispatch updates `printed_at` and printer `last_successful_print_at`.
- Failed dispatch updates `failed_at`, `error_message`, and printer `last_failed_print_at`.
- Manual reprint is supported from Print Center and Order Center.
- Basic connection testing opens/closes a TCP socket without sending print bytes. REAL/MOCK use the backend endpoint and persisted `printer_configs` result. PAD_DIRECT Android reads the authorized Store printer configuration and uses the existing native `RestaurantPrinter.testConnection`; its result stays local to the screen and configured endpoint. The cloud never probes a PAD_DIRECT LAN printer.
- New Allô PAD receipt contexts capture the physical brand `Allo Nouilles` for the exact UI brand `Allô Nouilles`, keeping GBK hardware compatible. UI/MOCK branding, existing contexts and frozen artifacts retain their original names; strict item/note encoding checks remain.
- New Allô order-free Print Center samples capture `ALLO_PRINT_TEST_V1` diagnostic intent and reuse frozen artifact/current-mode/encoding validation. Historical missing or MOCK intent cannot become a physical artifact; no old sample or stopped worker is automatically replayed.

### New Backend APIs

| API | Purpose |
| --- | --- |
| `GET /api/v1/admin/printing/jobs` | List print jobs with filters for status, order, module, printer, and date range. Defaults to today. |
| `POST /api/v1/admin/printing/jobs/{jobId}/reprint` | Reprint an existing job using its rendered snapshot when available. |
| `POST /api/v1/orders/{orderId}/reprint` | Recreate and print GRAB or FRONTDESK_RECEIPT from the order snapshot. |
| `POST /api/v1/admin/printing/printers/connection-test` | Test printer TCP connectivity and persist the last connection result. |

### Frontend Surfaces

Print Center `/admin/settings/printing` now shows:

- printer IP/port/status
- assigned modules per printer
- last successful print time
- last failed print time
- last printer error
- last connection test result with explicit `Connected`, `Failed`, or `Not tested` status
- direct test print for a physical printer
- module test print for assignment-backed production paths such as `Test GRAB` and `Test FRONTDESK_RECEIPT`
- test connection
- test all printer connections from the Printer List header
- failed print jobs counter with a high-visibility warning state
- failed print jobs
- recent print jobs
- Pad Direct registered devices with last seen, app version, platform, and active status
- Pad Direct claim state on recent/failed jobs, including claimed device, lease expiration, printed device, and payload availability
- manual reprint action
- delete printer action, blocked when the printer is still assigned to any module
- assignment-level enable/disable controls; physical printer configs are not disabled from normal operations

Print Center UX hardening rules:

- Printer configs are treated as physical devices and default to enabled.
- Normal operations should enable or disable printing at the module assignment level.
- Deleting a printer is allowed only after all module assignments are removed.
- `Test GRAB` and `Test FRONTDESK_RECEIPT` follow the production routing path: module code → assignment → assigned printer enabled check → renderer → transport.
- Frontdesk ordering checks GRAB print job status shortly after submit. If the kitchen ticket fails or is cancelled, the ordering page shows: `Kitchen ticket failed to print. Please reprint immediately.`

GRAB Ticket v2.0 layout rules:

- GRAB tickets no longer print `GRAB TICKET`, `Order Type`, `Table/Pickup`, order number, or explanatory debug text.
- Dine-in tickets print the table line at the top as large text, for example `桌号：1里`.
- Takeout tickets print the pickup identifier directly when available; they do not print `Order Type`.
- Item content is printed in the middle using the assignment font size.
- Takeout tickets print a large `外卖` above the final time.
- The final submitted/created time is printed at the bottom in small text using `HH:mm`.
- Green garnish shorthand is kitchen-optimized only when both matching options are selected: `加香菜` + `加葱` become `加青`, and `走香菜` + `走葱` become `走青`.
- Single green garnish instructions stay explicit: only `加葱` prints `加葱`, only `加香菜` prints `加香菜`, only `走葱` prints `走葱`, and only `走香菜` prints `走香菜`.
- If an item contains mixed add/remove green instructions such as both `加葱` and `走葱`, the original instructions are preserved.
- Side dishes are grouped only by the same dish name and the same sorted requirement set.
- Examples: two plain `黄瓜` rows print as `黄瓜 x2`; two `黄瓜 | 走花生` rows print as `黄瓜 x2` plus `走花生`.
- Different side-dish requirements remain separate, for example `黄瓜 | 走花生` and `黄瓜 | 加辣` print as separate `黄瓜 x1` blocks.
- GRAB never uses a generic `小菜 xN` total because kitchen staff still need the exact side-dish name.

Frontdesk receipt font behavior:

- `FRONTDESK_RECEIPT` uses assignment-level font size for the full receipt body.
- The selected assignment size applies to item names, combo/size labels, option lines, prices, subtotal, tax, total, and submitted/created time.
- Renderer output stays text/markup-only; ESC/POS font commands are still owned by the transport layer.

Order Center `/orders` and `/frontdesk/order` now supports:

- Reprint GRAB
- Reprint Receipt

## Field Test Feedback Fixes - 2026-06-17

This pass keeps existing POS/KDS/Print Center architecture intact and applies focused restaurant-floor fixes.

### Split Table Display

- Backend slot/table values still use `A` and `B`.
- Frontend display maps split slot suffixes only for UI readability:
  - `-A` -> `-左`
  - `-B` -> `-右`
- The display mapping is used on the table board, occupied table cards, ordering header, order summary, finish/submit messages, and edit-order entry display.
- No backend routing, table lookup, order table number, or slot persistence logic was changed.

### GRAB Ticket Spacing

- GRAB tickets add extra blank feed lines at the top before any header content.
- This gives the kitchen roughly 1cm more paper above the ticket for clipping/inserting.
- The change is renderer-only and does not affect `FRONTDESK_RECEIPT`, font-size settings, order numbers, assignment routing, print jobs, or retry/reprint behavior.

### Fried Noodle Option Rules

- All fried-noodle SKUs now share a dedicated fried-noodle option set:
  - `beef_chow_mein`
  - `chicken_chow_mein`
  - `tomato_chow_mein`
  - `vegetable_chow_mein`
- Fried-noodle add-ons are limited to:
  - `加煎蛋`
  - `加卤蛋`
- Fried-noodle remove options are ordered as:
  - `走豆芽`
  - `走洋葱`
  - `走青椒`
  - `走西兰花`
  - `走大头菜`
  - `走西葫芦`
  - `走所有菜`
  - `走番茄`
- `RuntimeDataSeeder` now reconciles only fried-noodle options by activating required fried-noodle options and deactivating legacy fried-noodle-only extras such as soup-noodle add-ons.
- Soup noodles, dry noodles, side dishes, and fried items keep their existing option behavior.
- `frontend/src/data/menuImportSeed.ts` was synchronized with the same fried-noodle option set for future import/dev tooling consistency.

### Edit Order Update Printing

- Submitted/preparing/ready orders can still be edited through the existing staged update flow.
- After `Update Order`, the backend automatically creates GRAB and FRONTDESK_RECEIPT update print jobs after the update transaction commits.
- Update print jobs use the normal assignment and printer routing path.
- GRAB update tickets print a large `UPDATED` marker and filter render data to items/tasks whose `order_update_batch_id` matches the committed batch.
- FRONTDESK update receipts print `UPDATED` / `Added items only`, filter render data to the same `order_update_batch_id`, and show subtotal/tax/total for the added batch only.
- FRONTDESK update receipts include combo side dish lines and combo side remove instructions under the combo main item.
- This does not re-submit the order and does not recreate kitchen tasks.
- Manual Print / Reprint remains a complete current-order print and does not use the update batch filter.

### Takeout Receipt Copies

- `printer_assignments` now includes `takeout_receipt_copies`.
- The value belongs to assignment configuration because one physical printer can serve multiple modules with different operational needs.
- The Printing Settings assignment row exposes the setting only for `FRONTDESK_RECEIPT`.
- Supported values:
  - `1 copy`
  - `2 copies`
- Default value is `1`.
- Dine-in `FRONTDESK_RECEIPT` always prints one copy.
- Takeout/pickup `FRONTDESK_RECEIPT` prints two copies only when the `FRONTDESK_RECEIPT` assignment is configured with `takeout_receipt_copies = 2`.
- GRAB tickets are not affected.

### Frontdesk Receipt Combo Ordering

- `FRONTDESK_RECEIPT` now prints `Combo` before the item name.
- Example: `1 x Combo 大碗传统牛肉面 Large`.
- Combo side dishes are printed beneath the combo main line for packing visibility, for example `小菜: 拌黄瓜` followed by side-specific requests such as `走花生`.
- GRAB kitchen tickets are unchanged and continue to focus on production instructions.

### Frontend Cache Versioning

- The frontend build defines a build version at compile time.
- On first load after a build-version change, the browser clears known UI/menu cache keys and refreshes once.
- Auth tokens are intentionally preserved:
  - `restaurant_pos_access_token`
  - `restaurant_pos_refresh_token`
- Cleared cache keys currently include:
  - `restaurant_pos_menu_catalog`
  - `restaurant_pos_feature_config`
  - `restaurant_pos_ui_cache`
  - `restaurant_pos_owner_dashboard_cache`
- A sessionStorage guard prevents infinite refresh loops.
- If iPad Safari still displays stale assets, manually clear website data for the Mac LAN host or close/reopen the tab after restarting production preview.

### Mock Printing Mode

Print Center supports four store-level runtime modes through `stores.printing_mode`:

- `REAL`: production/default mode. Renderers generate receipt text and the ESC/POS TCP transport connects to the configured printer IP/port.
- `MOCK`: no-printer local testing mode. Renderers still run and print jobs are created, but the dispatcher never opens a socket connection. Jobs are marked `PRINTED` with attempt message `Mock print succeeded - no physical printer used`.
- `PAD_DIRECT`: Android Pad local-printing mode. Renderers still run and print jobs are created with `rendered_text_snapshot` and `escpos_payload_base64`, but the backend leaves jobs `PENDING` for Pad clients to claim, print locally, and report complete/fail/release. The backend does not open a socket connection to the physical printer in this mode.
- `DISABLED`: automatic printing is off. Order submission still succeeds and order-triggered print jobs are cancelled with `PRINTING_DISABLED`.

The legacy `stores.printing_enabled` field is retained for compatibility:

- `REAL`, `MOCK`, and `PAD_DIRECT` set `printing_enabled = true`.
- `DISABLED` sets `printing_enabled = false`.
- If `printing_mode` is missing, the backend falls back to `printing_enabled=false -> DISABLED`, otherwise `REAL`.

Mock mode behavior:

- Submit Order still creates separate GRAB and FRONTDESK_RECEIPT print jobs.
- GRAB and FRONTDESK_RECEIPT renderers still execute, so formatting, Chinese text, quantities, prices, tax, totals, table/pickup labels, and notes can be verified.
- `rendered_text_snapshot` is saved on the print job and returned to Print Center.
- `/admin/settings/printing` shows the current mode and displays a blue warning banner in Mock mode: `当前为无打印机测试模式，系统不会连接任何实体打印机。`
- Recent/Failed Print Jobs include `Preview Receipt`, which opens the saved rendered receipt text.
- Test Print, Test GRAB, Test FRONTDESK_RECEIPT, Order Center reprint, and Print Center reprint all honor Mock mode.
- Connection test in Mock mode returns mock success and does not attempt TCP connection.

Pad Direct behavior:

- Store devices are registered through `POST /api/v1/devices/register` by an authorized store admin/manager using normal Bearer authentication.
- Registration returns a raw device token once; the backend stores only `device_token_hash`.
- Runtime Pad worker requests authenticate with `X-Device-Id` and `X-Device-Token`.
- `GET /api/v1/stores/{storeId}/printing/jobs/pending` returns `PAD_DIRECT` jobs that are `PENDING` or have expired `CLAIMED` leases.
- `POST /api/v1/printing/jobs/{jobId}/claim` atomically changes the job to `CLAIMED` and records `claimed_by_device_id`, `claimed_at`, `claim_expires_at`, and `client_attempt_token`.
- `GET /api/v1/printing/jobs/{jobId}/payload` returns the rendered receipt text plus `escpos_payload_base64` only to the device that owns the claim.
- `POST /api/v1/printing/jobs/{jobId}/complete` marks the job `PRINTED`.
- `POST /api/v1/printing/jobs/{jobId}/fail` marks the job `FAILED`, records the error, and increments `retry_count`.
- `POST /api/v1/printing/jobs/{jobId}/release` returns the job to `PENDING` without counting it as a print failure.
- `print_job_attempts` records Pad Direct attempts with `device_id`, `transport_type = PAD_DIRECT`, `client_attempt_token`, status, error, and raw result metadata.
- Backend logs include:
  ```text
  ===== MOCK PRINT START =====
  Module: GRAB
  Printer: Mock Printer
  Print Job ID: ...
  Order ID: ...

  ...rendered receipt text...

  ===== MOCK PRINT END =====
  ```

Operational safety:

- Production/default mode remains `REAL`.
- Mock mode must be explicitly selected from Print Center or set in the database for local testing.
- Mock mode is designed for local order-flow, receipt-format, reprint, and performance testing without printer timeouts or socket failure noise.

### Known Limitations

- There is still no automatic retry scheduler.
- There is still no ESC/POS paper-out detection.
- `PRINTED` means socket write completed; it does not guarantee the printer physically produced paper.
- Reprint is manual for pilot operations.
- Existing developer-only encoding/font diagnostics remain behind `DEVELOPER_TOOLS`.

## Frontdesk Performance P0 Optimization

The current pilot target is Printer Restaurant Mode, so the first production-preview performance pass focuses on the Frontdesk table board instead of KDS aggregation.

### Frontdesk Table Board Sync

- Frontdesk table board realtime updates are WebSocket-led through `/topic/stores/{storeId}/frontdesk/orders`.
- Polling remains as a safety fallback, but the interval is now 30 seconds instead of 4 seconds.
- Polling is paused while the browser tab is hidden (`document.visibilityState !== 'visible'`).
- When the page becomes visible again, the table board performs one immediate sync.
- WebSocket-triggered board refreshes are debounced by 500ms so a burst of order events only causes one full board refresh.
- In-flight sync protection prevents concurrent full board reloads.
- If a new sync request arrives while another sync is running, the hook marks one pending sync and performs at most one follow-up sync after the current request completes.
- `useTableBoard` accepts an `enabled` option.
- `DineInPage` disables `useTableBoard` while an ordering context is active, including `/frontdesk/menu`, `/frontdesk/menu/a`, and `/frontdesk/menu/b`.
- When disabled, the table board hook does not start polling, does not subscribe to the frontdesk WebSocket topic, does not listen for visibility resume sync, and ignores pending full-sync requests.
- Direct entry to a menu URL initializes the ordering context from the route before the table-board hook is enabled, so menu pages do not perform an unnecessary initial table-board sync.
- Returning from ordering mode to the table board re-enables the hook and triggers an immediate table-board sync.

### Finish Flow Refresh

- The Finish action still refreshes the affected table immediately after order completion.
- The previous repeated read-model fallback refresh loop was reduced to one delayed fallback refresh.
- WebSocket updates and 30-second fallback polling now cover any remaining eventual consistency cases without continuously hammering the backend.

### Expected Operational Impact

- Multiple iPads left open on `/frontdesk` no longer send table-board API requests every 4 seconds.
- Background tabs do not continue polling.
- Submit Order and Finish remain responsive because WebSocket events still drive quick board updates.
- This optimization does not change order submission, printing, checkout, KDS, analytics, authentication, or business rules.

### Temporary Frontdesk CPU Diagnostics

Temporary browser-console diagnostics were added to investigate high idle CPU in the Frontdesk renderer.

- `DineInPage` now counts renders with `console.count("DineInPage render")`.
- `DineInPage` logs every `activeOrderingContext` update through `console.count("setActiveOrderingContext called")` with a reason.
- `useTableBoard` counts hook renders, effect evaluations, and backend sync requests.
- `useTableBoard` logs enabled-state changes, visibility changes, in-flight sync behavior, polling interval creation/cleanup, and WebSocket subscription creation/cleanup.
- Expected healthy idle behavior:
  - `DineInPage render` should not keep increasing when no user action occurs.
  - `syncFromBackend called` should not fire continuously.
  - There should be one active table-board polling interval only while the table board is enabled.
  - There should be one active frontdesk WebSocket subscription only while the table board is enabled.
  - When ordering mode is active (`/frontdesk/menu`, `/frontdesk/menu/a`, `/frontdesk/menu/b`), table-board polling and WebSocket sync should remain disabled.
- These diagnostics are intentionally temporary and should be removed after the CPU loop root cause is confirmed.

## Menu Option Management Phase 2

Phase 2 upgrades menu item options from display-only seed data into owner-manageable menu master data while preserving historical order snapshots.

### `menu_item_options` Metadata

The `menu_item_options` table now supports nullable metadata fields:

- `sort_order`: controls `/frontdesk/menu` display order. `NULL` falls back to `id` order.
- `option_code`: stable machine code used by ordering, combo, and kitchen logic. If empty, code uses legacy Chinese-name fallback.
- `option_group`: semantic group such as `SIZE`, `ADD_ON`, `REMOVE`, `COMBO`, `COMBO_EGG`, `COMBO_SIDE`, or `COMBO_SIDE_REMOVE`. If empty, frontend and backend fall back to legacy `option_type`.
- `parent_option_id`: parent-child relation for child options, for example `COMBO_SIDE_REMOVE` (`走花生`) under `COMBO_SIDE` (`套餐拌黄瓜`).

Historical orders remain safe because `order_item_options` stores snapshots. Changing, disabling, or reordering current menu options does not rewrite old order detail or old print previews.

### Owner Admin Option APIs

Owner menu option management uses store-scoped Admin APIs instead of the broad Platform Admin option endpoint:

- `GET /api/v1/admin/menu/items/{itemId}/options`
- `POST /api/v1/admin/menu/items/{itemId}/options`
- `PUT /api/v1/admin/menu/items/{itemId}/options/{optionId}`
- `DELETE /api/v1/admin/menu/items/{itemId}/options/{optionId}`
- `PUT /api/v1/admin/menu/items/{itemId}/options/reorder`

Delete is a soft delete: it sets `is_active=false` and does not physically remove the row. The backend validates that the current user can administer the item's store, options belong to the same menu item, parent options belong to the same menu item, parent options do not point to themselves or form cycles, and `COMBO_SIDE_REMOVE` parents are `COMBO_SIDE`.

Phase A0.1 makes `SIZE` and Combo upcharge rows system-controlled instead of
free-form Owner options.
The Owner Menu Management option panel now shows a dedicated
`Size Configuration / 规格` control for exactly:

- `SMALL` -> `小碗 / Small` -> `size_small`
- `REGULAR` -> `中碗 / Regular` -> `size_regular`
- `LARGE` -> `大碗 / Large` -> `size_large`

Owners choose which of those canonical Sizes an item supports and, when
Regular is not enabled with multiple Sizes, which enabled Size is default. The
generic option create/update/deactivate/reorder endpoints reject Size writes.
`Noodle Type` and unresolved legacy Remove options retain the compatibility
option editor. Linked canonical Removes use the Store Remove catalog and
category/item applicability; generic option writes cannot bypass it. ADD_ON
uses the separate Store Add-on catalog and item eligibility described below.
`NOODLE_TYPE` remains display/default-order oriented.

The canonical product model is `MenuItem -> SizeVariant[1..N]` implemented
through the existing `menu_item_options` engine:

- `option_group = SIZE`
- `option_type = size`
- `option_code` is one of the system Size codes
- `name_zh` and `name_en` are system labels
- `sort_order` is the display order and default-selection order
- `is_active` controls whether the Size is orderable
- `price_delta` is a compatibility mirror for Size rows only

Store-level Size/Combo pricing lives in `store_pricing_policies`. New catalog
responses expose effective Size/Combo deltas from that table, and catalog
content hash includes policy revision and delta fields. Policy writes, the
Size/Combo compatibility mirror, and `stores.menu_revision` /
`stores.menu_updated_at` are updated in the same transaction.
Generic option create/update/deactivate/reorder endpoints also reject Combo
upcharge writes; per-item Combo allowed/disabled state must use the dedicated
Combo Policy endpoint, and Store-level Combo delta must use Pricing Rules.

Phase A5.5 generalizes the A0.2 Store-level Combo content configuration.
`store_combo_groups` owns Store-scoped group definitions and
`store_combo_components` owns Store-scoped component definitions. Menu
Management exposes `Combo Configuration / 套餐配置` beside Categories, Stations,
Menu Items and Pricing Rules. Owners can create/disable/delete groups and
components through the UI; backend codes remain system-generated and stable.
The first enabled component by display order is used only as a fallback when a
required group's saved default is missing or disabled.

The Store-level Combo content contract is:

- Combo price: `store_pricing_policies.combo_delta`
- Item Combo allowed: item-scoped `menu_item_options` `COMBO` row
- Store Combo groups: `store_combo_groups`
- Store Combo components: `store_combo_components`
- New ordering Combo identity: Store Combo groups/components, represented in
  frozen `order_item_options` snapshots with stable negative transport IDs.
  The original Egg/Side components retain the A0.2 negative IDs
  (`-20101`, `-20102`, `-20201`, `-20202`, `-20203`); dynamic components use a
  deterministic generated negative transport ID and never expose database row
  identity.
- Item-scoped `menu_item_options`: Size enablement/identity, item
  `COMBO_ALLOWED`, ordinary options, rollback-compatible legacy rows

A Combo content update stores group/component names, enablement, order,
selection/default rule, linked menu item metadata and explicit
`business_behavior`, increments `stores.menu_revision`, and updates
`stores.menu_updated_at` in the same database transaction. New catalog
responses include `combo_configuration`; catalog content hash and IndexedDB
validation include those fields. New order submission rejects disabled or
unsupported Store-configured Combo selections. Existing drafts,
submitted/completed orders, receipts, printing snapshots and reports remain
snapshot-based and are not repriced or reselected by future Combo configuration
changes.

`business_behavior` is explicit:

- `NO_KITCHEN_TASK`: selection is printed/displayed as part of the order but
  creates no independent kitchen task.
- `LINKED_MENU_ITEM`: selection references an active same-Store menu item for
  stable business identity/profile materialization.
- `LEGACY_COMBO_SIDE_TASK`: reserved for the three reviewed St-Denis side
  components whose existing order path creates synthetic side tasks.

Phase A5.5 also adds Owner-facing `Categories / 分类管理` and
`Stations / 工位管理` panels in Menu Management. Category/station create/update/
delete APIs are Store-scoped, require `admin:menu_manage` or the legacy
`admin:store_config` compatibility capability, and update the Store menu
revision in the same transaction. Category deactivation/deletion fails closed
when items would be orphaned. Station deactivation/deletion fails closed when
active item routing or legacy combo-side routing would be orphaned.

Ordering auto-selects the first active Size. If an item has only one configured
Size, the modal shows it as read-only/auto-selected instead of rendering a
meaningless choice grid. The selected Size remains part of the order item
option snapshot, frozen submit payload, order history, GRAB/frontdesk receipt
and kitchen printing paths. Submitted/completed orders, receipts, print
snapshots and reports are never repriced by future policy changes.

Owner menu option APIs use the `admin:menu_manage` capability instead of the broader `admin:store_config` capability. All calls remain store-scoped and still verify that the menu item and option belong to the current store. Menu item create/update endpoints accept `admin:menu_manage` as well as the older `admin:store_config` capability for backward compatibility.

### Store Add-on Catalog and Item Combo Egg Exceptions

The bounded menu simplification contract is
[`MENU_ADDON_CATALOG_CONTRACT`](docs/governance/contracts/MENU_ADDON_CATALOG_CONTRACT.md).
Organization-scoped `organization_addon_definitions` owns immutable semantic
codes. `store_addons` owns each Store's bilingual names, selling price and
availability. Existing `menu_item_options` retain their IDs as linked item
eligibility and compatibility materialization. Their formal `store_addon_id` /
`store_addon_store_id` composite FK points to the same Store catalog identity
returned by Add-ons and item eligibility APIs. `StoreAddonOptionResolver` projects
current code/name/price/availability from that FK for POS catalogs, Admin options,
Uber mapping and new order selections; copied option fields are not authority.
Remove identity/eligibility has its own typed Store catalog, described below;
remaining option groups keep their established editing behavior.

Catalog edits atomically propagate names/prices and effective active state to
all linked options in that Store, and increment the existing menu revision.
`is_active = store_addon.active AND addon_eligible`; deactivating a catalog
entry does not erase item eligibility. Store A pricing never mutates Store B,
the immutable Master or Profile. Normal menu revision refresh exposes changes
without logout or app restart. Already frozen draft/order snapshots retain
their established compatibility behavior and are not silently repriced. A new
selection or direct draft submission with a stale canonical price is rejected
with `ADDON_CATALOG_CHANGED`; disabled/cross-Store assignments are rejected.
Kitchen Mirror keeps its existing non-financial zero amounts while validating
canonical identity and eligibility. Submitted orders and rendered print snapshots
continue to use frozen values. The bounded backend-only Add-on promotion verifies environment key/value equality
independent of Docker list ordering and preserves existing runtime configuration.
Menu cloning reconciles target-Store references
inside its existing transaction and rolls back unresolved identity conflicts.

Menu Management exposes a Store Add-ons list with add/edit/activate/deactivate;
code is entered on creation and read-only thereafter. Item Add-ons expose
only enable/disable plus read-only names/prices. Printing coverage is a
lightweight configured/fallback indicator. The Printing Display Rules panel
in Menu Management derives its Add-on alias rows from the Store catalog, legacy Menu codes, Combo components and
retained published aliases. Code/name/default text are read-only; only the
optional kitchen alias is editable. New Menu Add-ons appear automatically.
Reset stores a null alias, never deletes Menu identity. No Add/Remove/code-edit
controls exist in this alias section. Other dictionaries retain their behavior.
Backend draft/publish rejects unknown or duplicate MODIFIER_ADD codes.
`fried_egg` and `combo_fried_egg` remain separate identities; Combo-only egg
codes are excluded from normal catalog/eligibility and cannot be created there.

On catalog create/update/reconciliation, the existing rule-set lock and revision
repository install the `formatting.addon_fallback=CANONICAL_SNAPSHOT` policy once.
This creates an immutable published revision preserving every explicit alias;
it never overwrites prior published content or an outstanding Owner draft.
Subsequent draft publication retains that policy. New print jobs without an
alias use frozen order-option Chinese/English/code fallback; custom aliases win.
Historical jobs use their recorded revision and retain legacy fallback behavior.
No new alias table or Flyway migration is needed. Printing preview derives the
current Menu name; actual jobs use frozen snapshots, never live catalog joins.

Staging follow-through (2026-09-16): PR #232 / executable
`11996ef919d9b28ee5366c7e40a58a78c074b675`, Flyway V28 unchanged. Alias API
and browser create/edit/reset checks passed. Store 1 explicit price reconciliation
linked 13 groups / 48 current options; missing codes and conflicting names remain
unresolved. Overall acceptance remains PARTIAL, not Production-ready approval;
see `docs/governance/MENU_ADDON_ALIAS_OWNERSHIP_EVIDENCE.md` for exact evidence
and remaining runtime/UI gates. Production was not mutated.

Existing data reconciliation links only identical name/price groups; active
differences remain item eligibility. Business-value conflicts remain explicit
and unresolved, preserving the existing current runtime rows. Migration adds
schema; business choices are not hardcoded in Flyway. Reconciliation is
transactional and idempotent, uses the existing Store materialization boundary
for new Stores, and never rewrites historical order or printing snapshots.

The explicit Staging-only reconciliation request may include `confirmed_prices`.
It requires both the Staging application marker and exact Staging database name,
plus normal Store authorization. It applies only supplied stable codes to current
Store rows/catalogs atomically, then links deterministic names; unresolved names
remain reported. Dry-run leaves data unchanged and reports existing conflicts.
This is not a future default-price policy and automatic provisioning never
supplies business decisions. Owner-confirmed 2026-09-16 current prices are
tea/fried egg 1.99, noodles 3.99, meat and `addon_beef_tendon` 6.99, cilantro/onion
0, and the remaining nine explicitly listed current normal codes 3.00.
No label-based identity remap, Combo repricing or Production reconciliation occurs.

Combo Configuration retains the Store COMBO_EGG default and lists only item
exceptions. An item's nullable `default_combo_egg_component_code` is validated
against its enabled same-Store COMBO_EGG components and Combo eligibility.
Initial selection honors user/draft choice, then item exception, then Store
default and the existing safe fallback. Removing an exception restores Store
default inheritance. Product names never choose the default; Combo prices,
component identities and kitchen behavior remain governed by existing policy.

### Menu Management Navigation and Store Remove Catalog

Menu Management exposes exactly seven top-level tabs: `Menu Items`, `Add-ons`,
`Categories`, `Stations`, `Combo Configuration`, `Pricing Rules` and
`Printing Display Rules`. `Add-ons` contains `Add-ons` / `Removes` subnavigation.
Printing Display Rules reuses the existing panel and Store-scoped APIs at
`/stores/{storeId}/admin/menu/items?section=printing-display-rules`; the old
Printing Settings page retains a same-Store link and continues to own printer
mode, devices, assignments and job diagnostics. Moving the panel grants no new
permission: printing configuration still requires its existing capabilities and
PRINTING module checks.
The frontend reads `ADMIN_PRINTING_MANAGE` / `ADMIN_STORE_CONFIG` from the
actual auth permission list (enum names); menu-only permission does not grant
printing configuration access.

V38 adds typed `store_removes`, `store_remove_categories` and
`store_remove_item_rules`, with nullable same-Store links on
`menu_item_options.store_remove_id / store_remove_store_id`. Removes are free,
have immutable Store-local codes and independent bilingual names, availability
and ordering. They do not share Add-on price authority or turn an Add-on into a
Remove. Item ALLOW/DENY overrides category inheritance; absence of an item rule
means INHERIT. Actual orderability is catalog active AND effective eligibility.
Category selection applies to existing and future items in that Store;
item/category writes refresh compatibility assignments within their existing
transaction and menu revision change.

Catalog edits update linked current options and menu revision atomically;
`StoreRemoveOptionResolver` resolves the persisted assignment plus current Store
master availability and applicability. Assignment identity and original active state
are preserved during baseline linking; only an explicit catalog name/order edit
propagates those owner-edited fields.
New submission, direct draft submission and Update validate current same-Store
Remove assignment, free price and selected Combo-side parent. Stable ingredient
codes prevent Add-on/Remove conflicts within the same dish; the POS removes the
opposite selection when a new choice is made, while crafted/stale conflicts
are rejected with `ADD_REMOVE_CONFLICT`. Main and Combo-side instructions retain
separate scopes. Missing/foreign/inactive canonical Remove assignments cannot
be admitted solely from cached labels.

V38 does not automatically reconcile existing business rows. The explicit
`/api/v1/admin/menu/removes/reconcile` dry-run/apply contract links only
unambiguous same-Store stable-code/name/free-price groups, preserving option IDs
and existing item eligibility; conflicting legacy rows remain visible for
review. Store provisioning/clone uses target-local reconciliation in its
existing transaction and never copies source Store catalog IDs. No historical
order, kitchen task, print snapshot, published Master/Profile or other Store
is rewritten. See [Remove Catalog](docs/operations/REMOVE_CATALOG.md) and
[API](doc/API.md#store-remove-catalog) for exact fields and endpoints. Migration
presence and implementation tests are not a claim that Staging or Production
has deployed this change.

### Canonical Remove baseline and printing aliases

The controlled `POST /api/v1/admin/menu/removes/baseline-reconcile` supplements
only the 18 Owner-specified semantics. `RemoveSemantics` recognizes an exact
`remove_` prefix without conflating `beef` with `meat`, `radish` with `carrot`, or
`noodle` with `less_noodle`. Existing immutable master codes remain unchanged;
`semantic_code` is the common catalog/printing identity. Creation rejects a
second master from the same canonical/prefixed identity family in that Store.

Dry-run returns exact per-option before/after selections and a fingerprint.
Apply requires that fingerprint, locks the Store and reconciles only clear,
free, parentless existing assignments in one transaction. It creates no category
selection and no assignment for an item that lacked that Remove. Existing
inactive options stay inactive. Ambiguous names, missing codes, nonbaseline
codes and special Combo parents remain traceable legacy records. Any selection
change aborts the Store transaction; audit insertion is part of that transaction.
A fresh dry-run/apply replay is a no-op; a stale original fingerprint is rejected.
This is an application operation on V38, with no V39 migration.
Normal management shows shared masters once; default-collapsed diagnostics
summarize unlinked records, conflicts and affected items.

Printing Display Rules exposes `remove_aliases` from that Store's shared catalog,
with one semantic row containing code, shared name, default text and custom alias.
New masters appear automatically. Prefix compatibility affects new renderings;
shared alias editing never changes menu eligibility or limits legal selections.
Absent aliases safely fall back to the stored option label. The existing draft,
validate, publish and preview workflow owns all rule changes. Read-only alias
proposals preserve conflicting custom values and published revisions; matching
canonical/prefix entries may be consolidated through that workflow. An already
canonical rule set needs no new revision. Original orders and existing rendered
Print Job snapshots remain unchanged.

### Combo UI and Child Remove Options

The ordering modal uses touch-friendly buttons for combo egg and combo side selection. Combo child remove options are shown only after their parent side is selected. Switching combo side clears previously selected child remove options to prevent stale requests.

Example:

- Select `套餐拌黄瓜`
- Show child option `走花生`
- Switching to `套餐毛豆` clears `走花生`

Combo side remove options can be resolved from two sources:

- the selected side dish's own active `REMOVE` options, resolved from stable combo side option codes such as `combo_shredded_potato` -> side item SKU `shredded_potato`
- legacy explicit child options where `parent_option_id` points to a `COMBO_SIDE` option

Menu Management owns the displayed side requests. The frontend derives combo side choices from `combo_configuration`, then attaches active `REMOVE` options from the corresponding side dish item (for example `combo_shredded_potato` -> side item SKU `shredded_potato`). Legacy child options are rollback-compatible only; they are not the canonical new ordering source. When the selected side remove belongs to the real side item rather than the main dish, order save accepts it only if the matching combo side is selected, then stores the snapshot as `COMBO_SIDE_REMOVE` with the selected synthetic combo side transport ID as its parent. This keeps GRAB/kitchen side-task instructions correct without exposing arbitrary cross-item options.

The order payload includes selected combo, egg, side, and side child remove option IDs. New order option snapshots include `option_code_snapshot`, `option_group_snapshot`, and `parent_option_id_snapshot` so kitchen logic can use stable metadata for new orders. Legacy Chinese-name fallback remains only for older data.

### Frontdesk Ordering UX and Receipt Readability

- The item customization modal uses a large round close button with a touch-sized hit area. Tapping the modal backdrop closes the modal, while taps inside the modal content do not.
- Closing the customization modal unmounts the draft editor. Reopening an item rebuilds the draft from the selected menu item or the selected order line, so stale size/add-on/notes/quantity state is not reused.
- The `/frontdesk/menu` current-order panel uses a fixed-height flex layout in the ordering workspace: header, independently scrollable order lines, and a footer that remains visible with item count, subtotal, tax, total, and the submit/update action.
- `FRONTDESK_RECEIPT` no longer prints the `FRONTDESK RECEIPT` title. Its first receipt line is the table/pickup label rendered through `PrintMarkup.large(...)`, for example `[[LARGE]]桌号: 1里[[/LARGE]]`.
- Kitchen instruction generation and GRAB rendering aggregate duplicate add-on tokens instead of dropping or duplicating them. For example, `+蛋 +蛋x2` prints as `+蛋x3`; `+蛋 +煎x2` remains `+蛋 +煎x2`; item quantity such as trailing `x2` is not multiplied into modifier quantity.

### Menu Item Deactivation

Menu Management uses soft deactivation for menu item deletion. `Delete / Deactivate Item` sets `menu_items.is_active=false`; it does not hard delete the row. Active catalog queries hide inactive items from `/frontdesk/menu`, while Admin `All Status` can still show them and historical orders/print previews remain snapshot-backed. `Sold Out` remains a separate temporary availability state and should not be used as permanent deletion.

### Runtime Seeder Rule

`RuntimeDataSeeder` may supplement missing option metadata (`option_group`, `option_code`, `sort_order`, `parent_option_id`) but, when `app.seed.force-overwrite=false`, it must not overwrite owner-managed `name_zh`, `name_en`, `price_delta`, or `is_active`. Parent relationships are resolved through stable `option_code`, not display text.

## Authentication Phase 3 Stability Updates

Phase 3 adds simplified staff access management and audit log visibility for the Owner Admin Console.

### Staff Management Reliability

- `/api/v1/admin/staff/stores` returns the stores visible to the current owner-equivalent user (`OWNER` or legacy `ADMIN`) or the manager's own store.
- `/api/v1/admin/staff?store_id={id}` returns store-scoped staff records only. Responses do not expose password hashes or credential secrets.
- Legacy `ADMIN` is treated as owner-equivalent for staff visibility and store scope.
- Staff repository queries use explicit JPQL for snake_case entity fields such as `store_id` to avoid runtime derived-query parsing failures.
- Empty stores or empty staff lists are handled as empty states in the UI instead of backend 500 errors.

### Audit Log Reliability

- `/api/v1/admin/audit-logs` supports owner-equivalent all-store queries when `store_id` is omitted.
- Managers can query only their own store by passing a store id; frontdesk users are denied by the admin route guard and backend capability checks.
- Audit repository queries use explicit JPQL for `store_id` and `created_at`.
- Empty audit-log result sets return an empty page response and the UI shows `No audit logs`.
- Audit writes remain best-effort; audit persistence failures are logged and do not block the business operation.

### Owner Admin Shell

- Owner/admin pages use a shared Owner Admin Shell for consistent left navigation and page framing.
- The shared navigation includes:
  - Home / Dashboard
  - Menu Management
  - Dining Tables
  - Printing Settings
  - Staff Management
  - Audit Logs
  - Reports
- Frontdesk users cannot access owner admin routes.
- Managers see the owner admin shell for their permitted admin areas and remain store-scoped by backend authorization.

### Dev Login Seed Accounts

For local development, `RuntimeDataSeeder` ensures these login accounts exist and are active:

- `owner` / `741xu741` with role `OWNER`
- `manager` / `741xu741` with role `MANAGER`
- `staff` / `741xu741` with role `FRONTDESK`
- `frontdesk` / `741xu741` with role `FRONTDESK`
- `kitchen` / `741xu741` with role `HOT_KITCHEN`

Passwords are stored as BCrypt hashes in `user_credentials.password_hash`; plaintext passwords are never returned by auth or staff APIs. The local seeder resets these default credentials so a developer can always recover access after database changes.

`OwnerPrintingController` has both production and legacy test constructors. The production constructor is marked with Spring `@Autowired` so backend startup can select the full dependency-injected constructor while unit tests can keep using the shorter compatibility constructor.

## Windows Pilot Deployment Package

The Windows pilot package is built from `deployment/windows-pilot/build-windows-pilot.sh`.

Package output:

- `deployment/windows-pilot/package/`
- `deployment/windows-pilot/restaurant-pos-windows-pilot.zip`

The package contains:

- `backend/restaurant-system-backend.jar`
- `frontend/dist/`
- `config/application-pilot.yml`
- `database/restaurant_pos.dump`
- Windows scripts:
  - `start-pos-windows.bat`
  - `stop-pos-windows.bat`
  - `restore-db-windows.bat`
  - `backup-db-windows.bat`
  - `check-pos-windows.bat`
- `README_WINDOWS_PILOT.md`

Pilot backend config uses the `pilot` Spring profile and environment variables for database settings:

- `DB_HOST`
- `DB_PORT`
- `DB_NAME`
- `DB_USER`
- `DB_PASSWORD`
- `JWT_SECRET`

The Windows pilot frontend is served from static `dist` files by a lightweight Node server included in the package. It keeps frontend API calls relative (`/api`) and proxies `/api` and `/ws` to the local backend on port `8080`.

Pads should access the Windows fixed LAN IP:

```text
http://WINDOWS_FIXED_IP:5173/
```

Reports are still under validation and should not be used for accounting during pilot operations.

## Store Workspace Routing Phase 2

Phase 2 adds frontend store workspace context on top of the Phase 1 backend store-access guard.

Implemented routes now include store-scoped paths such as:

- `/stores/{storeId}/frontdesk`
- `/stores/{storeId}/frontdesk/menu`
- `/stores/{storeId}/frontdesk/order`
- `/stores/{storeId}/admin/dashboard`
- `/stores/{storeId}/admin/settings/printing`
- `/stores/{storeId}/admin/settings/tables`
- `/stores/{storeId}/admin/menu/items`
- `/stores/{storeId}/admin/reports/sales`
- `/stores/{storeId}/admin/staff`
- `/stores/{storeId}/admin/audit`
- `/stores/{storeId}/kds/grab`
- `/stores/{storeId}/kds/hot-kitchen`
- `/stores/{storeId}/kds/noodle`
- `/stores/{storeId}/pickup`

Frontend components use `StoreContextProvider`, `RequireStoreAccess`, and `useCurrentStore()` to load `/api/v1/stores/{storeId}/context` and pass the active store id into menu, order, frontdesk board, KDS, pickup, printing, reports, tables, staff, and audit APIs.

Legacy routes such as `/frontdesk`, `/frontdesk/menu`, `/frontdesk/order`, `/admin/settings/printing`, and `/kds/grab` redirect to the authenticated user's default accessible store using `/api/v1/me/workspaces`.

Login redirects are role-aware:

- `OWNER`, `ADMIN`, `MANAGER` -> `/stores/{storeId}/admin/dashboard`
- `FRONTDESK` -> `/stores/{storeId}/frontdesk`
- `HOT_KITCHEN` -> `/stores/{storeId}/kds/hot-kitchen`
- `NOODLE_VIEW` -> `/stores/{storeId}/kds/noodle`
- `PASS` -> `/stores/{storeId}/pickup`

The URL store id is not trusted as authorization. Backend APIs must continue validating access through the Phase 1 store membership and `StoreAccessService` rules. The frontend store context is a workspace selector and API parameter source, not a security boundary.

### Login Workspace Error Handling

The Phase 2 login flow is:

1. `POST /api/v1/auth/login`
2. Save the returned access/refresh tokens
3. `GET /api/v1/me/workspaces`
4. Redirect to the default accessible store workspace

Frontend API errors are normalized in `frontend/src/services/apiClient.ts`. Login displays separate user-facing messages for:

- bad credentials
- successful login with workspace loading failure
- no store access assigned
- forbidden store access
- expired session
- backend 500/system errors

If `/api/v1/me/workspaces` returns 500 locally after a Phase 1/Phase 2 schema change, restart the backend so Hibernate/JPA and the runtime seeder can create/supplement `organization_memberships` and `store_memberships`.

Phase 2 intentionally did not implement Platform tenant/store management, `/stores/:storeId` SaaS onboarding pages, Display Rules / Print Rules editor, or Phase 4 route cleanup.

## Owner Multi-Store Dashboard Phase 3

Phase 3 adds a lightweight Owner Home for owners, admins, and multi-store managers.

Routes:

- `/owner`
- `/owner/dashboard`
- `/owner/stores`

`/owner/dashboard` is the primary page. It is a multi-store overview and launcher, not a replacement for the single-store workspace. Store-specific work still happens under `/stores/{storeId}/...`.

Login redirect rules:

- `OWNER`, `ADMIN`, `MANAGER` with one accessible store -> `/stores/{storeId}/admin/dashboard`
- `OWNER`, `ADMIN`, `MANAGER` with multiple accessible stores -> `/owner/dashboard`
- `FRONTDESK` -> `/stores/{storeId}/frontdesk`
- `HOT_KITCHEN` -> `/stores/{storeId}/kds/hot-kitchen`
- `NOODLE_VIEW` -> `/stores/{storeId}/kds/noodle`
- `PASS` -> `/stores/{storeId}/pickup`

Owner Home shows each accessible store with:

- store name/code/status and current user's store role
- feature availability for Core POS, Printing, KDS, Admin, and Analytics
- today order count
- today completed sales
- active order count
- occupied/open table count
- failed print job count
- printing mode
- last print failure time
- KDS active count only when KDS is enabled

Backend API:

- `GET /api/v1/owner/overview`

Security rules:

- The backend uses `StoreAccessService.accessibleStores(...)` to choose stores before calculating summary data.
- `FRONTDESK`, `HOT_KITCHEN`, `NOODLE_VIEW`, and `PASS` cannot access the owner overview API or `/owner/dashboard`.
- URL store ids are still not trusted. Store-scoped business APIs must continue checking backend store access.
- Dev Role Switcher follows the same redirect rules and does not bypass store access.

StoreSwitcher vs Owner Home:

- `StoreSwitcher` lives inside a single-store workspace and switches the active store while keeping the same module path where possible.
- `Owner Home` is the multi-store landing page and launcher before entering a store workspace.

Printer Restaurant Mode behavior:

- Owner Home reads print summary only. It does not dispatch print jobs.
- If KDS is disabled, Owner Home does not call KDS live endpoints, mount KDS hooks, or create KDS polling/WebSocket subscriptions.

Phase 3 still does not implement Platform Admin, SaaS billing/subscription, Display Rules / Print Rules, or organization-level settings UI.

## Cloud Ready PR8: Cloud Deployment Architecture Package

PR8 adds a template-only cloud deployment package under `deployment/cloud/`. It does not connect to any server, deploy any image, change runtime business behavior, or introduce production secrets.

Package contents:

- `README_CLOUD_DEPLOYMENT.md`: cloud architecture, environment setup, safety guards, printing boundary, and smoke test checklist.
- `README_ROLLBACK.md`: application rollback, database restore, Flyway rollback cautions, and printing stabilization notes.
- `.env.example`: blank deployment placeholders only; the filled `.env` must stay outside git.
- `docker-compose.yml`: backend, frontend/Nginx, and optional local PostgreSQL profile for rehearsal.
- `nginx.conf.example`: static frontend serving plus `/api` and `/ws` reverse proxy examples.
- `application-cloud.yml.example`: documentation-only environment mapping for the cloud profile.
- `deploy.sh`, `backup-db.sh`, `restore-db.sh`, `health-check.sh`: local templates for compose validation/start, database backup/restore, and reachability checks.

Important boundaries:

- Windows pilot deployment remains separate under `deployment/windows-pilot/`.
- Cloud deployment should use `spring.profiles.active=cloud`, Flyway, production safety guards, and RuntimeDataSeeder cloud-safe settings.
- Cloud deployment must not rely on development default accounts; the production owner/bootstrap runbook remains future work.
- Cloud servers must not directly connect to private LAN printers. Use `MOCK`, `DISABLED`, `PAD_DIRECT`, or a local print bridge for real store printing.
- `HOT_KITCHEN` remains a printing module, but physical printer transport follows the same cloud printing boundary.

PR8 intentionally does not modify backend business code, frontend app code, database migrations, Android code, payment/refund behavior, `completeOrder`, or printing route semantics.

## Cloud Ready PR9-10: Production Bootstrap Runbook And Final Smoke Checklist

PR9-10 adds documentation-only cloud launch preparation under `deployment/cloud/`.

New documents:

- `README_PRODUCTION_BOOTSTRAP.md`: safe manual runbook for first cloud organization, store, owner, memberships, menu/table/printer setup, and rollback notes.
- `FINAL_SMOKE_TEST_CHECKLIST.md`: copy-paste checklist covering pre-deploy, cloud environment, backend startup, frontend, bootstrap, POS, printing, KDS-disabled mode, admin pages, backup/restore, long-running pilot, no-go conditions, accepted pilot limitations, and monitoring.
- `bootstrap-template.sql.example`: placeholder-only SQL skeleton for reviewed bootstrap rehearsal. It is not a production-ready script and must not contain plaintext passwords or real hashes.

Important boundaries:

- PR9-10 does not implement a production bootstrap CLI/API.
- PR9-10 does not connect to a server, deploy anything, or write secrets.
- Cloud bootstrap must not depend on local/demo default users or RuntimeDataSeeder demo data.
- Owner credentials must be generated securely, stored as BCrypt hashes, and handed to the owner through an out-of-band secure process.
- Menu, table, and printer setup should use reviewed import data or Owner Admin, not cloud demo seed.
- Cloud print mode should start with `MOCK`, `DISABLED`, `PAD_DIRECT`, or a local bridge; cloud backend direct LAN printer transport remains blocked.

PR9-10 intentionally does not modify backend runtime code, frontend runtime code, database migrations, Android code, payment/refund behavior, `completeOrder`, order lifecycle, printing routing, or Pad Direct worker behavior.

## PR11A-Hotfix: Android Local Ordering UX Fixes

PR11A-Hotfix is a focused Android local preview ordering/display cleanup. It does not change order lifecycle, pricing, payment/refund behavior, database schema, Pad Direct, Android native printing, or print dispatch semantics.

Frontend ordering behavior:

- Menu item cards show a touch-friendly stepper (`- 2 +`) when the current order already contains that `menu_item_id`; cards with zero quantity keep the standalone circular `+` add button.
- The stepper quantity totals all current active order rows with the same menu item id, including rows with different options, notes, or combo selections.
- Menu card `+` preserves existing behavior: quick-add items add directly, while items requiring customization open the customization modal.
- Menu card `-` only targets mutable rows. In edit-order mode, previously submitted/locked rows are not modified; if multiple mutable rows share the same menu item id, the latest row is decremented first.
- Drink-style items with stable metadata such as `categoryCode=DRINK`, `categoryCode=ALCOHOL`, `categoryCode=MILK_TEA`, `itemType=drink`, or `itemType=beverage` quick-add directly when they do not have required customization.
- Fried items keep the existing no-customization quick-add behavior.
- Noodles, combo-capable items, and any item with required customization still open the customization modal.
- Ordering layout avoids a full-page hard fixed shell. The category list, menu list, and order item list use reasonable max heights and scroll independently. The outer order panel remains in normal document flow without a height cap or overflow clipping, so long notes/status content cannot hide Save, Cancel or Submit/Update below the panel boundary. Short WebViews can scroll the page to the complete footer.
- Ordering layout reserves bottom safe-area padding so Android WebView navigation controls do not cover the order summary footer or submit/update buttons.

Printing display behavior:

- Split table storage remains unchanged (`T1-A`, `T1-B`, etc.).
- Receipt/ticket display maps split suffixes for human-readable output:
  - `-A` -> `-左`
  - `-B` -> `-右`
- `GRAB`, `FRONTDESK_RECEIPT`, and `HOT_KITCHEN` renderers share the same backend display formatter for table labels.
- Pickup/takeout labels are not transformed by the split-table formatter.

## PR11B: Android App Web Shortcut Control Panel

PR11B adds a lightweight Android shell Local Control Panel. It is a Web shortcut
and local debugging panel only. It does not implement Pad Direct, native
ESC/POS printing, native Print Center, native Menu Management, payment/refund
behavior, `completeOrder`, backend APIs, frontend POS runtime logic, database
migrations, or cloud deployment changes.

Control Panel behavior:

- Long press inside the Android Pad App opens the Local Control Panel.
- The panel preserves Local Preview Web App URL and Bundled Assets API Base URL
  configuration.
- The panel displays current WebView URL, configured Web App URL, and current
  mode (`Local Preview Mode` or `Bundled Assets Mode`).
- The panel provides shortcuts for Frontdesk, Order Center, Print Center, Menu
  Management, Dining Tables, page refresh, and Web App URL reachability testing.
- `Save Settings / 保存配置` and the dialog `Save` action both persist Local
  Preview Web App URL, Bundled Assets API Base URL, and local printer-test
  IP/port/timeout to Android `SharedPreferences`.
- `Test Printer Connection` and `Test Print` persist only the local printer-test
  IP/port/timeout; they do not save the Web App URL.
- If the current URL contains `/stores/{storeId}/`, shortcuts use
  store-scoped routes. If no store id is available, shortcuts use legacy routes
  such as `/frontdesk` or `/admin/settings/printing`; the Web frontend handles
  redirecting those routes through normal auth/store access checks.
- Android native code does not read WebView localStorage, reuse bearer tokens,
  or call backend printing/menu/order APIs directly.
- `Test Web App URL` only checks the configured Web App URL reachability and
  does not test backend business APIs.

## PR11D-1: Android Native TCP Printer Connection Test POC

PR11D-1 makes the existing Android native TCP printer bridge usable from the
Local Control Panel for real hardware testing. It does not implement
`PAD_DIRECT` worker behavior, device registration, pending job polling, claim,
payload fetch, complete/fail/release, backend business API calls, Android
background printing, payment/refund behavior, `completeOrder` changes, database
migrations, or frontend POS runtime changes.

Local Control Panel printer test behavior:

- The panel stores local test-only settings in Android `SharedPreferences`:
  `printer_test_ip`, `printer_test_port`, and `printer_test_timeout_ms`.
- `Test Printer Connection` opens a TCP socket from the Android Pad to the
  configured printer endpoint and reports a clear success/failure message.
- `Test Print` builds a fixed local ESC/POS test ticket in Android and sends it
  through the native raw TCP bridge.
- The fixed test ticket includes English text, Chinese text, printer endpoint,
  current timestamp, line feeds, and a cut command.
- The test payload is built locally and encoded primarily with GBK for Chinese
  printer compatibility testing.
- The feature does not store device tokens, backend secrets, or WebView bearer
  tokens and does not upload printer IP to the backend.

Operational notes:

- Android Pad and printer must be on the same LAN.
- Default ESC/POS raw TCP port is `9100`.
- Timeout defaults to `3000ms` and is configurable in the panel.
- Common failures include timeout, connection refused, unreachable host,
  write failure, Chinese encoding mismatch, and unsupported cut command.
- This POC is the recommended hardware step before connecting Android to
  backend `PAD_DIRECT` device registration and print job claim APIs.

## PR11D-2: Pad Device Pairing Via Web Print Center And Android Bridge

PR11D-2 adds Pad Direct device pairing only. It does not implement pending jobs,
claim, payload fetch, native order printing, complete/fail/release, lease
renewal, retry, or an Android background worker.

Pairing flow:

- The operator opens Web Print Center inside the Android Pad App.
- The Pad Direct devices section shows `配对本机 Pad` only when the Android
  `window.RestaurantPadDevice` bridge is available.
- A normal browser cannot save Pad credentials and shows a disabled pairing
  prompt instead.
- The Web page calls the existing backend device registration API with the
  logged-in Web bearer token and current store id.
- The backend returns the raw `device_token` only in the registration response.
- The Web page immediately calls
  `window.RestaurantPadDevice.saveDeviceCredentials(...)` and does not persist
  the raw token in browser storage.
- Android saves `device_id`, `device_token`, `store_id`, device name,
  registration time, app version, and platform in local native preferences.
- Android Local Control Panel shows paired/unpaired status, device id, store id,
  device name, registration time, and token last four characters only.
- `Clear Pairing / 清除配对` requires confirmation and removes the local device
  credentials.

Security and scope:

- Android native code does not read WebView `localStorage`, does not reuse Web
  bearer tokens, and does not directly call bearer-token backend business APIs.
- `SharedPreferences` storage is acceptable for this local pilot pairing step.
  Before production Pad Direct worker rollout, migrate `device_token` storage to
  `EncryptedSharedPreferences` or Android Keystore-backed storage.
- Store device registration/listing accepts store-scoped
  `admin:printing_manage` or the legacy broader `admin:store_config`, so current
  `FRONTDESK` staff can pair this store's Pad without receiving
  `admin:store_config`, Staff Management, Audit Logs, or Platform Admin access.
- Backend `StoreAccessService` still enforces store scope. A URL store id or
  Web UI visibility is not treated as authorization.
- The next recommended Pad Direct step is a pending jobs viewer, not an
  automatic print worker.

## PR11D-3: Android PAD_DIRECT Pending Jobs Viewer

PR11D-3 adds a read-only Pending Print Jobs area to the Android Local Control
Panel. It does not implement claim, payload fetch, native order printing,
complete/fail/release, lease renewal, retry, automatic polling, WebSocket
subscriptions, or a background worker.

Viewer behavior:

- If the Android Pad is not paired, the panel shows `请先配对本机 Pad` and the
  pending jobs refresh button is disabled.
- If paired, the panel shows saved device/store status and allows manual
  `Refresh Pending Print Jobs / 刷新待打印任务`.
- The Android native request uses device authentication headers:
  `X-Device-Id` and `X-Device-Token`.
- The Android shell does not use the Web bearer token and does not read WebView
  `localStorage`.
- Local Preview mode calls the configured Web App origin, for example
  `http://{developer-lan-ip}:5173/api/v1/stores/{storeId}/printing/jobs/pending?limit=25`,
  relying on Vite preview to proxy `/api` to backend `localhost:8080`.
- Bundled Assets mode falls back to the configured API Base URL origin.
- The list displays job id, order id, module code, status, created time, printer
  endpoint, claimed device/lease when present, and operator/error message when
  present.

Operational notes:

- Store printing mode must be `PAD_DIRECT` for submitted orders to become
  pending Pad jobs.
- No paper should print from this viewer.
- `401/403` is shown as device authentication failure and should be fixed by
  re-pairing the Pad.
- Network failures are shown as Web App URL / Wi-Fi / `preview:lan` / backend
  troubleshooting prompts.
- PR11D-4 builds on this viewer with a manual claim + print happy path while
  still avoiding a long-running automatic worker.

## PR11D-4: Android PAD_DIRECT Manual Claim And Native Print Happy Path

PR11D-4 added the first manual one-job `领取并打印` action to the Android Local
Control Panel pending jobs list. The original PR11D-4 scope did not include an
automatic worker, automatic polling, batch claim, lease renewal, release,
retry/backoff, explicit `PRINTING` state changes, database migrations, order
lifecycle changes, payment/refund changes, or `completeOrder` changes. PR11D-5
/ PR11D-6 / PR11D-7 later upgraded the runtime flow with `start-print`,
`PRINTING`, and foreground semi-auto mode.

Manual flow:

- The operator manually refreshes pending jobs.
- The operator taps one job's `领取并打印` button.
- Android generates a `client_attempt_token`.
- Android claims the job with `X-Device-Id` and `X-Device-Token`.
- Android marks the job `PRINTING` through `start-print`.
- Android fetches the ESC/POS payload for the claimed/printing job.
- Android decodes `escpos_payload_base64` and sends it to the configured local
  LAN printer with the native TCP bridge.
- On native print success, Android calls the backend complete API.
- If payload fetch or native TCP print fails after claim, Android calls the
  backend fail API so Print Center shows the job as `FAILED`.

Operational boundaries:

- The backend still does not open a printer socket for `PAD_DIRECT`.
- The Android shell does not use the Web bearer token and does not read WebView
  `localStorage`.
- The manual button processes only one job at a time and disables itself while
  work is in progress.
- A `409` claim response is shown as `任务已被其他 Pad 领取`.
- `401/403` is shown as device authentication failure and should be fixed by
  re-pairing the Pad.
- Printer IP/port/timeout come from the Android Local Control Panel's local
  printer settings.

Original PR11D-4 pilot limitations:

- If a claim lease expires while a device is still printing, another Pad could
  reclaim the job. PR11D-5/6/7 now reduces this risk with `PRINTING` and
  foreground semi-auto mode, but encrypted storage, force release, and
  long-running worker hardening are still future work.
- Device token storage still uses Android `SharedPreferences` for local pilot
  testing and must move to encrypted storage before production worker rollout.

## PR11D-5/6/7: PAD_DIRECT Safe Semi-Auto Printing

PR11D-5/6/7 hardens the Android Pad Direct pilot from manual printing toward a
safe foreground semi-auto workflow. It does not add an Android background
service, boot receiver, WebSocket worker, database migration, order lifecycle
change, payment/refund behavior, `completeOrder` change, menu/order business
logic change, cloud deployment change, or REAL-mode server-side printing change.

Backend duplicate-print hardening:

- PAD Direct now supports `POST /api/v1/printing/jobs/{jobId}/start-print`.
- `start-print` is device-authenticated with `X-Device-Id` and
  `X-Device-Token`.
- Only the device that owns the claim and matching `client_attempt_token` can
  start printing.
- `start-print` moves the job from `CLAIMED` to `PRINTING`, extends
  `claim_expires_at`, and records the active attempt.
- Payload fetch, complete, and fail accept the claimed device from either
  `CLAIMED` or `PRINTING`, preserving compatibility with the earlier manual
  client.
- Ordinary claim can reclaim `PENDING` or expired `CLAIMED` jobs only; active
  or expired `PRINTING` jobs are not automatically stolen by another Pad.

Android pilot behavior:

- Manual `领取并打印` now runs:
  `claim -> start-print -> payload -> assigned printer TCP print -> complete/fail`.
- Local Control Panel includes explicit `Start Auto Print / 开启自动处理打印任务`
  and `Stop Auto Print / 停止自动处理` controls.
- A paired Pad auto-starts one foreground/headless semi-auto worker when the App
  opens or returns to the foreground. Opening the Control Panel attaches visible
  controls to the same worker instead of creating a second polling loop.
- When the Control Panel opens on a paired Pad, it also starts the same worker if
  it is not already running. The start path is guarded by the existing
  single-worker flag, so reopening the panel or refreshing the WebView does not
  create duplicate polling loops.
- If auto-start cannot run, Android logs the error and shows a top-panel warning.
- Semi-auto mode is foreground-only and operator controlled through the panel.
- It polls pending jobs at a small interval only while enabled, processes one
  job at a time, and uses the same safe flow as manual printing.
- It stops on device auth, backend, payload, or printer failures instead of
  retrying forever.
- It stops when the Android app leaves the foreground and resumes the same
  worker when the app returns, as long as it was running before the lifecycle
  stop. Manual Stop still disables auto processing until started again.
- `PENDING / Waiting Pad / Attempt 0` means no Pad has successfully claimed the
  job. In that state the backend is not stuck in processing; the Android worker
  has not consumed the queue yet.
- Android logcat emits `Worker Started`, `Worker Poll Queue`, `Job Picked`,
  `Job Processing`, `Job Finished`, `Job Failed`, `Worker Stopped`, and
  `Worker Exception` markers for PAD_DIRECT troubleshooting.
- Backend logs emit PAD_DIRECT pending/claim/start/payload/complete/fail events
  when the Android worker reaches the server APIs.

Print Center visibility:

- `PRINTING` status is visible in recent/attention print jobs.
- Claim owner device and claim expiry are shown for Pad Direct jobs.
- Expired `CLAIMED` jobs warn that another Pad may reclaim them.
- Expired `PRINTING` jobs warn operators to confirm whether paper already
  printed before reprinting, because blind reprint may duplicate tickets.

Pilot limitations still remaining:

- Device credentials are still stored in Android `SharedPreferences`; production
  should migrate to `EncryptedSharedPreferences` or Android Keystore-backed
  storage.
- No Android long-running foreground service or background daemon.
- No lease renewal loop during very long physical prints.
- No force-release / mark-failed operator tooling.
- No device-to-printer or device-to-module affinity.
- If physical printing succeeds but complete fails, staff must reconcile in
  Print Center before reprinting.

## PR11D-8: PAD_DIRECT Multi-Printer Routing

PR11D-8 changes PAD_DIRECT execution from a single Android-local default printer
to backend-assigned printer routing. It does not add database migrations,
device-printer affinity, Android background services, force release tooling,
encrypted credential storage, order lifecycle changes, payment/refund changes,
`completeOrder` changes, menu/order business logic changes, PrintDispatcher
routing changes, or REAL-mode server-side printing changes.

Routing model:

- Print Center remains the source of truth for module-to-printer assignment.
- `print_jobs.printer_id` is reused as the assigned printer reference.
- No new table or column is added.
- PAD_DIRECT payload now returns assigned printer fields:
  `printer_id`, `printer_name`, `printer_host`, `printer_port`,
  `printer_endpoint`, `paper_width_mm`, `text_encoding`, `escpos_code_page`,
  and `timeout_ms`.
- Android manual and foreground semi-auto flows print to
  `printer_host:printer_port` from the payload.
- The Local Control Panel printer IP/port fields are only for local printer
  connection tests and fixed test tickets, not real PAD_DIRECT order routing.
- PAD_DIRECT ESC/POS payload generation uses the effective module font size:
  `printer_assignments.font_size` first, then `printer_configs.font_size`, then
  `MEDIUM`. This keeps Web Print Center assignment changes and Android/iPad
  local printing behavior consistent.

Operational behavior:

- Any paired Pad for the store may claim any module job: `GRAB`,
  `FRONTDESK_RECEIPT`, or `HOT_KITCHEN`.
- Backend atomic claim and `PRINTING` state still prevent duplicate claim/print.
- If payload is missing assigned printer details, Android fails the job with
  `ANDROID_ASSIGNED_PRINTER_MISSING`.
- If the Pad cannot reach the assigned printer, Android fails the job with
  `ANDROID_ASSIGNED_PRINTER_UNREACHABLE` and stops the worker.
- Print Center job tables show printer id, name, and endpoint for verification.
- PR11D-12 adds structured native printer diagnostics for assigned printer
  failures. Android records `native_error_code`, `phase`, `bytes_written`,
  exception class/message, endpoint, job/module, printer id/name, and device id
  without logging ESC/POS payloads or device tokens.
- Android now maps assigned-printer failures to more specific error codes:
  `ANDROID_PRINTER_CONNECT_TIMEOUT`,
  `ANDROID_PRINTER_CONNECTION_REFUSED`,
  `ANDROID_PRINTER_NETWORK_UNREACHABLE`,
  `ANDROID_PRINTER_WRITE_FAILED`,
  `ANDROID_PRINTER_FLUSH_FAILED`, or fallback
  `ANDROID_NATIVE_PRINT_FAILED`.
- Safe short retry is limited to connect-phase failures where
  `phase=CONNECT`, `bytes_written=0`, and the native code is `TIMEOUT`,
  `CONNECTION_REFUSED`, or `UNREACHABLE`. Android retries the same job/device/
  endpoint after 500ms and 1500ms, then reports `FAILED` and stops the worker.
- `WRITE` and `FLUSH` failures are never retried automatically because the
  printer may have already received part or all of the ticket. Staff must check
  physical paper output before reprinting.
- `retry_count` remains a failure counter/display value only. It does not
  requeue failed jobs and the worker does not consume `FAILED` jobs.

Pilot limitations:

- Printer endpoints are resolved from current `printer_configs` through
  `print_jobs.printer_id`; there is no printer endpoint snapshot column.
- If a printer IP is changed after a job is already pending, payload uses the
  latest config for that printer id.
- Each Pad must be on a LAN/VLAN that can reach all printers it may claim.
- Device-printer/module affinity is intentionally not implemented in this PR.

## PR11D-9: PAD_DIRECT Immediate Print Trigger

PR11D-9 adds a frontend-to-Android quick trigger for current-Pad order
submissions. It does not add WebSocket printing, Android background services,
backend state-machine changes, order lifecycle changes, payment/refund changes,
or `completeOrder` changes.

Behavior:

- When an order submit or edit-order update succeeds inside the Android Pad
  WebView, the web frontend calls `window.RestaurantPadDevice.kickPrintWorker`.
- If the Pad Direct semi-auto worker is not enabled, the kick is ignored and no
  automatic printing starts.
- If the worker is busy, Android records a pending kick and starts a quick check
  as soon as the current job finishes.
- If the worker is idle, Android cancels the normal idle tick, polls after
  roughly 300 ms, retries once about 700 ms later if no job is visible, then
  returns to normal adaptive polling.
- Normal polling remains required for jobs submitted by other Pads, browser
  clients, reprint actions, and recovery after missed triggers.

This quick window exists because order submission may commit before the
after-commit asynchronous print dispatch has created PAD_DIRECT `print_jobs`.

## PR11D-13: PAD_DIRECT Android Worker Lost Tick Hardening

PR11D-13 hardens the Android foreground/headless PAD_DIRECT worker against the
long-run case where Print Center shows `PENDING / Waiting Pad / Attempt 0`
because no Pad is consuming the queue. It does not change PAD_DIRECT
claim/start-print/payload/complete/fail semantics, pending query rules,
PrintDispatcher routing, order lifecycle, payment/refund behavior,
`completeOrder`, database schema, automatic reprint, or failed-job requeue.

Android worker reliability changes:

- The worker now tracks explicit state: stopped, starting, waiting, polling,
  processing job, stopping, and error-stopped.
- The Local Control Panel shows whether auto processing is enabled, whether the
  worker is actually running, the current device/store, last poll time, last poll
  result count, whether the next poll is scheduled, watchdog status, current
  job/module/printer, last start reason, last stop reason, and last error.
- Manual Stop persists `pad_direct_auto_enabled=false`; after that, app start or
  foreground resume will not secretly restart automatic printing.
- Pairing or manual Start enables auto processing and starts the single worker.
- The worker records `pollScheduled`, `lastPollAt`, and `lastPollFinishedAt` so
  operators can distinguish “no jobs” from “worker stopped polling”.
- A lightweight watchdog checks foreground workers. If auto processing is
  enabled, the app is foreground, no job is in progress, and the worker has not
  polled for more than roughly 10 seconds, Android logs
  `Worker Watchdog Rescheduled` and schedules a fresh poll.
- App pause/stop/destroy cancels future polling. If auto processing was enabled,
  the app foregrounds again, and the previous stop was lifecycle-related, the
  worker safely resumes. Native printing that is already in progress is not
  force-interrupted, but the worker will not pull new jobs while backgrounded.
- Error stops remain visible and require a manual restart from the Control
  Panel, avoiding hidden restart loops after auth/backend/printer failures.

Logging changes:

- Android PAD_DIRECT worker logs use the `RestaurantPadWorker` tag.
- Logs include `Worker Started`, `Worker Stopped`, `Worker Poll Scheduled`,
  `Worker Poll Started`, `Worker Poll Result`, `Worker Picked`,
  `Worker Job Processing`, `Worker Job Finished`, `Worker Job Failed`,
  `Worker Exception`, `Worker Watchdog Rescheduled`, and lifecycle actions.
- Android logs do not print device tokens or ESC/POS payloads.
- Backend pending polling logs now keep returned job counts greater than zero at
  INFO while returned zero jobs is DEBUG, reducing idle log noise while keeping
  actionable queue-consumption evidence.

## PR11D-14: PAD_DIRECT Restaurant Pilot Preventive Hardening

PR11D-14 is a preventive hardening pass for restaurant PAD_DIRECT pilot testing.
It does not change order lifecycle, payment/refund behavior, `completeOrder`,
menu/order business rules, PrintDispatcher routing, PAD_DIRECT claim/start/
payload/complete/fail semantics, failed-job requeue behavior, automatic reprint,
Android background daemon behavior, or device-printer affinity.

Android Local Control Panel visibility:

- The worker status panel shows auto processing enabled/disabled, worker state,
  app foreground, device/store id, last poll time, last poll result count, last
  poll duration, oldest pending job age, last queue delay, last job processing
  duration, consecutive errors, scheduled poll/watchdog state, current job/
  module/printer endpoint, last start reason, last stop reason, and last error.
- If auto processing is disabled, the panel explicitly says no `PENDING` jobs
  will be consumed.
- If the worker is `ERROR_STOPPED`, the panel tells the operator to check the
  displayed reason and restart manually.
- If the worker appears stale for more than roughly 10 seconds while idle, the
  watchdog reschedules a poll and the panel warns the operator.
- While auto processing is enabled, the app is foregrounded, and the worker is
  running, Android keeps the screen awake. The flag is cleared when auto
  processing stops or the app backgrounds. PR11D-14 hotfix ensures this window
  flag update is always marshalled to the Android main thread so a background
  print worker cannot fail a job with `CalledFromWrongThreadException`.

Metrics and logs:

- Android `RestaurantPadWorker` logs include both the existing human-readable
  markers and stable markers such as `worker_started`, `worker_stopped`,
  `poll_start`, `poll_end`, `job_picked`, `claim_duration_ms`,
  `start_print_duration_ms`, `payload_duration_ms`, `tcp_print_duration_ms`,
  `complete_duration_ms`, `fail_duration_ms`, and `job_finished`.
- Android logs do not print device tokens or ESC/POS payloads.
- Backend PAD_DIRECT pending polling logs returned-zero jobs at DEBUG and
  returned-positive jobs at INFO with `oldestJobAgeMs`.
- Backend claim success logs `queueDelayMs`.

Print Center visibility:

- Print job rows show job age, queue delay, total time, claim time, print/fail
  time, claimed device, printed device, printer endpoint, and retry count.
- PAD_DIRECT `PENDING` jobs older than 30 seconds show a warning that they are
  waiting for Pad processing.
- PAD_DIRECT `PENDING` jobs older than 2 minutes show danger messaging that the
  Pad may not be running or auto processing may have stopped.
- `PRINTING` stale and `FAILED` jobs remain visible and require manual operator
  review before reprint.

Database/index note:

- PR11D-14 does not add a schema migration. PR11D-15 should evaluate a low-risk
  index for the PAD_DIRECT pending query, such as
  `(store_id, execution_mode, status, created_at, id)` plus a claim-expiry helper
  if real pilot `EXPLAIN ANALYZE` data shows the pending poll becomes slow.

Restaurant pilot checklist:

- See `restaurant-pad-app/docs/PAD_DIRECT_RESTAURANT_PILOT_CHECKLIST.md` for
  before-arrival checks, 20-order field test steps, failure-state interpretation,
  and PR11D-15 index follow-up.

## PR11E-A: PAD_DIRECT Worker Recovery And Frontdesk Print Health

PR11E-A hardens the Android PAD_DIRECT foreground worker against temporary
network/API interruptions and exposes worker health directly in frontdesk
ordering pages. It does not add Android background daemon behavior, automatic
FAILED-job requeue, automatic reprint, database migrations, order lifecycle
changes, payment/refund behavior, `completeOrder` changes, or any bypass of the
`PRINTING` duplicate-print guard.

Android worker recovery policy:

- `pad_direct_auto_enabled` is now treated as a user preference only. It is set
  to true by pairing/manual Start and set to false only by manual Stop or clear
  pairing.
- Temporary pending-poll/backend/API failures enter `RECOVERING` instead of
  permanently stopping the worker. Auto processing remains enabled.
- Recovery backoff is 2s, 5s, 10s, then 30s. When the backend/network recovers,
  the worker resumes normal polling without requiring the operator to reopen
  the Control Panel.
- `RECOVERING` is visible in Android Control Panel and in the frontdesk print
  health banner. The watchdog does not mistake intentional recovery backoff for
  a lost poll tick.
- High-risk states still stop the worker for operator review: device auth
  401/403, TCP write/flush failures, successful local TCP print followed by
  complete API failure, failed failure-reporting, manual Stop, and other states
  where automatic continuation could duplicate or hide a print.
- Printer connect failures still use the safe short connect retry behavior from
  PR11D-12. If still unreachable, the current job is failed and the worker stops
  so the operator can inspect the assigned printer.

Android bridge additions:

- `RestaurantPadDevice.getPrintWorkerStatus()` returns auto-enabled, worker
  state, recovering/error-stopped flags, last poll time, last error, stop reason,
  device/store id, current job/module/printer endpoint, and recovery backoff
  metadata.
- `RestaurantPadDevice.kickPrintWorker(...)` can now wake an idle worker,
  queue a pending kick while busy, immediately retry a `RECOVERING` worker, or
  restart an `ERROR_STOPPED` worker only when the caller explicitly passes
  operator-confirmed recovery metadata.
- If auto processing is disabled by the user, kick requests are ignored and do
  not secretly restart automatic printing.

Frontdesk visibility:

- The `/frontdesk` table board shows the print health banner. The ordering page
  omits it to preserve space for items and order actions; native worker behavior
  and the board/Print Center recovery controls remain unchanged.
- Routine cached-menu, checking and up-to-date messages are omitted on the
  ordering page. Background caching/refresh, actionable refresh/auth/network
  failures and actual menu-revision change notices remain intact.
- In Android Pad App, the banner shows whether automatic printing is running,
  recovering, stopped, or disabled, plus the latest worker/device/store status.
- In a normal desktop/iPad browser without the Android bridge, the banner says
  that print executor status is only visible inside Android Pad App.
- The `检查打印 / 唤醒打印` button calls the Android bridge. It wakes idle
  workers, triggers a recovery poll, queues a pending kick if a job is already
  running, and asks for confirmation before recovering an error-stopped worker.

### PAD_DIRECT Worker Deterministic Recovery Addendum

The pilot worker now associates asynchronous poll, recovery, watchdog, and job
callbacks with a monotonically increasing worker generation. A callback from an
older generation is logged as `stale callback ignored` and cannot change the
current worker state, schedule a new poll, clear the current job, or overwrite
the current error.

The worker keeps one concrete poll runnable, one recovery runnable, and one
watchdog runnable. Their scheduled timestamps are exposed in the Control Panel
status so `pollScheduled` is not treated as proof that a runnable still exists.
When a claim has succeeded, temporary API failures resume the same job using the
same client attempt token and phase instead of returning it to the pending queue.

Lifecycle pause stops new claims but does not pretend that an in-flight native
print is finished. Returning to the foreground resumes only after the previous
generation settles and only when the user preference still enables automatic
processing. High-risk stop metadata is persisted locally so an Activity restart
cannot silently continue an ambiguous print; operator confirmation is required
to clear that state. This remains a foreground/semi-auto pilot worker and does
not add a background daemon, automatic reprint, or FAILED-job requeue.

## PR11E-BF: Frontdesk Sync, Receipt Routing, And Ordering UI Fixes

This patch keeps the existing order lifecycle, payment/refund behavior,
PAD_DIRECT duplicate-print guard, and printing failure/no-auto-reprint policy.

Behavior:

- Finish table/order continues to publish the existing `order.completed`
  realtime event on the store `frontdesk/orders` topic. Frontdesk table boards
  treat completed/cancelled realtime events as urgent and run a short forced
  refresh instead of waiting for the normal 30 second fallback poll.
- HOT_KITCHEN tickets now show `外卖 / TAKEOUT` at the bottom for pickup/takeout
  orders. HOT_KITCHEN item lines are merged only when stable identity inputs
  match: menu item id, category/combo/station, stable option group/type/code/id
  keys, notes, and kitchen instruction snapshot. Different spicy levels,
  add-ons, removes, or notes remain separate.
- Update-ticket dispatch pre-renders update modules before creating a print job.
  If a module has no printable content for that update batch, such as a beverage
  only update for `GRAB_UPDATE`, the dispatcher skips that module instead of
  creating a `RENDERED_CONTENT_BLANK` failed job. Other modules in the same
  update still dispatch independently.
- FRONTDESK_RECEIPT displays noodle spicy level using stable option
  type/group/code metadata and prints the user-facing option label only as
  display text.
- Noodle customization modals include the same notes/special-instructions field
  below add-ons/removes. The right-side order summary can still display/edit
  notes, and the submitted payload still uses the existing `notes` field.

## PR11D-14G: Ordering Combo Option Ordering

PR11D-14G is a frontend-only ordering UI polish for Android Pad WebView and
desktop browser ordering. It does not change backend menu models, option ids,
option codes, option groups, parent option relationships, price calculation,
order submit payloads, kitchen task generation, HOT_KITCHEN routing, printing
routing, payment/refund behavior, or `completeOrder`.

Behavior:

- For noodle menu items, the customization modal renders the combo / 套餐
  section at the top of the option area before size, soup base, noodle type,
  and spicy level.
- Noodle detection uses stable category codes such as `SOUP_NOODLE`,
  `DRY_NOODLE`, `FRIED_NOODLE`, `NOODLE`, and `NOODLES`, with a structural
  legacy fallback to existing noodle customization groups when old local data
  lacks category codes.
- Combo detection uses the existing normalized `customization.combo` data that
  is built from stable combo option semantics. It does not rely on scattered
  Chinese or English display-name checks in the modal.
- Non-noodle items keep their previous option display order, and drink/fried
  quick-add behavior is unchanged.

## PR11C: Frontdesk User Menu And Staff Store Tools Access

PR11C adds a Web frontdesk user menu for Android Pad and browser workflows. It
does not add Android native pages, Pad Direct, native ESC/POS printing,
payment/refund behavior, `completeOrder` changes, order lifecycle changes,
database migrations, or print routing changes.

Frontdesk user menu behavior:

- The round chef icon in the frontdesk top-left area is a touch-friendly user
  menu button.
- The menu shows the current user, current role, Printing, Menu Management, and
  Logout.
- Printing opens the current store workspace route:
  `/stores/{storeId}/admin/settings/printing` when a store context exists, or
  legacy `/admin/settings/printing` otherwise.
- Menu Management opens `/stores/{storeId}/admin/menu/items` when a store
  context exists, or legacy `/admin/menu/items` otherwise.
- Logout uses the normal Web auth logout flow, clears tokens/auth state, and
  returns to `/login`.

Authorization policy:

- This restaurant configuration intentionally allows `FRONTDESK` staff to
  access store-scoped Print Center and Menu Management.
- `FRONTDESK` receives `admin:menu_manage` and `admin:printing_manage`.
- `FRONTDESK` does not receive `admin:store_config`,
  `admin:user_role_manage`, or `admin:history_limit`.
- Staff Management, Audit Logs, Platform Admin, Owner Home, and other owner
  admin routes remain blocked for `FRONTDESK`.
- Store scope remains enforced by backend `StoreAccessService`; URL store ids
  are not trusted as authorization.

Owner Admin shell behavior:

- When `FRONTDESK` enters allowed admin tools, the shell only exposes Menu
  Management, Printing Settings, and Sign out.
- Owner, Admin, and Manager navigation remains unchanged.

PR11C hotfix notes:

- The frontdesk user menu and logout confirmation render in a fixed portal layer
  so table cards and table board stacking contexts cannot cover them.
- Logout requires explicit confirmation with touch-friendly Cancel and Logout
  actions.
- `FRONTDESK` Store Tools uses a lightweight top toolbar instead of the full
  owner sidebar to keep Printing Settings and Menu Management usable on Android
  Pad landscape screens.
- Store Tools exposes a `返回前台` shortcut back to
  `/stores/{storeId}/frontdesk` when a store context exists, or `/frontdesk`
  otherwise.
- Printing Settings falls back to current store context when `FRONTDESK` cannot
  load platform overview data; this does not grant Platform Admin, Staff, or
  Audit access.

## PR11E-C: Staff Long Login, Permanent Pad Binding, Device Management

PR11E-C keeps the existing POS/order, payment/refund, menu/pricing,
PrintDispatcher routing, and PAD_DIRECT print-job state semantics unchanged. It
adds longer staff Web sessions, clearer separation between Web account logout
and Android Pad pairing, store-scoped device management, and a frontdesk staff
profile modal.

Staff login/session policy:

- `app.auth.access-token-expiration-seconds` is now `2592000` (30 days) in
  local, cloud, pilot, and example backend configs.
- `app.auth.refresh-token-expiration-days` is now `90`; refresh tokens are still
  stored server-side as SHA-256 hashes and rotate on refresh.
- `/api/v1/auth/me` now returns `user.store_name` when the authenticated user's
  default store can be resolved.
- Frontend logout still calls `/api/v1/auth/logout` and clears only
  `restaurant_pos_access_token` / `restaurant_pos_refresh_token`.
- Frontend auth bootstrap clears saved Web account tokens only on true `401`.
  Network errors, timeouts, and ordinary `403` responses no longer erase saved
  tokens.
- Android WebView still has DOM storage enabled and does not clear Web
  localStorage/cookies on app restart.

Permanent Pad binding:

- Android stores Pad Direct `device_id`, `device_token`, `store_id`,
  `device_name`, `registered_at`, `app_version`, `platform`, and
  `pad_direct_auto_enabled` in native `SharedPreferences`.
- Web logout does not call `RestaurantPadDevice.clearDeviceCredentials()` and
  therefore does not remove device pairing.
- Pairing is removed only by explicit `Clear Pairing / 清除配对`, backend
  disable/revoke causing device auth failure until re-pair, Android app data
  clear, or uninstall.
- `RestaurantPadDevice.getDeviceStatus()` returns pairing state, `device_id`,
  `store_id` / `device_store_id`, `device_name`, `registered_at`,
  `app_version`, `platform`, `auto_print_enabled`, and token last four
  characters only.
- Print Center detects current Android pairing via the bridge. A same-store
  paired Pad shows `本机已配对`; re-registering still requires confirmation.
  Cross-store pairing shows a warning and also requires confirmation before
  overwriting native credentials.

Device management API:

- `GET /api/v1/admin/printing/devices?store_id={storeId}` returns registered
  devices with `id`, `device_name`, `store_id`, `organization_id`, `device_type`,
  `platform`, `app_version`, `status`, `is_active`, `last_seen_at`,
  `created_at`, and `updated_at`. It never returns raw device tokens or token
  hashes.
- `PATCH /api/v1/admin/printing/devices/{deviceId}/rename?store_id={storeId}`
  updates `device_name`.
- `POST /api/v1/admin/printing/devices/{deviceId}/disable?store_id={storeId}`
  soft-disables a device with `status = DISABLED` and `is_active = false`.
- `POST /api/v1/admin/printing/devices/{deviceId}/revoke?store_id={storeId}`
  soft-revokes a device with `status = REVOKED` and `is_active = false`.
- All management endpoints require the existing store-scoped printing/admin
  capabilities and do not hard-delete `store_devices`.

Device authentication and `last_seen_at`:

- `StoreDeviceService.authenticateDevice(...)` remains the shared gate for
  heartbeat, pending poll, claim, start-print, payload, complete, fail, and
  release.
- Device auth rejects missing/bad tokens with `401`, and inactive,
  `DISABLED`, or `REVOKED` devices with `403`.
- PAD Direct runtime APIs preserve `ResponseStatusException` HTTP statuses in
  the global API envelope instead of converting expected device/job errors to
  `500`. Device not found returns `404`, invalid or missing device token returns
  `401`, store mismatch and inactive/disabled/revoked devices return `403`, and
  claim/job conflicts return `409`. Rejections log operation, request store id
  when available, device id, HTTP status, failure category, token presence, and
  token last four characters only; raw device tokens, token hashes,
  Authorization headers, and print payloads are not logged.
- Successful device-authenticated calls update `last_seen_at` only when the
  stored value is older than 30 seconds, so rapid poll loops do not write every
  few seconds.
- Heartbeat also refreshes `app_version` and `platform` when those values
  change, without exposing the raw token.

Print Center UI:

- The Pad Direct device table shows device/store/org/status/app/platform,
  recent/ago/very-old activity, and marks the current Android Pad, old devices,
  and likely duplicate active device names.
- Device actions are `改名`, `停用`, and `吊销`, all routed through the new
  store-scoped backend APIs with confirmation for destructive actions.

Staff profile UI:

- The frontdesk round avatar menu now includes `个人信息 / Profile`.
- The modal shows user id, username, full name, role, store id/name,
  organization id, capabilities, enabled feature flags, Android Pad device
  status, and Android print worker status when the native bridge is available.
- In a normal browser, the modal shows that Android native device status is not
  available.

## Offline Ordering PR1: Network Observability

PR1 establishes shared weak-network diagnostics without changing order,
payment, printing, or KDS business behavior.

- `GET /api/v1/system/health` is a small unauthenticated reachability probe. It
  returns only `status` and server timestamp and does not expose application or
  database details.
- Frontend requests record bounded in-memory metrics containing request id,
  method, normalized endpoint, timestamps, latency, response status, timeout or
  network classification, and auth-refresh outcome.
- Metrics never retain request/response bodies, raw URLs with query strings,
  passwords, Authorization headers, access/refresh tokens, print payloads, or
  customer notes.
- Shared connection states are `ONLINE_HEALTHY`, `ONLINE_DEGRADED`,
  `BACKEND_UNREACHABLE`, `BROWSER_OFFLINE`, and `AUTH_REQUIRED`.
- `navigator.onLine` is only an auxiliary browser signal. A low-frequency
  backend probe also runs at startup, every 30 seconds while visible, after an
  online event, and when the app returns to the foreground.
- Menu loading and order submission emit safe stage and duration diagnostics.
- `VITE_NETWORK_DIAGNOSTICS_ENABLED=false` hides diagnostic-facing UI/logging
  without disabling request safety, health tracking, or business functions.

## Offline Ordering PR2: Versioned Menu Cache

PR2 adds a store-scoped, versioned menu snapshot without changing menu pricing,
combo semantics, order submission, printing, or KDS behavior.

- Flyway migration `V2__add_versioned_menu_revision.sql` adds monotonic
  `stores.menu_revision` and `stores.menu_updated_at` columns with safe defaults
  for existing stores.
- Category, menu-item, sold-out, price, active-state, option, and option-order
  management writes increment the owning store revision in the same database
  transaction. Moving data between stores invalidates both affected stores.
- `GET /api/v1/menu/catalog/revision?store_id={storeId}` returns the lightweight
  store/organization revision, policy versions, update time, and ETag. The
  endpoint uses the same store-scoped `ORDER_CREATE` authorization as the full
  catalog.
- The full catalog includes organization id, menu revision, generated time,
  active/sold-out fields, stable option/combo metadata, tax policy version, and
  a deterministic content hash. Catalog reads use a repeatable-read transaction
  so revision and content describe one database snapshot.
- IndexedDB database `restaurant-pos-offline` schema version 1 contains
  `menuHeads` and `menuSnapshots`. Every key includes `accountId`,
  `organizationId`, and `storeId`; snapshots additionally include revision.
- The ordering UI reads and validates the active local snapshot first, renders
  it immediately, then checks the lightweight revision endpoint. A changed ETag
  downloads a temporary full snapshot; scope, revision, and hash must all pass
  before one IndexedDB transaction writes the snapshot and switches the active
  head.
- Interrupted downloads, hash mismatch, and corrupt records never replace the
  previous active menu. When refresh fails, the existing menu remains usable and
  the UI shows its last download time and a stale-cache warning after 24 hours.
- Cached menu content is still advisory. Server-side validation remains the
  authority for menu availability, options, price, tax, and store scope at
  submission time.

## Offline Ordering PR3: Persistent Local Drafts

PR3 adds IndexedDB-backed order draft recovery without changing order pricing,
combo semantics, order lifecycle, printing, KDS, payment, or refund behavior.

- IndexedDB database `restaurant-pos-offline` is upgraded to schema version 2
  with a `localDrafts` store. Every record is scoped by `accountId`,
  `organizationId`, `storeId`, and a table/takeout context key, so drafts cannot
  be restored into another account, organization, store, table, or pickup slot.
- A local draft receives stable `localDraftId` and `clientOrderId` values when
  first created. They remain unchanged for that draft's lifetime and are the
  basis for the later idempotent submission/outbox stages.
- Records preserve the complete current order-line selection, including
  quantities, option ids, combo selections, noodle/spice selections, notes,
  menu revision, server order snapshot/id when available, payload hash,
  submission state, retry metadata, timestamps, and schema version.
- Changes are persisted with a 200 ms debounce. `visibilitychange` to hidden and
  `pagehide` force a final flush so Android WebView backgrounding, refresh, or
  process loss can restore the latest saved draft.
- Existing submitted orders use explicit `SERVER_ORDER_UPDATE` mode; ordinary
  new/draft orders use `LOCAL_NEW_ORDER`. These modes are not submitted through
  one ambiguous contract.
- Empty inactive drafts expire after 24 hours and non-empty inactive drafts
  after seven days. `QUEUED`, `SUBMITTING`, and `CONFLICT` records are never
  removed by automatic cleanup.
- Canceling a draft requires confirmation and removes its local record. The UI
  action is labelled `保存到本机`; it does not imply that the server or kitchen
  received the order. IndexedDB write failures remain visible to the operator.
- PR3 preserves the existing online submit APIs. Atomic offline submission and
  retry are introduced separately by PR4 and PR5; a locally saved draft never
  creates kitchen tasks or print jobs by itself.

## Offline Ordering PR4: Idempotent Atomic Submission

PR4 adds the server-side exactly-once boundary required by a later frontend
order outbox. Existing online draft and submitted-order update endpoints remain
available and their order lifecycle semantics are unchanged.

- `POST /api/v1/stores/{storeId}/orders/idempotent-submit` accepts one complete
  frozen order payload with a stable `client_order_id` / `idempotency_key`,
  organization and store scope, table or pickup context, menu revision, items,
  quantities, options, combo metadata, and notes.
- Flyway migration `V3__add_idempotent_order_submission_and_dispatch_outbox.sql`
  adds `order_submission_requests`, `order_dispatch_outbox`, and the nullable
  `print_jobs.dispatch_source_key`. Unique constraints enforce one submission
  per `(store_id, idempotency_key)`, one dispatch event per source key, and one
  automatically-created print job per dispatch source.
- The first request locks its submission record and uses the existing order
  submit transaction to create the order, items, kitchen/production work,
  inventory effects, and dispatch-outbox records. A concurrent or later request
  with the same store, key, and canonical payload hash returns the original
  order with `replayed = true`; the same key with changed content returns HTTP
  `409` and `IDEMPOTENCY_CONFLICT`.
- Server validation remains authoritative for store ownership, current menu
  revision, item active/sold-out state, option ownership and active state,
  required size/soup selections, and price calculation. Stable submission error
  codes include `MENU_REVISION_STALE`, `ITEM_DISABLED`, `ITEM_SOLD_OUT`,
  `OPTION_INVALID`, `REQUIRED_OPTION_MISSING`, `PRICE_CHANGED`,
  `IDEMPOTENCY_CONFLICT`, and `STORE_MISMATCH`.
- Automatic GRAB, FRONTDESK_RECEIPT, and HOT_KITCHEN dispatch is now recorded in
  `order_dispatch_outbox` inside the order transaction instead of depending on
  an in-memory after-commit executor. A scheduled consumer retries unexpected
  pre-job failures with bounded backoff and resumes pending rows after backend
  restart.
- Dispatch retains all existing REAL, MOCK, DISABLED, and PAD_DIRECT behavior.
  The source key prevents duplicate print-job creation when an outbox event is
  retried. Physical printer delivery remains an external side effect; as before,
  an ambiguous socket failure must be handled visibly rather than automatically
  reprinting a ticket.
- PR4 does not queue requests in the browser. IndexedDB order-outbox states and
  retry policy are introduced by PR5, and clients must reuse the same key after
  a timeout.

## Offline Ordering PR5: Frontend Order Outbox

PR5 adds a foreground IndexedDB submission outbox for new orders. Submitted
order updates continue to use their existing online-only contract; this PR does
not change order lifecycle, payment, printing, KDS, or combo behavior.

- IndexedDB database `restaurant-pos-offline` is upgraded to schema version 3
  with an `orderOutbox` store. Records are isolated by account, organization,
  store, and stable `clientOrderId`, and preserve the frozen request payload,
  payload hash, menu revision, retry metadata, server order id, safe error
  details, timestamps, and schema version.
- The state machine is `LOCAL_DRAFT -> QUEUED -> SUBMITTING -> SUBMITTED`, with
  `FAILED_RETRYABLE`, `CONFLICT`, and `CANCELLED_LOCAL` terminal or operator
  decision states. A queued payload is locked against silent edits.
- Submission freezes item quantities, option ids, combo metadata carried by the
  existing option payload, notes, order context, menu revision, and expected
  subtotal. Every replay uses the same `client_order_id` and idempotency key.
- Network errors, timeouts, and server `5xx` responses retry after 2, 5, 15,
  30, and 60 seconds, then every five minutes. Browser-offline and hidden-page
  states do not send requests; online, foreground, and backend-recovery events
  wake the processor.
- A persisted `SUBMITTING` record is immediately eligible after an app crash or
  reload. The backend idempotency boundary determines whether it creates the
  order or returns the already-created order. The browser marks `SUBMITTED`
  only after receiving a server order id.
- Stable backend `error_code` values flow through `ApiRequestError`. Business
  and idempotency conflicts stop automatic retry and remain available for
  explicit review. Internal stack traces and request payloads are not shown.
- The processor is singleton-scoped to the authenticated account, serializes
  each outbox key, and repairs its schedule after account-generation changes so
  duplicate clicks or lifecycle races do not create parallel submissions.
- Local drafts remain protected while queued, submitting, retryable, or in
  conflict. Operator actions reuse the same key for immediate retry, explicitly
  return a record to editing, or cancel the local record; none create a hidden
  replacement key.

## Offline Ordering PR6: Weak-Network Status UI

PR6 makes server-confirmation state explicit on ordering and frontdesk screens.
It does not treat a browser-local record as an order received by the kitchen,
and it adds no high-frequency polling.

- The ordering page always shows material connectivity warnings. Offline,
  backend-unreachable, and degraded states explain that selections remain on
  the device until the server confirms them. The latest successful backend
  connection time is displayed with the local submission state.
- A cached-menu banner includes its last successful download time. Snapshots
  older than 24 hours warn that price and sold-out state may have changed;
  server validation remains authoritative.
- New-order status copy is centralized and maps `LOCAL_DRAFT`, `QUEUED`,
  `SUBMITTING`, `SUBMITTED`, `FAILED_RETRYABLE`, `CONFLICT`, and
  `CANCELLED_LOCAL` to touch-friendly Chinese operator messages. Only
  `SUBMITTED` says the server and kitchen received the order.
- Queued, submitting, retryable, conflict, and submitted payloads are locked
  against silent item edits. Available actions include immediate retry with the
  same client id, explicit return to editing, error-code inspection, and local
  cancellation. `SUBMITTING` cannot be cancelled while its result is unknown.
- The frontdesk board reads current-account/current-organization/current-store
  IndexedDB records and marks tables or takeout contexts that contain local,
  queued, retrying, or conflicting orders. Split-table badges retain the exact
  seat context. A board-level banner also covers takeout records that have no
  table card.
- IndexedDB save/outbox events refresh these badges while the board is visible.
  The feature does not add a timer, WebSocket, or full-board API request, and
  records from another account, organization, or store are filtered out.
- Error details expose stable operator error codes only; backend stack traces,
  frozen payloads, notes, tokens, and sensitive data are not rendered.

## Offline Ordering PR7: Android Bundled Assets Production Mode

PR7 packages the current React frontend into the Android APK through a verified
build pipeline. It does not change order lifecycle, payment/refund,
`completeOrder`, menu pricing/combo semantics, KDS transitions, or PAD_DIRECT
claim/printing behavior.

- `restaurant-pad-app/scripts/build-bundled-apk.sh` creates one frontend build
  version, runs the Vite production build, removes all old Android assets,
  copies the complete new dist, creates SHA-256 `asset-manifest.json` and
  `build-info.json`, verifies entry JS/CSS and every file hash, then invokes
  Gradle. Android `preBuild` independently runs the verifier and fails on stale,
  missing, modified, or untracked assets.
- Bundled mode now starts at `https://restaurant-pad.local/`; the existing SPA
  asset handler still falls back to `index.html` for store routes. Android
  injects runtime API base, WebSocket base, paired store id, app/build version,
  asset-manifest hash, and IndexedDB schema version before React starts. Tokens,
  printer endpoints, and secrets are not compiled into that config. The original
  `lanzhou` flavor remains server-configurable; the independent `allo` flavor
  fixes API/WSS to `pos.allonouilles.com`, uses `com.allonouilles.pos`, its own
  verified assets and local sandbox, Allô branding and HTTPS-only transport.
  Its fixed cloud origin is public configuration, not a credential.
- IndexedDB `restaurant-pos-offline` advances additively from schema version 3
  to 4 with `workspaceSnapshots`. Existing menu snapshots, local drafts, and
  `orderOutbox` records are not deleted or recreated, so APK upgrades preserve
  queued submissions and their stable idempotency keys.
- Offline cold start may use only a locally present token plus an auth snapshot
  validated online within the previous 24 hours. The cached workspace exposes
  only the last online-validated store. While that snapshot is active, routes
  are restricted to frontdesk ordering; login/account switching, cross-store,
  owner/platform/admin, KDS/Pickup, and payment access are blocked.
- Cached auth/store data is used only for network errors, timeouts, and temporary
  server `5xx`. `401` and `403` never fall back. Browser `online` and foreground
  recovery re-run `/auth/me` and store context requests so session, role, and
  membership changes replace or invalidate the snapshot.
- In the configurable Lanzhou flavor, the Local Preview Web App URL remains a diagnostic/rollback path. Bundled mode
  installs no Service Worker and does not cache authentication responses,
  mutating API calls, or order submissions as HTTP responses. The bundled login
  form does not compile a default account name or password into the APK.
- Full build, security boundary, upgrade-preservation, and real-device cold
  start checks are documented in
  `restaurant-pad-app/docs/BUNDLED_ASSETS_PRODUCTION.md`. Network fault
  injection and long-running multi-Pad verification remain PR8 scope.

## Offline Ordering Hotfix: Terminal Local Draft Lifecycle

This hotfix fixes a same-table ordering regression introduced by local draft and
outbox restore behavior. It does not change order lifecycle, payment/refund,
`completeOrder`, printing, KDS transitions, menu pricing/combo semantics, or
PAD_DIRECT worker behavior.

- Root cause: after a table order was submitted and later finished, the next
  `Start Order` for the same table reused the context-scoped local draft and its
  `SUBMITTED` outbox record. `OrderingPage` interpreted that restored
  `SUBMITTED` state as a fresh submit completion and immediately navigated back
  to the table board.
- The local draft opener resolves the saved draft and related outbox state
  before exposing either to React state. `CANCELLED_LOCAL` and confirmed server
  terminal states (`COMPLETED`, `CANCELLED`) start a new empty `LOCAL_DRAFT`
  using the same account/organization/store/table context but new
  `localDraftId` and `clientOrderId` values. `SUBMITTED` is server-confirmed but
  not terminal; it remains linked until the server reports whether the order is
  active or complete.
- Active offline work remains protected. `QUEUED`, `SUBMITTING`,
  `FAILED_RETRYABLE`, and `CONFLICT` records are not rotated or deleted, so
  weak-network submissions and operator-review conflicts keep their original
  idempotency keys.
- When the outbox later reports `SUBMITTED`, the active local draft is removed
  only if its `clientOrderId` still matches the submitted record. This avoids
  deleting a newer same-table draft created after the old order completed.
- The fix is frontend-only IndexedDB lifecycle handling. Backend idempotency,
  kitchen task creation, print job creation, and finish-table behavior remain
  unchanged.

## Pilot Reliability: Weak-Network Submission Consistency

The `PR-PILOT-RELIABILITY-1` weak-network fix keeps one submission identity and
one in-flight request for each local order. It does not change the order
lifecycle, payment/refund, `completeOrder`, printing dispatch, KDS, or inventory
behavior.

- Root cause: automatic outbox replay and a manual submit could observe the same
  outbox record while only one caller owned the network result. In addition,
  unconditional IndexedDB writes allowed an older `QUEUED` or `SUBMITTING`
  snapshot to overwrite a newer `SUBMITTED` record, and a delayed same-table
  draft save could overwrite the next order lifecycle.
- `processOrderOutboxRecord(...)` now shares one Promise per outbox key. Manual
  submit and foreground replay therefore await the same request and the same
  returned order id. Every retry continues to use the original
  `client_order_id` / idempotency key.
- IndexedDB outbox writes preserve confirmed `SUBMITTED` state, reject stale
  attempt counters, and distinguish `FAILED_VALIDATION` from retryable network
  failures and `CONFLICT`. Same-table draft saves use a client-order compare and
  set guard so an old async write cannot replace a newly rotated draft.
- A lost response after a successful server commit is safe: replaying the same
  store, key, and payload returns the original order with `replayed = true`, then
  the client records `SUBMITTED`. A changed payload under the same key remains a
  non-retryable HTTP `409 IDEMPOTENCY_CONFLICT`.
- The former generic HTTP `400` for an existing active table/pickup order came
  from `OrderServiceImpl.createOrReplaceDraftAndSubmit(...)`. It now returns
  HTTP `409 ORDER_CONTEXT_CONFLICT`; a stale server draft similarly returns
  `409 SERVER_ORDER_UPDATE_REQUIRED`.
- Completed and cancelled orders were not found in the editable-order query;
  the query remains limited to `draft`, `submitted`, `preparing`, and `ready`.
  The observed previous-order symptom was instead consistent with restoring a
  terminal local draft/outbox lifecycle, which is now rotated before a new
  same-table order opens.
- Logs include only safe, truncated submission identifiers, store id, attempt,
  HTTP status, resolution, replay result, and returned order id. Tokens, full
  payloads, notes, and customer data are not logged.

## Pilot Reliability: Receipt Formatting Rules

All dine-in GRAB, FRONTDESK_RECEIPT and HOT_KITCHEN tickets share the same
leftmost first-line table header. Normal tickets show only the complete table
label; update tickets show `<table label> (UPDATE)` on that line, followed by
the separator. There is no `桌号：` prefix or separate
`UPDATED` title for dine-in. Labels such as `1里`, `1-左` and `1-右` remain
complete; the existing legacy `-A` / `-B` display conversion is retained.
The table label retains its existing LARGE markup and font commands. The inline
` (UPDATE)` suffix uses normal width after the LARGE closing marker, keeping
labels such as `1-右 (UPDATE)` within the 80mm printable line instead of
enlarging the suffix fourfold. Both ESC/POS encoders honor this leading LARGE
span and preserve existing whole-line markup behavior. MOCK previews and
PAD_DIRECT payloads use the same rendered snapshot; ESC/POS initialization
resets alignment to the left and no centering or indentation is added.
Every newly rendered dine-in ticket also carries one `[[TOP_FEED_16MM]]`
layout prefix. Both ESC/POS encoders consume it after initialization and before
any original text/blank lines: `GS P 0 254`, `ESC J 160`, then `GS P 0 0`.
This commands an additional nominal 16mm forward feed, above the existing
paper margin, and restores default units before body spacing and the original
end cut. Duplicate leading markers collapse to one feed; no extra LF is emitted
for the marker. MOCK previews consume the same prefix as an additional 16mm
spacer inside the existing padded preview. A new dine-in reprint job adds the
prefix once to its copied frozen content without rewriting its source job.
Physical paper length requires a field measurement; protocol tests alone do not
constitute a measured physical-print result. The exact-artifact checks and their
limits are recorded in [dine-in top-feed evidence](docs/DINE_IN_TOP_FEED_20261023.md).
Takeout headers, item/price formatting, dispatch routing and frozen historical
PrintJob contents retain their existing behavior.

Receipt formatting restored in this batch was recovered from historical commits
`19c2e2b` and `3e43593`; it had been overwritten by the foundation snapshot in
`943ed07`.

- GRAB fried-item rows aggregate only when stable item identity, station,
  options/modifiers, combo role, and notes all match. Examples are `2*炸虾` and
  `1*春卷`. Different notes or options remain separate rows in first-occurrence
  order.
- GRAB noodle rows always show a single-bowl quantity, for example
  `中酸×1 | +蛋×2 | 备注：少汤`. Identical multi-bowl output keeps the established
  grouped format.
- HOT_KITCHEN keeps its renderer-specific multiplication mark and aggregation,
  for example `炸虾 ×3`. Different options or notes remain separate
  `炸虾 ×1` rows. A single noodle also prints `中酸×1 | +蛋`.
- FRONTDESK_RECEIPT uses customer-facing Chinese labels. Examples include
  `中碗牛肉面` and `1* combo 大碗牛肉面`; it does not expose `传统牛肉面`,
  `regular`, or `large`. Egg, side, spice, options, and notes retain their
  existing order.
- GRAB, HOT_KITCHEN, and FRONTDESK_RECEIPT intentionally retain separate
  display syntax. This batch does not unify their renderer output or change
  dispatch/routing behavior.

## Pilot Reliability: Menu Item Display Ordering

Flyway migration `V4__add_menu_item_sort_order.sql` adds the first persistent
item-level order to `menu_items`.

- Existing items are backfilled per `(store_id, category_id)` in stable id order
  using positions `10, 20, ...`. `sort_order` is non-null and indexed by
  `(store_id, category_id, sort_order, id)`.
- `PUT /api/v1/admin/menu/categories/{categoryId}/items/reorder` accepts
  `store_id` and the complete ordered `item_ids` for one category. The service
  locks that category's rows, rejects duplicate, missing, cross-category, and
  cross-store ids, renumbers the full category in one transaction, and advances
  the store menu revision once.
- Menu Management exposes 44 px up/down controls after the operator selects one
  category and clears other filters. It optimistically updates the list, blocks
  duplicate operations while saving, restores the old order on failure, and
  reloads the persisted order after success.
- New items append at the category maximum plus ten. Moving an item to another
  category also appends it to the new category; disabling or re-enabling an item
  preserves its position.
- Current catalog version `menu-catalog-v4` includes item `sort_order` and
  nullable `default_combo_egg_component_code` in the deterministic content hash.
  Ordering sorts by position with item id as a stable fallback. The new frontend
  retains v2/v3 snapshot hash support until a normal network refresh succeeds;
  this is not a claim that an old frontend can validate a new v4 response.
  Android bundled-frontend builds must be aligned to the accepted frontend
  before a later Production rollout. This does not require native-code changes
  and does not authorize APK installation, Pad mutation or Production release.

## Pilot Reliability 2: Terminal Drafts, Noodle Default, And Reorder UX

`PR-PILOT-RELIABILITY-2` addresses three restaurant-pilot issues without
changing order completion semantics, payment/refund, printing state, KDS,
Pickup, Inventory, Platform Admin, or Redis.

- IndexedDB `localDrafts.submitState` and `orderOutbox.state` now recognize
  server terminal values `COMPLETED` and `CANCELLED`. Terminal writes take
  precedence over late queued/submitting callbacks. Matching records are
  finalized only by account, organization, store, and exact `serverOrderId`;
  old displayed items are cleared without deleting a newer same-table draft.
- A successful finish response and `order.completed`/`order.cancelled`
  frontdesk events finalize matching local records immediately. On app resume,
  board load, or network recovery, known `serverOrderId` values are reconciled
  with the server. If the linked order is still active it opens as the server
  order; if it is terminal, opening the table creates a blank draft with new
  local and idempotency identities. Network failure never downgrades a known
  server-order snapshot into a local new order.
- The board warning counts `LOCAL_DRAFT`, `QUEUED`, `SUBMITTING`,
  `FAILED_RETRYABLE`, and `CONFLICT`. It provides an explicit processing entry
  for each local record: continue/edit, retry with the same client order id,
  check a submitting result, or cancel only when the state is safely local.
  It excludes confirmed `SUBMITTED`, validation failures that are not active,
  local cancellations, and server terminal records. Workspace snapshots
  contain auth/store context only and therefore require no order cleanup.
- Chicken shredded cold noodle uses stable SKU
  `cold_noodle_shredded_chicken`. Its first active `NOODLE_TYPE` option is the
  new-order default; stable code `noodle_thin` is moved first by Flyway
  `V5__set_cold_chicken_noodle_default_type.sql`. The migration is scoped to
  that SKU, advances affected store menu revisions, and leaves every other
  noodle item unchanged. Menu Management displays noodle types and supports a
  one-touch `设为默认` action through the existing option reorder API.
- Menu item ordering now has an explicit category-scoped sorting mode. The
  operator selects one category and taps `开始排序`; search, station, and status
  filters are temporarily cleared so the complete category is visible, then
  restored on exit. Enabled arrows use high-contrast 44 px controls, while only
  unavailable boundary directions or an in-flight save are disabled. Each move
  keeps the existing transactional API, optimistic rollback, persisted reload,
  and menu-revision cache refresh behavior.

## Pad Cached Menu Submission Compatibility

Pad ordering is cache-first so a temporarily stale menu is an expected weak-
network condition, not an order concurrency conflict.

- A menu revision, display name, category, price, sold-out/active flag, or
  option change produces a structured `menu_snapshot_drift` warning. It does
  not return `MENU_REVISION_STALE`, `PRICE_CHANGED`, `ITEM_DISABLED`, or
  `OPTION_INVALID` as an order conflict.
- A line captures immutable item and selected-option snapshots when it is added
  to the local draft. A later background menu refresh affects only newly added
  lines; it does not rename, reprice, or remove existing draft lines.
- The idempotent submit payload carries item/option names, prices, stable codes,
  category, station, SKU, `local_draft_id`, and the diagnostic
  `menu_revision`. The server persists those submitted snapshots and does not
  reprice the order from the current menu.
- Flyway `V6__add_order_item_routing_snapshots.sql` adds nullable
  `station_id_snapshot` and `item_sku_snapshot` columns and backfills existing
  rows from `menu_items`. This is additive and preserves existing orders.
- A missing or deactivated menu item/option can still be submitted from an
  already-created draft when its snapshot is complete. Current catalog refresh
  prevents new selection of records that are no longer active.
- Existing local outbox records incorrectly stopped by a menu-only
  `CONFLICT`/`FAILED_VALIDATION` are upgraded in place to `QUEUED` with the
  same `localDraftId` and `clientOrderId`. When an older draft predates line
  option snapshots, recovery uses its retained revision-specific IndexedDB
  menu snapshot if available. No draft or order items are deleted.
- `menu_revision` is diagnostic and excluded from the current idempotency hash;
  the backend still accepts legacy hashes for in-flight pre-upgrade requests.
  Snapshot prices and all actual order content remain hash-protected.
- Genuine server concurrency remains unchanged: a reused key with different
  order content returns `IDEMPOTENCY_CONFLICT`; occupied table/context and
  non-editable server-order states continue to return their existing 409
  conflicts.

The structured warning records `storeId`, optional `deviceId`, table,
`localDraftId`, `serverOrderId`, local/server menu versions, `menuItemId`,
mismatch type, and submitted/server names and prices. The normal Web order API
does not currently expose a native Android device id, so that field is null
unless a client explicitly supplies the optional diagnostic value.

## Pilot Reliability: Print Attention Acknowledgement

### Printing reliability V30

Manual reprint creates a new job in both Order Center/Dine-in and Print Center.
The original status, attempts, ownership, timestamps and frozen text are never
reset. Print Center copies frozen text; order reprint retains full-current-order
content. A Store-serialized manual intent reuses the unique dispatch source key
for replay protection. REAL manual output starts only after reservation/job/
PRINTING commit; completion persistence uses a new transaction. Failure after
output retains the committed intent and cannot cause same-key retransmission.
Active same-order/module jobs require explicit operator
confirmation with a current-state fingerprint; backend revalidates under lock.
All three UIs share queued/claimed/printing/printed/failed messaging, preserve
unknown-outcome request identity in durable localStorage partitioned by API
environment, account/Organization and exact order/job path (no credential
copies). A later 401/403 or renderer recreation cannot discard that identity.
They follow only the returned job and kick the Pad
as a latency optimization—not evidence of physical success.

Operational PAD_DIRECT submit/update/reprint carries a native HMAC attestation
bound to exact HTTP body/path, Bearer digest, device and bounded timestamp.
React retains its existing API, offline outbox and idempotency responsibilities.
The full device token never enters JS, localStorage, order snapshots or logs.
Backend verifies device ACTIVE/enabled and Store/Organization scope. The outbox
persists `originating_device_id`; dispatched jobs retain `preferred_device_id`
and a once-set 10-second `preferred_device_until`. This window follows the
existing 300ms kick, 700ms fast retry, 4s idle and 1s outbox timing. It applies
only to PENDING, is enforced by both paginated query and atomic claim, and does
not alter printer routing. Expired CLAIMED ownership can be reclaimed; PRINTING
never fails over. Atomic start-print also checks current device, attempt and
unexpired claim. V30 adds nullable fields/index only, with no historical rewrite.

Android 0.3.0-printing-reliability adds request proof and a process-wide native
transport lane with bounded connect/write/flush execution. Deadline cancellation
closes the socket and waits for actual exit; an unconfirmed exit or possible
partial write remains uncertain and cannot trigger blind resend. Activity
ownership protects persisted safety state and UI callbacks. Renderer loss
recreates only WebView UI, not the worker or current PRINTING job. Diagnostics
include worker/native phase, generation, Activity/renderer state, elapsed time,
bytes and safe error codes, without payload or credentials. JVM transport tests
are not real Android/printer proof; Owner hardware acceptance remains separate.

The matching rebuilt bundled APK is required before operational PAD_DIRECT use
of this backend. Staging remains endpoint-free MOCK/DISABLED under its reviewed
runbook; physical three-Pad/printer validation is an explicit later Owner Gate.

`remove_onion` and legacy 走洋葱 resolve to 走洋葱, never 走葱. Configured display
rules retain priority and green-onion/cilantro/all-vegetable identities remain
distinct. Only new rendering changes; historical order/job snapshots are frozen.

### Attention acknowledgement

Flyway migration `V7__add_print_job_attention_acknowledgement.sql` adds an
additive acknowledgement snapshot to `print_jobs`. The Print Center can mark a
job as handled without changing its `status`, `error_code`, `error_message`,
`retry_count`, `printed_at`, or reprint behavior.

- `POST /api/v1/admin/printing/jobs/{jobId}/acknowledge` is store-scoped and
  uses the existing `admin:printing_manage` / `admin:store_config` access
  check. The optional note and job/module/status metadata are written to the
  existing audit log; ticket payloads are not logged.
- The response carries the acknowledgement timestamp, actor, note, and the
  status/retry/error snapshot captured at acknowledgement time. A job is quiet
  only while all of those state fields still match. A later retry, error-code
  change, or status change makes the job visible for attention again.
- The Print Center removes currently acknowledged jobs from the attention
  counter but retains them in recent history with an `已人工处理` marker. The
  existing job-snapshot reprint endpoint remains unchanged; uncertain
`PRINTING`/write-flush cases still require operator judgment before reprint.

## Pilot Reliability: Menu Cache Notice And Refresh

The ordering screen continues to load a valid store-scoped IndexedDB menu
snapshot first and checks the server revision in the background. The refresh
action is non-destructive: it never clears current order lines, frozen item or
option snapshots, local drafts, outbox records, or client order identities.

- Refresh results are explicit: updated, already current, failed while keeping
  the local cache, backend unreachable, or authentication required.
- Cache notices use a session-only dismissal key scoped by account,
  organization, store, and menu revision. A later revision or store/account
  change therefore shows the full notice again. The collapsed state still
  shows cache age and a refresh button; global connection warnings are not
  hidden by dismissal.
- A successful menu refresh affects only items added after the refresh.
  Existing draft lines retain their captured price, name, options, and notes.

## Current Restaurant Pilot Boundary

The concise enabled/disabled matrix for this reliability batch is maintained in
`docs/CURRENT_PILOT_SCOPE.md`. The current pilot includes authenticated,
store-scoped ordering, weak-network drafts/outbox, printer restaurant mode,
PAD_DIRECT, menu management, item ordering, and cloud deployment. This batch
does not enable or modify KDS, Pickup, Inventory, Platform Admin, Redis,
Payment, refund, or `completeOrder` behavior.

## Pilot Reliability Batch Delivery

The current branch `codex/pilot-site-reliability-batch` contains one controlled
现场可靠性批次 split into five independently reviewable commits. The commits
are intentionally not merged into `main` by the development workflow:

1. PAD_DIRECT worker deterministic recovery, generation-safe callbacks,
   lifecycle handling, persisted high-risk stop state, and health visibility.
2. Actionable local order outbox entries for drafts that are not yet confirmed
   by the server. Retry keeps the original client order id; editing is allowed
   only for locally safe states, while `SUBMITTING` and uncertain retryable
   results remain protected.
3. Store-scoped print-job attention acknowledgement with additive Flyway V7
   snapshot columns. Acknowledgement never changes status, retry count,
   printed time, error code, or reprint semantics.
4. Non-destructive menu-cache refresh, revision-scoped dismissal, and explicit
   cache refresh status. Existing draft lines, option snapshots, prices,
   outbox records, and client order identities are never replaced by a refresh.
5. Regression tests, pilot scope documentation, and the operational runbook
   for validating and rolling back the batch.

This batch does not add automatic reprint, a background daemon, payment or
refund behavior, `completeOrder` changes, KDS/Pickup work, or a database data
cleanup. V7 is additive and must be migrated before enabling the acknowledgement
API on a database that has not yet applied it. The Android worker remains a
foreground/semi-auto pilot component and still requires real-device testing
after APK installation.

## Operational Display Rule Sources

The authoritative operational reference for the intentionally different
frontdesk customer-facing names and GRAB kitchen-production names is
`docs/operations/FRONTDESK_GRAB_ITEM_NAME_RULES.md`
(`OPERATIONAL_DISPLAY_RULE_SOURCE`). It records stable SKU and option-code
mapping rules, kitchen-task snapshot precedence, grouping/quantity formats,
fallback behavior, and the required GRAB regression coverage. This system
document keeps only this summary and link; it must not duplicate the full
per-item mapping table.

## STG-008 non-web realtime boundary

The guarded `staging-synthetic-bootstrap` profile excludes the WebSocket
configuration and its STOMP publisher, while providing a profile-specific
no-op `RealtimeEventPublisher` so ordinary service wiring remains valid.
This boundary is limited to the non-web one-shot; normal web realtime behavior
is unchanged.

## Staging synthetic/test fixture cleanup boundary

The bounded Store fixture cleanup path is documented in
`docs/governance/README_STAGING_SYNTHETIC_FIXTURE_CLEANUP.md`. It is a separate
Owner-authorized Staging reconciliation endpoint, not general Store deletion.
It requires exact Organization Owner authorization, the explicit Staging Phase
B runtime gate, explicit audited Store IDs and a dry-run before execution.
Store-local fixture rows are removed transactionally only after dependency and
FK preflight. STG005/source/reference Store 1, Chain Master Menu, Store Profile,
Master identity, shared authority and historical evidence remain protected.
The additive V26 cleanup ledger makes execute replay and changed-key conflicts
auditable; ordered Store locks and a per-key advisory lock serialize cleanup
requests without weakening the existing Store boundary.
Production is fail-closed and has no mutation path.
The 2026-08-22 audited cleanup execution retained only STG005 Store 1 and
deleted Store-local fixtures 2-17 through this path; sanitized execution
evidence is recorded in
`docs/governance/PHASE_B_STAGING_SYNTHETIC_FIXTURE_CLEANUP_EXECUTION_EVIDENCE.md`.

## Phase B Part 2 Owner Manual Acceptance P0/P1 Repair

The Owner-approved repair keeps internal readiness and runtime safety while
removing accidental product and request complexity:

- Frontdesk table state starts empty and renders loading, legitimate zero-table,
  or retryable error states until the current Store response arrives. Production
  UI no longer uses T1-T8 demo tables as initial or failure fallback data.
  Store/request generations clear prior table, occupancy, order, and offline
  presentation and reject late cross-Store responses while preserving whole,
  left, and right split-table entry semantics.
- Frontdesk realtime uses the existing SockJS/STOMP `/ws` transport directly,
  emits sanitized lifecycle phases, refreshes from Store-scoped events, and
  retains visibility-safe reconciliation polling. Connected polling is 120
  seconds; disconnected fallback is 30 seconds. Offline server-order
  reconciliation de-duplicates IDs, removes confirmed terminal records, and
  limits detail reads to three concurrent requests.
- Post-submit print visibility is coordinated once per `Store + order`; a new
  coordinator cancels the previous run, unmount/Store changes abort pending
  reads, and authorization/capability/policy responses stop retries instead of
  producing repeated 403/409 traffic.
- Printing output requirements are Store-scoped and independent. Enabled roles
  are required; disabled/excluded roles are `NOT_REQUIRED`. Part 2 logical roles
  are canonical; existing assignment rows are consulted only as a compatibility
  fallback for legacy Stores that do not have the corresponding logical role.
- `MOCK` renders and persists ORIGINAL/UPDATE/reprint snapshots for enabled
  roles without a physical printer, endpoint, Pad, or transport. REAL and
  PAD_DIRECT retain their existing physical capability and cloud-private-
  endpoint guards. Disabled roles never generate PrintJobs.
- Printing history/options management access is separate from physical runtime
  capability. It still requires Store authorization, enabled Printing module,
  and canonical LIVE lifecycle. Dispatch and reprint revalidate role, mode,
  policy, and applicable physical capability.
- Dispatch outbox terminal results now record explicit `DISPATCHED`,
  `MOCK_RENDERED`, `SKIPPED`, `POLICY_BLOCKED`, `CAPABILITY_UNAVAILABLE`, or
  `FAILED` outcomes. A skip without a PrintJob is no longer reported as normal
  completion; exceptions remain retryable with the existing lease/backoff and
  source-key idempotency.
- Admin Dashboard and Printing selectors use authorized workspace summaries
  instead of the global platform overview payload. Dashboard reads no longer
  refetch after their own response supplies an organization id, stale Store
  responses are ignored, and platform service Store reads use repository-level
  Store predicates while the authorized global Platform Admin view remains.
- Staging infrastructure hygiene is bounded by fixed-root, exact-environment,
  dry-run plan/digest, protected-set, clean detached worktree, local Docker
  context, and Production/volume/database no-mutation guards. Release removal
  uses `git worktree remove`; BuildKit cleanup excludes images and volumes and
  is limited to old reclaimable immutable unshared zero-use cache. Container
  log retention remains bounded by Compose and Staging Nginx emits sanitized
  request/upstream timing fields. Host journald remains policy-only because the
  host is shared and this package does not authorize Production logging changes.
  The fixed Staging `state/postgres` bind is metadata-validated as an explicit
  protected boundary and is never traversed by release evidence discovery.
  Historical owner-owned regular evidence may retain its bounded legacy
  non-executable mode inside the fixed owner-only evidence directory; the
  retention tool never rewrites historical evidence to normalize permissions.
  A same-owner, canonical exact-SHA legacy release with unsafe metadata is
  retained without content inspection and can never become a deletion target;
  a legacy release that fails HEAD, clean status, submodule, or worktree
  registration validation is retained the same way. Current and previous
  verified releases still require full clean validation.

This repair adds no Flyway migration, Owner readiness step, general Store
delete UI, real Printer/Pad binding, Production mutation, KDS/Pickup
optimization, or Phase C scope.

## Production V26 control-checkout boundary

The V10 to V26 release tooling keeps the detached tooling checkout completely
clean. The long-lived Production control checkout must have no tracked drift,
while its untracked status may contain only the six fixed runtime path classes
already required by operations: the Production lock, backup directory,
bootstrap secret file, database/Nginx data directory, and the two retained
legacy Store migration archives. Missing allowlisted artifacts are tolerated,
but any additional untracked path fails closed. This distinction lets the
release validate the actual Production filesystem without weakening source,
Compose, credential, database, image, or exact-SHA checks.

## Production V26 internal rehearsal access

The Production-shaped rehearsal uses one run-owned Docker network with
`Internal=true` and no published host ports. The host reaches backend health and
the frontend only through their exact private bridge addresses. Before smoke
reads a token, database identity or API, it verifies the immutable database,
backend and frontend container IDs, the random run label, the exact three-member
network, private frontend address and absence of every published port. Live
Production/Staging database names and ordinary non-loopback URLs remain rejected.
This accommodates Docker engines that intentionally suppress port publication
on internal networks without weakening clone isolation or opening a public edge.

## Production V26 PostgreSQL restore readiness

Every fresh-container restore waits past the PostgreSQL image entrypoint's
temporary initialization server. The helper requires the exact post-init
completion log marker, a successful readiness probe, a still-running and
non-restarting container, and a second readiness probe after a stability delay.
Only then may `pg_restore` start. This prevents a transient initialization
`pg_isready` response from racing the entrypoint's normal fast shutdown, while
keeping the existing timeouts, exact container ownership and cleanup behavior.

## Production V26 station smoke route

The authenticated Production clone smoke reads Store-scoped stations through
the existing `/api/v1/admin/platform/stations` contract. The shorter
`/api/v1/admin/stations` path is not an application endpoint and must not be
used as a release gate. Authorization, Store module checks, non-empty legacy
data validation and all other read-smoke requirements remain unchanged.

## Production V26 Organization authority smoke

The bearer filter uses the signed token to identify the user and then reloads
the user's current role and active Store/Organization memberships from the
database. The token's `organization_id` claim is not an authorization source.
Production smoke therefore supplies an intentionally inconsistent claim and
requires both Store context and workspace data to retain the canonical
database Organization, reject the claimed nonexistent Organization, and still
deny an unavailable Store. This tests the implemented single source of truth
without incorrectly denying a valid Owner access to their own Store.

## Production V26 isolated inventory fixture

Production may legitimately have no configured inventory items or menu BOMs.
The V26 write rehearsal therefore creates one synthetic Store-scoped inventory
item, one menu-item BOM and one positive audit transaction in a single atomic
statement after the immutable clone ownership guard. It then submits and
updates a real synthetic order through the application API and requires the
normal order inventory transactions to reconcile. This fixture cannot run in
live read smoke, never reaches Production or Staging, and is removed with the
run-owned clone volume.

## Production-safe Owner Business Store creation

The product Create Store workflow uses the Organization-scoped business API,
not the Staging-only Phase B validation-fixture endpoint:

- `GET /api/v1/owner/organizations/{organizationId}/stores/create-catalog`
- `POST /api/v1/owner/organizations/{organizationId}/stores`

Both operations require an authenticated application `OWNER`, an active
`OWNER` membership in the exact Organization, and an active Organization.
They deliberately do not require membership in a Store that does not yet
exist. The Owner overview returns the
canonical `can_create_store` capability for each Organization; the frontend
does not infer this permission from a label alone.

Create is a single idempotent, transactional business action. It reuses the
reviewed Profile/Master Menu provisioning engine and creates a Store-local
menu and mappings, modules, stations, default tables, Owner Store membership,
logical printer roles, operational readiness evidence and activation record.
The result is a `BUSINESS` Store with canonical LIVE (`status=active`,
`lifecycle_status=ACTIVE`) state. A changed request under the same
`Idempotency-Key` conflicts, and a failure rolls back the Store aggregate.

The action does not create staff users or credentials, devices, Printer
endpoints, or Pad bindings. Printing remains endpoint-free, unbound and
`DISABLED`; optional hardware does not block Store LIVE or management access.
The existing `/phase-b/store-provisioning` family remains a Staging-only
synthetic validation path guarded by its Platform feature and runtime gates.
No schema or Flyway change is required for the business path.

## Production V26 application-only blocker promotion

V26-to-V26 blocker repairs with no Flyway change use the reviewed
`deployment/cloud/production-v26-app-patch-promote.sh` path. It promotes only
the exact immutable backend/frontend image IDs already accepted on Staging,
requires digest-bound Owner-shaped acceptance evidence, preserves the exact V26
Flyway ledger and database container, and performs no build, pull, migration,
restore, or Production write smoke. Acceptance evidence is a strict typed
contract bound to the exact runtime/preflight/approval and fresh request run;
the promotion also freezes Production environment, target/rollback Compose and
current runtime configuration fingerprints before replacing either app image.
The same helper supports a bounded `SMALL_FRONTEND_DISPLAY_ONLY` acceptance
profile. That profile requires exact source/image/evidence identities, explicit
`NO` declarations for backend business, database, Flyway and Android changes,
`NONE` printing impact, passing focused tests/build/visual acceptance, and the
fixed seven noodle-label visual and unchanged-order-semantic proof. The original
business Store acceptance profile remains backward compatible and unchanged.
The Staging Owner-shaped acceptance action remains executable on the reviewed
host when `jq` is absent: `ops001-jq-compat.py` implements only its fixed,
fail-closed expressions and rejects every unknown filter.
The retained TWIN001 synthetic fixture deliberately uses the product-shaped
login identifiers `owner` and `manager`; the Staging-only acceptance client
accepts exactly those two compatibility identifiers in addition to the
`STG005_*` convention. Arbitrary unprefixed identities remain fail-closed, and
credential rotation remains bound to the exact approved Owner identifier.

The V26 application-only promotion also recognizes the one established V26
legacy runtime shape where the already-running Production backend predates the
explicit `APP_ENVIRONMENT=production` Compose field. All other runtime keys
must still match exactly. The frozen runtime fingerprint normalizes only this
single missing key to the exact target value; any non-production value remains
fail-closed, and rollback uses the same reviewed production value.

## Uber Eats Order Integration v1

默认关闭的 backend OAuth、raw HMAC webhook、durable inbox/recovery 与 store-scoped 前台 Accept/Deny 已加入。V29 新增 integration events/orders/store/menu mappings，普通 orders 增加 nullable external source/order/display metadata。外部订单只通过现有 OrderService 提交、厨房/库存、dispatch outbox 与通用 renderer/execution mode。未知 modifier 阻塞；取消/改单只置复核状态；不改变 completeOrder、支付或 Pad shorthand。

详细 contract、API 来源、配置、安全与恢复见 [UBER_EATS_INTEGRATION](docs/UBER_EATS_INTEGRATION.md)，逐项证据与未完成的 Uber Sandbox/硬件验证见 [Acceptance](docs/UBER_EATS_ACCEPTANCE.md)。前台 `/stores/{storeId}/frontdesk/uber-eats`；Owner/Admin mapping `/stores/{storeId}/admin/integrations/uber-eats`。Store binding 仅平台 ADMIN；其余 integration staff APIs 经过 StoreAccessService。无凭据、真实门店绑定或 Production deploy 随代码启用。

Owner 确认的最终 Production capability 目标为 St-Denis、St-Catherine 启用，Chinatown 禁用；本轮仅实施代码和 Staging，不修改 Production 配置。已提供的 Production UUID 仅作记录；Store-scoped enable control 与激活门槛见 [Uber integration contract](docs/UBER_EATS_INTEGRATION.md#production-pilot-门店配置计划)。该计划不等于真实门店已开通，也不扩大现有 Production 授权。

Client Secret 轮换应将新值直接保存到 backend 私密配置 `UBER_EATS_CLIENT_SECRET`；不通过聊天、工具输出或版本控制传递。安全保存新值并确认配置后再撤销旧值；完成撤销前不能宣称 compromised credential 已完成轮换。

Legacy ORDER_MANAGER 模式的Uber订单管理权限由真实Accept/Deny接口授权结果判定；GET响应中可脱敏的 `order_manager_client_id` 不与明文client ID比较。Store隔离与菜单校验仍在本地执行，只有远端204成功才能建立本地订单。

### 2026-10-01 Uber signing-key deployment checkpoint

The first backend-only update rolled back after a strict model comparison: inherited image Compose management labels were included in the expected model but excluded from runtime normalization. Filter those labels consistently and preserve the first private backup in a separate retry evidence directory. Old Staging backend health was restored; runtime independent-key acceptance remains pending until the retry and public probes pass.

### 2026-10-01 Uber pre-order final runtime acceptance

Backend-only Staging source `21826ea5b2dc9297dd98bc8be47f5223446d11c6` deployed successfully; frontend remains `7b70a4fac4e350444bcd37687ca88a8636ff8f2a`. Explicit private `UBER_EATS_WEBHOOK_SIGNING_KEY` is PRESENT and preferred for HMAC; public wrong-key 401 and current-key 200 passed at 17:42:56 UTC. Internal event IGNORED, zero Uber orders, target Store 1/org 1/sandbox/MOCK binding intact; Inbox healthy. DB/frontend/Production fingerprints and V30 unchanged. Public ingress 42/42 PASS. Complete mapping remains 0/41 items and 0/33 modifiers: no HIGH stable-identity correspondences, so READY_FOR_REAL_SANDBOX_ORDER_TEST=NO. See [final evidence](docs/governance/UBER_PREORDER_CHECK_20261001.md) and [complete mapping diff](docs/governance/UBER_TEST_MENU_MAPPING_DIFF_20261001.md). No order/Accept/Deny or Production mutation performed.


### 2026-10-02 Uber Kitchen Mirror / V31

Store-scoped `processing_mode=KITCHEN_MIRROR` shares one kitchen gate between
ACCEPTED-state observation and `orders.release`. Notification persists the snapshot
and schedules bounded backend state checks. Both triggers release mapped items
through the existing OrderService, kitchen/production/inventory and unique dispatch outbox. Mirror never calls Accept/Deny or produces customer
receipts. Legacy ORDER_MANAGER remains supported. Cancel/edit events retain
historical tasks/jobs and require operator review.

`financial_mode=EXTERNAL_PLATFORM` isolates kitchen orders from cashier actions
and in-store revenue aggregation. Local monetary columns are zero; actual Uber
`payment.charges` is retained in integration JSON plus minor-unit amount fields.
A shared kitchen header uses first name + last initial or display ID. Today's
Uber page exposes durable kitchen module status and snapshot-safe reprints through
the existing audited/idempotent printing API.

Mapping supports explicit COMBO_ROOT -> main + implicit `combo`, parent-scoped
MAP and explicit NO_OP (`INGREDIENT_NOT_USED`). Mirror unknown identities use the V33 fallback below; ORDER_MANAGER remains strict.
The [final mapping table](docs/governance/UBER_KITCHEN_MAPPING_FINAL_20261002.md)
contains41 human-confirmed persisted root mappings (including8 COMBO_ROOT) and the existing parent-scoped modifier rules. Current root coverage is41/41; raw-root fallback remains for future menu drift. Only approved MAP/NO_OP
rows are persisted; no name-based expansion is authorized. The
[real E2E evidence](docs/governance/UBER_KITCHEN_MIRROR_E2E_20261002.md) verifies
runtime resolution, human Uber Pad acceptance, both kitchen modules, Today,
reprint and financial isolation. Unmapped roots now follow the V33 frozen fallback.

The public webhook is POST-only; unsupported GET currently receives the existing
generic, redacted HTTP 500 handler (non-blocking debt), while invalid/valid HMAC
POST responses are 401/200. The technical implementation does not grant release
capability in Uber or authorize automatic persistence of a review table.

### Kitchen Mirror accepted-state worker (V32)

Mirror notification persists CREATED as WAITING_FOR_ACCEPTANCE. Existing backend
recovery durably polls with bounded cadence/deadline/attempts and a crash lease,
records accepted_observed_at in UTC, and shares the release kitchen gate when
current_state becomes ACCEPTED. Polling never fabricates release/official accept
time, calls remote Accept/Deny or generates customer receipts. Terminal states stop;
FINISHED/UNKNOWN/limits require review. Structural/scope errors remain blocking; missing identities follow V33 fallback.
The Today view includes the observed acceptance time. An Owner/Admin read-only
mapping-preview endpoint resolves against the deployed service/catalog/rules without
creating synthetic kitchen orders. Runtime proof is separate from real Sandbox E2E.

Uber webhook environment enum comparison accepts case variants (for example `Sandbox`); missing, unknown and foreign environments still fail closed. Rejection diagnostics log only fixed reason codes and an allowlisted environment category, never request bodies/signatures/credentials.

### TEST webhook environment compatibility (Owner authorized 2026-10-02)

The real TEST Store notification used `X-Environment: production` despite a valid TEST HMAC and a readable matching order on `test-api.uber.com`. Default strict environment isolation remains. Only `APP_ENVIRONMENT=staging`, `UBER_EATS_ENVIRONMENT=sandbox`, a matching nonempty `UBER_EATS_TEST_WEBHOOK_CLIENT_ID` and exact `UBER_EATS_TEST_WEBHOOK_STORE_ID` opt in. A recognized order event must target an enabled KITCHEN_MIRROR binding; raw HMAC is verified first. Before any durable event/order/cancel mutation, Sandbox GET Order must return the same order and store UUID. Failed lookup returns retryable 503; identity mismatch returns 400. Missing/unknown headers, other stores/apps and Production runtimes cannot use this exception. Credentials and raw traffic are never logged. The TEST-only pre-ack read uses the existing bounded API timeouts; ordinary matching-environment webhooks retain fast durable receipt.

### Kitchen Mirror field repair (V33)

After verified Uber acceptance, missing root mappings freeze a display-only `ExternalKitchenSnapshot` in `order_items.external_kitchen_snapshot_json` with raw stable IDs, titles, quantities, nested modifiers and notes. No local menu identity, BOM or HOT station is invented. The shared OrderService creates a RAW_UBER_FALLBACK holding task and the existing GRAB renderer prints the complete frozen content. Known roots retain safe mapped options and normal station routing; unknown modifiers remain raw with frozen parent IDs/names so nested instructions retain their target. Ambiguous selections are shown for review without inventing defaults. No candidate mappings are written automatically.

Successful partial dispatch uses `mapping_status=PARTIALLY_MAPPED` and `KITCHEN_SENT_WITH_MAPPING_WARNINGS`; Today exposes `mapped_items` and `raw_items`. Shared reprints use the original frozen rendered snapshots even after mappings change. V33 does not automatically replay legacy mapping-held orders; their historical parked state is preserved until deliberately recovered against current Uber state. Unsupported structural instructions, invalid source quantities, identity/environment/tenant failures and cancel/edit safety remain fail-closed. Legacy ORDER_MANAGER still requires complete mapping before Accept. Kitchen Mirror GRAB/HOT use the existing TAKEOUT footer (外卖), without customer receipt/price/tax/address/phone.

The shared device controller preserves ResponseStatusException HTTP status (not a generic 500). Unconfigured PAD_DIRECT endpoints retain a FAILED ticket with `PRINTER_CONFIGURATION_REQUIRED`, rendered snapshot and ESC/POS payload instead of entering the pending queue. The Android worker can continue only after the backend confirms failure of a definite payload/configuration error before TCP; authentication/network/lease ambiguity and possible physical output keep their existing stop/recovery guards. Existing pending/PRINTING jobs are not automatically reset or replayed.

The bounded Store 1 field-deploy preflight retains observed legacy PRINTING jobs 200/205/207; it never clears their claims or marks them printed. New active job identities stop deployment for inspection.


### Daily Store Finish and submitted-time sales (V34)

`StoreDailyCloseScheduler` checks every minute, starting one minute after startup. Each active BUSINESS Store uses `stores.timezone`, with `app.daily-close.default-timezone=America/Toronto` fallback. At or after local23:30 it reserves `(store_id,business_date)` in `store_daily_close_runs` and completes all still-open submitted/preparing/ready IN_STORE dine-in orders, including prior-date submissions, with an open table number. It excludes draft, completed, cancelled, takeout and Uber/external orders, and future-date submissions. It reuses `OrderService.completeOrder`; manual complete/cancel share the existing pessimistic order lock. No payment method, amount or submitted timestamp is fabricated. Ledger, normal task completion and required AUTO_FINISHED_END_OF_DAY audit commit together. Same-day restart catches up; a committed batch is not repeated, including new orders submitted later that night. The next date never replays completed orders; still-open late submissions are eligible at the next close. `app.daily-close.enabled=false` disables the worker for isolated tests.

Dashboard and Reports share completed/submitted/non-EXTERNAL_PLATFORM sales eligibility and assign sales to `submitted_at`, never Finish time. Dashboard reads current eligible orders; existing report summary caches require the established per-Store/per-date rebuild after this change. Today trend displays13 hourly buckets10..22; out-of-window sales remain in totals. Week/month trend is daily. Recent Orders, Active Orders KPI and duplicate order-status panel are removed only from Dashboard; existing business endpoints remain.

`SalesReporting` preserves completed POS sales by first `submitted_at`, excluding cancelled lines and all Uber/EXTERNAL_PLATFORM mirror orders. Existing `order.total_amount` is merchandise including tax (not pre-tax net revenue). `ChannelSalesService` adds a read-only shared Dashboard/Reports `channel_sales` projection: IN_STORE, UBER_EATS and TOTAL. Uber uses verified accepted, non-cancelled/non-edit-review orders by `placed_at`, converted from UTC to each Store's configured timezone (default America/Toronto). One Uber order contributes once; mirror local money never contributes to POS. Historical unclassified/raw roots remain OTHER using frozen identity, regardless of later mapping.

Revenue basis is `MERCHANDISE_INCLUDING_TAX_EXCLUDING_PLATFORM_FEES_TIPS`, not payout or profit. V35 adds `uber_eats_orders.item_financial_snapshot_json`; the normalizer captures allowlisted root/modifier IDs, quantities and actual Uber price money from the same GET response. The snapshot freezes on verified acceptance and is never overwritten by a later refresh/remap, including mapping-held orders. Root `price.total_price` already includes quantity and modifiers. A supported snapshot requires all root amounts to sum exactly to `charges.sub_total`, `sub_total + tax = total`, one currency and no unsupported financial adjustments/nonzero fees. Actual total/tax is allocated across actual Uber root amounts using cumulative minor-unit rounding; this is allocated tax, not a claim of Uber-provided per-item tax. Missing, inconsistent or unsupported evidence yields unknown revenue, never local-price estimates. Historical backfill may only add this new financial column after matching frozen identities and original charges; raw order/financial snapshots, local orders and print history remain intact.

Dashboard and Reports use the shared authenticated `AnalyticsReadScope`; query parameters can only narrow accessible Store membership, including Store comparison rows. Foreign organization scopes return403. Only global ADMIN can rebuild without an explicit Store ID.

The shared channel projection exposes total/in-store/Uber quantity, revenue, orders and AOV; incomplete revenue is null with known subtotal and missing-evidence count. Categories remain SOUP_NOODLE, DRY_NOODLE, FRIED_NOODLE, DRINK, ALCOHOL, SIDE, FRIED and OTHER. A Store without an active fried-noodle offering hides that noodle row. Dashboard shows four primary cards, channel quantities/revenues, a Total/In-store/Uber donut, and three lightweight trend series. Today remains10:00–22:00; Week/Month remain daily. Reports Sales, Items and Store comparison use the same channel projection; existing stored analytics/profit fields retain the in-store basis. No Uber profit or settlement is fabricated. Legacy Dashboard alerts explicitly identify In-store sales/item trends; inventory alerts retain their Store-wide meaning.

Add-on conflict reconciliation preserves IDs, actual prices, activation and historical snapshots. Only unlinked, explicitly inactive rows without active child or open-order references are excluded from the editable conflict catalog. Active ambiguous rows remain visible. Canonical identities confirmed by Owner are `extra_meat / 加肉 / Extra Meat` and `tea_egg / 加卤蛋 / Extra Tea Egg`. The bounded Staging data script persists8 egg MAP contexts plus4 vegetable-noodle/Combo NO_OP contexts without replaying historical orders. `cart.special_instructions` remains unfiltered customer-capable data.

Dashboard Store comparison cards permit long stable Store names to wrap within their flex cell; percentage badges remain visible without horizontal page overflow on Pad.

### Uber order and item note scope (V36)

Uber cart `special_instructions` remains an order-level note. Mapping freezes it
in internal `CreateOrderRequest.external_order_note_snapshot`, and trusted import
persists `orders.external_order_note_snapshot` before initial dispatch. Ordinary
POS create/replace rejects this external-only field. Item and raw-fallback notes
contain only their own instructions; normalized whitespace exact matches against
the cart note are omitted at item/modifier level, with no fuzzy or content filter.
Distinct instructions remain on their own item. Shared GRAB/HOT rendering emits
the frozen whole-order note once after all items and before the takeout footer.
Existing durable rendered snapshots remain authoritative for reprints; later
Uber responses or catalog changes never rewrite historical print jobs.

Today exposes `order_note_snapshot` from frozen local request JSON (null for legacy
requests, empty string for explicit no note). UI uses legacy snapshot notes only
when that field is absent/null. `raw_items` is a note-free kitchen summary;
customer item/modifier notes display under the corresponding source item once.
V36 only adds a nullable TEXT field and does not migrate historical note content.


## Production application and receive-only Uber preparation

Production Kitchen Mirror retains its independent Primary Signing Key,
Receiver and Worker are enabled for continuous4483-only Kitchen Mirror.
The Owner explicitly authorized ongoing operation without arranging an immediate
first order. Global and sole4483 UUID cutovers are2026-10-22T20:26:58Z;
canonical private configuration and the running container agree. There is no
timed expiry or automatic no-order pause. The previous19:59:30Z pilot and
20:03:57Z pause remain historical evidence, not the current runtime state.
Saint-Denis (Store1/org1) has the Owner-confirmed production binding; Sainte-Catherine
(Store3) remains unbound and Chinatown (Store2) disabled. The existing private
OAuth configuration is installed and preserved on the same accepted Staging/Production
backend 56185ed/V38 image; the frontend remains 4b3abd1.
Actual Production OAuth granted exactly `eats.store eats.store.orders.read`;
Stores list, single4483 Store and live Menu GET all returned200. The Stores
reader uses official `store_id` with legacy `id` compatibility and rejects
conflicting identities. A menu read does not prove `order_webhook` or live-order
Get Order/delivery; GTS's manual association email is reporting access evidence.

All299 Owner-approved Store1 mappings are externally verified and **persisted**:
41 ITEM MAP,238 MODIFIER MAP,20 NO_OP, including8 COMBO_ROOT. Stable IDs,
modifier groups, parent contexts, quantity/availability and the full saved TEST
menu match the live Production menu; only entity array ordering differs.
Canonical Production Add-on/Remove FKs, eligible options and combo semantics
were rechecked before backup and existing Mapping API writes. Actual database
read-back and299 OWNER audit records confirm persistence. Other Stores, Master
menu and printing configuration are unchanged.

The pre-fix preview covered41 roots and258 contexts in300 cases:275 clean,
25 REQUIRED_SOUP_BASE_MISSING warnings, errors0 and RAW fallback0. The Owner
confirmed that the exact4483 vegetable Combo root uses `soup_vegan`. The optional
`UBER_EATS_MIRROR_ITEM_DEFAULTS` strict JSON array scopes a default by environment,
local Store/Organization, Uber Store UUID, root stable ID and local SKU. Only
explicit COMBO_ROOT ID mappings in Kitchen Mirror may use it. The current active
SOUP_BASE choice supplies the existing option ID, Chinese/English, price and
quantity1 snapshot; no duplicate option or ordinary POS default is created.

An explicit matching single broth is preserved; another broth, duplicate or
invalid quantity, unavailable/ambiguous configured choice, unresolved modifier
or subsequent selection conflict produces mapping errors and blocks local
release. No source choice is overwritten or warning hidden. Other roots,
Stores, environments and ORDER_MANAGER remain unchanged. Configuration is
empty by default; no Production Store/name/ID is hardcoded in application code.
Both actual deployed environments passed300/300 previews with errors0,
warnings0 and RAW fallback0. The299 mappings and Master/printing configuration
remain unchanged. The controlled4483 first new-order and physical paper
acceptance remains pending while continuous operation is enabled. Startup health
and actual paper acceptance are separate results; only a new natural order and
Owner confirmation can establish real printing success.

The [4483 acceptance evidence](docs/governance/UBER_4483_LAUNCH_PREPARATION_20261022.md)
records real OAuth/menu hashes, database backup/import read-back, previews and
remaining gap. The [activation runbook](deployment/cloud/README_UBER_TWO_STORE_ACTIVATION.md)
requires verified technical gates and fresh4483-only cutovers. Latest Owner
authorization permits continuous operation while awaiting the next natural
order; do not pause merely because no immediate test order is available.
Uber Tablet retains Accept/Deny, and only observed ACCEPTED orders may release
through shared OrderService/GRAB/conditional HOT, without FRONTDESK_RECEIPT.
No pre-cutover order/HELD notification may be replayed.
The existing operator reuses configured OAuth credentials and records only
sanitized diagnostics; the earlier generic failure discarded its response and
its exact historical OAuth cause cannot be reconstructed. No second credential
workflow was introduced; this continuous activation reuses the accepted image. Correct/incorrect HMAC remains
200/401 with durable receive-only receipts. Three pre-cutover signed receipts
resolve to real accepted 4483 orders through Production GET Order; they do not
replace a new controlled delivery test. All 10 pre-cutover receipts remain HELD. Activation creates no synthetic
business order or print job; subsequent natural-order results require live evidence. Device13's recent native
PAD_DIRECT claim/complete evidence does not establish new physical GRAB/HOT
output. Field-order and paper acceptance remain pending in the
[launch evidence](docs/governance/UBER_4483_CONTROLLED_LAUNCH_20261022.md).

### Historical V37 application release (2026-10-05)

Restaurant_System Production application release = COMPLETE. Canonical endpoint
is https://pos.lanzhounoodlesmtl.com (HTTPS API and WSS); dedicated TLS and308
redirect are active, separate from Staging. Backend source758dc5b and retained
frontend8c3a9e3 ran with V37 after all9 sequential migrations. At that release,
Production Uber was NOT ACTIVATED: all3 Store capabilities false and zero bindings. This
Owner release supersedes earlier Staging-only Production target descriptions;
future activation still requires a separate Owner decision.

Daily Finish includes prior-day still-open dine-in tables at23:30 America/Toronto.
Existing payment, Store/printing/device configuration and historical snapshots
were retained. Production test8359 used Chinatown MOCK, completed submit/kitchen/
queue checks and was normally cancelled. Authenticated API smoke passed, but a
password login on the new domain and physical Production Pad URL switch remain
unobserved; do not equate an operational smoke token with password authentication.
KDS remains disabled per existing Store configuration.

Use the [V37 operations runbook](deployment/cloud/README_PRODUCTION_V37_RELEASE.md)
for actual private canonical Compose and bounded recovery. Do not overwrite the
shared Production/Staging edge with the old generic HTTPS template. Exact backup,
images, migration and acceptance limits are in
[release evidence](docs/governance/PRODUCTION_V37_RELEASE_20261005.md).


## Restaurant Template M0/M1 (isolated Test candidate, 2026-10-31)

Additive V40 introduces per-item group metadata/library and existing Outbox frozen routing context. Explicit item.template_option_groups_enabled distinguishes new configuration from the unchanged legacy path. Existing menu_item_options remain the runtime price leaves; copied groups have item-owned Option identities and prices. Group changes do not rewrite historical order/print snapshots. COMBO binds the existing Combo policy/components and virtual IDs, not an alternate Combo implementation.

Authenticated Owner/Manager template management uses /api/v1/stores/{storeId}/template. Configuration parsing and KitchenRoutingPlanner are shared by pure preview and the existing Order transaction's frozen per-group Outbox intents. A narrow processor event-type branch delegates new TEMPLATE_KITCHEN events to an independent MOCK-only handler using the existing PrintJobService and source-key uniqueness. Existing Renderer/PrintDispatcher internals/PAD_DIRECT/state/dedupe implementations are unchanged. Frontdesk complete and Update incremental receipts retain the original path.

Expected intent diagnostics include pre-Job errors, so a legal order can succeed while one missing/disabled target warns and other groups continue. Diagnostics are persistent, scoped and refreshable; queued is not server-confirmed and uncertain MOCK failures never automatically resend. All new dispatches retain PRINTING module/environment gates.

The template-test profile disables default/demo/member/production seeders, real printer endpoints, REAL/PAD_DIRECT modes, daily-close and Uber processing. Its guarded bootstrap uses only a new database named restaurant_template_test and explicit private Test secrets; internal deployment networking and denied public WebSocket routes bound the known F31 risk without claiming SaaS security approval. No Production/Staging or old-store migration is authorized. Actual candidate/review/Test deployment status is recorded in docs/template-modernization/phase-6/IMPLEMENTATION_TRACKER.md.

Phase 6 Test safety/compatibility refinement: template-test has exact-origin CORS, an authenticated nonsecret runtime policy endpoint, and a pre-Flyway isolated-datasource/print-policy guard. Managed input validates item/category/SKU and exact virtual Combo identity; linked side Remove preserves its canonical side parent. Existing legacy COLD Combo sides and modifier-only eggs are supported; unsupported general linked/NO_TASK side behavior is rejected at the template adapter boundary, leaving the mature task writer intact. Custom zero-price group instructions are complete in new kitchen tickets; the protected frontdesk renderer still omits individual custom-group labels (explicit acceptance limitation).

The isolated Test Compose tmpfs entries are quoted as complete mount specifications and validated after Compose parsing. Test release tooling rejects nonabsolute/split tmpfs paths and requires the bounded /tmp size/mode contract; a deployment-only repair reuses the verified unchanged application JAR with explicit source equivalence and updated release identity.

Test topology: Backend/DB attach only to the dedicated internal bridge, with no host ports/external egress. Frontend additionally uses a second dedicated Test ingress bridge so Docker can publish127.0.0.1:28080; it has no secret environment and only a fixed backend upstream. A host relay restricted to the existing edge IP connects that loopback listener. Neither Test network joins Production/Staging networks.
Normal library→item UI copies are independent. The unexposed raw source_option_id import path can preserve a canonical Remove link, whose master rename/reorder still propagates; do not treat advanced canonical import as a verified independent-copy feature.

Shared-edge Test candidate validation uses a private temporary regular configuration file inside the existing edge, with0700 directory/0600 file and exact trap cleanup; piping nginx config via /dev/stdin is incompatible with the observed edge build. Operational helper-only commits are recorded separately from the sealed application SHA and must not overwrite its manifest or trigger an unnecessary application rebuild/restart. Existing config CAS/backup/prefix preservation and minimal Test-only reload remain required.

The platform overview response now reuses existing StoreAccessService scopes for organization/store/template metadata after its unchanged requested-Store capability/module guards. NonADMIN template configuration needs explicit accessible Org and source Store if present; unowned/global config is not implicitly shared. Existing ADMIN global access and authorized Owner same-Org store lists remain. This repairs P6-SEC-OVERVIEW-001 observed in Test; it does not assert a complete SaaS/security audit or a Production patch.

The former M0/M1 Template Test (app source dbe207a1cc62256c7173108ccc375499f1e16caf, V40) is retired under explicit Owner authorization, including its dedicated test database. Its historical evidence remains in [release evidence](docs/template-modernization/phase-6/RELEASE_EVIDENCE.md); it is not the current runtime. The same public Test URL now serves the independent Allô delivery described below. These results do not patch Production/Staging or close F31/STOMP, device credentials or full SaaS isolation.

## Single-restaurant Test delivery presentation contract

The isolated `allo-test` profile has its own pre-Flyway exact database/user allowlist and cannot be combined with `template-test`. Its explicit bootstrap accepts a private normalized menu only for `ALLO_NOUILLES_TEST` / `restaurant_allo_nouilles_test`, uses fresh Test credentials and disables ordinary seeders, endpoints and external workers. Additive V41 stores optional French names/snapshots, display metadata, group cardinality and import provenance. Applied migrations are unchanged. `AlloMenuImporter` compares source and applied fingerprints under the Store menu lock: repeat sources do not duplicate items, unchanged sources preserve Owner edits, simultaneous source/Owner changes abort the transaction. Category changes advance the catalog revision. Customer assets and source files are ignored private inputs, not repository examples.

The same React application uses bundled zh-CN/en/fr-CA resources and independent business-name fields; missing business translations visibly fall back to existing names. Language switching preserves the mounted draft and selection state. `VITE_DEPLOYMENT_NAMESPACE=allo-nouilles-test` isolates auth keys and IndexedDB from the previous Template Test; empty namespace retains legacy names. It is stable across releases, not a commit SHA. Existing databases/outboxes are not cleared. The Store-owned presentation selects the brand, GENERIC reporting and STATION management UI, without changing financial calculations.

`receipt-presentation` configures a default print language and optional kitchen/frontdesk overrides independently of App language. The approved opt-in is currently closed to `ALLO_NOUILLES_TEST` in MOCK mode. The existing Order→Outbox→PrintJob pipeline freezes actual snapshot names, item IDs, locale and initial totals in the existing outbox context. GRAB includes explicitly configured real Station tasks; an unassigned active Station fails the kitchen Job instead of silently omitting work. Frontdesk includes actual selected free instructions while keeping the existing per-copy money/tax functions. No HOT renderer, source key, claim/lease/token or state transition algorithm is replaced. A manual original copy preserves the saved text, context and UTF-8 MOCK proof bytes; missing/corrupt artifacts fail instead of rerendering against new settings. These proof bytes are rejected by the PAD queue and are not a device/codepage/physical-output certification. Legacy context-free paths retain their existing behavior.

Refill products carry server-owned `refill_category_code`. Submission and add-only Update require dine-in and an uncancelled, positive-quantity, paid main with the matching category snapshot. Free refill lines cannot qualify themselves. There is no lifetime refill counter; staff still verifies one main per customer. C6 uses existing CUSTOM leaves with distinct min=2/max=2, each quantity1, not a fabricated Combo child or an extra price source. Missing cardinality fields preserve old clients; explicit JSON null clears the optional bound. The Allô Test at https://test.lanzhounoodlesmtl.com runs exact app source f08a93060f5edb67d0542ab8580e48da3d8d0d93 with V1–V41 verified on its new independent database. The optional-Docker-Health operations fix is separately pinned to 9803ada1184c7d9a310a507cdd2c0f242b82da6d and reuses unchanged application artifacts. Shared Production Nginx configuration is unchanged. See [delivery evidence](docs/delivery/allo-nouilles/DELIVERY_TRACKER.md) for actual image/container IDs, public acceptance, private evidence index and untested physical/browser boundaries. Owner acceptance is pending.

Allô and Template Test use only their explicit Test CORS configuration; RestCorsConfig is excluded from both profiles to prevent duplicate `/api/**` registrations from overriding the Test Origin allowlist. Browser-Origin login is covered separately from Origin-free API checks.

Menu cache integrity uses the same conditional French-name markers and ordered option-group translation/min/max metadata as MenuCatalogHashService. Legacy snapshots without that metadata retain their canonical hash; integrity failures do not clear drafts or bypass validation.

A successful submitted-order Update awaits persistence of its confirmed server snapshot and locked server items before navigation. Hook-local saves are serialized so a prior autosave cannot restore temp additions after acknowledgment. A stale update draft whose server revision/items have advanced retains its local content and fails closed for review; it is not deduplicated by labels/prices or silently discarded. The historical server modification flag does not represent unsent local additions.

Configured template option groups reuse the legacy customization ChoiceButton, CheckboxRow and AddOnQuantityRow with responsive choice grids, bilingual business labels and modifier cards. Ordinary controls precede modifier cards; configured COMBO placement is preserved. English/Chinese labels are shown together, with French/Chinese when App locale is French. Selection, defaults, cardinality, prices and submit payloads remain data-driven; no legacy noodle identifiers or modifier rules are copied into template data.

## Allô controlled delivery contract

This release branch starts from the actual Allô deployed source plus its recorded
WSS compatibility patch, excluding unrelated dirty main work. Target is only
43.166.242.250 / pos.allonouilles.com. The original Lanzhou production remains
out of scope. Menu/category/Add-on/PAD_DIRECT and bulk-price work, synthetic QA,
review and release gates are tracked in
`docs/commercialization/merchants/allo-nouille/EXECUTION_CHECKLIST.md`.
No production test orders, bulk price changes, physical printing or queue replay
are authorized as testing. Hardware status is explicitly separate from API proof.


### Allô 2026-11-12 implementation contract

The release now includes explicit opt-in Allô PAD_DIRECT policy with no backend
REAL transport, immutable execution provenance for new receipt/template intents,
closed historical MOCK conversion, current-mode claim/start/payload gates and
owned in-flight reporting. Existing native device authentication, attestation,
leases, source-key idempotency and PRINTING no-reclaim remain intact.

The32 approved AN_ item codes derive only from stable SKU/order snapshots, with
no record rename/price rewrite. GRAB-only frozen category exclusions use existing
receipt settings and printer assignments; drinks remain direct-serve, Desserts
are independently configurable and default included, all sold items remain on
FRONTDESK_RECEIPT. Canonical Add-ons now govern linked template choices through
catalog and server validation, with checked repeatable reconciliation. Generic
client group spoofing stays blocked; independent template choices require
verified same-Store persisted option/item/group bindings.

`OwnerMenuOptionServiceImpl.getOptions` wraps JPA reads and the canonical JDBC
projection in one read-only transaction. With OSIV enabled, both use the same
transaction-bound connection instead of each request retaining one connection
while waiting for another. Pool limits, authorization, response fields and all
write/revision semantics are unchanged.

V42 adds an opt-in category-bulk-price capability, previews and idempotency
ledger. Bulk applies base prices under the existing Store lock with server
preview/revision/fingerprint validation and strict transactional audit; free
refills, fixed offers, option prices, old orders and PrintJobs remain unchanged.
The new high-impact batch endpoints use the existing Manager/Owner/Admin price
management role policy; the shared FRONTDESK registry is unchanged. Legacy Size
and Combo engines remain available according to actual Store capabilities.

Synthetic QA is a new loopback-only PG26512/backend18512/frontend28182, explicit
allo-test,allo-qa profiles, independent credentials and no production recovery
data. Existing local PG25442/frontend28180 were discovered and left intact.
Production recovery backup was separately restored/hash-verified (85 tables)
and that recovery cluster was removed before synthetic QA. Production is not
used for writes, test orders, repricing, reprints or physical print proof.

### Allô receipt amount contract — human-browser regression repair

Actual synthetic browser submit/update exposed independent batch rounding:
initial25.48+3.82=29.30 plus update5.98+0.90=6.88 totals36.18 while the authoritative
whole order31.46+4.71=36.17. The order amount is correct; new Allô update receipts
now freeze `update_subtotal` and `update_total` in the existing locked outbox
enqueue. They allocate the difference between the rounded current whole total
and the rounded previous active subtotal's total: this case prints5.98+0.89=6.87.
The tax label explicitly describes order rounding. No order amount, tax rate,
per-item cent allocation, source key, state transition or other Store renderer
contract changes.

This bounded path requires the current zero-discount, fixed-rate add-only
contract and consistent active line/whole amounts; it does not claim historical
discount or old tax-rate support. Partial/invalid new monetary fields or a
rendered batch subtotal mismatch fail closed. Both fields absent keep the exact
legacy update semantics, including already saved historical Allô Jobs. Physical
printing is never inferred from a renderer or protocol result. The latest test,
review and activation status belongs in the merchant release reports.

Current execution state is recorded only in
[`CURRENT_STATE.yml`](docs/governance/CURRENT_STATE.yml). Exact artifact, backup,
browser and deployment proof is in the
[Allô merchant release reports](docs/commercialization/merchants/allo-nouille/ALLO_PRODUCTION_DEPLOYMENT_REPORT.md).
Old-binary rollback requires pausing writes and draining new monetary outbox
intents with the new binary first; old renderers cannot reinterpret those fields.

### Allô item and whole-order notes

The Allô Current Order panel has one optional whole-order note below the items
and above totals. Item cards show saved notes read-only; B and C customization
modals use the same item-note control and existing `order_items.notes`. A/D/E
modals and other Store panels retain their existing rules. Notes do not affect
prices, quantities, modifiers or taxes.

Additive V43 introduces nullable `orders.order_notes` and note-aware batch
metadata. Missing/null fields from older clients preserve the current note;
explicit blank input clears it. Existing draft and outbox namespaces, schema
versions, identities and frozen queued payloads are retained. Nonblank initial
notes participate in submission hashing; absent/blank notes keep old hashes.
Rejected-draft reopening preserves notes. Submitted notes are changed only by
the existing Update action with an expected order revision and persisted stable
update identity. Concurrent unsent changes stay local and require review rather
than silently overwriting another terminal. A note-only update adds no items,
tasks or money and produces only a kitchen note-update ticket.
The existing local draft also freezes the complete submitted update payload.
After a lost response, refresh/reopen first confirms the same key, expected
revision and payload; editing waits for confirmation. Existing Update remains
the retry action. No second queue or database lifecycle is introduced. A
note-only update never recalculates historical amount, discount or tax snapshots.

The actual Allô GRAB renderer omits the restaurant-name row and naturally sorts
each batch by stable snapshot SKU, A–E then numeric suffix. Invalid/missing codes
fall back stably after recognized codes without losing lines; order storage and
FRONTDESK ordering are unchanged. Newly frozen GRAB contexts capture whole-order
notes once after the item lines, labelled current/updated/cleared on updates.
Item notes remain attached to their own line. Old context/artifact interpretation
and saved original-copy bytes are preserved. ESC/POS consumes this same renderer
text; MOCK proof does not certify physical paper or codepage behavior.

Rollback retains additive V43 and new orders. After the new UI is exposed,
forward fix is the default: an old frontend also ignores unsent local notes and
frozen updates, even with a new backend. Any frontend/backend downgrade requires
proof that every affected client has no such pending draft or intent; server
outbox checks alone are insufficient. Note-aware work must first be confirmed/
drained with the new clients/backend. Never restore over current orders or
silently drop these fields.

## Allô financial and printing extension (V44)

The independent Allô opt-in has a single BigDecimal order-money calculation,
cumulative item void quantities, one pre-tax discount rule and mandatory
transactional adjustment snapshots. Original item/option prices remain immutable;
financial changes never cancel/requeue leases or automatically send cancellation
or reprint tickets. Before/after snapshots retain discount type/value/name and
observed job/outbox identities plus the explicit preserve-printing policy.

Allô Dashboard and Sales Overview read the same live completed-order projection;
reports freeze that data and enqueue one non-order FRONTDESK_RECEIPT-routed job.
Original submitted Store-local dates determine revenue attribution, including
historical Takeout repair. Direct Takeout completes in submission, without using
Finish's task cancellation. Existing old Pad order/print protocols remain usable;
new interface assets require Allô APK1.1.0/code5. Old financial displays receive
net-allocated view copies; new adjusted-order additions require the v2 client.
No IndexedDB migration or native Worker/Bridge source change is introduced.
Allô's logical XS uses the supported SMALL ESC/POS size for new physical tickets.
Original-copy reprints compare that effective size only for frozen SMALL artifacts;
historical XS artifacts retain their exact original size, text and bytes. Encoding,
paper width and code-page compatibility checks still apply to both generations.
See [current API contract](doc/API.md#allô-financial-adjustments-and-sales-overview-v44)
and [bounded delivery evidence](docs/commercialization/merchants/allo-nouille/SALES_PRINTING_20261115.md).

V45 keeps add-on void counts alongside immutable order-option prices and quantities.
Current order amounts and current-order reprints use the remaining portions; order
history retains the original item and option rows with deleted quantities.
The reporting history lists the last 30 Store-local business dates. Coupons reuse
the single pre-tax discount rule and retain the applied rule after preset retirement.
New Allô HOT_KITCHEN order and update intents reuse the frozen GRAB presentation
and renderer, with separate HOT_KITCHEN assignment, job identity and Pad lease.
Existing frozen tickets and earlier HOT_KITCHEN dispatch intents retain their
original interpretation. The report print layout excludes internal identifiers and
formats adjustment times to seconds. Sales report identities remain in protected
snapshots for idempotent printing.

## Allô promotions and fixed-price combos (V46–V48)

The independent Allô runtime supports a per-item half-price adjustment alongside
one order-level discount, BOGO with paid and preparation quantities, and
store-managed fixed-price combo definitions. Combo selections use the current
menu and existing item option validation, including C6. Every selected portion
persists as an order item with its own choices and a frozen combo group, name,
price and revision. Fixed-price cents are allocated evenly across those rows,
with any remainder assigned in selection order. The kitchen processes each
actual portion through the existing tasks and printing flow. Reporting sums
the allocated amounts and actual item quantities.

Additive migrations retain historic order and print snapshots. D2 is retired
from the sellable catalog and five separate drink items retain its pricing and
routing configuration. The Combo API has its own definition revisions and
leaves standard menu cache hashing intact. The same article and preparation
data feed GRAB and any enabled mirrored HOT KITCHEN assignment. Current receipts
show package headers, BOGO and any item discount. Original frozen tickets keep
their existing reprint path. See [API contract](doc/API.md#allô-promotions-and-fixed-price-combos-v46v48).

## Allô frontdesk checkout

Allô staff open Finish on the table or choose an outstanding pickup on the frontdesk board. They register cash or card for the tax-inclusive balance. Existing Order coupons are available at checkout. A full discount settles immediately. A completed takeout stays available for collection across dates. POS records the actual collection date in the Store's timezone, and card-terminal tips stay with the terminal. Checkout does not send a second kitchen order.

The Order detail exposes recorded tender, operator, same-day correction and actual refunds or additional collections. Payment events drive the Sales Overview and its frozen printed snapshot. [Checkout API contract](doc/API.md#allô-frontdesk-checkout-v49).

### Allô Past Order and reconciliation

When a guest already paid the discounted price, a versioned same-day Past Order discount edit also corrects the recorded CARD or CASH amount. The original settlement and payment day remain intact. The checkout ledger records a signed CORRECT delta with a reserved server key and reports the history action as AMEND. A price correction never calls a card terminal, records a refund, reopens an order or triggers kitchen printing. Finish remains unchanged. Prior discrepancies, actual refunds and legacy payment history remain available for separate review. The bundled workflow requires Allô APK 1.5.0.

Sales Overview and newly generated report snapshots separate sales, discount types, registered takings, real refunds, transfers between business dates and unresolved orders. Previously generated reports and original tickets remain frozen. Staff can explicitly print an updated customer receipt from order detail. Allô analytics reads overlay changed or missing sales days within one database snapshot and refresh while visible. [Adjustment and reconciliation contract](doc/API.md#allô-past-order-and-reconciliation-v50-apk-150).

### Allô cash rounding

V50 adds nullable cash rounding on the checkout and a signed adjustment on each payment event. The bill, discount, tax and sales analytics retain exact cents. A cash payment rounds the final tax-inclusive total once to the nearest five cents. The checkout buttons display both amounts before staff register the tender. A subsequent Past Order correction uses the original method and reapplies rounding. A refund or top-up records only actual cash movement. Payment summaries and manual final customer receipts disclose rounding separately. Existing cash history stays at its recorded value. Allô Pad 1.5.0 (10) displays the rounded balance. See the [cash API contract](doc/API.md#allô-cash-totals-v50).
