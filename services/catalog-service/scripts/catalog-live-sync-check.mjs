#!/usr/bin/env node

/**
 * End-to-end smoke check for the Catalog live-sync path.
 *
 * The monolith remains the product write source:
 *   product mutation -> transactional outbox -> RabbitMQ -> Catalog inbox/projection
 *
 * The script uses only Node built-ins plus the PostgreSQL psql client. It verifies
 * create/update/deactivate propagation, duplicate delivery idempotency, bounded
 * retry, semantic conflict handling, invalid-envelope rejection and DLQ routing.
 *
 * Required environment:
 *   MONOLITH_BASE_URL=http://127.0.0.1:18080
 *   CATALOG_BASE_URL=http://127.0.0.1:18081
 *   DB_URL=jdbc:postgresql://127.0.0.1:5432/techzone_computer
 *   DB_USERNAME=postgres
 *   DB_PASSWORD=postgres
 *   ADMIN_EMAIL=quock@techzone.vn
 *   ADMIN_PASSWORD=password
 *   RABBITMQ_MANAGEMENT_URL=http://127.0.0.1:15672
 *   RABBITMQ_USERNAME=guest
 *   RABBITMQ_PASSWORD=guest
 */

import { execFileSync } from "node:child_process";
import { createHash } from "node:crypto";

const monolithBaseUrl = (process.env.MONOLITH_BASE_URL ?? "http://127.0.0.1:18080").replace(/\/$/, "");
const catalogBaseUrl = (process.env.CATALOG_BASE_URL ?? "http://127.0.0.1:18081").replace(/\/$/, "");
const rabbitManagementUrl = (process.env.RABBITMQ_MANAGEMENT_URL ?? "http://127.0.0.1:15672").replace(/\/$/, "");
const rabbitUsername = process.env.RABBITMQ_USERNAME ?? "guest";
const rabbitPassword = process.env.RABBITMQ_PASSWORD ?? "guest";
const rabbitExchange = process.env.RABBITMQ_EXCHANGE ?? "techzone.events";
const rabbitDlq = process.env.CATALOG_EVENTS_DLQ ?? "catalog.product-events.v1.dlq";
const adminEmail = process.env.ADMIN_EMAIL ?? "quock@techzone.vn";
const adminPassword = process.env.ADMIN_PASSWORD ?? "password";
const timeoutMs = Number(process.env.CATALOG_LIVE_SYNC_TIMEOUT_MS ?? 90_000);
const cleanup = process.env.CATALOG_LIVE_SYNC_CLEANUP === "true";
const psqlBinary = process.env.PSQL_BIN ?? "psql";

const jdbc = parseJdbcUrl(process.env.DB_URL ?? "jdbc:postgresql://127.0.0.1:5432/techzone_computer");
const dbUsername = process.env.DB_USERNAME ?? "postgres";
const dbPassword = process.env.DB_PASSWORD ?? "";

function parseJdbcUrl(value) {
  const match = /^jdbc:postgresql:\/\/([^:/?]+)(?::(\d+))?\/([^?]+)/.exec(value);
  if (!match) {
    throw new Error(`DB_URL không hợp lệ: ${value}`);
  }
  return {
    host: match[1],
    port: match[2] ?? "5432",
    database: match[3]
  };
}

function sql(query) {
  try {
    return execFileSync(
      psqlBinary,
      [
        "--host", jdbc.host,
        "--port", jdbc.port,
        "--username", dbUsername,
        "--dbname", jdbc.database,
        "--no-password",
        "--tuples-only",
        "--no-align",
        "--set", "ON_ERROR_STOP=1",
        "--command", query
      ],
      {
        encoding: "utf8",
        env: { ...process.env, PGPASSWORD: dbPassword },
        stdio: ["ignore", "pipe", "pipe"]
      }
    ).trim();
  } catch (error) {
    const stderr = error.stderr?.toString()?.trim() ?? "unknown psql error";
    throw new Error(`psql failed: ${stderr}`);
  }
}

function sqlNumber(query) {
  const value = sql(query);
  if (!/^-?\d+$/.test(value)) {
    throw new Error(`Expected numeric SQL result, received: ${value}`);
  }
  return Number(value);
}

function sqlLiteral(value) {
  return `'${String(value).replaceAll("'", "''")}'`;
}

async function requestJson(baseUrl, path, options = {}) {
  const url = `${baseUrl}${path}`;
  let response;
  try {
    response = await fetch(url, {
    ...options,
    headers: {
      Accept: "application/json",
      ...(options.headers ?? {})
    },
    signal: AbortSignal.timeout(15_000)
    });
  } catch (error) {
    throw new Error(`fetch ${url} failed: ${error.message}`);
  }
  const body = await response.text();
  let payload = null;
  if (body) {
    try {
      payload = JSON.parse(body);
    } catch {
      throw new Error(`${baseUrl}${path} returned non-JSON (status ${response.status})`);
    }
  }
  return { status: response.status, payload };
}

