package com.prometis.appbuilder.app.entity.query;

import com.prometis.appbuilder.app.entity.EntityColumn;
import com.prometis.appbuilder.app.entity.code.NullResolveType;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

@Slf4j
public abstract class AbstractEntityQuery implements EntityQueryGenerator {

    protected String tabSeparator = "\t";

    @Override
    public String generate(String tableName, List<EntityColumn> entityColumns) {
        return generateQuery(tableName, entityColumns);
    }

    protected abstract String generateQuery(String tableName, List<EntityColumn> entityColumns) ;

    protected static String separator(int i) {
        return (i > 0) ? "," : "";
    }

    protected String parameter(String columnName) {
        return "#{" + columnName + "}";
    }

    /**
     * 값이 없는(null) 컬럼을 null 처리유형대로 정리한다. 컬럼의 값은 실행할 IN 행의 값이다 (Entity.generateQuery 가 행마다 채운다).
     *  - SET_NULL 또는 정하지 않음: null 로 넣는다
     *  - EXCLUDE_QUERY: 쿼리에서 뺀다 (예: 자동증가 키)
     *  - EXCEPTION: 쿼리를 만들지 않는다 ({@link EntityParamNullException})
     *
     * @param nullResolveType 등록이면 insertNullResolveType, 수정이면 updateNullResolveType
     */
    protected List<EntityColumn> resolveNull(List<EntityColumn> entityColumns, Function<EntityColumn, NullResolveType> nullResolveType) {
        List<EntityColumn> resolvedEntityColumns = new ArrayList<>();

        for(EntityColumn col : entityColumns) {
            if(col.getValue() != null) {
                resolvedEntityColumns.add(col);
                continue;
            }

            NullResolveType type = nullResolveType.apply(col);
            if(NullResolveType.EXCEPTION.equals(type)) {
                throw new EntityParamNullException(col.getColumnName());
            }
            else if(NullResolveType.EXCLUDE_QUERY.equals(type)) {
                log.info("column[{}] excluded query.", col.getColumnName());
            }
            else {
                resolvedEntityColumns.add(col);
            }
        }
        return resolvedEntityColumns;
    }

    protected static boolean isKey(EntityColumn col) {
        return Boolean.TRUE.equals(col.getUseKey());
    }

    /**
     * 수정 / 삭제의 키 컬럼. 키가 없거나 키 값이 비어 있으면 where 조건이 빠지거나(테이블 전체가 바뀐다) 아무 행도 고르지 못하므로 쿼리를 만들지 않는다.
     */
    protected static List<EntityColumn> requireKeys(List<EntityColumn> entityColumns, String action) {
        List<EntityColumn> keyColumns = new ArrayList<>();
        for(EntityColumn col : entityColumns) {
            if(!isKey(col)) {
                continue;
            }
            if(col.getValue() == null) {
                throw new FailedQueryGenerationException(action + "할 행을 찾을 키 컬럼 " + col.getColumnName() + " 의 값이 비어 있습니다.");
            }
            keyColumns.add(col);
        }
        if(keyColumns.isEmpty()) {
            throw new FailedQueryGenerationException("엔티티에 키 컬럼이 없어 " + action + "할 행을 정할 수 없습니다. 테이블 전체가 바뀌지 않도록 실행하지 않습니다.");
        }
        return keyColumns;
    }
}
