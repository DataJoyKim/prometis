package com.prometis.appbuilder.ai.chat;

/**
 * 사용자가 DB 에서 직접 실행할 SQL. 이 서버는 실행하지 않는다.
 *
 * @param type        DDL / DML
 * @param destructive DROP, TRUNCATE, DELETE 등 데이터가 없어질 수 있는 문장이 들어 있다
 */
public record AiSqlScript(String title, String type, String datasource, String sql, String description, boolean destructive) {
}
