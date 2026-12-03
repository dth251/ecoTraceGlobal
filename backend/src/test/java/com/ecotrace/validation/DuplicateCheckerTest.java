package com.ecotrace.validation;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DuplicateCheckerTest {

    private static ActivityData diesel(String litres, LocalDate date) {
        return new ActivityData(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), ActivityData.EntryMethod.MANUAL,
                ActivityCategory.STATIONARY_FUEL, "DIESEL", new BigDecimal(litres), "litre", date);
    }

    @Test
    void beanInstantiates() {
        assertThat(new DuplicateChecker()).isNotNull();
    }

    @Test
    void groupsActivitiesWithSameTypeDateAndQuantity() {
        LocalDate d = LocalDate.of(2026, 2, 2);
        List<ActivityData> acts = List.of(diesel("500", d), diesel("500.0", d), diesel("500", d),
                diesel("500", d.plusDays(1)), diesel("400", d));
        assertThat(DuplicateChecker.duplicateGroups(acts)).singleElement().satisfies(g -> assertThat(g).hasSize(3));
        assertThat(DuplicateChecker.duplicateCount(acts)).isEqualTo(2);
    }
}
