package com.prometis.appbuilder.app.datasource.database;

import com.prometis.appbuilder.app.datasource.ConnectValidation;
import com.prometis.appbuilder.app.datasource.LookupKey;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Map;

@Component
public class DataSourceDatabaseValidator {
    public ConnectValidation validateConnect(DataSourceDatabaseMeta metadata, Map<LookupKey, DataSource> dataSourceMap) {
        LookupKey lookupKey = LookupKey.generateKey(metadata.getApplicationId(), metadata.getDataSourceName());
        DataSource dataSource = dataSourceMap.get(lookupKey);

        ConnectValidation validate = new ConnectValidation();
        if(dataSource == null) {
            validate.setResult(false);
            validate.setErrorStack(new IllegalStateException("실행 환경에 등록되지 않은 데이터소스입니다. [갱신] 을 먼저 눌러주세요. [" + metadata.getDataSourceName() + "]"));
            return validate;
        }

        Database database = DatabaseFactory.instance(metadata.getDatabaseKind());
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.executeQuery(database.getValidationQuery()).close();
            validate.setResult(true);
        }
        catch (Exception e) {
            validate.setResult(false);
            validate.setErrorStack(e);
        }

        return validate;
    }
}
