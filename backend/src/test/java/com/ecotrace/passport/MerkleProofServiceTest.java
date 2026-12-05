package com.ecotrace.passport;

import com.ecotrace.passport.domain.Passport;
import com.ecotrace.passport.domain.PassportMerkleSnapshot;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.security.MessageDigest;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MerkleProofServiceTest {
    @Test void proofsReconstructIndependentVectors() throws Exception {
        var mapper = new ObjectMapper();
        try (var input = getClass().getResourceAsStream("/merkle/v1-vectors.json")) {
            for (var vector : mapper.readTree(input)) {
                var inputs = new ArrayList<MerkleTree.Input>();
                for (var d : vector.get("documents")) inputs.add(new MerkleTree.Input(UUID.fromString(d.get("documentId").asText()), d.get("fileSha256").asText()));
                var tree = MerkleTree.build(inputs);
                var passports = mock(PassportRepository.class);
                var snapshots = mock(PassportMerkleSnapshotRepository.class);
                var passport = mock(Passport.class);
                var signing = new SigningService();
                var metadata = Map.of("algorithm", tree.algorithm(), "root", tree.root(), "leafCount", tree.leafCount(), "scope", "REPORTING_PERIOD");
                var payload = SigningService.normalize(Map.of("schemaVersion", 2, "publicCode", "code", "merkle", metadata));
                var canonical = SigningService.canonicalJson(payload);
                when(passport.getId()).thenReturn(UUID.randomUUID());
                when(passport.getPublicCode()).thenReturn("code");
                when(passport.getOrganizationId()).thenReturn(UUID.randomUUID());
                when(passport.getPeriodId()).thenReturn(UUID.randomUUID());
                when(passport.getPayload()).thenReturn(payload);
                when(passport.getPayloadHash()).thenReturn(signing.sha256Hex(canonical));
                when(passport.getSignature()).thenReturn(signing.sign(canonical));
                when(passports.findByPublicCode("code")).thenReturn(Optional.of(passport));
                var saved = new PassportMerkleSnapshot(passport.getId(), passport.getOrganizationId(), passport.getPeriodId(), tree);
                when(snapshots.findByPassportId(passport.getId())).thenReturn(Optional.of(saved));
                var service = new MerkleProofService(passports, snapshots, signing);
                for (var leaf : tree.leaves()) {
                    var proof = service.proof("code", leaf.fileSha256().toUpperCase(Locale.ROOT));
                    byte[] node = digest((byte)0, HexFormat.of().parseHex(leaf.fileSha256()));
                    int index = leaf.index();
                    for (var step : proof.path()) {
                        assertThat(step.position()).isEqualTo(index % 2 == 0 ? "RIGHT" : "LEFT");
                        var sibling = HexFormat.of().parseHex(step.hash());
                        node = step.position().equals("LEFT") ? digest((byte)1, sibling, node) : digest((byte)1, node, sibling);
                        index /= 2;
                    }
                    assertThat(HexFormat.of().formatHex(node)).isEqualTo(vector.get("root").asText());
                    assertThat(proof.fileSha256()).isEqualTo(leaf.fileSha256());
                    assertThat(proof.leafIndex()).isEqualTo(leaf.index());
                    assertThat(proof.signatureValid()).isTrue();
                }
            }
        }
    }
    private byte[] digest(byte prefix, byte[]... chunks) throws Exception {
        var md = MessageDigest.getInstance("SHA-256"); md.update(prefix);
        for (var chunk : chunks) md.update(chunk);
        return md.digest();
    }
}