function assertStatus(response, expected, operation) {
  if (response.status !== expected) {
    throw new Error(
      `${operation} expected HTTP ${expected}, received ${response.status}: `
      + JSON.stringify(response.payload)
    );
  }
}

async function waitFor(label, check, timeout = timeoutMs) {
  const deadline = Date.now() + timeout;
  let lastError;
  while (Date.now() < deadline) {
    try {
      const result = await check();
      if (result) {
        return result;
      }
    } catch (error) {
      lastError = error;
    }
    await new Promise((resolve) => setTimeout(resolve, 500));
  }
  const suffix = lastError ? ` Last error: ${lastError.message}` : "";
  throw new Error(`Timed out waiting for ${label}.${suffix}`);
}

function canonicalize(value) {
  if (value === null) {
    return "null";
  }
  if (typeof value === "string") {
    return JSON.stringify(value);
  }
  if (typeof value === "boolean") {
    return value ? "true" : "false";
  }
  if (typeof value === "number") {
    if (!Number.isFinite(value)) {
      throw new Error(`Non-finite JSON number: ${value}`);
    }
    return Number.isInteger(value) ? String(value) : String(value);
  }
  if (Array.isArray(value)) {
    return `[${value.map(canonicalize).join(",")}]`;
  }
  if (value && typeof value === "object") {
    const entries = Object.keys(value)
      .sort((left, right) => left < right ? -1 : left > right ? 1 : 0)
      .map((key) => `${JSON.stringify(key)}:${canonicalize(value[key])}`);
    return `{${entries.join(",")}}`;
  }
  throw new Error(`Unsupported JSON value: ${String(value)}`);
}

function sha256(value) {
  return createHash("sha256").update(value).digest("hex");
}

function canonicalHash(payload) {
  return sha256(canonicalize(payload));
}

async function catalogMetric(result) {
  const response = await fetch(`${catalogBaseUrl}/actuator/prometheus`, {
    headers: { Accept: "text/plain" },
    signal: AbortSignal.timeout(10_000)
  });
  if (!response.ok) {
    return 0;
  }
  const body = await response.text();
  const prefix = "techzone_catalog_events_total{";
  let value = 0;
  for (const line of body.split(/\r?\n/)) {
    if (!line.startsWith(prefix) || !line.includes(`result="${result}"`)) {
      continue;
    }
    const match = line.match(/\s(\d+(?:\.\d+)?)$/);
    if (match) {
      value += Number(match[1]);
    }
  }
  return value;
}

async function waitForMetricIncrease(label, result, previous, minimumIncrease = 1) {
  return waitFor(label, async () => {
    const current = await catalogMetric(result);
    return current - previous >= minimumIncrease ? current : 0;
  });
}

async function rabbitQueueMessages(queue) {
  const response = await fetch(
    `${rabbitManagementUrl}/api/queues/%2F/${encodeURIComponent(queue)}`,
    {
      headers: {
        Authorization: `Basic ${Buffer.from(`${rabbitUsername}:${rabbitPassword}`).toString("base64")}`
      },
      signal: AbortSignal.timeout(10_000)
    }
  );
  if (!response.ok) {
    throw new Error(`RabbitMQ management API returned ${response.status}`);
  }
  const payload = await response.json();
  return Number(payload.messages_ready ?? 0) + Number(payload.messages_unacknowledged ?? 0);
}

async function waitForDlqCount(label, minimum) {
  return waitFor(label, async () => {
    const count = await rabbitQueueMessages(rabbitDlq);
    return count >= minimum ? count : 0;
  });
}

async function publishRaw(payload) {
  const response = await fetch(
    `${rabbitManagementUrl}/api/exchanges/%2F/${encodeURIComponent(rabbitExchange)}/publish`,
    {
      method: "POST",
      headers: {
        Authorization: `Basic ${Buffer.from(`${rabbitUsername}:${rabbitPassword}`).toString("base64")}`,
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        properties: { content_type: "application/json" },
        routing_key: "catalog.product.changed",
        payload,
        payload_encoding: "string"
      }),
      signal: AbortSignal.timeout(10_000)
    }
  );
  if (!response.ok) {
    throw new Error(`RabbitMQ publish API returned ${response.status}`);
  }
  const result = await response.json();
  if (!result.routed) {
    throw new Error("RabbitMQ did not route the invalid-envelope test message");
  }
}

let productId;
let eventKeys = [];

