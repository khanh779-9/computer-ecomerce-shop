-- Deprecated compatibility entry point.
--
-- Persistence has been consolidated into two PostgreSQL databases:
--   DB1 = Identity + Catalog + Commerce  -> Database/DB1/init.sql
--   DB2 = Order + Payment + Engagement  -> Database/DB2/init.sql
--
-- Docker Compose mounts those two init files directly. This wrapper remains
-- only for operators who still run the old init directory manually.

\ir ../DB1/init.sql
\ir ../DB2/init.sql
