package com.ecotrace.passport;

import com.ecotrace.ai.dto.AiDtos.PassportReadinessResponse;
import com.ecotrace.common.audit.AuditService;
import com.ecotrace.common.exception.ApiException;
import com.ecotrace.common.tenant.TenantContext;
import com.ecotrace.organization.domain.ReportingPeriod;
import com.ecotrace.organization.repository.OrganizationRepository;
import com.ecotrace.organization.repository.ReportingPeriodRepository;
import com.ecotrace.organization.service.OrganizationService;
import com.ecotrace.passport.domain.Passport;
import com.ecotrace.passport.domain.PassportMerkleSnapshot;
import com.ecotrace.product.ProductFootprintRepository;
import com.ecotrace.product.ProductRepository;
import com.ecotrace.product.domain.Product;
import com.ecotrace.product.domain.ProductFootprint;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Dịch vụ cấp, thu hồi và kiểm tra hộ chiếu xanh số (mục 10 — Sprint 5). */
@Service
public class PassportService {

    private static final String CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"; // bỏ 0/O, 1/I dễ nhầm
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Hộ chiếu trả cho frontend (khớp Passport ở frontend/src/types/domain.ts). */
    public record PassportView(UUID id, String publicCode, UUID productId, String productName, UUID periodId,
                               String periodName, BigDecimal totalPerUnit, String status, String verificationLevel,
                               Instant issuedAt, Instant revokedAt, String hash, int versionNumber, String previousPublicCode, String replacementPublicCode, String latestPublicCode) {
    }

    private final PassportRepository passports;
    private final OrganizationService organizationService;
    private final PassportReadinessService readinessService;
    private final SigningService signing;
    private final ProductRepository products;
    private final ProductFootprintRepository footprints;
    private final ReportingPeriodRepository periods;
    private final OrganizationRepository organizations;
    private final AuditService audit;
    private final PassportMerkleService merkle;
    private final PassportMerkleSnapshotRepository snapshots;

    /** Dùng cho test chốt chặn cấp hộ chiếu. */
    public PassportService(PassportRepository passports, OrganizationService organizationService,
                           PassportReadinessService readinessService) {
        this(passports, organizationService, readinessService, null, null, null, null, null, null, null, null);
    }

    @Autowired
    public PassportService(PassportRepository passports, OrganizationService organizationService,
                           PassportReadinessService readinessService, SigningService signing, ProductRepository products,
                           ProductFootprintRepository footprints, ReportingPeriodRepository periods,
                           OrganizationRepository organizations, AuditService audit, PassportMerkleService merkle,
                           PassportMerkleSnapshotRepository snapshots) {
        this.passports = passports;
        this.organizationService = organizationService;
        this.readinessService = readinessService;
        this.signing = signing;
        this.products = products;
        this.footprints = footprints;
        this.periods = periods;
        this.organizations = organizations;
        this.audit = audit;
        this.merkle = merkle;
        this.snapshots = snapshots;
    }

    @Transactional(readOnly = true)
    public List<PassportView> listByPeriod(UUID periodId) {
        organizationService.requirePeriod(periodId);
        return passports.findAllByOrganizationIdAndPeriodIdOrderByIssuedAtDesc(TenantContext.organizationId(), periodId)
                .stream().map(this::view).toList();
    }

    /**
     * Cấp hộ chiếu: kỳ phải khóa và qua bộ điều kiện (AI service). Chưa có thẩm định độc lập nên mức cao nhất
     * cấp được là tự khai báo (cấp tạm). Payload được chuẩn hóa JSON, băm SHA-256 và ký ECDSA P-256.
     */
    @Transactional
    public PassportView issue(UUID periodId, UUID productId) {
        ReportingPeriod period = organizationService.requirePeriod(periodId);
        requireLocked(period);
        UUID orgId=TenantContext.organizationId();
        Product product=products.lockById(productId).filter(x->orgId.equals(x.getOrganizationId()))
                .orElseThrow(()->ApiException.notFound("Product",productId));
        if(!chain(orgId,periodId,productId).isEmpty())throw conflict("PASSPORT_ALREADY_EXISTS","Use replacement to issue another version");
        return issueVersion(period,product,null,null);
    }

