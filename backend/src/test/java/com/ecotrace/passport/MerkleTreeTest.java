package com.ecotrace.passport;

import com.ecotrace.common.exception.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

import static org.assertj.core.api.Assertions.*;

class MerkleTreeTest {
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private MerkleTree.Input input(String hash) { return new MerkleTree.Input(ID, hash); }

    @Test void matchesIndependentlyComputedVectors() throws Exception {
        var mapper = new ObjectMapper();
        try (var stream = getClass().getResourceAsStream("/merkle/v1-vectors.json")) {
            for (var vector : mapper.readTree(stream)) {
                var inputs = new ArrayList<MerkleTree.Input>();
                for (var item : vector.get("documents")) {
                    byte[] bytes = HexFormat.of().parseHex(item.get("bytesHex").asText());
                    assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)))
                            .isEqualTo(item.get("fileSha256").asText());
                    inputs.add(new MerkleTree.Input(UUID.fromString(item.get("documentId").asText()), item.get("fileSha256").asText()));
                }
                var tree = MerkleTree.build(inputs);
                assertThat(tree.algorithm()).isEqualTo("ET-MERKLE-SHA256-V1");
                assertThat(tree.root()).isEqualTo(vector.get("root").asText());
                assertThat(mapper.<com.fasterxml.jackson.databind.JsonNode>valueToTree(tree.levels())).isEqualTo(vector.get("levels"));
                assertThat(mapper.<com.fasterxml.jackson.databind.JsonNode>valueToTree(tree.leaves())).isEqualTo(vector.get("leaves"));
                assertThat(tree.leafCount()).isEqualTo(inputs.size());
                Collections.reverse(inputs);
                assertThat(MerkleTree.build(inputs)).isEqualTo(tree);
                inputs.clear();
                assertThat(tree.leafCount()).isEqualTo(vector.get("documents").size());
                assertThatThrownBy(() -> tree.leaves().clear()).isInstanceOf(UnsupportedOperationException.class);
                assertThatThrownBy(() -> tree.levels().getFirst().clear()).isInstanceOf(UnsupportedOperationException.class);
            }
        }
    }

    @Test void rejectsEmptyInvalidAndDuplicateData() {
        assertCode(() -> MerkleTree.build(List.of()), "MERKLE_NO_CONFIRMED_DOCUMENTS");
        for (String hash : Arrays.asList(null, "", "0".repeat(63), "z".repeat(64)))
            assertCode(() -> MerkleTree.build(List.of(input(hash))), "MERKLE_INVALID_DOCUMENT_HASH");
        assertCode(() -> MerkleTree.build(List.of(input("a".repeat(64)),
                new MerkleTree.Input(UUID.randomUUID(), "A".repeat(64)))), "MERKLE_DUPLICATE_DOCUMENT_HASH");
        assertCode(() -> MerkleTree.build(List.of(new MerkleTree.Input(null, "a".repeat(64)))), "MERKLE_INVALID_DOCUMENT_ID");
        assertCode(() -> MerkleTree.build(List.of(input("a".repeat(64)), input("b".repeat(64)))), "MERKLE_INVALID_DOCUMENT_ID");
        assertThatThrownBy(() -> MerkleTree.build(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void normalizesHexAndDetectsChangedFile() throws Exception {
        assertThat(MerkleTree.build(List.of(input("A".repeat(64)))))
                .isEqualTo(MerkleTree.build(List.of(input("a".repeat(64)))));
        var digest = MessageDigest.getInstance("SHA-256");
        String original = HexFormat.of().formatHex(digest.digest("invoice-A".getBytes(StandardCharsets.UTF_8)));
        String altered = HexFormat.of().formatHex(digest.digest("invoice-B".getBytes(StandardCharsets.UTF_8)));
        assertThat(MerkleTree.build(List.of(input(original))).root())
                .isNotEqualTo(MerkleTree.build(List.of(input(altered))).root());
    }

    private void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable action, String code) {
        assertThatThrownBy(action).isInstanceOfSatisfying(ApiException.class,
                error -> assertThat(error.getCode()).isEqualTo(code));
    }
}
