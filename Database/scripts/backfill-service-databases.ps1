<#
.SYNOPSIS
  One-time transitional copy of monolith public tables into the two
  consolidated service databases (DB1 and DB2) before the services' Flyway
  backfill migrations run.

.DESCRIPTION
  Persistence is consolidated into two databases:
    DB1 (techzone_db1) = Identity + Catalog + Commerce schemas
    DB2 (techzone_db2) = Order + Payment + Engagement schemas

  Each service owns its own schema inside one of those databases. Its
  V2/V4 Flyway migrations copy legacy rows from public.* in the same database
  into the service schema. Run this script ONCE per environment, BEFORE
  starting a fresh DB1/DB2 for the first time (after Docker Compose init or
  after dropping/recreating the databases). It never writes to the monolith
  source database.

  Example:
    powershell -ExecutionPolicy Bypass -File Database/scripts/backfill-service-databases.ps1 `
      -HostName 127.0.0.1 -Port 5432 -Username postgres -Password postgres
#>
param(
    [string]$HostName = "127.0.0.1",
    [int]$Port = 5432,
    [string]$Username = "postgres",
    [string]$Password = "postgres",
    [string]$SourceDatabase = "techzone_computer",
    [string]$PgDump = "pg_dump",
    [string]$Psql = "psql"
)

$ErrorActionPreference = "Stop"
$env:PGPASSWORD = $Password

# Each target database receives the union of legacy public tables required by
# the services that own a schema in it.
$targetTables = [ordered]@{
    "techzone_db1" = @(
        # Identity
        "users", "customers", "customer_addresses", "system_settings",
        # Catalog
        "products",
        # Commerce
        "carts", "cart_items", "vouchers", "voucher_redemptions"
    )
    "techzone_db2" = @(
        # Order (products are snapshotted into orders.inventory_snapshots)
        "products", "orders", "order_items",
        # Payment
        "payment_transactions", "payment_webhook_events",
        "payment_transaction_events", "payment_refund_requests",
        # Engagement
        "customers", "product_serials", "warranties", "warranty_claims",
        "warranty_repair_events", "notifications", "reviews", "wishlists"
    )
}

$sourceExists = & $Psql -h $HostName -p $Port -U $Username -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname = '$SourceDatabase'"
if ($sourceExists.Trim() -ne "1") {
    throw "Source monolith database '$SourceDatabase' does not exist on $HostName:$Port"
}

foreach ($database in $targetTables.Keys) {
    Write-Host "==> Preparing $database from $SourceDatabase"
    $exists = & $Psql -h $HostName -p $Port -U $Username -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname = '$database'"
    if ($exists.Trim() -ne "1") {
        Write-Host "    Database $database does not exist; skipping. Run Database/DB1/init.sql and Database/DB2/init.sql first."
        continue
    }

    # Only copy tables that actually exist in the source monolith database.
    $tables = @()
    foreach ($table in $targetTables[$database]) {
        $found = & $Psql -h $HostName -p $Port -U $Username -d $SourceDatabase -tAc "SELECT to_regclass('public.$table') IS NOT NULL"
        if ($found.Trim() -eq "t") {
            $tables += $table
        } else {
            Write-Host "    Source table public.$table not found; skipping."
        }
    }
    if ($tables.Count -eq 0) {
        Write-Host "    No matching source tables; skipping $database."
        continue
    }

    $tableArgs = @()
    foreach ($table in $tables) {
        $tableArgs += "-t"
        $tableArgs += "public.$table"
    }

    # Use a single pg_dump invocation per database so shared objects are exported once.
    $dumpFile = Join-Path $env:TEMP ("techzone-" + $database + "-source.sql")
    & $PgDump -h $HostName -p $Port -U $Username -d $SourceDatabase @($tableArgs) --no-owner --no-privileges --schema-only --file $dumpFile
    if ($LASTEXITCODE -ne 0) {
        throw "pg_dump schema failed for $database"
    }
    & $Psql -h $HostName -p $Port -U $Username -d $database -v ON_ERROR_STOP=1 -f $dumpFile | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "psql schema restore failed for $database"
    }

    $dataFile = Join-Path $env:TEMP ("techzone-" + $database + "-data.sql")
    & $PgDump -h $HostName -p $Port -U $Username -d $SourceDatabase @($tableArgs) --no-owner --no-privileges --data-only --column-inserts --file $dataFile
    if ($LASTEXITCODE -ne 0) {
        throw "pg_dump data failed for $database"
    }
    & $Psql -h $HostName -p $Port -U $Username -d $database -v ON_ERROR_STOP=1 -f $dataFile | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "psql data restore failed for $database"
    }

    # Grant read access for the Flyway one-time backfill migrations. The
    # init.sql default privileges normally cover new tables; this handles
    # restores that ran before those default privileges were created.
    $rolesByDb = @{
        "techzone_db1" = @("identity_svc", "catalog_svc", "commerce_svc")
        "techzone_db2" = @("orders_svc", "payment_svc", "engagement_svc")
    }
    foreach ($role in $rolesByDb[$database]) {
        & $Psql -h $HostName -p $Port -U $Username -d $database -v ON_ERROR_STOP=1 -c "GRANT SELECT ON ALL TABLES IN SCHEMA public TO $role;" | Out-Null
        if ($LASTEXITCODE -ne 0) {
            throw "Granting SELECT to $role failed for $database"
        }
    }

    Write-Host "    Copied legacy public tables. Start the services once so Flyway V2/V4 backfill runs, then verify their schemas."
}
Write-Host "Done. DB1 (Identity/Catalog/Commerce) and DB2 (Order/Payment/Engagement) are ready. The monolith database was not modified."