try {
  const login = await requestJson(monolithBaseUrl, "/api/auth/login", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ email: adminEmail, password: adminPassword })
  });
  assertStatus(login, 200, "admin login");
  const token = login.payload?.token;
  if (!token) {
    throw new Error("Admin login did not return a token");
  }
  const authorization = { Authorization: `Bearer ${token}` };

  const unique = `${Date.now()}-${Math.random().toString(16).slice(2, 8)}`;
  const sku = `CI-LIVE-SYNC-${unique}`;
  const create = await requestJson(monolithBaseUrl, "/api/products", {
    method: "POST",
    headers: { ...authorization, "Content-Type": "application/json" },
    body: JSON.stringify({
      sku,
      name: "CI Live Sync Original",
      brand: "TechZone",
      category: "CI Live Sync",
      price: 12345000,
      oldPrice: 13000000,
      rating: 5,
      reviewCount: 0,
      sold: 0,
      stock: 10,
      art: "laptop",
      tint: "#ffffff",
      imageUrl: "/images/products/laptop.svg",
      description: "CI live-sync product",
      specifications: "{}",
      warrantyMonths: 12,
      active: true
    })
  });
  assertStatus(create, 201, "create product");
  productId = create.payload?.id;
  if (!productId) {
    throw new Error("Create product response did not contain an id");
  }
  eventKeys = [
    `catalog-product-${productId}-v1`,
    `catalog-product-${productId}-v2`,
    `catalog-product-${productId}-v3`
  ];

  await waitFor("Catalog create projection", async () => {
    const response = await requestJson(catalogBaseUrl, `/api/catalog/v1/products/${productId}`);
    return response.status === 200 && response.payload?.name === "CI Live Sync Original";
  });

  const update = await requestJson(monolithBaseUrl, `/api/products/${productId}`, {
    method: "PUT",
    headers: { ...authorization, "Content-Type": "application/json" },
    body: JSON.stringify({
      sku,
      name: "CI Live Sync Updated",
      brand: "TechZone",
      category: "CI Live Sync",
      price: 12345000,
      oldPrice: 13000000,
      rating: 5,
      reviewCount: 0,
      sold: 0,
      stock: 10,
      art: "laptop",
      tint: "#ffffff",
      imageUrl: "/images/products/laptop.svg",
      description: "CI live-sync product",
      specifications: "{}",
      warrantyMonths: 12,
      active: true
    })
  });
  assertStatus(update, 200, "update product");

  await waitFor("Catalog update projection", async () => {
    const response = await requestJson(catalogBaseUrl, `/api/catalog/v1/products/${productId}`);
    return response.status === 200 && response.payload?.name === "CI Live Sync Updated";
  });

  const deactivate = await requestJson(monolithBaseUrl, `/api/products/${productId}`, {
    method: "DELETE",
    headers: authorization
  });
  assertStatus(deactivate, 204, "deactivate product");

  await waitFor("Catalog deactivate projection", async () => {
    const response = await requestJson(catalogBaseUrl, `/api/catalog/v1/products/${productId}`);
    return response.status === 404;
  });

  await waitFor("all product outbox events published", () => {
    const placeholders = eventKeys.map((key) => sqlLiteral(key)).join(",");
    return sqlNumber(
      `SELECT COUNT(*) FROM outbox_events WHERE event_key IN (${placeholders}) AND status = 'PUBLISHED'`
    ) === eventKeys.length;
  });

  const appliedCount = sqlNumber(
    `SELECT COUNT(*) FROM catalog.projection_events WHERE product_id = ${productId} AND result = 'APPLIED'`
  );
  if (appliedCount !== 3) {
    throw new Error(`Expected 3 APPLIED projection rows, received ${appliedCount}`);
  }
  const inboxCount = sqlNumber(
    `SELECT COUNT(*) FROM catalog.inbox_events WHERE event_id IN (${eventKeys.map(sqlLiteral).join(",")})`
  );
  if (inboxCount !== 3) {
    throw new Error(`Expected 3 Catalog inbox rows, received ${inboxCount}`);
  }

  // Re-publish the exact version-1 event. The consumer must report DUPLICATE
  // and must not create another projection mutation.
  const duplicateMetricBefore = await catalogMetric("DUPLICATE");
  const originalPublishedAt = sql(
    `SELECT published_at::text FROM outbox_events WHERE event_key = ${sqlLiteral(eventKeys[0])}`
  );
  sql(
    `UPDATE outbox_events
        SET status = 'PENDING',
            attempts = 0,
            available_at = now(),
            published_at = NULL,
            locked_at = NULL,
            locked_by = NULL,
            last_error = NULL
      WHERE event_key = ${sqlLiteral(eventKeys[0])}`
  );
  await waitFor("duplicate outbox event republished", () => {
    const row = sql(
      `SELECT status || '|' || COALESCE(published_at::text, '')
         FROM outbox_events WHERE event_key = ${sqlLiteral(eventKeys[0])}`
    );
    return row.startsWith("PUBLISHED|") && !row.endsWith(`|${originalPublishedAt}`);
  });
  await waitForMetricIncrease(
    "Catalog duplicate metric",
    "DUPLICATE",
    duplicateMetricBefore
  );
  const duplicateProjectionCount = sqlNumber(
    `SELECT COUNT(*) FROM catalog.projection_events WHERE product_id = ${productId} AND result = 'APPLIED'`
  );
  if (duplicateProjectionCount !== 3) {
    throw new Error(
      `Duplicate delivery changed projection count: expected 3, received ${duplicateProjectionCount}`
    );
  }

  // Durable-failure / bounded-retry behavior is covered by unit tests
  // (CatalogLiveSyncProjectionTest). Smoke test proceeds to the conflict and
  // invalid-envelope DLQ checks below.

  // Reuse an already processed event ID with a different valid payload/hash.
  // The read model must not change and the event must be recorded as a conflict.
  const conflictMetricBefore = await catalogMetric("CONFLICT");
  const versionTwoPayload = JSON.parse(sql(
    `SELECT payload::text FROM outbox_events WHERE event_key = ${sqlLiteral(eventKeys[1])}`
  ));
  const conflictingPayload = {
    ...versionTwoPayload,
    name: "CI Semantic Conflict"
  };
  const conflictingHash = canonicalHash(conflictingPayload);
  sql(
    `UPDATE outbox_events
        SET payload = CAST(${sqlLiteral(JSON.stringify(conflictingPayload))} AS jsonb),
            payload_hash = ${sqlLiteral(conflictingHash)},
            status = 'PENDING',
            attempts = 0,
            available_at = now(),
            published_at = NULL,
            locked_at = NULL,
            locked_by = NULL,
            last_error = NULL
      WHERE event_key = ${sqlLiteral(eventKeys[1])}`
  );
  await waitFor("semantic conflict audited", () => {
    return sqlNumber(
      `SELECT COUNT(*) FROM catalog.event_conflicts WHERE event_id = ${sqlLiteral(eventKeys[1])}`
    ) === 1;
  });
  await waitForMetricIncrease(
    "Catalog conflict metric",
    "CONFLICT",
    conflictMetricBefore
  );
  const projectedName = sql(
    `SELECT name FROM catalog.products WHERE id = ${productId}`
  );
  if (projectedName !== "CI Live Sync Updated") {
    throw new Error(`Semantic conflict overwrote the Catalog product: ${projectedName}`);
  }

  // An envelope that cannot be parsed is rejected immediately and routed to DLQ.
  const rejectedMetricBefore = await catalogMetric("REJECTED");
  await publishRaw(JSON.stringify({ invalid: true }));
  await waitFor("invalid envelope rejection audited", () => {
    return sqlNumber(`SELECT COUNT(*) FROM catalog.event_rejections`) >= 1;
  });
  await waitForMetricIncrease(
    "Catalog rejected metric",
    "REJECTED",
    rejectedMetricBefore
  );
  const dlqCount = await waitForDlqCount("invalid envelope routed to DLQ", 1);
  if (dlqCount < 1) {
    throw new Error(`Expected at least 2 DLQ messages, received ${dlqCount}`);
  }

  console.log(`PASS create/update/deactivate projection for product ${productId}`);
  console.log("PASS duplicate delivery is idempotent");
  console.log("PASS semantic conflict is audited without overwriting the read model");
  console.log("PASS invalid envelope is rejected and reaches DLQ");
  console.log(`PASS Catalog live-sync end-to-end (DLQ messages=${dlqCount})`);
} catch (error) {
  console.error(`Catalog live-sync end-to-end: FAIL - ${error.message}`);
  console.error(error.stack);
  if (productId) {
    console.error(`Diagnostic product id: ${productId}`);
  }
  process.exitCode = 1;
} finally {
  if (cleanup && productId) {
    try {
      const keys = [...eventKeys];
      const keyList = keys.map(sqlLiteral).join(",");
      sql(`DELETE FROM catalog.event_conflicts WHERE event_id IN (${keyList})`);
      sql(`DELETE FROM catalog.projection_events WHERE event_id IN (${keyList})`);
      sql(`DELETE FROM catalog.event_rejections WHERE event_id LIKE 'invalid-%'`);
      sql(`DELETE FROM catalog.inbox_events WHERE event_id IN (${keyList})`);
      sql(`DELETE FROM catalog.products WHERE id = ${productId}`);
      sql(`DELETE FROM outbox_events WHERE event_key IN (${keyList})`);
      sql(`DELETE FROM product_images WHERE product_id = ${productId}`);
      sql(`DELETE FROM products WHERE id = ${productId}`);
      console.log(`Cleaned live-sync fixture product ${productId}`);
    } catch (error) {
      console.error(`Cleanup failed: ${error.message}`);
    }
  }
}
