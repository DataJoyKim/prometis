package com.prometis.appbuilder.app.datasource.restserver;

import com.prometis.appbuilder.app.datasource.ConnectValidation;
import com.prometis.appbuilder.app.datasource.LookupKey;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

@Component
public class DataSourceRestServerValidator {
    public ConnectValidation validateConnect(DataSourceRestServer metadata, Map<LookupKey, RestClient> dataSourceMap) {
        ConnectValidation validate = new ConnectValidation();

        LookupKey lookupKey = LookupKey.generateKey(metadata.getApplicationId(), metadata.getDataSourceName());

        RestClient restClient = dataSourceMap.get(lookupKey);

        if(restClient == null) {
            validate.setResult(false);
            validate.setErrorStack(new IllegalStateException("실행 환경에 등록되지 않은 데이터소스입니다. [갱신] 을 먼저 눌러주세요. [" + metadata.getDataSourceName() + "]"));
            return validate;
        }

        try {
            ResponseEntity<String> response = restClient.get()
                    .retrieve()
                    .toEntity(String.class);

            validate.setResult(response.getStatusCode().is2xxSuccessful());
        }
        catch (Exception e) {
            validate.setResult(false);
            validate.setErrorStack(e);
        }

        return validate;
    }
}
