package com.ecotrace.reconciliation;

import com.ecotrace.common.exception.ApiException;
import com.ecotrace.organization.domain.Industry;
import com.ecotrace.organization.domain.NormMetric;
import com.ecotrace.organization.domain.OrgNormOverride;
import com.ecotrace.organization.domain.Organization;
import com.ecotrace.organization.repository.OrgNormOverrideRepository;
import com.ecotrace.organization.repository.OrganizationRepository;
import com.ecotrace.reconciliation.EffectiveNorms.NormRange;
import com.ecotrace.reconciliation.EffectiveNorms.Origin;
import com.ecotrace.reconciliation.domain.IndustryNorm;
import com.ecotrace.reconciliation.domain.ReconciliationThreshold;
import com.ecotrace.reconciliation.domain.ThresholdKey;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Gộp định mức doanh nghiệp tự khai với định mức mặc định của ngành (B2). */
@Service
public class NormService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final OrganizationRepository organizations;
    private final OrgNormOverrideRepository overrides;
    private final IndustryNormRepository industryNorms;
    private final ReconciliationThresholdRepository thresholds;

    public NormService(OrganizationRepository organizations, OrgNormOverrideRepository overrides,
                       IndustryNormRepository industryNorms, ReconciliationThresholdRepository thresholds) {
        this.organizations = organizations;
        this.overrides = overrides;
        this.industryNorms = industryNorms;
        this.thresholds = thresholds;
    }

    @Transactional(readOnly = true)
    public EffectiveNorms effectiveNorms(UUID organizationId) {
        Organization org = organizations.findById(organizationId)
                .orElseThrow(() -> ApiException.notFound("organization", organizationId));
        Industry industry = org.getIndustry();

        Map<ThresholdKey, BigDecimal> limits = new EnumMap<>(ThresholdKey.class);
        List<String> codes = new ArrayList<>(List.of(ReconciliationThreshold.DEFAULT_INDUSTRY));
        if (industry != null) codes.add(industry.name());
        // Dòng DEFAULT trước, dòng của ngành sau để ghi đè
        thresholds.findAllByIndustryCodeIn(codes).stream()
                .sorted((a, b) -> Boolean.compare(!a.getIndustryCode().equals(ReconciliationThreshold.DEFAULT_INDUSTRY),
                        !b.getIndustryCode().equals(ReconciliationThreshold.DEFAULT_INDUSTRY)))
                .forEach(t -> limits.put(t.getKey(), t.getValue()));

        Map<NormMetric, NormRange> norms = new EnumMap<>(NormMetric.class);
        if (industry != null) {
            for (IndustryNorm n : industryNorms.findAllByIndustry(industry)) {
                norms.put(n.getMetric(), new NormRange(n.getMinValue(), n.getTypicalValue(), n.getMaxValue(),
                        n.getMetric().getUnit(), Origin.INDUSTRY_DEFAULT, n.getSource(), n.isAssumption()));
            }
        }
        BigDecimal tolerance = limits.getOrDefault(ThresholdKey.ENERGY_OVERRIDE_TOLERANCE_PCT,
                ThresholdKey.ENERGY_OVERRIDE_TOLERANCE_PCT.getFallback());
        for (OrgNormOverride o : overrides.findAllByOrganizationId(organizationId)) {
            norms.put(o.getMetric(), fromOverride(o, tolerance));
        }
        return new EffectiveNorms(industry, norms, limits);
    }

    /** Định mức tự khai là một con số: khoảng cho phép là ± tolerance% quanh con số đó. */
    static NormRange fromOverride(OrgNormOverride o, BigDecimal tolerancePct) {
        BigDecimal v = o.getValue();
        BigDecimal delta = v.multiply(tolerancePct).divide(HUNDRED, 6, RoundingMode.HALF_UP);
        String source = o.getNote() != null && !o.getNote().isBlank() ? o.getNote() : "Doanh nghiệp tự khai";
        return new NormRange(v.subtract(delta).max(BigDecimal.ZERO), v, v.add(delta), o.getMetric().getUnit(),
                Origin.ORGANIZATION, source, false);
    }
}
