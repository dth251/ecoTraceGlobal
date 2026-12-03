package com.ecotrace.optimizer.option;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AbatementOptionRepository extends JpaRepository<AbatementOption, UUID> {

    List<AbatementOption> findAllByOrderByCodeAsc();
}