    @Transactional
    public PassportView replace(UUID passportId,String reason) {
        reason=requireReason(reason);
        UUID orgId=TenantContext.organizationId();
        Passport candidate=passports.findById(passportId).filter(x->orgId.equals(x.getOrganizationId()))
                .orElseThrow(()->ApiException.notFound("Passport",passportId));
        Product product=products.lockById(candidate.getProductId()).filter(x->orgId.equals(x.getOrganizationId()))
                .orElseThrow(()->ApiException.notFound("Product",candidate.getProductId()));
        var versions=chain(orgId,candidate.getPeriodId(),candidate.getProductId());
        Passport previous=versions.getLast();
        if(!previous.getId().equals(passportId))throw conflict("PASSPORT_ALREADY_REPLACED","Replace the latest version instead");
        ReportingPeriod period=organizationService.requirePeriod(previous.getPeriodId());
        requireLocked(period);
        return issueVersion(period,product,previous,reason);
    }

    private java.util.List<Passport> chain(UUID org,UUID period,UUID product){return passports.findAllByOrganizationIdAndPeriodIdAndProductIdOrderByVersionNumberAsc(org,period,product);}
    private static ApiException conflict(String code,String message){return new ApiException(HttpStatus.CONFLICT,code,message);}
    private static void requireLocked(ReportingPeriod period){if(!period.isLocked())throw conflict("PERIOD_MUST_BE_LOCKED","Period must be locked before issuing a passport");}
    private static String requireReason(String reason){if(reason==null||reason.trim().isEmpty()||reason.trim().length()>1000)throw new ApiException(HttpStatus.BAD_REQUEST,"REASON_REQUIRED","Provide a reason of 1–1000 characters");return reason.trim();}

