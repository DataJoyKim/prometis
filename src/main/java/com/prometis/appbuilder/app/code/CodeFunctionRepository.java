package com.prometis.appbuilder.app.code;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CodeFunctionRepository extends JpaRepository<CodeFunction, Long> {
    Optional<CodeFunction> findByApplicationIdAndCodeName(String applicationId, String codeName);

    List<CodeFunction> findByApplicationId(String applicationId);
}
