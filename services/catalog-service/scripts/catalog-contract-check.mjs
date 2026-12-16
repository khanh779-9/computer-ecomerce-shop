#!/usr/bin/env node

/**
 * Compares the public product-read contract of the monolith and Catalog
 * candidate. It has no npm dependency and therefore runs with the Node
 * version already required by the frontend.
 *
 * Required environment:
 *   MONOLITH_BASE_URL=http://127.0.0.1:18080
 *   CATALOG_BASE_URL=http://127.0.0.1:18081
 */

import { isDeepStrictEqual } from "node:util";

const monolithBaseUrl = (process.env.MONOLITH_BASE_URL ?? "http://127.0.0.1:18080").replace(/\/$/, "");
const catalogBaseUrl = (process.env.CATALOG_BASE_URL ?? "http://127.0.0.1:18081").replace(/\/$/, "");

function canonicalize(value) {
  if (Array.isArray(value)) {
    const normalized = value.map(canonicalize);
    const allHaveIds = normalized.length > 0
      && normalized.every((item) => item && typeof item === "object" && !Array.isArray(item) && "id" in item);
    if (allHaveIds) {
      normalized.sort((left, right) => left.id - right.id);
    }
    return normalized;
  }
  if (value && typeof value === "object") {
    return Object.fromEntries(
      Object.keys(value)
        .sort()
        .map((key) => [key, canonicalize(value[key])])
    );
  }
  return value;
}

async function getJson(baseUrl, path) {
  const response = await fetch(`${baseUrl}${path}`, {
    headers: { Accept: "application/json" },
    signal: AbortSignal.timeout(10_000)
  });
  const body = await response.text();
  let payload;
  try {
    payload = body ? JSON.parse(body) : null;
  } catch {
    throw new Error(`${baseUrl}${path} returned non-JSON (status ${response.status})`);
  }
  return { status: response.status, payload };
}

async function compare(name, monolithPath, catalogPath) {
  const [monolith, catalog] = await Promise.all([
    getJson(monolithBaseUrl, monolithPath),
    getJson(catalogBaseUrl, catalogPath)
  ]);

  if (monolith.status !== catalog.status) {
    throw new Error(`${name}: status mismatch, monolith=${monolith.status}, catalog=${catalog.status}`);
  }
  if (!isDeepStrictEqual(canonicalize(monolith.payload), canonicalize(catalog.payload))) {
    throw new Error(`${name}: payload mismatch between ${monolithPath} and ${catalogPath}`);
  }
  console.log(`PASS ${name} (status=${monolith.status})`);
}

const comparisons = [
  ["products", "/api/products", "/api/catalog/v1/products"],
  ["categories", "/api/products/categories", "/api/catalog/v1/products/categories"],
  ["bestsellers", "/api/products/bestsellers", "/api/catalog/v1/products/bestsellers"],
  ["latest", "/api/products/latest", "/api/catalog/v1/products/latest"]
];

try {
  for (const comparison of comparisons) {
    await compare(...comparison);
  }

  const productList = await getJson(monolithBaseUrl, "/api/products");
  const firstId = productList.payload?.[0]?.id;
  if (firstId !== undefined) {
    await compare(
      "product-detail",
      `/api/products/${firstId}`,
      `/api/catalog/v1/products/${firstId}`
    );
  } else {
    console.log("SKIP product-detail (monolith returned no active products)");
  }
  console.log("Catalog contract parity: PASS");
} catch (error) {
  console.error(`Catalog contract parity: FAIL - ${error.message}`);
  process.exitCode = 1;
}
