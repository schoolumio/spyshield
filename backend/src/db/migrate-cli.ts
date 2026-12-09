import { Pool } from 'pg';
import { loadConfig } from '../config';
import { migrate } from './migrate';

(async () => {
  const cfg = loadConfig();
  const pool = new Pool({ connectionString: cfg.DATABASE_URL, ssl: cfg.DATABASE_SSL ? { rejectUnauthorized: true } : undefined });
  const applied = await migrate(pool);
  console.log(applied.length ? `Applied: ${applied.join(', ')}` : 'Database is up to date');
  await pool.end();
})().catch((e) => { console.error(e.message); process.exit(1); });
