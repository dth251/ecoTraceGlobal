import { webcrypto } from "node:crypto";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { beforeEach, expect, it, vi } from "vitest";
import { hashFile, verifyMerkleProof, MAX_MEMBERSHIP_FILE_BYTES } from "@/lib/merkle";
import type { MerkleMetadata, MerkleProof } from "@/types/domain";

interface Vector {
  documents: { bytesHex: string; fileSha256: string }[];
  leaves: { fileSha256: string; index: number }[];
  levels: string[][];
  root: string;
}
const vectors: Vector[] = JSON.parse(
  readFileSync(resolve(process.cwd(), "../backend/src/test/resources/merkle/v1-vectors.json"), "utf8"),
);
beforeEach(() => vi.stubGlobal("crypto", webcrypto));

export function testFile(bytes = "invoice-A") {
  const file = new File([bytes], "invoice.pdf");
  Object.defineProperty(file, "arrayBuffer", { value: async () => new TextEncoder().encode(bytes).buffer });
  return file;
}
it("hashes exact bytes and verifies all independent G1 vectors", async () => {
  for (const v of vectors) {
    const metadata: MerkleMetadata = {
      algorithm: "ET-MERKLE-SHA256-V1",
      root: v.root,
      leafCount: v.leaves.length,
      scope: "REPORTING_PERIOD",
    };
    for (const doc of v.documents) {
      expect(await hashFile(testFile(Buffer.from(doc.bytesHex, "hex").toString()))).toBe(doc.fileSha256);
      let index = v.leaves.findIndex((l) => l.fileSha256 === doc.fileSha256);
      const leafIndex = index;
      const path = v.levels.slice(0, -1).map((nodes) => {
        const step = {
          position: index % 2 === 0 ? ("RIGHT" as const) : ("LEFT" as const),
          hash: nodes[index % 2 === 0 ? Math.min(index + 1, nodes.length - 1) : index - 1],
        };
        index = Math.floor(index / 2);
        return step;
      });
      const proof: MerkleProof = {
        ...metadata,
        fileSha256: doc.fileSha256,
        leafIndex,
        path,
        status: "VALID",
        signatureValid: true,
      };
      expect(await verifyMerkleProof(doc.fileSha256, proof, metadata)).toBe(true);
      expect(await verifyMerkleProof(doc.fileSha256, { ...proof, status: "SUPERSEDED" }, metadata)).toBe(
        true,
      );
      expect(await verifyMerkleProof("00".repeat(32), proof, metadata)).toBe(false);
      for (const change of [
        { root: "00".repeat(32) },
        { algorithm: "UNKNOWN" },
        { leafIndex: -1 },
        { leafCount: 0 },
        { path: [...path, { position: "RIGHT", hash: "00".repeat(32) }] },
        { fileSha256: "invalid" },
        { signatureValid: false },
        { signatureValid: "true" },
      ]) {
        expect(
          await verifyMerkleProof(doc.fileSha256, { ...proof, ...change } as MerkleProof, metadata),
        ).toBe(false);
      }
      if (path.length) {
        expect(
          await verifyMerkleProof(
            doc.fileSha256,
            { ...proof, path: [{ ...path[0], hash: "00".repeat(32) }, ...path.slice(1)] },
            metadata,
          ),
        ).toBe(false);
        expect(
          await verifyMerkleProof(
            doc.fileSha256,
            {
              ...proof,
              path: [
                { ...path[0], position: path[0].position === "LEFT" ? "RIGHT" : "LEFT" },
                ...path.slice(1),
              ],
            },
            metadata,
          ),
        ).toBe(false);
      }
    }
  }
});
it("enforces file size before reading bytes and reports missing Web Crypto", async () => {
  const file = testFile();
  Object.defineProperty(file, "size", { value: MAX_MEMBERSHIP_FILE_BYTES + 1 });
  await expect(hashFile(file)).rejects.toThrow("FILE_TOO_LARGE");
  const boundary = testFile();
  Object.defineProperty(boundary, "size", { value: MAX_MEMBERSHIP_FILE_BYTES });
  expect(await hashFile(boundary)).toHaveLength(64);
  vi.stubGlobal("crypto", {});
  await expect(hashFile(testFile())).rejects.toThrow("CRYPTO_UNAVAILABLE");
});
