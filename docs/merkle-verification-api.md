# Public document membership API

Contract for G2–G4 (2026-12-06). Base `/api/v1`. No login required. Responses use `Cache-Control: no-store`.

`GET /public/verify/{code}` retains existing fields and adds nullable `merkle`:

```json
{"algorithm":"ET-MERKLE-SHA256-V1","root":"64 lowercase hex characters","leafCount":3,"scope":"REPORTING_PERIOD"}
```

Metadata is inside the signed schema v2 payload. Legacy schema v1 returns null. Existing backend signature verification remains the trust anchor; browser proof arithmetic does not independently verify ECDSA or trust a compromised server.

`GET /public/verify/{code}/proof?sha256={fileSha256}` accepts exactly 64 hex characters (case insensitive) and returns:

```json
{"algorithm":"ET-MERKLE-SHA256-V1","fileSha256":"64 lowercase hex characters","leafIndex":0,"leafCount":3,"root":"64 lowercase hex characters","path":[{"position":"RIGHT","hash":"64 lowercase hex characters"},{"position":"RIGHT","hash":"64 lowercase hex characters"}],"status":"VALID","signatureValid":true}
```

Path is bottom-up; position denotes sibling side. Single leaf path is empty. Leaves are sorted by lowercase file hash. Leaf = SHA256(0x00 || raw 32-byte file hash), parent = SHA256(0x01 || left || right); odd last node duplicates itself. Node bytes, not hex text, are hashed.

| HTTP | code | Meaning |
| --- | --- | --- |
| 400 | INVALID_DOCUMENT_HASH | Missing/malformed hash |
| 404 | PASSPORT_NOT_FOUND | Unknown passport |
| 409 | MERKLE_UNAVAILABLE | Valid legacy passport without document snapshot |
| 404 | DOCUMENT_NOT_IN_PASSPORT | Exact file hash absent from this snapshot |
| 409 | MERKLE_INTEGRITY_ERROR | Signature, payload hash or stored snapshot cannot be verified |

Revoked passports can return historical proofs with `status: REVOKED`. Membership must never override revocation. No file bytes are sent. No document names/IDs/URLs/full tree are exposed; sibling hashes necessarily are. The endpoint permits a caller to test a known hash; it does not promise membership secrecy. Membership covers confirmed documents in the whole reporting period at issuance, not authenticity or product-specific allocation. Re-scanning/editing/re-exporting a file changes its bytes.

`DOCUMENT_NOT_IN_PASSPORT` includes `details: {status: "VALID" | "REVOKED", signatureValid: true}` after signature/snapshot validation, so a buyer checking a nonmember also receives current revocation status. V2 verification binds the lookup public code to the code inside the signed payload; remapping a row's public code without signing again is an integrity failure. Frontend and TLS proxy access logs use URI paths without query arguments or referrers, preventing normal access logs from retaining the requested hash. This does not assert that every infrastructure error log or external intermediary removes query strings.

Repeatable checks: `backend/.../PublicMerkleProofIT.java` tests unauthenticated HTTP request handling with MockMvc against real PostgreSQL snapshots; `MerkleProofServiceTest` validates independent G1 vectors. Local caller inspection found `frontend/src/api/passports.ts`, `usePublicVerification`, and the public page; change is additive. Organization-wide consumer discovery was unavailable: Postman CLI/MCP is not installed (PATH executable is the desktop app). No external compatibility claim is made.
