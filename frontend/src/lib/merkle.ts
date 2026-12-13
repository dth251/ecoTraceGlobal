import type { MerkleMetadata, MerkleProof } from "@/types/domain";

export const MAX_MEMBERSHIP_FILE_BYTES = 25 * 1024 * 1024;
const hexPattern = /^[0-9a-f]{64}$/;
const toHex = (bytes: ArrayBuffer) =>
  Array.from(new Uint8Array(bytes), (b) => b.toString(16).padStart(2, "0")).join("");
const fromHex = (hex: string) => Uint8Array.from(hex.match(/../g)!, (b) => parseInt(b, 16));
async function digest(...chunks: Uint8Array[]): Promise<string> {
  if (!globalThis.crypto?.subtle) throw new Error("CRYPTO_UNAVAILABLE");
  const input = new Uint8Array(chunks.reduce((n, c) => n + c.length, 0));
  let offset = 0;
  for (const chunk of chunks) {
    input.set(chunk, offset);
    offset += chunk.length;
  }
  return toHex(await crypto.subtle.digest("SHA-256", input));
}
export async function hashFile(file: File): Promise<string> {
  if (file.size > MAX_MEMBERSHIP_FILE_BYTES) throw new Error("FILE_TOO_LARGE");
  if (!globalThis.crypto?.subtle) throw new Error("CRYPTO_UNAVAILABLE");
  return toHex(await crypto.subtle.digest("SHA-256", await file.arrayBuffer()));
}
export async function verifyMerkleProof(
  fileSha256: string,
  proof: MerkleProof,
  metadata: MerkleMetadata,
): Promise<boolean> {
  // Values come from HTTP; TypeScript types alone do not validate a proof.
  if (
    !proof ||
    !metadata ||
    metadata.algorithm !== "ET-MERKLE-SHA256-V1" ||
    metadata.scope !== "REPORTING_PERIOD" ||
    !hexPattern.test(fileSha256) ||
    !hexPattern.test(metadata.root) ||
    proof.algorithm !== metadata.algorithm ||
    proof.root !== metadata.root ||
    proof.fileSha256 !== fileSha256 ||
    proof.leafCount !== metadata.leafCount ||
    !Number.isSafeInteger(proof.leafCount) ||
    proof.leafCount < 1 ||
    !Number.isSafeInteger(proof.leafIndex) ||
    proof.leafIndex < 0 ||
    proof.leafIndex >= proof.leafCount ||
    proof.signatureValid !== true ||
    !["VALID", "REVOKED", "SUPERSEDED"].includes(proof.status) ||
    !Array.isArray(proof.path)
  )
    return false;
  let depth = 0;
  for (let width = proof.leafCount; width > 1; width = Math.ceil(width / 2)) depth++;
  if (proof.path.length !== depth) return false;
  let node = await digest(new Uint8Array([0]), fromHex(fileSha256));
  let index = proof.leafIndex,
    width = proof.leafCount;
  for (const step of proof.path) {
    const side = index % 2 === 0 ? "RIGHT" : "LEFT";
    if (!step || step.position !== side || !hexPattern.test(step.hash)) return false;
    if (index % 2 === 0 && index + 1 === width && step.hash !== node) return false;
    node =
      side === "LEFT"
        ? await digest(new Uint8Array([1]), fromHex(step.hash), fromHex(node))
        : await digest(new Uint8Array([1]), fromHex(node), fromHex(step.hash));
    index = Math.floor(index / 2);
    width = Math.ceil(width / 2);
  }
  return node === metadata.root;
}
