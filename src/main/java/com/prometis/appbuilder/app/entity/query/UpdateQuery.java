package com.prometis.appbuilder.app.entity.query;

import com.prometis.appbuilder.app.entity.EntityColumn;

import java.util.List;

public class UpdateQuery extends AbstractEntityQuery {
    @Override
    public String generateQuery(String tableName, List<EntityColumn> entityColumns) {
        // 키 컬럼은 where 조건이라 null 처리와 상관없이 늘 넣는다 (빠지면 테이블 전체가 수정된다)
        List<EntityColumn> keyColumns = requireKeys(entityColumns, "수정");

        // 키가 아닌 컬럼 중 값이 없는 것은 수정용 null 처리유형대로
        List<EntityColumn> setColumns = resolveNull(
                entityColumns.stream().filter(col -> !isKey(col)).toList(),
                EntityColumn::getUpdateNullResolveType);
        if(setColumns.isEmpty()) {
            throw new FailedQueryGenerationException("수정할 컬럼이 없습니다. 키가 아닌 컬럼의 값이 모두 비어 제외되었습니다.");
        }

        return "update " + tableName + System.lineSeparator() +
                "set " + System.lineSeparator() +
                updateSet(setColumns) +
                "where 1=1 " + System.lineSeparator() +
                where(keyColumns);
    }

    private String updateSet(List<EntityColumn> setColumns) {
        StringBuilder queryStr = new StringBuilder();

        int i=0;
        for(EntityColumn col : setColumns) {
            queryStr.append(tabSeparator)
                    .append(separator(i))
                    .append(col.getColumnName())
                    .append(" = ")
                    .append(parameter(col.getColumnName()))
                    .append(System.lineSeparator());
            i++;
        }

        return queryStr.toString();
    }

    private String where(List<EntityColumn> keyColumns) {
        StringBuilder queryStr = new StringBuilder();

        for(EntityColumn col : keyColumns) {
            queryStr.append(tabSeparator)
                    .append("and ")
                    .append(col.getColumnName())
                    .append(" = ")
                    .append(parameter(col.getColumnName()))
                    .append(System.lineSeparator());
        }

        return queryStr.toString();
    }
}
