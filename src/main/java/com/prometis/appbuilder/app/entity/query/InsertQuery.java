package com.prometis.appbuilder.app.entity.query;

import com.prometis.appbuilder.app.entity.EntityColumn;

import java.util.List;

public class InsertQuery extends AbstractEntityQuery {

    @Override
    public String generateQuery(String tableName, List<EntityColumn> entityColumns) {
        // 값이 없는 컬럼은 등록용 null 처리유형대로 (자동증가 키처럼 빼거나, 예외로 막거나, null 로 넣는다)
        List<EntityColumn> resolvedEntityColumns = resolveNull(entityColumns, EntityColumn::getInsertNullResolveType);
        if(resolvedEntityColumns.isEmpty()) {
            throw new FailedQueryGenerationException("등록할 컬럼이 없습니다. 값이 있는 컬럼이 없거나 모두 제외되었습니다.");
        }

        // INTO 를 생략하는 문법은 MySQL/MariaDB 에서만 된다 (Oracle, H2 는 INTO 가 있어야 한다)
        return "insert into " + tableName + " ( " + System.lineSeparator() +
                columns(resolvedEntityColumns) +
                ") values (" + System.lineSeparator() +
                params(resolvedEntityColumns) +
                ")";
    }

    private String columns(List<EntityColumn> entityColumns) {
        StringBuilder queryStr = new StringBuilder();

        int i=0;
        for(EntityColumn col : entityColumns) {
            queryStr.append(tabSeparator)
                    .append(separator(i))
                    .append(col.getColumnName())
                    .append(System.lineSeparator());
            i++;
        }

        return queryStr.toString();
    }

    private String params(List<EntityColumn> entityColumns) {
        StringBuilder queryStr = new StringBuilder();

        int i=0;
        for(EntityColumn col : entityColumns) {
            queryStr.append(tabSeparator)
                    .append(separator(i))
                    .append(parameter(col.getColumnName()))
                    .append(System.lineSeparator());
            i++;
        }

        return queryStr.toString();
    }
}
