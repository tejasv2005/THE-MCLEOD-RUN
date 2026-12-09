# Jaipur sync backend

Cloudflare Worker + D1 key-value store for the dashboard. The site keeps using
`localStorage`; this worker just mirrors those keys so every device sees the same
packing list, edits, notes, expenses and budget.

## Endpoints

- `GET /api/ping` — auth check.
- `GET /api/state` — dump every row.
- `POST /api/sync` — body `{ "entries": [{ "key", "value", "updatedAt" }] }`.
  Upserts only when the incoming `updatedAt` is newer, then returns the full table.
  Send `{ "key", "deleted": true, "updatedAt" }` for a tombstone (`value` becomes `NULL`).

Auth is `Authorization: Bearer <SYNC_TOKEN>`.

## Deploy

```sh
cd worker
npx wrangler d1 create jaipur-sync          # first time only
npx wrangler d1 execute jaipur-sync --remote --file=schema.sql
printf '%s' 'your-long-token' | npx wrangler secret put SYNC_TOKEN
npx wrangler deploy
```

Put the deployed URL and the same token into `worker/wrangler.toml`? No — put them
into the `SYNC_DEFAULT_URL` / `SYNC_DEFAULT_TOKEN` constants in `index.html`, or
leave the built-in values and override per device from the SYNC panel.

## Notes

- Keys must start with `jaipur-` or `chk-`; `jaipur-sync-*` is local-only.
- The sync token is embedded in the public page for zero-setup syncing. Treat the
  dashboard as semi-private: anyone who reads the source can read/write the rows.
  Rotate with `wrangler secret put SYNC_TOKEN` and update the constant.
- Conflict model is last-write-wins per key. The item store and expense log are
  single blobs, so two devices editing different items at the same second can
  overwrite each other. Editing on one device at a time avoids it.
