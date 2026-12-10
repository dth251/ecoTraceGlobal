package com.ecotrace.passport;

import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import jakarta.servlet.http.HttpServletResponse;

import java.util.Map;

/** Endpoint công khai kiểm tra hộ chiếu xanh (mục 11, 19.11 — không cần đăng nhập). */
@Tag(name = "Public Verification")
@RestController
@RequestMapping("/public")
public class PublicVerifyController {

    private final PassportService service;
    private final MerkleProofService proofs;

    public PublicVerifyController(PassportService service, MerkleProofService proofs) {
        this.service = service;
        this.proofs = proofs;
    }

    @GetMapping("/verify/{code}")
    public Map<String, Object> verify(@PathVariable String code, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return service.verifyPublicCode(code);
    }

    @GetMapping("/verify/{code}/proof")
    public MerkleProofService.Proof proof(@PathVariable String code, @RequestParam(required = false) String sha256,
                                          HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return proofs.proof(code, sha256);
    }
}

