package com.prometis.appbuilder.app.entity.query;

import com.prometis.appbuilder.app.entity.EntityColumn;

import java.util.List;

public class DeleteQuery extends AbstractEntityQuery {
    @Override
    public String generateQuery(String tableName, List<EntityColumn> entityColumns) {
        // 삭제는 키 컬럼으로만 행을 고른다. null 처리는 쓰지 않는다
        List<EntityColumn> keyColumns = requireKeys(entityColumns, "삭제");

        return "delete from " + tableName + System.lineSeparator() +
                "where 1=1 " + System.lineSeparator() +
                where(keyColumns);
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
