package com.prometis.appbuilder.app.entity;

import com.prometis.appbuilder.app.entity.code.EntityStatus;
import com.prometis.appbuilder.app.entity.query.EntityQueryGenerator;
import com.prometis.appbuilder.app.entity.query.EntityQueryGeneratorFactory;
import com.prometis.appbuilder.app.entity.query.FailedQueryGenerationException;
import com.prometis.appbuilder.app.executor.sql.SqlParameter;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
@Table(uniqueConstraints = {@UniqueConstraint(name="ENTITY_UQ",columnNames={"applicationId","entityName"})})
@jakarta.persistence.Entity
public class Entity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String applicationId;

    @Column(nullable = false, length = 100)
    private String entityName;

    @Column(nullable = false, length = 200)
    private String displayName;

    @Column(nullable = false, length = 100)
    private String dataSourceName;

    @Column(nullable = false, length = 100)
    private String tableName;

    @OneToMany(fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval=true)
    @JoinColumn(name = "ENTITY_ID")
    @OrderBy("orderNum ASC")
    private List<EntityColumn> entityColumns;

    /**
     * IN 행 하나의 쿼리. 행의 _status(C/R/U/D) 로 조회/등록/수정/삭제를 고르고, 컬럼마다 행의 같은 이름 필드 값을 채워
     * 값이 비었을 때의 처리(null 처리유형)와 키 확인을 그 값으로 한다.
     *
     * @throws FailedQueryGenerationException _status 가 없거나 틀림, null 을 허용하지 않는 컬럼이 비어 있음, 키가 없음 등
     */
    public EntitySqlQuery generateQuery(EntityConfig config, Map<String, Object> content) {
        String seq = String.valueOf(content.get(config.getSeqParamKeyName()));
        EntityStatus status = statusOf(content.get(config.getStatusParamKeyName()), config.getStatusParamKeyName());

        List<EntityColumn> columns = new ArrayList<>();
        for(EntityColumn column : this.entityColumns) {
            columns.add(column.withValue(content.get(column.getColumnName())));
        }

        EntityQueryGenerator generator = EntityQueryGeneratorFactory.instance(status);
        String sql = generator.generate(this.tableName, columns);

        return EntitySqlQuery.createEntitySqlQuery(seq, sql, createSqlParameters(content));
    }

    private static EntityStatus statusOf(Object value, String key) {
        if(value != null) {
            for(EntityStatus status : EntityStatus.values()) {
                if(status.name().equals(String.valueOf(value).trim())) {
                    return status;
                }
            }
        }
        throw new FailedQueryGenerationException(key + " 가 없거나 C/R/U/D 가 아닙니다. [" + value + "]");
    }

    private List<SqlParameter> createSqlParameters(Map<String, Object> content) {
        List<SqlParameter> sqlParameters = new ArrayList<>();
        int i=0;
        for(EntityColumn column : this.entityColumns) {

            sqlParameters.add(SqlParameter.createSqlParameter(
                    column.getColumnName(),
                    i,
                    content.get(column.getColumnName())
            ));
            i++;
        }
        return sqlParameters;
    }

    public void update(
            String entityName,
            String displayName,
            String dataSourceName,
            String tableName,
            List<EntityColumn> entityColumns
    ) {
        this.entityName = entityName;
        this.displayName = displayName;
        this.dataSourceName = dataSourceName;
        this.tableName = tableName;

        this.entityColumns.clear();
        this.entityColumns.addAll(entityColumns);
    }
}
