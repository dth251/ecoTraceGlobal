package com.ecotrace.passport;

import com.ecotrace.common.exception.ApiException;
import com.ecotrace.passport.domain.Passport;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class MerkleProofService {
    private final PassportRepository passports;
    private final PassportMerkleSnapshotRepository snapshots;
    private final SigningService signing;
    public record Step(String position, String hash) { }
    public record Proof(String algorithm, String fileSha256, int leafIndex, int leafCount, String root,
                        List<Step> path, String status, boolean signatureValid) { }
    public MerkleProofService(PassportRepository passports, PassportMerkleSnapshotRepository snapshots, SigningService signing) {
        this.passports = passports; this.snapshots = snapshots; this.signing = signing;
    }

    @Transactional(readOnly = true)
    public Proof proof(String code, String sha256) {
        if (sha256 == null || !sha256.matches("[0-9a-fA-F]{64}"))
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DOCUMENT_HASH", "Expected a SHA-256 hex hash");
        var passport = passports.findByPublicCode(code).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                "PASSPORT_NOT_FOUND", "Passport not found"));
        if (!signing.verifyPayload(passport.getPayload(), passport.getPayloadHash(), passport.getSignature(), passport.getKeyId(), passport.getPublicCode()))
            throw integrity();
        if (Objects.equals(passport.getPayload().get("schemaVersion"), 1) && passport.getPayload().get("merkle") == null)
            throw new ApiException(HttpStatus.CONFLICT, "MERKLE_UNAVAILABLE", "Document verification is unavailable for this passport");
        var tree = validatedTree(passport);
        String hash = sha256.toLowerCase(Locale.ROOT);
        var leaf = tree.leaves().stream().filter(l -> l.fileSha256().equals(hash)).findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DOCUMENT_NOT_IN_PASSPORT", "File is not in this passport document set",
                        Map.of("status", new PassportLifecycleService(passports).describe(passport).status(), "signatureValid", true)));
        int index = leaf.index();
        var path = new ArrayList<Step>();
        for (int level = 0; level < tree.levels().size() - 1; level++) {
            var nodes = tree.levels().get(level);
            int sibling = index % 2 == 0 ? Math.min(index + 1, nodes.size() - 1) : index - 1;
            path.add(new Step(index % 2 == 0 ? "RIGHT" : "LEFT", nodes.get(sibling)));
            index /= 2;
        }
        return new Proof(tree.algorithm(), hash, leaf.index(), tree.leafCount(), tree.root(), List.copyOf(path),
                new PassportLifecycleService(passports).describe(passport).status(), true);
    }

    private MerkleTree.Tree validatedTree(Passport passport) {
        try {
            var snapshot = snapshots.findByPassportId(passport.getId()).orElseThrow(MerkleProofService::integrity);
            if (!snapshot.getOrganizationId().equals(passport.getOrganizationId()) || !snapshot.getPeriodId().equals(passport.getPeriodId()))
                throw integrity();
            var tree = snapshot.getTree();
            // ponytail: O(n) integrity check per lookup; immutable validated snapshot caching if large sets become a bottleneck.
            var rebuilt = MerkleTree.build(tree.leaves().stream().map(l -> new MerkleTree.Input(l.documentId(), l.fileSha256())).toList());
            if (!rebuilt.equals(tree) || !java.util.Set.of(2,3).contains(passport.getPayload().get("schemaVersion"))
                    || !Objects.equals(passport.getPayload().get("merkle"), Map.of("algorithm", tree.algorithm(),
                    "root", tree.root(), "leafCount", tree.leafCount(), "scope", "REPORTING_PERIOD"))) throw integrity();
            return tree;
        } catch (RuntimeException exception) { throw integrity(); }
    }
    private static ApiException integrity() {
        return new ApiException(HttpStatus.CONFLICT, "MERKLE_INTEGRITY_ERROR", "Passport document proof cannot be verified");
    }
}
