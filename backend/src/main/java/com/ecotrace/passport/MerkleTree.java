package com.ecotrace.passport;

import com.ecotrace.common.exception.ApiException;
import org.springframework.http.HttpStatus;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/** ET-MERKLE-SHA256-V1: file membership only, not invoice authenticity or product allocation. */
public final class MerkleTree {
    private MerkleTree() { }

    public record Input(UUID documentId, String fileSha256) { }
    public record Leaf(UUID documentId, String fileSha256, int index) { }
    public record Tree(String algorithm, String root, List<Leaf> leaves, List<List<String>> levels) {
        public Tree {
            leaves = List.copyOf(leaves);
            levels = levels.stream().map(List::copyOf).toList();
        }
        public int leafCount() { return leaves.size(); }
    }

    public static Tree build(List<Input> documents) {
        if (documents == null) throw new IllegalArgumentException("documents must not be null");
        if (documents.isEmpty()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                "MERKLE_NO_CONFIRMED_DOCUMENTS", "No confirmed documents in this period");
        Set<UUID> ids = new HashSet<>();
        Set<String> hashes = new HashSet<>();
        List<Input> sorted = new ArrayList<>();
        for (Input document : documents) {
            UUID id = document == null ? null : document.documentId();
            if (id == null || !ids.add(id)) throw invalid("MERKLE_INVALID_DOCUMENT_ID", id);
            String hash = document.fileSha256();
            if (hash == null || !hash.matches("[0-9a-fA-F]{64}"))
                throw invalid("MERKLE_INVALID_DOCUMENT_HASH", id);
            hash = hash.toLowerCase(Locale.ROOT);
            if (!hashes.add(hash)) throw invalid("MERKLE_DUPLICATE_DOCUMENT_HASH", id);
            sorted.add(new Input(id, hash));
        }
        sorted.sort(Comparator.comparing(Input::fileSha256));
        List<Leaf> leaves = new ArrayList<>();
        List<byte[]> nodes = new ArrayList<>();
        for (Input input : sorted) {
            leaves.add(new Leaf(input.documentId(), input.fileSha256(), leaves.size()));
            nodes.add(hash((byte) 0, HexFormat.of().parseHex(input.fileSha256())));
        }
        List<List<String>> levels = new ArrayList<>();
        levels.add(hex(nodes));
        while (nodes.size() > 1) {
            List<byte[]> parents = new ArrayList<>();
            for (int i = 0; i < nodes.size(); i += 2)
                parents.add(hash((byte) 1, nodes.get(i), nodes.get(Math.min(i + 1, nodes.size() - 1))));
            nodes = parents;
            levels.add(hex(nodes));
        }
        return new Tree("ET-MERKLE-SHA256-V1", levels.getLast().getFirst(), leaves, levels);
    }

    private static List<String> hex(List<byte[]> nodes) {
        return nodes.stream().map(HexFormat.of()::formatHex).toList();
    }

    private static byte[] hash(byte prefix, byte[]... parts) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(prefix);
            for (byte[] part : parts) digest.update(part);
            return digest.digest();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable", exception);
        }
    }

    private static ApiException invalid(String code, UUID documentId) {
        return new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, code, "Invalid Merkle document data",
                Map.of("documentId", String.valueOf(documentId)));
    }
}
