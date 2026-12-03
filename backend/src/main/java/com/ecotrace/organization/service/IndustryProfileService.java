package com.ecotrace.organization.service;

import com.ecotrace.common.audit.AuditService;
import com.ecotrace.common.exception.ApiException;
import com.ecotrace.common.tenant.TenantContext;
import com.ecotrace.organization.domain.NormMetric;
import com.ecotrace.organization.domain.OrgNormOverride;
import com.ecotrace.organization.domain.Organization;
import com.ecotrace.organization.dto.IndustryProfileDtos.IndustryProfileDto;
import com.ecotrace.organization.dto.IndustryProfileDtos.NormInput;
import com.ecotrace.organization.dto.IndustryProfileDtos.NormValueDto;
import com.ecotrace.organization.dto.IndustryProfileDtos.UpdateIndustryProfileRequest;
import com.ecotrace.organization.repository.OrgNormOverrideRepository;
import com.ecotrace.organization.repository.OrganizationRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Khai báo ngành và định mức của doanh nghiệp đang đăng nhập (B1). */
@Service
public class IndustryProfileService {

    private static final BigDecimal MAX_LOSS_PCT = BigDecimal.valueOf(100);

    private final OrganizationRepository organizations;
    private final OrgNormOverrideRepository overrides;
    private final AuditService audit;

    public IndustryProfileService(OrganizationRepository organizations, OrgNormOverrideRepository overrides,
                                  AuditService audit) {
        this.organizations = organizations;
        this.overrides = overrides;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public IndustryProfileDto get() {
        UUID orgId = TenantContext.organizationId();
        return toDto(requireOrganization(orgId), overrides.findAllByOrganizationId(orgId));
    }

    @Transactional
    public IndustryProfileDto update(UpdateIndustryProfileRequest req) {
        UUID orgId = TenantContext.organizationId();
        Organization org = requireOrganization(orgId);
        List<NormInput> inputs = req.norms() != null ? req.norms() : List.of();
        validate(inputs);
        IndustryProfileDto before = toDto(org, overrides.findAllByOrganizationId(orgId));

        org.setIndustry(req.industry());
        Map<NormMetric, OrgNormOverride> existing = overrides.findAllByOrganizationId(orgId).stream()
                .collect(Collectors.toMap(OrgNormOverride::getMetric, Function.identity()));
        Map<NormMetric, NormInput> wanted = new EnumMap<>(NormMetric.class);
        inputs.forEach(n -> wanted.put(n.metric(), n));
        existing.forEach((metric, o) -> {
            if (!wanted.containsKey(metric)) overrides.delete(o);
        });
        wanted.forEach((metric, n) -> {
            OrgNormOverride o = existing.get(metric);
            if (o != null) o.update(n.value(), n.note());
            else overrides.save(new OrgNormOverride(orgId, metric, n.value(), n.note()));
        });
        overrides.flush();

        IndustryProfileDto after = toDto(org, overrides.findAllByOrganizationId(orgId));
        audit.record(AuditService.UPDATE, "industry_profile", orgId, before, after);
        return after;
    }

    private static void validate(List<NormInput> inputs) {
        long distinct = inputs.stream().map(NormInput::metric).distinct().count();
        if (distinct != inputs.size()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "DUPLICATE_NORM", "Each norm metric can appear only once");
        }
        for (NormInput n : inputs) {
            if (n.metric() == NormMetric.MATERIAL_LOSS_PCT && n.value().compareTo(MAX_LOSS_PCT) >= 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_NORM",
                        "Material loss must be below 100%");
            }
        }
    }

    private Organization requireOrganization(UUID orgId) {
        return organizations.findById(orgId).orElseThrow(() -> ApiException.notFound("organization", orgId));
    }

    private static IndustryProfileDto toDto(Organization org, List<OrgNormOverride> list) {
        return new IndustryProfileDto(org.getIndustry(), list.stream()
                .sorted(Comparator.comparing(OrgNormOverride::getMetric))
                .map(NormValueDto::from)
                .toList());
    }
}
