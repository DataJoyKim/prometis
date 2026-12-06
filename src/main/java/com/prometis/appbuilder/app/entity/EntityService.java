package com.prometis.appbuilder.app.entity;

import com.prometis.appbuilder.app.entity.query.FailedQueryGenerationException;
import com.prometis.appbuilder.app.entity.code.EntityResultCode;
import com.prometis.appbuilder.app.executor.sql.SqlExecutor;
import com.prometis.appbuilder.app.executor.sql.parameterbind.ParameterBindType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class EntityService {
    private final EntityRepository entityRepository;
    private final EntityConfig entityConfig;

    /**
     * IN 행마다 _status 에 맞는 쿼리를 만들어 실행하고 결과를 이어 붙인다 (결과 행에 _seq).
     * 쿼리를 만들 수 없는 행(_status 없음, null 을 허용하지 않는 컬럼이 빔, 키 없음)과 SQL 이 실패한 행은
     * {_seq, errorCode, message} 행으로 남기고 나머지 행은 그대로 실행한 뒤, 한 행이라도 실패했으면 FAILURE 로 돌려준다.
     */
    public EntityResult execute(String applicationId, String entityName, EntityRequest params) {
        Entity entity = entityRepository.findByApplicationIdAndEntityName(applicationId, entityName)
                                        .orElseThrow();

        SqlExecutor sqlExecutor = SqlExecutor.createSqlExecutor(entity.getApplicationId(), entity.getDataSourceName());

        List<Map<String,Object>> results = new ArrayList<>();

        int failed = 0;
        for(Map<String, Object> content : params.getContents()) {
            String seq = String.valueOf(content.get(entityConfig.getSeqParamKeyName()));

            EntitySqlQuery entitySqlQuery;
            try {
                entitySqlQuery = entity.generateQuery(entityConfig, content);
            }
            catch (FailedQueryGenerationException e) {
                results.add(errorRow(seq, QUERY_GENERATION_ERROR_CODE, e.getMessage()));
                failed++;
                continue;
            }

            try {
                List<Map<String, Object>> resultData = sqlExecutor.execute(entityName, entitySqlQuery.getSqlQuery(), ParameterBindType.NAME_BIND);

                for(Map<String, Object> result : resultData) {
                    result.put(entityConfig.getSeqParamKeyName(), entitySqlQuery.getSeq());
                }

                results.addAll(resultData);
            }
            catch (SQLException e) {
                log.error("error",e);
                results.add(errorRow(entitySqlQuery.getSeq(), e.getErrorCode(), e.getMessage()));
                failed++;
            }
        }

        if(failed > 0) {
            return EntityResult.createEntityResult(EntityResultCode.FAILURE,results);
        }
        else {
            return EntityResult.createEntityResult(EntityResultCode.SUCCESS,results);
        }
    }

    /** 쿼리를 만들 수 없는 행의 errorCode (SQL 오류는 DB 의 오류 코드) */
    public static final String QUERY_GENERATION_ERROR_CODE = "E-ENTITY-001";

    private Map<String, Object> errorRow(String seq, Object errorCode, String message) {
        Map<String,Object> row = new HashMap<>();
        row.put(entityConfig.getSeqParamKeyName(), seq);
        row.put("errorCode", errorCode);
        row.put("message", message);
        return row;
    }
}
