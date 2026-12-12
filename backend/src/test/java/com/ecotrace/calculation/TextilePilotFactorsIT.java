package com.ecotrace.calculation;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.calculation.calculators.PurchasedSteamCalculator;
import com.ecotrace.emissionfactor.EmissionFactorResolver;
import com.ecotrace.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class TextilePilotFactorsIT extends PostgresIntegrationTestSupport {
    @Autowired private EmissionFactorResolver factors;
    @Autowired private PurchasedSteamCalculator steam;

    @Test
    void resolvesGridByInventoryYearEvenWhenTheV7SeedIsAlsoEffective() {
        var lastDay2023 = LocalDate.of(2023, 12, 31);
        var previous = factors.resolve(ActivityCategory.ELECTRICITY, "GRID", "VN", lastDay2023);
        assertThat(previous.getSourceYear()).isEqualTo(2023);
        assertThat(previous.getValue()).isEqualByComparingTo("0.6592");
        for (var date : new LocalDate[]{lastDay2023.plusDays(1), LocalDate.of(2025, 1, 1)}) {
            var current = factors.resolve(ActivityCategory.ELECTRICITY, "GRID", "VN", date);
            assertThat(current.getVersion()).isEqualTo(3);
            assertThat(current.getSourceYear()).isEqualTo(2024);
            assertThat(current.getValue()).isEqualByComparingTo("0.6187");
        }
    }

    @Test
    void convertsOneTonneOfPurchasedSteamToScopeTwoUsingTheSeededFactor() {
        var activity = new ActivityData(null, null, null, ActivityData.EntryMethod.MANUAL,
                ActivityCategory.PURCHASED_STEAM, "OIL_BOILER", BigDecimal.ONE, "t", LocalDate.of(2026, 7, 1));
        var emission = steam.calculate(activity, "VN", factors);
        assertThat(emission.scope()).isEqualTo((short) 2);
        assertThat(emission.co2eKg()).isEqualByComparingTo("201");
    }
}
