package com.ecotrace.reconciliation;

import com.ecotrace.activity.ActivityRepository;
import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.ai.AiServiceClient;
import com.ecotrace.ai.dto.AiDtos.AnomalyItem;
import com.ecotrace.ai.dto.AiDtos.AnomalyRequest;
import com.ecotrace.ai.dto.AiDtos.AnomalyResponse;
import com.ecotrace.common.util.UnitConverter;
import com.ecotrace.organization.domain.ReportingPeriod;
import com.ecotrace.organization.repository.ReportingPeriodRepository;
import com.ecotrace.product.ProductionOutputRepository;
import com.ecotrace.product.domain.ProductionOutput;
import com.ecotrace.reconciliation.check.AnomalyCheck;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.ecotrace.reconciliation.Fixtures.activity;
import static com.ecotrace.reconciliation.Fixtures.context;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** M2: kiểm tra bất thường gửi lịch sử sang AI service và chỉ cảnh báo, không chặn. */
class AnomalyCheckTest {

    private final ActivityRepository activities = mock(ActivityRepository.class);
    private final ReportingPeriodRepository periods = mock(ReportingPeriodRepository.class);
    private final ProductionOutputRepository outputs = mock(ProductionOutputRepository.class);
    private final AiServiceClient ai = mock(AiServiceClient.class);
    private final AnomalyCheck check = new AnomalyCheck(activities, periods, outputs, new UnitConverter(), ai);

    /** Hóa đơn điện mỗi tháng từ tháng 1/2025 tới tháng 12/2026 (24 tháng), mỗi bản ghi có id. */
    private List<ActivityData> bills(int months) {
        List<ActivityData> list = new ArrayList<>();
        LocalDate start = LocalDate.of(2026, 12, 25).minusMonths(months - 1);
        for (int i = 0; i < months; i++) {
            ActivityData a = activity(ActivityCategory.ELECTRICITY, "GRID", "100000", "kWh", start.plusMonths(i));
            ReflectionTestUtils.setField(a, "id", UUID.randomUUID());
            list.add(a);
        }
        return list;
    }

    private void history(List<ActivityData> list) {
        when(activities.findAllByOrganizationIdAndActivityDateBetweenOrderByActivityDateAsc(any(), any(), any()))
                .thenReturn(list);
    }

    private static AnomalyItem spike(ActivityData a) {
        return new AnomalyItem("SPIKE", "WARNING", "ELECTRICITY/kWh", "2026-04", 1_000_000.0, 100_000.0, 9.0,
                "EXTRA_ZERO", List.of(a.getId().toString()), "Lượng điện tháng 2026-04 cao bất thường.",
                "Electricity in 2026-04 is unusually high.");
    }

    @Test
    void skipsWithoutCallingAiWhenHistoryIsShort() {
        history(bills(3));
        CheckResult r = check.run(context(List.of(), null, Fixtures.textileNorms()));
        assertThat(r.status()).isEqualTo(CheckStatus.SKIPPED);
        assertThat(r.message()).contains("3 tháng");
        verify(ai, never()).detectAnomalies(any());
    }

    @Test
    void skipsWhenAiServiceIsDown() {
        history(bills(24));
        when(ai.detectAnomalies(any())).thenThrow(new RuntimeException("connection refused"));
        assertThat(check.run(context(List.of(), null, Fixtures.textileNorms())).status()).isEqualTo(CheckStatus.SKIPPED);
    }

    @Test
    void anomaliesAreOnlyWarningsLinkedToTheirActivities() {
        List<ActivityData> bills = bills(24);
        history(bills);
        when(ai.detectAnomalies(any())).thenReturn(new AnomalyResponse(List.of(spike(bills.get(15))), 24, 1,
                List.of("robust_z")));
        CheckResult r = check.run(context(List.of(), null, Fixtures.textileNorms()));
        assertThat(r.status()).isEqualTo(CheckStatus.WARNING);
        assertThat(r.activityIds()).containsExactly(bills.get(15).getId());
        assertThat(r.actual()).isEqualByComparingTo("1");
        assertThat(r.message()).startsWith("Phát hiện 1 điểm bất thường").contains("cao bất thường");
        assertThat(r.messageEn()).contains("unusually high");
        assertThat(r.details()).containsKeys("anomalies", "methods", "monthsAnalyzed");
    }

    @Test
    void passesWhenNothingUnusual() {
        history(bills(24));
        when(ai.detectAnomalies(any())).thenReturn(new AnomalyResponse(List.of(), 24, 1, List.of("robust_z")));
        CheckResult r = check.run(context(List.of(), null, Fixtures.textileNorms()));
        assertThat(r.status()).isEqualTo(CheckStatus.PASSED);
        assertThat(r.message()).contains("24 tháng");
    }

    @Test
    void sendsStandardUnitsAndProductionOfEarlierPeriods() {
        List<ActivityData> list = bills(12);
        ActivityData mwh = activity(ActivityCategory.ELECTRICITY, "GRID", "120", "MWh", LocalDate.of(2026, 6, 10));
        ReflectionTestUtils.setField(mwh, "id", UUID.randomUUID());
        list.add(mwh);
        ActivityData otherFactory = new ActivityData(Fixtures.ORG, UUID.randomUUID(), UUID.randomUUID(),
                ActivityData.EntryMethod.MANUAL, ActivityCategory.ELECTRICITY, "GRID", new BigDecimal("5"), "kWh",
                LocalDate.of(2026, 6, 11));
        list.add(otherFactory);
        history(list);

        ReportingPeriod current = Fixtures.year2026();
        ReportingPeriod previous = new ReportingPeriod(Fixtures.ORG, Fixtures.FACILITY, "2025",
                LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31));
        UUID previousId = UUID.randomUUID();
        ReflectionTestUtils.setField(previous, "id", previousId);
        when(periods.findAllByOrganizationIdOrderByStartDateDesc(Fixtures.ORG)).thenReturn(List.of(current, previous));
        when(outputs.findAllByPeriodId(previousId)).thenReturn(List.of(
                new ProductionOutput(previousId, UUID.randomUUID(), new BigDecimal("2500"), "kg")));
        when(ai.detectAnomalies(any())).thenReturn(new AnomalyResponse(List.of(), 12, 1, List.of()));

        check.run(new ReconciliationContext(Fixtures.ORG, current, List.of(), null, Fixtures.textileNorms()));

        ArgumentCaptor<AnomalyRequest> sent = ArgumentCaptor.forClass(AnomalyRequest.class);
        verify(ai).detectAnomalies(sent.capture());
        AnomalyRequest req = sent.getValue();
        assertThat(req.periodStart()).isEqualTo("2026-01-01");
        assertThat(req.activities()).hasSize(13);   // nhà máy khác bị loại
        assertThat(req.activities()).filteredOn(a -> a.id().equals(mwh.getId().toString()))
                .singleElement().satisfies(a -> {
                    assertThat(a.unit()).isEqualTo("kWh");
                    assertThat(a.quantity()).isEqualTo(120_000.0);
                });
        assertThat(req.production()).singleElement().satisfies(p -> {
            assertThat(p.periodStart()).isEqualTo("2025-01-01");
            assertThat(p.tonnes()).isEqualTo(2.5);
        });
    }
}