    private PassportView issueVersion(ReportingPeriod p,Product product,Passport previous,String reason) {
        UUID periodId=p.getId(), productId=product.getId(),orgId=TenantContext.organizationId();
        PassportReadinessResponse readiness=readinessService.check(periodId,productId,"vi");
        if(!readiness.canIssue())throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,"PASSPORT_NOT_READY","Passport requirements are not met",readiness);
        ProductFootprint fp = footprints.findByPeriodIdAndProductId(periodId, productId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "FOOTPRINT_MISSING",
                        "Product footprint has not been allocated"));

        String code = newPublicCode();
        Map<String, Object> payload = new LinkedHashMap<>();
        var snapshot = merkle.snapshot(periodId);
        payload.put("schemaVersion", 3);
        int version=previous==null?1:previous.getVersionNumber()+1;
        payload.put("versionNumber", version);
        payload.put("previousPublicCode",previous==null?null:previous.getPublicCode());
        payload.put("merkle", Map.of("algorithm", snapshot.tree().algorithm(), "root", snapshot.tree().root(),
                "leafCount", snapshot.tree().leafCount(), "scope", "REPORTING_PERIOD"));
        payload.put("publicCode", code);
        payload.put("companyName", organizations.findById(orgId).map(o -> o.getName()).orElse(""));
        payload.put("productName", product.getName());
        payload.put("cnCode", product.getCnCode());
        payload.put("hsCode", product.getHsCode());
        payload.put("unit", product.getUnit());
        payload.put("periodName", p.getName());
        payload.put("periodStart", p.getStartDate().toString());
        payload.put("periodEnd", p.getEndDate().toString());
        payload.put("directPerUnit", fp.getDirectCo2ePerUnit());
        payload.put("indirectPerUnit", fp.getIndirectCo2ePerUnit());
        payload.put("precursorPerUnit", fp.getPrecursorCo2ePerUnit());
        payload.put("totalPerUnit", fp.getTotalCo2ePerUnit());
        payload.put("actualDataShare", fp.getActualDataShare());
        payload.put("allocationMethod", fp.getAllocationMethod());
        payload.put("verificationLevel", Passport.Verification.SELF_DECLARED.name());
        payload.put("readinessDecision", readiness.decision());
        payload.put("readinessScore", readiness.score());
        payload.put("methodology", "GHG Protocol; phát thải nhúng theo EU CBAM (trực tiếp, gián tiếp, tiền chất); "
                + "hệ số tham khảo của bản demo");
        payload.put("issuedAt", Instant.now().toString());

        Map<String, Object> normalized = SigningService.normalize(payload);
        String canonical = SigningService.canonicalJson(normalized);
        var signed = signing.signWithKeyId(canonical);
        Passport passport = passports.save(new Passport(orgId, periodId, productId, normalized, signing.sha256Hex(canonical),
                signed.signatureBase64(), code, Passport.Verification.SELF_DECLARED).signedWith(signed.keyId()).asVersion(version,previous==null?null:previous.getId()));
        snapshots.save(new PassportMerkleSnapshot(passport.getId(), orgId, periodId, snapshot.tree()));
        audit.record(AuditService.ISSUE_PASSPORT, "passport", passport.getId(), null,
                Map.of("publicCode", code, "decision", readiness.decision(), "score", readiness.score(), "version",version));
        if(previous!=null)audit.record("REPLACE_PASSPORT","passport",passport.getId(),Map.of("previousId",previous.getId()),Map.of("reason",reason));
        return view(passport);
    }

    @Transactional(readOnly = true)
    public PassportReadinessResponse readiness(UUID periodId, UUID productId, String language) {
        return readinessService.check(periodId, productId, language);
    }

    @Transactional
    public void revoke(UUID passportId,String reason) {
        reason=requireReason(reason);
        Passport p=passports.lockById(passportId).filter(x->TenantContext.organizationId().equals(x.getOrganizationId()))
                .orElseThrow(()->ApiException.notFound("Passport",passportId));
        if(p.isRevoked())return;
        p.revoke(reason,TenantContext.userId());
        audit.record("REVOKE_PASSPORT","passport",p.getId(),null,Map.of("reason",reason,"revokedAt",p.getRevokedAt().toString()));
    }

    /** Trang xác minh công khai (khớp PublicVerification ở frontend). Chữ ký được kiểm tra lại mỗi lần xem. */
    @Transactional(readOnly = true)
    public Map<String, Object> verifyPublicCode(String code) {
        Passport p = passports.findByPublicCode(code)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PASSPORT_NOT_FOUND", "Passport not found"));
        Map<String, Object> d = p.getPayload();
        boolean signatureValid = signing.verifyPayload(d, p.getPayloadHash(), p.getSignature(), p.getKeyId(), p.getPublicCode());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("publicCode", p.getPublicCode());
        var life=new PassportLifecycleService(passports).describe(p);
        out.put("status", life.status());
        out.put("versionNumber",life.versionNumber());
        out.put("previousPublicCode",life.previousPublicCode());
        out.put("replacementPublicCode",life.replacementPublicCode());
        out.put("latestPublicCode",life.latestPublicCode());
        out.put("signatureValid", signatureValid);
        out.put("merkle", d.get("merkle"));
        out.put("companyName", d.get("companyName"));
        out.put("productName", d.get("productName"));
        out.put("cnCode", d.get("cnCode"));
        out.put("periodName", d.get("periodName"));
        out.put("directPerUnit", d.get("directPerUnit"));
        out.put("indirectPerUnit", d.get("indirectPerUnit"));
        out.put("precursorPerUnit", d.get("precursorPerUnit"));
        out.put("totalPerUnit", d.get("totalPerUnit"));
        out.put("actualDataShare", d.get("actualDataShare"));
        out.put("verificationLevel", p.getVerification().name());
        out.put("issuedAt", p.getIssuedAt());
        out.put("revokedAt", p.getRevokedAt());
        out.put("hash", p.getPayloadHash());
        out.put("methodologyUrl", null);
        return out;
    }

    private PassportView view(Passport p) {
        Map<String, Object> d = p.getPayload();
        Object total = d.get("totalPerUnit");
        var life=new PassportLifecycleService(passports).describe(p);
        return new PassportView(p.getId(), p.getPublicCode(), p.getProductId(), String.valueOf(d.get("productName")),
                p.getPeriodId(), String.valueOf(d.get("periodName")),
                total == null ? null : new BigDecimal(total.toString()), life.status(),
                p.getVerification().name(), p.getIssuedAt(), p.getRevokedAt(), p.getPayloadHash(),life.versionNumber(),life.previousPublicCode(),life.replacementPublicCode(),life.latestPublicCode());
    }

    private String newPublicCode() {
        for (int attempt = 0; attempt < 10; attempt++) {
            StringBuilder sb = new StringBuilder("ET-");
            for (int i = 0; i < 8; i++) {
                if (i == 4) sb.append('-');
                sb.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
            }
            if (passports.findByPublicCode(sb.toString()).isEmpty()) return sb.toString();
        }
        throw new IllegalStateException("Cannot generate a unique passport code");
    }
}
