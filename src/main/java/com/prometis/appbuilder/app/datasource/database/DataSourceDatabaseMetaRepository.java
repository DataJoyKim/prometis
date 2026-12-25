package com.prometis.appbuilder.app.datasource.database;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DataSourceDatabaseMetaRepository extends JpaRepository<DataSourceDatabaseMeta, Long> {
    List<DataSourceDatabaseMeta> findByApplicationId(String applicationId);

    long countByApplicationId(String applicationId);

    Optional<DataSourceDatabaseMeta> findByApplicationIdAndDataSourceName(String applicationId, String dataSourceName);
}
