import { DatabaseSync } from "node:sqlite";
import { readFileSync, renameSync, existsSync, rmSync } from "node:fs";

/**
 * D1's interface over a SQLite file, so the friends worker runs here as it is.
 *
 * The worker only uses prepare().bind().first()/all()/run() and batch(); that
 * is all this provides. A batch runs in one transaction, as on D1.
 */
export function openD1(path, schemaPath) {
  let db = open(path, schemaPath);

  const statement = (sql) => {
    let bound = [];
    const self = {
      bind(...args) { bound = args.map(clean); return self; },
      async first() {
        const row = db.prepare(sql).get(...bound);
        return row === undefined ? null : row;
      },
      async all() { return { results: db.prepare(sql).all(...bound) }; },
      async run() { return { meta: db.prepare(sql).run(...bound) }; },
      __run() { return db.prepare(sql).run(...bound); },
    };
    return self;
  };

  return {
    prepare: statement,
    async batch(statements) {
      db.exec("BEGIN");
      try {
        const out = statements.map((s) => ({ meta: s.__run() }));
        db.exec("COMMIT");
        return out;
      } catch (error) {
        db.exec("ROLLBACK");
        throw error;
      }
    },
    /**
     * Replaces the whole database with a SQL dump (wrangler d1 export).
     * Built in a file beside the live one and swapped in only once it loaded,
     * so a broken dump leaves the running data alone.
     */
    importDump(sqlText) {
      const fresh = path + ".import";
      if (existsSync(fresh)) rmSync(fresh);
      const target = new DatabaseSync(fresh);
      try {
        // SQLite makes this one itself and refuses to have it created
        target.exec(sqlText.replace(/CREATE TABLE\s+"?sqlite_sequence"?\s*\(name,\s*seq\);?/gi, ""));
        for (const t of ["_cf_KV", "_cf_METADATA"]) target.exec(`DROP TABLE IF EXISTS "${t}"`);
        target.exec(readFileSync(schemaPath, "utf8"));
        const counts = {};
        for (const { name } of target.prepare(
          "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'").all()) {
          counts[name] = target.prepare(`SELECT COUNT(*) AS n FROM "${name}"`).get().n;
        }
        target.close();
        db.close();
        renameSync(fresh, path);
        db = open(path, schemaPath);
        return counts;
      } catch (error) {
        try { target.close(); } catch {}
        if (existsSync(fresh)) rmSync(fresh);
        throw error;
      }
    },
    get raw() { return db; },
  };
}

function open(path, schemaPath) {
  const db = new DatabaseSync(path);
  db.exec("PRAGMA journal_mode = WAL; PRAGMA synchronous = NORMAL; PRAGMA busy_timeout = 5000;");
  db.exec(readFileSync(schemaPath, "utf8"));
  return db;
}

/** D1 cannot bind undefined or booleans the way SQLite does; it maps them. */
function clean(value) {
  if (value === undefined) return null;
  if (typeof value === "boolean") return value ? 1 : 0;
  return value;
}
